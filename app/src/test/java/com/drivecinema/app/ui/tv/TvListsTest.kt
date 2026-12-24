package com.drivecinema.app.ui.tv

import androidx.activity.ComponentActivity
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.database.entity.UserListEntity.Companion.WATCHLIST_ID
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.navigation.AppNavigator
import com.drivecinema.app.ui.navigation.NavTestLibrary
import com.drivecinema.app.ui.navigation.NavTestLists
import com.drivecinema.app.ui.navigation.Screen
import com.drivecinema.app.ui.tv.lists.typedName
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEAT-016 on the TV: My Lists, naming a list and the title pages' list button, with the D-pad. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvListsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var focusManager: FocusManager
    private val lists = NavTestLists()
    private val dune = TitleCard(movie = NavTestLibrary.movie("Dune"))
    private val jaws = TitleCard(movie = NavTestLibrary.movie("Jaws"))
    private val dark = TitleCard(series = NavTestLibrary.series("Dark"))

    private fun show(vararg stack: Screen): AppNavigator {
        val navigator = AppNavigator(listOf(Screen.Home, *stack))
        rule.setContent {
            focusManager = LocalFocusManager.current
            DriveCinemaTheme(isTv = true) { NavTestLibrary.Screens(navigator, isTv = true, homeState = lists.home, actions = lists.actions) }
        }
        rule.waitForIdle()
        return navigator
    }

    private fun tag(tag: String) = rule.onNodeWithTag(tag)
    private fun card(title: String) = rule.onNode(hasText(title) and hasClickAction())

    private fun move(direction: FocusDirection) {
        rule.runOnUiThread { focusManager.moveFocus(direction) }
        rule.waitForIdle()
    }

    private fun press(tag: String) {
        tag(tag).requestFocus()
        rule.waitForIdle()
        tag(tag).performClick()
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun theTabShowsTheWatchlistAndAChipAnotherList() {
        lists.add(WATCHLIST_ID, dune)
        lists.add(WATCHLIST_ID, dark)
        val weekend = lists.create("Weekend", jaws)
        show()
        press("tv_tab_my_lists")
        card("Dark").assertIsFocused()    // added last
        tag("tv_list_more").assertDoesNotExist()
        move(FocusDirection.Up)
        tag("tv_list_$WATCHLIST_ID").assertIsFocused().assertTextEquals("Watchlist", "2")
        move(FocusDirection.Right)
        tag("tv_list_$weekend").assertIsFocused().performClick()
        rule.waitForIdle()
        move(FocusDirection.Down)
        card("Jaws").assertIsFocused()

        press("tv_grid_sort")
        press("tv_choice_Title")
        tag("tv_grid_sort").assertIsFocused().assertTextEquals("Sort: Title")
    }

    @Test
    fun aNewListIsNamedWithTheLettersAndShown() {
        val navigator = show(Screen.MyLists)
        tag("tv_list_$WATCHLIST_ID").assertIsFocused()    // an empty list has no card to focus
        press("tv_list_new")
        assertEquals(Screen.ListName(), navigator.current)
        tag("tv_key_A").assertIsFocused()
        listOf("X", "M", "A", "S").forEach { press("tv_key_$it") }
        repeat(6) { move(FocusDirection.Right) }
        tag("tv_list_save").assertIsFocused().performClick()
        rule.waitForIdle()
        assertEquals(listOf("Watchlist", "Xmas"), lists.shown.map { it.first })
        tag("tv_list_${lists.home.value.userLists.single().listId}").assertIsSelected().assertIsFocused()
    }

    @Test
    fun aListIsRenamedAndDeletedAndTheFocusGoesToTheWatchlist() {
        val id = lists.create("Weekend", jaws)
        show(Screen.MyLists)
        press("tv_list_$id")
        press("tv_list_more")
        tag("tv_choice_Rename list").assertIsFocused().performClick()
        rule.waitForIdle()
        press("tv_key_S")
        press("tv_list_save")
        assertEquals("Weekends", lists.shown[1].first)

        press("tv_list_more")
        press("tv_choice_Delete list")
        rule.onNode(hasText("Delete list") and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(listOf("Watchlist"), lists.shown.map { it.first })
        tag("tv_list_$WATCHLIST_ID").assertIsFocused()
    }

    @Test
    fun aFilmsButtonPutsItOnListsAndANewListBringsTheFocusBack() {
        val navigator = show(Screen.MovieDetails(NavTestLibrary.movie("Dune").id))
        tag("details_play").assertIsFocused()
        move(FocusDirection.Right)
        tag("details_lists").assertIsFocused().assertTextEquals("Add to list").performClick()
        rule.waitForIdle()
        tag("tv_choice_Watchlist").assertIsFocused().performClick()
        rule.waitForIdle()
        assertEquals(listOf("Watchlist" to listOf("Dune")), lists.shown)
        tag("tv_choice_Watchlist").assertIsFocused()    // the menu stays
        back()
        tag("details_lists").assertIsFocused().assertTextEquals("In Watchlist")

        press("details_lists")
        press("tv_choice_New list")
        assertEquals(Screen.ListName(movieId = NavTestLibrary.movie("Dune").id), navigator.current)
        rule.onNodeWithText("This film will be added to it right away.").assertExists()
        press("tv_key_B")
        press("tv_list_save")
        assertEquals("B" to listOf("Dune"), lists.shown[1])
        tag("details_lists").assertIsFocused().assertTextEquals("In 2 lists")
    }

    @Test
    fun aSeriesButtonWorksTheSameWay() {
        show(Screen.SeriesDetails(NavTestLibrary.series("Dark").id))
        press("details_lists")
        tag("tv_choice_Watchlist").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Dark"), lists.shown.first().second)
        back()
        tag("details_lists").assertIsFocused()
        press("details_lists")
        press("tv_choice_New list")
        press("tv_list_cancel")
        tag("details_lists").assertIsFocused()
    }

    @Test
    fun aTabOnTheNamingPageLeavesItForGood() {
        val navigator = show(Screen.MovieDetails(NavTestLibrary.movie("Dune").id), Screen.ListName(movieId = NavTestLibrary.movie("Dune").id))
        press("tv_tab_series")
        assertEquals(2, navigator.backStack.size)
        press("tv_tab_home")
        assertEquals(listOf<Screen>(Screen.Home), navigator.backStack.toList())
    }

    @Test
    fun namesStartEachWordWithACapital() {
        assertEquals("Film Night", "film night".fold("") { name, c -> typedName(name, if (c == ' ') "Space" else "$c") })
        assertEquals("Film", typedName("Films", "Delete"))
        assertEquals("", typedName("", "Space"))
        assertEquals(80, typedName("x".repeat(80), "Y").length)
    }
}
