package com.drivecinema.app.ui.player

import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.closeInstanceForTests
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.getInstance
import com.drivecinema.app.core.skipintro.EpisodeSegments
import com.drivecinema.app.core.skipintro.IntroTimes
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** FEAT-018: "Next episode" over the credits, as the player view shows it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class NextEpisodePromptTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val prompt = "player_next_episode_prompt"
    private var controls by mutableStateOf(false)
    private var dismissed by mutableStateOf(false)
    private var plays = 0

    private fun show(isTv: Boolean, next: String? = "Show - S1E3 Next", outro: IntroTimes? = IntroTimes(1_300_000, 1_440_000)) {
        val player = PausedPlayer(positionMs = 1_350_000, durationMs = 1_440_000)
        rule.setContent {
            MinimalPlayerView(
                player = player, title = "Show - S1E2 Now", onBackPressed = {}, isTv = isTv,
                nextEpisodeTitle = next, onNextEpisodeClick = { plays++ },
                controlsVisible = controls, onControlsVisibilityChange = { controls = it },
                outro = outro, nextPromptDismissed = dismissed, onHideNextPrompt = { dismissed = true }
            )
        }
        rule.waitForIdle()
    }

    @Test
    fun onTheTvItTakesTheFocusOnceTheControlsAreGoneAndGivesItBack() {
        controls = true
        show(isTv = true)
        rule.onNodeWithTag(prompt).assertDoesNotExist()
        rule.onNodeWithTag("player_play_pause_button").assertIsFocused()

        controls = false
        rule.waitForIdle()
        rule.onNodeWithTag("player_play_pause_button").assertDoesNotExist()
        rule.onNodeWithTag(prompt).assertIsFocused()

        controls = true
        rule.waitForIdle()
        rule.onNodeWithTag(prompt).assertDoesNotExist()
        rule.onNodeWithTag("player_play_pause_button").assertIsFocused()
        rule.onNodeWithTag("player_next_episode_button").assertExists()
    }

    @Test
    fun onThePhoneATapPlaysAndBackHides() {
        show(isTv = false)
        rule.onNodeWithTag(prompt).assertIsNotFocused()
        rule.onNodeWithTag(prompt).performClick()
        assertEquals(1, plays)

        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertTrue(dismissed)
        rule.onNodeWithTag(prompt).assertDoesNotExist()
        assertFalse("Back only hid the button", rule.activity.isFinishing)
    }

    @Test
    fun theLastEpisodeHasNone() {
        show(isTv = true, next = null)
        rule.onNodeWithTag(prompt).assertDoesNotExist()
    }

    @Test
    fun withoutCreditsTimesNinetySecondsBeforeTheEndIsTooEarly() {
        show(isTv = true, outro = null)
        rule.onNodeWithTag(prompt).assertDoesNotExist()
    }

    private class PausedPlayer(private val positionMs: Long, private val durationMs: Long) : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(listOf(MediaItemData.Builder("episode").setMediaItem(MediaItem.EMPTY).setDurationUs(durationMs * 1000).build()))
            .setContentPositionMs(positionMs)
            .setPlaybackState(Player.STATE_READY)
            .build()

        override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> = com.google.common.util.concurrent.Futures.immediateVoidFuture()
        override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> = com.google.common.util.concurrent.Futures.immediateVoidFuture()
    }
}

/** FEAT-018's remote keys and BUG-015's start position, in the real activity. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class PlayerActivityStartAndPromptTest {

    @After
    fun closeDatabase() = DriveCinemaDatabase.closeInstanceForTests()

    private fun intent() = Intent(ApplicationProvider.getApplicationContext(), PlayerActivity::class.java)
        .putExtra(PlayerActivity.EXTRA_DRIVE_FILE_ID, "copy-a")

    private fun field(name: String) = PlayerActivity::class.java.getDeclaredField(name).apply { isAccessible = true }

    @Suppress("UNCHECKED_CAST")
    private fun <T> PlayerActivity.state(name: String) = field(name).get(this) as MutableState<T>

    private fun startPosition(intent: Intent): Long {
        val db = DriveCinemaDatabase.getInstance(ApplicationProvider.getApplicationContext())
        // Copy A was left at 20:00; the title was finished on another copy since then.
        runBlocking { db.playbackProgressDao().saveProgress(PlaybackProgressEntity("copy-a", 1_200_000L, 2_400_000L, lastWatchedAt = 1L)) }
        var position = -1L
        ActivityScenario.launch<PlayerActivity>(intent).use { scenario ->
            val deadline = System.currentTimeMillis() + 5_000
            while (position < 0 && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
                shadowOf(Looper.getMainLooper()).idle()
                scenario.onActivity { activity ->
                    val player = field("player").get(activity) as ExoPlayer
                    if (player.mediaItemCount > 0) position = player.currentPosition
                }
            }
        }
        return position
    }

    @Test
    fun aResolvedStartFromTheBeginningIgnoresThisCopysOldPosition() {
        assertEquals(0L, startPosition(intent().putExtra(PlayerActivity.EXTRA_START_POSITION_MS, 0L)))
    }

    @Test
    fun withoutAStartPositionTheCopysOwnResumePointCounts() {
        assertEquals(1_200_000L, startPosition(intent()))
    }

    @Test
    fun overTheCreditsBackHidesTheDpadShowsTheControlsAndOkGoesOn() {
        ActivityScenario.launch<PlayerActivity>(intent().putExtra(PlayerActivity.EXTRA_NEXT_EPISODE_ID, "e3")).use { scenario ->
            scenario.onActivity { activity ->
                // Only the keys are tested here: a player that stands in the credits replaces the real one.
                val real = field("player").get(activity) as ExoPlayer
                field("player").set(activity, java.lang.reflect.Proxy.newProxyInstance(
                    ExoPlayer::class.java.classLoader, arrayOf(ExoPlayer::class.java)
                ) { _, method, args ->
                    when (method.name) {
                        "getCurrentPosition" -> 1_350_000L
                        "getDuration" -> 1_440_000L
                        else -> method.invoke(real, *(args ?: emptyArray()))
                    }
                })
                activity.state<EpisodeSegments>("segments").value = EpisodeSegments(outro = IntroTimes(1_300_000, 1_440_000))
                field("controlsAvailable").setBoolean(activity, true)
                activity.state<Boolean>("isControlsVisible").value = false

                assertTrue(activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
                assertTrue(activity.state<Boolean>("nextPromptDismissed").value)
                assertFalse(activity.isFinishing)
                assertFalse("the controls stay hidden", activity.state<Boolean>("isControlsVisible").value)

                activity.state<Boolean>("nextPromptDismissed").value = false
                assertTrue(activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)))
                assertTrue("the D-pad brings up the controls", activity.state<Boolean>("isControlsVisible").value)
                assertFalse(field("switchingEpisode").getBoolean(activity))

                activity.state<Boolean>("isControlsVisible").value = false
                assertTrue(activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)))
                assertTrue("OK goes on to the next episode", field("switchingEpisode").getBoolean(activity))
                field("player").set(activity, real)
            }
        }
    }
}
