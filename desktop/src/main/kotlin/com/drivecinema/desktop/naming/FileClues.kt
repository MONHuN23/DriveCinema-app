package com.drivecinema.desktop.naming

import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.metadata.ByteRangeReader
import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.ContainerHeaderReader
import com.drivecinema.app.core.metadata.ContainerInfo
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.MovieHash
import com.drivecinema.app.core.metadata.OpenSubtitlesClient
import com.drivecinema.app.core.metadata.SubtitleCueReader
import com.drivecinema.app.core.naming.BulkRenamePlan
import com.drivecinema.app.core.naming.StoredFile
import com.drivecinema.app.core.skipintro.ServiceResult
import com.drivecinema.desktop.host.PrivateFiles
import com.drivecinema.desktop.importer.DriveApiException
import com.drivecinema.desktop.importer.DriveWriteClient
import com.drivecinema.desktop.player.VlcMetadata
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** Parts of a file on this computer. */
class LocalByteRangeReader(path: Path) : ByteRangeReader, AutoCloseable {
    private val channel = FileChannel.open(path, StandardOpenOption.READ)
    override val size: Long = channel.size()

    override fun read(offset: Long, length: Int): ByteArray {
        val buffer = ByteBuffer.allocate(length)
        while (buffer.hasRemaining() && channel.read(buffer, offset + buffer.position()) >= 0) Unit
        return buffer.array().copyOf(buffer.position())
    }

    override fun close() = channel.close()
}

/** Parts of a file on Drive, each one a small request; the file is never downloaded whole. */
class DriveByteRangeReader(private val drive: DriveWriteClient, private val fileId: String, override val size: Long) : ByteRangeReader {
    override fun read(offset: Long, length: Int): ByteArray = drive.readRange(fileId, offset, length)
}

/** The user's own OpenSubtitles API key, in a file only they can read; never logged and never shown again. */
class OpenSubtitlesKey(private val file: File) {
    @Volatile
    private var key: String? = runCatching { file.readText() }.getOrNull()?.let(::valid)

    fun get(): String? = key

    /** Null or blank removes it. Returns false for a text that can't be a key. */
    fun set(text: String?): Boolean {
        val new = text?.trim()?.ifEmpty { null }
        if (new != null && valid(new) == null) return false
        if (new == null) file.delete() else PrivateFiles.write(file, new.toByteArray())
        key = new
        return true
    }

    /** It goes into a header: no spaces, line ends or letters outside ASCII. */
    private fun valid(text: String): String? = text.trim().takeIf { KEY.matches(it) }

    private companion object {
        val KEY = Regex("""[!-~]{8,200}""")
    }
}

/**
 * Finds out more about files whose names don't say enough (FEAT-026): from their headers, the subtitles next to them,
 * and OpenSubtitles, if the user gave a key. Reads small parts of the files only and changes nothing.
 */
class FileClues(
    private val openDrive: () -> DriveWriteClient?,
    private val openSubtitles: OpenSubtitlesClient? = null,
    /** For the containers [ContainerHeaderReader] doesn't know. */
    private val readWithVlc: (Path) -> ContainerInfo? = VlcMetadata::read,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    /** [notice]: why some weren't looked into, for the user. */
    class Found(val files: List<CandidateFile>, val notice: String?)

    /** The lengths and titles in the headers of files on this computer: a moment for a whole series. */
    suspend fun headers(files: List<CandidateFile>): List<CandidateFile> = withContext(ioDispatcher) {
        files.map { file ->
            if (extension(file) !in ContainerHeaderReader.EXTENSIONS) return@map file
            try {
                LocalByteRangeReader(Path.of(file.id)).use { file.with(ContainerHeaderReader.read(it)) }
            } catch (e: IOException) {
                file
            }
        }
    }

    suspend fun lookInto(files: List<CandidateFile>, kind: StorageKind, stored: Collection<StoredFile>, onDone: (Int) -> Unit = {}): Found =
        withContext(ioDispatcher) {
            val subtitles = BulkRenamePlan.companionsOf(files, stored)
            val drive = if (kind == StorageKind.DRIVE) openDrive() ?: return@withContext Found(files, null) else null
            var notice: String? = null
            var asks = openSubtitles?.hasKey == true
            var isReachable = true
            val found = files.mapIndexed { i, file ->
                ensureActive()
                if (!isReachable) return@mapIndexed file
                var known = file
                try {
                    if (known.container == null) known = known.with(header(known, drive))
                    known = known.copy(subtitleTexts = subtitles[file.id].orEmpty().flatMap { (subtitle, _) -> texts(subtitle, drive) })
                    if (asks) hash(known, drive)?.let { hash ->
                        when (val answer = openSubtitles!!.episodes(hash)) {
                            is ServiceResult.Answer -> known = known.copy(hashMatches = answer.value)
                            is ServiceResult.RateLimited -> notice = "OpenSubtitles asks for a pause, so not every file was looked up. Try again later."
                            ServiceResult.Refused -> notice = "OpenSubtitles didn't accept your key. Check it in Settings, Library & playback."
                            ServiceResult.Failed -> notice = "OpenSubtitles couldn't be asked, so not every file was looked up."
                        }
                        asks = notice == null
                    }
                } catch (e: IOException) {
                    AppLog.w(TAG, "A file couldn't be looked into: ${e.message}")
                    // One file Drive refuses is no reason to give up; no connection is.
                    if (drive != null && (e !is DriveApiException || e.retryable)) {
                        isReachable = false
                        notice = "Drive couldn't be read, so not every file was looked into."
                    }
                }
                onDone(i + 1)
                known
            }
            Found(found, notice)
        }

    private fun CandidateFile.with(info: ContainerInfo?) = copy(container = info, durationSeconds = durationSeconds ?: info?.durationSeconds)

    private fun extension(file: CandidateFile) = LibraryNames.extensionOf(file.name)?.lowercase()

    private fun header(file: CandidateFile, drive: DriveWriteClient?): ContainerInfo? = when (extension(file)) {
        in ContainerHeaderReader.EXTENSIONS -> read(file, drive) { ContainerHeaderReader.read(it) }
        in VlcMetadata.EXTENSIONS -> if (drive == null) readWithVlc(Path.of(file.id)) else null
        else -> null
    }

    private fun hash(file: CandidateFile, drive: DriveWriteClient?): String? = read(file, drive) { MovieHash.compute(it) }

    private fun texts(subtitle: StoredFile, drive: DriveWriteClient?): List<String> {
        if (subtitle.place.name.substringAfterLast('.').lowercase() !in SubtitleCueReader.EXTENSIONS) return emptyList()
        val length = SubtitleCueReader.MAX_BYTES
        val bytes = if (drive != null) drive.readRange(subtitle.id, 0, length) else LocalByteRangeReader(Path.of(subtitle.id)).use { it.read(0, length) }
        return SubtitleCueReader.texts(bytes)
    }

    private fun <T> read(file: CandidateFile, drive: DriveWriteClient?, action: (ByteRangeReader) -> T?): T? = when {
        drive == null -> LocalByteRangeReader(Path.of(file.id)).use(action)
        file.sizeBytes == null -> null
        else -> action(DriveByteRangeReader(drive, file.id, file.sizeBytes!!))
    }

    private companion object {
        const val TAG = "FileClues"
    }
}
