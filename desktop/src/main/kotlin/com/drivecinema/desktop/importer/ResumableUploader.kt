package com.drivecinema.desktop.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.random.Random

/** One local file to upload into the Drive folder [parentId]. [sizeBytes] and [lastModifiedMs] are what the detector saw. */
data class UploadRequest(
    val file: Path,
    val fileName: String,
    val parentId: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    /** The user said that a file with an empty part is right ([EmptyPartException]). */
    val allowEmptyPart: Boolean = false
)

sealed interface UploadOutcome {
    data class Uploaded(val fileId: String) : UploadOutcome
    /** The same file (name, size and content) is already in the folder: nothing was uploaded. */
    data class AlreadyOnDrive(val fileId: String) : UploadOutcome
}

/** The local file changed while it was being uploaded; the upload stops and the detector reports it again later. */
class FileChangedException(message: String) : IOException(message)

/**
 * BUG-028: a part of the file is only zeros. A download that isn't complete yet looks like that; a video has none this
 * long. The upload stops before Drive has the whole file, so nothing appears there.
 */
class EmptyPartException(/** Where it begins. */ val offset: Long) : IOException("A part of the file is empty. The download may not be complete.")

/** Finds [LIMIT] zero bytes in a row in a file that is read in pieces. */
private class EmptyPartCheck {
    private var end = 0L
    private var zeros = 0

    fun check(piece: ByteArray, offset: Long) {
        if (offset != end) zeros = 0
        for (i in piece.indices) if (piece[i] != 0.toByte()) zeros = 0 else if (++zeros >= LIMIT) throw EmptyPartException(offset + i + 1 - LIMIT)
        end = offset + piece.size
    }

    private companion object {
        const val LIMIT = 1024 * 1024
    }
}

/**
 * Task I.1: uploads one file with Drive's resumable protocol. The session URI is handed to [onSession] as soon as it
 * exists (null once the upload is done), so after a crash or restart the queue passes it back and the upload goes on
 * from what Drive already has instead of starting a second copy. Retries 5xx, 429, rate limits and dropped connections
 * with exponential backoff; a full quota or Drive is reported at once (the queue pauses). The local file is only read.
 */
class ResumableUploader(
    private val drive: DriveWriteClient,
    private val chunkSize: Int = 8 * 1024 * 1024,
    private val maxAttempts: Int = 6,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val random: Random = Random.Default,
    /** IMP-010: the speed limit, asked before each chunk; 0 = none. */
    private val bytesPerSecond: () -> Long = { 0 }
) {
    init {
        require(chunkSize > 0 && chunkSize % CHUNK_GRANULARITY == 0) { "Drive needs chunks in multiples of 256 KiB" }
    }

    suspend fun upload(
        request: UploadRequest,
        storedSessionUri: String? = null,
        onSession: (String?) -> Unit = {},
        onProgress: (bytesOnDrive: Long) -> Unit = {}
    ): UploadOutcome = withContext(Dispatchers.IO) { uploadLoop(request, storedSessionUri, onSession, onProgress) }

    private suspend fun uploadLoop(
        request: UploadRequest,
        storedSessionUri: String?,
        onSession: (String?) -> Unit,
        onProgress: (Long) -> Unit
    ): UploadOutcome {
        requireUnchanged(request)
        var sessionUri = storedSessionUri
        // Only a stored session may already hold bytes; a new one starts at 0 without asking.
        var resume = storedSessionUri != null
        var restarts = 0
        while (true) {
            if (sessionUri == null) {
                findDuplicate(request)?.let { return UploadOutcome.AlreadyOnDrive(it) }
                sessionUri = retrying { drive.startUpload(request.fileName, request.parentId, request.sizeBytes, mimeTypeOf(request.fileName)) }
                onSession(sessionUri)
            }
            val status = try {
                send(request, sessionUri, resume, onProgress)
            } catch (e: DriveApiException) {
                // Any other 4xx during a resumable upload: Google says start again with a new session.
                if (e.retryable || e.quotaExhausted || e.httpCode !in 400..499) throw e
                UploadStatus.Expired
            }
            if (status is UploadStatus.Done) {
                onSession(null)
                return UploadOutcome.Uploaded(status.fileId)
            }
            // Expired or refused session: forget it and start over; the duplicate check runs again first.
            if (++restarts > MAX_RESTARTS) throw IOException("Google Drive keeps refusing the upload of ${request.fileName}; try again later.")
            sessionUri = null
            resume = false
            onSession(null)
        }
    }

    /** Sends the rest of the file; returns Done, or Expired when the session is gone. */
    private suspend fun send(request: UploadRequest, sessionUri: String, resume: Boolean, onProgress: (Long) -> Unit): UploadStatus {
        var status: UploadStatus = if (resume) retrying { drive.queryUpload(sessionUri, request.sizeBytes) } else UploadStatus.Incomplete(0)
        val emptyPart = EmptyPartCheck()
        FileChannel.open(request.file, StandardOpenOption.READ).use { channel ->
            while (status is UploadStatus.Incomplete) {
                // Cancel/Pause take effect between chunks: the HTTP calls block, so this is where the uploader stops
                // (at most one chunk later). Found on the device: a cancelled upload used to run to the end.
                currentCoroutineContext().ensureActive()
                val offset = (status as UploadStatus.Incomplete).nextOffset
                onProgress(offset)
                requireUnchanged(request)
                val limit = bytesPerSecond()
                val chunk = read(channel, offset, minOf(chunkSizeAt(limit), request.sizeBytes - offset).toInt())
                if (!request.allowEmptyPart) emptyPart.check(chunk, offset)
                status = retrying(
                    onRetry = { drive.queryUpload(sessionUri, request.sizeBytes) }
                ) { drive.uploadChunk(sessionUri, chunk, offset, request.sizeBytes, limit) }
            }
        }
        if (status is UploadStatus.Done) onProgress(request.sizeBytes)
        return status
    }

    /** Slow chunks are smaller ones, so Cancel and Pause still take effect within seconds. */
    private fun chunkSizeAt(limit: Long): Long =
        if (limit <= 0) chunkSize.toLong() else (limit * SLOW_CHUNK_SECONDS / CHUNK_GRANULARITY * CHUNK_GRANULARITY).coerceIn(CHUNK_GRANULARITY.toLong(), chunkSize.toLong())

    /**
     * Runs [block], retrying temporary failures with backoff. With [onRetry] (a status query after a failed chunk)
     * the retry asks Drive where it stands instead of resending blindly.
     */
    private suspend fun <T> retrying(onRetry: (() -> T)? = null, block: () -> T): T {
        var attempt = 0
        var next: () -> T = block
        while (true) {
            try {
                return next()
            } catch (e: IOException) {
                if (e is FileChangedException || e is NeedsReviewException || e is UntrustedUploadAddressException || (e is DriveApiException && !e.retryable)) throw e
                if (++attempt >= maxAttempts) throw e
                sleep(backoffMs(attempt))
                next = onRetry ?: block
            }
        }
    }

    private fun backoffMs(attempt: Int): Long =
        minOf(MAX_BACKOFF_MS, 1_000L shl (attempt - 1)) + random.nextLong(0, 1_000)

    /**
     * Same name, size and content: already uploaded (e.g. the app stopped before it could note the upload). Same name
     * with anything else, or a content Drive doesn't tell: ask, and never replace it.
     */
    private suspend fun findDuplicate(request: UploadRequest): String? {
        val sameName = drive.findByName(request.parentId, request.fileName).filter { !it.isFolder }
        if (sameName.isEmpty()) return null
        val sameSize = sameName.filter { it.sizeBytes == request.sizeBytes && it.md5 != null }
        if (sameSize.isNotEmpty()) {
            val md5 = md5Of(request)
            sameSize.firstOrNull { it.md5.equals(md5, ignoreCase = true) }?.let { return it.id }
        }
        throw NeedsReviewException("A different file named \"${request.fileName}\" is already in that Drive folder.")
    }

    private suspend fun md5Of(request: UploadRequest): String {
        requireUnchanged(request)
        val digest = MessageDigest.getInstance("MD5")
        val buffer = ByteArray(1024 * 1024)
        Files.newInputStream(request.file).use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    private fun requireUnchanged(request: UploadRequest) {
        if (Files.notExists(request.file)) throw FileChangedException("The file isn't there any more.")
        val size = runCatching { Files.size(request.file) }.getOrNull()
        val modified = runCatching { Files.getLastModifiedTime(request.file).toMillis() }.getOrNull()
        if (size != request.sizeBytes || modified != request.lastModifiedMs) {
            throw FileChangedException("${request.fileName} changed while it was being uploaded.")
        }
    }

    private fun read(channel: FileChannel, offset: Long, length: Int): ByteArray {
        val buffer = ByteBuffer.allocate(length)
        var position = offset
        while (buffer.hasRemaining()) {
            val read = channel.read(buffer, position)
            if (read < 0) throw FileChangedException("The file got shorter while it was being uploaded.")
            position += read
        }
        return buffer.array()
    }

    companion object {
        const val CHUNK_GRANULARITY = 256 * 1024
        private const val MAX_BACKOFF_MS = 64_000L
        private const val MAX_RESTARTS = 2
        private const val SLOW_CHUNK_SECONDS = 5

        private val MIME_TYPES = mapOf(
            "mkv" to "video/x-matroska", "mp4" to "video/mp4", "m4v" to "video/x-m4v", "avi" to "video/x-msvideo",
            "mov" to "video/quicktime", "wmv" to "video/x-ms-wmv", "webm" to "video/webm", "ts" to "video/mp2t"
        )

        fun mimeTypeOf(fileName: String): String =
            MIME_TYPES[fileName.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"
    }
}
