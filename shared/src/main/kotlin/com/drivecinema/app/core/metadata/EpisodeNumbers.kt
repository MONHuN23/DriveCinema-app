package com.drivecinema.app.core.metadata

/**
 * The episode number in a name [MediaFilenameParser] can't read ("1e01", "s101", "s01abc01", "Show.05.1080p"), for the
 * videos of one folder of a series (FEAT-021). Only a series folder makes these guesses safe: the show and mostly the
 * season are known, and what every file has in common ("Show 2 - 05") isn't the episode.
 */
internal class EpisodeNumbers(private val folderSeason: Int?, fileNames: Collection<String>, showTitle: String?) {

    /** [marked]: the name says that it's an episode number ("E101"), so 101 isn't season 1, episode 01. */
    data class Found(val season: Int?, val episode: Int, val marked: Boolean)

    private class Token(val text: String, val value: Int, val start: Int, val end: Int, val glued: Boolean)

    private val titleAtStart: Regex? = showTitle?.takeIf { title -> title.any { it.isDigit() } }?.let { title ->
        val words = title.split(NOT_WORD).filter { it.isNotEmpty() }.joinToString("""[^\p{L}\d]*""") { Regex.escape(it) }
        Regex("""^\s*(?:\[[^\]]*][ _]*)?$words(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    }

    // Lazy: a folder of "S01E01" names, the usual one, never asks.
    private val cleaned by lazy { fileNames.associateWith { clean(it) } }

    /** Numbers in more than half of the files: the season, or part of the show's name. */
    private val common: Set<String> by lazy {
        if (cleaned.size < 3) emptySet() else
            cleaned.values.flatMap { name -> tokens(withoutSeason(name).first).map { it.text }.distinct() }
                .groupingBy { it }.eachCount().filterValues { it * 2 > cleaned.size }.keys
    }

    /** Whether [fileName] starts with a show title that has a number ("24 05.mkv") and has another number after it. */
    fun startsWithNumberedTitle(fileName: String): Boolean = withoutTitle(fileName.substringBeforeLast('.')) != null

    fun find(fileName: String): Found? {
        val name = cleaned[fileName] ?: clean(fileName)
        marked(name)?.let { return it }
        val (rest, season) = withoutSeason(name)
        val all = tokens(rest)
        // "s05" and nothing else: the season is the folder's, so it can only be the episode.
        if (all.isEmpty()) return season?.takeIf { folderSeason != null && it != folderSeason && it > 0 }?.let { Found(null, it, marked = false) }
        val own = all.filter { it.text !in common }.ifEmpty { all }
        val first = own.first()
        val second = own.getOrNull(1)
        val seasonFirst = first.value == folderSeason && second != null && !first.glued && !second.glued &&
            rest.substring(first.end, second.start).none { it.isLetterOrDigit() } &&
            second.text.length >= 2 && (first.text.length == 1 || second.text.startsWith('0'))
        val episode = if (seasonFirst) second!! else own.sortedWith(compareBy({ it.value in RESOLUTIONS }, { it.glued })).first()
        return Found(season, episode.value, marked = false)
    }

    private fun clean(fileName: String): String {
        val base = fileName.substringBeforeLast('.')
        return NOISE.replace(withoutTitle(base) ?: base, " ")
    }

    private fun withoutTitle(base: String): String? {
        val title = titleAtStart?.find(base) ?: return null
        return base.substring(title.range.last + 1).takeIf { rest -> NOISE.replace(rest, " ").any { it.isDigit() } }
    }

    private fun withoutSeason(name: String): Pair<String, Int?> {
        val match = SEASON.find(name) ?: return name to null
        return name.replaceRange(match.range, " ") to match.numbers().first()
    }

    private fun tokens(name: String): List<Token> = NUMBER.findAll(name).mapNotNull { match ->
        val value = match.value.toInt()
        val end = match.range.last + 1
        val glued = name.getOrNull(match.range.first - 1)?.isLetter() == true || name.getOrNull(end)?.isLetter() == true
        if (value == 0) null else Token(match.value, value, match.range.first, end, glued)
    }.toList()

    companion object {
        private const val SEP = """[\s._\-–,+~()\[\]]*"""
        private const val ALONE = """(?<![\p{L}\d])"""
        private val NOT_WORD = Regex("""[^\p{L}\d]+""")
        private val NUMBER = Regex("""(?<!\d)\d{1,4}(?!\d)""")

        /** Without a "p" these are read last: "Show 05 1080", but "One Piece 1080" is an episode. */
        private val RESOLUTIONS = setOf(360, 480, 540, 576, 720, 1080, 1440, 2160)

        private fun regex(vararg alternatives: String) = Regex(alternatives.joinToString("|"), RegexOption.IGNORE_CASE)

        /** Numbers that are never an episode: checksums, dates, years, picture and sound formats, sizes, discs, "v2". */
        private val NOISE = regex(
            """[\[(][0-9a-f]{8}[\])]""",
            """(?<!\d)\d{3,4} ?[x×] ?\d{3,4}(?!\d)""",
            """(?<!\d)(?:19|20)\d{2}[._\- ]\d{2}[._\- ]\d{2}(?!\d)""",
            """(?<!\d)(?:19|20)\d{2}(?!\d)""",
            """(?<!\d)\d{3,4}[pi]\d{0,3}(?![\p{L}\d])""",
            """[xh][. ]?26[45]""",
            """$ALONE(?:e-?)?(?:ac-?3|aac|ddp?\+?|dts|opus|flac|truehd|atmos|mp[234])[ ._\-]?(?:\d\.\d)?(?!\d)""",
            """(?<![\d.])[257]\.[01](?:ch)?(?![\p{L}\d])""",
            """(?<!\d)\d{1,2}[ ._\-]?bits?(?!\p{L})""",
            """(?<!\d)\d+(?:[.,]\d+)? ?(?:fps|[mg]i?b|[km]bps)(?!\p{L})""",
            """$ALONE[248]k(?![\p{L}\d])""",
            """${ALONE}hdr10\+?""",
            """$ALONE(?:dvd|dis[ck]|cd|vol|volume)[ ._\-]?\d{1,2}(?!\d)""",
            """(?<!\p{L})v\d(?!\d)"""
        )

        /** "S01E01", "s1 ep 1", "Season 1 Episode 1", "1. évad 1. rész"; "1x01", "1e01"; "s101", "s0101". */
        private val SEASON_AND_EPISODE = listOf(
            regex("""(?<!\d)s$SEP(\d{1,2})$SEP(?:episode|epizód|ep|e|x)$SEP(\d{1,4})(?!\d)"""),
            regex("""$ALONE(\d{1,2})(?:ep|e| ?[x×] ?)(\d{1,4})(?!\d)"""),
            regex("""${ALONE}s(\d{1,2})(\d{2})(?!\d)""")
        )

        /** "E05", "Ep. 5", "Episode 5", "#5"; then "5. rész". */
        private val EPISODE = listOf(
            regex("""$ALONE(?:episode|episodio|épisode|epizód|folge|rész|eps?|e)$SEP(\d{1,4})(?!\d)""", """#$SEP(\d{1,4})(?!\d)"""),
            regex("""(?<!\d)(\d{1,4})(?:st|nd|rd|th)?$SEP(?:rész|epizód|episode|ep)(?!\p{L})""")
        )

        private val SEASON = regex(
            """$ALONE(?:season|saison|staffel|évad)$SEP(\d{1,2})(?!\d)""",
            """(?<!\d)(\d{1,2})(?:st|nd|rd|th)?$SEP(?:season|évad)(?!\p{L})""",
            """${ALONE}s(\d{1,2})(?!\d)"""
        )

        /** "S01E01-E02", "S01E01E02"; "1x01x02", "1x01-1x02". "S01E01-02" may be the start of a title ("-24 Hours"), so only a few. */
        private val RANGES = listOf(
            regex("""(?<!\p{L})(?:s\d{1,2}[ ._\-]*)?ep?(\d{1,4})(?:[ ._]*[-–&+]?[ ._]*(?:s\d{1,2}[ ._]*)?ep?(\d{1,4}))+(?![\p{L}\d])"""),
            regex("""(?<!\d)\d{1,2}x(\d{1,3})(?:(?:-\d{1,2})?x(\d{2}))+(?!\d)""")
        )
        private val SHORT_RANGE = regex("""(?<![\p{L}\d])(?:s\d{1,2}e|\d{1,2}x)(\d{1,3})-(\d{2,3})(?![\p{L}\d])""")

        /** The last episode of a file that says it has several, the first being [episode]; null for one episode. */
        fun lastOfRange(name: String, episode: Int): Int? =
            RANGES.firstNotNullOfOrNull { it.find(name)?.numbers() }?.takeIf { (first, last) -> first == episode && last > first }?.last()
                ?: SHORT_RANGE.find(name)?.numbers()?.takeIf { (first, last) -> first == episode && last in first + 1..first + 3 }?.last()

        private fun MatchResult.numbers() = groupValues.drop(1).mapNotNull { it.toIntOrNull() }

        /** A number [name] itself calls an episode; null when it has none. */
        fun marked(name: String): Found? {
            for (pattern in SEASON_AND_EPISODE) {
                pattern.find(name)?.numbers()?.let { (season, episode) -> return Found(season, episode, marked = true) }
            }
            val season = SEASON.find(name)
            val rest = if (season == null) name else name.replaceRange(season.range, " ")
            return EPISODE.firstNotNullOfOrNull { it.find(rest) }?.let { Found(season?.numbers()?.first(), it.numbers().first(), marked = true) }
        }
    }
}
