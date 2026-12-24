package com.drivecinema.app.ui.details

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.test.core.app.ApplicationProvider
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.player.TokenProvider
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.app.ui.player.PlaybackSource
import com.drivecinema.app.ui.player.ResolvedPlayback
import com.drivecinema.app.ui.player.PreviewSetting
import com.drivecinema.app.ui.player.Previews
import com.drivecinema.app.ui.player.newPreviewPlayer
import com.drivecinema.app.ui.player.startPreview
import com.drivecinema.app.ui.tv.FakePreviewPlayer
import com.drivecinema.app.ui.tv.LocalTvPreview
import com.drivecinema.app.ui.tv.rememberTvPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEAT-008: the series page's muted preview: when it starts, what stops it, and that it is off unless turned on. */
@OptIn(ExperimentalTestApi::class) // keyDown / keyUp
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class EpisodePreviewTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val player = FakePreviewPlayer()
    private val calls get() = player.calls

    private var copy: ResolvedPlayback.Playable? = ResolvedPlayback.Playable(PlaybackSource.Drive("d1"), 860_000)

    private val episodes = (1..3).map {
        EpisodeItem(id = "e$it", title = "Title $it", season = 1, episode = it, positionMs = if (it == 1) 860_000 else 0, durationMs = if (it == 1) 1_380_000 else 0)
    }
    private val isShown = mutableStateOf(true)

    private fun show(mode: PreviewMode = PreviewMode.MUTED) {
        val previews = Previews(mode = { mode }, newPlayer = { player.player }, resolve = { copy })
        rule.mainClock.autoAdvance = false
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                if (isShown.value) CompositionLocalProvider(LocalTvPreview provides rememberTvPreview(previews)) {
                    TvSeriesDetailsScreen(
                        SeriesEntity(id = "s", title = "Avatar"),
                        SeriesDetailsState(seasons = listOf(1), selectedSeason = 1, episodes = episodes, nextEpisode = episodes[0]),
                        onSeasonSelect = {}, onEpisodeClick = {}
                    )
                }
            }
        }
        advance(100)
    }

    private fun advance(millis: Long) {
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }

    private fun firstFrame() {
        rule.runOnUiThread { player.firstFrame() }
        advance(100)
    }

    private fun focus(episode: String) {
        rule.onNodeWithTag("tv_episode_$episode").requestFocus()
        advance(50)
    }

    private fun isPreviewing() = rule.onAllNodes(hasText("Preview")).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aRestingFocusStartsThePreviewWhereTheEpisodeResumes() {
        show()
        advance(3_000)
        assertEquals("nothing plays while Play has the focus", emptyList<String>(), calls)

        focus("e1")
        advance(750)
        assertEquals(emptyList<String>(), calls)
        advance(400)
        assertEquals(listOf("start 860000"), calls)
        assertFalse("the still stays until there is a picture", isPreviewing())
        rule.onNodeWithText("Resume from 14:20").assertExists()

        firstFrame()
        assertTrue(isPreviewing())
        rule.onNodeWithText("14:20").assertExists()
        rule.onNodeWithText("23:00").assertExists()
        rule.onNodeWithText("Resume from 14:20").assertDoesNotExist()
    }

    @Test
    fun itStopsAfterTwentySeconds() {
        show()
        focus("e1")
        advance(1_700)
        firstFrame()
        advance(19_000)
        assertTrue(isPreviewing())
        advance(1_500)
        assertFalse(isPreviewing())
        advance(5_000)
        assertEquals("it doesn't start again by itself", listOf("start 860000", "stop"), calls)
    }

    @Test
    fun anArrowKeyStopsItAtOnceAndTheNextEpisodeStartsAfterItsOwnRest() {
        show()
        focus("e1")
        advance(1_700)
        firstFrame()

        rule.onNodeWithTag("tv_episode_e1").performKeyInput { keyDown(Key.DirectionDown) }
        advance(50)
        assertFalse(isPreviewing())
        assertEquals(listOf("start 860000", "stop"), calls)
        advance(3_000)
        assertEquals("none starts while the key is held", 2, calls.size)

        rule.onNodeWithTag("tv_episode_e2").performKeyInput { keyUp(Key.DirectionDown) }
        advance(50)    // the page sees the released key
        advance(750)
        assertEquals(2, calls.size)
        advance(400)
        assertEquals(3, calls.size)
    }

    @Test
    fun withoutAPictureInFourSecondsTheStillStays() {
        show()
        focus("e1")
        advance(1_700)
        advance(4_000)
        assertEquals(listOf("start 860000", "stop"), calls)
        firstFrame()
        assertFalse("too late", isPreviewing())
    }

    @Test
    fun anErrorOrNoPlayableCopyKeepsTheStill() {
        show()
        focus("e1")
        advance(1_700)
        rule.runOnUiThread { player.listener.onPlayerError(PlaybackException("x", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)) }
        advance(100)
        assertEquals(listOf("start 860000", "stop"), calls)
        assertFalse(isPreviewing())

        copy = null
        focus("e2")
        advance(3_000)
        assertEquals("nothing started", 1, calls.count { it.startsWith("start") })
    }

    @Test
    fun anotherScreenInFrontStopsItAndLeavingThePageReleasesThePlayer() {
        show()
        focus("e1")
        advance(1_700)
        firstFrame()
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        assertEquals("stop", calls.last())

        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        advance(100)
        assertFalse(isPreviewing())
        rule.runOnIdle { isShown.value = false }
        rule.waitForIdle()
        advance(100)
        assertEquals("release", calls.last())
    }

    @Test
    fun withTheSettingOffNothingPlays() {
        assertEquals(PreviewMode.OFF, PreviewSetting(ApplicationProvider.getApplicationContext()).mode())
        show(PreviewMode.OFF)
        focus("e1")
        advance(5_000)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun whoHadEpisodePreviewsOnKeepsThemMuted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("drivecinema_settings", Context.MODE_PRIVATE).edit().putBoolean("episode_previews_enabled", true).commit()
        val setting = PreviewSetting(context)
        assertEquals(PreviewMode.MUTED, setting.mode())
        setting.setMode(PreviewMode.OFF)
        assertEquals(PreviewMode.OFF, setting.mode())
    }

    @Test
    fun thePreviewPlayerHasSoundOnlyWhenAsked() {
        val preview = newPreviewPlayer(ApplicationProvider.getApplicationContext(), object : TokenProvider {
            override fun getAccessToken() = ""
            override fun forceRefresh() = ""
        })
        preview.startPreview(Uri.parse("file:///none.mkv"), 0, withSound = false)
        assertTrue(C.TRACK_TYPE_AUDIO in preview.trackSelectionParameters.disabledTrackTypes)
        preview.startPreview(Uri.parse("file:///none.mkv"), 0, withSound = true)
        assertFalse(C.TRACK_TYPE_AUDIO in preview.trackSelectionParameters.disabledTrackTypes)
        preview.release()
    }
}
