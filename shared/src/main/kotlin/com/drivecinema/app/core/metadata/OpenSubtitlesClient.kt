package com.drivecinema.app.core.metadata

import com.drivecinema.app.core.skipintro.ServiceResult
import com.drivecinema.app.core.skipintro.SkipIntroHttp
import kotlinx.coroutines.delay
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/** The "moviehash" of OpenSubtitles (OSHash): the size and the first and last 64 KiB, summed up as 64-bit numbers. */
object MovieHash {
    private const val CHUNK = 64 * 1024

    /** 16 hex digits; null for a file under 128 KiB or one that starts or ends with a filler, which would match anything. */
    fun compute(file: ByteRangeReader): String? {
        val size = file.size
        if (size < 2 * CHUNK) return null
        var hash = size
        for (offset in listOf(0L, size - CHUNK)) {
            val chunk = file.read(offset, CHUNK)
            if (chunk.size != CHUNK) return null
            val words = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer()
            val first = words.get(0)
            var varied = false
            while (words.hasRemaining()) {
                val word = words.get()
                varied = varied || word != first
                hash += word
            }
            if (!varied) return null
        }
        return "%016x".format(hash)
    }
}

/** An episode OpenSubtitles knows a file as. Its users enter these, so it may be wrong. */
data class HashMatch(
    /** TMDB's ID of the show; null when they didn't give one. */
    val showTmdbId: Int?,
    val showTitle: String?,
    val season: Int,
    val episode: Int
)

/**
 * Asks OpenSubtitles which episode a file is (FEAT-026). Sends only the [MovieHash] and the user's own API key, through a
 * plain client that never has a Google token ([SkipIntroHttp]); downloads no subtitles.
 */
class OpenSubtitlesClient(
    httpClient: OkHttpClient,
    /** Null: the user hasn't given a key, so nothing may be asked. */
    private val apiKey: () -> String?,
    private val baseUrl: String = "https://api.opensubtitles.com/api/v1",
    private val now: () -> Long = System::currentTimeMillis,
    /** Between two requests: at most 5 a second are allowed. */
    private val pauseMs: Long = 250
) {
    private val client = httpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS)
        .build()

    val hasKey: Boolean get() = apiKey() != null

    /** The episodes known by [hash]; empty when there is none. [ServiceResult.Refused]: the key is wrong or missing. */
    suspend fun episodes(hash: String): ServiceResult<List<HashMatch>> {
        val key = apiKey() ?: return ServiceResult.Refused
        val url = "$baseUrl/subtitles".toHttpUrl().newBuilder().addQueryParameter("moviehash", hash).build()
        val request = Request.Builder().url(url).header("Api-Key", key).header("Accept", "application/json").build()
        val result = SkipIntroHttp.get(client, request, now, MAX_BODY_BYTES, ::parse)
        val wait = (result as? ServiceResult.RateLimited)?.let { it.retryAtMs - now() }
        delay(maxOf(pauseMs, wait?.takeIf { it <= SHORT_WAIT_MS } ?: 0))
        // A short wait is the limit per second: once more. A long one is for the caller to tell.
        return if (wait != null && wait <= SHORT_WAIT_MS) SkipIntroHttp.get(client, request, now, MAX_BODY_BYTES, ::parse) else result
    }

    companion object {
        /** An answer lists every subtitle of the file, with its details. */
        private const val MAX_BODY_BYTES = 2L * 1024 * 1024
        private const val SHORT_WAIT_MS = 5_000L

        /** The client for [OpenSubtitlesClient]; OpenSubtitles asks for the app's name and version in this form. */
        fun httpClient(version: String): OkHttpClient = SkipIntroHttp.newClient("DriveCinema v$version")

        internal fun parse(body: String): List<HashMatch>? = runCatching {
            val data = JSONObject(body).getJSONArray("data")
            (0 until data.length()).mapNotNull { i ->
                val attributes = data.getJSONObject(i).optJSONObject("attributes") ?: return@mapNotNull null
                // The list may go on with subtitles that only look alike.
                if (!attributes.optBoolean("moviehash_match")) return@mapNotNull null
                val feature = attributes.optJSONObject("feature_details") ?: return@mapNotNull null
                val season = feature.optInt("season_number", -1)
                val episode = feature.optInt("episode_number", -1)
                if (season < 0 || episode < 1) return@mapNotNull null
                HashMatch(
                    showTmdbId = feature.optInt("parent_tmdb_id").takeIf { it > 0 },
                    showTitle = feature.optString("parent_title").takeIf { it.isNotBlank() && !feature.isNull("parent_title") },
                    season, episode
                )
            }.distinct()
        }.getOrNull()
    }
}
