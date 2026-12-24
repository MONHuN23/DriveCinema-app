package com.drivecinema.app.ui.navigation

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaType
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the phone's cards play and open through the real [AppNavDisplay]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)    // the bottom sheet takes no touches without real outlines
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PhoneCardActionsTest {

    @get:Rule
    val rule = createComposeRule()

    private val navigator = AppNavigator(listOf(Screen.Home))
    private val played = mutableListOf<Pair<String, Long>>()
    private val actions = LibraryActions(
        play = { id, _, position -> played += id to position },
        pairTv = {},
        nextEpisode = { episode("next-of-$it", it, positionMs = 0) }
    )

    private fun episode(id: String, seriesId: String, positionMs: Long) = ContinueWatchingItem(
        id = id, title = "A series", type = MediaType.EPISODE, posterPath = null, backdropPath = null, positionMs = positionMs,
        durationMs = 1_400_000, lastWatchedAt = 1, seriesId = seriesId, episodeCode = "S1E4"
    )

    @Test
    fun theQuickCardPlaysTheSeriesNextEpisode() {
        rule.setContent { NavTestLibrary.Screens(navigator, isTv = false, actions = actions) }
        rule.onNodeWithTag("mobile_home").performScrollToNode(hasText("Dark"))
        rule.onNode(hasText("Dark") and hasClickAction()).performTouchInput { longClick() }
        rule.onNodeWithTag("quick_play").performClick()

        rule.waitForIdle()
        assertEquals(listOf("next-of-${NavTestLibrary.series("Dark").id}" to 0L), played)
        rule.onNodeWithTag("quick_card").assertDoesNotExist()
    }

    /** A started title can be missing from the library's lists (its last copy is gone); its card still works. */
    @Test
    fun aStartedSeriesOutsideTheLibraryPlaysAndOpens() {
        val home = NavTestLibrary.home.copy(continueWatching = listOf(episode("e4", "gone", positionMs = 90_000)))
        rule.setContent { NavTestLibrary.Screens(navigator, isTv = false, actions = actions, homeState = MutableStateFlow(home)) }
        rule.onNodeWithTag("hero_play").performClick()
        assertEquals(listOf("e4" to 90_000L), played)
        rule.onNodeWithTag("hero_details").performClick()
        assertEquals(Screen.SeriesDetails("gone"), navigator.current)
    }

    @Test
    fun seeAllOpensTheLibraryOnThatKind() {
        rule.setContent { NavTestLibrary.Screens(navigator, isTv = false, actions = actions) }
        rule.onNodeWithTag("mobile_home").performScrollToNode(hasText("The Wire"))
        rule.onNodeWithTag("see_all_series").performClick()
        rule.onNodeWithTag("library_grid").assertExists()
        rule.onNodeWithText("Severance").assertExists()
        rule.onNodeWithText("Heat").assertDoesNotExist()
    }
}
