package com.drivecinema.app.core.local

import com.drivecinema.app.core.database.dao.MediaDao
import com.drivecinema.app.core.database.dao.MediaSourceDao
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import java.net.URI
import java.util.Locale

/** A title a local file might be another copy of. */
data class DuplicateCandidate(
    val mediaItemId: String,
    /** "Dune (2021)", "Night Harbour S02E04". */
    val label: String,
    /** "Dune", "Night Harbour". */
    val title: String,
    /** "2021 · Film", "Season 2, episode 4". */
    val detail: String,
    val posterPath: String?
)

data class DuplicateReview(
    val sourceKey: String,
    val fileName: String,
    /** The folder it is in, its last two levels: "Series › Night Harbour"; empty at the top. */
    val folder: String,
    val candidates: List<DuplicateCandidate>
)

/** The local files that look like a title already in the library and wait for the user's answer (phone, TV and PC). */
object DuplicateReviews {
    fun candidate(item: MediaItemEntity, series: SeriesEntity?): DuplicateCandidate = when (item.type) {
        MediaType.MOVIE -> DuplicateCandidate(
            item.id,
            label = item.year?.let { "${item.title} ($it)" } ?: item.title,
            title = item.title,
            detail = listOfNotNull(item.year?.toString(), "Film").joinToString(" · "),
            posterPath = item.posterPath
        )
        MediaType.EPISODE -> {
            val season = item.seasonNumber ?: 1
            val episode = item.episodeNumber ?: 1
            val title = series?.title ?: item.title
            DuplicateCandidate(
                item.id,
                label = "$title " + String.format(Locale.ROOT, "S%02dE%02d", season, episode),
                title = title,
                detail = "Season $season, episode $episode",
                posterPath = series?.posterPath ?: item.posterPath
            )
        }
    }

    /** ".../document/primary%3AMovies%2FDune.mkv" and "file:///D:/Movies/Dune.mkv" → "Movies/Dune.mkv" after the drive. */
    private fun path(sourceKey: String): String =
        (runCatching { URI(sourceKey).path }.getOrNull() ?: sourceKey).substringAfterLast(':').trim('/')

    fun fileName(sourceKey: String): String = path(sourceKey).substringAfterLast('/')

    fun folder(sourceKey: String): String = path(sourceKey).split('/').dropLast(1).takeLast(2).joinToString(" › ")

    suspend fun load(sources: MediaSourceDao, media: MediaDao): List<DuplicateReview> =
        sources.getPendingMatches().mapNotNull { pending ->
            val source = sources.getSource(pending.sourceKey) ?: return@mapNotNull null
            val candidates = sources.getItemsByIds(pending.candidateItemIds.split(',').filter { it.isNotBlank() })
                .filter { it.id != source.mediaItemId }
                .map { item -> candidate(item, item.seriesId?.let { media.getSeriesById(it) }) }
            if (candidates.isEmpty()) return@mapNotNull null
            DuplicateReview(pending.sourceKey, fileName(pending.sourceKey), folder(pending.sourceKey), candidates)
        }
}
