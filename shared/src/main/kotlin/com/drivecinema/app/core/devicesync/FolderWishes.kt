package com.drivecinema.app.core.devicesync

import com.drivecinema.app.core.logging.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** What a PC did about the wish made at [askedAt]: the folder is on Drive, or [error] says why not. */
data class FolderAnswer(val askedAt: Long, val answeredAt: Long, val error: String? = null)

/**
 * One device's folder wishes in the Drive app folder, `folders-<deviceId>.json` (FEAT-031), with the rule of [SyncFile]:
 * each device writes only its own file. Both maps go by the folder's path below the library ("Series/Ted (2024)/Season 01").
 * [wishes]: when the folder was asked for. [answers]: a PC's, for other devices' wishes.
 */
data class FolderWishFile(val wishes: Map<String, Long> = emptyMap(), val answers: Map<String, FolderAnswer> = emptyMap()) {
    companion object {
        const val FILE_PREFIX = "folders-"
        const val FORMAT = 1

        fun fileName(deviceId: String): String = "$FILE_PREFIX$deviceId${SyncFile.FILE_SUFFIX}"

        /** The device ID in a wish file's name, or null when the name isn't one of ours. */
        fun deviceIdOf(fileName: String): String? =
            fileName.takeIf { it.startsWith(FILE_PREFIX) && it.endsWith(SyncFile.FILE_SUFFIX) }
                ?.removePrefix(FILE_PREFIX)?.removeSuffix(SyncFile.FILE_SUFFIX)?.takeIf { it.isNotEmpty() }

        /** Null for a file from a newer app or a broken one; a broken entry is skipped. */
        fun decode(text: String): FolderWishFile? = runCatching {
            val root = JSONObject(text)
            if (root.optInt("format", -1) != FORMAT) return null
            val wishes = root.optJSONObject("wishes") ?: JSONObject()
            val answers = root.optJSONObject("answers") ?: JSONObject()
            FolderWishFile(
                wishes.keys().asSequence().toList().associateWith { wishes.optLong(it) }.filterValues { it > 0 },
                answers.keys().asSequence().toList().mapNotNull { path ->
                    val o = answers.optJSONObject(path) ?: return@mapNotNull null
                    path to FolderAnswer(o.optLong("a"), o.optLong("t"), o.optString("e").ifEmpty { null })
                }.toMap()
            )
        }.getOrNull()
    }

    fun encode(): String {
        val answered = JSONObject()
        // A null leaves the field out.
        for ((path, answer) in answers) answered.put(path, JSONObject().put("a", answer.askedAt).put("t", answer.answeredAt).put("e", answer.error))
        return JSONObject().put("format", FORMAT).put("wishes", JSONObject(wishes)).put("answers", answered).toString()
    }

    fun answerTo(path: String): FolderAnswer? = wishes[path]?.let { askedAt -> answers[path]?.takeIf { it.askedAt >= askedAt } }
}

sealed interface FolderWishState {
    data object Waiting : FolderWishState
    data object Ready : FolderWishState
    data class Failed(val reason: String) : FolderWishState
}

/** Creates the folder at a path below the library. Returns why it never can be, or null; throws when it may work later. */
typealias FolderMaker = suspend (path: List<String>) -> String?

/**
 * Folders asked for in the Naming helper of a phone or TV and made on Drive by a PC (FEAT-031): Android may only read the
 * library. The wishes travel with [DeviceSync]; [store] keeps them on this device meanwhile (null: in memory, tests).
 */
class FolderWishes(private val store: File?, private val clock: () -> Long = System::currentTimeMillis) {
    /** This device's wishes, and the answers it knows. */
    private val _file = MutableStateFlow(store?.takeIf { it.exists() }?.let { FolderWishFile.decode(it.readText()) } ?: FolderWishFile())
    val file: StateFlow<FolderWishFile> = _file.asStateFlow()

    private val _unanswered = MutableStateFlow<Set<String>>(emptySet())
    /** On a PC: the folders other devices wait for, as of the last sync. */
    val unanswered: StateFlow<Set<String>> = _unanswered.asStateFlow()

    fun ask(paths: Collection<String>) = change { file ->
        // Later than an earlier wish for the same folder, whose answer doesn't count for this one.
        file.copy(wishes = file.wishes + paths.map { it to maxOf(clock(), (file.answers[it]?.askedAt ?: 0L) + 1) })
    }

    fun cancel(path: String) = change { it.copy(wishes = it.wishes - path) }

    /** Signed out: the wishes were for that account's library. */
    fun clear() {
        change { FolderWishFile() }
        _unanswered.value = emptySet()
    }

    /** One exchange, as part of [DeviceSync.run]. [isPc]: this device answers; [maker] is null while it can't. */
    internal suspend fun sync(files: List<AppDataFile>, folder: AppFolder, deviceId: String, accessToken: String, isPc: Boolean, maker: FolderMaker?) {
        val byDevice = files.filter { FolderWishFile.deviceIdOf(it.name) != null }.sortedBy { it.id }
        val ownFile = byDevice.firstOrNull { FolderWishFile.deviceIdOf(it.name) == deviceId }
        val contents = byDevice.associateWith { FolderWishFile.decode(folder.download(it.id, accessToken)) }
        val others = contents.filterKeys { FolderWishFile.deviceIdOf(it.name) != deviceId }.values
        // An unreadable file may hold wishes: then no answer is dropped for having none.
        val allRead = others.none { it == null }
        val asked = others.filterNotNull().flatMap { it.wishes.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.max() }
        val answers = others.filterNotNull().flatMap { it.answers.entries }.groupBy({ it.key }, { it.value }).mapValues { (_, all) -> all.maxBy { it.askedAt } }

        if (isPc) {
            if (allRead) change { it.copy(answers = it.answers.filterKeys(asked::containsKey)) }
            val open = asked.filter { (path, askedAt) -> listOf(answers[path], _file.value.answers[path]).none { it != null && it.askedAt >= askedAt } }
            _unanswered.value = open.keys
            if (maker != null) makeAll(open, maker)
        } else {
            change { file ->
                val known = file.copy(answers = (file.answers + answers).filterKeys(file.wishes::containsKey))
                known.copy(wishes = known.wishes.filterKeys { path -> known.answerTo(path).let { it == null || clock() - it.answeredAt < KEEP_ANSWERED_MS } })
            }
        }

        val shared = _file.value.let { if (isPc) FolderWishFile(answers = it.answers) else FolderWishFile(wishes = it.wishes) }
        when {
            ownFile == null -> if (shared != FolderWishFile()) folder.create(FolderWishFile.fileName(deviceId), shared.encode(), accessToken)
            shared != contents[ownFile] -> folder.update(ownFile.id, shared.encode(), accessToken)
        }
    }

    // shortcut: two PCs that sync in the same seconds could both make a folder; a lock file in the app folder would stop that.
    private suspend fun makeAll(open: Map<String, Long>, maker: FolderMaker) {
        for ((path, askedAt) in open.toSortedMap()) {
            val error = try {
                maker(path.split('/'))
            } catch (e: IOException) {
                AppLog.w("FolderWishes", "A folder waits for the next sync: ${e.message}")
                continue
            }
            change { it.copy(answers = it.answers + (path to FolderAnswer(askedAt, clock(), error))) }
            _unanswered.value -= path
        }
    }

    @Synchronized
    private fun change(edit: (FolderWishFile) -> FolderWishFile) {
        val changed = edit(_file.value)
        if (changed == _file.value) return
        _file.value = changed
        if (store == null) return
        val written = File(store.path + ".tmp").apply { writeText(changed.encode()) }
        Files.move(written.toPath(), store.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    companion object {
        private const val KEEP_ANSWERED_MS = 30L * 24 * 60 * 60 * 1000

        /** Of the folder at [path] in [file]; null: not asked for. */
        fun stateOf(file: FolderWishFile, path: String): FolderWishState? {
            if (path !in file.wishes) return null
            val answer = file.answerTo(path) ?: return FolderWishState.Waiting
            return answer.error?.let(FolderWishState::Failed) ?: FolderWishState.Ready
        }
    }
}
