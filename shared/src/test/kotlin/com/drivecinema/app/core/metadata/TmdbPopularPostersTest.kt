package com.drivecinema.app.core.metadata

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

/** `TmdbClient.popularPosters` (FEAT-012): the posters behind the sign-in screen, or none. */
class TmdbPopularPostersTest {

    @Test
    fun readsThePostersAndIsEmptyWhenTmdbFailsOrThereIsNoKey() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val client = TmdbClient(apiKey = "test_key", baseUrl = server.url("/3").toString().removeSuffix("/"))
            server.enqueue(
                MockResponse().setBody(
                    """{"results":[{"id":1,"poster_path":"/a.jpg","adult":false},{"id":2,"poster_path":null},
                        {"id":3,"name":"A person"},{"id":4,"poster_path":"/x.jpg","adult":true},{"id":5,"poster_path":"/b.jpg"}]}"""
                )
            )
            server.enqueue(MockResponse().setResponseCode(500))
            assertEquals(listOf("/a.jpg", "/b.jpg"), client.popularPosters())
            assertEquals("/3/trending/all/week", server.takeRequest().requestUrl!!.encodedPath)
            assertEquals(emptyList<String>(), client.popularPosters())
        }
        assertEquals(emptyList<String>(), TmdbClient(apiKey = "").popularPosters())
    }
}
