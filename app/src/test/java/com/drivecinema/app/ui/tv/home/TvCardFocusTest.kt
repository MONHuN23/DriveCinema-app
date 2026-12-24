package com.drivecinema.app.ui.tv.home

import com.drivecinema.app.core.browse.TitleCard
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.theme.DriveCinemaTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** IMP-004 and BUG-009: what a focus move and one press of OK cost and do on Home's cards and account chip. */
@OptIn(ExperimentalTestApi::class, InternalComposeTracingApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvCardFocusTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** The composables that ran, by name, while [traced]. */
    private val composed = mutableListOf<String>()

    private fun traced(block: () -> Unit): List<String> {
        composed.clear()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                composed += info.substringBefore(" (").substringAfterLast('.')
            }
            override fun traceEventEnd() = Unit
        })
        block()
        rule.waitForIdle()
        Composer.setTracer(null)
        return composed.toList()
    }

    @After
    fun stopTracing() = Composer.setTracer(null)

    private var firstTitle by mutableStateOf("One")
    private var firstBackdrop by mutableStateOf<String?>("/one.jpg")
    private val focusCalls = mutableListOf<Pair<Boolean, String?>>()

    private fun showCards() {
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                Row {
                    TvPosterCard(
                        firstTitle, null, firstBackdrop, onClick = {},
                        onFocusChange = { focused, path -> focusCalls += focused to path },
                        modifier = Modifier.testTag("one")
                    )
                    TvPosterCard("Two", null, "/two.jpg", onClick = {}, modifier = Modifier.testTag("two"))
                }
            }
        }
        rule.waitForIdle()
    }

    /** Home's and the grids' cards while the focus moves on before any opens: like a held key. */
    @Test
    fun aFocusMoveRecomposesNoCard() {
        val open = TvOpenCardState(TvAmbientBackdropState())
        var title by mutableStateOf("a")
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                Row {
                    for (id in listOf("a", "b", "c")) {
                        val film = MediaItemEntity(id = id, type = MediaType.MOVIE, title = if (id == "a") title else id, parentFolderId = "films")
                        val onFocusChange = { focused: Boolean, _: String? -> open.onFocusChanged(id, focused) }
                        if (id == "a") TvHomeCard(TitleCard(movie = film), id, open, onClick = {}, onFocusChange, Modifier.testTag(id))
                        else TvOpeningCard(TitleCard(movie = film), id, TvPosterCardDefaults.Grid, showsRating = true, open, onClick = {}, onFocusChange, Modifier.testTag(id))
                    }
                }
            }
        }
        rule.waitForIdle()
        val moves = traced { for (tag in listOf("a", "b", "c", "a")) { rule.onNodeWithTag(tag).requestFocus(); rule.waitForIdle() } }
        rule.onNodeWithTag("a").assertIsFocused()
        assertEquals("composables run by four focus moves", emptyList<String>(), moves.filter { it.startsWith("Tv") })

        // The tracer does see cards that recompose.
        assertTrue("TvHomeCard" in traced { title = "Uno" })
    }

    @Test
    fun withTitlesOnlyTheTitleLineRecomposes() {
        showCards()
        val moves = traced { for (tag in listOf("one", "two")) { rule.onNodeWithTag(tag).requestFocus(); rule.waitForIdle() } }
        assertEquals(setOf("TvCardTitle"), moves.filter { it.startsWith("Tv") }.toSet())
    }

    @Test
    fun aFocusChangeIsReportedOnceAndSoIsANewBackdropWhileFocused() {
        showCards()
        rule.onNodeWithTag("one").requestFocus()
        rule.waitForIdle()
        rule.onNodeWithTag("two").requestFocus()
        rule.waitForIdle()
        assertEquals(listOf<Pair<Boolean, String?>>(true to "/one.jpg", false to "/one.jpg"), focusCalls)

        focusCalls.clear()
        firstBackdrop = "/unfocused.jpg"
        rule.waitForIdle()
        assertEquals(emptyList<Pair<Boolean, String?>>(), focusCalls)

        rule.onNodeWithTag("one").requestFocus()
        rule.waitForIdle()
        firstBackdrop = "/synced.jpg"
        rule.waitForIdle()
        assertEquals(true to "/synced.jpg", focusCalls.last())
    }

    /** BUG-009: the chip acted on the key going down and had a second focus target; now one press is one click. */
    @Test
    fun okAndEnterClickTheAccountChipOnce() {
        var clicks = 0
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                TvAccountChip("Account", photoLink = null, onClick = { clicks++ }, modifier = Modifier.testTag("chip"))
            }
        }
        val chip = rule.onNodeWithTag("chip")
        chip.requestFocus()
        var expected = 0
        for (key in listOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)) {
            chip.performKeyInput { keyDown(key) }
            rule.waitForIdle()
            assertEquals("$key down", expected, clicks)
            chip.performKeyInput { keyUp(key) }
            rule.waitForIdle()
            assertEquals("$key released", ++expected, clicks)
        }
    }

    @Test
    fun okOnACardClicksItOnce() {
        var clicks = 0
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                TvPosterCard("One", null, null, onClick = { clicks++ }, modifier = Modifier.testTag("card"))
            }
        }
        rule.onNodeWithTag("card").requestFocus()
        rule.onNodeWithTag("card").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        assertEquals(1, clicks)
    }
}
