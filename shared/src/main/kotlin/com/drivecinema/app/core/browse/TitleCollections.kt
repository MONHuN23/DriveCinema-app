package com.drivecinema.app.core.browse

import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.TmdbCollectionEntity
import com.drivecinema.app.core.metadata.CatalogClassifier
import com.drivecinema.app.core.metadata.CatalogEntry
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.core.metadata.CatalogSort
import com.drivecinema.app.core.metadata.FormatCategory
import com.drivecinema.app.ui.player.WatchState

/** A film collection with the films of it that this library has, in release order. */
data class TitleCollection(val info: TmdbCollectionEntity, val films: List<TitleCard>) {
    val watchedCount: Int get() = films.count { it.progress.state == WatchState.WATCHED }

    /** What "Play next" plays: the first film not watched to the end; null when all are. */
    val next: TitleCard? get() = films.firstOrNull { it.progress.state != WatchState.WATCHED }

    /** What the play button plays: [next], or the first film again. */
    val toPlay: TitleCard get() = next ?: films.first()

    /** "Spider-Man": TMDB ends every English name with "Collection". */
    val name: String get() = info.name.removeSuffix(" Collection")

    /** "4 films · 2 watched". */
    val countText: String
        get() = when (watchedCount) {
            0 -> "${films.size} films"
            films.size -> "${films.size} films · all watched"
            else -> "${films.size} films · $watchedCount watched"
        }

    /** "4 films · 2017 – 2026 · 2 of 4 watched". */
    val facts: String
        get() {
            val years = films.mapNotNull { it.year }
            val span = years.minOrNull()?.let { first -> years.max().let { if (it == first) "$first" else "$first – $it" } }
            val watched = if (next == null) "All watched" else "$watchedCount of ${films.size} watched"
            return listOfNotNull("${films.size} films", span, watched).joinToString(" · ")
        }

    val playLabel: String
        get() = when {
            next == null -> "Watch again"
            next?.progress?.state == WatchState.IN_PROGRESS -> "Resume"
            watchedCount == 0 -> "Play"
            else -> "Play next"
        } + ": ${toPlay.title}"

    /** The stack that stands for these films in a grid or a row. */
    val card: TitleCard
        get() = TitleCard(
            collection = this,
            progress = TitleProgress(
                when {
                    next == null -> WatchState.WATCHED
                    films.any { it.progress.state != WatchState.NOT_STARTED } -> WatchState.IN_PROGRESS
                    else -> WatchState.NOT_STARTED
                }
            )
        )

    /** "Part of Spider-Man" on [movie]'s page. The page may show another file of the film than the one here. */
    fun rowOn(movie: MediaItemEntity) = TitleRow(
        COLLECTION_ROW, "Part of $name", films, isShelf = true, currentKey = films.firstOrNull { it.movie?.tmdbId == movie.tmdbId }?.key
    )
}

/** The row with the rest of its collection on a film's page. */
const val COLLECTION_ROW = "part"

/** One film of a collection isn't a collection. */
const val MIN_COLLECTION_FILMS = 2

/**
 * FEAT-017: TMDB's collections with at least [MIN_COLLECTION_FILMS] different films here, by name. Only TMDB decides
 * what belongs together, never similar titles (Boss, 2026-12-23), so a film TMDB doesn't know is in no collection.
 */
fun titleCollections(films: List<TitleCard>, collections: List<TmdbCollectionEntity>): List<TitleCollection> {
    val byCollection = films.filter { it.movie?.collectionId != null }.groupBy { it.movie!!.collectionId }
    return collections.mapNotNull { info ->
        val owned = byCollection[info.collectionId].orEmpty()
            // Two files of one film that were never merged count once; the one further watched stands for it.
            .sortedByDescending { it.progress.state.ordinal }
            .distinctBy { it.movie!!.tmdbId }
            .sortedWith(compareBy({ it.movie!!.releaseDate ?: it.year?.toString() ?: "9999" }, { it.title }))
        TitleCollection(info, owned).takeIf { owned.size >= MIN_COLLECTION_FILMS }
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.info.name })
}

/** The collection [movie] is part of, when this library has more of it. */
fun List<TitleCollection>.containing(movie: MediaItemEntity): TitleCollection? = find { it.info.collectionId == movie.collectionId }

/**
 * The Films grid with collections as stacks. [shown]: the films the filters let through. A stack needs
 * [MIN_COLLECTION_FILMS] of them; a single one stays itself, so a filter never hides the film it found. By year or
 * rating a stack goes where its best film in [shown] would.
 */
fun groupCollections(shown: List<CatalogEntry<TitleCard>>, collections: List<TitleCollection>, sort: CatalogSort): List<TitleCard> {
    val found = shown.filter { it.item.movie?.collectionId != null }.groupBy { it.item.movie!!.collectionId }
        .filterValues { films -> films.distinctBy { it.item.movie!!.tmdbId }.size >= MIN_COLLECTION_FILMS }
    val stacks = collections.mapNotNull { collection ->
        val films = found[collection.info.collectionId] ?: return@mapNotNull null
        val card = collection.card
        CatalogEntry(
            card, card.title, films.mapNotNull { it.year }.maxOrNull(), films.mapNotNull { it.rating }.maxOrNull(),
            emptyList(), FormatCategory.ALL, card.progress.state
        )
    }
    val stacked = stacks.map { it.item.collection!!.info.collectionId }.toSet()
    return CatalogClassifier.apply(shown.filterNot { it.item.movie?.collectionId in stacked } + stacks, CatalogFilter(sort = sort)).map { it.item }
}
