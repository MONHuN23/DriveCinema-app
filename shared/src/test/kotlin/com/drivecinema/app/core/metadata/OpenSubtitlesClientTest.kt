package com.drivecinema.app.core.metadata

import com.drivecinema.app.core.skipintro.ServiceResult
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** Against a made-up server: the answers follow OpenSubtitles' documentation, not recordings. */
class OpenSubtitlesClientTest {
    private val server = MockWebServer()
    private var key: String? = "test-key"
    private lateinit var client: OpenSubtitlesClient

    @Before
    fun setUp() {
        server.start()
        client = OpenSubtitlesClient(OpenSubtitlesClient.httpClient("1.2"), { key }, server.url("/api/v1").toString(), now = { 0L }, pauseMs = 0)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun subtitle(match: String, details: String) = """{"id":"1","type":"subtitle","attributes":{"language":"en",$match"feature_details":{$details}}}"""

    private fun answer(vararg subtitles: String) = MockResponse().setBody("""{"total_count":${subtitles.size},"data":[${subtitles.joinToString(",")}]}""")

    @Test
    fun onlyTheHashAndTheKeyAreSent() = runBlocking {
        val episode = """"feature_type":"Episode","title":"Breakage","parent_title":"Breaking Bad","parent_tmdb_id":1396,"season_number":2,"episode_number":5"""
        server.enqueue(answer(
            subtitle(""""moviehash_match":true,""", episode),
            subtitle(""""moviehash_match":true,""", episode),
            subtitle(""""moviehash_match":false,""", episode.replace(":5", ":6")),
            subtitle("", episode.replace(":5", ":7")),
            subtitle(""""moviehash_match":true,""", """"feature_type":"Movie","title":"A film","tmdb_id":5"""),
            subtitle(""""moviehash_match":true,""", """"parent_title":null,"parent_tmdb_id":null,"season_number":1,"episode_number":1""")
        ))
        assertEquals(
            ServiceResult.Answer(listOf(HashMatch(1396, "Breaking Bad", 2, 5), HashMatch(null, null, 1, 1))),
            client.episodes("8e245d9679d31e12")
        )
        val request = server.takeRequest()
        assertEquals("/api/v1/subtitles?moviehash=8e245d9679d31e12", request.path)
        assertEquals("test-key", request.getHeader("Api-Key"))
        assertEquals("DriveCinema v1.2", request.getHeader("User-Agent"))
        assertNull("never a Google token", request.getHeader("Authorization"))
    }

    @Test
    fun withoutAKeyNothingIsAsked() = runBlocking {
        key = null
        assertEquals(ServiceResult.Refused, client.episodes("8e245d9679d31e12"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aWrongKeyALimitAndAnError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"You cannot consume this service"}"""))
        assertEquals(ServiceResult.Refused, client.episodes("1"))
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "600"))
        assertEquals(ServiceResult.RateLimited(600_000), client.episodes("2"))
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "0"))
        server.enqueue(answer())
        assertEquals("a short wait, then once more", ServiceResult.Answer(emptyList<HashMatch>()), client.episodes("3"))
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(ServiceResult.Failed, client.episodes("4"))
        server.enqueue(MockResponse().setBody("<html>"))
        assertEquals(ServiceResult.Failed, client.episodes("5"))
        // The key goes to nobody else.
        server.enqueue(MockResponse().setResponseCode(301).setHeader("Location", server.url("/elsewhere").toString()))
        val before = server.requestCount
        assertEquals(ServiceResult.Failed, client.episodes("6"))
        assertEquals(before + 1, server.requestCount)
    }
}
