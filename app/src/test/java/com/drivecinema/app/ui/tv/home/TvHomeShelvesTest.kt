package com.drivecinema.app.ui.tv.home

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.homeRows
import com.drivecinema.app.core.browse.seriesCards
import com.drivecinema.app.core.browse.homeShelves
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.requestFocus
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.ui.mobile.home.MobileHomeUiState
import com.drivecinema.app.ui.navigation.AppNavigator
import com.drivecinema.app.ui.navigation.NavTestLibrary
import com.drivecinema.app.ui.navigation.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEAT-003: which curated shelves TV Home gets, their keys, and Back to a card on one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvHomeShelvesTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun films(count: Int, genres: String?, prefix: String = "f", language: String? = "en", rating: Double? = null) =
        List(count) {
            MediaItemEntity(
                id = "$prefix$it", type = MediaType.MOVIE, title = "$prefix $it", parentFolderId = "films",
                genres = genres, originalLanguage = language, voteAverage = rating
            )
        }

    private val animeShow = SeriesEntity(id = "op", title = "One Piece", genres = "Animation", originalLanguage = "ja", overview = "Pirates.")

    private fun titles(movies: List<MediaItemEntity>, series: List<SeriesEntity> = emptyList()) =
        homeShelves(filmCards(movies), seriesCards(series)).map { it.title }

    @Test
    fun aShelfNeedsEnoughTitles() {
        val anime = films(2, "Animation", language = "ja")
        assertEquals(emptyList<String>(), titles(anime))
        assertEquals("films and series count together", listOf("Anime"), titles(anime, listOf(animeShow)))
        assertEquals(emptyList<String>(), titles(films(3, "Animation")))
        assertEquals(listOf("Animated Films"), titles(films(4, "Animation")))
        assertEquals(emptyList<String>(), titles(films(4, "Drama", rating = 7.5) + films(9, "Drama", "low", rating = 7.4)))
        assertEquals(listOf("Top Rated"), titles(films(5, "Drama", rating = 7.5)))
    }

    @Test
    fun aLibraryOfTwentyGetsItsTwoMostFrequentGenres() {
        val library = films(8, "Drama, Crime", "a") + films(6, "Comedy", "b") + films(5, "Animation, Comedy", "c", language = "ja")
        assertEquals("19 titles", listOf("Anime"), titles(library))
        assertEquals(listOf("Anime", "Comedy", "Crime"), titles(library + films(1, null, "d")))
        assertEquals("a genre of a few titles is no shelf", emptyList<String>(), titles(films(3, "War") + films(20, null, "x")))
    }

    @Test
    fun topRatedStartsWithTheBest() {
        val movies = films(5, "Drama", rating = 7.5) + films(1, "Drama", "best", rating = 9.0)
        assertEquals("best 0", homeShelves(filmCards(movies), emptyList()).single().cards.first().title)
    }

    @Test
    fun aCardOnAShelfHasItsOwnKey() {
        val card = TitleCard(series = animeShow)
        fun row(id: String, isShelf: Boolean) = TitleRow(id, id, listOf(card), isShelf = isShelf)
        assertEquals("series:op", row("series", isShelf = false).keyOf(card))
        assertEquals("shelf:anime:series:op", row("anime", isShelf = true).keyOf(card))
        assertEquals("shelf:top:series:op", row("top", isShelf = true).keyOf(card))
    }

    @Test
    fun theRowsAreInTheDesignsOrderWithoutTheEmptyOnes() {
        val watching = ContinueWatchingItem("a0", "a 0", MediaType.MOVIE, null, null, 60_000, 120_000, 0)
        val library = films(8, "Drama", "a", rating = 8.0) + films(6, "Comedy", "b") + films(6, "Animation", "c", language = "ja")
        assertEquals(
            listOf("Continue Watching", "Top Rated", "Anime", "Drama", "Comedy", "Films", "Series"),
            homeRows(listOf(watching), filmCards(library), seriesCards(listOf(animeShow))).map { it.title }
        )
        assertEquals(listOf("Films"), homeRows(emptyList(), filmCards(films(1, "Drama")), emptyList()).map { it.title })
        assertEquals(emptyList<TitleRow>(), homeRows(emptyList(), emptyList(), emptyList()))
    }

    @Test
    fun backFocusesTheShelfsCardNotTheSameFilmInAnotherRow() {
        val movies = NavTestLibrary.movies.map { it.copy(genres = "Animation", originalLanguage = "en", voteAverage = 8.0) }
        val navigator = AppNavigator(listOf(Screen.Home))
        rule.setContent {
            NavTestLibrary.Screens(
                navigator, isTv = true,
                homeState = MutableStateFlow(MobileHomeUiState(movies = movies))
            )
        }
        rule.waitForIdle()
        // Top Rated, Animated Films, Films: the same seven films in each.
        rule.onNodeWithTag("tv_home_rows").performScrollToIndex(0)
        val card = "tv_home_card_shelf:top:film:m1"
        rule.onNodeWithTag(card).requestFocus()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()

        rule.onNodeWithTag(card).performClick()
        rule.waitForIdle()
        assertEquals(Screen.MovieDetails("m1"), navigator.current)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag(card).assertIsFocused()
    }
}
