package com.drivecinema.app.ui.mobile.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.drivecinema.app.core.browse.TitleQuery
import com.drivecinema.app.ui.mobile.phoneFilm
import com.drivecinema.app.ui.mobile.phoneSeries
import com.drivecinema.app.ui.mobile.recordingActions
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The phone's search: recent searches and genres first, then films and series in one list, best match on top. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PhoneSearchResultsTest {

    @get:Rule
    val rule = createComposeRule()

    private val library = listOf(phoneFilm("Arrival", genres = "Drama"), phoneFilm("Heat", genres = "Crime"), phoneSeries("Dark", genres = "Drama"))
    private var query by mutableStateOf(TitleQuery())
    private var searched = 0
    private val done = mutableListOf<String>()

    private fun show(recent: List<String> = emptyList()) = rule.setContent {
        SearchScreen(query, { query = it }, library, recent, onSearched = { searched++ }, actions = recordingActions(done))
    }

    private fun waitForResult(key: String) =
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("result_$key").fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aRowOpensThePageAndItsButtonPlaysAtOnce() {
        show()
        rule.onNode(hasSetTextAction()).performTextInput("ar")
        waitForResult("series:Dark")

        rule.onNodeWithTag("result_series:Dark").performClick()
        rule.onNodeWithTag("result_play_film:Arrival").performClick()
        assertEquals(listOf("open:Dark", "play:Arrival"), done)
        assertEquals("both are worth remembering", 2, searched)

        rule.onNodeWithTag("search_kind_Series").performClick()
        rule.onNodeWithTag("result_film:Arrival").assertDoesNotExist()
        rule.onNodeWithTag("result_series:Dark").assertExists()
    }

    @Test
    fun recentSearchesAndGenresStartASearch() {
        show(recent = listOf("heat"))
        rule.onNodeWithTag("recent_heat").performClick()
        waitForResult("film:Heat")

        rule.runOnIdle { query = TitleQuery() }
        rule.onNodeWithTag("genre_Drama").performClick()
        waitForResult("series:Dark")
        rule.onNodeWithTag("result_film:Arrival").assertExists()
        rule.onNode(hasSetTextAction() and hasText("Drama")).assertExists()
    }

    @Test
    fun aMissSaysSoAndOffersOtherTitles() {
        show()
        rule.onNode(hasSetTextAction()).performTextInput("zzz")
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("phone_row_unseen").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithText("Nothing called “zzz”").assertExists() }.isSuccess }
        assertEquals(1, searched)
    }
}
