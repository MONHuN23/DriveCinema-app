package com.drivecinema.app.ui.player

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import com.drivecinema.app.core.player.TrackLabels
import com.drivecinema.app.theme.DcFormFactor
import com.drivecinema.app.theme.LocalDcFormFactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.compose.ui.test.requestFocus
import com.drivecinema.app.ui.design.assertFocusFitsVertically
import com.drivecinema.app.ui.design.DcTokens

/**
 * Task P.8, FEAT-009: the player's audio and subtitle menus (TV at 960×540 dp): one check, on the track that plays; the
 * remote starts on it; OK picks and closes; Back closes and gives the focus back to the button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TrackMenuTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun audioGroup(language: String, channels: Int, selected: Boolean, supported: Boolean = true): Tracks.Group {
        val format = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).setLanguage(language)
            .setChannelCount(channels).setSampleRate(48000).build()
        val support = if (supported) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_TYPE
        return Tracks.Group(TrackGroup("audio-$language", format), false, intArrayOf(support), booleanArrayOf(selected))
    }

    /** As in the user's file: an MKV, each audio track in its own group (both are track 0); English plays. */
    private val mkvTracks = Tracks(listOf(audioGroup("hu", 2, selected = false), audioGroup("en", 6, selected = true)))
    private val mkvAudio = AudioTrackHelper.extractAudioTracks(mkvTracks)

    private val subtitles = SubtitleTrackHelper.extractSubtitleTracks(
        Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup(
                        "subs",
                        Format.Builder().setId("1").setSampleMimeType(MimeTypes.APPLICATION_SUBRIP).setLanguage("hu").build(),
                        Format.Builder().setId("2").setSampleMimeType(MimeTypes.APPLICATION_SUBRIP).setLanguage("en").build()
                    ),
                    false, intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED), booleanArrayOf(false, true)
                )
            )
        )
    )

    private fun show(isTv: Boolean = true, content: @Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalDcFormFactor provides if (isTv) DcFormFactor.Tv else DcFormFactor.Phone, content = content)
    }

    @Test
    fun audioPanelChecksOnlyThePlayingTrack() {
        show { AudioMenu(mkvAudio, onTrackSelected = {}, onClose = {}) }

        rule.onAllNodesWithContentDescription("Selected").assertCountEquals(1)
        rule.onNodeWithTag("track_choice_1").assertIsSelected()
    }

    @Test
    fun audioRowsShowTheLanguageThenTheFormat() {
        show { AudioMenu(mkvAudio, onTrackSelected = {}, onClose = {}) }

        rule.onNodeWithText("Hungarian · Magyar").assertExists()
        rule.onNodeWithText("AC-3 (Dolby Digital) · Stereo").assertExists()
        rule.onNodeWithText("English").assertExists()
        rule.onNodeWithText("AC-3 (Dolby Digital) · 5.1").assertExists()
    }

    @Test
    fun tvRemoteStartsOnThePlayingTrack() {
        show { AudioMenu(mkvAudio, onTrackSelected = {}, onClose = {}) }
        rule.waitForIdle()

        rule.onNodeWithTag("track_choice_1").assertIsFocused()
    }

    @Test
    fun phoneDoesNotFocusARow() {
        show(isTv = false) { AudioMenu(mkvAudio, onTrackSelected = {}, onClose = {}) }
        rule.waitForIdle()

        rule.onNodeWithTag("track_choice_0").assertIsNotFocused()
        rule.onNodeWithTag("track_choice_1").assertIsNotFocused()
    }

    @Test
    fun choosingATrackSelectsItAndCloses() {
        var chosen: AudioTrackInfo? = null
        var closed = 0
        show { AudioMenu(mkvAudio, onTrackSelected = { chosen = it }, onClose = { closed++ }) }

        rule.onNodeWithTag("track_choice_0").performClick()

        assertEquals("hu", chosen?.language)
        assertEquals(1, closed)
    }

    @Test
    fun aTapOnTheScrimCloses() {
        var closed = 0
        show(isTv = false) { AudioMenu(mkvAudio, onTrackSelected = {}, onClose = { closed++ }) }

        rule.onNodeWithTag("player_menu_scrim").performClick() // the middle of the screen, left of the panel

        assertEquals(1, closed)
    }

    @Test
    fun aTrackTheDeviceCannotPlayIsDisabled() {
        val audio = AudioTrackHelper.extractAudioTracks(
            Tracks(listOf(audioGroup("en", 6, selected = true), audioGroup("de", 8, selected = false, supported = false)))
        )
        show { AudioMenu(audio, onTrackSelected = {}, onClose = {}) }

        rule.onNodeWithTag("track_choice_1").assertIsNotEnabled()
        rule.onNodeWithText("AC-3 (Dolby Digital) · 7.1 · ${TrackChoices.UNSUPPORTED}").assertExists()
    }

    @Test
    fun theMenuSitsAboveTheTvsButtonRow() {
        show { AudioMenu(mkvAudio, onTrackSelected = {}, onClose = {}) }
        rule.waitForIdle()

        val menu = rule.onNodeWithTag("player_menu", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("menu ${menu.right - menu.left} wide", menu.right - menu.left < 480.dp)
        assertEquals("in line with the buttons' right end", 912.dp, menu.right)
        assertTrue("clear of the 60 dp row, 40 dp up", menu.bottom <= 440.dp)
    }

    @Test
    fun subtitlesStartWithOffAndCheckTheShownTrack() {
        show { SubtitleMenu(subtitles, isOff = false, onTrackSelected = {}, onOff = {}, onClose = {}) }
        rule.waitForIdle()

        rule.onNodeWithTag("track_choice_0").assertExists()
        rule.onNodeWithText(TrackLabels.OFF).assertExists()
        rule.onAllNodesWithContentDescription("Selected").assertCountEquals(1)
        rule.onNodeWithTag("track_choice_2").assertIsSelected().assertIsFocused()
    }

    @Test
    fun offIsCheckedAndChosenWhileSubtitlesAreOff() {
        var off = 0
        var chosen: SubtitleTrackInfo? = null
        show { SubtitleMenu(subtitles, isOff = true, onTrackSelected = { chosen = it }, onOff = { off++ }, onClose = {}) }
        rule.waitForIdle()

        rule.onAllNodesWithContentDescription("Selected").assertCountEquals(1)
        rule.onNodeWithTag("track_choice_0").assertIsSelected().assertIsFocused().performClick()
        assertEquals(1, off)
        rule.onNodeWithTag("track_choice_1").performClick()
        assertEquals("hu", chosen?.language)
    }

    @Test
    fun focusedRowsAreNotClippedAtTheListsEnds() {
        // TV photos, 2026-10-29: the focused first row's ring was cut off at the top, the last row's at the bottom.
        // Twelve subtitle languages, so the list also scrolls.
        val many = SubtitleTrackHelper.extractSubtitleTracks(
            Tracks(listOf(Tracks.Group(
                TrackGroup("subs", *listOf("hu", "en", "de", "fr", "es", "it", "pl", "cs", "sk", "ro", "nl", "sv")
                    .mapIndexed { i, lang -> Format.Builder().setId("$i").setSampleMimeType(MimeTypes.APPLICATION_SUBRIP).setLanguage(lang).build() }
                    .toTypedArray()),
                false, IntArray(12) { C.FORMAT_HANDLED }, BooleanArray(12)
            )))
        )
        show { SubtitleMenu(many, isOff = true, onTrackSelected = {}, onOff = {}, onClose = {}) }
        rule.waitForIdle()

        for (index in (0..12) + (11 downTo 0)) {
            rule.onNodeWithTag("track_choice_$index").requestFocus()
            rule.waitForIdle()
            rule.onNodeWithTag("track_choice_$index")
                .assertFocusFitsVertically(rule.onNodeWithTag("player_menu", useUnmergedTree = true), scale = DcTokens.Focus.ROW_SCALE, what = "row $index")
        }
    }

    /** The player view with a fake player whose file has the two MKV audio tracks. */
    private class FakePlayer(tracks: Tracks) : SimpleBasePlayer(Looper.getMainLooper()) {
        var tracks = tracks
            set(value) {
                field = value
                invalidateState()
            }

        override fun getState(): State = State.Builder()
            // No video surface: the test has no picture to show.
            .setAvailableCommands(
                Player.Commands.Builder()
                    .addAll(Player.COMMAND_GET_TRACKS, Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE)
                    .build()
            )
            .setPlaylist(listOf(MediaItemData.Builder("item").setTracks(tracks).build()))
            .setPlaybackState(Player.STATE_READY)
            .build()
    }

    @Test
    fun backClosesTheMenuAndItsButtonGetsTheFocus() {
        val menu = mutableStateOf<PlayerMenuKind?>(null)
        rule.setContent {
            MinimalPlayerView(player = FakePlayer(mkvTracks), title = "Dune", onBackPressed = {}, onOpenPage = {}, isTv = true, openMenu = menu)
        }

        for ((kind, button, first) in listOf(
            Triple(PlayerMenuKind.AUDIO, "player_audio_button", "track_choice_1"),
            Triple(PlayerMenuKind.DETAILS, "player_details_button", "player_open_page_button")
        )) {
            rule.onNodeWithTag(button).performClick()
            rule.waitForIdle()
            assertEquals(kind, menu.value)
            rule.onNodeWithTag("playback_overlay_container", useUnmergedTree = true).assertExists() // the other controls stay in view
            rule.onNodeWithTag(first).assertIsFocused()

            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()

            assertNull(menu.value)
            rule.onAllNodesWithTag("player_menu", useUnmergedTree = true).assertCountEquals(0)
            rule.onNodeWithTag(button).assertIsFocused()
        }
    }

    @Test
    fun whileLoadingThePlayerSaysWhatIsStarting() {
        var available: Boolean? = null
        rule.setContent {
            MinimalPlayerView(
                player = FakePlayer(mkvTracks), title = "Dark - S1E2 Lies", onBackPressed = {}, isTv = true, isLoading = true,
                onControlsAvailableChange = { available = it }
            )
        }
        rule.onNodeWithTag("player_loading", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Dark · S1 E2").assertExists()
        rule.onAllNodesWithTag("playback_overlay_container", useUnmergedTree = true).assertCountEquals(0)
        assertEquals("Back leaves the player", false, available)
    }

    @Test
    fun aFileTheDeviceCannotShowGetsTheCardWithFocusOnBack() {
        val video = Tracks.Group(
            TrackGroup("v", Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).setHeight(2160).build()),
            false, intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE), booleanArrayOf(false)
        )
        val player = FakePlayer(mkvTracks)
        rule.setContent { MinimalPlayerView(player = player, title = "Dune", onBackPressed = {}, isTv = true) }
        rule.runOnIdle { player.tracks = Tracks(listOf(video)) }
        rule.waitForIdle()
        rule.onNodeWithText("This video can't play here").assertExists()
        rule.onNodeWithText("Video format (HEVC 2160p) is not supported by this device's decoder.").assertExists()
        rule.onNodeWithTag("player_error_back_button").assertIsFocused()
    }
}
