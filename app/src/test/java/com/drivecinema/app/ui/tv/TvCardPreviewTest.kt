package com.drivecinema.app.ui.tv

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.Lifecycle
import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.player.PlaybackSource
import com.drivecinema.app.ui.player.Previews
import com.drivecinema.app.ui.player.ResolvedPlayback
import com.drivecinema.app.ui.tv.home.TvAmbientBackdropState
import com.drivecinema.app.ui.tv.home.TvHomeCard
import com.drivecinema.app.ui.tv.home.TvOpenCardState
import com.drivecinema.app.ui.tv.home.TvOpeningCard
import com.drivecinema.app.ui.tv.home.TvPosterCardDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEAT-022: the film of an open card plays in it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvCardPreviewTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val player = FakePreviewPlayer()
    private var resumeMs = 0L
    private val resolved = mutableListOf<String>()

    private fun film(id: String) = TitleCard(movie = MediaItemEntity(id, MediaType.MOVIE, "Film $id", year = 2020, runtimeSeconds = 6000, parentFolderId = "f"))

    /** Home's card "a", a grid's "b", and "c", a series; the same film "a" is on another shelf too, as "a2". */
    private fun show(mode: PreviewMode = PreviewMode.MUTED) {
        val previews = Previews({ mode }, { player.player }) { id ->
            resolved += id
            ResolvedPlayback.Playable(PlaybackSource.Drive(id), resumeMs)
        }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val open = remember { TvOpenCardState(TvAmbientBackdropState()) }
            LaunchedEffect(open) { open.followFocus() }
            DriveCinemaTheme(isTv = true) {
                CompositionLocalProvider(LocalTvPreview provides rememberTvPreview(previews)) {
                    Row {
                        for ((key, card) in listOf("a" to film("a"), "a2" to film("a"))) {
                            TvHomeCard(card, key, open, {}, { focused, _ -> open.onFocusChanged(key, focused) }, Modifier.testTag(key))
                        }
                        for ((key, card) in listOf("b" to film("b"), "c" to TitleCard(series = SeriesEntity("c", "Series c")))) {
                            TvOpeningCard(card, key, TvPosterCardDefaults.Grid, false, open, {}, { focused, _ -> open.onFocusChanged(key, focused) }, Modifier.testTag(key))
                        }
                    }
                }
            }
        }
        advance(100)
    }

    private fun advance(millis: Long) {
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }

    private fun onPlayer(event: FakePreviewPlayer.() -> Unit) {
        rule.runOnUiThread { player.event() }
        rule.waitForIdle()
        advance(100)
    }

    private fun focus(card: String) {
        rule.onNodeWithTag(card).requestFocus()
        advance(50)
    }

    @Test
    fun aRestingFocusPlaysTheFilmATenthInWithoutRedrawingTheApp() {
        show()
        focus("a")
        advance(750)
        assertEquals(emptyList<String>(), player.calls)
        advance(500)
        assertEquals(listOf("start 600000"), player.calls)
        assertNull("nothing to draw yet", player.output)
        onPlayer { tracks() }
        assertEquals("surface", player.output)
        onPlayer { firstFrame() }
        advance(19_000)
        assertEquals(1, player.calls.size)
        advance(1_100)
        assertEquals(listOf("start 600000", "stop"), player.calls)
        assertEquals("the decoder has time to close first", "surface", player.output)
        advance(600)
        assertNull(player.output)
    }

    @Test
    fun movingOnStopsItAndTheNextFilmPlaysWhereItWasLeft() {
        show()
        focus("a")
        advance(1_800)
        onPlayer { tracks(); firstFrame() }

        resumeMs = 90_000
        focus("b")
        advance(50)
        assertEquals(listOf("start 600000", "stop"), player.calls)
        advance(1_800)
        assertEquals(listOf("start 600000", "stop", "start 90000"), player.calls)
        onPlayer { tracks(isHdr = true); firstFrame() }
        assertEquals("the TV stays out of its HDR mode", "texture", player.output)
        assertEquals(listOf("a", "b"), resolved)
    }

    @Test
    fun aSeriesAndAScreenInTheBackPlayNothingAndNeitherDoesTheSettingOff() {
        show()
        focus("c")
        advance(3_000)
        assertEquals(emptyList<String>(), player.calls)
        focus("b")
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        advance(3_000)
        assertEquals(emptyList<String>(), player.calls)
    }

    @Test
    fun turnedOffNothingIsEvenLookedUp() {
        show(PreviewMode.OFF)
        focus("a")
        advance(5_000)
        assertEquals(emptyList<String>(), player.calls + resolved)
    }
}
