package com.drivecinema.app.core.naming

import com.drivecinema.app.core.metadata.FakeTmdb
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.metadata.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tasks R.2/R.3: the naming helper's screen state on top of R.1's [NamingGuide]: search, pick, seasons loaded only
 * when opened, the layout chips, films, and no TMDB.
 */
class NamingGuideModelTest {

    private val tmdb = FakeTmdb.library()

    @After
    fun tearDown() = tmdb.close()

    private fun CoroutineScope.model(tmdbAvailable: Boolean = true, liveSearchDelayMs: Long = LIVE_DELAY) =
        NamingGuideModel(NamingGuide(tmdb.client), this, tmdbAvailable, liveSearchDelayMs)

    private fun searches(path: String = "/search/tv") = tmdb.paths.count { it == path }

    private suspend fun NamingGuideModel.awaitState(test: (NamingGuideState) -> Boolean): NamingGuideState =
        withTimeout(10_000) { state.first(test) }

    private suspend fun NamingGuideModel.awaitSeries(): NamingPick.Series =
        awaitState { (it.picked as? NamingPick.Series)?.isLoading == false }.picked as NamingPick.Series

    private suspend fun NamingGuideModel.awaitSeason(season: Int): NamingSeasonSection =
        awaitState { s -> (s.picked as? NamingPick.Series)?.sections?.get(season)?.let { !it.isLoading && it.table != null } == true }
            .let { (it.picked as NamingPick.Series).sections.getValue(season) }

    private suspend fun NamingGuideModel.searchFor(query: String): NamingGuideState {
        setQuery(query)
        search()
        return awaitState { !it.isSearching && (it.seriesResults != null || it.filmResults != null || it.searchFailed) }
    }

    @Test
    fun pickingTheAnimeOnePieceGivesTheTaggedFolderAndItsFirstSeason() = runBlocking {
        val model = model()
        val results = model.searchFor("One Piece").seriesResults!!
        assertEquals(setOf(111110, 37854), results.map { it.metadata.tmdbId }.toSet())

        model.pickSeries(results.single { it.animated })
        val picked = model.awaitSeries()

        assertEquals("One Piece (Anime) (1999)", picked.plan?.folderName)
        assertEquals("Series/One Piece (Anime) (1999)/", NamingTexts.seriesFolderPath(picked.plan!!.folderName))
        assertEquals(true, picked.plan.folderFindsShow)
        assertEquals("specials last", listOf(1, 2, 3), picked.orderedSections.take(3).map { it.season })
        assertEquals(0, picked.orderedSections.last().season)
        assertEquals("One Piece S01E01.mkv", model.awaitSeason(1).table!!.rows.first().fileName)
        assertEquals("only the first season is asked for", 1, tmdb.paths.count { "/season/" in it })
        assertEquals(1, (model.state.value.picked as NamingPick.Series).openSection?.season)
    }

    @Test
    fun showingASeasonLoadsItOnceAndTheRunningNumbersChipReusesIt() = runBlocking {
        val model = model()
        model.pickSeries(model.searchFor("One Piece").seriesResults!!.single { it.animated })
        model.awaitSeason(1)
        val requestsBefore = tmdb.paths.size

        model.openSeason(22)
        val season = model.awaitSeason(22)
        assertTrue(season.isOpen)
        assertEquals("One Piece S22E1086.mkv", season.table!!.rows.first().fileName)
        assertEquals("Season 22", season.table.rows.first().seasonFolder)
        assertTrue(season.table.rows.all { it.readsBack })
        assertTrue("One Piece numbers its episodes through the seasons", season.runningNumbersOffered)
        assertEquals(
            "the season has its own name (\"Arc 22\"), so the arc chip shows too",
            listOf(NamingGuide.Layout.SHOW_SEASON, NamingGuide.Layout.ARC_FOLDER, NamingGuide.Layout.RUNNING_NUMBER),
            NamingTexts.layouts(season)
        )
        assertEquals("one request for the opened season", requestsBefore + 1, tmdb.paths.size)

        model.setLayout(22, NamingGuide.Layout.RUNNING_NUMBER)
        val running = model.awaitState { s ->
            (s.picked as NamingPick.Series).sections.getValue(22).table?.layout == NamingGuide.Layout.RUNNING_NUMBER
        }.let { (it.picked as NamingPick.Series).sections.getValue(22) }
        assertEquals("One Piece - 1086.mkv", running.table!!.rows.first().fileName)
        assertEquals("Season 01", running.table.rows.first().seasonFolder)
        assertEquals("season 1, which the sync's matcher reads, is there already", requestsBefore + 1, tmdb.paths.size)

        model.openSeason(1)
        val picked = model.state.value.picked as NamingPick.Series
        assertEquals("one season at a time", listOf(1), picked.sections.values.filter { it.isOpen }.map { it.season })
        assertEquals("the other one keeps its rows", running.table, picked.sections.getValue(22).table)
        assertEquals(requestsBefore + 1, tmdb.paths.size)
    }

    @Test
    fun theArcChipGivesTheArcItsOwnFolder() = runBlocking {
        val model = model()
        model.pickSeries(model.searchFor("Bleach").seriesResults!!.first { it.metadata.tmdbId == 30984 })
        val picked = model.awaitSeries()
        assertTrue(picked.sections.getValue(2).arcOffered)
        assertFalse(picked.sections.getValue(1).arcOffered)

        model.openSeason(2)
        assertEquals("Bleach (2004)", model.awaitSeason(2).table!!.seriesFolder)
        model.setLayout(2, NamingGuide.Layout.ARC_FOLDER)
        val arc = model.awaitState { s ->
            (s.picked as NamingPick.Series).sections.getValue(2).table?.layout == NamingGuide.Layout.ARC_FOLDER
        }.let { (it.picked as NamingPick.Series).sections.getValue(2).table!! }
        assertEquals("Bleach Thousand-Year Blood War (2022)", arc.seriesFolder)
        assertEquals("Bleach Thousand-Year Blood War S02E01.mkv", arc.rows[13].fileName)
    }

    @Test
    fun aFilmGetsItsFilmsNameChecked() = runBlocking {
        val model = model()
        model.setKind(NamingSearchKind.FILMS)
        val films = model.searchFor("Ted").filmResults!!
        model.pickFilm(films.single { it.tmdbId == 72105 })
        val picked = model.awaitState { (it.picked as? NamingPick.Film)?.isLoading == false }.picked as NamingPick.Film

        assertEquals("Films/Ted (2012).mkv", NamingTexts.filmPath(picked.plan!!))
        assertEquals(true, picked.plan.appFindsIt)
        assertNull(NamingTexts.filmCheck(picked.plan))

        model.closePick()
        assertNull(model.state.value.picked)
        assertEquals("the results stay for Back", films, model.state.value.filmResults)
    }

    @Test
    fun switchingTheKindDropsTheOtherKindsResults() = runBlocking {
        val model = model()
        model.searchFor("Ted")
        model.setKind(NamingSearchKind.FILMS)
        assertNull(model.state.value.seriesResults)
        assertEquals("Ted", model.state.value.query)
    }

    /** BUG-038: the film stayed on the right after Series was pressed. */
    @Test
    fun switchingTheKindClosesThePickedTitle() = runBlocking {
        val model = model()
        model.setKind(NamingSearchKind.FILMS)
        model.pickFilm(model.searchFor("Ted").filmResults!!.single { it.tmdbId == 72105 })
        model.awaitState { (it.picked as? NamingPick.Film)?.isLoading == false }
        model.setQuery("")
        model.setKind(NamingSearchKind.SERIES)
        assertNull(model.state.value.picked)
        assertNull(model.state.value.seriesResults)
    }

    @Test
    fun withoutTmdbNothingIsAsked() = runBlocking {
        val model = model(tmdbAvailable = false)
        model.setQuery("Breaking Bad")
        model.search()

        assertFalse(model.state.value.isSearching)
        assertNull(model.state.value.seriesResults)
        assertTrue(tmdb.paths.isEmpty())
    }

    @Test
    fun anEmptyQuerySearchesNothing() = runBlocking {
        val model = model()
        model.setQuery("   ")
        model.search()
        assertFalse(model.state.value.isSearching)
        assertTrue(tmdb.paths.isEmpty())
    }

    // ---- The TV's names panel ----

    @Test
    fun thePreviewGivesThePickedNamesWithoutAskingTmdb() = runBlocking {
        val model = model()
        val results = model.searchFor("One Piece").seriesResults!!
        val anime = results.single { it.animated }
        val requests = tmdb.paths.size

        val preview = NamingGuide.seriesPreview(anime, results)
        assertEquals(NamingGuide.SeriesPreview("One Piece (Anime) (1999)", "Season 01", "One Piece S01E01.mkv"), preview)
        assertEquals("no request for a preview", requests, tmdb.paths.size)

        model.pickSeries(anime)
        assertEquals("the pick names the same folder", preview.folderName, model.awaitSeries().plan!!.folderName)
    }

    @Test
    fun aFilmsPreviewIsItsFilmsName() = runBlocking {
        val model = model()
        model.setKind(NamingSearchKind.FILMS)
        val ted = model.searchFor("Ted").filmResults!!.single { it.tmdbId == 72105 }
        model.pickFilm(ted)
        val plan = (model.awaitState { (it.picked as? NamingPick.Film)?.isLoading == false }.picked as NamingPick.Film).plan!!
        assertEquals(plan.fileName, NamingGuide.filmPreview(ted))
        assertEquals("Films/Ted (2012).mkv", NamingTexts.filmPath(NamingGuide.filmPreview(ted)))
    }

    // ---- The file type, the library's titles and the recent names (FEAT-011) ----

    @Test
    fun theFileTypeChangesEveryNameWithoutAskingTmdb() = runBlocking {
        val model = model()
        model.pickSeries(model.searchFor("One Piece").seriesResults!!.single { it.animated })
        model.awaitSeason(1)
        val requests = tmdb.paths.size
        model.setExtension("mp4")
        assertEquals("One Piece S01E01.mp4", (model.state.value.picked as NamingPick.Series).openSection!!.table!!.rows.first().fileName)
        assertEquals(requests, tmdb.paths.size)

        model.openSeason(22)
        assertEquals("a season loaded later too", "One Piece S22E1086.mp4", model.awaitSeason(22).table!!.rows.first().fileName)
    }

    @Test
    fun aLibraryTitleIsPickedWithoutTypingAndRemembered() = runBlocking {
        val model = model()
        model.pickFromLibrary(NamingLibraryTitle(NamingSearchKind.SERIES, 37854, "One Piece", 1999, null))
        assertEquals("the folder name knows the other One Piece", "One Piece (Anime) (1999)", model.awaitSeries().plan!!.folderName)

        model.pickFromLibrary(NamingLibraryTitle(NamingSearchKind.FILMS, 72105, "Ted", 2012, null))
        model.awaitState { (it.picked as? NamingPick.Film)?.isLoading == false }
        assertEquals(listOf("Films/Ted (2012).mkv", "Series/One Piece (Anime) (1999)/"), model.state.value.recent)
        assertEquals(listOf("Ted (2012).mkv", "One Piece (Anime) (1999)"), model.state.value.recent.map(NamingTexts::nameOf))

        model.startOver()
        assertNull(model.state.value.picked)
        assertNull(model.state.value.filmResults)
    }

    // ---- Search as you type ----

    @Test
    fun typingSearchesOnceTheTypingStops() = runBlocking {
        val model = model()
        listOf("O", "On", "One", "One ", "One P", "One Piece").forEach(model::setQuery)
        val state = model.awaitState { !it.isSearching && it.seriesResults != null }

        assertEquals("each letter cancels the search before it", 1, searches())
        assertTrue(state.seriesResults!!.any { it.metadata.tmdbId == 37854 })
    }

    @Test
    fun oneLetterAsksNothing() = runBlocking {
        val model = model()
        model.setQuery("O")
        delay(LIVE_DELAY * 4)
        assertFalse(model.state.value.isSearching)
        assertTrue(tmdb.paths.isEmpty())
    }

    @Test
    fun resultsStayWhileATypoIsFixedAndGoWithAnEmptyField() = runBlocking {
        val model = model()
        val results = model.searchFor("Bleach").seriesResults!!
        model.setQuery("B")
        delay(LIVE_DELAY * 4)
        assertEquals(results, model.state.value.seriesResults)

        model.setQuery("")
        assertNull(model.state.value.seriesResults)
        assertEquals(1, searches())
    }

    @Test
    fun theSearchKeySearchesAtOnceAndOnlyOnce() = runBlocking {
        // A pause far longer than the wait below: only the Search key can have asked.
        val model = model(liveSearchDelayMs = 60_000)
        model.setQuery("Bleach")
        model.search()
        model.awaitState { !it.isSearching && it.seriesResults != null }

        model.search()
        assertFalse("the same query again asks TMDB nothing", model.state.value.isSearching)
        assertEquals(1, searches())
    }

    @Test
    fun aNewerQueryWins() = runBlocking {
        val model = model()
        model.setQuery("One Piece")
        model.search()
        model.setQuery("Bleach")
        model.search()
        val state = model.awaitState { !it.isSearching && it.seriesResults != null }
        assertTrue(state.seriesResults!!.isNotEmpty())
        assertTrue(state.seriesResults.none { it.metadata.tmdbId == 37854 })
    }

    @Test
    fun aPickIsNotClosedByASearchStillWaitingForTheTyping() = runBlocking {
        val model = model()
        model.setKind(NamingSearchKind.FILMS)
        val films = model.searchFor("Ted").filmResults!!
        val ted = films.single { it.tmdbId == 72105 }

        // The remote reaches OK before the typing pause is over.
        model.setQuery("Ted 2")
        model.pickFilm(ted)
        delay(LIVE_DELAY * 4)

        assertEquals(ted, (model.state.value.picked as? NamingPick.Film)?.film)
        // (The pick's own name check searches TMDB too, so the requests aren't counted.)
        assertEquals("\"Ted 2\" was never searched", films, model.state.value.filmResults)
    }

    @Test
    fun switchingTheKindSearchesTheQueryAgain() = runBlocking {
        val model = model()
        model.searchFor("Ted")
        model.setKind(NamingSearchKind.FILMS)
        val films = model.awaitState { !it.isSearching && it.filmResults != null }.filmResults!!
        assertTrue(films.any { it.tmdbId == 72105 })
        assertNull(model.state.value.seriesResults)
    }

    @Test
    fun tmdbDownIsSaid() = runBlocking {
        // Nothing listens on port 1.
        val down = TmdbClient(apiKey = "test_key", baseUrl = "http://127.0.0.1:1/3")
        val model = NamingGuideModel(NamingGuide(down), this, tmdbAvailable = true)
        val state = model.searchFor("Breaking Bad")
        assertTrue(state.searchFailed)
        assertNull(state.seriesResults)
    }

    private companion object {
        /** A short typing pause, so the tests don't wait 350 ms each. */
        const val LIVE_DELAY = 50L
    }
}
