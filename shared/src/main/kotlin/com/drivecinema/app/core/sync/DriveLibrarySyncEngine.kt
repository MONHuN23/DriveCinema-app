package com.drivecinema.app.core.sync

import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.logging.Perf
import com.drivecinema.app.core.database.dao.MediaDao
import com.drivecinema.app.core.database.dao.SyncMetadataDao
import com.drivecinema.app.core.database.dao.TitleWithoutDetails
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.SyncMetadataEntity
import com.drivecinema.app.core.browse.MIN_COLLECTION_FILMS
import com.drivecinema.app.core.lists.UserLists
import com.drivecinema.app.core.metadata.TmdbClient
import com.drivecinema.app.core.metadata.TmdbEpisodeSource
import com.drivecinema.app.core.metadata.TmdbHttpException
import com.drivecinema.app.core.player.LocalIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class DriveLibrarySyncEngine(
    private val crawler: FolderQueueCrawler,
    private val mediaDao: MediaDao,
    private val syncMetadataDao: SyncMetadataDao,
    private val tmdbClient: TmdbClient? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val userLists: UserLists? = null
) {
    // Serialises catalog writes so a stale crawl can never interleave with a library switch.
    private val catalogWriteMutex = Mutex()
    private val enrichMutex = Mutex()

    companion object {
        private const val TAG = "DriveLibrarySyncEngine"

        /**
         * Why a crawl failed, for the log: the exception type and its message (e.g. "IOException: Failed to query
         * folder … code 503"). A JSON error's message can quote Drive's answer, file names included, so it is left out.
         */
        internal fun describeFailure(e: Exception): String = when (e) {
            is org.json.JSONException -> "JSONException (unreadable answer from Drive)"
            else -> "${e.javaClass.simpleName}: ${e.message.orEmpty().take(200)}"
        }

        /** `sync_metadata` rows `TMDB_NO_MATCH|<title key>`, timestamp = when TMDB answered "no match" (Task N.2). */
        const val TMDB_NO_MATCH_PREFIX = "TMDB_NO_MATCH|"

        /** A "no match" is asked again after a week: TMDB may have added the title by then. */
        const val TMDB_NO_MATCH_RETRY_MS = 7L * 24 * 60 * 60 * 1000

        /**
         * `sync_metadata` rows `TMDB_NO_LANGUAGE|series|<id>|<tmdbId>`: TMDB has no original language for that match,
         * so the backfill doesn't ask again (FEAT-001). Films have `detailsTmdbId` for this.
         */
        const val TMDB_NO_LANGUAGE_PREFIX = "TMDB_NO_LANGUAGE|"

        /** Titles the details backfill asks for in one pass, one request each; a larger library continues on the next pass. */
        const val DETAILS_BACKFILL_LIMIT = 100

        /** `sync_metadata` row whose token is the [SERIES_MATCHING_VERSION] the stored series matches were made with. */
        const val SERIES_MATCHING_KEY = "TMDB_SERIES_MATCHING"

        /**
         * Raise it when the way series are matched changes: the next crawl matches every series again, from its file
         * names, and forgets the series "no match" answers (F-48: the desktop kept an older build's "no match" for
         * "One Piece Anime" for a week after F-43, and a series matched by older rules keeps them until it's renamed).
         * 2: F-43 (anime, arcs, running numbers) and F-48 (bare TMDB entries).
         * 3: BUG-025 (a "Season 02" folder of a show TMDB keeps in one season).
         */
        const val SERIES_MATCHING_VERSION = "3"
    }

    /**
     * Full crawl of the configured library. After a fully successful crawl the visible catalog is
     * atomically replaced by exactly the crawled items (others are soft-deleted, never removed), so a
     * catalog left mixed by an interrupted library switch self-heals on the next launch. A failed crawl
     * changes nothing, and an empty crawl result never hides the existing catalog (it may be transient).
     */
    suspend fun executeInitialCrawl(
        filmsFolderId: String? = null,
        seriesFolderId: String? = null,
        accessToken: String,
        rootFolderId: String? = null
    ): Result<Unit> {
        return try {
            val library = Perf.measure("sync.crawl") { span ->
                crawler.crawl(filmsFolderId, seriesFolderId, accessToken, rootFolderId).also {
                    span.put("requests", it.driveRequests).put("movies", it.movies.size)
                        .put("series", it.series.size).put("episodes", it.episodes.size)
                }
            }
            Perf.measure("sync.dbWrite") {
                catalogWriteMutex.withLock {
                    // A cancelled (superseded) crawl must not write its now-stale results.
                    currentCoroutineContext().ensureActive()
                    if (library.movies.isEmpty() && library.episodes.isEmpty()) {
                        mediaDao.upsertCrawledSeries(library.series)
                    } else {
                        val rematchAll = tmdbClient != null &&
                            syncMetadataDao.getMetadata(SERIES_MATCHING_KEY)?.syncToken != SERIES_MATCHING_VERSION
                        mediaDao.replaceVisibleLibrary(
                            library.movies, library.series, library.episodes, libraryRootId = rootFolderId,
                            fileInfo = library.fileInfo, rematchAllSeries = rematchAll
                        )
                        if (rematchAll) {
                            syncMetadataDao.deleteWithPrefixUpTo("${TMDB_NO_MATCH_PREFIX}series|", Long.MAX_VALUE)
                            syncMetadataDao.setMetadata(
                                SyncMetadataEntity(SERIES_MATCHING_KEY, syncToken = SERIES_MATCHING_VERSION, lastSyncTimestamp = clock())
                            )
                        }
                    }
                }
            }

            // Enrich all unenriched catalog items with TMDB metadata
            enrichExistingCatalog()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The callers only show "not refreshed": without this line a failed startup crawl left no trace (N.2 device check).
            AppLog.w(TAG, "Library crawl failed, catalog left unchanged: ${describeFailure(e)}")
            Result.failure(e)
        }
    }

    /**
     * Re-indexes the catalog from a newly selected library folder. The crawl runs first; only if it
     * fully succeeds are the visible catalog items atomically replaced (old items are soft-deleted,
     * never removed) and [onCommitted] invoked in the same non-cancellable critical section, so the
     * catalog and the persisted folder selection cannot diverge. Any failure leaves the catalog untouched.
     *
     * @return the number of playable items (movies + episodes) in the new library.
     */
    suspend fun switchLibrary(
        filmsFolderId: String?,
        seriesFolderId: String?,
        accessToken: String,
        rootFolderId: String,
        onCommitted: () -> Unit = {}
    ): Result<Int> {
        return try {
            val library = crawler.crawl(filmsFolderId, seriesFolderId, accessToken, rootFolderId)
            catalogWriteMutex.withLock {
                currentCoroutineContext().ensureActive()
                withContext(NonCancellable) {
                    mediaDao.replaceVisibleLibrary(library.movies, library.series, library.episodes, libraryRootId = rootFolderId, fileInfo = library.fileInfo)
                    onCommitted()
                }
            }
            Result.success(library.movies.size + library.episodes.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Titles TMDB answered with "no match" keep `tmdbId = NULL`, so without a memory every enrichment pass (app
     * start, crawl, refresh) would search them again. The answer is kept in `sync_metadata` (key: id + title + year),
     * so it survives app restarts (Task N.2, F-40), and expires after [TMDB_NO_MATCH_RETRY_MS]. A TMDB error is not
     * remembered and is retried; a renamed title has a new key and is searched again.
     */
    private suspend fun rememberNoMatch(key: String) {
        syncMetadataDao.setMetadata(SyncMetadataEntity(TMDB_NO_MATCH_PREFIX + key, syncToken = null, lastSyncTimestamp = clock()))
    }

    /**
     * Asks TMDB for the details of matched titles that don't have them yet (FEAT-001, FEAT-017), one request each.
     * An error is not an answer: the title is asked again on the next pass.
     */
    private suspend fun backfillDetails(tmdb: TmdbClient, movies: List<TitleWithoutDetails>, series: List<TitleWithoutDetails>): Int {
        if (movies.isEmpty() && series.isEmpty()) return 0
        val noLanguage = syncMetadataDao.getKeysWithPrefix(TMDB_NO_LANGUAGE_PREFIX).toSet()
        fun noLanguageKey(title: TitleWithoutDetails) = "${TMDB_NO_LANGUAGE_PREFIX}series|${title.id}|${title.tmdbId}"
        val asked = movies.map { it to true } + series.filter { noLanguageKey(it) !in noLanguage }.map { it to false }
        var filled = 0
        for ((title, isMovie) in asked.take(DETAILS_BACKFILL_LIMIT)) {
            val answer = if (isMovie) tmdb.getMovieDetails(title.tmdbId) else tmdb.getTvDetails(title.tmdbId)
            if (endsPass(answer)) break
            val meta = answer.getOrNull() ?: continue
            val countries = meta.originCountries.joinToString(",").ifEmpty { null }
            if (isMovie) {
                // The collection first: a film never points to one that isn't stored.
                meta.collection?.let { mediaDao.saveCollection(it.id, it.name, it.posterPath, it.backdropPath) }
                mediaDao.setMovieDetails(
                    title.id, title.tmdbId, meta.originalLanguage, countries, meta.runtimeSeconds, meta.releaseDate, meta.collection?.id
                )
            } else {
                mediaDao.setSeriesOrigin(title.id, title.tmdbId, meta.originalLanguage, countries)
                if (meta.originalLanguage == null) {
                    syncMetadataDao.setMetadata(SyncMetadataEntity(noLanguageKey(title), syncToken = null, lastSyncTimestamp = clock()))
                    continue
                }
            }
            filled++
        }
        return filled
    }

    /** The description of each collection the library shows, asked once. */
    private suspend fun fillCollectionOverviews(tmdb: TmdbClient) {
        for (id in mediaDao.getCollectionsWithoutOverview(MIN_COLLECTION_FILMS).take(DETAILS_BACKFILL_LIMIT)) {
            val answer = tmdb.getCollectionOverview(id)
            if (endsPass(answer)) break
            if (answer.isSuccess) mediaDao.setCollectionOverview(id, answer.getOrNull(), clock())
        }
    }

    /** Unreachable, a refused key or too many requests: the other titles would fail too. */
    private fun endsPass(answer: Result<*>): Boolean = when (val error = answer.exceptionOrNull()) {
        is TmdbHttpException -> error.code == 401 || error.code == 429
        else -> error is IOException
    }

    /** The "no match" key of a series' [episodes] TMDB says nothing about; another episode makes it another key. */
    private fun undescribedKey(seriesId: String, episodes: List<MediaItemEntity>) =
        "episodes|$seriesId|" + episodes.map { "${it.id}|${it.seasonNumber}|${it.episodeNumber}" }.sorted().hashCode()

    /** Notes whether a request failed, which the episode matcher takes for "nothing there"; a 404 is an answer. */
    private class WatchedSource(private val tmdb: TmdbEpisodeSource) : TmdbEpisodeSource {
        var failed = false
            private set

        private fun <T> Result<T>.watched() = onFailure { if ((it as? TmdbHttpException)?.code != 404) failed = true }
        override suspend fun seasons(tvId: Int) = tmdb.seasons(tvId).watched()
        override suspend fun episodes(tvId: Int, season: Int, language: String?) = tmdb.episodes(tvId, season, language).watched()
        override suspend fun tvdbOrder(tvId: Int, wanted: Set<Int>) = tmdb.tvdbOrder(tvId, wanted).watched()
    }

    /**
     * Does nothing without a TMDB key: the client's empty answers would be remembered as "no match" (BUG-011). One pass
     * at a time: the library, the local folders and the paired PCs each ask for one, often together (BUG-035).
     */
    suspend fun enrichExistingCatalog(): Result<Int> = enrichMutex.withLock { enrichCatalog() }

    private suspend fun enrichCatalog(): Result<Int> {
        val tmdb = tmdbClient?.takeIf { it.hasApiKey() } ?: return Result.success(0)
        val span = Perf.begin("sync.tmdb")
        val requestsAtStart = tmdb.requestCount
        var searched = 0
        var enrichedCount = 0
        var originsFilled = 0
        return try {
            syncMetadataDao.deleteWithPrefixUpTo(TMDB_NO_MATCH_PREFIX, clock() - TMDB_NO_MATCH_RETRY_MS)
            val tmdbNoMatch = syncMetadataDao.getKeysWithPrefix(TMDB_NO_MATCH_PREFIX)
                .mapTo(HashSet()) { it.removePrefix(TMDB_NO_MATCH_PREFIX) }
            span.put("knownNoMatch", tmdbNoMatch.size)

            // Read before new series are matched: those get their origin from the search itself.
            val seriesWithoutLanguage = mediaDao.getSeriesWithoutLanguage()

            // 1. Enrich unenriched movies
            val unenrichedMovies = mediaDao.getUnenrichedMovies()
            for (movie in unenrichedMovies) {
                val noMatchKey = "movie|${movie.id}|${movie.title}|${movie.year}"
                if (noMatchKey in tmdbNoMatch) continue
                try {
                    searched++
                    val searchRes = tmdb.searchMovie(movie.title, movie.year)
                    val meta = searchRes.getOrNull()
                    if (searchRes.isSuccess && meta == null) rememberNoMatch(noMatchKey)
                    if (meta != null) {
                        val enrichedMovie = movie.copy(
                            tmdbId = meta.tmdbId,
                            // A year from the filename wins so the next crawl can tell an unchanged file from a renamed one.
                            year = movie.year ?: meta.year,
                            posterPath = meta.posterPath,
                            backdropPath = meta.backdropPath,
                            overview = meta.overview,
                            genres = meta.genres.joinToString(", ").ifEmpty { null },
                            voteAverage = meta.voteAverage,
                            voteCount = meta.voteCount,
                            originalLanguage = meta.originalLanguage,
                            originCountry = meta.originCountries.joinToString(",").ifEmpty { null }
                        )
                        mediaDao.insertMediaItem(enrichedMovie)
                        enrichedCount++
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.e("DriveLibrarySyncEngine", "Failed to enrich movie '${movie.title}'", e)
                }
            }

            // 2. Enrich unenriched series and their episodes
            // A matched series is asked again for the local episodes it got since; what it has stays until the answer (BUG-032).
            val withNewEpisodes = mediaDao.getUndescribedLocalEpisodes().groupBy { it.seriesId!! }
                .filter { (id, episodes) -> undescribedKey(id, episodes) !in tmdbNoMatch }.keys
                .chunked(500).flatMap { mediaDao.getSeriesByIds(it) }.filter { it.tmdbId != null }
            for (series in mediaDao.getUnenrichedSeries() + withNewEpisodes) {
                val noMatchKey = "series|${series.id}|${series.title}"
                if (noMatchKey in tmdbNoMatch) continue
                try {
                    searched++
                    // "One Piece (Anime)": search "One Piece" among animated shows; the full title if that finds nothing.
                    val searchRes = com.drivecinema.app.core.metadata.SeriesFolderSearch.find(tmdb, series.title, series.year)
                    val found = searchRes.getOrNull()
                    if (searchRes.isSuccess && found == null) rememberNoMatch(noMatchKey)
                    if (found != null) {
                        val meta = found.show
                        val searchTitle = found.searchTitle
                        val seriesEpisodes = mediaDao.getEpisodesForSeries(series.id)
                        val numbered = seriesEpisodes.mapNotNull { ep ->
                            val season = ep.seasonNumber ?: return@mapNotNull null
                            val number = ep.episodeNumber ?: return@mapNotNull null
                            season to number
                        }
                        val source = WatchedSource(tmdb)
                        val match = com.drivecinema.app.core.metadata.SeriesEpisodeMatcher(source).match(meta.tmdbId, meta.title, searchTitle, numbered)

                        val enrichedSeries = series.copy(
                            tmdbId = meta.tmdbId,
                            year = series.year ?: meta.year,
                            posterPath = match.arc?.posterPath ?: meta.posterPath,
                            backdropPath = meta.backdropPath,
                            overview = match.arc?.overview ?: meta.overview,
                            genres = meta.genres.joinToString(", ").ifEmpty { null },
                            voteAverage = meta.voteAverage,
                            voteCount = meta.voteCount,
                            originalLanguage = meta.originalLanguage,
                            originCountry = meta.originCountries.joinToString(",").ifEmpty { null }
                        )
                        mediaDao.insertSingleSeries(enrichedSeries)
                        enrichedCount++

                        val undescribed = mutableListOf<MediaItemEntity>()
                        for (ep in seriesEpisodes) {
                            val tmdbEp = match.episodes[(ep.seasonNumber ?: continue) to (ep.episodeNumber ?: continue)]
                            val isDescribed = (tmdbEp?.overview ?: ep.overview) != null || (tmdbEp?.stillPath ?: ep.backdropPath) != null
                            if (!isDescribed && ep.id.startsWith(LocalIds.PREFIX)) undescribed += ep
                            if (tmdbEp == null) continue
                            val enrichedEp = ep.copy(
                                title = tmdbEp.name.ifEmpty { ep.title },
                                overview = tmdbEp.overview ?: ep.overview,
                                backdropPath = tmdbEp.stillPath ?: ep.backdropPath,
                                voteAverage = tmdbEp.voteAverage ?: ep.voteAverage,
                                runtimeSeconds = tmdbEp.runtimeSeconds ?: ep.runtimeSeconds
                            )
                            mediaDao.insertMediaItem(enrichedEp)
                        }
                        if (undescribed.isNotEmpty() && !source.failed) rememberNoMatch(undescribedKey(series.id, undescribed))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.e("DriveLibrarySyncEngine", "Failed to enrich series '${series.title}'", e)
                }
            }

            // 3. What the search doesn't say: a film's collection, runtime and countries; the origin of older series
            originsFilled = backfillDetails(tmdb, mediaDao.getMoviesWithoutDetails(), seriesWithoutLanguage)
            fillCollectionOverviews(tmdb)
            userLists?.addTmdbKeys(mediaDao)

            Result.success(enrichedCount)
        } catch (e: CancellationException) {
            span.put("aborted", true)
            throw e
        } catch (e: Exception) {
            span.put("aborted", true)
            Result.failure(e)
        } finally {
            if (originsFilled > 0) span.put("originsFilled", originsFilled)
            span.put("requests", tmdb.requestCount - requestsAtStart).put("searched", searched).put("enriched", enrichedCount)
            span.end()
        }
    }
}
