package com.drivecinema.desktop.player

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.player.TokenProvider
import com.drivecinema.desktop.DesktopScreen
import com.drivecinema.desktop.library.DesktopDatabase
import com.drivecinema.desktop.ui.PlaybackRequest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DesktopPlaybackTest {

    private lateinit var dir: File
    private lateinit var db: DriveCinemaDatabase
    private lateinit var proxy: DriveStreamProxy

    @Before
    fun setUp() = runBlocking {
        dir = Files.createTempDirectory("drivecinema-play").toFile()
        db = DesktopDatabase.open(dir)
        db.mediaDao().insertMediaItems(listOf(MediaItemEntity("drive-1", MediaType.MOVIE, "Film", parentFolderId = "f")))
        proxy = DriveStreamProxy(object : TokenProvider {
            override fun getAccessToken() = "t"
            override fun forceRefresh() = "t"
        })
    }

    @After
    fun tearDown() {
        proxy.close()
        db.close()
        dir.deleteRecursively()
    }

    private fun playback(vlc: Boolean = true, codecsMissing: Boolean = false) =
        DesktopPlayback(db, vlcAvailable = { vlc }, codecsMissing = { codecsMissing })

    @Test
    fun vlcSearchNeverRunsOnTheCallersThread() = runBlocking {
        // Regression (F.11): the search ran on the Compose UI thread and froze the window on Windows.
        val caller = Thread.currentThread()
        var checkedOn: Thread? = null
        val playback = DesktopPlayback(db, vlcAvailable = { checkedOn = Thread.currentThread(); false }, codecsMissing = { false })

        assertEquals(PlaybackRequest.VlcMissing, playback.resolve("drive-1", fromStart = false, proxy).request)
        assertTrue(checkedOn != null && checkedOn !== caller)
    }

    @Test
    fun fedoraWithoutFullCodecsAsksBeforePlaying() = runBlocking {
        // BUG-042: Fedora's ffmpeg-free VLC read an HEVC film to the end in seconds and the app called it finished.
        assertEquals(PlaybackRequest.CodecsMissing, playback(codecsMissing = true).resolve("drive-1", fromStart = false, proxy).request)
        // VLC itself missing is still asked first.
        assertEquals(PlaybackRequest.VlcMissing, playback(vlc = false, codecsMissing = true).resolve("drive-1", fromStart = false, proxy).request)
    }

    @Test
    fun codecCheckNeverRunsOnTheCallersThread() = runBlocking {
        val caller = Thread.currentThread()
        var checkedOn: Thread? = null
        val playback = DesktopPlayback(db, vlcAvailable = { true }, codecsMissing = { checkedOn = Thread.currentThread(); false })

        playback.resolve("drive-1", fromStart = false, proxy)
        assertTrue(checkedOn != null && checkedOn !== caller)
    }

    @Test
    fun driveTitleStreamsThroughTheProxyFromTheResumePoint() = runBlocking {
        db.playbackProgressDao().saveProgress(PlaybackProgressEntity("drive-1", 1_500_000, 7_200_000))

        val resumed = playback().resolve("drive-1", fromStart = false, proxy)
        val ready = resumed.request as PlaybackRequest.Ready
        assertEquals(proxy.urlFor("drive-1"), ready.url)
        assertEquals(1_500_000L, ready.startMs)
        assertEquals("drive-1", resumed.progressKey)

        val restarted = playback().resolve("drive-1", fromStart = true, proxy).request as PlaybackRequest.Ready
        assertEquals(0L, restarted.startMs)
    }

    @Test
    fun missingVlcOffersToInstallIt() = runBlocking {
        val resolved = playback(vlc = false).resolve("drive-1", false, proxy)
        assertEquals(PlaybackRequest.VlcMissing, resolved.request)
        assertNull(resolved.progressKey)
    }

    @Test
    fun anEpisodeKnowsItsNeighboursItsPageAndWhereItPlaysFrom() = runBlocking {
        db.mediaDao().insertSeries(listOf(SeriesEntity("s", "Show")))
        db.mediaDao().insertMediaItems((1..3).map {
            MediaItemEntity("e$it", MediaType.EPISODE, "Part $it", parentFolderId = "f", seriesId = "s", seasonNumber = 1, episodeNumber = it)
        })
        val playback = playback()
        assertEquals("e1" to "Show - S1E1 Part 1", playback.previousEpisode("e2"))
        assertEquals("e3" to "Show - S1E3 Part 3", playback.nextEpisode("e2"))
        assertNull(playback.previousEpisode("e1"))
        assertNull(playback.previousEpisode("drive-1"))
        assertEquals(DesktopScreen.SeriesDetails("s", "Show"), playback.page("e2"))
        assertEquals(DesktopScreen.MovieDetails("drive-1", "Film"), playback.page("drive-1"))
        assertEquals("Show · S1 E2", playback.info("e2")?.titles?.eyebrow)
    }

    @Test
    fun signedOutOrMissingTitlesCannotPlay() = runBlocking {
        assertTrue(playback().resolve("drive-1", false, proxy = null).request is PlaybackRequest.Unavailable)
        assertTrue(playback().resolve("local:gone", false, proxy).request is PlaybackRequest.Unavailable)
    }
}
