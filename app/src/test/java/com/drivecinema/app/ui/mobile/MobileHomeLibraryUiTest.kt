package com.drivecinema.app.ui.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.mobile.grid.FullLibraryGridScreen
import com.drivecinema.app.ui.mobile.grid.LibraryKind
import com.drivecinema.app.ui.mobile.home.MobileHomeScreen
import com.drivecinema.app.ui.mobile.home.MobileHomeUiState
import com.drivecinema.app.ui.mobile.navigation.MobileBottomNav
import com.drivecinema.app.ui.mobile.navigation.MobileTab
import com.drivecinema.app.ui.player.WatchState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The phone Home with its quick card, the bottom bar and the Library tab. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)    // the bottom sheet takes no touches without real outlines
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class MobileHomeLibraryUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun setPhoneContent(content: @Composable () -> Unit) {
        composeTestRule.setContent { DriveCinemaTheme(isTv = false) { content() } }
    }

    private val item = ContinueWatchingItem(
        id = "e1", title = "Jujutsu Kaisen", type = MediaType.EPISODE, posterPath = null, backdropPath = null,
        positionMs = 60_000, durationMs = 1_400_000, lastWatchedAt = 1, seriesId = "jjk", episodeCode = "S1E1"
    )
    private val done = mutableListOf<String>()

    private fun setHome(state: MobileHomeUiState, onSeeAll: (LibraryKind) -> Unit = {}) =
        setPhoneContent { MobileHomeScreen(state, recordingActions(done), onSeeAll) }

    @Test
    fun topBarCastButtonPairsATvAndShowsTheDotOnlyWhenOneIsLinked() {
        var pairClicks = 0
        var linked by mutableStateOf(false)
        setPhoneContent {
            MobileHomeScreen(
                state = MobileHomeUiState(),
                actions = recordingActions(done),
                onSeeAll = {},
                onPairTvClick = { pairClicks++ },
                onAccountClick = {},
                tvLinked = linked
            )
        }
        composeTestRule.onNodeWithTag("home_tv_linked_dot").assertDoesNotExist()
        composeTestRule.onNodeWithTag("home_pair_tv").performClick()
        assertEquals(1, pairClicks)
        composeTestRule.onNodeWithTag("home_account").assertExists()

        linked = true
        composeTestRule.onNodeWithTag("home_tv_linked_dot").assertExists()
    }

    @Test
    fun whatWasStartedIsOnTopAndInTheRowUnderIt() {
        setHome(MobileHomeUiState(continueWatching = listOf(item), series = listOf(SeriesEntity(id = "jjk", title = "Jujutsu Kaisen"))))
        composeTestRule.onNodeWithText("Continue where you left off").assertExists()
        composeTestRule.onNodeWithTag("phone_row_continue").assertExists()
        composeTestRule.onNodeWithText("Resume S1E1").performClick()
        assertEquals(listOf("play:Jujutsu Kaisen"), done)
    }

    @Test
    fun withNothingStartedHomeOffersAPickAndAnotherOne() {
        val films = listOf("Alien", "Heat").map { phoneFilm(it, overview = "About it.").movie!! }
        setHome(MobileHomeUiState(movies = films))
        composeTestRule.onNodeWithTag("hero_details").performClick()
        composeTestRule.onNodeWithTag("hero_another").performClick()
        composeTestRule.onNodeWithTag("hero_details").performClick()
        assertEquals(setOf("open:Alien", "open:Heat"), done.toSet())
    }

    @Test
    fun aTapOpensACardALongPressShowsMoreAndSeeAllGoesToTheLibrary() {
        val seeAll = mutableListOf<LibraryKind>()
        setHome(MobileHomeUiState(series = listOf(SeriesEntity(id = "d", title = "Dark"))), onSeeAll = { seeAll += it })
        composeTestRule.onNodeWithText("Dark").performClick()
        composeTestRule.onNodeWithText("Dark").performTouchInput { longClick() }
        assertEquals(listOf("open:Dark", "look:Dark"), done)
        composeTestRule.onNodeWithTag("see_all_series").performClick()
        assertEquals(listOf(LibraryKind.SERIES), seeAll)
    }

    @Test
    fun theQuickCardPlaysSendsToTheTvAndOpensThePage() {
        var closed = 0
        setPhoneContent { PhoneQuickCard(phoneFilm("Heat", overview = "Two men."), recordingActions(done, withTv = true), onClose = { closed++ }) }
        listOf("quick_play", "quick_play_on_tv", "quick_details").forEach { composeTestRule.onNodeWithTag(it).performClick() }
        assertEquals(listOf("play:Heat", "tv:Heat", "open:Heat"), done)
        assertEquals(3, closed)
    }

    @Test
    fun theQuickCardHasNoPlayOnTvWithoutALinkedTv() {
        setPhoneContent { PhoneQuickCard(phoneFilm("Heat"), recordingActions(done), onClose = {}) }
        composeTestRule.onNodeWithTag("quick_play").assertExists()
        composeTestRule.onNodeWithTag("quick_play_on_tv").assertDoesNotExist()
    }

    @Test
    fun bottomBarMarksTheSelectedTab() {
        setPhoneContent {
            var tab by remember { mutableStateOf(MobileTab.HOME) }
            MobileBottomNav(selectedTab = tab, onTabSelected = { tab = it })
        }
        composeTestRule.onNodeWithTag("mobile_tab_home").assertIsSelected()
        composeTestRule.onNodeWithTag("mobile_tab_library").performClick()
        composeTestRule.onNodeWithTag("mobile_tab_library").assertIsSelected()
        composeTestRule.onNodeWithTag("mobile_tab_home").assertIsNotSelected()
    }

    @Test
    fun libraryChipsFilterByWatchStateAndTheSegmentsSwitchToSeries() {
        var kind by mutableStateOf(LibraryKind.FILMS)
        val films = listOf(phoneFilm("Dune Part One"), phoneFilm("Dune Part Two", progress = TitleProgress(WatchState.IN_PROGRESS, 0.5f, "48 min left")))
        setPhoneContent {
            FullLibraryGridScreen(films, listOf(phoneSeries("Family Guy")), kind, { kind = it }, recordingActions(done))
        }
        composeTestRule.onNodeWithText("Dune Part One").assertExists()
        composeTestRule.onNodeWithTag("library_filter_In progress").performClick()
        composeTestRule.onNodeWithText("Dune Part One").assertDoesNotExist()
        composeTestRule.onNodeWithText("Dune Part Two").assertExists()

        composeTestRule.onNodeWithTag("library_kind_series").performClick()
        composeTestRule.onNodeWithTag("library_kind_series").assertIsSelected()
        composeTestRule.onNodeWithText("Nothing matches these filters").assertExists()

        composeTestRule.onNodeWithTag("library_clear").performClick()
        composeTestRule.onNodeWithText("Family Guy").assertExists()
    }

    @Test
    fun theLibrarySortsAndNarrowsToAFormat() {
        val films = listOf(phoneFilm("Heat", 7.9, "Crime"), phoneFilm("Coco", 8.2, "Animation"))
        setPhoneContent { FullLibraryGridScreen(films, emptyList(), LibraryKind.FILMS, {}, recordingActions(done)) }
        composeTestRule.onNodeWithText("8.2").assertDoesNotExist()
        composeTestRule.onNodeWithTag("library_sort").performClick()
        composeTestRule.onNodeWithTag("library_sort_Rating").performClick()
        composeTestRule.onNodeWithText("8.2").assertExists()    // the ratings are on the posters then

        composeTestRule.onNodeWithTag("library_format").performClick()
        composeTestRule.onNodeWithTag("library_format_Live action").performClick()
        composeTestRule.onNodeWithText("Heat").assertExists()
        composeTestRule.onNodeWithText("Coco").assertDoesNotExist()
    }
}
