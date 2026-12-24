package com.drivecinema.app.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveLibrarySyncEngineTest {
    @Test
    fun testInitialCrawlEnrichesMovieAndSeriesWithTmdbMetadata() = kotlinx.coroutines.runBlocking {
        val driveServer = okhttp3.mockwebserver.MockWebServer()
        driveServer.start()

        // One listing per folder level (Task N.1). 1. Films and Series: 1 movie, 1 series folder
        driveServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """{"files":[{"id":"m1","name":"Dune Part Two (2024).mkv","mimeType":"video/x-matroska","parents":["f_films"]},""" +
                    """{"id":"s1","name":"Breaking Bad","mimeType":"application/vnd.google-apps.folder","parents":["f_series"]}]}"""
            )
        )
        // 2. Series folder children: Season 1 folder
        driveServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """{"files":[{"id":"season1","name":"Season 01","mimeType":"application/vnd.google-apps.folder","parents":["s1"]}]}"""
            )
        )
        // 3. Season 1 children: Episode 1
        driveServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """{"files":[{"id":"ep1","name":"Breaking.Bad.S01E01.mkv","mimeType":"video/x-matroska","parents":["season1"]}]}"""
            )
        )

        val tmdbServer = okhttp3.mockwebserver.MockWebServer()
        tmdbServer.start()

        // TMDB search movie
        tmdbServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """
                {
                    "results": [
                        {
                            "id": 693134,
                            "title": "Dune: Part Two",
                            "overview": "Paul Atreides unites with Chani...",
                            "poster_path": "/dune_poster.jpg",
                            "backdrop_path": "/dune_backdrop.jpg",
                            "release_date": "2024-02-27",
                            "genre_ids": [878, 12],
                            "vote_average": 8.2,
                            "vote_count": 5200
                        }
                    ]
                }
                """.trimIndent()
            )
        )

        // TMDB search tv series
        tmdbServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """
                {
                    "results": [
                        {
                            "id": 1396,
                            "name": "Breaking Bad",
                            "overview": "Walter White produces crystal meth...",
                            "poster_path": "/bb_poster.jpg",
                            "backdrop_path": "/bb_backdrop.jpg",
                            "first_air_date": "2008-01-20",
                            "genre_ids": [18, 80],
                            "vote_average": 8.9,
                            "vote_count": 14000
                        }
                    ]
                }
                """.trimIndent()
            )
        )

        // TMDB get season 1 episodes
        tmdbServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """
                {
                    "season_number": 1,
                    "episodes": [
                        {
                            "id": 62085,
                            "season_number": 1,
                            "episode_number": 1,
                            "name": "Pilot",
                            "overview": "Walter White is diagnosed with stage III cancer...",
                            "still_path": "/pilot_still.jpg",
                            "vote_average": 8.3,
                            "runtime": 58
                        }
                    ]
                }
                """.trimIndent()
            )
        )

        val fakeMediaDao = object : com.drivecinema.app.core.database.dao.MediaDao {
            val items = mutableMapOf<String, com.drivecinema.app.core.database.entity.MediaItemEntity>()
            val seriesMap = mutableMapOf<String, com.drivecinema.app.core.database.entity.SeriesEntity>()

            override suspend fun insertMediaItems(itemList: List<com.drivecinema.app.core.database.entity.MediaItemEntity>) {
                itemList.forEach { items[it.id] = it }
            }
            override suspend fun insertMediaItem(item: com.drivecinema.app.core.database.entity.MediaItemEntity) {
                items[item.id] = item
            }
            override suspend fun insertSeries(seriesList: List<com.drivecinema.app.core.database.entity.SeriesEntity>) {
                seriesList.forEach { seriesMap[it.id] = it }
            }
            override suspend fun insertSingleSeries(series: com.drivecinema.app.core.database.entity.SeriesEntity) {
                seriesMap[series.id] = series
            }
            override suspend fun getSeriesById(id: String) = seriesMap[id]
            override fun getSeriesByIdFlow(id: String) = kotlinx.coroutines.flow.flowOf(seriesMap[id])
            override suspend fun getMediaItemById(id: String) = items[id]
            override suspend fun getMediaItemsByIds(ids: List<String>) = ids.mapNotNull { items[it] }
            override suspend fun getSeriesByIds(ids: List<String>) = ids.mapNotNull { seriesMap[it] }
            override fun getAllMoviesFlow() = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.entity.MediaItemEntity>>()
            override suspend fun getAllMovies() = items.values.filter { it.type == com.drivecinema.app.core.database.entity.MediaType.MOVIE }
            override suspend fun getUnenrichedMovies() = items.values.filter { it.type == com.drivecinema.app.core.database.entity.MediaType.MOVIE && it.tmdbId == null && !it.isDeleted }
            override fun getAllSeriesFlow() = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.entity.SeriesEntity>>()
            override fun getEpisodeCountsFlow() = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.dao.SeriesEpisodeCount>>()
            override suspend fun updateFileInfo(sourceKey: String, sizeBytes: Long?, widthPx: Int?, heightPx: Int?, durationMs: Long?, container: String?) {}
            override suspend fun getAllSeries() = seriesMap.values.toList()
            override suspend fun getUnenrichedSeries() = seriesMap.values.filter { it.tmdbId == null }
            override suspend fun getUndescribedLocalEpisodes() = emptyList<com.drivecinema.app.core.database.entity.MediaItemEntity>()
            override suspend fun getMoviesWithoutDetails() = emptyList<com.drivecinema.app.core.database.dao.TitleWithoutDetails>()
            override suspend fun getSeriesWithoutLanguage() = emptyList<com.drivecinema.app.core.database.dao.TitleWithoutDetails>()
            override suspend fun setMovieDetails(id: String, tmdbId: Int, language: String?, countries: String?, runtimeSeconds: Int?, releaseDate: String?, collectionId: Int?) {}
            override fun getCollectionsFlow() = kotlinx.coroutines.flow.flowOf(emptyList<com.drivecinema.app.core.database.entity.TmdbCollectionEntity>())
            override suspend fun saveCollection(id: Int, name: String, posterPath: String?, backdropPath: String?) {}
            override suspend fun getCollectionsWithoutOverview(atLeast: Int) = emptyList<Int>()
            override suspend fun setCollectionOverview(id: Int, overview: String?, now: Long) {}
            override suspend fun setSeriesOrigin(id: String, tmdbId: Int, language: String?, countries: String?) {}
            override fun getEpisodesForSeriesFlow(seriesId: String) = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.entity.MediaItemEntity>>()
            override suspend fun getEpisodesForSeries(seriesId: String) = items.values.filter { it.seriesId == seriesId && !it.isDeleted }
            override suspend fun markSourcesUnavailable(kind: com.drivecinema.app.core.database.entity.SourceKind) {}
            override suspend fun insertSourcesIfAbsent(sources: List<com.drivecinema.app.core.database.entity.MediaSourceEntity>) {}
            override suspend fun markSourcesAvailable(sourceKeys: List<String>, libraryRootId: String?, seenAt: Long) {}
            override suspend fun getSourcesByKeys(sourceKeys: List<String>) = emptyList<com.drivecinema.app.core.database.entity.MediaSourceEntity>()
            override suspend fun refreshVisibilityFromSources() {}
            override fun getContinueWatchingFlow() = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.dao.ContinueWatchingItem>>()
        }

        val fakeSyncMetadataDao = object : com.drivecinema.app.core.database.dao.SyncMetadataDao {
            override suspend fun setMetadata(metadata: com.drivecinema.app.core.database.entity.SyncMetadataEntity) {}
            override suspend fun getMetadata(key: String) = null
            override suspend fun getKeysWithPrefix(prefix: String) = emptyList<String>()
            override suspend fun deleteWithPrefixUpTo(prefix: String, timestamp: Long) {}
        }

        val driveBaseUrl = driveServer.url("/drive/v3").toString().removeSuffix("/")
        val tmdbBaseUrl = tmdbServer.url("/3").toString().removeSuffix("/")

        val tmdbClient = com.drivecinema.app.core.metadata.TmdbClient(
            apiKey = "test_key",
            baseUrl = tmdbBaseUrl
        )

        val crawler = FolderQueueCrawler(baseUrl = driveBaseUrl)
        val engine = DriveLibrarySyncEngine(
            crawler = crawler,
            mediaDao = fakeMediaDao,
            syncMetadataDao = fakeSyncMetadataDao,
            tmdbClient = tmdbClient
        )

        val result = engine.executeInitialCrawl("f_films", "f_series", "access_token_123")
        assertTrue("Initial crawl must succeed", result.isSuccess)

        // Verify movie was enriched
        val movie = fakeMediaDao.items["m1"]
        org.junit.Assert.assertNotNull(movie)
        assertEquals(693134, movie?.tmdbId)
        assertEquals("/dune_poster.jpg", movie?.posterPath)
        assertEquals("/dune_backdrop.jpg", movie?.backdropPath)
        assertEquals("Science Fiction, Adventure", movie?.genres)
        assertEquals(8.2, movie?.voteAverage ?: 0.0, 0.01)

        // Verify series was enriched
        val series = fakeMediaDao.seriesMap["s1"]
        org.junit.Assert.assertNotNull(series)
        assertEquals(1396, series?.tmdbId)
        assertEquals("/bb_poster.jpg", series?.posterPath)
        assertEquals("/bb_backdrop.jpg", series?.backdropPath)
        assertEquals("Drama, Crime", series?.genres)
        assertEquals(8.9, series?.voteAverage ?: 0.0, 0.01)

        // Verify episode was enriched
        val episode = fakeMediaDao.items["ep1"]
        org.junit.Assert.assertNotNull(episode)
        assertEquals("Pilot", episode?.title)
        assertEquals("/pilot_still.jpg", episode?.backdropPath)
        assertEquals(8.3, episode?.voteAverage ?: 0.0, 0.01)
        assertEquals(58 * 60, episode?.runtimeSeconds)

        driveServer.shutdown()
        tmdbServer.shutdown()
    }

    @Test
    fun testEnrichExistingCatalogEnrichesUnenrichedMoviesAndSeries() = kotlinx.coroutines.runBlocking {
        val tmdbServer = okhttp3.mockwebserver.MockWebServer()
        tmdbServer.start()

        // 1. TMDB search for movie "Dune Part Two"
        tmdbServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """
                {
                    "results": [
                        {
                            "id": 693134,
                            "title": "Dune: Part Two",
                            "overview": "Paul Atreides unites with Chani...",
                            "poster_path": "/dune_poster.jpg",
                            "backdrop_path": "/dune_backdrop.jpg",
                            "release_date": "2024-02-27",
                            "genre_ids": [878, 12],
                            "vote_average": 8.2,
                            "vote_count": 5200
                        }
                    ]
                }
                """.trimIndent()
            )
        )

        // 2. TMDB search for series "Breaking Bad"
        tmdbServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """
                {
                    "results": [
                        {
                            "id": 1396,
                            "name": "Breaking Bad",
                            "overview": "Walter White produces crystal meth...",
                            "poster_path": "/bb_poster.jpg",
                            "backdrop_path": "/bb_backdrop.jpg",
                            "first_air_date": "2008-01-20",
                            "genre_ids": [18, 80],
                            "vote_average": 8.9,
                            "vote_count": 14000
                        }
                    ]
                }
                """.trimIndent()
            )
        )

        // 3. TMDB season 1 episodes
        tmdbServer.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                """
                {
                    "season_number": 1,
                    "episodes": [
                        {
                            "id": 62085,
                            "season_number": 1,
                            "episode_number": 1,
                            "name": "Pilot",
                            "overview": "Walter White is diagnosed with stage III cancer...",
                            "still_path": "/pilot_still.jpg",
                            "vote_average": 8.3,
                            "runtime": 58
                        }
                    ]
                }
                """.trimIndent()
            )
        )

        val unenrichedMovie = com.drivecinema.app.core.database.entity.MediaItemEntity(
            id = "drive_file_dune",
            type = com.drivecinema.app.core.database.entity.MediaType.MOVIE,
            title = "Dune Part Two",
            year = 2024,
            parentFolderId = "films_folder",
            tmdbId = null,
            posterPath = null,
            backdropPath = null
        )

        val unenrichedSeries = com.drivecinema.app.core.database.entity.SeriesEntity(
            id = "drive_folder_bb",
            title = "Breaking Bad",
            year = 2008,
            tmdbId = null,
            posterPath = null,
            backdropPath = null
        )

        val unenrichedEpisode = com.drivecinema.app.core.database.entity.MediaItemEntity(
            id = "drive_file_bb_ep1",
            type = com.drivecinema.app.core.database.entity.MediaType.EPISODE,
            title = "Breaking Bad S01E01",
            parentFolderId = "season_1_folder",
            seriesId = "drive_folder_bb",
            seasonNumber = 1,
            episodeNumber = 1,
            backdropPath = null
        )

        val itemsMap = mutableMapOf(
            unenrichedMovie.id to unenrichedMovie,
            unenrichedEpisode.id to unenrichedEpisode
        )
        val seriesMap = mutableMapOf(
            unenrichedSeries.id to unenrichedSeries
        )

        val fakeMediaDao = object : com.drivecinema.app.core.database.dao.MediaDao {
            override suspend fun insertMediaItems(items: List<com.drivecinema.app.core.database.entity.MediaItemEntity>) {
                items.forEach { itemsMap[it.id] = it }
            }
            override suspend fun insertMediaItem(item: com.drivecinema.app.core.database.entity.MediaItemEntity) {
                itemsMap[item.id] = item
            }
            override suspend fun insertSeries(series: List<com.drivecinema.app.core.database.entity.SeriesEntity>) {
                series.forEach { seriesMap[it.id] = it }
            }
            override suspend fun insertSingleSeries(series: com.drivecinema.app.core.database.entity.SeriesEntity) {
                seriesMap[series.id] = series
            }
            override suspend fun getSeriesById(id: String) = seriesMap[id]
            override fun getSeriesByIdFlow(id: String) = kotlinx.coroutines.flow.flowOf(seriesMap[id])
            override suspend fun getMediaItemById(id: String) = itemsMap[id]
            override suspend fun getMediaItemsByIds(ids: List<String>) = ids.mapNotNull { itemsMap[it] }
            override suspend fun getSeriesByIds(ids: List<String>) = ids.mapNotNull { seriesMap[it] }
            override fun getAllMoviesFlow() = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.entity.MediaItemEntity>>()
            override suspend fun getAllMovies() = itemsMap.values.filter { it.type == com.drivecinema.app.core.database.entity.MediaType.MOVIE }
            override suspend fun getUnenrichedMovies() = itemsMap.values.filter { it.type == com.drivecinema.app.core.database.entity.MediaType.MOVIE && it.tmdbId == null && !it.isDeleted }
            override fun getAllSeriesFlow() = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.entity.SeriesEntity>>()
            override fun getEpisodeCountsFlow() = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.dao.SeriesEpisodeCount>>()
            override suspend fun updateFileInfo(sourceKey: String, sizeBytes: Long?, widthPx: Int?, heightPx: Int?, durationMs: Long?, container: String?) {}
            override suspend fun getAllSeries() = seriesMap.values.toList()
            override suspend fun getUnenrichedSeries() = seriesMap.values.filter { it.tmdbId == null }
            override suspend fun getUndescribedLocalEpisodes() = emptyList<com.drivecinema.app.core.database.entity.MediaItemEntity>()
            override suspend fun getMoviesWithoutDetails() = emptyList<com.drivecinema.app.core.database.dao.TitleWithoutDetails>()
            override suspend fun getSeriesWithoutLanguage() = emptyList<com.drivecinema.app.core.database.dao.TitleWithoutDetails>()
            override suspend fun setMovieDetails(id: String, tmdbId: Int, language: String?, countries: String?, runtimeSeconds: Int?, releaseDate: String?, collectionId: Int?) {}
            override fun getCollectionsFlow() = kotlinx.coroutines.flow.flowOf(emptyList<com.drivecinema.app.core.database.entity.TmdbCollectionEntity>())
            override suspend fun saveCollection(id: Int, name: String, posterPath: String?, backdropPath: String?) {}
            override suspend fun getCollectionsWithoutOverview(atLeast: Int) = emptyList<Int>()
            override suspend fun setCollectionOverview(id: Int, overview: String?, now: Long) {}
            override suspend fun setSeriesOrigin(id: String, tmdbId: Int, language: String?, countries: String?) {}
            override fun getEpisodesForSeriesFlow(seriesId: String) = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.entity.MediaItemEntity>>()
            override suspend fun getEpisodesForSeries(seriesId: String) = itemsMap.values.filter { it.seriesId == seriesId && !it.isDeleted }
            override suspend fun markSourcesUnavailable(kind: com.drivecinema.app.core.database.entity.SourceKind) {}
            override suspend fun insertSourcesIfAbsent(sources: List<com.drivecinema.app.core.database.entity.MediaSourceEntity>) {}
            override suspend fun markSourcesAvailable(sourceKeys: List<String>, libraryRootId: String?, seenAt: Long) {}
            override suspend fun getSourcesByKeys(sourceKeys: List<String>) = emptyList<com.drivecinema.app.core.database.entity.MediaSourceEntity>()
            override suspend fun refreshVisibilityFromSources() {}
            override fun getContinueWatchingFlow() = kotlinx.coroutines.flow.emptyFlow<List<com.drivecinema.app.core.database.dao.ContinueWatchingItem>>()
        }

        val fakeSyncMetadataDao = object : com.drivecinema.app.core.database.dao.SyncMetadataDao {
            override suspend fun setMetadata(metadata: com.drivecinema.app.core.database.entity.SyncMetadataEntity) {}
            override suspend fun getMetadata(key: String) = null
            override suspend fun getKeysWithPrefix(prefix: String) = emptyList<String>()
            override suspend fun deleteWithPrefixUpTo(prefix: String, timestamp: Long) {}
        }

        val tmdbBaseUrl = tmdbServer.url("/3").toString().removeSuffix("/")
        val tmdbClient = com.drivecinema.app.core.metadata.TmdbClient(
            apiKey = "test_key",
            baseUrl = tmdbBaseUrl
        )

        val engine = DriveLibrarySyncEngine(
            crawler = FolderQueueCrawler(),
            mediaDao = fakeMediaDao,
            syncMetadataDao = fakeSyncMetadataDao,
            tmdbClient = tmdbClient
        )

        val enrichResult = engine.enrichExistingCatalog()
        assertTrue(enrichResult.isSuccess)
        assertEquals(2, enrichResult.getOrNull())

        // Verify movie was updated and original Drive ID was preserved
        val updatedMovie = itemsMap["drive_file_dune"]!!
        assertEquals("drive_file_dune", updatedMovie.id)
        assertEquals(693134, updatedMovie.tmdbId)
        assertEquals("/dune_poster.jpg", updatedMovie.posterPath)
        assertEquals("/dune_backdrop.jpg", updatedMovie.backdropPath)
        assertEquals("Science Fiction, Adventure", updatedMovie.genres)
        assertEquals(8.2, updatedMovie.voteAverage ?: 0.0, 0.01)

        // Verify series was updated
        val updatedSeries = seriesMap["drive_folder_bb"]!!
        assertEquals("drive_folder_bb", updatedSeries.id)
        assertEquals(1396, updatedSeries.tmdbId)
        assertEquals("/bb_poster.jpg", updatedSeries.posterPath)
        assertEquals("/bb_backdrop.jpg", updatedSeries.backdropPath)
        assertEquals("Drama, Crime", updatedSeries.genres)

        // Verify episode was updated
        val updatedEp = itemsMap["drive_file_bb_ep1"]!!
        assertEquals("drive_file_bb_ep1", updatedEp.id)
        assertEquals("Pilot", updatedEp.title)
        assertEquals("/pilot_still.jpg", updatedEp.backdropPath)

        tmdbServer.shutdown()
    }
}
