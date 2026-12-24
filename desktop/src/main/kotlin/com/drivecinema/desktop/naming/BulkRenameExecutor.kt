package com.drivecinema.desktop.naming

import com.drivecinema.app.core.naming.BulkRenamePlan
import com.drivecinema.app.core.naming.FilePlace
import com.drivecinema.desktop.importer.DriveApiException
import com.drivecinema.desktop.importer.DriveChild
import com.drivecinema.desktop.importer.DriveWriteClient
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/** This one file can't be moved; the others may still be. */
open class FileRefusedException(message: String) : IOException(message)

/** The file isn't where it was: someone moved or deleted it. */
class FileGoneException(name: String) : FileRefusedException("\"$name\" is not there any more.")

/** Moves single files. Never replaces or deletes one: a name that is taken is refused. */
interface FileMover {
    /** Whether a file's ID tells where it is, whatever its name (Drive), so an answer that got lost can be checked. */
    val knowsFilesById: Boolean

    fun isAt(fileId: String, place: FilePlace): Boolean

    /** Throws [FileRefusedException] for this file's own trouble, any other exception when going on makes no sense. */
    fun move(fileId: String, from: FilePlace, to: FilePlace)
}

/** Files on this computer; a place's folder is its path. */
class LocalFileMover : FileMover {
    override val knowsFilesById = false

    override fun isAt(fileId: String, place: FilePlace) = Files.exists(pathOf(place), NOFOLLOW_LINKS)

    override fun move(fileId: String, from: FilePlace, to: FilePlace) {
        val source = pathOf(from)
        val target = pathOf(to)
        if (!Files.exists(source, NOFOLLOW_LINKS)) throw FileGoneException(from.name)
        try {
            Files.createDirectories(target.parent)
            // Without REPLACE_EXISTING, so a name taken since the preview is refused.
            Files.move(source, target)
        } catch (e: FileAlreadyExistsException) {
            throw FileRefusedException("\"${to.name}\" already exists.")
        } catch (e: AccessDeniedException) {
            throw FileRefusedException("\"${from.name}\" can't be renamed: another program has it open, or you have no permission. Close it, then retry.")
        } catch (e: FileSystemException) {
            // Windows: "The process cannot access the file because it is being used by another process".
            throw FileRefusedException("\"${from.name}\" can't be renamed. If another program has it open, close it, then retry." + e.reason?.let { " (${it.trim()})" }.orEmpty())
        }
    }

    companion object {
        fun pathOf(place: FilePlace): Path = Path.of(place.folder, place.name)
    }
}

/** Files on Drive; a place's folder is its ID. One instance per run: it remembers the folders it has listed. */
class DriveFileMover(private val drive: DriveWriteClient) : FileMover {
    override val knowsFilesById = true
    private val folders = HashMap<String, MutableList<DriveChild>>()

    private fun childrenOf(folder: String) = folders.getOrPut(folder) { drive.listChildren(folder).toMutableList() }

    override fun isAt(fileId: String, place: FilePlace) = childrenOf(place.folder).any { it.id == fileId && it.name == place.name }

    override fun move(fileId: String, from: FilePlace, to: FilePlace) {
        val file = childrenOf(from.folder).firstOrNull { it.id == fileId } ?: throw FileGoneException(from.name)
        // Drive itself allows two files of one name.
        if (childrenOf(to.folder).any { it.id != fileId && FilePlace(to.folder, it.name).key == to.key }) {
            throw FileRefusedException("\"${to.name}\" already exists.")
        }
        val moves = from.folder != to.folder
        try {
            drive.updateFile(fileId, to.name.takeIf { it != from.name }, to.folder.takeIf { moves }, from.folder.takeIf { moves })
        } catch (e: DriveApiException) {
            when {
                e.httpCode == 404 -> throw FileGoneException(from.name)
                e.retryable || e.quotaExhausted || e.httpCode == 401 -> throw e
                else -> throw FileRefusedException("\"${from.name}\" can't be changed. ${e.message}")
            }
        }
        childrenOf(from.folder) -= file
        childrenOf(to.folder) += file.copy(name = to.name)
    }
}

/** [errors]: why, by video ID, for each one that didn't get its new name; [stopped]: why the rest wasn't tried. */
data class RenameOutcome(val batch: RenameBatch, val errors: Map<String, String>, val stopped: String? = null)

/**
 * Carries out a [BulkRenamePlan] (FEAT-025): first the journal, then file by file, noting each one, so a crash at any
 * moment can be undone or finished. A file that can't be moved stops only its own video and subtitles, which get their
 * old names back. Blocking; call it on an IO dispatcher.
 */
class BulkRenameExecutor(
    private val journal: RenameUndoJournal,
    private val onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
) {
    fun batchOf(plan: BulkRenamePlan, id: String, kind: StorageKind, title: String, libraryId: String? = null): RenameBatch {
        val videoOf = plan.ops.flatMap { op -> op.companions.map { it.fileId to op.fileId } }.toMap()
        return RenameBatch(id, kind, title, libraryId, plan.steps.map { JournalStep(it.fileId, videoOf[it.fileId] ?: it.fileId, it.from, it.to) })
    }

    /** Applies what is left of [batch]: everything the first time, the rest on "Retry remaining". */
    fun apply(batch: RenameBatch, mover: FileMover): RenameOutcome {
        val run = Run(batch.steps, mover, wasCutShort = !batch.finished) { journal.save(batch.copy(steps = it, finished = false)) }
        run.carryOut()
        val result = batch.copy(steps = run.steps, finished = true)
        journal.save(result)
        return RenameOutcome(result, run.errors, run.stopped)
    }

    /** Takes [batch] back, the last move first. A file that was moved by hand since stays where it is. */
    fun undo(batch: RenameBatch, mover: FileMover): RenameOutcome {
        // What was done has to be done the other way round.
        fun reverse(steps: List<JournalStep>) = steps.asReversed().map { it.copy(from = it.to, to = it.from, done = !it.done) }
        val run = Run(reverse(batch.steps), mover, wasCutShort = !batch.finished) {
            journal.save(batch.copy(steps = reverse(it), finished = false))
        }
        run.carryOut()
        val steps = reverse(run.steps).map { if (it.video in run.gone) it.copy(done = false) else it }
        val result = batch.copy(steps = steps, finished = true, undone = steps.none { it.done })
        journal.save(result)
        return RenameOutcome(result, run.errors, run.stopped)
    }

    private inner class Run(steps: List<JournalStep>, private val mover: FileMover, private val wasCutShort: Boolean, private val save: (List<JournalStep>) -> Unit) {
        val steps = steps.toMutableList()
        val errors = linkedMapOf<String, String>()
        /** Videos with a file that isn't there any more. */
        val gone = mutableSetOf<String>()
        var stopped: String? = null

        fun carryOut() {
            save(steps)
            try {
                if (wasCutShort || mover.knowsFilesById) findMovedAlready()
                val total = steps.size
                for (index in steps.indices) {
                    val step = steps[index]
                    if (step.done || step.video in errors) continue
                    try {
                        mover.move(step.fileId, step.from, step.to)
                        mark(index, true)
                    } catch (e: FileRefusedException) {
                        errors[step.video] = e.message!!
                        if (e is FileGoneException) gone += step.video
                    }
                    onProgress(index + 1, total)
                }
                errors.keys.toList().forEach { putBack(it, mutableSetOf()) }
            } catch (e: IOException) {
                stopped = e.message ?: "The connection was lost."
            }
        }

        /** A move that was made but not noted: the app stopped, or Drive's answer got lost. */
        private fun findMovedAlready() {
            val waiting = mutableSetOf<String>()
            for (index in steps.indices) {
                val step = steps[index]
                if (step.done || step.fileId in waiting) continue // Its first move wasn't made, so neither was this one.
                if (!mover.isAt(step.fileId, step.from) && mover.isAt(step.fileId, step.to)) mark(index, true) else waiting += step.fileId
            }
        }

        /**
         * [video] couldn't get all its new names, so it gets its old ones back; nothing stays under a temporary name.
         * Files that have taken its old places meanwhile (names that were swapped) go back first.
         */
        private fun putBack(video: String, visited: MutableSet<String>) {
            if (!visited.add(video)) return
            for (index in steps.indices.reversed()) {
                val step = steps[index]
                if (step.video != video || !step.done) continue
                steps.indices.filter { steps[it].done && steps[it].video != video && steps[it].to.key == step.from.key }.forEach {
                    val other = steps[it].video
                    putBack(other, visited)
                    errors.putIfAbsent(other, "It swaps names with a file that can't be renamed.")
                }
                try {
                    mover.move(step.fileId, step.to, step.from)
                    mark(index, false)
                } catch (e: FileRefusedException) {
                    errors[video] = "${errors[video].orEmpty()} It is now \"${step.to.name}\".".trim()
                    return
                }
            }
        }

        private fun mark(index: Int, done: Boolean) {
            steps[index] = steps[index].copy(done = done)
            save(steps)
        }
    }
}
