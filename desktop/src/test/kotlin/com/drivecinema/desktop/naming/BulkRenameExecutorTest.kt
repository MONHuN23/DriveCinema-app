package com.drivecinema.desktop.naming

import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.FolderCheck
import com.drivecinema.app.core.metadata.IdentificationDecision
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.naming.BulkRenamePlan
import com.drivecinema.app.core.naming.FilePlace
import com.drivecinema.desktop.importer.FakeDrive
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** FEAT-025: a batch does all it can, leaves no file half renamed, never replaces one, and can be taken back. */
class BulkRenameExecutorTest {
    private lateinit var dir: File
    private lateinit var show: Path
    private lateinit var journal: RenameUndoJournal

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("drivecinema-rename").toFile()
        show = Files.createDirectories(dir.toPath().resolve("Ted (2024)"))
        journal = RenameUndoJournal(File(dir, "journal"))
    }

    @After
    fun tearDown() { dir.deleteRecursively() }

    /** Files whose content is their first name, so a mix-up shows. */
    private fun write(vararg names: String) = names.forEach { name ->
        val file = show.resolve(name)
        Files.createDirectories(file.parent)
        Files.write(file, name.toByteArray())
    }

    private fun tree(): Map<String, String> = Files.walk(show).use { files ->
        files.filter { Files.isRegularFile(it) }.toList().associate { show.relativize(it).toString().replace('\\', '/') to String(Files.readAllBytes(it)) }
    }

    /** Moves [names] (old to "Season 01/new" or "new"). */
    private fun batch(vararg names: Pair<String, String>): RenameBatch {
        val sources = names.map { (from, _) -> show.resolve(from) }
        val place = LocalSeriesFiles.place(show, sources.map { it.parent }.distinct())
        val decisions = names.map { (from, to) ->
            val path = show.resolve(from)
            val target = FolderCheck.Suggestion(TmdbEpisode(1, 1, ""), to.substringBeforeLast('/', "").ifEmpty { null }, to.substringAfterLast('/'))
            IdentificationDecision(CandidateFile(path.toString(), path.fileName.toString(), path.parent.toString()), listOf(target.episode), emptySet(), target, true)
        }
        val id = journal.newId()
        return BulkRenameExecutor(journal).batchOf(BulkRenamePlan.of(decisions, place.stored, id, place::targetFolder), id, StorageKind.LOCAL, "Ted")
    }

    /** Refuses to move the files [locked] by name, as Windows does while a player has them open. */
    private class Locking(private val locked: Set<String>, private val real: FileMover = LocalFileMover()) : FileMover by real {
        override fun move(fileId: String, from: FilePlace, to: FilePlace) {
            if (from.name in locked) throw FileRefusedException("\"${from.name}\" is open.")
            real.move(fileId, from, to)
        }
    }

    private val executor get() = BulkRenameExecutor(journal)

    @Test
    fun renamesMovesAndTakesTheSubtitlesAlongThenPutsAllBack() {
        write("a.mkv", "a.hu.srt", "notes.txt")
        val before = tree()
        val done = executor.apply(batch("a.mkv" to "Season 01/Ted S01E01.mkv"), LocalFileMover())
        assertTrue(done.errors.isEmpty())
        assertEquals(mapOf("Season 01/Ted S01E01.mkv" to "a.mkv", "Season 01/Ted S01E01.hu.srt" to "a.hu.srt", "notes.txt" to "notes.txt"), tree())

        val undone = executor.undo(journal.latest()!!, LocalFileMover())
        assertTrue(undone.batch.undone)
        assertEquals(before, tree())
        assertNull("nothing left to undo", journal.latest())
    }

    @Test
    fun swappedNamesAndNewCapitalsWork() {
        write("1.mkv", "2.mkv", "ted s01e03.mkv")
        val batch = batch("1.mkv" to "2.mkv", "2.mkv" to "1.mkv", "ted s01e03.mkv" to "Ted S01E03.mkv")
        assertTrue(executor.apply(batch, LocalFileMover()).errors.isEmpty())
        assertEquals(mapOf("2.mkv" to "1.mkv", "1.mkv" to "2.mkv", "Ted S01E03.mkv" to "ted s01e03.mkv"), tree())
        executor.undo(journal.latest()!!, LocalFileMover())
        assertEquals(setOf("1.mkv" to "1.mkv", "2.mkv" to "2.mkv", "ted s01e03.mkv" to "ted s01e03.mkv"), tree().toList().toSet())
    }

    @Test
    fun aLockedFileStopsOnlyItsOwnVideoAndCanBeRetried() {
        write("a.mkv", "b.mkv", "b.srt", "c.mkv")
        val batch = batch("a.mkv" to "Ted S01E01.mkv", "b.mkv" to "Ted S01E02.mkv", "c.mkv" to "Ted S01E03.mkv")
        val outcome = executor.apply(batch, Locking(setOf("b.srt")))
        assertEquals(listOf(show.resolve("b.mkv").toString()), outcome.errors.keys.toList())
        assertEquals("the video goes back to its subtitle", setOf("Ted S01E01.mkv", "b.mkv", "b.srt", "Ted S01E03.mkv"), tree().keys)
        assertEquals(1, outcome.batch.remaining)

        assertTrue(executor.apply(outcome.batch, LocalFileMover()).errors.isEmpty())
        assertEquals(setOf("Ted S01E01.mkv", "Ted S01E02.mkv", "Ted S01E02.srt", "Ted S01E03.mkv"), tree().keys)
    }

    @Test
    fun aBrokenSwapLeavesNoTemporaryNameWhicheverFileIsLocked() {
        for (locked in listOf("1.mkv", "2.mkv", "3.mkv")) {
            write("1.mkv", "2.mkv", "3.mkv")
            val outcome = executor.apply(batch("1.mkv" to "2.mkv", "2.mkv" to "3.mkv", "3.mkv" to "1.mkv"), Locking(setOf(locked)))
            assertEquals(locked, mapOf("1.mkv" to "1.mkv", "2.mkv" to "2.mkv", "3.mkv" to "3.mkv"), tree())
            assertTrue(locked, outcome.errors.isNotEmpty())
        }
    }

    @Test
    fun aNameTakenSinceThePreviewIsNeverReplaced() {
        write("a.mkv")
        val batch = batch("a.mkv" to "Ted S01E01.mkv")
        write("Ted S01E01.mkv")
        assertEquals(1, executor.apply(batch, LocalFileMover()).errors.size)
        assertEquals(mapOf("a.mkv" to "a.mkv", "Ted S01E01.mkv" to "Ted S01E01.mkv"), tree())
    }

    @Test
    fun undoLeavesAFileMovedByHandWhereItIs() {
        write("a.mkv", "b.mkv")
        executor.apply(batch("a.mkv" to "Ted S01E01.mkv", "b.mkv" to "Ted S01E02.mkv"), LocalFileMover())
        Files.move(show.resolve("Ted S01E01.mkv"), show.resolve("mine.mkv"))
        val outcome = executor.undo(journal.latest()!!, LocalFileMover())
        assertEquals(setOf("mine.mkv", "b.mkv"), tree().keys)
        assertEquals(1, outcome.errors.size)
        assertTrue("it can't be undone later either", outcome.batch.undone)
    }

    /** The app was killed after a move, before it was noted: the journal says one step less than the disk. */
    @Test
    fun aBatchCutShortIsFinishedOrUndoneFromWhatIsOnTheDisk() {
        for (finish in listOf(true, false)) {
            write("1.mkv", "2.mkv")
            val batch = batch("1.mkv" to "2.mkv", "2.mkv" to "1.mkv")
            journal.save(batch)
            val first = batch.steps.first()
            Files.move(LocalFileMover.pathOf(first.from), LocalFileMover.pathOf(first.to))
            val found = journal.latest()!!
            assertFalse(found.finished)
            if (finish) executor.apply(found, LocalFileMover()) else {
                // An undo first learns what was done.
                executor.apply(found, LocalFileMover())
                executor.undo(journal.latest()!!, LocalFileMover())
            }
            assertEquals(if (finish) mapOf("2.mkv" to "1.mkv", "1.mkv" to "2.mkv") else mapOf("1.mkv" to "1.mkv", "2.mkv" to "2.mkv"), tree())
            show.toFile().listFiles()!!.forEach { it.delete() }
        }
    }

    @Test
    fun onDriveALostConnectionStopsTheBatchAndRetryGoesOn() {
        FakeDrive().use { drive ->
            val root = drive.folder("Ted (2024)", id = "show")
            val season = drive.folder("Season 01", root)
            val a = drive.file("a.mkv", root, ByteArray(1))
            val b = drive.file("b.mkv", root, ByteArray(1))
            val steps = listOf(a to 1, b to 2).map { (id, n) ->
                JournalStep(id, id, FilePlace(root, drive.items.first { it.id == id }.name), FilePlace(season, "Ted S01E0$n.mkv"))
            }
            drive.failures += "PATCH /drive/v3/files/$b" to MockResponse().setResponseCode(429)
            val stopped = executor.apply(RenameBatch("1", StorageKind.DRIVE, "Ted", "lib", steps), DriveFileMover(drive.client()))
            assertNotNull(stopped.stopped)
            assertEquals(1, stopped.batch.remaining)
            assertEquals(listOf("Ted S01E01.mkv"), drive.childrenOf(season).map { it.name })

            assertNull(executor.apply(stopped.batch, DriveFileMover(drive.client())).stopped)
            assertEquals(setOf("Ted S01E01.mkv", "Ted S01E02.mkv"), drive.childrenOf(season).map { it.name }.toSet())
            executor.undo(journal.latest()!!, DriveFileMover(drive.client()))
            assertEquals(setOf("Season 01", "a.mkv", "b.mkv"), drive.childrenOf(root).map { it.name }.toSet())
            assertFalse(drive.calls.any { it.startsWith("DELETE") })
        }
    }

    @Test
    fun onDriveATakenNameIsRefusedAlthoughDriveWouldAllowIt() {
        FakeDrive().use { drive ->
            val a = drive.file("a.mkv", "show", ByteArray(1))
            drive.file("ted s01e01.mkv", "show", ByteArray(1))
            val step = JournalStep(a, a, FilePlace("show", "a.mkv"), FilePlace("show", "Ted S01E01.mkv"))
            val outcome = executor.apply(RenameBatch("1", StorageKind.DRIVE, "Ted", "lib", listOf(step)), DriveFileMover(drive.client()))
            assertEquals(1, outcome.errors.size)
            assertTrue(drive.calls.none { it.startsWith("PATCH") })
        }
    }
}
