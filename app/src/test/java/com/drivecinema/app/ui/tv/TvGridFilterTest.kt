package com.drivecinema.app.ui.tv

import androidx.activity.ComponentActivity
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import com.drivecinema.app.core.browse.TitleKeys
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.mobile.home.MobileHomeUiState
import com.drivecinema.app.ui.navigation.AppNavigator
import com.drivecinema.app.ui.navigation.GridKind
import com.drivecinema.app.ui.navigation.NavTestLibrary
import com.drivecinema.app.ui.navigation.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEAT-002: the TV grid's filters, driven with the D-pad: what they show, and that the focus always has a place to go. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvGridFilterTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var focusManager: FocusManager
    private val navigator = AppNavigator(listOf(Screen.Home, Screen.Grid(GridKind.FILMS)))

    /** Arrival, Blade Runner: live action; Dune, Heat: anime; Inception, Jaws: animation; Up: no genres yet. */
    private val movies = NavTestLibrary.movies.map {
        when (it.title) {
            "Arrival" -> it.copy(genres = "Drama", year = 2016, voteAverage = 7.6)
            "Blade Runner" -> it.copy(genres = "Drama, Thriller", year = 1982, voteAverage = 7.9)
            "Dune", "Heat" -> it.copy(genres = "Animation, Fantasy", originalLanguage = "ja")
            "Inception", "Jaws" -> it.copy(genres = "Animation, Comedy", originalLanguage = "en")
            else -> it
        }
    }
    private val home = MutableStateFlow(
        MobileHomeUiState(
            movies = movies,
            progress = mapOf(TitleKeys.film("m1") to TitleProgress.of(90, 100, true), TitleKeys.film("m2") to TitleProgress.of(60_000, 120_000, false))
        )
    )

    private fun show() {
        rule.setContent {
            focusManager = LocalFocusManager.current
            DriveCinemaTheme(isTv = true) { NavTestLibrary.Screens(navigator, isTv = true, homeState = home) }
        }
        rule.waitForIdle()
    }

    private fun card(title: String) = rule.onNode(hasText(title) and hasClickAction())
    private fun tag(tag: String) = rule.onNodeWithTag(tag)

    private fun move(direction: FocusDirection) {
        rule.runOnUiThread { focusManager.moveFocus(direction) }
        rule.waitForIdle()
    }

    /** OK on the focused control. */
    private fun press(node: SemanticsNodeInteraction) {
        node.requestFocus()
        rule.waitForIdle()
        node.performClick()
        rule.waitForIdle()
    }

    /** Opens a pill's menu and picks [option]. */
    private fun choose(pill: String, option: String) {
        press(tag(pill))
        press(tag("tv_choice_$option"))
        tag("tv_choice_menu").assertDoesNotExist()
        tag(pill).assertIsFocused()
    }

    private fun assertShown(vararg titles: String) {
        movies.forEach { if (it.title in titles) card(it.title).assertExists() else card(it.title).assertDoesNotExist() }
    }

    @Test
    fun aFormatShowsItsTitles() {
        show()
        tag("tv_grid_count").assertTextEquals("7 titles")
        press(tag("tv_format_Anime"))
        assertShown("Dune", "Heat")
        tag("tv_grid_count").assertTextEquals("2 titles")
        tag("tv_format_Anime").assertIsFocused()

        press(tag("tv_format_Live action"))
        assertShown("Arrival", "Blade Runner")
        press(tag("tv_format_Animated"))
        assertShown("Inception", "Jaws")
    }

    @Test
    fun formatsWithoutTitlesHaveNoChip() {
        home.value = MobileHomeUiState(movies = movies.filter { it.originalLanguage != "ja" })
        show()
        tag("tv_format_Animated").assertExists()
        tag("tv_format_Anime").assertDoesNotExist()
        home.value = MobileHomeUiState(movies = NavTestLibrary.movies)
        rule.waitForIdle()
        tag("tv_format_All").assertDoesNotExist()
        assertShown(*movies.map { it.title }.toTypedArray())
    }

    @Test
    fun theMenusSortAndNarrowTheGrid() {
        show()
        choose("tv_grid_sort", "Year")
        tag("tv_grid_sort").assertTextEquals("Sort: Year")
        move(FocusDirection.Down)
        card("Arrival").assertIsFocused()    // 2016, before 1982 and the unknown years

        choose("tv_grid_sort", "Rating")
        move(FocusDirection.Down)
        card("Blade Runner").assertIsFocused()    // 7.9

        choose("tv_grid_watch", "Unwatched")
        tag("tv_grid_watch").assertTextEquals("Show: Unwatched")
        assertShown("Arrival", "Heat", "Inception", "Jaws", "Up")
        choose("tv_grid_watch", "In progress")
        assertShown("Dune")
        choose("tv_grid_watch", "Watched")
        assertShown("Blade Runner")
        choose("tv_grid_watch", "All")
        tag("tv_grid_count").assertTextEquals("7 titles")
    }

    @Test
    fun aMenuStartsOnTheChosenOptionKeepsTheFocusAndBackLeavesItUnchanged() {
        show()
        choose("tv_grid_sort", "Year")
        press(tag("tv_grid_sort"))
        tag("tv_choice_Year").assertIsFocused()
        for (direction in listOf(FocusDirection.Left, FocusDirection.Right)) {
            move(direction)
            tag("tv_choice_Year").assertIsFocused()
        }
        repeat(3) { move(FocusDirection.Down) }
        tag("tv_choice_Rating").assertIsFocused()

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(Screen.Grid(GridKind.FILMS), navigator.current)
        tag("tv_choice_menu").assertDoesNotExist()
        tag("tv_grid_sort").assertIsFocused().assertTextEquals("Sort: Year")
    }

    @Test
    fun upFromAnyColumnReachesTheChosenFormat() {
        show()
        press(tag("tv_format_Animated"))
        move(FocusDirection.Down)
        repeat(3) { move(FocusDirection.Right) }
        card("Jaws").assertIsFocused()    // the row's last card: Right doesn't jump to the pills
        move(FocusDirection.Up)
        tag("tv_format_Animated").assertIsFocused()

        // From the last column, under the pills.
        press(tag("tv_format_All"))
        card("Inception").requestFocus()
        rule.waitForIdle()
        move(FocusDirection.Up)
        tag("tv_format_All").assertIsFocused()
        repeat(5) { move(FocusDirection.Right) }
        tag("tv_grid_watch").assertIsFocused()
        move(FocusDirection.Down)
        card("Inception").assertIsFocused()    // the column the cards were left in
        repeat(2) { move(FocusDirection.Up) }
        tag("tv_tab_films").assertIsFocused()
        move(FocusDirection.Down)
        tag("tv_format_All").assertIsFocused()
    }

    @Test
    fun anEmptyResultCanBeLeftWithTheDpad() {
        show()
        press(tag("tv_format_Anime"))
        choose("tv_grid_watch", "Watched")    // no watched anime
        tag("tv_grid_count").assertTextEquals("0 titles")
        tag("tv_grid_watch").assertIsFocused()
        move(FocusDirection.Down)
        tag("tv_grid_clear").assertIsFocused().performClick()
        rule.waitForIdle()
        tag("tv_grid_count").assertTextEquals("7 titles")
        card("Arrival").assertIsFocused()
        move(FocusDirection.Up)
        tag("tv_format_All").assertIsFocused()
    }

    @Test
    fun backKeepsTheFiltersAndFocusesTheOpenedCard() {
        show()
        press(tag("tv_format_Animated"))
        press(card("Jaws"))
        assertEquals(Screen.MovieDetails("m5"), navigator.current)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        tag("tv_format_Animated").assertIsSelected()
        assertShown("Inception", "Jaws")
        card("Jaws").assertIsFocused()
    }

    /** Watched on the details page, the title is no longer among the unwatched ones. */
    @Test
    fun backToAGridWithoutTheOpenedCardFocusesTheFirstOne() {
        show()
        press(tag("tv_format_Anime"))
        choose("tv_grid_watch", "Unwatched")    // Heat
        press(card("Heat"))
        home.value = home.value.copy(progress = home.value.progress + (TitleKeys.film("m3") to TitleProgress.of(90, 100, true)))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        tag("tv_grid_clear").assertIsFocused()
    }

    @Test
    fun aFocusedCardThatLeavesTheFilterGivesTheFocusToTheFirstOne() {
        show()
        press(tag("tv_format_Anime"))
        card("Heat").requestFocus()
        rule.waitForIdle()
        home.value = home.value.copy(movies = movies.map { if (it.title == "Heat") it.copy(originalLanguage = "en") else it })
        rule.waitForIdle()
        assertShown("Dune")
        card("Dune").assertIsFocused()
    }

    @Test
    fun theTabsSwitchBetweenTheGridsAndHomeStaysUnderThem() {
        show()
        press(tag("tv_tab_series"))
        assertEquals(listOf(Screen.Home, Screen.Grid(GridKind.SERIES)), navigator.backStack.toList())
        press(tag("tv_tab_home"))
        assertEquals(listOf<Screen>(Screen.Home), navigator.backStack.toList())
    }

    /** Five in a row: Arrival, Blade Runner, Dune, Heat, Inception; then Jaws and Up. */
    @Test
    fun anOpenCardPushesTheOthersAsideAndTheRowStaysOnScreen() {
        show()
        fun edges(id: String) = tag("tv_home_card_${TitleKeys.film(id)}").getUnclippedBoundsInRoot().let { it.left.value to it.right.value }
        assertEquals(listOf(48f, 228f, 408f, 588f, 768f), listOf("m0", "m1", "m2", "m3", "m4").map { edges(it).first })

        for ((film, open) in listOf("m2" to (368f to 688f), "m3" to (432f to 752f), "m4" to (592f to 912f))) {
            tag("tv_home_card_${TitleKeys.film(film)}").requestFocus()
            rule.mainClock.advanceTimeBy(1_500)
            rule.waitForIdle()
            assertEquals(film, open, edges(film))
            assertEquals(if (film == "m2") 48f else 40f, edges("m0").first)
            assertEquals(if (film == "m2") 920f else 912f, edges("m4").second)
        }
        move(FocusDirection.Right)
        card("Inception").assertIsFocused()
        // To the last card of a shorter row, and back to the column it came from.
        move(FocusDirection.Down)
        card("Up").assertIsFocused()
    }
}
