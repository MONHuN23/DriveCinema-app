package com.drivecinema.app.core.metadata

import com.drivecinema.app.ui.player.WatchState

/** What a title is, from its TMDB genres and origin. [ALL] is the filter's "any", titles without genres included. */
enum class FormatCategory(val label: String) { ALL("All"), ANIME("Anime"), ANIMATION("Animated"), LIVE_ACTION("Live action") }

enum class CatalogSort(val label: String) { TITLE("Title"), YEAR("Year"), RATING("Rating") }

/** The watch filter's words; null = every title. */
val WatchFilterLabels: Map<WatchState?, String> = linkedMapOf(
    null to "All", WatchState.NOT_STARTED to "Unwatched", WatchState.IN_PROGRESS to "In progress", WatchState.WATCHED to "Watched"
)

/** One film or series, with what the filters and orders need. */
data class CatalogEntry<T>(
    val item: T,
    val title: String,
    val year: Int?,
    val rating: Double?,
    val genres: List<String>,
    /** [FormatCategory.ALL] while the title has no genres: it belongs to no narrower category yet. */
    val format: FormatCategory,
    val watchState: WatchState
)

/** A null [genre] or [watchState] doesn't filter. */
data class CatalogFilter(
    val format: FormatCategory = FormatCategory.ALL,
    val genre: String? = null,
    val watchState: WatchState? = null,
    val sort: CatalogSort = CatalogSort.TITLE
) {
    val isFiltered: Boolean get() = format != FormatCategory.ALL || genre != null || watchState != null

    fun cleared() = CatalogFilter(sort = sort)
}

data class GenreFacet(val genre: String, val count: Int)

/** FEAT-001: categories, genre facets, filters and orders of the catalog, as pure functions for every UI. */
object CatalogClassifier {

    private const val ANIMATION = "Animation"

    /** "Comedy, Animation" (as the sync engine stores it) → ["Comedy", "Animation"]; origin countries read the same. */
    fun parseList(text: String?): List<String> = text.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * TMDB has no anime genre: anime is animation that is Japanese (original language or a country of origin), or whose
     * folder says so ("One Piece (Anime)").
     */
    fun formatOf(title: String, genres: String?, originalLanguage: String?, originCountry: String?): FormatCategory {
        val parsed = parseList(genres)
        return when {
            parsed.isEmpty() -> FormatCategory.ALL
            ANIMATION !in parsed -> FormatCategory.LIVE_ACTION
            originalLanguage.equals("ja", ignoreCase = true) ||
                parseList(originCountry).any { it.equals("JP", ignoreCase = true) } ||
                TmdbSeriesMatcher.withoutAnimeTag(title) != null -> FormatCategory.ANIME
            else -> FormatCategory.ANIMATION
        }
    }

    /** The genres [entries] have, most frequent first, then A–Z. */
    fun genreFacets(entries: List<CatalogEntry<*>>): List<GenreFacet> =
        entries.flatMap { it.genres.distinct() }.groupingBy { it }.eachCount()
            .map { (genre, count) -> GenreFacet(genre, count) }
            .sortedWith(compareByDescending<GenreFacet> { it.count }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.genre })

    /** How many titles each watch filter would show with [filter]'s format and genre. */
    fun <T> watchCounts(entries: List<CatalogEntry<T>>, filter: CatalogFilter): Map<WatchState?, Int> {
        val shown = apply(entries, filter.copy(watchState = null))
        return WatchFilterLabels.keys.associateWith { state -> shown.count { state == null || it.watchState == state } }
    }

    /** Filters, then sorts. Year and rating: highest first, unknown last; ties by title. */
    fun <T> apply(entries: List<CatalogEntry<T>>, filter: CatalogFilter): List<CatalogEntry<T>> {
        val byTitle = compareBy<CatalogEntry<T>, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
        val comparator = when (filter.sort) {
            CatalogSort.TITLE -> byTitle
            CatalogSort.YEAR -> compareBy<CatalogEntry<T>> { it.year == null }.thenByDescending { it.year ?: 0 }.then(byTitle)
            CatalogSort.RATING ->
                compareBy<CatalogEntry<T>> { (it.rating ?: 0.0) <= 0.0 }.thenByDescending { it.rating ?: 0.0 }.then(byTitle)
        }
        return entries.filter {
            (filter.format == FormatCategory.ALL || it.format == filter.format) &&
                (filter.genre == null || filter.genre in it.genres) &&
                (filter.watchState == null || it.watchState == filter.watchState)
        }.sortedWith(comparator)
    }
}
