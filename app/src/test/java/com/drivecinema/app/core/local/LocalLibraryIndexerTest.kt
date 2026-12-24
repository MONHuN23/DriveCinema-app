package com.drivecinema.app.core.local

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.metadata.TmdbClient
import com.drivecinema.app.core.sync.DriveLibrarySyncEngine
import com.drivecinema.app.core.sync.FolderQueueCrawler
import com.drivecinema.app.ui.player.PlaybackResolver
import com.drivecinema.app.ui.player.PlaybackSource
import com.drivecinema.app.ui.player.ResolvedPlayback
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task C.4 phase 2: local folders join the unified catalog without ever losing data or watch history. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LocalLibraryIndexerTest {

    private lateinit var db: DriveCinemaDatabase
    private val tree = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMovies")
    private lateinit var fake: FakeDocumentTree
    private lateinit var indexer: LocalLibraryIndexer

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DriveCinemaDatabase::class.java).allowMainThreadQueries().build()
        fake = FakeDocumentTree()
        indexer = LocalLibraryIndexer(db, LocalLibraryCrawler(fake))
    }

    @After
    fun tearDown() = db.close()

    private val mediaDao get() = db.mediaDao()
    private val sourceDao get() = db.mediaSourceDao()

    private suspend fun driveMovies(vararg movies: MediaItemEntity) =
        mediaDao.replaceVisibleLibrary(movies.toList(), emptyList(), emptyList(), libraryRootId = "driveRoot")

    private fun movie(id: String, title: String, year: Int?) =
        MediaItemEntity(id = id, type = MediaType.MOVIE, title = title, year = year, parentFolderId = "films")

    private suspend fun visibleMovies() = mediaDao.getAllMoviesFlow().first()
    private fun localKey(path: String) = fake.documentUri(tree.toString(), "root:$path")

    @Test
    fun localOnlyFilmsBecomeVisibleTitlesWithLocalSources() = runBlocking {
        fake.file("Films/Arrival (2016).mkv")

        val result = indexer.indexFolder(tree)

        assertEquals(LocalIndexResult(videosFound = 1, linkedToExisting = 0, addedAsNew = 1, possibleDuplicates = 0, films = 1), result)
        val item = visibleMovies().single()
        assertEquals("Arrival", item.title)
        assertTrue(item.id.startsWith(LocalLibraryIndexer.LOCAL_ID_PREFIX))
        val source = sourceDao.getSourcesForItem(item.id).single()
        assertEquals(SourceKind.LOCAL, source.kind)
        assertEquals(tree.toString(), source.libraryRootId)
        assertEquals(localKey("Films/Arrival (2016).mkv"), source.sourceKey)
    }

    @Test
    fun exactTitleAndYearLinksToTheDriveTitleAndPlaysLocally() = runBlocking {
        driveMovies(movie("drive_dune", "Dune Part Two", 2024))
        fake.file("Films/Dune.Part.Two.2024.1080p.mkv")

        val result = indexer.indexFolder(tree)

        assertEquals(1, result.linkedToExisting)
        assertEquals(listOf("drive_dune"), visibleMovies().map { it.id })
        val resolved = PlaybackResolver(sourceDao).resolve("drive_dune") as ResolvedPlayback.Playable
        assertEquals(PlaybackSource.Local(localKey("Films/Dune.Part.Two.2024.1080p.mkv")), resolved.source)
    }

    @Test
    fun titleWithoutYearIsAddedSeparatelyAndQueuedForReview() = runBlocking {
        driveMovies(movie("drive_dune", "Dune", 2021))
        fake.file("Films/Dune.mkv")

        val result = indexer.indexFolder(tree)

        assertEquals(1, result.possibleDuplicates)
        assertEquals(2, visibleMovies().size)
        val pending = sourceDao.getPendingMatches().single()
        assertEquals(localKey("Films/Dune.mkv"), pending.sourceKey)
        assertEquals("drive_dune", pending.candidateItemIds)
    }

    @Test
    fun twoPossibleDriveTitlesAreNeverGuessed() = runBlocking {
        driveMovies(movie("a", "Hamlet", 1996), movie("b", "Hamlet", 1996))
        fake.file("Films/Hamlet (1996).mkv")

        val result = indexer.indexFolder(tree)

        assertEquals(0, result.linkedToExisting)
        assertEquals(1, result.possibleDuplicates)
        assertEquals(setOf("a", "b"), sourceDao.getPendingMatches().single().candidateItemIds.split(',').toSet())
    }

    @Test
    fun differentYearIsADifferentFilm() = runBlocking {
        driveMovies(movie("dune84", "Dune", 1984))
        fake.file("Films/Dune (2021).mkv")

        val result = indexer.indexFolder(tree)

        assertEquals(LocalIndexResult(1, 0, 1, 0, films = 1), result)
    }

    @Test
    fun episodesJoinTheExistingDriveShow() = runBlocking {
        mediaDao.replaceVisibleLibrary(
            emptyList(),
            listOf(SeriesEntity(id = "bb", title = "Breaking Bad")),
            listOf(
                MediaItemEntity(id = "bb_s01e01", type = MediaType.EPISODE, title = "Pilot", parentFolderId = "s1",
                    seriesId = "bb", seasonNumber = 1, episodeNumber = 1)
            ),
            libraryRootId = "driveRoot"
        )
        fake.file("Series/Breaking Bad/Season 01/Breaking Bad - S01E01.mkv")
            .file("Series/Breaking Bad/Season 01/Breaking Bad - S01E02.mkv")

        val result = indexer.indexFolder(tree)

        assertEquals(1, result.linkedToExisting)
        assertEquals(1, result.addedAsNew)
        val episodes = mediaDao.getEpisodesForSeries("bb")
        assertEquals(listOf(1, 2), episodes.map { it.episodeNumber })
        assertEquals(listOf("bb"), mediaDao.getAllSeriesFlow().first().map { it.id })
    }

    @Test
    fun rescanKeepsLinksAndRemovedFilesAreHiddenNotDeleted() = runBlocking {
        fake.file("Films/Arrival (2016).mkv").file("Films/Heat (1995).mkv")
        indexer.indexFolder(tree)
        val heatId = visibleMovies().single { it.title == "Heat" }.id
        db.playbackProgressDao().saveProgress(
            PlaybackProgressEntity(localKey("Films/Heat (1995).mkv"), positionMs = 42_000L, durationMs = 6_000_000L)
        )

        fake.remove("Films/Heat (1995).mkv")
        indexer.indexFolder(tree)

        assertEquals(listOf("Arrival"), visibleMovies().map { it.title })
        assertNotNull("Hidden, never deleted", mediaDao.getMediaItemById(heatId))
        assertFalse(sourceDao.getSourcesForItem(heatId).single().isAvailable)
        assertEquals(42_000L, db.playbackProgressDao().getProgress(localKey("Films/Heat (1995).mkv"))!!.positionMs)

        fake.file("Films/Heat (1995).mkv")
        indexer.indexFolder(tree)
        assertEquals(setOf("Arrival", "Heat"), visibleMovies().map { it.title }.toSet())
        assertEquals("Same title id comes back", heatId, visibleMovies().single { it.title == "Heat" }.id)
    }

    @Test
    fun emptyOrFailedScansNeverHideTheLibrary() = runBlocking {
        fake.file("Films/Arrival (2016).mkv")
        indexer.indexFolder(tree)

        val emptyIndexer = LocalLibraryIndexer(db, LocalLibraryCrawler(FakeDocumentTree()))
        assertEquals(0, emptyIndexer.indexFolder(tree).videosFound)
        assertEquals(1, visibleMovies().size)

        fake.failingFolders += "root:Films/"
        try {
            indexer.indexFolder(tree)
        } catch (_: IllegalStateException) {
        }
        assertEquals(1, visibleMovies().size)
    }

    @Test
    fun removingAFolderRetiresOnlyItsCopies() = runBlocking {
        driveMovies(movie("drive_heat", "Heat", 1995))
        fake.file("Films/Heat (1995).mkv").file("Films/Arrival (2016).mkv")
        indexer.indexFolder(tree)

        indexer.retireUnsavedFolders(emptyList())

        assertEquals("Drive copy keeps the merged title visible", listOf("drive_heat"), visibleMovies().map { it.id })
        val resolved = PlaybackResolver(sourceDao).resolve("drive_heat") as ResolvedPlayback.Playable
        assertEquals(PlaybackSource.Drive("drive_heat"), resolved.source)
    }

    @Test
    fun driveFolderSwitchNeverHidesLocalTitles() = runBlocking {
        fake.file("Films/Arrival (2016).mkv")
        indexer.indexFolder(tree)

        driveMovies(movie("other", "Other", 2000))

        assertEquals(setOf("Arrival", "Other"), visibleMovies().map { it.title }.toSet())
    }

    @Test
    fun confirmingADuplicateMergesAndCombinesProgress() = runBlocking {
        driveMovies(movie("drive_dune", "Dune", 2021))
        fake.file("Films/Dune.mkv")
        indexer.indexFolder(tree)
        val key = localKey("Films/Dune.mkv")
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity("drive_dune", 10_000L, 9_000_000L, lastWatchedAt = 1L))
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity(key, 70_000L, 9_000_000L, lastWatchedAt = 2L))

        val review = DuplicateReviews.load(sourceDao, db.mediaDao()).single()
        assertEquals("Dune.mkv", review.fileName)
        assertEquals("Films", review.folder)
        assertEquals("Dune (2021)", review.candidates.single().label)

        sourceDao.confirmSameTitle(review.sourceKey, "drive_dune")

        assertEquals(listOf("drive_dune"), visibleMovies().map { it.id })
        assertTrue(sourceDao.getPendingMatches().isEmpty())
        val resolved = PlaybackResolver(sourceDao).resolve("drive_dune") as ResolvedPlayback.Playable
        assertEquals(PlaybackSource.Local(key), resolved.source)
        assertEquals("Resumes from the most recent copy", 70_000L, resolved.resumePositionMs)
        assertEquals(10_000L, db.playbackProgressDao().getProgress("drive_dune")!!.positionMs)
    }

    @Test
    fun keepingSeparateOnlyClearsTheQuestion() = runBlocking {
        driveMovies(movie("drive_dune", "Dune", 2021))
        fake.file("Films/Dune.mkv")
        indexer.indexFolder(tree)

        sourceDao.deletePendingMatch(localKey("Films/Dune.mkv"))
        indexer.indexFolder(tree)

        assertTrue("Known sources are not re-queued on rescan", sourceDao.getPendingMatches().isEmpty())
        assertEquals(2, visibleMovies().size)
    }

    /** FEAT-020: the folder's name links a copy to its Drive title, whatever the file is called. */
    @Test
    fun aFilmFolderNamesTheCopyInIt() = runBlocking {
        driveMovies(movie("drive_ted", "Ted", 2012))
        fake.file("Films/Ted (2012)/xyz-final.mkv")

        assertEquals(1, indexer.indexFolder(tree).linkedToExisting)
        assertEquals(listOf("drive_ted"), visibleMovies().map { it.id })
    }

    /** FEAT-020: a film indexed by its file name before is matched again by its folder; its watch history stays. */
    @Test
    fun aFilmReadDifferentlyNowIsMatchedAgainAndKeepsItsProgress() = runBlocking {
        fake.file("Films/Ted (2012)/xyz-final.mkv").file("Films/Heat (1995).mkv")
        indexer.indexFolder(tree)
        val key = localKey("Films/Ted (2012)/xyz-final.mkv")
        val id = LocalLibraryIndexer.localId(key)
        // As an older version left it: the file's name, with a wrong match.
        mediaDao.insertMediaItem(mediaDao.getMediaItemById(id)!!.copy(title = "Xyz Final", year = null, tmdbId = 7, posterPath = "/wrong.jpg"))
        val heatId = LocalLibraryIndexer.localId(localKey("Films/Heat (1995).mkv"))
        mediaDao.insertMediaItem(mediaDao.getMediaItemById(heatId)!!.copy(tmdbId = 949, posterPath = "/heat.jpg"))
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity(key, 5_000, 10_000, false, 1))

        indexer.indexFolder(tree)

        val ted = mediaDao.getMediaItemById(id)!!
        assertEquals("Ted" to 2012, ted.title to ted.year)
        assertEquals(null, ted.tmdbId)
        assertFalse(ted.isDeleted)
        assertEquals(5_000L, sourceDao.getLatestProgressForItem(id)?.positionMs)
        assertEquals("an unchanged film keeps its match", 949, mediaDao.getMediaItemById(heatId)!!.tmdbId)
    }

    /** FEAT-021: an episode an older version read as episode 1 gets its number, and TMDB is asked again; progress stays. */
    @Test
    fun anEpisodeReadDifferentlyNowIsRenumberedAndKeepsItsProgress() = runBlocking {
        fake.file("Series/Dark/Season 01/s01sdsndns05.mkv").file("Series/Dark/Season 01/Dark S01E02.mkv")
        indexer.indexFolder(tree)
        val key = localKey("Series/Dark/Season 01/s01sdsndns05.mkv")
        val id = LocalLibraryIndexer.localId(key)
        val stored = mediaDao.getMediaItemById(id)!!
        assertEquals(5, stored.episodeNumber)
        // As an older version left it, matched on TMDB as episode 1.
        mediaDao.insertMediaItem(stored.copy(episodeNumber = 1, title = "Secrets", overview = "Episode 1's", backdropPath = "/1.jpg"))
        val series = mediaDao.getSeriesById(stored.seriesId!!)!!
        mediaDao.insertSingleSeries(series.copy(tmdbId = 70523, posterPath = "/dark.jpg"))
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity(key, 5_000, 10_000, false, 1))

        indexer.indexFolder(tree)

        val renumbered = mediaDao.getMediaItemById(id)!!
        assertEquals(5, renumbered.episodeNumber)
        assertEquals("Episode 5", renumbered.title)
        assertEquals(null, renumbered.overview)
        assertFalse(renumbered.isDeleted)
        assertEquals(series.copy(tmdbId = null, posterPath = "/dark.jpg"), mediaDao.getSeriesById(series.id))
        assertEquals(5_000L, sourceDao.getLatestProgressForItem(id)?.positionMs)
    }

    /** BUG-021: every scan put "Episode 2" back over TMDB's title, and nothing asked TMDB again. */
    @Test
    fun aRescanKeepsTheEpisodeTitleFromTmdb() = runBlocking {
        fake.file("Series/Dark/Season 01/Dark S01E02.mkv")
        indexer.indexFolder(tree)
        val id = LocalLibraryIndexer.localId(localKey("Series/Dark/Season 01/Dark S01E02.mkv"))
        mediaDao.insertMediaItem(mediaDao.getMediaItemById(id)!!.copy(title = "Lies", overview = "Jonas."))

        indexer.indexFolder(tree)

        assertEquals("Lies", mediaDao.getMediaItemById(id)!!.title)
    }

    /** BUG-032: a new local season of a series matched earlier kept "Episode 1", without picture or description. */
    @Test
    fun newLocalEpisodesOfAMatchedSeriesAreAskedForOnce() = runBlocking {
        val show = SeriesEntity("show", "Solar Opposites", year = 2020, tmdbId = 97645, posterPath = "/p.jpg", originalLanguage = "en")
        val pilot = MediaItemEntity("d1", MediaType.EPISODE, "Pilot", parentFolderId = "s1", seriesId = "show", seasonNumber = 1, episodeNumber = 1, overview = "They land.")
        mediaDao.replaceVisibleLibrary(emptyList(), listOf(show), listOf(pilot), libraryRootId = "driveRoot")
        mediaDao.insertSingleSeries(show)
        mediaDao.insertMediaItem(pilot)
        fake.file("Series/Solar Opposites/Season 03/Solar Opposites S03E01.mkv")
        val key = localKey("Series/Solar Opposites/Season 03/Solar Opposites S03E01.mkv")
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity(key, 5_000, 10_000, false, 1))
        val tmdb = MockWebServer()
        tmdb.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl!!.encodedPath) {
                "/3/search/tv" -> MockResponse().setBody("""{"results":[{"id":97645,"name":"Solar Opposites","first_air_date":"2020-05-08","poster_path":"/p.jpg","original_language":"en"}]}""")
                "/3/tv/97645/season/3" -> MockResponse().setBody("""{"episodes":[{"episode_number":1,"name":"The Extremity Triangulator","overview":"Korvo.","still_path":"/s3.jpg"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        tmdb.start()
        try {
            val engine = DriveLibrarySyncEngine(
                FolderQueueCrawler(), mediaDao, db.syncMetadataDao(),
                TmdbClient(apiKey = "test-key", baseUrl = tmdb.url("/3").toString())
            )
            indexer.indexFolder(tree)
            assertEquals("/p.jpg", mediaDao.getSeriesById("show")!!.posterPath)
            engine.enrichExistingCatalog()

            val episode = mediaDao.getMediaItemById(LocalLibraryIndexer.localId(key))!!
            assertEquals(listOf("The Extremity Triangulator", "Korvo.", "/s3.jpg"), listOf(episode.title, episode.overview, episode.backdropPath))
            assertEquals("Pilot", mediaDao.getMediaItemById("d1")!!.title)
            assertEquals(97645, mediaDao.getSeriesById("show")!!.tmdbId)
            assertEquals(5_000L, sourceDao.getLatestProgressForItem(episode.id)?.positionMs)

            val asked = tmdb.requestCount
            indexer.indexFolder(tree)
            engine.enrichExistingCatalog()
            assertEquals("a scan without new episodes asks nothing", asked, tmdb.requestCount)
        } finally {
            tmdb.shutdown()
        }
    }
}
