package com.drivecinema.app.core.metadata

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbClientTest {

    @Test
    fun testSearchMovieSuccess() = runBlocking {
        val server = MockWebServer()
        server.start()

        val json = """
            {
                "results": [
                    {
                        "id": 27205,
                        "title": "Inception",
                        "overview": "Cobb steals information from subconscious mind.",
                        "poster_path": "/qmDpIHrmpJINaRKAfWQfftjCdyi.jpg",
                        "backdrop_path": "/s3TBrRGB1iav7gFOCNx3H31MoES.jpg",
                        "release_date": "2010-07-15"
                    }
                ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(json))

        val client = TmdbClient(
            apiKey = "test_key",
            baseUrl = server.url("/3").toString().removeSuffix("/")
        )

        val result = client.searchMovie("Inception", 2010)
        assertTrue(result.isSuccess)
        val meta = result.getOrNull()
        assertNotNull(meta)
        assertEquals(27205, meta!!.tmdbId)
        assertEquals("Inception", meta.title)
        assertEquals(2010, meta.year)
        assertEquals("/qmDpIHrmpJINaRKAfWQfftjCdyi.jpg", meta.posterPath)

        val recorded = server.takeRequest()
        assertTrue(recorded.path!!.contains("api_key=test_key"))
        assertTrue(recorded.path!!.contains("query=Inception"))
        assertTrue(recorded.path!!.contains("year=2010"))

        server.shutdown()
    }

    @Test
    fun testSearchWithoutApiKeyReturnsNullGracefully() = runBlocking {
        val client = TmdbClient(apiKey = null)
        val result = client.searchMovie("Inception", 2010)
        assertTrue(result.isSuccess)
        assertNull("Missing API key must gracefully return null without error", result.getOrNull())
    }

    @Test
    fun testEmptyResultsReturnsNullGracefully() = runBlocking {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"results": []}"""))

        val client = TmdbClient(
            apiKey = "test_key",
            baseUrl = server.url("/3").toString().removeSuffix("/")
        )

        val result = client.searchMovie("Unknown Film 999", null)
        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())

        server.shutdown()
    }

    @Test
    fun testSearchMovieRichMetadata() = runBlocking {
        val server = MockWebServer()
        server.start()

        val json = """
            {
                "results": [
                    {
                        "id": 693134,
                        "title": "Dune: Part Two",
                        "overview": "Follow the mythic journey of Paul Atreides...",
                        "poster_path": "/8b8R8l88Qje9dn9OE8PY05Nx0zx.jpg",
                        "backdrop_path": "/xOMo8BRK7PfcJv9JCnx7s520DRq.jpg",
                        "release_date": "2024-02-27",
                        "genre_ids": [878, 12],
                        "vote_average": 8.165,
                        "vote_count": 5200
                    }
                ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(json))

        val client = TmdbClient(
            apiKey = "test_key",
            baseUrl = server.url("/3").toString().removeSuffix("/")
        )

        val result = client.searchMovie("Dune Part Two", 2024)
        assertTrue(result.isSuccess)
        val meta = result.getOrNull()
        assertNotNull(meta)
        assertEquals(693134, meta!!.tmdbId)
        assertEquals("Dune: Part Two", meta.title)
        assertEquals(listOf("Science Fiction", "Adventure"), meta.genres)
        assertEquals(8.165, meta.voteAverage ?: 0.0, 0.001)
        assertEquals(5200, meta.voteCount)

        server.shutdown()
    }

    @Test
    fun testSearchSeriesRichMetadata() = runBlocking {
        val server = MockWebServer()
        server.start()

        val json = """
            {
                "results": [
                    {
                        "id": 1396,
                        "name": "Breaking Bad",
                        "overview": "Walter White, a New Mexico chemistry teacher...",
                        "poster_path": "/ztkUQFLlC19CCMYHW9o1zWhJRNq.jpg",
                        "backdrop_path": "/tsRy63Mu5cu8etL1X7ZLyf7UP1M.jpg",
                        "first_air_date": "2008-01-20",
                        "genre_ids": [18, 80],
                        "vote_average": 8.9,
                        "vote_count": 14000
                    }
                ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(json))

        val client = TmdbClient(
            apiKey = "test_key",
            baseUrl = server.url("/3").toString().removeSuffix("/")
        )

        val result = client.searchSeries("Breaking Bad")
        assertTrue(result.isSuccess)
        val meta = result.getOrNull()
        assertNotNull(meta)
        assertEquals(1396, meta!!.tmdbId)
        assertEquals("Breaking Bad", meta.title)
        assertEquals(2008, meta.year)
        assertEquals(listOf("Drama", "Crime"), meta.genres)
        assertEquals(8.9, meta.voteAverage ?: 0.0, 0.001)
        assertEquals(14000, meta.voteCount)

        server.shutdown()
    }

    @Test
    fun testGetSeasonEpisodesSuccess() = runBlocking {
        val server = MockWebServer()
        server.start()

        val json = """
            {
                "season_number": 1,
                "episodes": [
                    {
                        "id": 62085,
                        "season_number": 1,
                        "episode_number": 1,
                        "name": "Pilot",
                        "overview": "Walter White is diagnosed with stage III terminal cancer...",
                        "still_path": "/ydlY3iPfeOAvFn8gyqxjCUgvoxv.jpg",
                        "vote_average": 8.3,
                        "runtime": 58
                    },
                    {
                        "id": 62086,
                        "season_number": 1,
                        "episode_number": 2,
                        "name": "Cat's in the Bag...",
                        "overview": "Walt and Jesse attempt to tie up loose ends...",
                        "still_path": "/e5O5WJzT1o7Lp35b0Yp1J8Xo2aA.jpg",
                        "vote_average": 8.2,
                        "runtime": 48
                    }
                ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(json))

        val client = TmdbClient(
            apiKey = "test_key",
            baseUrl = server.url("/3").toString().removeSuffix("/")
        )

        val result = client.getSeasonEpisodes(tvId = 1396, seasonNumber = 1)
        assertTrue(result.isSuccess)
        val episodes = result.getOrNull()
        assertNotNull(episodes)
        assertEquals(2, episodes!!.size)

        val ep1 = episodes[0]
        assertEquals(1, ep1.seasonNumber)
        assertEquals(1, ep1.episodeNumber)
        assertEquals("Pilot", ep1.name)
        assertEquals("/ydlY3iPfeOAvFn8gyqxjCUgvoxv.jpg", ep1.stillPath)
        assertEquals(58 * 60, ep1.runtimeSeconds)
        assertEquals(8.3, ep1.voteAverage ?: 0.0, 0.001)

        val recorded = server.takeRequest()
        assertTrue(recorded.path!!.contains("/tv/1396/season/1"))
        assertTrue(recorded.path!!.contains("api_key=test_key"))

        server.shutdown()
    }

    @Test
    fun episodesAreAskedInALanguageOnlyWhenWanted() = runBlocking {
        val server = MockWebServer()
        repeat(4) { server.enqueue(MockResponse().setBody("""{"episodes": [{"episode_number": 1, "name": "Törés"}]}""")) }
        server.start()
        val source = CachedTmdbEpisodeSource(TmdbClient(apiKey = "k", baseUrl = server.url("/3").toString().removeSuffix("/")))

        source.episodes(1, 2)
        assertNull(server.takeRequest().requestUrl!!.queryParameter("language"))
        assertEquals("Törés", source.episodes(1, 2, "hu-HU").getOrThrow().single().name)
        assertEquals("hu-HU", server.takeRequest().requestUrl!!.queryParameter("language"))
        source.episodes(1, 2)
        source.episodes(1, 2, "hu-HU")
        assertEquals("each language is kept", 2, server.requestCount)
        server.shutdown()
    }

    /** BUG-025: the season order is TVDB's, else "Seasons", else another season list long enough. */
    @Test
    fun theSeasonOrderComesFromTheBestGroup() = runBlocking {
        val server = MockWebServer()
        fun order(vararg groups: String) = """{"groups": [${groups.withIndex().joinToString(",") { (i, name) ->
            """{"name": "$name", "order": $i, "episodes": [{"season_number": 1, "episode_number": ${i + 1}, "name": "$name", "order": 0}]}"""
        }}]}"""
        var list = ""
        val bodies = mapOf("tvdb" to order("Specials", "Season 1", "Season 2"), "seasons" to order("Season 1", "Season 2", "Season 3: Part 1", "Season 3: Part 2"),
            "tv" to order("Specials", "First", "Second"))
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) = MockResponse().setBody(
                if (request.path!!.contains("episode_groups")) """{"results": [$list]}""" else bodies.getValue(request.requestUrl!!.pathSegments.last())
            )
        }
        server.start()
        val client = TmdbClient(apiKey = "k", baseUrl = server.url("/3").toString().removeSuffix("/"))
        val arcs = """{"id": "arcs", "name": "Story Arcs", "type": 5, "group_count": 7}"""
        val tvdb = """{"id": "tvdb", "name": "TVDB Order", "type": 7, "group_count": 3}"""
        val seasons = """{"id": "seasons", "name": "Seasons", "type": 6, "group_count": 4}"""
        val tv = """{"id": "tv", "name": "Broadcast", "type": 7, "group_count": 3}"""

        list = listOf(arcs, tv, seasons, tvdb).joinToString(",")
        assertEquals(setOf(0, 1, 2), client.getTvdbOrder(1, setOf(2)).getOrThrow().keys)
        val third = client.getTvdbOrder(1, setOf(3)).getOrThrow()
        assertEquals("TVDB's has no season 3", setOf(1, 2, 3), third.keys)
        assertEquals("both parts are season 3", listOf("Season 3: Part 1", "Season 3: Part 2"), third.getValue(3).map { it.name })
        list = listOf(arcs, tv).joinToString(",")
        assertEquals("a place in the list is the number", "Second", client.getTvdbOrder(1, setOf(2)).getOrThrow().getValue(2).single().name)
        assertTrue("too short", client.getTvdbOrder(1, setOf(9)).getOrThrow().isEmpty())
        list = arcs
        assertTrue("story arcs aren't seasons", client.getTvdbOrder(1, setOf(2)).getOrThrow().isEmpty())
        server.shutdown()
    }

    @Test
    fun testHasApiKey() {
        assertTrue(TmdbClient(apiKey = "key123").hasApiKey())
        org.junit.Assert.assertFalse(TmdbClient(apiKey = null).hasApiKey())
        org.junit.Assert.assertFalse(TmdbClient(apiKey = "").hasApiKey())
    }

    @Test
    fun testBearerTokenHeaderUsedWhenTokenIsLongOrJwt() = runBlocking {
        val server = MockWebServer()
        server.start()

        val json = """{"results": [{"id": 100, "title": "Test Movie"}]}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(json))

        val jwtToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IkpvaG4gRG9lIiwiaWF0IjoxNTE2MjM5MDIyfQ.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c"
        val client = TmdbClient(
            apiKey = jwtToken,
            baseUrl = server.url("/3").toString().removeSuffix("/")
        )

        val result = client.searchMovie("Test Movie", null)
        assertTrue(result.isSuccess)

        val recorded = server.takeRequest()
        assertEquals("Bearer $jwtToken", recorded.getHeader("Authorization"))
        org.junit.Assert.assertFalse("Should not include api_key in query when Bearer is used", recorded.path!!.contains("api_key="))

        server.shutdown()
    }

    private fun withTmdb(body: String, code: Int = 200, test: suspend (TmdbClient, MockWebServer) -> Unit) = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(code).setBody(body))
            test(TmdbClient(apiKey = "test_key", baseUrl = server.url("/3").toString().removeSuffix("/")), server)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun searchesReadTheOriginWithoutAnotherRequest() {
        withTmdb("""{"results":[{"id":129,"title":"Spirited Away","original_language":"ja"}]}""") { client, server ->
            assertEquals("ja", client.searchMovie("Spirited Away", null).getOrThrow()!!.originalLanguage)
            assertEquals(1, server.requestCount)
        }
        withTmdb("""{"results":[{"id":1,"name":"Show","original_language":"en","origin_country":["US","JP"]}]}""") { client, server ->
            val show = client.searchSeries("Show").getOrThrow()!!
            assertEquals("en", show.originalLanguage)
            assertEquals(listOf("US", "JP"), show.originCountries)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun aMissingLanguageIsNull() {
        for (language in listOf("null", "\"\"")) {
            withTmdb("""{"id":1,"title":"Film","original_language":$language}""") { client, _ ->
                assertNull(client.getMovieDetails(1).getOrThrow().originalLanguage)
            }
        }
    }

    @Test
    fun movieDetailsHaveOriginRuntimeAndGenres() {
        val film = """"id":129,"title":"Spirited Away","original_language":"ja","runtime":125,"genres":[{"id":16,"name":"Animation"}],
            "production_countries":[{"iso_3166_1":"US","name":"United States of America"}]"""
        withTmdb("""{$film,"origin_country":["JP"]}""") { client, server ->
            val details = client.getMovieDetails(129).getOrThrow()
            assertEquals("ja", details.originalLanguage)
            assertEquals(listOf("JP"), details.originCountries)
            assertEquals(7_500, details.runtimeSeconds)
            assertEquals(listOf("Animation"), details.genres)
            assertEquals("/3/movie/129", server.takeRequest().requestUrl!!.encodedPath)
        }
        withTmdb("{$film}") { client, _ ->
            assertEquals("the producers, when TMDB lists no origin", listOf("US"), client.getMovieDetails(129).getOrThrow().originCountries)
        }
    }

    @Test
    fun movieDetailsHaveTheCollectionAndTheReleaseDate() {
        val collection = """{"id":2344,"name":"The Matrix Collection","poster_path":"/p.jpg","backdrop_path":null}"""
        withTmdb("""{"id":604,"title":"The Matrix Reloaded","release_date":"2003-05-15","belongs_to_collection":$collection}""") { client, _ ->
            val details = client.getMovieDetails(604).getOrThrow()
            assertEquals(TmdbCollection(2344, "The Matrix Collection", "/p.jpg", null), details.collection)
            assertEquals("2003-05-15", details.releaseDate)
        }
        withTmdb("""{"id":1,"title":"Alone","release_date":"","belongs_to_collection":null}""") { client, _ ->
            val details = client.getMovieDetails(1).getOrThrow()
            assertNull(details.collection)
            assertNull(details.releaseDate)
        }
    }

    @Test
    fun aCollectionHasADescriptionOrNone() {
        withTmdb("""{"id":2344,"name":"The Matrix Collection","overview":"Neo.","parts":[]}""") { client, server ->
            assertEquals("Neo.", client.getCollectionOverview(2344).getOrThrow())
            assertEquals("/3/collection/2344", server.takeRequest().requestUrl!!.encodedPath)
        }
        withTmdb("""{"id":2344,"overview":""}""") { client, _ -> assertNull(client.getCollectionOverview(2344).getOrThrow()) }
        withTmdb("{}", code = 500) { client, _ -> assertTrue(client.getCollectionOverview(2344).isFailure) }
    }

    @Test
    fun tvDetailsHaveTheOrigin() = withTmdb("""{"id":37854,"name":"One Piece","original_language":"ja","origin_country":["JP"]}""") { client, server ->
        val details = client.getTvDetails(37854).getOrThrow()
        assertEquals("ja", details.originalLanguage)
        assertEquals(listOf("JP"), details.originCountries)
        assertEquals("/3/tv/37854", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun detailsFailOnAnErrorAndWithoutAKey() {
        withTmdb("{}", code = 404) { client, _ ->
            assertEquals(404, (client.getMovieDetails(1).exceptionOrNull() as TmdbHttpException).code)
        }
        runBlocking {
            assertTrue(TmdbClient(apiKey = "").getMovieDetails(1).isFailure)
            assertTrue(TmdbClient(apiKey = null).getTvDetails(1).isFailure)
        }
    }
}
