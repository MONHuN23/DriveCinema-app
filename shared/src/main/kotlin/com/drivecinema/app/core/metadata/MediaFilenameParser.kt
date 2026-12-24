package com.drivecinema.app.core.metadata

data class MovieParseResult(
    val cleanTitle: String,
    val year: Int?
)

data class EpisodeParseResult(
    val cleanShowName: String,
    val season: Int,
    val episode: Int,
    val episodeTitle: String? = null,
    /** Which kind of name gave [season] and [episode]; [EpisodeNamePattern.NONE] = defaults, the name had no number. */
    val pattern: EpisodeNamePattern = EpisodeNamePattern.NONE
)

/** How an episode file name was read (Task R.1: the folder check tells "no episode number" from a real E01). */
enum class EpisodeNamePattern {
    /** "Show S01E04", "Show 1x04". */
    SEASON_EPISODE,
    /** Fansub "Show - 1171": season 1, a running number. */
    RUNNING_NUMBER,
    /** "04 Title", "Episode 4". */
    BARE_NUMBER,
    NONE
}

object MediaFilenameParser {

    /**
     * The title is greedy, so the last year-like number is the year (report F-44): "Blade Runner 2049 (2017)" is
     * "Blade Runner 2049", 2017, not "Blade Runner", 2049.
     */
    private val MOVIE_YEAR_REGEX = Regex(
        """^(?<title>.+)[. _\-(\[]+(?<year>(?:19|20)\d{2})[)\]]?(?:[. _\-].*)?$""",
        RegexOption.IGNORE_CASE
    )

    private val EPISODE_REGEX = Regex(
        """^(?:(?<show>.+?)[. _\-]+)??[sS](?<season>\d{1,2})[eExX](?<episode>\d{1,4})(?:[. _\-]+(?<title>.*?))?[.]*$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Fansub style with one running number and no season: "[SubsPlease] One Piece - 1171 (1080p) [08CA0446]".
     * The number must stand alone, so "Show - 1080p" is not episode 1080.
     */
    private val ABSOLUTE_EPISODE_REGEX = Regex(
        """^(?:\[[^\]]*][ _]*)?(?<show>.+?)[ _]+-[ _]+(?<episode>\d{1,4})(?:v\d)?(?=$|[ _.(\[])""",
        RegexOption.IGNORE_CASE
    )

    private val BARE_EPISODE_REGEX = Regex(
        """^(?:Episode\s*)?(?<episode>\d{1,3})(?:[. _\-]+(?<title>.*?))?[.]*$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Film and series titles are shown with a capital on every word ("breaking bad" -> "Breaking Bad"). A word that
     * already has a capital is left alone ("iZombie", "WALL"), and so is one starting with a digit ("2nd"). A Roman number
     * after the first word is all capitals ("mortal kombat ii", BUG-039).
     */
    fun capitalizeWords(title: String): String = title.split(' ').mapIndexed { index, word ->
        val first = word.indexOfFirst { it.isLetterOrDigit() }
        if (first < 0 || word.any { it.isUpperCase() }) word
        else if (index > 0 && word in ROMAN_NUMBERS) word.uppercase()
        else word.substring(0, first) + word[first].titlecase() + word.substring(first + 1)
    }.joinToString(" ")

    /** Without "i", "v" and "x", which are also words and letters. */
    private val ROMAN_NUMBERS = setOf("ii", "iii", "iv", "vi", "vii", "viii", "ix")

    fun parseMovie(filename: String): MovieParseResult {
        val baseName = filename.substringBeforeLast('.')
        val match = MOVIE_YEAR_REGEX.find(baseName)
        if (match != null) {
            val rawTitle = match.groups["title"]?.value ?: baseName
            val yearStr = match.groups["year"]?.value
            val clean = capitalizeWords(sanitizeTitle(rawTitle))
            val year = yearStr?.toIntOrNull()
            return MovieParseResult(clean, year)
        }
        // No year: drop scene release tags ("Some.Film.1080p.WEB-DL" -> "Some Film").
        val withoutTags = stripReleaseTags(baseName)?.let { sanitizeTitle(it) }?.ifEmpty { null }
        return MovieParseResult(capitalizeWords(withoutTags ?: sanitizeTitle(baseName)), null)
    }

    /** [parseMovie] for a folder's name, which has no extension: "Mr. Robot (2015)" isn't "Mr" (BUG-020). */
    fun parseFolder(folderName: String): MovieParseResult = parseMovie("$folderName.folder")

    /**
     * Non-null only for names that clearly are episodes: a show name followed by SxxEyy
     * ("Rick.and.Morty.S01E04.720p.mkv"). Used to keep such files out of the films.
     */
    fun parseMarkedEpisode(filename: String): EpisodeParseResult? {
        val match = EPISODE_REGEX.find(filename.substringBeforeLast('.')) ?: return null
        if (match.groups["show"]?.value.isNullOrBlank()) return null
        return parseEpisode(filename).takeIf { it.cleanShowName.isNotEmpty() }
    }

    /**
     * "Season n" / "Sn" in a season folder name, as a word of its own ("Season 02", "S3", "Show_S4", "Show.S06.1080p"), "2. évad" or
     * just "2";
     * 1 when there is none. Report F-14: an `s` at the end of another word no longer counts, so "Extras 2" or
     * "Bonus 2019" stay season 1 instead of 2 / 2019. Used by the Drive and the local-folder crawler alike.
     */
    fun parseSeasonFolder(folderName: String): Int = parseSeasonFolderOrNull(folderName) ?: 1

    /** Like [parseSeasonFolder], but null when the name has no season number ("Extras", "Bonus"). */
    fun parseSeasonFolderOrNull(folderName: String): Int? =
        SEASON_FOLDER_REGEX.find(folderName)?.groupValues?.drop(1)?.firstNotNullOfOrNull { it.toIntOrNull() }

    /** "Specials", "OVA", "Különkiadások": a folder of season 0's episodes, without its number. */
    fun isSpecialsFolder(folderName: String): Boolean = SPECIALS_FOLDER_REGEX.matches(folderName.trim())

    private val SPECIALS_FOLDER_REGEX = Regex("""specials?|sp|ovas?|oads?|különkiadás(?:ok)?|extra részek""", RegexOption.IGNORE_CASE)

    private val SEASON_FOLDER_REGEX = Regex(
        """(?<![a-z])(?:season[\s._\-]*|s\s*)(\d+)(?!\d)|(?<!\d)(\d{1,2})[\s._\-]*évad|évad[\s._\-]*(\d{1,2})(?!\d)|^\s*(\d{1,2})\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val SEASON_ONLY = Regex("""(?:season|s|évad)?[\s._\-]*\d{1,2}[\s._\-]*(?:évad)?""", RegexOption.IGNORE_CASE)

    /** "Season 1", "S01", "2. évad", "Specials": a part of a series folder, not a show. */
    fun isSeasonFolder(name: String): Boolean =
        isSpecialsFolder(name) || (parseSeasonFolderOrNull(name) != null && SEASON_ONLY.matches(name.trim()))

    /**
     * "Show.S01.1080p.WEB-GRP", "Show.S01-S07-GRP", "Film.2019.2160p-GRP": a download's own folder, which never names a
     * show (BUG-026). "Ted (2024) [1080p]" is the library's own style.
     */
    fun isReleaseFolder(name: String): Boolean =
        (parseSeasonFolderOrNull(name) != null && !isSeasonFolder(name)) || (hasReleaseTag(name) && !FilmLayout.isNamed(name))

    /** The show a download's folder says, without its season and tags: "Solar.Opposites.S03.1080p-GRP" -> "Solar Opposites". */
    fun parseReleaseFolder(name: String): MovieParseResult =
        parseFolder(SEASON_FOLDER_REGEX.find(name)?.let { name.substring(0, it.range.first) } ?: name)

    fun parseEpisode(filename: String): EpisodeParseResult {
        val baseName = filename.substringBeforeLast('.')
        val match = EPISODE_REGEX.find(baseName)
        if (match != null) {
            val rawShow = match.groups["show"]?.value ?: ""
            val season = match.groups["season"]?.value?.toIntOrNull() ?: 1
            val episode = match.groups["episode"]?.value?.toIntOrNull() ?: 1
            val rawTitle = match.groups["title"]?.value?.trim()?.ifEmpty { null }
            val cleanTitle = rawTitle?.let { stripReleaseTags(it) }?.let { sanitizeTitle(it) }?.ifEmpty { null }
            return EpisodeParseResult(sanitizeTitle(rawShow), season, episode, cleanTitle, EpisodeNamePattern.SEASON_EPISODE)
        }

        // No season in the name: season 1, and enrichment reads a number past season 1's end as a running number.
        val absoluteMatch = ABSOLUTE_EPISODE_REGEX.find(baseName)
        if (absoluteMatch != null) {
            val show = sanitizeTitle(absoluteMatch.groups["show"]?.value ?: "")
            val episode = absoluteMatch.groups["episode"]?.value?.toIntOrNull()
            if (show.isNotEmpty() && episode != null && episode > 0) return EpisodeParseResult(
                show, 1, episode, null, EpisodeNamePattern.RUNNING_NUMBER
            )
        }

        val bareMatch = BARE_EPISODE_REGEX.find(baseName)
        if (bareMatch != null) {
            val epNum = bareMatch.groups["episode"]?.value?.toIntOrNull() ?: 1
            val rawTitle = bareMatch.groups["title"]?.value?.trim()?.ifEmpty { null }
            val cleanTitle = rawTitle?.let { stripReleaseTags(it) }?.let { sanitizeTitle(it) }?.ifEmpty { null }
            return EpisodeParseResult("", 1, epNum, cleanTitle, EpisodeNamePattern.BARE_NUMBER)
        }

        return EpisodeParseResult(sanitizeTitle(baseName), 1, 1, null)
    }

    /** Release tags that never belong to a title: resolution, codec, real source names, audio. */
    internal val STRONG_RELEASE_TAG = Regex(
        "^(?:\\d{3,4}[pi]|x26[45]|h26[45]|hevc|av1|xvid|divx|10bit|8bit|webrip|webdl|bluray|bdrip|brrip|dvdrip|" +
            "hdtv|pdtv|remux|hdrip|aac\\d*|ac3|eac3|ddp?\\d*|dts\\w*|truehd|atmos)$",
        RegexOption.IGNORE_CASE
    )

    /** Words that are tags only at the end of what is left ("Movie WEB DL" but not "Charlotte's Web Story"). */
    internal val WEAK_RELEASE_TAG = Regex(
        "^(?:web|dl|rip|dvd|uhd|4k|8k|hdr\\d*|dv|dovi|sdr|amzn|nf|dsnp|hmax|atvp|repack|proper|multi|subbed|dubbed|" +
            "flac|mp3|opus|avc)$",
        RegexOption.IGNORE_CASE
    )

    /**
     * Cuts a scene-style name at its first release tag ("Pilot.720p.WEB-DL.x264-GRP" -> "Pilot",
     * "720p-VARYG" -> null). Returns null when nothing but tags is left; names without a strong tag are kept.
     */
    fun stripReleaseTags(raw: String): String? {
        val tokens = raw.split('.', ' ', '_', '-').filter { it.isNotEmpty() }
        val firstStrong = tokens.indexOfFirst { STRONG_RELEASE_TAG.matches(it) }
        if (firstStrong < 0) return raw.trim().ifEmpty { null }
        val kept = tokens.take(firstStrong).dropLastWhile { WEAK_RELEASE_TAG.matches(it) }
        return kept.joinToString(" ").trim().ifEmpty { null }
    }

    /** Whether [raw] has a resolution, codec, source or audio tag in it, as downloads do. */
    fun hasReleaseTag(raw: String): Boolean = raw.split('.', ' ', '_', '-', '[', ']', '(', ')').any { STRONG_RELEASE_TAG.matches(it) }

    fun sanitizeTitle(raw: String): String {
        return raw
            .replace('.', ' ')
            .replace('_', ' ')
            .replace('-', ' ')
            .replace('[', ' ')
            .replace(']', ' ')
            .replace('(', ' ')
            .replace(')', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
