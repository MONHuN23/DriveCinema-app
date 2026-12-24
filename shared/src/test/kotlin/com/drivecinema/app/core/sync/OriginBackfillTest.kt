package com.drivecinema.app.core.sync

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.metadata.TmdbClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

/** FEAT-001, FEAT-017: matched titles get their origin and collection once, without repeating or losing anything. */
class OriginBackfillTest {

    private lateinit var dir: File
    private lateinit var db: DriveCinemaDatabase
    private val tmdb = MockWebServer()
    private val paths = CopyOnWriteArrayList<String>()

    /** The answer per path; a path not in it is a 404. */
    @Volatile private var answer: (String) -> MockResponse? = { null }

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("drivecinema-origin").toFile()
        db = Room.databaseBuilder<DriveCinemaDatabase>(name = File(dir, "origin.db").absolutePath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        tmdb.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath.removePrefix("/3")
                paths += path
                return answer(path) ?: MockResponse().setResponseCode(404)
            }
        }
        tmdb.start()
    }

    @After
    fun tearDown() {
        tmdb.shutdown()
        db.close()
        dir.deleteRecursively()
    }

    private fun engine(apiKey: String? = "test-key") = DriveLibrarySyncEngine(
        crawler = FolderQueueCrawler(),
        mediaDao = db.mediaDao(),
        syncMetadataDao = db.syncMetadataDao(),
        tmdbClient = TmdbClient(apiKey = apiKey, baseUrl = tmdb.url("/3").toString().removeSuffix("/"))
    )

    private fun json(body: String) = MockResponse().setBody(body)

    private suspend fun addFilm(tmdbId: Int, runtimeSeconds: Int? = null) = db.mediaDao().insertMediaItem(
        MediaItemEntity(
            id = "film-$tmdbId", type = MediaType.MOVIE, title = "Film $tmdbId", parentFolderId = "films", tmdbId = tmdbId,
            posterPath = "/p.jpg", runtimeSeconds = runtimeSeconds
        )
    )

    private suspend fun film(tmdbId: Int) = db.mediaDao().getMediaItemById("film-$tmdbId")!!

    private suspend fun addSeries(id: String, tmdbId: Int, deleted: Boolean = false) {
        db.mediaDao().insertSingleSeries(SeriesEntity(id = id, title = id, tmdbId = tmdbId))
        db.mediaDao().insertMediaItem(
            MediaItemEntity(
                id = "$id-e1", type = MediaType.EPISODE, title = "E1", parentFolderId = id, seriesId = id,
                seasonNumber = 1, episodeNumber = 1, isDeleted = deleted
            )
        )
    }

    private suspend fun noLanguageRows() = db.syncMetadataDao().getKeysWithPrefix(DriveLibrarySyncEngine.TMDB_NO_LANGUAGE_PREFIX)

    @Test
    fun matchedTitlesGetTheirOriginOnce() = runBlocking {
        addFilm(1)
        addFilm(2, runtimeSeconds = 60)
        addSeries("show", 3)
        addSeries("hidden", 4, deleted = true)
        val progress = PlaybackProgressEntity(mediaItemId = "film-1", positionMs = 5_000, durationMs = 9_000, lastWatchedAt = 1)
        db.playbackProgressDao().saveProgress(progress)
        answer = { path ->
            if (path.startsWith("/movie/")) json("""{"id":1,"original_language":"ja","origin_country":["JP"],"runtime":100}""")
            else json("""{"id":3,"original_language":"en","origin_country":["US","JP"]}""")
        }

        engine().enrichExistingCatalog()
        engine().enrichExistingCatalog() // the next app start

        assertEquals(listOf("/movie/1", "/movie/2", "/tv/3"), paths.sorted())
        assertEquals("ja", film(1).originalLanguage)
        assertEquals("JP", film(1).originCountry)
        assertEquals(6_000, film(1).runtimeSeconds)
        assertEquals("the rest of the row stays", "/p.jpg", film(1).posterPath)
        assertEquals("a known runtime stays", 60, film(2).runtimeSeconds)
        val show = db.mediaDao().getSeriesById("show")!!
        assertEquals("en", show.originalLanguage)
        assertEquals("US,JP", show.originCountry)
        assertEquals(progress, db.playbackProgressDao().getProgress("film-1"))
    }

    @Test
    fun aTitleWithoutALanguageIsAskedOnceUntilItsMatchChanges() = runBlocking {
        addFilm(1)
        answer = { json("""{"id":1,"original_language":null,"origin_country":["FR"]}""") }

        repeat(3) { engine().enrichExistingCatalog() }
        assertEquals(1, paths.size)
        assertNull(film(1).originalLanguage)
        assertEquals("FR", film(1).originCountry)

        db.mediaDao().insertMediaItem(film(1).copy(tmdbId = 9))
        engine().enrichExistingCatalog()
        assertEquals(listOf("/movie/1", "/movie/9"), paths)
    }

    @Test
    fun anHttpErrorIsNotNoLanguage() = runBlocking {
        addFilm(1)
        addFilm(2)
        answer = { path -> if (path == "/movie/1") MockResponse().setResponseCode(500) else json("""{"id":2,"original_language":"en"}""") }

        engine().enrichExistingCatalog()
        assertEquals(emptyList<String>(), noLanguageRows())
        assertEquals("one failing title doesn't hold up the others", "en", film(2).originalLanguage)

        answer = { json("""{"id":1,"original_language":"ja"}""") }
        engine().enrichExistingCatalog()
        assertEquals("ja", film(1).originalLanguage)
    }

    @Test
    fun tooManyRequestsEndsThePass() = runBlocking {
        addFilm(1)
        addFilm(2)
        answer = { MockResponse().setResponseCode(429) }
        assertTrue(engine().enrichExistingCatalog().isSuccess)
        assertEquals(1, paths.size)
        assertEquals(emptyList<String>(), noLanguageRows())
    }

    @Test
    fun aPassIsBoundedAndTheNextOneContinues() = runBlocking {
        val limit = DriveLibrarySyncEngine.DETAILS_BACKFILL_LIMIT
        for (id in 1..limit + 5) addFilm(id)
        answer = { json("""{"id":1,"original_language":"en"}""") }
        engine().enrichExistingCatalog()
        assertEquals(limit, paths.size)
        engine().enrichExistingCatalog()
        assertEquals(limit + 5, paths.distinct().size)
        assertEquals(limit + 5, paths.size)
    }

    @Test
    fun withoutAKeyNothingIsAskedOrRemembered() = runBlocking {
        addFilm(1)
        for (noKey in listOf(null, "")) engine(noKey).enrichExistingCatalog()
        assertEquals(0, paths.size)
        assertEquals(emptyList<String>(), db.syncMetadataDao().getKeysWithPrefix(""))
    }

    @Test
    fun aCancelledPassKeepsWhatItHasAndTheNextOneContinues() = runBlocking {
        for (id in 1..3) addFilm(id)
        val secondAsked = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        answer = { path ->
            if (paths.size == 2) {
                secondAsked.complete(Unit)
                release.await()
            }
            json("""{"id":1,"original_language":"en"}""")
        }
        val pass = launch(Dispatchers.Default) { engine().enrichExistingCatalog() }
        secondAsked.await()
        pass.cancel()
        release.countDown()
        pass.cancelAndJoin()

        assertEquals("nothing is asked after the cancellation", 2, paths.size)
        assertEquals(1, (1..3).count { film(it).originalLanguage == "en" })
        assertEquals(emptyList<String>(), noLanguageRows())

        engine().enrichExistingCatalog()
        assertEquals(3, (1..3).count { film(it).originalLanguage == "en" })
    }

    @Test
    fun aNewFilmGetsItsDetailsInTheSamePass() = runBlocking {
        db.mediaDao().insertMediaItem(MediaItemEntity(id = "new", type = MediaType.MOVIE, title = "New", parentFolderId = "films"))
        answer = { path ->
            if (path == "/movie/5") json("""{"id":5,"runtime":90,"release_date":"2001-02-03"}""")
            else json("""{"results":[{"id":5,"title":"New","original_language":"ja"}]}""")
        }
        repeat(2) { engine().enrichExistingCatalog() }
        assertEquals(listOf("/search/movie", "/movie/5"), paths)
        val film = db.mediaDao().getMediaItemById("new")!!
        assertEquals("the search's language stays when the details have none", "ja", film.originalLanguage)
        assertEquals("2001-02-03", film.releaseDate)
        assertEquals(5_400, film.runtimeSeconds)
    }

    @Test
    fun filmsGetTheirCollectionAndItsDescriptionOnce() = runBlocking {
        for (id in 1..4) addFilm(id)
        fun details(id: Int, collection: String) = json("""{"id":$id,"original_language":"en","belongs_to_collection":$collection}""")
        answer = { path ->
            when (path) {
                "/movie/1", "/movie/2" -> details(1, """{"id":10,"name":"Matrix","poster_path":"/m.jpg"}""")
                "/movie/3" -> details(3, """{"id":20,"name":"Only one here"}""")
                "/movie/4" -> details(4, "null")
                "/collection/10" -> json("""{"id":10,"overview":"Neo."}""")
                else -> null
            }
        }
        repeat(2) { engine().enrichExistingCatalog() }

        assertEquals("nothing for a single film's collection", listOf("/collection/10", "/movie/1", "/movie/2", "/movie/3", "/movie/4"), paths.sorted())
        assertEquals(listOf(10, 10, 20, null), (1..4).map { film(it).collectionId })
        val stored = db.mediaDao().getCollectionsFlow().first().associateBy { it.collectionId }
        assertEquals("Neo.", stored.getValue(10).overview)
        assertEquals("/m.jpg", stored.getValue(10).posterPath)

        // A third film of it, later: the description isn't asked again, and isn't lost.
        addFilm(5)
        answer = { details(5, """{"id":10,"name":"The Matrix Collection"}""") }
        engine().enrichExistingCatalog()
        assertEquals("/movie/5", paths.last())
        val renamed = db.mediaDao().getCollectionsFlow().first().first { it.collectionId == 10 }
        assertEquals("The Matrix Collection" to "Neo.", renamed.name to renamed.overview)
    }

    @Test
    fun aRecrawlKeepsTheCollectionUntilTheFileIsRenamed() = runBlocking {
        addFilm(1)
        answer = { json("""{"id":1,"release_date":"1999-03-31","belongs_to_collection":{"id":10,"name":"Matrix"}}""") }
        engine().enrichExistingCatalog()
        val crawled = MediaItemEntity(id = "film-1", type = MediaType.MOVIE, title = "Film 1", parentFolderId = "films")

        db.mediaDao().replaceVisibleLibrary(listOf(crawled), emptyList(), emptyList())
        assertEquals(listOf(10, "1999-03-31", 1), film(1).run { listOf(collectionId, releaseDate, detailsTmdbId) })

        db.mediaDao().replaceVisibleLibrary(listOf(crawled.copy(title = "Another")), emptyList(), emptyList())
        assertNull(film(1).collectionId)
        assertNull(film(1).detailsTmdbId)
    }
}
