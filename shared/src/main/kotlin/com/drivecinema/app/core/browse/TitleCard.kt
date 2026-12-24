package com.drivecinema.app.core.browse

import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.dao.SeriesEpisodeCount
import com.drivecinema.app.core.database.dao.WatchHistoryRow
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.metadata.CatalogClassifier
import com.drivecinema.app.core.metadata.CatalogEntry
import com.drivecinema.app.core.player.ContinueWatching
import com.drivecinema.app.ui.player.PlaybackTimeUtils
import com.drivecinema.app.ui.player.WatchState
import java.util.Locale

/** The cards' keys, for lists, the return focus and the open card. A film's and a series' ID may be the same. */
object TitleKeys {
    fun continueWatching(id: String) = "cw:$id"
    fun film(id: String) = "film:$id"
    fun series(id: String) = "series:$id"
    fun collection(id: Int) = "collection:$id"

    /** [cardKey] (a film's or a series') on the curated shelf [shelfId]: "shelf:anime:film:7". */
    fun onShelf(shelfId: String, cardKey: String) = "shelf:$shelfId:$cardKey"
}

/** How far a title was watched. [note]: "48 min left" for a film, "3 of 10 watched" for a series; null when not started. */
data class TitleProgress(val state: WatchState = WatchState.NOT_STARTED, val fraction: Float = 0f, val note: String? = null) {
    companion object {
        /** A film's or an episode's. */
        fun of(positionMs: Long, durationMs: Long, isCompleted: Boolean) = TitleProgress(
            WatchState.of(positionMs, isCompleted),
            if (isCompleted) 0f else PlaybackTimeUtils.calculateProgress(positionMs, durationMs),
            WatchState.label(positionMs, durationMs, isCompleted)
        )
    }
}

/** A film ([movie]), a series ([series]), something started ([resume]) with the film or series it belongs to, or a stack of films ([collection]). */
data class TitleCard(
    val movie: MediaItemEntity? = null,
    val series: SeriesEntity? = null,
    val resume: ContinueWatchingItem? = null,
    val progress: TitleProgress = TitleProgress(),
    val collection: TitleCollection? = null
) {
    val key: String
        get() = when {
            resume != null -> TitleKeys.continueWatching(resume.id)
            collection != null -> TitleKeys.collection(collection.info.collectionId)
            movie != null -> TitleKeys.film(movie.id)
            else -> TitleKeys.series(series!!.id)
        }
    val isSeries: Boolean get() = series != null || resume?.seriesId != null
    val title: String get() = resume?.title ?: collection?.name ?: movie?.title ?: series!!.title
    val posterPath: String?
        get() = when {
            resume != null -> resume.posterPath
            collection != null -> collection.films.first().posterPath
            movie != null -> movie.posterPath
            else -> series!!.posterPath
        }
    val backdropPath: String?
        get() = when {
            resume != null -> resume.backdropPath
            collection != null -> collection.info.backdropPath ?: collection.films.firstNotNullOfOrNull { it.backdropPath }
            movie != null -> movie.backdropPath
            else -> series!!.backdropPath
        }
    val overview: String? get() = collection?.info?.overview ?: movie?.overview ?: series?.overview
    val year: Int? get() = movie?.year ?: series?.year
    val voteAverage: Double? get() = if (movie != null) movie.voteAverage else series?.voteAverage
    val rating: String? get() = ratingText(voteAverage)
    val genres: List<String> get() = CatalogClassifier.parseList(movie?.genres ?: series?.genres)

    /** "2019 · 1h 52m · Crime" for a film, "2026 · Animation" for a series, "4 films · 2 watched" for a collection. */
    val facts: String
        get() = collection?.countText ?: listOfNotNull(yearAndLength.ifEmpty { null }, genres.firstOrNull()).joinToString(" · ")

    /** "2021 · 2h 28m". */
    val yearAndLength: String get() = listOfNotNull(year?.toString(), runtimeText(movie?.runtimeSeconds)).joinToString(" · ")

    /** What says how far it was watched: "S1E2 · 9 min left", "3 of 10 watched", "Watched"; null when not started. */
    val note: String? get() = if (resume != null) ContinueWatching.subtitle(resume) else progress.note

    /** The line under a poster: "2022 · 48 min left", "2026 · 3 of 10 watched"; a started card's own note. */
    val caption: String?
        get() = if (resume != null) note else collection?.countText ?: listOfNotNull(year?.toString(), progress.note.takeIf { progress.state == WatchState.IN_PROGRESS }).joinToString(" · ").ifEmpty { null }

    /** For the progress bar: 0 when not started, finished, or its length is unknown. */
    val watchedFraction: Float
        get() = if (resume != null) PlaybackTimeUtils.calculateProgress(resume.positionMs, resume.durationMs) else progress.fraction

    /** Home's hero, for something started: "S1E2 · Into the Storm · 9 min left", "2022 · 1h 44m · 48 min left". */
    val resumeFacts: String
        get() {
            val item = resume ?: return facts
            val left = WatchState.label(item.positionMs, item.durationMs, isCompleted = false)
            val parts = if (item.episodeCode != null) {
                listOf(if (item.isUpNext) "Up next" else null, item.episodeCode, item.episodeTitle, left)
            } else {
                listOf(year?.toString(), runtimeText(movie?.runtimeSeconds), left)
            }
            return parts.filterNotNull().joinToString(" · ")
        }

    /** The play button's words. [next]: the episode a series goes on with, once it is known. */
    fun playLabel(next: ContinueWatchingItem? = resume): String {
        val code = next?.episodeCode
        return when {
            code != null -> if (next.isUpNext) "Play $code" else "Resume $code"
            next != null || progress.state == WatchState.IN_PROGRESS -> "Resume"
            progress.state == WatchState.WATCHED && !isSeries -> "Watch again"
            else -> "Play"
        }
    }
}

/** "7.9", or null when the title has no rating. */
fun ratingText(voteAverage: Double?): String? =
    voteAverage?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }

/** "1h 44m", "48m", or null when unknown. */
fun runtimeText(runtimeSeconds: Int?): String? {
    val minutes = (runtimeSeconds ?: return null) / 60
    if (minutes <= 0) return null
    return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
}

/**
 * Each started title's progress by its card key, from the watch-history query. A series is watched when every playable
 * episode is, and in progress when any episode was started or finished.
 */
fun titleProgress(history: List<WatchHistoryRow>, episodeCounts: List<SeriesEpisodeCount>): Map<String, TitleProgress> {
    val films = history.filter { it.type == MediaType.MOVIE }.associate {
        TitleKeys.film(it.id) to TitleProgress.of(it.positionMs, it.durationMs, it.isCompleted)
    }
    val totals = episodeCounts.associate { it.seriesId to it.episodeCount }
    val series = history.filter { it.type == MediaType.EPISODE && it.seriesId != null }.groupBy { it.seriesId!! }.map { (id, rows) ->
        val total = totals[id] ?: 0
        val watched = rows.count { it.isCompleted }.coerceAtMost(total)
        TitleKeys.series(id) to when {
            total > 0 && watched == total -> TitleProgress(WatchState.WATCHED, note = "Watched")
            watched > 0 -> TitleProgress(WatchState.IN_PROGRESS, watched.toFloat() / total, "$watched of $total watched")
            rows.any { it.isCompleted || it.positionMs > 0 } -> TitleProgress(WatchState.IN_PROGRESS, note = "Started")
            else -> TitleProgress()
        }
    }
    return films + series
}

fun filmCards(movies: List<MediaItemEntity>, progress: Map<String, TitleProgress> = emptyMap()): List<TitleCard> =
    movies.map { TitleCard(movie = it, progress = progress[TitleKeys.film(it.id)] ?: TitleProgress()) }

fun seriesCards(series: List<SeriesEntity>, progress: Map<String, TitleProgress> = emptyMap()): List<TitleCard> =
    series.map { TitleCard(series = it, progress = progress[TitleKeys.series(it.id)] ?: TitleProgress()) }

/** [cards] (films and series) with what [CatalogClassifier]'s filters and orders need. */
fun catalogEntries(cards: List<TitleCard>): List<CatalogEntry<TitleCard>> = cards.map {
    CatalogEntry(
        it, it.title, it.year, it.voteAverage, it.genres,
        CatalogClassifier.formatOf(
            it.title, it.movie?.genres ?: it.series?.genres, it.movie?.originalLanguage ?: it.series?.originalLanguage,
            it.movie?.originCountry ?: it.series?.originCountry
        ),
        it.progress.state
    )
}
