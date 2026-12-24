package com.drivecinema.app.core.skipintro

import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.metadata.TmdbClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One episode copy to look up: [fileLengthMs] is the length of the file being played. [wantsOutro] when there is a next
 * episode to offer; without it IntroDB is never asked for the credits' sake.
 */
data class SkipIntroRequest(
    val tmdbShowId: Int,
    val season: Int,
    val episode: Int,
    val fileLengthMs: Long,
    val wantsOutro: Boolean = false
)

/**
 * Finds an episode's intro and end credits (Milestone O, FEAT-018, design: `docs/design/o0-skip-intro.md`). Order: cache, then the show's
 * IMDb ID (TMDB), SkipDB, and IntroDB only when SkipDB leaves one of them open; one request each. Every failure gives null, which means
 * "no button"; playback never waits for this. Callers check the user's "Skip Intro" setting before calling, so
 * nothing is sent when it is off.
 */
class SkipIntroLookup(
    private val imdbIdOf: suspend (tmdbShowId: Int) -> Result<String?>,
    private val skipDb: SkipDbClient,
    private val introDb: IntroDbClient?,
    private val cache: SkipIntroCache
) {
    companion object {
        private const val TAG = "SkipIntro"

        /** The production wiring: one plain client for both services, the cache at [cacheFile]. */
        fun create(cacheFile: File, tmdbClient: TmdbClient, userAgent: String): SkipIntroLookup {
            val http = SkipIntroHttp.newClient(userAgent)
            return SkipIntroLookup(
                imdbIdOf = tmdbClient::getTvImdbId,
                skipDb = SkipDbClient(http),
                introDb = IntroDbClient(http),
                cache = SkipIntroCache(cacheFile)
            )
        }
    }

    private val inFlight = HashMap<String, CompletableDeferred<EpisodeSegments>>()

    /** The intro to offer for this copy, or null. */
    suspend fun find(request: SkipIntroRequest): IntroTimes? = findSegments(request).intro

    /** What to offer for this copy. Two calls for the same copy at once share one lookup. */
    suspend fun findSegments(request: SkipIntroRequest): EpisodeSegments = withContext(Dispatchers.IO) {
        if (request.tmdbShowId <= 0 || request.season < 1 || request.episode < 1 || request.fileLengthMs <= 0) {
            return@withContext EpisodeSegments()
        }
        val lengthSeconds = (request.fileLengthMs + 500) / 1000
        val flightKey = "${request.tmdbShowId}:${request.season}:${request.episode}:$lengthSeconds:${request.wantsOutro}"

        val mine = CompletableDeferred<EpisodeSegments>()
        val running = synchronized(inFlight) { inFlight[flightKey] ?: run { inFlight[flightKey] = mine; null } }
        if (running != null) return@withContext running.await()
        try {
            lookUp(request, lengthSeconds).also { mine.complete(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "skip-intro: error")
            EpisodeSegments()
        } finally {
            mine.complete(EpisodeSegments())
            synchronized(inFlight) { inFlight.remove(flightKey) }
        }
    }

    private suspend fun imdbId(tmdbShowId: Int): String? {
        cache.imdbId(tmdbShowId)?.let { return it.imdbId }
        val result = imdbIdOf(tmdbShowId)
        if (result.isFailure) return null
        val imdbId = result.getOrNull()
        cache.putImdbId(tmdbShowId, imdbId)
        return imdbId
    }

    private suspend fun lookUp(request: SkipIntroRequest, lengthSeconds: Long): EpisodeSegments {
        val imdbId = imdbId(request.tmdbShowId) ?: return EpisodeSegments()
        val key = SkipIntroCache.episodeKey(imdbId, request.season, request.episode, lengthSeconds)
        val cachedIntro = cache.outcome(key)
        val cachedOutro = if (request.wantsOutro) cache.outroOutcome(key) else null
        if (cachedIntro != null && (cachedOutro != null || !request.wantsOutro)) return segments(cachedIntro, cachedOutro)

        val length = request.fileLengthMs
        val skipAnswer = ask(IntroSource.SKIPDB) { skipDb.segments(imdbId, request.season, request.episode, lengthSeconds) }
        val asksIntroDb = SkipIntroRules.needsIntroDb(skipAnswer?.intro, length) ||
            (request.wantsOutro && SkipIntroRules.needsIntroDbOutro(skipAnswer, length))
        val introAnswer = if (introDb != null && asksIntroDb) {
            ask(IntroSource.INTRODB) { introDb.segments(imdbId, request.season, request.episode) }
        } else {
            null
        }
        // One of the two can still be cached: a service that is down now must not take it away.
        fun SkipIntroOutcome.orCached(cached: SkipIntroOutcome?) =
            if (this == SkipIntroOutcome.Unknown && (skipAnswer == null || introAnswer == null)) cached ?: this else this
        val intro = SkipIntroRules.decide(skipAnswer?.intro, introAnswer?.intro, length).orCached(cachedIntro)
        val outro = if (request.wantsOutro) SkipIntroRules.decideOutro(skipAnswer, introAnswer, length).orCached(cachedOutro) else null
        // Stored only when SkipDB answered, so a SkipDB outage is retried on the next play.
        if (skipAnswer != null) cache.putOutcome(key, intro, outro)
        AppLog.d(TAG, "skip-intro: ${describe(intro)}, credits: ${outro?.let(::describe) ?: "not asked"}")
        return segments(intro, outro)
    }

    private fun segments(intro: SkipIntroOutcome, outro: SkipIntroOutcome?) = EpisodeSegments(
        intro = (intro as? SkipIntroOutcome.Found)?.times,
        outro = (outro as? SkipIntroOutcome.Found)?.times
    )

    /** A service's answer, or null when it failed, is paused after a 429, or just answered 429. */
    private suspend fun <T> ask(source: IntroSource, call: suspend () -> ServiceResult<T>): T? {
        if (cache.isPaused(source)) return null
        return when (val result = call()) {
            is ServiceResult.Answer -> result.value
            is ServiceResult.RateLimited -> {
                cache.pause(source, result.retryAtMs)
                null
            }
            ServiceResult.Refused, ServiceResult.Failed -> null
        }
    }

    private fun describe(outcome: SkipIntroOutcome) = when (outcome) {
        is SkipIntroOutcome.Found -> "found (${outcome.source.name.lowercase()})"
        SkipIntroOutcome.ConfirmedNone -> "none"
        SkipIntroOutcome.Unknown -> "unknown"
    }
}
