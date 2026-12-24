package com.drivecinema.app.ui.tv

import androidx.activity.ComponentActivity
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.drivecinema.app.core.browse.TitleQuery
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.ui.navigation.GridKind
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.tv.grid.TvCollectionGridScreen
import com.drivecinema.app.ui.tv.home.TvPosterCardDefaults
import com.drivecinema.app.ui.tv.search.TvSearchScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BUG-007: a focused card's scale and ring stay inside the grid, which clips what leaves it: beside the outer columns
 * and above and below the rows it scrolls to.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvGridFocusRoomTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var focusManager: FocusManager

    private fun title(index: Int) = "Film %02d".format(index)

    private val movies = List(30) { MediaItemEntity(id = "$it", type = MediaType.MOVIE, title = title(it), parentFolderId = "films", genres = "Drama") }

    private fun showGrid() {
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                focusManager = LocalFocusManager.current
                TvCollectionGridScreen(GridKind.FILMS, filmCards(movies), onCardClick = {}, onTab = {})
            }
        }
        rule.waitForIdle()
    }

    private fun showSearch() {
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                focusManager = LocalFocusManager.current
                TvSearchScreen(TitleQuery("film"), {}, filmCards(movies), recent = emptyList(), onSearched = {}, onCardClick = {}, onTab = {})
            }
        }
        rule.waitForIdle()
    }

    private fun move(direction: FocusDirection) {
        rule.runOnUiThread { focusManager.moveFocus(direction) }
        rule.waitForIdle()
    }

    private fun assertCardFits(grid: String, card: Int) {
        val node = rule.onNode(hasText(title(card)) and hasClickAction())
        node.assertIsFocused()
        assertFocusedCardFits(grid)
    }

    /** The card grows around its centre; the ring is around its image, which starts at the card's top. */
    private fun assertFocusedCardFits(grid: String) {
        val card = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        val box = rule.onNodeWithTag(grid).getUnclippedBoundsInRoot()
        val scale = TvPosterCardDefaults.FocusedScale
        val ring = (DcTokens.Focus.RING_GAP + DcTokens.Focus.RING_WIDTH).dp * scale
        fun growth(extent: Dp) = extent * (scale - 1f) / 2f
        val slack = 0.5.dp
        val side = growth(card.width) + ring
        val top = growth(card.height) + ring
        assertTrue("left ${card.left} - $side", card.left - side >= box.left - slack)
        assertTrue("right ${card.right} + $side", card.right + side <= box.right + slack)
        assertTrue("top ${card.top} - $top, grid ${box.top}", card.top - top >= box.top - slack)
        assertTrue("bottom ${card.bottom} + ${growth(card.height)}, grid ${box.bottom}", card.bottom + growth(card.height) <= box.bottom + slack)
    }

    @Test
    fun theGridsOuterColumnsHaveRoomBesideThem() {
        showGrid()
        assertCardFits("tv_grid", 0)
        repeat(4) { move(FocusDirection.Right) }
        assertCardFits("tv_grid", 4)
    }

    /** Each step stays in its column too: the next row is composed before the focus moves to it. */
    @Test
    fun theGridsRowsKeepTheirRoomAsItScrolls() {
        showGrid()
        repeat(4) { move(FocusDirection.Right) }
        for (row in 1..4) {
            move(FocusDirection.Down)
            assertCardFits("tv_grid", row * 5 + 4)
        }
        for (row in 3 downTo 0) {
            move(FocusDirection.Up)
            assertCardFits("tv_grid", row * 5 + 4)
        }
    }

    @Test
    fun theSearchResultsKeepTheirRoomToo() {
        showSearch()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(title(0)) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasText(title(0)) and hasClickAction()).requestFocus()
        rule.waitForIdle()
        assertCardFits("tv_search_results", 0)
        repeat(3) { move(FocusDirection.Right) }
        assertCardFits("tv_search_results", 3)
        for (row in 1..4) {
            move(FocusDirection.Down)
            assertCardFits("tv_search_results", row * 4 + 3)
        }
        for (row in 3 downTo 0) {
            move(FocusDirection.Up)
            assertCardFits("tv_search_results", row * 4 + 3)
        }
    }
}
