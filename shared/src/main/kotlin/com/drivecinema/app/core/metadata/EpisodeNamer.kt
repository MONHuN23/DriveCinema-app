package com.drivecinema.app.core.metadata

/**
 * The name of an episode in a series folder's own layout ([FolderCheck], [EpisodeIdentifier]): the show's seasons; the
 * arc's broadcast parts for an arc folder; the folder's season [order] when it follows another one than TMDB's
 * ([SeriesEpisodeMatcher.Match.order]); running numbers in [fansub]'s folder for a fansub folder (only when TMDB numbers
 * the episode the same way).
 */
internal class EpisodeNamer(
    show: TmdbMetadata,
    private val arc: TmdbSeason?,
    private val order: Map<Int, List<TmdbEpisode>>,
    private val seasons: List<TmdbSeason>,
    private val source: TmdbEpisodeSource,
    private val fansub: FansubFolder? = null
) {
    /** The season folder of most fansub names; null: directly in the series folder. */
    data class FansubFolder(val name: String?)

    private val tvId = show.tmdbId
    private val title = if (arc != null) LibraryNames.arcTitle(show.title, arc.name) else LibraryNames.clean(show.title)
    private var parts: Map<Int, List<TmdbEpisode>>? = null

    /** [last]: the last episode of a file with several, starting with [episode]. */
    suspend fun suggest(episode: TmdbEpisode, extension: String, last: TmdbEpisode? = null): FolderCheck.Suggestion {
        if (last == null && fansub != null && runningNumber(episode) == episode.episodeNumber) {
            return FolderCheck.Suggestion(episode, fansub.name, LibraryNames.fansubFile(title, episode.episodeNumber, extension))
        }
        val (season, number) = placeOf(episode)
        val lastNumber = last?.let { placeOf(it) }?.takeIf { it.first == season }?.second
        return FolderCheck.Suggestion(
            episode, LibraryNames.seasonFolder(season), LibraryNames.episodeFile(title, season, number, extension, lastNumber)
        )
    }

    /** Every episode of the seasons that [episodes] are in, as the folder has its seasons; the whole arc for an arc folder. */
    suspend fun seasonsWith(episodes: Collection<TmdbEpisode>): List<TmdbEpisode> {
        val lists = if (arc != null) listOf(source.episodes(tvId, arc.seasonNumber).getOrElse { emptyList() })
        else episodes.map { episode ->
            order.values.firstOrNull { season -> season.any { it.key == episode.key } }
                ?: source.episodes(tvId, episode.seasonNumber).getOrElse { emptyList() }
        }
        return lists.flatten().distinctBy { it.key }.sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
    }

    /** [episode]'s (season, number) in the folder. */
    private suspend fun placeOf(episode: TmdbEpisode): Pair<Int, Int> {
        val own = if (arc != null) parts ?: TmdbEpisodeMapping.broadcastParts(
            source.episodes(tvId, arc.seasonNumber).getOrElse { emptyList() }
        ).mapIndexed { index, part -> index + 1 to part }.toMap().also { parts = it } else order
        return own.firstNotNullOfOrNull { (season, episodes) ->
            episodes.indexOfFirst { it.key == episode.key }.takeIf { it >= 0 }?.let { season to it + 1 }
        } ?: episode.key
    }

    /** [episode]'s number counted through the seasons, as [TmdbEpisodeMapping.absoluteEpisode] counts. */
    private suspend fun runningNumber(episode: TmdbEpisode): Int? {
        if (episode.seasonNumber < 1) return null
        val position = source.episodes(tvId, episode.seasonNumber).getOrElse { return null }
            .sortedBy { it.episodeNumber }.indexOfFirst { it.episodeNumber == episode.episodeNumber }
        if (position < 0) return null
        return seasons.filter { it.seasonNumber in 1 until episode.seasonNumber }.sumOf { it.episodeCount } + position + 1
    }
}
