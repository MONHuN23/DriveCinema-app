package com.drivecinema.desktop.importer

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** IMP-008: the only requests that can change anything on Drive, as they are sent. */
class DriveWriteClientTest {
    private val drive = FakeDrive()

    @After
    fun tearDown() = drive.close()

    @Test
    fun onlyListsCreatesUploadsAndRenames() {
        val client = drive.client()
        val season = client.createFolder("Season 01", "root").id
        val file = drive.file("old.mkv", "root", ByteArray(4))
        client.listChildren("root")
        client.findByName("root", "it's.mkv")
        client.updateFile(file, newName = "Show S01E01.mkv", addParentId = season, removeParentId = "root")
        val session = client.startUpload("New.mkv", season, 3, "video/x-matroska")
        client.uploadChunk(session, ByteArray(3), 0, 3)

        assertEquals(
            listOf(
                "POST /drive/v3/files", "GET /drive/v3/files", "GET /drive/v3/files", "PATCH /drive/v3/files/$file",
                "POST /upload/drive/v3/files", "PUT /upload/session/s1"
            ),
            drive.calls
        )
        assertTrue(drive.urls.filter { "session" !in it.encodedPath }.all { it.queryParameter("supportsAllDrives") == "true" })
        assertFalse("nothing is ever deleted", drive.calls.any { it.startsWith("DELETE") })
        assertEquals(listOf("Show S01E01.mkv", "New.mkv"), drive.childrenOf(season).map { it.name })
    }

    @Test
    fun aNewNameAloneLeavesTheFolderAndAMoveAloneTheName() {
        val client = drive.client()
        val file = drive.file("old.mkv", "a", ByteArray(4))
        client.updateFile(file, newName = "new.mkv")
        assertEquals(setOf("supportsAllDrives", "fields"), drive.urls.last().queryParameterNames)
        client.updateFile(file, addParentId = "b", removeParentId = "a")
        assertEquals("new.mkv" to "b", drive.items.single().let { it.name to it.parent })
    }

    /** OkHttp follows none by itself; `TokenRefreshInterceptor` does, and drops the token for any host but Google's. */
    @Test
    fun aRedirectTakesTheTokenNowhereElse() {
        MockWebServer().use { other ->
            other.enqueue(MockResponse().setBody("{}"))
            other.start()
            val loopback = OkHttpClient.Builder().dns(object : Dns { override fun lookup(hostname: String) = listOf(InetAddress.getByName("127.0.0.1")) }).build()
            val client = drive.client(loopback)
            assertFalse(client.client.followRedirects || client.client.followSslRedirects)
            drive.failures += "PATCH" to MockResponse().setResponseCode(302).setHeader("Location", "http://elsewhere.example:${other.port}/steal")
            client.updateFile("x", newName = "y")
            assertNull(other.takeRequest().getHeader("Authorization"))
            assertEquals("Bearer ya29.test", drive.authorizations.single())
        }
    }
}
