package com.drivecinema.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.core.local.DuplicateCandidate
import com.drivecinema.app.core.local.DuplicateReview
import com.drivecinema.desktop.DesktopScreen
import com.drivecinema.desktop.host.FirewallState
import com.drivecinema.desktop.host.HostStatus
import com.drivecinema.desktop.host.PairedDevice
import com.drivecinema.desktop.importer.AnsweredQuestion
import com.drivecinema.desktop.importer.ImportAnswer
import com.drivecinema.desktop.importer.ImportQuestion
import com.drivecinema.desktop.importer.ImportStatus
import com.drivecinema.desktop.local.FolderKind
import com.drivecinema.desktop.local.LeftOut
import com.drivecinema.desktop.local.LibraryFolder
import com.drivecinema.desktop.local.LocalFolderStatus
import com.drivecinema.desktop.local.LocalFoldersState
import com.drivecinema.desktop.ui.design.DesktopPopups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-030: the Folders page, with the folders of its mockup. */
class FoldersScreenTest : SceneTest() {
    private val films = "C:\\Filmek"
    private val series = "C:\\Sorozatok"
    private var page by mutableStateOf(mockupPage())
    private val done = mutableListOf<String>()
    private val actions = FoldersActions(
        remove = { done += "remove $it" },
        setKind = { path, kind -> done += "$path is $kind" },
        setStream = { path, on -> done += "stream $path $on" },
        setUpload = { path, on, all -> done += "upload $path $on $all" },
        grantWriteAccess = { done += "grant" },
        review = ReviewActions(onAnswer = { key, answer ->
            page = page.copy(answered = page.answered + AnsweredQuestion(mapOf(key to page.questions.getValue(key)), "Uploads as ${answer.label}"), questions = emptyMap())
        }),
        pause = { done += "pause $it" },
        setUploadLimit = { done += "limit $it"; page = page.copy(import = page.import.copy(uploadLimit = it)) },
        retry = { done += "retry $it" },
        cancel = { done += "cancel $it" },
        startPairing = { done += "pair" },
        removeDevice = { done += "forget $it" },
        sameTitle = { key, id -> done += "$key=$id" },
        keepSeparate = { done += it }
    )

    @Composable
    private fun Page() = SettingsScaffold(SettingsPage.FOLDERS, SettingsShellActions(open = {}, back = {}, account = null)) { FoldersScreen(page, actions) }

    private fun showPage() = show(1240, 900) { Page() }

    @Test
    fun theUploadsSpeedIsPickedBesidePause() {
        showPage()
        click("Speed: no limit")
        click("Up to 5 MB/s")
        assertEquals(listOf("limit ${5 * 1024 * 1024}"), done)
        assertTrue(texts().toString(), "Speed: up to 5 MB/s" in texts())
        assertFalse("the menu closes", "Up to 5 MB/s" in texts())
    }

    /** BUG-037. */
    @Test
    fun thePairingPanelSaysWhatIsInTheWay() {
        fun tips(firewall: FirewallState?): List<String> {
            tearDown() // an open dialog left behind would count as open in the next test
            show { PairDialog(HostStatus(pairingPin = "ABC234", homeAddresses = listOf("192.168.1.20")), isStreaming = true, firewall, onNewCode = {}, onClose = {}) }
            return texts().filter { "Windows" in it }
        }
        assertEquals(listOf("Windows may ask about the firewall. Allow Private networks only."), tips(FirewallState.OPEN))
        assertEquals(listOf("Windows blocks devices on this Public network. Set it to Private."), tips(FirewallState.PUBLIC_NETWORK))
        assertEquals(listOf("The Windows firewall blocks DriveCinema. Allow it on Private networks."), tips(FirewallState.APP_BLOCKED))
        assertEquals(emptyList<String>(), tips(null))
    }

    @Test
    fun closingWhileAFileUploadsAsksFirst() {
        val uploading = mockupPage().entries.first()
        show { CloseDialog(uploading, onClose = { done += "close" }, onKeep = { done += "keep" }) }
        assertTrue("It stops now and goes on from 31% the next time you open DriveCinema." in texts())
        click("Keep uploading")
        click("Close")
        assertEquals(listOf("keep", "close"), done)
    }

    @Test
    fun eachFolderSaysWhatIsInItAndHasTwoSwitches() {
        showPage()
        assertTrue(texts().toString(), texts().containsAll(listOf("Films", "Series", films, "1 film ·", "2 left out", "95 episodes ·", "Not connected · uploads wait")))
        click("Stream $films to my devices")
        click("Upload $films to Drive")
        assertEquals("switching off never asks", listOf("stream $films false", "upload $films false false"), done)
        click("2 left out")
        assertTrue("Jumanji Welcome To The Jungle can't be used. Make an .mkv of it." in texts())
    }

    @Test
    fun switchingUploadOnAsksAboutTheVideosAlreadyThere() {
        showPage()
        click("Upload $series to Drive")
        assertTrue("95 episodes are already here" in texts())
        assertTrue("nothing uploads before the answer", done.isEmpty())
        click("Cancel")
        assertFalse(DesktopPopups.isOpen)
        click("Upload $series to Drive")
        click("Upload only new ones")
        click("Upload $series to Drive")
        click("Upload all 95")
        assertEquals(listOf("upload $series true false", "upload $series true true"), done)
    }

    @Test
    fun withoutWriteAccessThePermissionComesFirst() {
        page = page.copy(import = page.import.copy(hasWriteAccess = false))
        showPage()
        assertTrue("Uploads wait for your permission." in texts())
        click("Upload $series to Drive")
        click("Allow uploads to Drive", last = true)
        assertEquals(listOf("grant"), done)
        page = page.copy(import = page.import.copy(hasWriteAccess = true))
        settle()
        assertTrue("95 episodes are already here" in texts())
    }

    @Test
    fun theMenuChangesTheKindAndRemovingAsksFirst() {
        showPage()
        click("More for $films")
        assertTrue(DesktopPopups.isOpen)
        click("Films and series")
        click("More for $films")
        click("Remove from the list")
        assertTrue("the question", DesktopPopups.isOpen)
        assertEquals(listOf("$films is BOTH"), done)
        click("Remove")
        assertEquals("remove $films", done.last())
        assertFalse(DesktopPopups.isOpen)
    }

    @Test
    fun theWhiteBarOpensTheQuestionsAndGoesWithTheLastAnswer() {
        showPage()
        assertTrue("1 file needs your answer" in texts())
        click("Answer")
        assertTrue("Which episode of Solar Opposites is this?" in texts())
        click("Special 3")
        settle()
        assertTrue("All answered" in texts())
        assertFalse("1 file needs your answer" in texts())
        // Asked again, e.g. after Undo elsewhere: the page still works.
        assertTrue(DesktopPopups.isOpen)
    }

    @Test
    fun theUploadCanBePausedAndCancelledAndTheRestIsOneClickAway() {
        page = page.copy(entries = page.entries + entry("r", "Making of.mkv", ImportState.NEEDS_REVIEW).copy(message = "No SxxEyy in the name") + entry("w", "Dune (2021).mkv", ImportState.QUEUED))
        showPage()
        assertTrue(texts().toString(), texts().containsAll(listOf("Jumanji The Next Level (2019)", "31%", "14.7 of 47.3 GB")))
        click("Pause")
        click("Cancel this upload")
        click("1 waiting, 1 to review")
        assertTrue("No SxxEyy in the name" in texts())
        click("Review, Making of.mkv")
        click("Try again")
        assertEquals(listOf("pause true", "cancel j", "retry r"), done)
        page = page.copy(import = page.import.copy(pausedByUser = true), entries = page.entries.map { if (it.importKey == "j") it.copy(state = ImportState.QUEUED) else it })
        settle()
        assertTrue(texts().containsAll(listOf("Paused at 31%", "Resume")))
    }

    @Test
    fun devicesAreRemovedFromTheirPictureAndPairedWithACode() {
        showPage()
        click("TCL 55C6K")
        click("Remove this TV")
        click("Remove")
        assertEquals(listOf("forget tv"), done)
        click("Pair")
        page = page.copy(host = page.host.copy(pairingPin = "K7M2QX"))
        settle()
        assertTrue("Code K 7 M 2 Q X" in descriptions())
        click("Close")

        page = page.copy(folders = page.folders.map { it.copy(stream = false) }, host = page.host.copy(isSharing = false, pairingPin = null))
        settle()
        click("Pair")
        assertTrue("Switch on Stream for a folder first." in texts())
    }

    @Test
    fun aDuplicateIsAnsweredForTheTitleItNames() {
        val episode = DuplicateCandidate("e4", "Night Harbour S02E04", "Night Harbour", "Season 2, episode 4", null)
        page = page.copy(duplicates = listOf(DuplicateReview("file:///D:/x.mkv", "night harbour part 4.mkv", "Series", listOf(episode))))
        showPage()
        assertTrue("Is it the same as Night Harbour S02E04?" in texts())
        click("Yes, same")
        click("No, keep separate")
        assertEquals(listOf("file:///D:/x.mkv=e4", "file:///D:/x.mkv"), done)
    }

    companion object {
        private fun entry(key: String, name: String, state: ImportState) = ImportQueueEntity(key, "D:\\in\\$name", name, 5, 1, null, "root", state)

        /** What the approved mockup shows. */
        fun mockupPage(poster: (String) -> String = { "/$it.jpg" }) = FoldersPage(
            folders = listOf(
                LibraryFolder("C:\\Filmek", FolderKind.FILMS, stream = true, upload = true),
                LibraryFolder("C:\\Sorozatok", FolderKind.SERIES, stream = true),
                LibraryFolder("E:\\Filmek", FolderKind.FILMS, stream = true, upload = true)
            ),
            scan = LocalFoldersState(listOf(
                LocalFolderStatus("C:\\Filmek", true, 1, 1, leftOut = listOf(
                    LeftOut("Sample", "Jumanji The Next Level, a short sample."),
                    LeftOut("Blu-ray disc", "Jumanji Welcome To The Jungle can't be used. Make an .mkv of it.")
                )),
                LocalFolderStatus("C:\\Sorozatok", true, 95, leftOut = listOf(LeftOut("Sample", "Californication, a short sample."))),
                LocalFolderStatus("E:\\Filmek", false)
            )),
            posters = mapOf("C:\\Filmek" to listOf(poster("jum")), "C:\\Sorozatok" to listOf(poster("cal"), poster("sol"))),
            import = ImportStatus(hasWriteAccess = true, libraryName = "Streaming"),
            entries = listOf(
                ImportQueueEntity(
                    "j", "C:\\Filmek\\Jumanji.The.Next.Level.2019.2160p.UHD.BluRay.HYBRID.REMUX.DTS-X.7.1.DoVi-HDR.HEVC.HuN-GOODWILL.mkv", "Jumanji The Next Level (2019).mkv",
                    50_788_000_000, 1, "Films", "root", ImportState.UPLOADING, bytesUploaded = 15_784_000_000
                ),
                entry("s", "Solar.Opposites.S03E12.1080p-VARYG.mkv", ImportState.NEEDS_REVIEW)
            ),
            questions = mapOf("s" to ImportQuestion(
                "Which episode of Solar Opposites is this?", listOf(ImportAnswer("Special 3", "Series", "x", note = "A Sinister Halloween Scary Opposites Solar Special", posterPath = poster("hal"))),
                note = "Season 3 ends at episode 11.", episode = 12, lastEpisode = 11, posterPath = poster("sol")
            )),
            uploadPosters = mapOf("j" to poster("jum")),
            host = HostStatus(isSharing = true, devices = listOf(PairedDevice("tv", "TCL 55C6K", 1, null), PairedDevice("phone", "Google Pixel 9a", 1, null)))
        )
    }
}
