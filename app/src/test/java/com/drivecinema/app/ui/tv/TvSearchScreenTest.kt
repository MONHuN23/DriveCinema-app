package com.drivecinema.app.ui.tv

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import com.drivecinema.app.core.browse.TitleQuery
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.seriesCards
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.search.RecentSearches
import com.drivecinema.app.ui.tv.search.TvSearchScreen
import com.drivecinema.app.ui.tv.search.typed
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEAT-014: the letter board, what it finds while typing, and the D-pad between the two. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvSearchScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var focusManager: FocusManager
    private var query by mutableStateOf(TitleQuery())
    private val opened = mutableListOf<String>()
    private val recent = RecentSearches()

    private fun film(id: String, title: String, genres: String) =
        MediaItemEntity(id = id, type = MediaType.MOVIE, title = title, parentFolderId = "root", genres = genres)

    private val movies = listOf(film("same", "Alpha film", "Drama"), film("bolt", "Bolt", "Family"), film("heat", "Heat", "Crime, Drama"))
    private val series = listOf(SeriesEntity(id = "same", title = "Alpha show", genres = "Drama"), SeriesEntity(id = "dark", title = "Dark", genres = "Crime"))

    private fun show() {
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                focusManager = LocalFocusManager.current
                TvSearchScreen(
                    query, { query = it }, filmCards(movies) + seriesCards(series), recent.words,
                    onSearched = { recent.add(query) }, onCardClick = { opened += it.title }, onTab = {}
                )
            }
        }
        rule.waitForIdle()
    }

    private fun card(title: String) = rule.onNode(hasText(title) and hasClickAction())
    private fun tag(tag: String) = rule.onNodeWithTag(tag)

    /** The search runs off the main thread. */
    private fun waitFor(title: String) {
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(title) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun press(tag: String) {
        tag(tag).requestFocus()
        rule.waitForIdle()
        tag(tag).performClick()
        rule.waitForIdle()
    }

    private fun move(direction: FocusDirection) {
        rule.runOnUiThread { focusManager.moveFocus(direction) }
        rule.waitForIdle()
    }

    @Test
    fun lettersFindTitlesAndBothKindsOpenTheirOwnPage() {
        show()
        tag("tv_key_A").assertIsFocused()
        listOf("A", "L", "P").forEach { press("tv_key_$it") }
        waitFor("Alpha show")
        tag("tv_search_words").assertTextEquals("alp")
        card("Bolt").assertDoesNotExist()

        press("tv_kind_Series")
        card("Alpha film").assertDoesNotExist()
        card("Alpha show").performClick()
        press("tv_kind_All")
        card("Alpha film").performClick()
        assertEquals(listOf("Alpha show", "Alpha film"), opened)
        assertEquals(listOf("alp"), recent.words)
    }

    @Test
    fun rightGoesToTheResultsAndLeftBackToTheLastLetter() {
        show()
        press("tv_key_A")
        press("tv_key_L")    // the board's last column
        waitFor("Alpha film")
        move(FocusDirection.Right)
        card("Alpha film").assertIsFocused()
        move(FocusDirection.Right)
        card("Alpha show").assertIsFocused()
        repeat(2) { move(FocusDirection.Left) }
        tag("tv_key_L").assertIsFocused()
        tag("tv_search_words").assertTextEquals("al")
        move(FocusDirection.Up)
        move(FocusDirection.Up)
        tag("tv_tab_search").assertIsFocused()
        move(FocusDirection.Down)
        tag("tv_key_F").assertIsFocused()
    }

    @Test
    fun aGenreMovesTheFocusToItsTitlesAndDeleteClearsIt() {
        show()
        press("tv_genre_Crime")
        waitFor("Dark")
        rule.waitUntil(5_000) { runCatching { card("Heat").assertIsFocused() }.isSuccess || runCatching { card("Dark").assertIsFocused() }.isSuccess }
        card("Bolt").assertDoesNotExist()
        press("tv_key_Delete")
        assertEquals(TitleQuery(), query)
        tag("tv_genre_Crime").assertExists()
    }

    @Test
    fun aMissedSearchOffersTitlesNotStartedYet() {
        query = TitleQuery("zzz")
        show()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Nothing called “zzz”")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Delete a letter, or try one of these.").assertExists()
        press("tv_key_F")
        move(FocusDirection.Right)
        rule.onNodeWithText("Not started yet").assertExists()
        assertEquals("zzzf", query.text)
    }

    @Test
    fun keysEditTheText() {
        assertEquals("a ", TitleQuery("a").typed("Space").text)
        assertEquals("a ", TitleQuery("a ").typed("Space").text)
        assertEquals("", TitleQuery().typed("Space").text)
        assertEquals("a", TitleQuery("ab").typed("Delete").text)
        assertEquals(TitleQuery("d"), TitleQuery(genre = "Crime").typed("D"))
        assertEquals(TitleQuery(), TitleQuery("abc").typed("Clear"))
    }
}
