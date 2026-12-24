package com.drivecinema.app.core.lists

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.metadata.TmdbSeriesMatcher
import com.drivecinema.app.core.player.LocalIds

/**
 * The keys a film or series is on a list under (FEAT-016), the most lasting first:
 * 1. `tmdb:movie:<id>` / `tmdb:tv:<id>:<folder name>`: the same on every device, and for a replaced file. The name is
 *    there because an arc with its own folder ("Bleach Thousand-Year Blood War") has the same TMDB show as the series;
 * 2. `drive:movie:<file ID>` / `drive:series:<folder ID>`: the same on every device with this Drive library;
 * 3. `local:movie:<catalog ID>` / `local:series:<catalog ID>`: only means something here, so it is never uploaded.
 *
 * A change is written under all of a title's keys, and the newest row among them says whether it is on the list. So a
 * title listed before TMDB knew it stays listed, and a device without TMDB data sees the same lists.
 *
 * A renamed series folder or a corrected match gives a title another TMDB key, and the old row stays (BUG-016). Rows of
 * one list with the same times ([changeOf]) come from one change, so they are one title.
 */
object ListKeys {
    private const val LOCAL = "local:"
    private const val TMDB = "tmdb:"

    fun of(movie: MediaItemEntity): List<String> =
        listOfNotNull(movie.tmdbId?.let { "${TMDB}movie:$it" }, origin(movie.id) + "movie:" + movie.id)

    fun of(series: SeriesEntity): List<String> =
        listOfNotNull(series.tmdbId?.let { "${TMDB}tv:$it:${TmdbSeriesMatcher.normalize(series.title)}" }, origin(series.id) + "series:" + series.id)

    /** Empty for a started title whose film or series isn't in the catalog. */
    fun of(card: TitleCard): List<String> = card.movie?.let(::of) ?: card.series?.let(::of) ?: emptyList()

    fun isTmdb(key: String): Boolean = key.startsWith(TMDB)

    fun isShared(key: String): Boolean = !key.startsWith(LOCAL)

    /** What the rows of one change have in common, within a list. */
    fun changeOf(row: ListItemEntity): Pair<Long, Long> = row.addedAt to row.updatedAt

    private fun origin(catalogId: String) = if (catalogId.startsWith(LocalIds.PREFIX)) LOCAL else "drive:"
}
