package com.drivecinema.desktop.naming

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.metadata.MatchEvidence
import com.drivecinema.app.core.metadata.OpenSubtitlesClient
import com.drivecinema.app.core.metadata.TmdbClient
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.naming.BulkRenameState
import com.drivecinema.desktop.auth.DesktopOAuthConfig
import com.drivecinema.desktop.auth.DesktopTokenProvider
import com.drivecinema.desktop.auth.GoogleOAuth
import com.drivecinema.desktop.auth.OAuthTokenClient
import com.drivecinema.desktop.importer.FakeDrive
import com.drivecinema.desktop.importer.ImportQueue
import com.drivecinema.desktop.library.DesktopDatabase
import com.drivecinema.desktop.library.DesktopSettings
import com.drivecinema.desktop.local.LocalFolders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path

/** FEAT-025 from the dropped files to the renamed ones and back, with a small TMDB that knows one show, "Night Harbour". */
class DesktopBulkOrganizerTest {
    private val tmdbServer = MockWebServer()
    private val drive = FakeDrive()
    private val openSubtitles = MockWebServer()
    private var key: String? = null
    private lateinit var dir: File
    private lateinit var media: Path
    private lateinit var db: DriveCinemaDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var folders: LocalFolders
    private lateinit var queue: ImportQueue
    private lateinit var organizer: DesktopBulkOrganizer

    @Before
    fun setUp() {
        tmdbServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                val query = url.queryParameter("query").orEmpty().lowercase()
                return when (url.encodedPath) {
                    "/search/tv" -> json(if ("harbour" in query) """{"results":[{"id":1,"name":"Night Harbour","original_name":"Night Harbour","first_air_date":"2021-01-01","genre_ids":[18]}]}""" else """{"results":[]}""")
                    "/tv/1" -> json("""{"id":1,"name":"Night Harbour","seasons":[{"season_number":1,"name":"Season 1","episode_count":3},{"season_number":2,"name":"Season 2","episode_count":3}]}""")
                    "/tv/1/season/1" -> json(episodes(1, "Low Water", "The Lamp Room", "Salt"))
                    "/tv/1/season/2" -> json(episodes(2, "Undertow", "Fog Signal", "Slack Tide"))
                    "/tv/1/episode_groups" -> json("""{"results":[]}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        tmdbServer.start()
        dir = Files.createTempDirectory("drivecinema-organizer").toFile()
        media = Files.createDirectories(dir.toPath().resolve("Media"))
        db = DesktopDatabase.open(File(dir, "db").apply { mkdirs() })
        val settings = DesktopSettings(File(dir, "settings.json"))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        folders = LocalFolders(scope, db, settings)
        queue = ImportQueue(scope, db, settings, driveFor = { drive.client() }, runLoop = false)
        val tmdb = TmdbClient(apiKey = "k", baseUrl = tmdbServer.url("/").toString().trimEnd('/'))
        organizer = DesktopBulkOrganizer(scope, tmdb, RenameUndoJournal(File(dir, "journal")), queue, folders, db,
            clues = FileClues(queue::openDrive, OpenSubtitlesClient(OpenSubtitlesClient.httpClient("1"), { key }, openSubtitles.url("/api/v1").toString(), pauseMs = 0)))
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        drive.close()
        openSubtitles.shutdown()
        tmdbServer.shutdown()
        dir.deleteRecursively()
    }

    private fun json(body: String) = MockResponse().setBody(body)

    private fun episodes(season: Int, vararg names: String) = names.withIndex().joinToString(",", """{"episodes":[""", "]}") { (i, name) ->
        """{"season_number":$season,"episode_number":${i + 1},"name":"$name","air_date":"202$season-01-0${i + 1}"}"""
    }

    private fun write(relative: String): Path = media.resolve(relative).also { Files.createDirectories(it.parent); Files.write(it, relative.toByteArray()) }

    private fun tree(root: Path = media) = Files.walk(root).use { files ->
        files.filter { Files.isRegularFile(it) }.toList().map { root.relativize(it).toString().replace('\\', '/') }.toSet()
    }

    private suspend fun waitFor(what: (OrganizerState) -> Boolean) = withTimeout(15_000) { organizer.state.first(what) }

    private suspend fun preview() = waitFor { it.plan != null || it.error != null }

    private suspend fun attach() {
        val granted = "${GoogleOAuth.DRIVE_READONLY_SCOPE} ${GoogleOAuth.DRIVE_SCOPE}"
        queue.attach(DesktopTokenProvider(OAuthTokenClient(DesktopOAuthConfig("c", "s")), "1//r", "ya29.test", Long.MAX_VALUE, grantedScope = granted), "lib", "Streaming")
        withTimeout(5_000) { queue.status.first { it.hasWriteAccess != null } }
    }

    @Test
    fun aDroppedFolderIsOnlyPreviewedAndRenamedAfterTheConfirmation() = runBlocking {
        write("Series/Night Harbour/S1/night.harbour.s01e01.720p.mkv")
        write("Series/Night Harbour/S1/night.harbour.s01e01.720p.hu.srt")
        write("Series/Night Harbour/behind the scenes.mkv")
        val before = tree()
        organizer.open(listOf(media.resolve("Series/Night Harbour")))
        val state = preview()
        assertEquals("Night Harbour", state.show?.title)
        assertEquals("nothing changes on a drop", before, tree())
        assertEquals("only what the app isn't sure of is asked", listOf("behind the scenes.mkv"), state.asked.values.map { it.file.name })

        organizer.apply(OrganizeAction.RENAME)
        val done = waitFor { it.result != null }
        assertTrue(done.result!!.errors.isEmpty())
        assertEquals("1 file renamed" to "Night Harbour (2021), with 1 subtitle", done.result!!.message to done.result!!.about)
        assertEquals("the undo is this batch's", done.last!!.id, done.result!!.batchId)
        assertEquals(
            setOf("Series/Night Harbour/S1/Night Harbour S01E01.mkv", "Series/Night Harbour/S1/Night Harbour S01E01.hu.srt", "Series/Night Harbour/behind the scenes.mkv"),
            tree()
        )
        organizer.undoLast()
        assertEquals("The old names are back", waitFor { it.result != null && it.last == null }.result!!.message)
        assertEquals(before, tree())
    }

    @Test
    fun looseDownloadsGoIntoAFolderTheAppFinds() = runBlocking {
        val file = write("Downloads/Night.Harbour.S02E01.1080p.mkv")
        write("Downloads/invoice.pdf")
        organizer.open(listOf(file))
        preview()
        organizer.apply(OrganizeAction.RENAME)
        waitFor { it.result != null }
        assertEquals(setOf("Downloads/Night Harbour (2021)/Season 02/Night Harbour S02E01.mkv", "Downloads/invoice.pdf"), tree())
    }

    /** The file was watched as S01E01 and is really S02E01: what was watched goes with it, and its row isn't touched. */
    @Test
    fun watchHistoryFollowsARenamedFileAndComesBackWithTheUndo() = runBlocking {
        val file = write("Series/Night Harbour/Season 01/Night Harbour S01E01.mkv")
        folders.add(media)
        folders.awaitIdle()
        val sources = db.mediaSourceDao()
        val key = file.toUri().toString()
        val firstItem = sources.sourceItemId(key)!!
        val watched = PlaybackProgressEntity(key, 600_000, 1_200_000, lastWatchedAt = 5)
        db.playbackProgressDao().saveProgress(watched)

        organizer.open(listOf(media.resolve("Series/Night Harbour")))
        preview()
        organizer.pick(file.toString(), organizer.episodes(2).getOrThrow().take(1))
        waitFor { s -> s.plan?.ops?.any { it.to.name == "Night Harbour S02E01.mkv" } == true }
        organizer.apply(OrganizeAction.RENAME)
        waitFor { it.result != null }

        val renamed = media.resolve("Series/Night Harbour/Season 02/Night Harbour S02E01.mkv")
        val newItem = sources.sourceItemId(renamed.toUri().toString())!!
        assertNotEquals(firstItem, newItem)
        assertEquals(600_000L, sources.getLatestProgressForItem(newItem)?.positionMs)
        assertNull("not both episodes", sources.getLatestProgressForItem(firstItem))
        assertEquals("the stored row is as it was", watched, db.playbackProgressDao().getProgress(key))

        organizer.undoLast()
        waitFor { it.result != null && it.last == null }
        assertEquals(600_000L, sources.getLatestProgressForItem(firstItem)?.positionMs)
        assertEquals(watched, db.playbackProgressDao().getProgress(key))
    }

    /** An MKV of [size] bytes that has only a title in its header. */
    private fun mkv(title: String, size: Int = 200_000): ByteArray {
        fun element(id: Long, data: ByteArray): ByteArray =
            id.toString(16).chunked(2).map { it.toInt(16).toByte() }.toByteArray() + ByteBuffer.allocate(8).putLong(data.size.toLong() or (1L shl 56)).array() + data
        val header = element(0x1A45DFA3, ByteArray(4)) + element(0x18538067, element(0x1549A966, element(0x7BA9, title.toByteArray())))
        return header + ByteArray(size - header.size) { (it % 251).toByte() }
    }

    private suspend fun decided(name: String, what: (com.drivecinema.app.core.metadata.IdentificationDecision) -> Boolean) = waitFor { state ->
        state.plan != null && state.looking == null &&
            (state.files as? BulkRenameState.Ready)?.identification?.decisions.orEmpty().any { it.file.name == name && what(it) }
    }

    /** FEAT-026: no numbers or titles in the names, only in the header and in the subtitles. */
    @Test
    fun meaninglessNamesAreReadFromTheFilesThemselves() = runBlocking {
        Files.write(write("Series/Night Harbour/VID_0001.mkv"), mkv("Fog Signal"))
        Files.write(write("Series/Night Harbour/Disc1_t03.mkv"), mkv("Encoded by somebody"))
        Files.write(write("Series/Night Harbour/Disc1_t03.en.srt"), "1\n00:00:09,000 --> 00:00:11,000\nThe Lamp Room\n".toByteArray())
        organizer.open(listOf(media.resolve("Series/Night Harbour")))
        decided("VID_0001.mkv") { it.episodes.singleOrNull()?.key == 2 to 2 && MatchEvidence.CONTAINER_TAG in it.evidence && !it.autoChecked }
        val state = decided("Disc1_t03.mkv") { it.episodes.singleOrNull()?.key == 1 to 2 && MatchEvidence.SUBTITLE_TEXT_CUE in it.evidence }
        assertEquals("nothing is ticked by itself", emptySet<String>(), (state.files as BulkRenameState.Ready).checked)
        assertEquals("without a key nothing is asked", 0, openSubtitles.requestCount)
    }

    @Test
    fun openSubtitlesIsAskedOnlyAboutTheUnclearFiles() = runBlocking {
        key = "test-key"
        openSubtitles.enqueue(json("""{"data":[{"attributes":{"moviehash_match":true,"feature_details":{"parent_tmdb_id":1,"season_number":2,"episode_number":3}}}]}"""))
        Files.write(write("Series/Night Harbour/a7f9c2d1.mkv"), mkv("x"))
        Files.write(write("Series/Night Harbour/Season 01/Night Harbour S01E01.mkv"), mkv("y"))
        organizer.open(listOf(media.resolve("Series/Night Harbour")))
        decided("a7f9c2d1.mkv") { it.episodes.singleOrNull()?.key == 2 to 3 && MatchEvidence.OPENSUBTITLES_HASH in it.evidence && !it.autoChecked }
        assertEquals(1, openSubtitles.requestCount)

        openSubtitles.enqueue(MockResponse().setResponseCode(403))
        organizer.close()
        organizer.open(listOf(media.resolve("Series/Night Harbour")))
        assertTrue(waitFor { it.notice != null }.notice!!.contains("didn't accept your key"))
    }

    /** On Drive only small parts are read, and only of the files that need it. */
    @Test
    fun driveFilesAreReadInSmallParts() = runBlocking {
        drive.folder("Series", "lib", id = "series")
        attach()
        val show = drive.folder("Night Harbour", "series")
        val unclear = drive.file("VID_0001.mkv", show, mkv("Slack Tide", size = 3_000_000))
        drive.file("Night Harbour S01E01.mkv", show, mkv("Low Water"))
        organizer.openDriveSeries(show, { "Night Harbour" }, TmdbMetadata(1, "Night Harbour", null, null, null, 2021))
        decided("VID_0001.mkv") { it.episodes.singleOrNull()?.key == 2 to 3 }
        assertEquals(listOf(0..65535), drive.ranges)
        assertEquals(setOf("GET /drive/v3/files/$unclear"), drive.calls.filter { it.startsWith("GET /drive/v3/files/") }.toSet())
        assertFalse(drive.calls.any { it.startsWith("PATCH") || it.startsWith("DELETE") })
    }

    @Test
    fun anUploadTakesTheNewNameAndLeavesTheFile() = runBlocking {
        drive.folder("Series", "lib", id = "series")
        attach()
        val file = write("Downloads/Night.Harbour.S02E01.1080p.mkv")
        organizer.open(listOf(file))
        preview()
        organizer.apply(OrganizeAction.UPLOAD)
        waitFor { it.result != null }
        val entry = db.importQueueDao().observeAll().first().single()
        assertEquals("Series/Night Harbour (2021)/Season 02" to "Night Harbour S02E01.mkv", entry.targetFolderPath to entry.fileName)
        assertTrue(Files.exists(file))
    }

    @Test
    fun onDriveTheSeasonFolderIsCreatedAndTheFileMoved() = runBlocking {
        val show = drive.folder("Night Harbour (2021)", "series", id = "show")
        drive.file("night harbour 1x02.mkv", show, ByteArray(1))
        drive.file("night harbour 1x02.srt", show, ByteArray(1))
        attach()
        val tmdbShow = com.drivecinema.app.core.metadata.TmdbMetadata(1, "Night Harbour", null, null, null, 2021)
        organizer.openDriveSeries(show, { "Night Harbour (2021)" }, tmdbShow)
        val plan = preview().plan!!
        assertEquals(1, plan.ops.size)
        assertFalse("the preview only reads", drive.calls.any { !it.startsWith("GET") })

        organizer.apply(OrganizeAction.RENAME)
        assertTrue(waitFor { it.result != null }.result!!.errors.isEmpty())
        val season = drive.childrenOf(show).single()
        assertEquals("Season 01", season.name)
        assertEquals(setOf("Night Harbour S01E02.mkv", "Night Harbour S01E02.srt"), drive.childrenOf(season.id).map { it.name }.toSet())
        assertFalse(drive.calls.any { it.startsWith("DELETE") })
    }

    @Test
    fun filesOfTwoFoldersAreRefusedWithAReason() = runBlocking {
        organizer.open(listOf(write("A/a s01e01.mkv"), write("B/b s01e01.mkv")))
        assertTrue(preview().error!!.contains("one series folder"))
    }
}
