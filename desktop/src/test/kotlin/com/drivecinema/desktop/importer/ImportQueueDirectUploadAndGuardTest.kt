package com.drivecinema.desktop.importer

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.desktop.auth.DesktopOAuthConfig
import com.drivecinema.desktop.auth.DesktopTokenProvider
import com.drivecinema.desktop.auth.GoogleOAuth
import com.drivecinema.desktop.auth.OAuthTokenClient
import com.drivecinema.desktop.library.DesktopDatabase
import com.drivecinema.desktop.library.DesktopSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.random.Random

/** FEAT-025: uploads under a chosen name, and renamed files in a watched folder that must not upload a second time. */
class ImportQueueDirectUploadAndGuardTest {

    private lateinit var drive: FakeDrive
    private lateinit var dir: File
    private lateinit var movies: Path
    private lateinit var series: Path
    private lateinit var db: DriveCinemaDatabase
    private lateinit var settings: DesktopSettings
    private lateinit var scope: CoroutineScope
    private var now = 1_000_000L
    private val chunk = ResumableUploader.CHUNK_GRANULARITY

    @Before
    fun setUp() {
        drive = FakeDrive()
        drive.folder("Streaming", id = "lib")
        drive.folder("Films", "lib", id = "films")
        drive.folder("Series", "lib", id = "series")
        dir = Files.createTempDirectory("drivecinema-importq").toFile()
        movies = Files.createDirectories(dir.toPath().resolve("Movies"))
        series = Files.createDirectories(dir.toPath().resolve("TV"))
        db = DesktopDatabase.open(File(dir, "db").apply { mkdirs() })
        settings = DesktopSettings(File(dir, "settings.json"))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        drive.close()
        dir.deleteRecursively()
    }

    private fun tokens(scope: String = "${GoogleOAuth.DRIVE_READONLY_SCOPE} ${GoogleOAuth.DRIVE_SCOPE}") =
        DesktopTokenProvider(OAuthTokenClient(DesktopOAuthConfig("c", "s")), "1//r", "ya29.test", Long.MAX_VALUE, grantedScope = scope)

    private fun queue(client: OkHttpClient = OkHttpClient(), maxAttempts: Int = 6) = ImportQueue(
        scope, db, settings,
        driveFor = { drive.client(client) },
        uploaderFor = { ResumableUploader(it, chunkSize = chunk, maxAttempts = maxAttempts, sleep = {}) },
        clock = { now },
        quietPeriodMs = 10_000,
        runLoop = false
    )

    private fun attached(queue: ImportQueue, provider: DesktopTokenProvider = tokens()): ImportQueue = runBlocking {
        queue.attach(provider, "lib", "Streaming")
        withTimeout(5_000) { while (queue.status.value.hasWriteAccess == null) delay(10) }
        queue
    }

    private fun write(folder: Path, relative: String, bytes: ByteArray = Random(relative.hashCode()).nextBytes(chunk + 500)): Path {
        val file = folder.resolve(relative.replace('/', File.separatorChar))
        Files.createDirectories(file.parent)
        Files.write(file, bytes)
        return file
    }

    /** Two detection passes, the quiet period apart: the file counts as finished. */
    private suspend fun detect(queue: ImportQueue) {
        queue.scanOnce()
        now += 20_000
        queue.scanOnce()
    }

    private suspend fun entries() = db.importQueueDao().observeAll().first()

    private suspend fun entry(name: String): ImportQueueEntity = entries().single { it.fileName == name }

    private suspend fun ImportQueue.rename(from: Path, to: Path) = renaming(listOf(from)) {
        Files.createDirectories(to.parent)
        Files.move(from, to)
        mapOf(from to to)
    }

    @Test
    fun aFileUploadsUnderItsNewNameWithoutAnyWatchedFolder() = runBlocking {
        val queue = attached(queue())
        val file = write(dir.toPath().resolve("Downloads"), "ted.101.x264.mkv")
        assertNull(queue.enqueueDirect(file, "Series/Ted (2024)/Season 01", "ted S01E01.mkv"))
        assertTrue("the queue runs without folders", queue.status.value.isRunning)
        assertTrue(queue.uploadNext())

        val show = drive.childrenOf("series").single()
        val season = drive.childrenOf(show.id).single()
        assertEquals(listOf("ted S01E01.mkv"), drive.childrenOf(season.id).map { it.name })
        assertTrue("the local file keeps its name", Files.exists(file))
        assertTrue(queue.enqueueDirect(file, "Series/Ted (2024)/Season 01", "x.mkv")!!.contains("Already uploaded"))
    }

    @Test
    fun aSkippedVideoCanBeSentUnderAnotherName() = runBlocking {
        val queue = attached(queue())
        val file = write(series, "Ted/ted 1.mkv")
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        assertNull(queue.enqueueDirect(file, "Series/Ted (2024)/Season 01", "ted S01E01.mkv"))
        detect(queue)
        assertEquals("one entry, the chosen name", listOf("ted S01E01.mkv" to ImportState.QUEUED), entries().map { it.fileName to it.state })
    }

    @Test
    fun anUploadedVideoIsNotUploadedAgainUnderItsNewName() = runBlocking {
        val queue = attached(queue())
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        val file = write(series, "Ted (2024)/Season 1/ted.S01E01.mkv")
        detect(queue)
        while (queue.uploadNext()) Unit
        val renamed = file.resolveSibling("ted S01E01.mkv")
        queue.rename(file, renamed)
        detect(queue)
        assertTrue(!queue.uploadNext())
        assertEquals(listOf(renamed.toString() to ImportState.DONE), entries().map { it.localPath to it.state })

        // Cleared from the list, but not forgotten (BUG-029).
        now += 1_000
        queue.clearFinished()
        queue.rename(renamed, file)
        detect(queue)
        assertEquals(listOf(ImportState.DONE), entries().map { it.state })
        assertTrue(queue.entries.first().isEmpty())
    }

    @Test
    fun skippedStaysSkippedAndAReviewedVideoGoesOnWithItsNewName() = runBlocking {
        val old = write(series, "Ted (2024)/Season 1/ted.S01E01.mkv")
        val queue = attached(queue())
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        val unclear = write(series, "Ted (2024)/pilot.mkv")
        detect(queue)
        assertEquals(ImportState.NEEDS_REVIEW, entry("pilot.mkv").state)

        queue.rename(old, old.resolveSibling("ted S01E01.mkv"))
        queue.rename(unclear, series.resolve("Ted (2024)").resolve("Season 1").resolve("ted S01E02.mkv"))
        detect(queue)
        assertEquals(mapOf("ted S01E01.mkv" to ImportState.SKIPPED, "ted S01E02.mkv" to ImportState.QUEUED), entries().associate { it.fileName to it.state })
        assertEquals("Series/Ted (2024)/Season 01", entry("ted S01E02.mkv").targetFolderPath)
    }

    @Test
    fun aVideoBeingUploadedIsNotRenamed() = runBlocking {
        val queue = attached(queue())
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        val file = write(movies, "Dune (2021).mkv")
        detect(queue)
        db.importQueueDao().setState(entry("Dune (2021).mkv").importKey, ImportState.UPLOADING, null, now)
        val refused = runCatching { queue.rename(file, movies.resolve("x.mkv")) }.exceptionOrNull()
        assertTrue(refused is IOException)
        assertTrue(Files.exists(file))
    }

    @Test
    fun aClearedFoldersWaitingVideosDontUploadAnyMore() = runBlocking {
        val queue = attached(queue())
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        write(movies, "Dune (2021).mkv")
        detect(queue)
        queue.setFolder(settings, ImportFolderKind.MOVIES, null)
        assertTrue(!queue.uploadNext())
        assertEquals(ImportState.SKIPPED, entry("Dune (2021).mkv").state)
    }
}
