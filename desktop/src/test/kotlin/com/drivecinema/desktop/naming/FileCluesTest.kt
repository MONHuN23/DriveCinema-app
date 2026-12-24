package com.drivecinema.desktop.naming

import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.ContainerInfo
import com.drivecinema.desktop.importer.FakeDrive
import com.drivecinema.desktop.player.VlcMetadata
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.co.caprica.vlcj.media.Meta
import java.io.File
import java.io.IOException
import java.nio.file.Files

class FileCluesTest {
    private val drive = FakeDrive()
    private val dir = Files.createTempDirectory("drivecinema-clues").toFile()

    @After
    fun tearDown() {
        drive.close()
        dir.deleteRecursively()
    }

    @Test
    fun partsOfALocalAndOfADriveFile() {
        val bytes = ByteArray(1000) { it.toByte() }
        val local = File(dir, "a.mkv").apply { writeBytes(bytes) }
        val id = drive.file("a.mkv", "root", bytes)
        LocalByteRangeReader(local.toPath()).use { onDisk ->
            for (reader in listOf(onDisk, DriveByteRangeReader(drive.client(), id, 1000))) {
                assertEquals(1000L, reader.size)
                assertArrayEquals(bytes.copyOfRange(10, 30), reader.read(10, 20))
                assertArrayEquals("the end of the file", bytes.copyOfRange(990, 1000), reader.read(990, 20))
            }
        }
        assertEquals(listOf(10..29, 990..1009), drive.ranges)
        assertEquals("Bearer ya29.test", drive.authorizations.last())
    }

    /** A server that ignores the range sends the whole film: only the part asked for is taken, and never a wrong one. */
    @Test
    fun aRangeThatIsIgnored() {
        val whole = MockResponse().setBody("0123456789")
        drive.failures += "GET /drive/v3/files/x" to whole
        assertEquals("0123", String(drive.client().readRange("x", 0, 4)))
        drive.failures += "GET /drive/v3/files/x" to whole
        assertThrows(IOException::class.java) { drive.client().readRange("x", 4, 4) }
    }

    @Test
    fun anOfflineDriveStopsAtTheFirstFile() = runBlocking {
        repeat(2) { drive.failures += "GET /drive/v3/files/" to MockResponse().setResponseCode(503) }
        val files = listOf("a", "b", "c").map { CandidateFile(it, "$it.mkv", "root", sizeBytes = 500_000) }
        val found = FileClues({ drive.client() }).lookInto(files, StorageKind.DRIVE, emptyList())
        assertEquals(files, found.files)
        assertEquals("Drive couldn't be read, so not every file was looked into.", found.notice)
        assertEquals(1, drive.calls.size)
    }

    @Test
    fun vlcIsAskedOnlyForOtherLocalContainers() = runBlocking {
        val asked = mutableListOf<String>()
        val clues = FileClues({ drive.client() }, readWithVlc = { asked += it.fileName.toString(); ContainerInfo("Pilot", durationSeconds = 60) })
        val files = listOf("a.avi", "b.mkv").map { name -> File(dir, name).apply { writeText("x") }.let { CandidateFile(it.path, name, dir.path) } }
        val found = clues.lookInto(files, StorageKind.LOCAL, emptyList()).files
        assertEquals(listOf("a.avi"), asked)
        assertEquals("Pilot" to 60, found[0].container?.title to found[0].durationSeconds)
        assertNull(found[1].container)
        clues.lookInto(listOf(CandidateFile("d", "a.avi", "root", sizeBytes = 5)), StorageKind.DRIVE, emptyList())
        assertEquals(1, asked.size)
    }

    @Test
    fun aFileNameFromVlcIsNoTitle() {
        assertEquals(ContainerInfo(durationSeconds = 90), VlcMetadata.info("a.avi", 90_500) { if (it == Meta.TITLE) "a.avi" else null })
        val tags = mapOf(Meta.TITLE to "Törés", Meta.SHOW_NAME to "Breaking Bad", Meta.SEASON to "2", Meta.EPISODE to "5")
        assertEquals(ContainerInfo("Törés", "Breaking Bad", 2, 5), VlcMetadata.info("a.avi", -1, tags::get))
    }

    @Test
    fun theKeyStaysInItsOwnFile() {
        val file = File(dir, "opensubtitles-key")
        val key = OpenSubtitlesKey(file)
        assertNull(key.get())
        assertTrue(key.set("  abcdefgh12345678\n"))
        assertEquals("abcdefgh12345678", OpenSubtitlesKey(file).get())
        for (wrong in listOf("two words here", "line\nbreak-inside", "kulcsőőőőő", "short")) assertFalse(wrong, key.set(wrong))
        assertEquals("abcdefgh12345678", key.get())
        assertFalse(key.toString().contains("abcdefgh"))
        assertTrue(key.set(null))
        assertNull(OpenSubtitlesKey(file).get())
        assertFalse(file.exists())
    }
}
