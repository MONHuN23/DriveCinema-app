package com.drivecinema.app.core.browse

import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.TmdbCollectionEntity
import com.drivecinema.app.core.metadata.CatalogClassifier
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.core.metadata.CatalogSort
import com.drivecinema.app.ui.player.WatchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** FEAT-017: which films make a collection, their order, and what comes next. */
class TitleCollectionsTest {
    private val matrix = TmdbCollectionEntity(10, "The Matrix Collection")

    private fun film(
        title: String, tmdbId: Int?, collectionId: Int? = 10, date: String? = null, year: Int? = null,
        state: WatchState = WatchState.NOT_STARTED, id: String = title
    ) = TitleCard(
        movie = MediaItemEntity(
            id, MediaType.MOVIE, title, year = year, parentFolderId = "f", tmdbId = tmdbId, releaseDate = date, collectionId = collectionId
        ),
        progress = TitleProgress(state)
    )

    @Test
    fun filmsAreInReleaseOrderAlsoWithinAYear() {
        val films = listOf(
            film("Revolutions", 3, date = "2003-11-05"), film("Undated", 5), film("Reloaded", 2, date = "2003-05-15"),
            film("Resurrections", 4, year = 2021), film("The Matrix", 1, date = "1999-03-31")
        )
        assertEquals(
            listOf("The Matrix", "Reloaded", "Revolutions", "Resurrections", "Undated"),
            titleCollections(films, listOf(matrix)).single().films.map { it.title }
        )
    }

    @Test
    fun oneFilmOrTwoFilesOfItAreNotACollection() {
        val copies = listOf(film("The Matrix", 1, id = "hd"), film("The Matrix", 1, id = "4k", state = WatchState.WATCHED))
        assertEquals(emptyList<TitleCollection>(), titleCollections(copies, listOf(matrix)))

        val collection = titleCollections(copies + film("Reloaded", 2, date = "2003-05-15"), listOf(matrix)).single()
        assertEquals("the watched copy stands for the film", setOf("4k", "Reloaded"), collection.films.map { it.movie!!.id }.toSet())
    }

    @Test
    fun similarTitlesAloneAreNeverGrouped() {
        val films = listOf(film("Ocean's Eleven", 1, collectionId = null), film("Ocean's Twelve", null, collectionId = null))
        assertEquals(emptyList<TitleCollection>(), titleCollections(films, listOf(matrix)))
    }

    @Test
    fun playNextIsTheFirstFilmNotFinished() {
        fun collection(vararg states: WatchState) =
            titleCollections(states.mapIndexed { i, state -> film("Film $i", i + 1, date = "200$i-01-01", state = state) }, listOf(matrix)).single()

        val started = collection(WatchState.WATCHED, WatchState.IN_PROGRESS, WatchState.NOT_STARTED)
        assertEquals("Film 1", started.next!!.title)
        assertEquals(1, started.watchedCount)
        assertNull(collection(WatchState.WATCHED, WatchState.WATCHED).next)
    }

    private val spider = TmdbCollectionEntity(20, "Spider-Man Collection", overview = "Peter Parker.")
    private val spiderFilms = listOf(
        film("Homecoming", 21, 20, "2017-07-05", 2017, WatchState.WATCHED), film("Far From Home", 22, 20, "2019-07-02", 2019),
        film("Brand New Day", 23, 20, "2026-07-31", 2026)
    )

    @Test
    fun aStackSaysHowManyFilmsAreWatched() {
        val collection = titleCollections(spiderFilms, listOf(spider)).single()
        assertEquals("Spider-Man", collection.card.title)
        assertEquals("collection:20", collection.card.key)
        assertEquals("3 films · 1 watched", collection.card.facts)
        assertEquals("Peter Parker.", collection.card.overview)
        assertEquals("3 films · 2017 – 2026 · 1 of 3 watched", collection.facts)
        assertEquals("Play next: Far From Home", collection.playLabel)
        assertEquals(WatchState.IN_PROGRESS, collection.card.progress.state)

        fun with(state: WatchState) = TitleCollection(spider, spiderFilms.map { it.copy(progress = TitleProgress(state)) })
        assertEquals("Play: Homecoming", with(WatchState.NOT_STARTED).playLabel)
        assertEquals("Resume: Homecoming", with(WatchState.IN_PROGRESS).playLabel)
        assertEquals("Watch again: Homecoming", with(WatchState.WATCHED).playLabel)
        assertEquals("3 films · all watched", with(WatchState.WATCHED).countText)
    }

    @Test
    fun aFilterThatLeavesOneFilmShowsTheFilmNotTheStack() {
        val library = spiderFilms + film("Alien", 1, null, year = 1979) + film("Zodiac", 2, null, year = 2007)
        val collections = titleCollections(library, listOf(spider))
        fun shown(filter: CatalogFilter) =
            groupCollections(CatalogClassifier.apply(catalogEntries(library), filter), collections, filter.sort).map { it.title }

        assertEquals(listOf("Alien", "Spider-Man", "Zodiac"), shown(CatalogFilter()))
        assertEquals("by its newest film", listOf("Spider-Man", "Zodiac", "Alien"), shown(CatalogFilter(sort = CatalogSort.YEAR)))
        assertEquals(listOf("Homecoming"), shown(CatalogFilter(watchState = WatchState.WATCHED)))
        assertEquals(listOf("Alien", "Spider-Man", "Zodiac"), shown(CatalogFilter(watchState = WatchState.NOT_STARTED)))
    }

    @Test
    fun homeHasTheCollectionsRightAfterTopRated() {
        val films = spiderFilms + List(6) { film("Good $it", 100 + it, null).let { card -> card.copy(movie = card.movie!!.copy(voteAverage = 8.0)) } }
        val rows = homeRows(emptyList(), films, emptyList(), collections = titleCollections(films, listOf(spider)))
        assertEquals(listOf("Top Rated", "Collections", "Films"), rows.map { it.title })
    }

    @Test
    fun aFilmPageHasItsCollectionInsteadOfAmongSimilarFilms() {
        val library = spiderFilms + film("Homecoming Queen", 5, null)
        val copy = spiderFilms[0].movie!!.copy(id = "another file")
        assertEquals(listOf("Homecoming Queen"), relatedTitles(TitleCard(movie = copy), library).map { it.title })

        val row = titleCollections(library, listOf(spider)).containing(copy)!!.rowOn(copy)
        assertEquals("Part of Spider-Man", row.title)
        assertEquals("film:Homecoming", row.currentKey)
        assertNull(titleCollections(library, listOf(spider)).containing(library.last().movie!!))
    }
}
