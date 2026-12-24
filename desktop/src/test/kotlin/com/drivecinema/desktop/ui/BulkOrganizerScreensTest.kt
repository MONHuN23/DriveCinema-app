package com.drivecinema.desktop.ui

import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.FolderCheck
import com.drivecinema.app.core.metadata.Identification
import com.drivecinema.app.core.metadata.IdentificationDecision
import com.drivecinema.app.core.metadata.MatchEvidence
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.metadata.TmdbSeason
import com.drivecinema.app.core.naming.BulkRenameState
import com.drivecinema.app.core.naming.FilePlace
import com.drivecinema.app.core.naming.NamingGuideState
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.core.naming.StoredFile
import com.drivecinema.desktop.naming.JournalStep
import com.drivecinema.desktop.naming.OrganizeAction
import com.drivecinema.desktop.naming.OrganizeResult
import com.drivecinema.desktop.naming.OrganizerState
import com.drivecinema.desktop.naming.RenameBatch
import com.drivecinema.desktop.naming.SeriesFiles
import com.drivecinema.desktop.naming.SeriesPlace
import com.drivecinema.desktop.naming.StorageKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-025: nothing is renamed without the confirmation, and what needs a decision comes first. */
class BulkOrganizerScreensTest : SceneTest() {
    private val applied = mutableListOf<OrganizeAction>()
    private val show = TmdbMetadata(1, "Night Harbour", null, null, null, 2021)
    private val lowWater = TmdbEpisode(1, 1, "Low Water")
    private val lampRoom = TmdbEpisode(1, 2, "The Lamp Room")

    /** One sure file and one the app can't tell, on Drive or on the PC. */
    private fun preview(kind: StorageKind = StorageKind.LOCAL): OrganizerState {
        val root = if (kind == StorageKind.LOCAL) java.nio.file.Path.of("Night Harbour (2021)").toAbsolutePath().toString() else "show"
        val sure = CandidateFile("a", "night.harbour.101.mkv", root)
        val unsure = CandidateFile("b", "lamp.mkv", root)
        val place = SeriesPlace(kind, root, "Night Harbour (2021)", emptyList(), listOf(sure, unsure).map { StoredFile(it.id, FilePlace(root, it.name)) })
        val ready = BulkRenameState.Ready(
            show,
            Identification(
                listOf(
                    IdentificationDecision(sure, listOf(lowWater), setOf(MatchEvidence.PARSED_SEASON_EPISODE), FolderCheck.Suggestion(lowWater, "Season 01", "Night Harbour S01E01.mkv"), true),
                    IdentificationDecision(unsure, emptyList(), emptySet(), null, false)
                ),
                missing = listOf(lampRoom), hungarianTitles = mapOf(lowWater.key to "Apály", lampRoom.key to "A lámpaszoba")
            ),
            checked = setOf("a")
        )
        return OrganizerState(
            source = SeriesFiles(kind, root, "Night Harbour (2021)", listOf(sure, unsure)), show = show, files = ready, place = place,
            plan = ready.plan(place.stored, "1", place::targetFolder), uploadFolder = "Series/Night Harbour (2021)"
        )
    }

    private fun helper(state: OrganizerState, actions: BulkOrganizerActions, drive: DriveFolders? = null) = show(height = 1200) {
        NamingHelperScreen(NamingGuideState(), emptyList(), DesktopNamingHelperActions(), drive = drive, organizer = state, organizerActions = actions)
    }

    @Test
    fun theHelperTakesFilesAndOffersTheUndo() {
        val pressed = mutableListOf<String>()
        val step = JournalStep("a", "a", FilePlace("x", "a"), FilePlace("x", "b"))
        val last = RenameBatch("1", StorageKind.LOCAL, "Night Harbour", steps = listOf(step.copy(done = true), step.copy(fileId = "b", video = "b")), finished = true)
        helper(
            OrganizerState(last = last, result = OrganizeResult("1 file renamed, 1 wasn't", "Night Harbour (2021)", listOf("b.mkv" to "Another program has it open."), batchId = "1")),
            BulkOrganizerActions(addFiles = { pressed += "files" }, addFolder = { pressed += "folder" }, retryRemaining = { pressed += "retry" }, undoLast = { pressed += "undo" })
        )
        assertTrue(texts().containsAll(listOf("1 file renamed, 1 wasn't", "b.mkv", "Another program has it open.")))
        assertFalse("one card for the batch", "Last renamed: Night Harbour" in texts())
        click("Add files")
        click("Add folder")
        click("Retry this one")
        click("Undo")
        assertEquals("the undo asks first", listOf("files", "folder", "retry"), pressed)
        click("Undo", last = true)
        assertEquals("undo", pressed.last())

        // An upload can't be undone: the button is the older batch's, which still has a file to rename.
        scene?.close()
        helper(OrganizerState(last = last, result = OrganizeResult("2 files on the way to Drive", "Night Harbour (2021)")), BulkOrganizerActions())
        val texts = texts()
        assertTrue(texts.indexOf("2 files on the way to Drive") < texts.indexOf("Last renamed: Night Harbour"))
        assertTrue(texts.indexOf("Last renamed: Night Harbour") < texts.indexOf("Undo"))
    }

    /** Boss: the result goes away by itself, but not the undo, and not what went wrong. */
    @Test
    fun aDoneResultGoesAwayAndLeavesASmallUndo() {
        val step = JournalStep("a", "a", FilePlace("x", "a"), FilePlace("x", "b"), done = true)
        val last = RenameBatch("1", StorageKind.LOCAL, "Night Harbour", steps = listOf(step), finished = true)
        var undone = false
        fun closes(result: OrganizeResult): Boolean {
            val closed = java.util.concurrent.CountDownLatch(1)
            show { OrganizerLastBatch(OrganizerState(last = last, result = result), BulkOrganizerActions(close = { closed.countDown() }), doneMs = 50) }
            return closed.await(1, java.util.concurrent.TimeUnit.SECONDS).also { scene?.close() }
        }
        assertTrue(closes(OrganizeResult("1 file renamed", batchId = "1")))
        assertFalse(closes(OrganizeResult("0 files renamed, 1 wasn't", errors = listOf("a" to "Open."), batchId = "1")))

        helper(OrganizerState(last = last), BulkOrganizerActions(undoLast = { undone = true }))
        assertFalse("Last renamed: Night Harbour" in texts())
        click("Undo last rename")
        assertFalse("the undo asks first", undone)
        click("Undo")
        assertTrue(undone)
    }

    /** The names found get the room; the folder is still one click away. */
    @Test
    fun aSearchMakesTheDropCardAButton() {
        var added = 0
        show {
            NamingHelperScreen(NamingGuideState(query = "night", seriesResults = emptyList()), emptyList(), DesktopNamingHelperActions(), organizerActions = BulkOrganizerActions(addFolder = { added++ }))
        }
        assertFalse("Rename a whole folder" in texts())
        click("Rename a folder")
        assertEquals(1, added)
    }

    @Test
    fun theUnsureFileComesFirstAndApplyAsksOnceMore() {
        helper(preview(), BulkOrganizerActions(apply = { applied += it }))
        val texts = texts()
        assertTrue(texts.indexOf("lamp.mkv") < texts.indexOf("night.harbour.101.mkv"))
        assertTrue(texts.containsAll(listOf("1 to decide", "1 recognised", "Season 01", "Night Harbour S01E01.mkv", "S01E01", "Low Water · Apály", "Number in the name")))
        assertTrue("1 file is undecided and will keep its old name." in texts)

        click("Rename 1 file")
        assertTrue("nothing before the answer", applied.isEmpty())
        click("Rename 1 file", last = true)
        assertEquals(listOf(OrganizeAction.RENAME), applied)
    }

    @Test
    fun anEpisodeAndASeasonAreGivenByHand() {
        val picked = mutableListOf<Pair<String, List<TmdbEpisode>?>>()
        val seasons = mutableListOf<Int?>()
        helper(preview(), BulkOrganizerActions(pick = { id, e -> picked += id to e }, setSeason = { seasons += it }, seasons = { listOf(TmdbSeason(1, "Season 1", episodeCount = 2)) }, episodes = { Result.success(listOf(lowWater, lampRoom)) }))
        click("Season 1")
        assertEquals(listOf<Int?>(1), seasons)
        click("S01E02 · The Lamp Room")
        assertEquals("the only missing episode is offered", listOf("b" to listOf(lampRoom)), picked.toList())
        click("Pick the episode of night.harbour.101.mkv")
        assertTrue(texts().containsAll(listOf("Low Water · Apály", "The Lamp Room · A lámpaszoba", "missing")))
        click("The Lamp Room · A lámpaszoba", last = true)
        assertEquals("a" to listOf(lampRoom), picked.last())
    }

    /** The answers stay after one is chosen, and a second click takes it back. */
    @Test
    fun anAnsweredQuestionStaysWithItsAnswers() {
        val picked = mutableListOf<List<TmdbEpisode>?>()
        val salt = TmdbEpisode(2, 1, "Salt")
        val state = preview()
        val ready = state.files as BulkRenameState.Ready
        val (sure, unsure) = ready.identification.decisions
        val asked = unsure.copy(evidence = setOf(MatchEvidence.AMBIGUOUS_SEASON), alternatives = listOf(lampRoom, salt))
        val answered = IdentificationDecision(unsure.file, listOf(salt), setOf(MatchEvidence.USER_PICKED), FolderCheck.Suggestion(salt, "Season 02", "Night Harbour S02E01.mkv"), true)
        val files = ready.copy(identification = ready.identification.copy(decisions = listOf(sure, answered)), checked = setOf("a", "b"))
        helper(
            state.copy(files = files, asked = mapOf("b" to asked), plan = files.plan(state.place!!.stored, "1", state.place!!::targetFolder)),
            BulkOrganizerActions(pick = { _, episodes -> picked += episodes })
        )
        assertTrue(texts().containsAll(listOf("All decided", "Season 1 or season 2?", "Season 02/Night Harbour S02E01.mkv", "Rename 2 files", "1 recognised")))
        click("S01E02 · The Lamp Room")
        click("S02E01 · Salt")
        assertEquals(listOf(listOf(lampRoom), null), picked.toList())
    }

    /** FEAT-026: hidden without VLC, and over before anything is renamed. */
    @Test
    fun aFilePlaysInItsRowUntilTheQuestion() {
        helper(preview(), BulkOrganizerActions())
        assertFalse("Preview 5 seconds" in texts())

        val log = mutableListOf<String>()
        helper(preview(), BulkOrganizerActions(preview = { file, onPicture ->
            log += file.name
            try {
                onPicture(androidx.compose.runtime.mutableStateOf(androidx.compose.ui.graphics.ImageBitmap(16, 9)))
                kotlinx.coroutines.awaitCancellation()
            } finally {
                log += "stopped"
            }
        }))
        click("Play 5 seconds of lamp.mkv")
        assertEquals(listOf("lamp.mkv"), log)
        click("Pick the episode of night.harbour.101.mkv")
        click("Play 5 seconds of night.harbour.101.mkv")
        assertEquals(listOf("lamp.mkv", "stopped", "night.harbour.101.mkv"), log)
        click("Rename 1 file")
        assertEquals("stopped", log.last())
        assertEquals(4, log.size)
    }

    @Test
    fun whatIsLookedIntoAndWhyNot() {
        helper(preview().copy(looking = 3 to 12, notice = "OpenSubtitles asks for a pause."), BulkOrganizerActions())
        assertTrue("Looking into the unclear files: 3 of 12" in texts())
        assertTrue("OpenSubtitles asks for a pause." in texts())
    }

    @Test
    fun anUploadNeedsTheDriveLibraryAndItsPermission() {
        var asked = 0
        val drive = DriveFolders(mayWrite = false, requestAccess = { onGranted -> asked++; onGranted() }, create = { "" })
        helper(preview(), BulkOrganizerActions(apply = { applied += it }), drive)
        click("Upload to Drive")
        click("Allow changes on Drive")
        assertEquals(1, asked)
        click("Upload 1 file", last = true)
        assertEquals(listOf(OrganizeAction.UPLOAD), applied)
    }

    @Test
    fun theCheckOpensTheSamePreviewForDriveAndForThisPc() {
        var fixes = 0
        show(height = 1200) { NamingCheckScreen("Night Harbour", NamingFixtures.check, DesktopNamingCheckActions(fixNames = { fixes++ }), isLocal = true, organizerActions = BulkOrganizerActions()) }
        assertTrue(NamingTexts.LOCAL_MISSING_STATUS in texts())
        assertFalse(NamingTexts.MISSING_STATUS in texts())
        click(NamingTexts.FIX_NAMES)
        assertEquals(1, fixes)

        scene?.close()
        val drive = DriveFolders(mayWrite = true, create = { "" })
        show(height = 1200) { NamingCheckScreen("Night Harbour", NamingFixtures.check, DesktopNamingCheckActions(), drive = drive, organizer = preview(StorageKind.DRIVE), organizerActions = BulkOrganizerActions(apply = { applied += it })) }
        assertFalse("no local choices for Drive files", "Rename and upload" in texts())
        click("Rename 1 file")
        click("Rename 1 file", last = true)
        assertEquals(listOf(OrganizeAction.RENAME), applied)
    }

    @Test
    fun withoutTheOrganizerTheCheckStaysReadOnly() {
        show { NamingCheckScreen("Night Harbour", NamingFixtures.check, DesktopNamingCheckActions()) }
        assertFalse(NamingTexts.FIX_NAMES in texts())
        assertTrue(NamingTexts.FIX_HELP in texts())
    }
}
