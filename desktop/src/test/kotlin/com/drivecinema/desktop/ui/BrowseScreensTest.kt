package com.drivecinema.desktop.ui

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleQuery
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.desktop.browse.BrowseKind
import com.drivecinema.desktop.browse.HomeContent
import com.drivecinema.desktop.browse.MovieDetails
import com.drivecinema.desktop.browse.SeriesDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-013: Home, Films, search and the title pages. */
class BrowseScreensTest : SceneTest() {
    private val f = BrowseFixtures
    private val log = mutableListOf<String>()
    private val actions = TitleActions({ log += "open ${it.key}" }, { log += "play ${it.key}" }, { card -> f.resume.takeIf { card.series != null } })

    private fun showHome(content: HomeContent) {
        var pick by mutableStateOf(0)
        show(1920, 1056) { HomeScreen(content, f.top, LazyListState(), pick, { pick = it }, actions, {}) }
    }

    @Test
    fun withNothingStartedHomeRecommendsATitleAndAnotherOne() {
        showHome(f.unwatched)
        assertTrue("Tonight's pick, not started yet" in texts())
        val first = texts().let { it[it.indexOf("Tonight's pick, not started yet") + 1] }
        click("Another pick")
        assertFalse(first == texts().let { it[it.indexOf("Tonight's pick, not started yet") + 1] })
        assertFalse("Continue Watching" in texts())
    }

    @Test
    fun homeGoesOnWithWhatWasWatchedLast() {
        showHome(f.started)
        assertTrue(texts().containsAll(listOf("Continue where you left off", "S1E2 · Into the Storm · 9 min left", "Continue Watching")))
        assertFalse("Another pick" in texts())
        // BUG-019: what is on top is the row's first card too.
        val notes = texts().filter { it == "S1E2 · 9 min left" || it == "87 min left" }
        assertEquals(listOf("S1E2 · 9 min left", "87 min left"), notes)
        click("Resume S1E2")
        assertEquals(listOf("play cw:e2"), log)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun restingOnAPosterOpensItsCard() {
        show(1920, 1056) { BrowseScreen(BrowseKind.FILMS, f.started.films, CatalogFilter(), {}, f.top, LazyGridState(), actions) }
        assertFalse("Details" in texts())
        scene!!.sendPointerEvent(PointerEventType.Move, Offset(150f, 350f))
        waitFor("Details")
        // The pointer moves onto the opened part: it stays open, and the poster under it doesn't take the click.
        scene!!.sendPointerEvent(PointerEventType.Move, Offset(450f, 350f))
        repeat(5) { settle(); Thread.sleep(100) }
        assertEquals(1, texts().count { it == "Details" })
        click("Details")
        assertEquals(1, log.size)
    }

    @Test
    fun filmsAreFilteredWithCounts() {
        var filter by mutableStateOf(CatalogFilter())
        show(1920, 1056) { BrowseScreen(BrowseKind.FILMS, f.started.films, filter, { filter = it }, f.top, LazyGridState(), actions) }
        click("In progress")
        assertTrue("1 of 10" in texts())
        click("Animated")
        assertTrue("Nothing matches these filters" in texts())
        click("Clear filters")
        assertTrue("10" in texts() && "Red Sand" in texts())
    }

    @Test
    fun searchStartsWithGenresAndFindsWithoutAccents() {
        var query by mutableStateOf(TitleQuery())
        var kept = 0
        show(1920, 1056) { SearchScreen(query, { query = it }, f.started.titles, listOf("night"), { kept++ }, actions, {}) }
        assertTrue(texts().containsAll(listOf("Recent searches", "Browse by genre", "Mystery", "Not started yet")))

        click("night")
        waitFor("Best match")
        assertTrue(texts().containsAll(listOf("Best match", "Night Harbour", "More results", "Night Signal")))
        click("Resume")
        assertEquals(listOf("play film:m2"), log)
        assertEquals(1, kept)

        query = TitleQuery("amelie")
        waitFor("Amélie's Garden")
        query = TitleQuery("zzz")
        waitFor("Nothing called “zzz” in your library")
        query = TitleQuery(genre = "Mystery")
        waitFor("Top rated in Mystery")
    }

    /** The search runs on another thread, and a card opens after a moment. */
    private fun waitFor(text: String) {
        repeat(100) { settle(); if (text in texts()) return; Thread.sleep(10) }
        throw AssertionError("$text not in ${texts()}")
    }

    @Test
    fun aFilmsPageSaysWhichCopyPlays() {
        val sources = listOf(
            MediaSourceEntity("local", "m1", SourceKind.LOCAL, videoCodec = "HEVC", widthPx = 1920, heightPx = 1080, sizeBytes = 8_800_000_000),
            MediaSourceEntity("m1", "m1", SourceKind.DRIVE, durationMs = 6_240_000, container = "MP4")
        )
        var fromStart: Boolean? = null
        show(1920, 1056) {
            MovieDetailsScreen(MovieDetails(f.films[0], PlaybackProgressEntity("m1", 3_360_000, 6_240_000), sources), f.unwatched.films.drop(1).take(5), f.top, actions, { fromStart = it }, {})
        }
        assertTrue(texts().containsAll(listOf("48 min left", "This PC", "1080p · HEVC · 8.2 GB", "Drive", "MP4", "More Like This")))
        assertEquals(1, texts().count { it == "Plays this one" })
        click("Start from beginning")
        assertEquals(true, fromStart)
        click("Resume")
        assertEquals(false, fromStart)
    }

    @Test
    fun aSeriesPageShowsTheEpisodeToGoOnWith() {
        val played = mutableListOf<String>()
        val details = SeriesDetails(f.show, f.episodes.groupBy { it.seasonNumber!! }, mapOf("e1" to PlaybackProgressEntity("e1", 1, 1, isCompleted = true), "e2" to PlaybackProgressEntity("e2", 840_000, 1_380_000)))
        show(1920, 1056) { SeriesDetailsScreen(details, f.resume, f.top, { played += it.id }, {}, {}) }
        assertTrue(texts().containsAll(listOf("Resume S1E2 · 9 min left", "Watched", "E2. Episode title 2", "Naming check")))
        click("Resume S1E2 · 9 min left")
        click("Season 2")
        assertTrue("E1. Episode title 6" in texts())
        click("Play this episode")
        assertEquals(listOf("e2", "e6"), played)
    }

    /** BUG-033: the page's text and posters showed through the top bar. */
    @Test
    fun nothingShowsThroughTheTopBarOnceAPageIsScrolled() {
        val pages = mapOf<String, @Composable () -> Unit>(
            "Home" to { HomeScreen(f.started, f.top, remember { LazyListState() }, 0, {}, actions, {}) },
            "Films" to { BrowseScreen(BrowseKind.FILMS, f.started.films, CatalogFilter(), {}, f.top, remember { LazyGridState() }, actions) },
            "film" to { MovieDetailsScreen(MovieDetails(f.films[0], null, emptyList()), f.unwatched.films.take(5), f.top, actions, {}, {}) },
            "series" to { SeriesDetailsScreen(SeriesDetails(f.show, mapOf(1 to f.episodes), emptyMap()), f.resume, f.top, {}, {}, {}) }
        )
        for ((name, page) in pages) {
            checkTheBarHidesTheScrolledPage(name, page)
            tearDown()
        }
    }
}
