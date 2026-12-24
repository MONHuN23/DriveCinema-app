package com.drivecinema.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.drivecinema.app.core.player.PlayerItemInfo
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.desktop.player.AudioTrackOption
import com.drivecinema.desktop.player.VlcTracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class PlayerControlsTest : SceneTest() {

    private val episode = PlayerTitle("Into the Storm", "Avatar Seven Havens", "S1 E2")
    private val info = PlayerItemInfo(episode, "The episode's own description.", "22 min · 1080p", "1080p · H.264", "Google Drive", "1.2 GB", null)
    private val base = PlayerControlsState(
        episode, info, positionMs = 842_000, durationMs = 1_380_000,
        subtitles = listOf(AudioTrackOption(3, "Hungarian · Magyar", "SRT"), AudioTrackOption(4, "English", "SRT")), selectedSubtitle = 3,
        audioTracks = listOf(AudioTrackOption(1, "Hungarian · Magyar", "AC-3 (Dolby Digital) · Stereo"), AudioTrackOption(2, "English", "E-AC-3 (Dolby Digital Plus) · 5.1")),
        selectedAudio = 1, previousEpisode = "Avatar - S1E1 Home", nextEpisode = "Avatar - S1E3 The Order"
    )

    @Test
    fun aTrackMenuOpensFromItsButtonAndPickingATrackClosesIt() {
        var state by mutableStateOf(base)
        var picked: Int? = null
        show {
            Box(Modifier.fillMaxSize()) {
                PlayerBottomBar(state, PlayerControlsActions(openMenu = { state = state.copy(menu = it) }, selectSubtitle = { picked = it }), Modifier.align(Alignment.BottomCenter))
            }
        }
        assertTrue("14:02 · 8:58 left" in texts())
        assertFalse("Off" in texts())
        click("Subtitles")
        assertEquals(PlayerMenu.SUBTITLES, state.menu)
        assertTrue(texts().containsAll(listOf("Off", "English", "SRT")))
        click("Off")
        assertEquals(VlcTracks.OFF, picked)
        assertEquals(null, state.menu)
    }

    @Test
    fun theKeyboardMovesThroughTheMenuAndPicksWithEnter() {
        var picked: Int? = null
        show { PlayerBottomBar(base.copy(menu = PlayerMenu.AUDIO), PlayerControlsActions(selectAudio = { picked = it })) }
        listOf(Key.DirectionDown, Key.DirectionDown, Key.Enter).forEach { key ->
            scene!!.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
            scene!!.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
            settle()
        }
        assertEquals(2, picked)
    }

    @Test
    fun aFilmHasNoEpisodeButtonsAndNoMenusWithoutTracks() {
        show { PlayerBottomBar(PlayerControlsState(PlayerTitle("Red Meridian"), durationMs = 1000), PlayerControlsActions()) }
        assertFalse(texts().any { it in listOf("Next episode", "Subtitles", "Audio") })
    }

    @Test
    fun aNarrowWindowKeepsTheButtonsWithoutTheirLabels() {
        show(width = 800) { PlayerBottomBar(base, PlayerControlsActions()) }
        assertFalse("Subtitles" in texts())
        assertTrue(nodes().any { "Subtitles" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
        assertTrue(nodes().filter { it.config.getOrNull(SemanticsActions.OnClick) != null }.all { it.boundsInRoot.right <= 800f && it.boundsInRoot.width > 0 })
    }

    @Test
    fun detailsSayWhereItPlaysFromAndOpenThePage() {
        var opened = false
        show { PlayerTopBar(base.copy(menu = PlayerMenu.DETAILS), PlayerControlsActions(openPage = { opened = true })) }
        assertTrue(texts().containsAll(listOf("Avatar Seven Havens · S1 E2", "1080p · H.264", "Google Drive · 1.2 GB")))
        click("Open series page")
        assertTrue(opened)
    }

    @Test
    fun theTimelineNamesTheTimeUnderTheMouse() {
        show { PlayerBottomBar(base, PlayerControlsActions()) }
        val bar = nodes().first { "Position in the video" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.boundsInRoot
        scene!!.sendPointerEvent(PointerEventType.Move, Offset(bar.center.x, bar.center.y))
        settle()
        assertTrue("11:30" in texts())
    }

    @Test
    fun theEndOffersTheNextEpisodeOrSaysTheFilmIsWatched() {
        show { PlayerEndScreen(episode, PlayerTitle("The Order", "Avatar Seven Havens", "S1 E3"), info, {}, {}, {}, {}) }
        assertTrue(texts().containsAll(listOf("Next up · S1 E3", "The Order", "Next episode", "Watch again", "Series page")))
        scene!!.close()
        show { PlayerEndScreen(PlayerTitle("Red Meridian"), null, null, {}, {}, {}, {}) }
        assertTrue(texts().containsAll(listOf("Finished", "Red Meridian is marked as watched.", "Back to the film", "Watch again")))
    }

    @Test
    fun menusStayAgainstTheRightMarginAndTheArrowPointsAtTheButton() {
        var arrow = 0f
        val above = PlayerMenuPosition(opensDown = false, gap = 5, margin = 24) { arrow = it }
        val button = IntRect(IntOffset(1100, 740), IntSize(120, 40))
        assertEquals(IntOffset(1126, 535), above.calculatePosition(button, IntSize(1440, 810), LayoutDirection.Ltr, IntSize(290, 200)))
        assertEquals(34f, arrow)
        val below = PlayerMenuPosition(opensDown = true, gap = 5, margin = 24)
        assertEquals(IntOffset(1056, 785), below.calculatePosition(button, IntSize(1440, 810), LayoutDirection.Ltr, IntSize(360, 300)))
    }
}
