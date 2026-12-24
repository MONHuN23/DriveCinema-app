package com.drivecinema.app.core.browse

import com.drivecinema.app.core.database.dao.SeriesEpisodeCount
import com.drivecinema.app.core.database.dao.WatchHistoryRow
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.ui.player.WatchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The browse logic the PC, the TV and the phone share: search, genres, recent searches, progress and the daily pick. */
class TitleSearchTest {

    private fun film(title: String, genres: String? = null, rating: Double? = null, backdrop: String? = null, overview: String? = null) =
        TitleCard(
            MediaItemEntity(
                id = title, type = MediaType.MOVIE, title = title, parentFolderId = "films", genres = genres,
                voteAverage = rating, backdropPath = backdrop, overview = overview
            )
        )

    private fun search(query: String, vararg titles: String) =
        TitleSearch.byText(query, titles.map { film(it) }).hits.map { it.title }

    @Test
    fun accentsCaseAndPunctuationDontMatter() {
        assertEquals(listOf("Pokémon"), search("pokemon", "Pokémon", "Heat"))
        assertEquals(listOf("Üvegtigris"), search("uveg", "Üvegtigris"))
        assertEquals(listOf("Amelie"), search("AMÉLIE", "Amelie"))
        assertEquals(listOf("Spider-Man"), search("spider man", "Spider-Man"))
        assertEquals(emptyList<String>(), search(" - ", "Spider-Man"))
        assertEquals("a % is no wildcard", emptyList<String>(), search("%", "Heat"))
    }

    @Test
    fun theStartOfTheTitleGoesFirstThenTheStartOfAWord() {
        assertEquals(
            listOf("Lone Star", "The Long Road", "Hello"),
            search("lo", "Hello", "The Long Road", "Lone Star", "Heat")
        )
    }

    @Test
    fun theMatchIsMarkedWhereItIs() {
        assertEquals(4..5, TitleSearch.matchIn("The Lőrinc", "lo"))
        assertEquals("a word's start before the middle of one", 6..7, TitleSearch.matchIn("Hello Lola", "lo"))
        assertNull(TitleSearch.matchIn("Heat", "lo"))
    }

    @Test
    fun similarTitlesLeaveOutWhatWasFound() {
        val library = listOf(film("Dune", "Drama"), film("Dune Two", "Drama"), film("Arrival", "Drama"), film("Party", "Comedy"))
        assertEquals(listOf("Arrival"), TitleSearch.byText("dune", library).similar.map { it.title })
    }

    @Test
    fun genresCountTheirTitlesAndDontShareAPicture() {
        val library = listOf(film("A", "Drama, Crime", 9.0, "/a.jpg"), film("B", "Drama", 8.0, "/b.jpg"), film("C", "Drama"))
        assertEquals(listOf(GenreTile("Drama", 3, "/a.jpg"), GenreTile("Crime", 1, "/a.jpg")), TitleSearch.genreTiles(library))
        val two = listOf(film("A", "Drama, Crime", 9.0, "/a.jpg"), film("B", "Drama, Crime", 8.0, "/b.jpg"))
        assertEquals(listOf("/a.jpg", "/b.jpg"), TitleSearch.genreTiles(two).map { it.backdropPath })
        assertEquals(listOf("A", "B", "C"), TitleSearch.byGenre("Drama", library).hits.map { it.title })
    }

    @Test
    fun aRecentSearchMovesToTheFrontOnce() {
        assertEquals(listOf("Amélie", "heat"), TitleSearch.withRecent(listOf("heat", "amelie"), " Amélie "))
        assertEquals(listOf("heat"), TitleSearch.withRecent(listOf("heat"), "a"))
        assertEquals(TitleSearch.MAX_RECENT, (1..9).fold(emptyList<String>()) { all, n -> TitleSearch.withRecent(all, "film $n") }.size)
    }

    @Test
    fun progressIsPerFilmAndPerSeries() {
        fun row(id: String, type: MediaType, seriesId: String?, positionMs: Long, done: Boolean) =
            WatchHistoryRow(id, id, type, null, null, seriesId, 1, 1, positionMs, 100 * 60_000L, done, 0)
        val progress = titleProgress(
            listOf(
                row("film", MediaType.MOVIE, null, 50 * 60_000L, false),
                row("e1", MediaType.EPISODE, "half", 0, true),
                row("e2", MediaType.EPISODE, "begun", 60_000L, false),
                row("e3", MediaType.EPISODE, "all", 0, true)
            ),
            listOf(SeriesEpisodeCount("half", 4), SeriesEpisodeCount("begun", 4), SeriesEpisodeCount("all", 1))
        )
        assertEquals(TitleProgress(WatchState.IN_PROGRESS, 0.5f, "50 min left"), progress[TitleKeys.film("film")])
        assertEquals(TitleProgress(WatchState.IN_PROGRESS, 0.25f, "1 of 4 watched"), progress[TitleKeys.series("half")])
        assertEquals(TitleProgress(WatchState.IN_PROGRESS, note = "Started"), progress[TitleKeys.series("begun")])
        assertEquals(TitleProgress(WatchState.WATCHED, note = "Watched"), progress[TitleKeys.series("all")])
        assertEquals(WatchState.NOT_STARTED, seriesCards(listOf(SeriesEntity("new", "New")), progress).single().progress.state)
    }

    @Test
    fun thePickStaysTheSameForADayAndIsNeverStarted() {
        val fresh = (1..8).map { film("Film $it", rating = it.toDouble(), backdrop = "/$it.jpg", overview = "Text") }
        val library = fresh + film("No picture", overview = "Text") +
            film("Started", backdrop = "/s.jpg", overview = "Text").copy(progress = TitleProgress(WatchState.IN_PROGRESS))
        val picks = homePicks(library, day = 20_000)
        assertEquals(picks, homePicks(library.reversed(), day = 20_000))
        assertEquals(fresh.map { it.title }.toSet(), picks.map { it.title }.toSet())
        assertEquals("another day, another first pick", true, (20_000L..20_010L).map { homePicks(library, it).first().title }.distinct().size > 1)
    }
}
