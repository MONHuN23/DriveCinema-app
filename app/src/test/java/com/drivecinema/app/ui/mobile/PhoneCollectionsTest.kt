package com.drivecinema.app.ui.mobile

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.navigation.AppNavigator
import com.drivecinema.app.ui.navigation.NavTestCollections
import com.drivecinema.app.ui.navigation.NavTestLibrary
import com.drivecinema.app.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** FEAT-017 on the phone: stacks in the Library, a collection's page and its row on a film's page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PhoneCollectionsTest {

    @get:Rule
    val rule = createComposeRule()

    private val library = NavTestCollections()

    private fun show(vararg stack: Screen): AppNavigator {
        val navigator = AppNavigator(listOf(Screen.Home, *stack))
        rule.setContent { DriveCinemaTheme(isTv = false) { NavTestLibrary.Screens(navigator, isTv = false, homeState = library.home, actions = library.actions) } }
        return navigator
    }

    private fun tag(tag: String) = rule.onNodeWithTag(tag)
    private fun button(text: String) = rule.onNode(hasText(text) and hasClickAction())

    @Test
    fun theLibraryGroupsFilmsAndTheStackOpensItsPage() {
        val navigator = show()
        tag("see_all_films").performScrollTo().performClick()
        button("Homecoming").assertDoesNotExist()
        tag("library_group").assertIsOn().performClick().assertIsOff()
        button("Homecoming").assertExists()
        button("Spider-Man").assertDoesNotExist()

        tag("library_group").performClick()
        button("Spider-Man").assertTextContains("4 films · 2 watched").performClick()
        rule.waitForIdle()
        assertEquals(Screen.Collection(10), navigator.current)
        tag("collection_play").assertTextEquals("Play next: No Way Home").performClick()
        assertEquals(listOf("way"), library.actionsPlayed)
        tag("collection_film_way").performScrollTo().assertTextContains("Up next").performClick()
        rule.waitForIdle()
        assertEquals(Screen.MovieDetails("way"), navigator.current)
    }

    /** BUG-018: they were there for the tests, but had no width. */
    @Test
    fun theFilterChipsShowTheirWords() {
        show()
        tag("see_all_films").performScrollTo().performClick()
        rule.onNodeWithText("Unwatched", useUnmergedTree = true).assertWidthIsAtLeast(40.dp)
    }

    @Test
    fun aFilmsPageLeadsToItsCollection() {
        val navigator = show(Screen.MovieDetails("home"))
        rule.onNodeWithText("Part of Spider-Man").assertExists()
        rule.onNodeWithText("This film", useUnmergedTree = true).assertExists()
        tag("see_all_part").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(Screen.Collection(10), navigator.current)
    }
}
