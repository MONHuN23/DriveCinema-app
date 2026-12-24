package com.drivecinema.app.core.player

import com.drivecinema.app.core.database.dao.MediaDao
import com.drivecinema.app.core.database.dao.MediaSourceDao
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.metadata.MediaInfoFormat

/** The player's two title lines: "Avatar · S1 E2" ([eyebrow], episodes only) over "Into the Storm". */
data class PlayerTitle(val title: String, val series: String? = null, val code: String? = null) {
    val eyebrow: String? = listOfNotNull(series, code).joinToString(" · ").ifEmpty { null }

    companion object {
        private val LABEL = Regex("""^(.*) - S(\d+)E(\d+)(?: (.+))?$""")

        /** Takes [NextEpisode.label]'s "Series - S1E2 Title" apart; anything else is a film's title. */
        fun of(label: String): PlayerTitle {
            val (series, season, episode, title) = LABEL.find(label)?.destructured ?: return PlayerTitle(label)
            return PlayerTitle(title.ifEmpty { "Episode $episode" }, series.ifEmpty { null }, "S$season E$episode")
        }

        fun of(item: MediaItemEntity, seriesTitle: String?): PlayerTitle =
            if (item.type == MediaType.EPISODE) of(NextEpisode.label(seriesTitle.orEmpty(), item)) else PlayerTitle(item.title)
    }
}

/** What the player says about a title: the Details menu (the copy that plays) and the "Next up" screen. */
data class PlayerItemInfo(
    val titles: PlayerTitle,
    val overview: String?,
    /** "22 min · 1080p". */
    val lengthLine: String?,
    /** "1080p · H.264". */
    val videoLine: String?,
    /** "Google Drive"; null without a copy. */
    val source: String?,
    val size: String?,
    /** TMDB path of the episode's still, else the series' or film's backdrop. */
    val picturePath: String?
) {
    /** "1080p · H.264 · Google Drive", the phone's one line. */
    val shortLine: String? get() = listOfNotNull(videoLine, source).joinToString(" · ").ifEmpty { null }

    companion object {
        /** [sourceKey] = the copy that plays; without it, the copy that is known best. Blocking reads: call off the main thread. */
        suspend fun find(mediaDao: MediaDao, sourceDao: MediaSourceDao, itemId: String, sourceKey: String? = null): PlayerItemInfo? {
            val item = mediaDao.getMediaItemById(itemId) ?: return null
            val series = item.seriesId?.let { mediaDao.getSeriesById(it) }
            val copy = sourceKey?.let { sourceDao.getSource(it) }
                ?: MediaInfoFormat.bestKnown(sourceDao.getSourcesForItem(itemId).filter { it.isAvailable })
            return of(item, series?.title, series?.backdropPath, copy)
        }

        fun of(item: MediaItemEntity, seriesTitle: String?, seriesBackdrop: String?, copy: MediaSourceEntity?): PlayerItemInfo {
            val resolution = MediaInfoFormat.resolutionLabel(copy?.widthPx, copy?.heightPx)
            val lengthMs = copy?.durationMs ?: item.runtimeSeconds?.let { it * 1000L }
            fun line(vararg parts: String?) = parts.filterNotNull().joinToString(" · ").ifEmpty { null }
            return PlayerItemInfo(
                titles = PlayerTitle.of(item, seriesTitle),
                overview = item.overview?.takeIf { it.isNotBlank() },
                lengthLine = line(MediaInfoFormat.durationLabel(lengthMs), resolution),
                videoLine = line(resolution?.let { if (copy?.isHdr == true) "$it HDR" else it }, copy?.videoCodec),
                source = copy?.let { if (it.kind == SourceKind.DRIVE) "Google Drive" else MediaInfoFormat.sourceLabel(it.kind) },
                size = MediaInfoFormat.sizeLabel(copy?.sizeBytes),
                picturePath = item.backdropPath ?: seriesBackdrop
            )
        }
    }
}
