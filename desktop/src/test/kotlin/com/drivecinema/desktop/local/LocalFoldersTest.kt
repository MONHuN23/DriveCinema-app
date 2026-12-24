package com.drivecinema.desktop.local

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.player.PlaybackSelector
import com.drivecinema.desktop.importer.ImportFolderKind
import com.drivecinema.desktop.importer.Recognition
import com.drivecinema.desktop.library.DesktopDatabase
import com.drivecinema.desktop.library.DesktopSettings
import com.drivecinema.desktop.player.DesktopPlayback
import com.drivecinema.desktop.ui.PlaybackRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

class LocalFoldersTest {

    private lateinit var dir: File
    private lateinit var media: File
    private lateinit var db: DriveCinemaDatabase
    private lateinit var settings: DesktopSettings
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("drivecinema-local").toFile()
        media = File(dir, "My Media").apply { mkdirs() }
        // Same layout rules as Drive: Films/..., Series/<Show>/<Season n>/...
        file("Films/Alien (1979).mkv")
        file("Films/Heat (1995)/Heat.1995.1080p.mkv")
        file("Series/Dark (2017)/Season 1/Dark - S01E01.mkv")
        file("Series/Dark (2017)/Season 1/Dark - S01E02.mkv")
        file("Films/.hidden.mkv")
        file("Films/notes.txt")
        db = DesktopDatabase.open(File(dir, "db").apply { mkdirs() })
        settings = DesktopSettings(File(dir, "settings.json"))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        dir.deleteRecursively()
    }

    private fun file(relative: String) = File(media, relative).apply { parentFile.mkdirs(); writeBytes(ByteArray(10)) }

    private fun folders() = LocalFolders(scope, db, settings)

    private suspend fun visibleMovieTitles() = db.mediaDao().getAllMoviesFlow().first().map { it.title }

    @Test
    fun addedFolderJoinsTheLibraryWithTheDriveLayoutRules() = runBlocking {
        val folders = folders()
        assertNull(folders.add(media.toPath()))
        folders.awaitIdle()

        assertEquals(listOf("Alien", "Heat"), visibleMovieTitles())
        assertEquals(listOf("Dark"), db.mediaDao().getAllSeriesFlow().first().map { it.title })
        val status = folders.state.value.folders.single()
        assertEquals(4, status.videoCount)
        assertTrue(status.isAvailable)
        assertEquals(listOf(LibraryFolder(media.absolutePath, FolderKind.BOTH)), settings.folders.value)
    }

    @Test
    fun localCopyOfADriveFilmIsLinkedAndPlayedFirst() = runBlocking {
        db.mediaDao().replaceVisibleLibrary(
            listOf(MediaItemEntity("drive-alien", MediaType.MOVIE, "Alien", year = 1979, parentFolderId = "films")),
            emptyList(), emptyList(), libraryRootId = "driveRoot"
        )
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity("drive-alien", 600_000, 7_000_000))
        val folders = folders()
        folders.add(media.toPath())
        folders.awaitIdle()

        // One title, two copies; the local one plays, from the position watched on Drive.
        assertEquals(1, visibleMovieTitles().count { it == "Alien" })
        assertEquals(1, folders.state.value.folders.single().linkedToDrive)
        val copy = PlaybackSelector(db.mediaSourceDao()).select("drive-alien")!!
        assertEquals(SourceKind.LOCAL, copy.kind)
        assertTrue(copy.sourceKey.startsWith("file:"))
        assertEquals(600_000L, copy.resumePositionMs)

        val request = DesktopPlayback(db, vlcAvailable = { true }, codecsMissing = { false }).resolve("drive-alien", false, proxy = null).request
        assertEquals(PlaybackRequest.Ready(copy.sourceKey, 600_000L), request)
    }

    @Test
    fun removingOrUnpluggingHidesLocalOnlyTitlesButKeepsWatchHistory() = runBlocking {
        val folders = folders()
        folders.add(media.toPath())
        folders.awaitIdle()
        val heatId = db.mediaDao().getAllMovies().first { it.title == "Heat" }.id
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity("progress-key", 1, 2))

        // The drive is unplugged: next start hides its titles and says so.
        media.renameTo(File(dir, "elsewhere"))
        val restarted = folders()
        restarted.scanAll()
        restarted.awaitIdle()
        assertFalse(visibleMovieTitles().contains("Heat"))
        assertFalse(restarted.state.value.folders.single().isAvailable)
        assertNotNull("Catalog rows are never deleted", db.mediaDao().getMediaItemById(heatId))
        assertNotNull(db.playbackProgressDao().getProgress("progress-key"))

        // Plugged in again: back. Then removed from the list: hidden again.
        File(dir, "elsewhere").renameTo(media)
        restarted.scanAll()
        restarted.awaitIdle()
        assertTrue(visibleMovieTitles().contains("Heat"))
        restarted.remove(media.absolutePath)
        restarted.awaitIdle()
        assertFalse(visibleMovieTitles().contains("Heat"))
        assertTrue(settings.folders.value.isEmpty())
    }

    @Test
    fun aShowFolderAddedDirectlyBecomesASeriesWithCleanEpisodeTitles() = runBlocking {
        // Regression (user's library): the show's own folder was added; scene names became "films"
        // and episode titles read "720p VARYG".
        val show = File(dir, "Rick And Morty").apply { mkdirs() }
        (1..3).forEach { File(show, "Rick.and.Morty.The.Anime.S01E0$it.720p-VARYG.mkv").writeBytes(ByteArray(10)) }
        var enriched = 0
        val folders = LocalFolders(scope, db, settings, afterScan = { enriched++ })
        folders.add(show.toPath())
        folders.awaitIdle()

        assertTrue("No episode is shown as a film", visibleMovieTitles().isEmpty())
        val series = db.mediaDao().getAllSeriesFlow().first().single()
        assertEquals("Rick And Morty The Anime", series.title)
        val episodes = db.mediaDao().getEpisodesForSeries(series.id)
        assertEquals(listOf(1, 2, 3), episodes.map { it.episodeNumber })
        assertEquals(listOf("Episode 1", "Episode 2", "Episode 3"), episodes.map { it.title })
        assertEquals("TMDB enrichment runs after the scan", 1, enriched)

        // Entries stored by an older parser are corrected on the next scan (only the app's own local entries).
        db.mediaSourceDao().updateTitle(episodes.first().id, "720p VARYG")
        db.mediaSourceDao().updateSeriesTitle(series.id, "rick and morty the anime")
        folders.scanAll()
        folders.awaitIdle()
        assertEquals("Episode 1", db.mediaDao().getEpisodesForSeries(series.id).first().title)
        assertEquals("Rick And Morty The Anime", db.mediaDao().getSeriesById(series.id)!!.title)
    }

    @Test
    fun invalidFoldersAreRefused() = runBlocking {
        val folders = folders()
        assertEquals("That is not a folder.", folders.add(File(media, "Films/Alien (1979).mkv").toPath()))
        assertNull(folders.add(media.toPath()))
        assertEquals("That folder is already in the list.", folders.add(media.toPath()))
        assertEquals("That folder is inside $media, which is already in the list.", folders.add(File(media, "Films").toPath()))
        assertEquals("$media is inside that folder and already in the list.", folders.add(dir.toPath()))
    }

    @Test
    fun missingLocalFileGivesAClearMessage() = runBlocking {
        val folders = folders()
        folders.add(media.toPath())
        folders.awaitIdle()
        val alien = db.mediaDao().getAllMovies().first { it.title == "Alien" }
        File(media, "Films/Alien (1979).mkv").delete()

        val request = DesktopPlayback(db, vlcAvailable = { true }, codecsMissing = { false }).resolve(alien.id, false, proxy = null).request
        assertTrue(request is PlaybackRequest.Unavailable)
    }

    @Test
    fun fileSystemSourceSkipsHiddenFilesAndUsesFileUris() {
        val folder = LibraryFolder(media.absolutePath)
        val source = FileSystemTreeSource { NamedTree.read(folder, listOf(folder), emptyMap()) }
        val tree = FileSystemTreeSource.treeUriOf(media.toPath())
        assertTrue(tree.startsWith("file:///"))
        val films = source.listChildren(tree, source.listChildren(tree, source.rootDocumentId(tree)).first { it.name == "Films" }.documentId).map { it.name }.sorted()
        assertEquals(listOf("Alien (1979).mkv", "Heat (1995)"), films)
    }

    // ---- FEAT-030: folders of downloads ----

    private fun download(relative: String) = File(dir, relative).apply { parentFile.mkdirs(); writeBytes(ByteArray(10)) }

    private suspend fun until(what: String, check: suspend () -> Boolean) {
        try { withTimeout(10_000) { while (!check()) delay(20) } } catch (e: TimeoutCancellationException) { throw AssertionError("Never happened: $what", e) }
    }

    /** Boss's `C:\Filmek` showed 0 videos: its film is in a release folder, not in one named Films. */
    @Test
    fun aFolderOfDownloadsShowsItsFilmsUnderTheirRealNames() = runBlocking {
        val release = "Jumanji.The.Next.Level.2019.2160p.UHD.BluRay.HYBRID.REMUX.HEVC.HuN-GOODWILL"
        val film = download("Filmek/$release/$release.mkv")
        download("Filmek/$release/Sample/$release.Sample.mkv")
        download("Filmek/Jumanji.Welcome.To.The.Jungle.2017.COMPLETE.UHD.BLURAY-GRP/BDMV/STREAM/00001.m2ts")
        val asked = mutableListOf<String>()
        val folders = LocalFolders(scope, db, settings, recognize = {
            asked += it.file.fileName.toString()
            Recognition.Sure("Films", "Jumanji The Next Level (2019).mkv")
        })
        assertNull(folders.add(File(dir, "Filmek").toPath()))
        until("the film has its real name") { visibleMovieTitles() == listOf("Jumanji The Next Level") && folders.names.isNotEmpty() }
        folders.awaitIdle()

        assertEquals("it is a folder of films", FolderKind.FILMS, settings.folders.value.single().kind)
        val status = folders.state.value.folders.single()
        assertEquals(1 to 1, status.videoCount to status.filmCount)
        assertEquals(listOf("Blu-ray disc", "Sample"), status.leftOut.map { it.title }.sorted())
        folders.scanAll()
        folders.awaitIdle()
        assertEquals("looked up once", listOf(film.name), asked)
        assertTrue("the file keeps its name", film.exists())
    }

    @Test
    fun anUploadedFileAndItsDriveCopyBecomeOneTitle() = runBlocking {
        // BUG-030: the names don't say that they are the same; the queue does.
        val film = download("Filmek/dn-2160p-hun.mkv")
        val folders = folders()
        settings.setFolders(listOf(LibraryFolder(File(dir, "Filmek").path, FolderKind.FILMS)))
        folders.scanAll()
        folders.awaitIdle()
        val own = db.mediaDao().getAllMovies().single()
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity(film.toPath().toUri().toString(), 5, 10))

        db.mediaDao().replaceVisibleLibrary(listOf(MediaItemEntity("drive-dune", MediaType.MOVIE, "Dune: Part One", year = 2021, parentFolderId = "films")), emptyList(), emptyList(), libraryRootId = "driveRoot")
        val key = ImportQueueEntity.keyOf(film.path, film.length(), film.lastModified())
        db.importQueueDao().insert(ImportQueueEntity(key, film.path, "Dune (2021).mkv", film.length(), film.lastModified(), "Films", "driveRoot", ImportState.DONE, driveFileId = "drive-dune"))
        folders.scanAll()
        folders.awaitIdle()
        assertEquals(listOf("Dune: Part One"), visibleMovieTitles())
        assertEquals("drive-dune", db.mediaSourceDao().sourceItemId(film.toPath().toUri().toString()))
        assertEquals("its progress counts for the title", 5L, db.mediaSourceDao().getLatestProgressForItem("drive-dune")!!.positionMs)

        // The user said they are two titles: it stays so.
        folders.keepSeparate(film.toPath().toUri().toString())
        folders.awaitIdle() // the new queue row may have started a scan of its own
        db.mediaSourceDao().relinkSource(film.toPath().toUri().toString(), own.id)
        db.mediaDao().insertMediaItem(db.mediaDao().getMediaItemById("drive-dune")!!.copy(title = "Dune"))
        folders.scanAll()
        folders.awaitIdle()
        assertEquals(own.id, db.mediaSourceDao().sourceItemId(film.toPath().toUri().toString()))
    }

    /** What was indexed as a film, or under a release's name, moves to its show; the item and its progress stay. */
    @Test
    fun anotherKindOrANewNameKeepsTheItemAndItsProgress() = runBlocking {
        val file = download("TV/Some.Show.S02.1080p.WEB-GRP/sshow203.mkv")
        val path = File(dir, "TV").path
        settings.setFolders(listOf(LibraryFolder(path, FolderKind.FILMS)))
        val folders = LocalFolders(scope, db, settings, recognize = { if (it.kind == ImportFolderKind.MOVIES) Recognition.Unreachable else Recognition.Sure("Series/The Real Show (2020)/Season 02", "The Real Show S02E03.mkv") })
        folders.scanAll()
        folders.awaitIdle()
        val id = db.mediaDao().getAllMovies().single().id
        val source = file.toPath().toUri().toString()
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity(source, 5, 10))

        folders.setKind(path, FolderKind.SERIES)
        until("the episode is in its real show") { db.mediaDao().getAllSeriesFlow().first().map { it.title } == listOf("The Real Show") }
        val episode = db.mediaDao().getMediaItemById(id)!!
        assertEquals(listOf(MediaType.EPISODE, 2, 3), listOf(episode.type, episode.seasonNumber, episode.episodeNumber))
        assertEquals("The Real Show", db.mediaDao().getSeriesById(episode.seriesId!!)!!.title)
        assertTrue(visibleMovieTitles().isEmpty())
        assertEquals(5L, db.mediaSourceDao().getLatestProgressForItem(id)!!.positionMs)
    }

    /** IMP-009: many changes, one scan now and one after the pause. */
    @Test
    fun changedFilesAppearByThemselvesWithoutScanningAllTheTime() = runBlocking {
        settings.setFolders(listOf(LibraryFolder(media.absolutePath)))
        var scans = 0
        val folders = LocalFolders(scope, db, settings, afterScan = { scans++ }, autoScanEveryMs = 400)
        folders.scanAll()
        folders.awaitIdle()
        file("Films/Dune (2021).mkv")
        repeat(20) { folders.filesChanged(media.absolutePath) }
        until("the new film") { "Dune" in visibleMovieTitles() }
        File(media, "Films/Dune (2021).mkv").delete()
        repeat(20) { folders.filesChanged(media.absolutePath) }
        until("the deleted film is gone") { "Dune" !in visibleMovieTitles() }
        delay(600)
        assertTrue("$scans scans", scans in 3..4)
    }
}
