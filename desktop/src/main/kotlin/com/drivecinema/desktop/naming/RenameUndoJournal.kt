package com.drivecinema.desktop.naming

import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.naming.FilePlace
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

enum class StorageKind { LOCAL, DRIVE }

/** One move of a batch. [video] is the video a subtitle goes with (its own ID for a video): they move together. */
data class JournalStep(val fileId: String, val video: String, val from: FilePlace, val to: FilePlace, val done: Boolean = false)

/** The watch history of the copy [sourceKey] was moved from the title [from] to [to]. */
data class HistoryLink(val sourceKey: String, val from: String, val to: String)

/** A batch as it was applied, with how far each file got. */
data class RenameBatch(
    val id: String,
    val kind: StorageKind,
    /** The show, for the screen. */
    val title: String,
    /** DRIVE: the library it was made in; another account can't undo it. */
    val libraryId: String? = null,
    val steps: List<JournalStep>,
    /** False while it is being applied or undone: found so after a start, the app stopped in the middle. */
    val finished: Boolean = false,
    val undone: Boolean = false,
    val historyLinks: List<HistoryLink> = emptyList()
) {
    val remaining: Int get() = steps.filter { !it.done }.map { it.video }.distinct().size
}

/**
 * The last batches of the bulk organizer, one JSON file each (FEAT-025), so they can be undone, also after a restart or
 * a crash in the middle. Holds only names and places.
 */
class RenameUndoJournal(private val directory: File) {

    /** Written aside and moved into place: a crash never leaves half a journal. */
    fun save(batch: RenameBatch) {
        directory.mkdirs()
        val file = File(directory, batch.id + SUFFIX)
        val isNew = !file.exists()
        val temporary = File(directory, batch.id + ".tmp")
        temporary.writeText(toJson(batch).toString())
        Files.move(temporary.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        if (isNew) files().drop(KEPT).forEach { it.delete() }
    }

    /** The newest batch that still can be undone and fits [accepts]. */
    fun latest(accepts: (RenameBatch) -> Boolean = { true }): RenameBatch? =
        files().firstNotNullOfOrNull { file -> read(file)?.takeIf { !it.undone && accepts(it) } }

    /** An ID that sorts after every batch before it. */
    fun newId(now: Long = System.currentTimeMillis()): String {
        val last = files().firstOrNull()?.name?.removeSuffix(SUFFIX)?.toLongOrNull() ?: 0
        return maxOf(now, last + 1).toString()
    }

    private fun files(): List<File> =
        directory.listFiles { file -> file.name.endsWith(SUFFIX) }.orEmpty().sortedByDescending { it.name }

    private fun read(file: File): RenameBatch? = runCatching { fromJson(JSONObject(file.readText())) }
        .onFailure { AppLog.w("RenameUndoJournal", "Unreadable journal ${file.name}: ${it.message}") }.getOrNull()

    private fun toJson(batch: RenameBatch) = JSONObject()
        .put("id", batch.id)
        .put("kind", batch.kind.name)
        .put("title", batch.title)
        .put("libraryId", batch.libraryId)
        .put("finished", batch.finished)
        .put("undone", batch.undone)
        .put("steps", JSONArray(batch.steps.map { step ->
            JSONObject().put("fileId", step.fileId).put("video", step.video).put("done", step.done)
                .put("fromFolder", step.from.folder).put("fromName", step.from.name)
                .put("toFolder", step.to.folder).put("toName", step.to.name)
        }))
        .put("historyLinks", JSONArray(batch.historyLinks.map {
            JSONObject().put("sourceKey", it.sourceKey).put("from", it.from).put("to", it.to)
        }))

    private fun fromJson(json: JSONObject) = RenameBatch(
        id = json.getString("id"),
        kind = StorageKind.valueOf(json.getString("kind")),
        title = json.getString("title"),
        libraryId = json.optString("libraryId").ifEmpty { null },
        finished = json.getBoolean("finished"),
        undone = json.getBoolean("undone"),
        steps = json.getJSONArray("steps").objects().map {
            JournalStep(
                it.getString("fileId"), it.getString("video"),
                FilePlace(it.getString("fromFolder"), it.getString("fromName")),
                FilePlace(it.getString("toFolder"), it.getString("toName")),
                it.getBoolean("done")
            )
        },
        historyLinks = json.getJSONArray("historyLinks").objects()
            .map { HistoryLink(it.getString("sourceKey"), it.getString("from"), it.getString("to")) }
    )

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private companion object {
        const val SUFFIX = ".json"
        const val KEPT = 20
    }
}
