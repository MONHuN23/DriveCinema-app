package com.drivecinema.app.ui.tv

import androidx.activity.ComponentActivity
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.navigation.AppNavigator
import com.drivecinema.app.ui.navigation.GridKind
import com.drivecinema.app.ui.navigation.NavTestCollections
import com.drivecinema.app.ui.navigation.NavTestLibrary
import com.drivecinema.app.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEAT-017 on the TV: stacks in the Films grid, a collection's page and its row on a film's page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvCollectionsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var focusManager: FocusManager
    private val library = NavTestCollections()

    private fun show(vararg stack: Screen): AppNavigator {
        val navigator = AppNavigator(listOf(Screen.Home, *stack))
        rule.setContent {
            focusManager = LocalFocusManager.current
            DriveCinemaTheme(isTv = true) { NavTestLibrary.Screens(navigator, isTv = true, homeState = library.home, actions = library.actions) }
        }
        rule.waitForIdle()
        return navigator
    }

    private fun tag(tag: String) = rule.onNodeWithTag(tag)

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
    fun filmsShowTheStackUntilTheMenuUngroupsThem() {
        show(Screen.Grid(GridKind.FILMS))
        tag("tv_grid_count").assertTextEquals("6 titles")
        tag("tv_home_card_collection:10").assertExists()
        tag("tv_home_card_film:home").assertDoesNotExist()

        press("tv_grid_watch")
        repeat(4) { move(FocusDirection.Down) }
        tag("tv_group_collections").assertIsFocused().assertIsOn().performClick()
        rule.waitForIdle()
        tag("tv_group_collections").assertIsFocused().assertIsOff()    // the menu stays
        back()
        tag("tv_grid_watch").assertIsFocused()
        tag("tv_grid_count").assertTextEquals("6 titles")
        tag("tv_home_card_collection:10").assertDoesNotExist()
        tag("tv_home_card_film:home").assertExists()
    }

    @Test
    fun aStackOpensItsPageAndBackFindsTheFilmAndTheStackAgain() {
        val navigator = show(Screen.Grid(GridKind.FILMS))
        press("tv_home_card_collection:10")
        assertEquals(Screen.Collection(10), navigator.current)
        tag("collection_facts").assertTextEquals("4 films · 2017 – 2026 · 2 of 4 watched")
        tag("details_play").assertIsFocused().assertTextEquals("Play next: No Way Home").performClick()
        assertEquals(listOf("way"), library.actionsPlayed)

        move(FocusDirection.Down)
        tag("collection_film_home").assertIsFocused()
        move(FocusDirection.Right)
        tag("collection_film_far").assertIsFocused().performClick()
        rule.waitForIdle()
        assertEquals(Screen.MovieDetails("far"), navigator.current)
        back()
        tag("collection_film_far").assertIsFocused()
        back()
        tag("tv_home_card_collection:10").assertIsFocused()
    }

    @Test
    fun aFilmsPageHasTheRestOfItsCollection() {
        val navigator = show(Screen.MovieDetails("home"))
        rule.onNodeWithText("Part of Spider-Man").assertExists()
        rule.onNodeWithText("4 films · 2 watched").assertExists()
        tag("details_play").assertIsFocused()
        move(FocusDirection.Down)
        tag("tv_home_card_shelf:part:film:home").assertIsFocused().performClick()    // this very film
        rule.waitForIdle()
        tag("details_short_title").assertTextEquals("Homecoming")    // the page's own title has scrolled away
        assertEquals(Screen.MovieDetails("home"), navigator.current)
        repeat(4) { move(FocusDirection.Right) }
        tag("open_collection").assertIsFocused().performClick()
        rule.waitForIdle()
        assertEquals(Screen.Collection(10), navigator.current)
        back()
        tag("open_collection").assertIsFocused()
        // The others of the collection aren't among the similar films too.
        tag("tv_home_card_film:far").assertDoesNotExist()
        move(FocusDirection.Down)
        tag("tv_home_card_film:alien").assertIsFocused()
    }

    @Test
    fun aCollectionThatLeftTheLibraryClosesItsPage() {
        val navigator = show(Screen.Collection(10))
        library.home.value = library.home.value.copy(movies = library.home.value.movies.take(1))
        rule.waitForIdle()
        assertEquals(Screen.Home, navigator.current)
    }
}
