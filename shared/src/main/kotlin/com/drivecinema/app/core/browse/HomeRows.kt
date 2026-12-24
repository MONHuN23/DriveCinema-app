package com.drivecinema.app.core.browse

import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.metadata.CatalogClassifier
import com.drivecinema.app.core.metadata.CatalogEntry
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.core.metadata.CatalogSort
import com.drivecinema.app.core.metadata.FormatCategory
import com.drivecinema.app.ui.player.WatchState
import kotlin.random.Random

/** One of Home's rows. [isWide]: 16:9 cards with a progress bar. [showsRating]: each poster has its rating on it. */
data class TitleRow(
    val id: String,
    val title: String,
    val cards: List<TitleCard>,
    val isWide: Boolean = false,
    val showsRating: Boolean = false,
    val isShelf: Boolean = false,
    /** The card that is the page the row is on: marked, and it opens nothing. */
    val currentKey: String? = null
) {
    /** A title can be on several shelves, and in Films or Series too, so a shelf's keys name the shelf. */
    fun keyOf(card: TitleCard): String = if (isShelf) TitleKeys.onShelf(id, card.key) else card.key

    companion object {
        const val CONTINUE = "continue"
        const val WATCHLIST = "watchlist"
        const val FILMS = "films"
        const val SERIES = "series"
        const val COLLECTIONS = "collections"
    }
}

/** Home's rows, top to bottom, without the empty ones: Continue Watching, the [watchlist], the curated shelves with the [collections] after Top Rated, Films, Series. */
fun homeRows(
    continueWatching: List<ContinueWatchingItem>,
    films: List<TitleCard>,
    series: List<TitleCard>,
    watchlist: List<TitleCard> = emptyList(),
    collections: List<TitleCollection> = emptyList()
): List<TitleRow> {
    val (topRated, shelves) = homeShelves(films, series).partition { it.id == TOP_RATED }
    return listOf(TitleRow(TitleRow.CONTINUE, "Continue Watching", resumeCards(continueWatching, films, series), isWide = true))
        .plus(TitleRow(TitleRow.WATCHLIST, "Watchlist", watchlist, isShelf = true))
        .plus(topRated)
        .plus(TitleRow(TitleRow.COLLECTIONS, "Collections", collections.map { it.card }, isShelf = true))
        .plus(shelves)
        .plus(TitleRow(TitleRow.FILMS, "Films", films))
        .plus(TitleRow(TitleRow.SERIES, "Series", series))
        .filter { it.cards.isNotEmpty() }
}

/** Continue Watching's cards, each with the film or series it belongs to. */
fun resumeCards(continueWatching: List<ContinueWatchingItem>, films: List<TitleCard>, series: List<TitleCard>): List<TitleCard> {
    val filmsById = films.associateBy { it.movie!!.id }
    val seriesById = series.associateBy { it.series!!.id }
    return continueWatching.map {
        val title = if (it.type == MediaType.EPISODE) seriesById[it.seriesId] else filmsById[it.id]
        (title ?: TitleCard()).copy(resume = it)
    }
}

/** From how many titles a curated shelf is worth a row; smaller libraries keep Home's three rows. */
object ShelfRules {
    const val MinAnime = 3
    const val MinAnimatedFilms = 4
    const val MinTopRated = 5
    const val TopRating = 7.5
    const val GenreShelves = 2
    const val MinLibraryForGenres = 20
    const val MinInGenre = 4
}

/** FEAT-003: the rows between Continue Watching and Films: Top Rated, Anime, Animated Films and the two most frequent genres. */
fun homeShelves(films: List<TitleCard>, series: List<TitleCard>): List<TitleRow> {
    val filmEntries = catalogEntries(films)
    val all = filmEntries + catalogEntries(series)
    fun shelf(id: String, title: String, entries: List<CatalogEntry<TitleCard>>, filter: CatalogFilter, atLeast: Int): TitleRow? =
        CatalogClassifier.apply(entries, filter).takeIf { it.size >= atLeast }?.let { found -> TitleRow(id, title, found.map { it.item }, showsRating = id == TOP_RATED, isShelf = true) }

    val genres = if (all.size < ShelfRules.MinLibraryForGenres) {
        emptyList()
    } else {
        // Animation has its own shelves.
        CatalogClassifier.genreFacets(all).map { it.genre }.filter { it != "Animation" }.take(ShelfRules.GenreShelves)
    }
    return listOfNotNull(
        shelf(
            TOP_RATED, "Top Rated", all.filter { (it.rating ?: 0.0) >= ShelfRules.TopRating },
            CatalogFilter(sort = CatalogSort.RATING), ShelfRules.MinTopRated
        ),
        shelf("anime", "Anime", all, CatalogFilter(FormatCategory.ANIME), ShelfRules.MinAnime),
        shelf("animated", "Animated Films", filmEntries, CatalogFilter(FormatCategory.ANIMATION), ShelfRules.MinAnimatedFilms)
    ) + genres.mapNotNull { shelf("genre-$it", it, all, CatalogFilter(genre = it), ShelfRules.MinInGenre) }
}

private const val TOP_RATED = "top"

/** What nobody has started, best rated first: search's "Not started yet" row. */
fun notStarted(cards: List<TitleCard>): List<TitleCard> =
    cards.filter { it.progress.state == WatchState.NOT_STARTED }.sortedByDescending { it.voteAverage ?: 0.0 }.take(ROW_LIMIT)

/**
 * "Tonight's pick" and what "Another pick" goes through: the best rated titles nobody has started, that have a picture
 * and a description, in an order that stays the same for the whole [day] (days since 1970).
 */
fun homePicks(cards: List<TitleCard>, day: Long): List<TitleCard> =
    cards.filter { it.progress.state == WatchState.NOT_STARTED && !it.backdropPath.isNullOrBlank() && !it.overview.isNullOrBlank() }
        .sortedWith(compareByDescending<TitleCard> { it.voteAverage ?: 0.0 }.thenBy { it.key })
        .take(ROW_LIMIT)
        .shuffled(Random(day))

/** How many posters a row gets before "See all" takes over. */
const val ROW_LIMIT = 20
