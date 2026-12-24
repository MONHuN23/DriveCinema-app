package com.drivecinema.app.ui.mobile

import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.database.entity.UserListEntity.Companion.WATCHLIST_ID
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.navigation.AppNavigator
import com.drivecinema.app.ui.navigation.NavTestLibrary
import com.drivecinema.app.ui.navigation.NavTestLists
import com.drivecinema.app.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** FEAT-016 on the phone: the Library's Lists and the title pages' bookmark. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PhoneListsTest {

    @get:Rule
    val rule = createComposeRule()

    private val lists = NavTestLists()
    private val dune = TitleCard(movie = NavTestLibrary.movie("Dune"))

    private fun show(vararg stack: Screen) {
        val navigator = AppNavigator(listOf(Screen.Home, *stack))
        rule.setContent { DriveCinemaTheme(isTv = false) { NavTestLibrary.Screens(navigator, isTv = false, homeState = lists.home, actions = lists.actions) } }
    }

    private fun tag(tag: String) = rule.onNodeWithTag(tag)
    private fun button(text: String) = rule.onNode(hasText(text) and hasClickAction())

    @Test
    fun theBookmarkPutsAFilmOnListsAndOnANewOne() {
        show(Screen.MovieDetails(NavTestLibrary.movie("Dune").id))
        tag("details_lists").assertContentDescriptionEquals("Add to list").performClick()
        tag("list_option_$WATCHLIST_ID").performClick().assertIsOn()
        tag("list_sheet_new").performClick()
        tag("list_name").performTextInput("Weekend")
        tag("list_name_save").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Watchlist" to listOf("Dune"), "Weekend" to listOf("Dune")), lists.shown)
        tag("details_lists").assertContentDescriptionEquals("In 2 lists")
    }

    @Test
    fun theLibraryShowsRenamesAndDeletesLists() {
        lists.add(WATCHLIST_ID, dune)
        val id = lists.create("Weekend", TitleCard(movie = NavTestLibrary.movie("Jaws")))
        show()
        // Home's Watchlist row leads there.
        tag("see_all_watchlist").performClick()
        tag("library_kind_lists").assertIsSelected().assertTextEquals("Lists", "2")
        rule.onNodeWithText("Dune").assertExists()
        tag("library_list_more").assertDoesNotExist()

        tag("library_list_$id").performClick()
        rule.onNodeWithText("Jaws").assertExists()
        rule.onNodeWithText("Dune").assertDoesNotExist()
        tag("library_list_more").performClick()
        rule.onNodeWithText("Rename list").performClick()
        tag("list_name").performTextReplacement("Later")
        tag("list_name_save").performClick()
        assertEquals("Later", lists.shown[1].first)

        tag("library_list_more").performClick()
        rule.onNodeWithText("Delete list").performClick()
        button("Delete list").performClick()
        rule.waitForIdle()
        assertEquals(1, lists.shown.size)
        tag("library_list_$WATCHLIST_ID").assertIsSelected()
    }

    @Test
    fun aNewListIsShownWithHowToFillIt() {
        show()
        tag("mobile_tab_library").performClick()
        tag("library_kind_lists").performClick()
        tag("library_list_new").performScrollTo().performClick()
        tag("list_name").performTextInput("Weekend")
        tag("list_name_save").performClick()
        rule.waitForIdle()
        tag("library_list_${lists.home.value.userLists.single().listId}").assertIsSelected()
        tag("library_list_note").assertExists()
    }
}
