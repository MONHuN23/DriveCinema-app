package com.drivecinema.desktop.browse

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.TitleList
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.seriesCards
import com.drivecinema.app.core.browse.titleCollections
import com.drivecinema.app.core.browse.titleLists
import com.drivecinema.app.core.browse.titleProgress
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.metadata.MediaInfoFormat
import com.drivecinema.app.core.player.ContinueWatching
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

enum class BrowseKind(val label: String) { FILMS("Films"), SERIES("Series") }

/** Every title as a card with its watch state, and Continue Watching: what Home, Films, Series and search show. */
data class HomeContent(
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val films: List<TitleCard> = emptyList(),
    val series: List<TitleCard> = emptyList(),
    /** The Watchlist first, then the user's own. */
    val lists: List<TitleList> = titleLists(emptyList(), emptyList(), emptyList()),
    /** The film collections this library has more than one film of. */
    val collections: List<TitleCollection> = emptyList()
) {
    val titles: List<TitleCard> = films + series
    val isEmpty: Boolean get() = continueWatching.isEmpty() && titles.isEmpty()

    fun cards(kind: BrowseKind): List<TitleCard> = if (kind == BrowseKind.FILMS) films else series
}

data class MovieDetails(
    val movie: MediaItemEntity,
    val progress: PlaybackProgressEntity?,
    /** Task L.3: available copies, one info line each. */
    val sources: List<MediaSourceEntity> = emptyList()
) {
    /** "Resume from 1:02:03" when there is an unfinished position worth resuming. */
    val resumePositionMs: Long?
        get() = progress?.takeIf { !it.isCompleted && it.positionMs > 0 }?.positionMs
}

data class SeriesDetails(
    val series: SeriesEntity,
    val seasons: Map<Int, List<MediaItemEntity>>,
    /** Latest progress per episode ID, across Drive and local copies. */
    val progress: Map<String, PlaybackProgressEntity> = emptyMap(),
    /** Task L.3: per episode ID, the copy that knows most about itself (for "48 min · 1080p"). */
    val sources: Map<String, MediaSourceEntity> = emptyMap()
)

/** Read models over the shared database for the desktop screens (same queries as Android). */
class BrowseModels(private val db: DriveCinemaDatabase) {

    fun home(): Flow<HomeContent> = combine(
        ContinueWatching.flow(db),
        db.mediaDao().getAllMoviesFlow(),
        db.mediaDao().getAllSeriesFlow(),
        db.mediaDao().getEpisodeCountsFlow(),
        db.mediaSourceDao().getWatchHistoryFlow()
    ) { continueWatching, movies, series, counts, history ->
        val progress = titleProgress(history, counts)
        HomeContent(continueWatching, filmCards(movies, progress), seriesCards(series, progress))
    }.let { library ->
        combine(library, db.userListDao().listsFlow(), db.userListDao().itemsFlow(), db.mediaDao().getCollectionsFlow()) { home, lists, items, collections ->
            home.copy(lists = titleLists(lists, items, home.titles), collections = titleCollections(home.films, collections))
        }
    }

    /** What play starts on a series' card or page. */
    suspend fun nextEpisode(seriesId: String): ContinueWatchingItem? = ContinueWatching.nextEpisode(db, seriesId)

    /** Null when the film no longer exists. Progress is aggregated over all copies (Drive and local). */
    fun movie(id: String): Flow<MovieDetails?> = combine(
        flow { emit(db.mediaDao().getMediaItemById(id)) },
        db.mediaSourceDao().getLatestProgressForItemFlow(id),
        db.mediaSourceDao().getAvailableSourcesForItemFlow(id)
    ) { movie, progress, sources -> movie?.let { MovieDetails(it, progress, sortCopies(sources)) } }

    fun series(id: String): Flow<SeriesDetails?> = combine(
        db.mediaDao().getSeriesByIdFlow(id),
        db.mediaDao().getEpisodesForSeriesFlow(id),
        db.mediaSourceDao().getSeriesProgressFlow(id),
        db.mediaSourceDao().getAvailableSourcesForSeriesFlow(id)
    ) { series, episodes, progress, sources ->
        series?.let {
            SeriesDetails(
                it,
                episodes.groupBy { ep -> ep.seasonNumber ?: 1 }.toSortedMap(),
                progress.associateBy { p -> p.mediaItemId },
                sources.groupBy { s -> s.mediaItemId }.mapValues { (_, copies) -> bestKnown(copies) }
            )
        }
    }

    companion object {
        /** Copies in the order they would play: this computer, another PC, then Drive (shared with phone/TV). */
        fun sortCopies(copies: List<MediaSourceEntity>): List<MediaSourceEntity> = MediaInfoFormat.sortCopies(copies)

        /** The copy with the most known details (length or resolution), in play order on a tie. */
        fun bestKnown(copies: List<MediaSourceEntity>): MediaSourceEntity = MediaInfoFormat.bestKnown(copies)!!
    }
}
