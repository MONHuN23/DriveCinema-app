package com.drivecinema.app.core.metadata

/** Where an episode file sits in a series: (season, episode), and how its name was read. */
data class EpisodeKey(
    val season: Int,
    val episode: Int,
    val pattern: EpisodeNamePattern,
    /** The season in the file's own name ("S02E03"), when it has one; may differ from a season folder's. */
    val fileSeason: Int? = null,
    /** The season folder had a name but no number in it ("Specials", "Extras"); it counts as season 1. */
    val seasonFolderWithoutNumber: Boolean = false,
    /** The episode title in the file name, release tags removed ("Show S01E01 Pilot" -> "Pilot"). */
    val episodeTitle: String? = null,
    /** The last episode of a file with several ("S01E01-E02"); the library itself reads it as [episode] (FEAT-027). */
    val lastEpisode: Int? = null
) {
    val pair: Pair<Int, Int> get() = season to episode

    /** Every episode in the file. */
    val pairs: List<Pair<Int, Int>> get() = (episode..(lastEpisode ?: episode)).map { season to it }
}

/**
 * The `Series/<show>/<season>/<file>` layout's rule for an episode's season and number, used by the Drive crawl
 * ([com.drivecinema.app.core.sync.FolderQueueCrawler]), the local-folder crawl and the naming helper (Task R.1), so
 * there is one copy of it. In a season folder the folder gives the season ("Season 02", report F-14) and the file its
 * number; a file directly in the show folder gives both ("Show S02E03"), season 1 otherwise.
 */
object SeriesLayout {

    /** [episodeKeys] for one file on its own. */
    fun episodeKey(seasonFolderName: String?, fileName: String): EpisodeKey =
        episodeKeys(seasonFolderName, listOf(fileName)).getValue(fileName)

    /**
     * The episodes of [fileNames], all the videos directly in one folder: a season folder, or the show's own when
     * [seasonFolderName] is null. Read together, since the other files tell which number in a name counts (FEAT-021).
     * [showTitle] keeps a number in the show's name out ("24", "9-1-1").
     */
    fun episodeKeys(seasonFolderName: String?, fileNames: Collection<String>, showTitle: String? = null): Map<String, EpisodeKey> {
        val folderSeason = seasonFolderName?.let { MediaFilenameParser.parseSeasonFolderOrNull(it) }
        val names = fileNames.distinct()
        val numbers = EpisodeNumbers(folderSeason, names, showTitle)
        val parsed = names.associateWith { MediaFilenameParser.parseEpisode(it) }

        // "Show - 2 - 05", "Show - 2 - 06", "Show - 2 - 07": one number for every file isn't the episode.
        val unmarked = parsed.filterValues { it.pattern != EpisodeNamePattern.SEASON_EPISODE }
        val sameForAll = unmarked.size >= 3 && unmarked.values.distinctBy { it.episode }.size == 1 &&
            unmarked.keys.mapNotNull { numbers.find(it)?.episode }.distinct().size > 1

        val readings = parsed.mapValues { (name, own) ->
            // "1 x 05", "1. évad 5. rész": the parser took the season for the episode.
            fun afterSeason() = numbers.find(name)?.takeIf { it.season == own.episode }
            val found = when (own.pattern) {
                EpisodeNamePattern.SEASON_EPISODE -> null
                EpisodeNamePattern.NONE -> numbers.find(name)
                // "Show - 1x05 - 10 Things" is episode 5; "Show - 2024 - 05" isn't episode 2024.
                EpisodeNamePattern.RUNNING_NUMBER -> EpisodeNumbers.marked(own.cleanShowName)
                    ?: if (sameForAll || own.episode in YEARS) numbers.find(name) else afterSeason()
                EpisodeNamePattern.BARE_NUMBER -> if (sameForAll || numbers.startsWithNumberedTitle(name)) numbers.find(name) else afterSeason()
            }
            if (found == null) Reading(own, marked = own.pattern == EpisodeNamePattern.SEASON_EPISODE)
            else Reading(
                own.copy(
                    season = found.season ?: 1, episode = found.episode, episodeTitle = null,
                    pattern = if (found.season != null) EpisodeNamePattern.SEASON_EPISODE else EpisodeNamePattern.BARE_NUMBER
                ),
                marked = found.marked,
                zeroIsRead = true
            )
        }

        val hundreds = seasonInHundreds(folderSeason, readings.values)
        return readings.mapValues { (name, reading) ->
            val result = reading.result
            val episode = when {
                result.episode <= 0 && !reading.zeroIsRead -> episodeNumberFallback(name) ?: 1
                hundreds != null && !reading.marked -> result.episode - hundreds
                else -> result.episode
            }
            key(seasonFolderName, folderSeason, result, episode).copy(lastEpisode = EpisodeNumbers.lastOfRange(name, episode))
        }
    }

    private class Reading(val result: EpisodeParseResult, val marked: Boolean, val zeroIsRead: Boolean = false)

    private val YEARS = 1900..2099

    /**
     * "101", "102" in "Season 01" are episodes 1 and 2: the 100 to take off, when every number in the folder is like
     * that. "Show - 101" in season 1 may also be a running number, as the naming helper names them, so there it takes three
     * files with 101 among them.
     */
    private fun seasonInHundreds(folderSeason: Int?, readings: Collection<Reading>): Int? {
        if (folderSeason == null || folderSeason < 1) return null
        val numbers = readings.filter { !it.marked && it.result.pattern != EpisodeNamePattern.NONE }
        val hundreds = folderSeason * 100
        val maybeRunning = folderSeason == 1 && numbers.any { it.result.pattern == EpisodeNamePattern.RUNNING_NUMBER }
        if (numbers.isEmpty() || maybeRunning && (numbers.size < 3 || numbers.none { it.result.episode == hundreds + 1 })) return null
        return hundreds.takeIf { numbers.all { it.result.episode in hundreds + 1..hundreds + 99 } }
    }

    private fun key(seasonFolderName: String?, folderSeason: Int?, parsed: EpisodeParseResult, episode: Int): EpisodeKey {
        val fileSeason = parsed.season.takeIf { parsed.pattern == EpisodeNamePattern.SEASON_EPISODE }
        if (seasonFolderName != null) {
            return EpisodeKey(
                season = folderSeason ?: 1,
                episode = episode,
                pattern = parsed.pattern,
                fileSeason = fileSeason,
                seasonFolderWithoutNumber = folderSeason == null,
                episodeTitle = parsed.episodeTitle
            )
        }
        return EpisodeKey(fileSeason ?: 1, episode, parsed.pattern, fileSeason, episodeTitle = parsed.episodeTitle)
    }

    /** An episode number of 0 from the parser: "S01E00"-like names keep the old crawler's second look. */
    private fun episodeNumberFallback(fileName: String): Int? {
        val match = Regex("""[se]\d+[e|x](\d+)""", RegexOption.IGNORE_CASE).find(fileName)
            ?: Regex("""episode\s*(\d+)""", RegexOption.IGNORE_CASE).find(fileName)
        return match?.groupValues?.get(1)?.toIntOrNull()
    }
}
