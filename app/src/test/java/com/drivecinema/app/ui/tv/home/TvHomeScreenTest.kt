package com.drivecinema.app.ui.tv.home

import com.drivecinema.app.core.browse.TitleKeys
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.homeRows
import com.drivecinema.app.core.browse.seriesCards
import androidx.activity.ComponentActivity
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.mobile.home.MobileHomeUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * FEAT-007, M5-C3: TV Home's tabs and rows. The first card starts focused and opens into its picture once focus rests;
 * a move closes it; the focused card is always at the left margin and what it is stands on top of the screen; Up from
 * the rows reaches the tabs; the tabs open the grids and search.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvHomeScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var focusManager: FocusManager
    private val calls = mutableListOf<String>()

    private val westworld = SeriesEntity(id = "ww", title = "Westworld", year = 2016, overview = "A park of hosts.", genres = "Drama, Sci-Fi, Western")
    private val episode = ContinueWatchingItem(
        id = "ww-1-2", title = "Westworld", type = MediaType.EPISODE, posterPath = null, backdropPath = null,
        positionMs = 15 * 60_000L, durationMs = 60 * 60_000L, lastWatchedAt = 0L, seriesId = "ww", episodeCode = "S1E2"
    )
    private val ted = MediaItemEntity(
        id = "ted", type = MediaType.MOVIE, title = "Ted", year = 2012, parentFolderId = "films",
        overview = "A teddy bear comes to life.", genres = "Comedy, Fantasy"
    )
    private val dune = MediaItemEntity(id = "dune", type = MediaType.MOVIE, title = "Dune", year = 2021, parentFolderId = "films")
    private val home = MobileHomeUiState(continueWatching = listOf(episode), movies = listOf(ted, dune), series = listOf(westworld))

    private fun show(state: MobileHomeUiState = home) = show(mutableStateOf(state))

    private fun show(state: State<MobileHomeUiState>) {
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                focusManager = LocalFocusManager.current
                TvHomeScreen(
                    state = state.value,
                    onCardClick = { calls += it.resume?.let { item -> "play ${item.id}" } ?: it.key },
                    onTab = { calls += it.label },
                    onAccountClick = { calls += "account" }
                )
            }
        }
        rule.waitForIdle()
    }

    private fun move(direction: FocusDirection) {
        rule.runOnUiThread { focusManager.moveFocus(direction) }
        rule.waitForIdle()
    }

    private fun rest() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun onTop(text: String) = rule.onNode(hasText(text) and hasAnyAncestor(hasTestTag("tv_home_hero")))

    private fun assertClosed(card: String) = assertEquals(card, 127f, boundsOf(card).width.value, 0.5f)
    private fun assertOpen(card: String) = assertEquals(card, 338f, boundsOf(card).width.value, 0.5f)

    private fun boundsOf(card: String) = rule.onNodeWithTag("tv_home_card_$card").getUnclippedBoundsInRoot()

    // ---- What a card says ----

    @Test
    fun aCardsFacts() {
        assertEquals("2012 · Comedy", TitleCard(movie = ted).facts)
        assertEquals("2012 · 1h 46m · Comedy", TitleCard(movie = ted.copy(runtimeSeconds = 6_360)).facts)
        assertEquals("2016 · Drama", TitleCard(series = westworld).facts)
        assertEquals("", TitleCard(movie = dune.copy(year = null)).facts)

        val resume = homeRows(listOf(episode), filmCards(listOf(ted)), seriesCards(listOf(westworld))).first().cards.single()
        assertEquals("A park of hosts.", resume.overview)
        assertEquals(0.25f, resume.watchedFraction, 0.001f)
        assertEquals(0f, resume.copy(resume = episode.copy(durationMs = 0)).watchedFraction)
    }

    // ---- The screen ----

    @Test
    fun theFirstCardStartsFocusedAndOpensOnceFocusRests() {
        rule.mainClock.autoAdvance = false
        show()
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("tv_home_card_cw:ww-1-2").assertIsFocused()
        assertClosed("cw:ww-1-2")
        onTop("Westworld").assertIsDisplayed()
        onTop("S1E2 · 45 min left").assertIsDisplayed()
        onTop("A park of hosts.").assertIsDisplayed()

        rule.mainClock.advanceTimeBy(TvOpenCardState.REST_MILLIS + TvOpenCardState.OPENING_MILLIS + 100)
        rule.waitForIdle()
        assertOpen("cw:ww-1-2")
        val card = boundsOf("cw:ww-1-2")
        assertEquals("it keeps its height", 190f, card.height.value, 0.5f)
        assertEquals(48f, card.left.value, 0.5f)
        assertEquals(244f, card.top.value, 0.5f)
    }

    @Test
    fun theFirstCardGetsTheFocusWhenTheLibraryArrivesLater() {
        val state = mutableStateOf(MobileHomeUiState())
        show(state)
        rule.onNodeWithTag("tv_tab_home").assertIsFocused()

        rule.runOnIdle { state.value = home }
        rule.waitForIdle()
        rule.onNodeWithTag("tv_home_card_cw:ww-1-2").assertIsFocused()
    }

    @Test
    fun aMoveClosesTheOpenCardAndTheNextOneOpens() {
        show()
        move(FocusDirection.Down)
        rest()
        assertOpen("film:ted")
        // It covers a part of the next poster.
        assertEquals(338f - 52f, (boundsOf("film:dune").left - boundsOf("film:ted").left).value, 1f)

        move(FocusDirection.Right)
        rule.onNodeWithTag("tv_home_card_film:dune").assertIsFocused()
        rest()
        assertOpen("film:dune")
        assertEquals(48f, boundsOf("film:dune").left.value, 0.5f)
        assertEquals(244f, boundsOf("film:dune").top.value, 0.5f)
        move(FocusDirection.Left)
        assertClosed("film:dune")
    }

    @OptIn(ExperimentalTestApi::class) // keyDown / keyUp
    @Test
    fun aHeldKeyOpensNoCardAndChangesNoTextUntilItIsReleased() {
        rule.mainClock.autoAdvance = false
        show(home.copy(continueWatching = emptyList()))
        rule.mainClock.advanceTimeBy(100)
        onTop("Ted").assertIsDisplayed()
        rule.onNodeWithTag("tv_home_card_film:ted").performKeyInput { keyDown(Key.DirectionRight) }
        rule.mainClock.advanceTimeBy(2_000)
        rule.onNodeWithTag("tv_home_card_film:dune").assertIsFocused()
        assertClosed("film:dune")
        onTop("Ted").assertIsDisplayed()

        rule.onNodeWithTag("tv_home_card_film:dune").performKeyInput { keyUp(Key.DirectionRight) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertOpen("film:dune")
        onTop("Dune").assertIsDisplayed()
    }

    @Test
    fun theFocusedCardIsAlwaysAtTheLeftMargin() {
        show(MobileHomeUiState(movies = List(12) { ted.copy(id = "f$it", title = "Film $it") }))
        for (card in listOf(5, 11)) {
            repeat(12) { if (rule.onAllNodes(isFocused() and hasTestTag("tv_home_card_film:f$card")).fetchSemanticsNodes().isEmpty()) move(FocusDirection.Right) }
            rest()
            assertOpen("film:f$card")
            assertEquals("card $card", 48f, boundsOf("film:f$card").left.value, 1f)
            onTop("Film $card").assertIsDisplayed()
        }
    }

    @Test
    fun theTextOnTopFollowsTheFocusBetweenTheRows() {
        val watched = mapOf(TitleKeys.film("ted") to TitleProgress.of(90, 100, true))
        show(home.copy(progress = watched))
        move(FocusDirection.Down)
        onTop("2012 · Comedy").assertIsDisplayed()
        rule.onNode(hasContentDescription("Watched") and hasAnyAncestor(hasTestTag("tv_home_hero"))).assertIsDisplayed()
        move(FocusDirection.Down)
        onTop("2016 · Drama").assertIsDisplayed()
        // The tabs have no text of their own there: the last card's stays.
        repeat(3) { move(FocusDirection.Up) }
        rule.onNodeWithTag("tv_tab_home").assertIsFocused()
        onTop("S1E2 · 45 min left").assertIsDisplayed()
    }

    @Test
    fun upFromTheFirstRowReachesTheTabs() {
        show()
        move(FocusDirection.Up)
        rule.onNodeWithTag("tv_tab_home").assertIsFocused()
    }

    @Test
    fun theTabsOpenTheGridsAndSearch() {
        show()
        rule.onNodeWithTag("tv_tab_films").performClick()
        rule.onNodeWithTag("tv_tab_series").performClick()
        rule.onNodeWithTag("tv_tab_search").performClick()
        assertEquals(listOf("Films", "Series", "Search"), calls)
    }

    @Test
    fun okOnACardOpensIt() {
        show()
        rule.onNodeWithTag("tv_home_card_cw:ww-1-2").performClick()
        // The Films row only peeks in under Continue Watching (a tap at its centre would miss the screen), and the
        // Series row is further down, not composed yet.
        rule.onNodeWithTag("tv_home_card_film:ted").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("play ww-1-2", TitleKeys.film("ted")), calls)
    }

    @Test
    fun emptyRowsAreLeftOutAndAnEmptyHomeFocusesTheHomeTab() {
        show(MobileHomeUiState())
        rule.onNodeWithTag("tv_tab_home").assertIsFocused()
        rule.onNodeWithTag("tv_home_row_0").assertDoesNotExist()
    }
}
