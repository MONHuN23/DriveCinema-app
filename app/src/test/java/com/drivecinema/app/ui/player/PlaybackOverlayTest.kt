package com.drivecinema.app.ui.player

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.NativeKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.requestFocus
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.app.theme.DcFormFactor
import com.drivecinema.app.theme.LocalDcFormFactor
import com.drivecinema.app.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun key(action: Int, code: Int) = androidx.compose.ui.input.key.KeyEvent(NativeKeyEvent(action, code))

private fun SemanticsNodeInteraction.pressOk() {
    performKeyPress(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
    performKeyPress(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
}

/** FEAT-009: the controls, the TV's focus order and the end screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class PlaybackOverlayTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var focusManager: FocusManager
    private val clicks = mutableListOf<String>()

    private val audio = listOf(
        AudioTrackInfo(trackIndex = 0, label = "English", language = "eng", isSupported = true),
        AudioTrackInfo(trackIndex = 1, label = "Hungarian", language = "hun", isSupported = true)
    )

    private fun show(isTv: Boolean, content: @Composable () -> Unit) = rule.setContent {
        focusManager = LocalFocusManager.current
        CompositionLocalProvider(LocalDcFormFactor provides if (isTv) DcFormFactor.Tv else DcFormFactor.Phone, content = content)
    }

    private fun showOverlay(
        isTv: Boolean = true,
        hasPrevious: () -> Boolean = { true },
        hasNext: () -> Boolean = { true },
        hasDetails: Boolean = true,
        audioTracks: List<AudioTrackInfo> = audio
    ) = show(isTv) {
        PlaybackOverlay(
            title = PlayerTitle.of("Dark - S1E2 Lies"),
            isPlaying = true,
            currentPositionMs = 3_600_000L,
            durationMs = 7_200_000L,
            audioTracks = audioTracks,
            onPlayPauseClick = { clicks += "play" },
            onSeekRelative = { clicks += "seek $it" },
            onSeekTo = {},
            onMenuClick = { clicks += it.name },
            hasNextEpisode = hasNext(),
            onNextEpisodeClick = { clicks += "next" },
            hasPreviousEpisode = hasPrevious(),
            onPreviousEpisodeClick = { clicks += "previous" },
            hasDetails = hasDetails,
            onBackPressed = { clicks += "back" }
        )
    }

    private fun move(direction: FocusDirection) {
        rule.runOnIdle { focusManager.moveFocus(direction) }
        rule.waitForIdle()
    }

    private fun assertFocused(tag: String) = rule.onNodeWithTag(tag).assertIsFocused()

    private fun clickEveryControl() {
        listOf(
            "player_previous_episode_button", "player_rewind_button", "player_play_pause_button", "player_forward_button",
            "player_next_episode_button", "player_audio_button", "player_details_button"
        ).forEach { rule.onNodeWithTag(it).assertIsDisplayed().performClick() }
        assertEquals(listOf("previous", "seek -10000", "play", "seek 10000", "next", "AUDIO", "DETAILS"), clicks)
        rule.onNodeWithTag("player_title").assertTextEquals("Lies")
        rule.onNodeWithTag("player_eyebrow").assertTextEquals("Dark · S1 E2")
        rule.onNodeWithTag("player_time_current").assertTextEquals("1:00:00")
        rule.onNodeWithTag("player_time_left").assertTextEquals("1:00:00 left")
    }

    @Test
    fun tvControlsAllWorkAndThereIsNoBackButton() {
        showOverlay()
        clickEveryControl()
        rule.onNodeWithTag("player_back_button").assertDoesNotExist()
    }

    @Test
    fun landscapePhoneControlsAllWork() {
        showOverlay(isTv = false)
        clickEveryControl()
        rule.onNodeWithTag("player_back_button").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h923dp")
    fun uprightPhoneShowsTheTextAndTimelineBelowThePicture() {
        showOverlay(isTv = false)
        clickEveryControl()
        val play = rule.onNodeWithTag("player_play_pause_button").getBoundsInRoot()
        val title = rule.onNodeWithTag("player_title").getBoundsInRoot()
        val timeline = rule.onNodeWithTag("player_timeline_scrubber").getBoundsInRoot()
        assertTrue("title below the buttons", title.top > play.bottom)
        assertTrue("timeline below the title", timeline.top >= title.bottom)
    }

    @Test
    fun whatIsNotThereHasNoButton() {
        showOverlay(hasPrevious = { false }, hasNext = { false }, hasDetails = false, audioTracks = emptyList())
        listOf("previous_episode", "next_episode", "details", "audio", "subtitle").forEach {
            rule.onNodeWithTag("player_${it}_button").assertDoesNotExist()
        }
    }

    @Test
    fun dpadWalksDetailsTimelineAndTheButtonRow() {
        showOverlay()
        rule.onNodeWithTag("player_details_button").requestFocus()
        move(FocusDirection.Down)
        assertFocused("player_timeline_scrubber")
        move(FocusDirection.Down)
        assertFocused("player_play_pause_button")
        move(FocusDirection.Down)
        assertFocused("player_play_pause_button")

        for (tag in listOf("forward", "next_episode", "audio")) {
            move(FocusDirection.Right)
            assertFocused("player_${tag}_button")
        }
        for (tag in listOf("next_episode", "forward", "play_pause", "rewind", "previous_episode")) {
            move(FocusDirection.Left)
            assertFocused("player_${tag}_button")
        }
        rule.onNodeWithText("Previous episode").assertDoesNotExist() // the name under it is only for the eyes

        move(FocusDirection.Up)
        assertFocused("player_timeline_scrubber")
        move(FocusDirection.Up)
        assertFocused("player_details_button")
        move(FocusDirection.Left)
        assertFocused("player_details_button")
    }

    @Test
    fun leftAndRightOnTheTimelineSeek() {
        showOverlay()
        val timeline = rule.onNodeWithTag("player_timeline_scrubber")
        timeline.requestFocus()
        timeline.performKeyPress(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
        timeline.performKeyPress(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(listOf("seek -10000", "seek 10000"), clicks)
    }

    @Test
    fun okClicksTheFocusedButtonOnce() {
        showOverlay()
        val play = rule.onNodeWithTag("player_play_pause_button")
        play.requestFocus()
        play.pressOk()
        assertEquals(listOf("play"), clicks)
    }

    /** The F-32 lesson: a focused button that disappears hands the focus on, so OK never reaches nothing. */
    @Test
    fun whenAFocusedEpisodeButtonDisappearsFocusMovesToPlayPause() {
        var hasPrevious by mutableStateOf(true)
        var hasNext by mutableStateOf(true)
        showOverlay(hasPrevious = { hasPrevious }, hasNext = { hasNext })
        rule.onNodeWithTag("player_previous_episode_button").requestFocus()
        assertFocused("player_previous_episode_button")
        hasPrevious = false
        rule.waitForIdle()
        assertFocused("player_play_pause_button")

        rule.onNodeWithTag("player_next_episode_button").requestFocus()
        assertFocused("player_next_episode_button")
        hasNext = false
        rule.waitForIdle()
        assertFocused("player_play_pause_button")
    }

    private fun showEnd(title: String, next: String?, canOpenPage: Boolean = true, isTv: Boolean = true) = show(isTv) {
        PlayerEndScreen(
            title = PlayerTitle.of(title),
            next = next?.let(PlayerTitle::of),
            nextInfo = null,
            onNextEpisode = { clicks += "next" },
            onWatchAgain = { clicks += "again" },
            onOpenPage = if (canOpenPage) ({ clicks += "page" }) else null,
            onBack = { clicks += "back" }
        )
    }

    /**
     * Report 2026-10-26: on the TV, the end card's buttons did nothing: the focused play/pause button leaves the screen
     * when the video ends, so nothing had focus. The end screen takes it.
     */
    @Test
    fun theEndScreenTakesTheFocusSoOkPlaysTheNextEpisode() {
        showEnd("Dark - S1E2 Lies", "Dark - S1E3 Past and Present")
        rule.onNodeWithText("Next up · S1 E3").assertIsDisplayed()
        rule.onNodeWithText("Past and Present").assertIsDisplayed()
        rule.onNodeWithTag("player_next_episode_button").assertIsFocused().pressOk()
        move(FocusDirection.Right)
        rule.onNodeWithTag("player_watch_again_button").assertIsFocused().pressOk()
        move(FocusDirection.Right)
        rule.onNodeWithTag("player_end_back_button").assertIsFocused().pressOk()
        assertEquals(listOf("next", "again", "page"), clicks)
    }

    @Test
    @Config(qualifiers = "w411dp-h923dp")
    fun theUprightEndScreenHasTheSameChoices() {
        showEnd("Dark - S1E2 Lies", "Dark - S1E3 Past and Present", isTv = false)
        listOf("player_next_episode_button", "player_watch_again_button", "player_end_back_button", "player_back_button")
            .forEach { rule.onNodeWithTag(it).assertIsDisplayed().performClick() }
        assertEquals(listOf("next", "again", "page", "back"), clicks)
    }

    @Test
    fun aFinishedFilmOffersItsPageAndWatchingAgain() {
        showEnd("Red Meridian", next = null)
        rule.onNodeWithText("Red Meridian is marked as watched.").assertIsDisplayed()
        rule.onNodeWithText("Back to the film").assertExists()
        rule.onNodeWithTag("player_end_back_button").assertIsFocused().pressOk()
        rule.onNodeWithTag("player_watch_again_button").performClick()
        assertEquals(listOf("page", "again"), clicks)
    }

    @Test
    fun withoutACatalogItemTheEndCardGoesBack() {
        showEnd("Red Meridian", next = null, canOpenPage = false)
        rule.onNodeWithText("Back").performClick()
        assertEquals(listOf("back"), clicks)
    }

    @Test
    fun playerExitsSurviveTheResultIntent() {
        val play = PlayerExit.PlayEpisode("e1", "Dark - S1E1 Secrets")
        assertEquals(play, PlayerExit.from(play.toIntent()))
        val details = PlayerExit.OpenDetails("e2")
        assertEquals(details, PlayerExit.from(details.toIntent()))
        assertNull("plain Back", PlayerExit.from(null))
        assertNull("no exit extras", PlayerExit.from(Intent()))
    }

    @Test
    fun detailsOpensTheFilmsPageOrTheSeriesPage() {
        val film = MediaItemEntity("film", MediaType.MOVIE, "Alien", parentFolderId = "films")
        val episode = MediaItemEntity("e1", MediaType.EPISODE, "Secrets", parentFolderId = "s1", seriesId = "dark")
        val looseEpisode = MediaItemEntity("e9", MediaType.EPISODE, "Loose", parentFolderId = "s1")
        assertEquals(Screen.MovieDetails("film"), PlayerExit.detailsScreen(film))
        assertEquals(Screen.SeriesDetails("dark"), PlayerExit.detailsScreen(episode))
        assertNull("an episode without a series has no page", PlayerExit.detailsScreen(looseEpisode))
        assertNull("deleted meanwhile", PlayerExit.detailsScreen(null))
    }
}
