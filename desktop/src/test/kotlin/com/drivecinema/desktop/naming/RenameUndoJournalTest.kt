package com.drivecinema.desktop.naming

import com.drivecinema.app.core.naming.FilePlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RenameUndoJournalTest {
    @get:Rule val folder = TemporaryFolder()

    private fun batch(id: String, kind: StorageKind = StorageKind.LOCAL, library: String? = null) = RenameBatch(
        id, kind, "Őrült nők", library,
        listOf(JournalStep("f", "f", FilePlace("C:\\Sorozat", "ő \"1\".mkv"), FilePlace("C:\\Sorozat\\Season 01", "Ő S01E01.mkv"), done = true)),
        finished = true, historyLinks = listOf(HistoryLink("file:///x", "local:1", "local:2"))
    )

    @Test
    fun aBatchIsReadBackAsItWasAlsoByANewInstance() {
        RenameUndoJournal(folder.root).save(batch("5"))
        assertEquals(batch("5"), RenameUndoJournal(folder.root).latest())
        assertEquals("no half-written file stays", listOf("5.json"), folder.root.list()!!.toList())
    }

    @Test
    fun theNewestBatchThatFitsAndIsNotUndoneIsTheLast() {
        val journal = RenameUndoJournal(folder.root)
        assertNull(journal.latest())
        journal.save(batch("1"))
        journal.save(batch("2", StorageKind.DRIVE, "lib"))
        journal.save(batch("3").copy(undone = true))
        File(folder.root, "4.json").writeText("{ broken")
        assertEquals("2", journal.latest()?.id)
        assertEquals("another library's batch is left out", "1", journal.latest { it.libraryId == null }?.id)
    }

    @Test
    fun onlyTheLastTwentyAreKept() {
        val journal = RenameUndoJournal(folder.root)
        val ids = (1..25).map { journal.newId(now = 1_000).also { id -> journal.save(batch(id)) } }
        assertEquals("IDs grow even within one millisecond", ids.sorted(), ids)
        assertEquals(ids.takeLast(20).map { "$it.json" }.toSet(), folder.root.list()!!.toSet())
        assertTrue(journal.latest()!!.id == ids.last())
    }
}
