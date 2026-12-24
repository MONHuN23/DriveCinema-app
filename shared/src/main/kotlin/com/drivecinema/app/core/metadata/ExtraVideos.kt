package com.drivecinema.app.core.metadata

/**
 * Samples and trailers that come with a download (BUG-027): neither a film nor an episode. The one rule of the import
 * folders and of both crawlers. The word has to stand where a release puts it, so a title that has it still counts:
 * "Film.2019.1080p-GRP.Sample.mkv", "sample-film.mkv" and "Film-trailer.mkv" are extras; "The Sample (2010).mkv",
 * "Trailer Park Boys S01E01.mkv" and an episode called "The Sample" aren't.
 */
object ExtraVideos {
    private const val WORDS = "(?:sample|trailer)"
    private val FOLDER = Regex("""\s*(?:samples?|trailers?)\s*""", RegexOption.IGNORE_CASE)
    private val WORD = Regex("""(?<![\p{L}\d])$WORDS(?![\p{L}\d])""", RegexOption.IGNORE_CASE)

    /** "sample.mkv", "trailer 2.mkv"; "sample-film.mkv", "sample.cal.bdrip.mkv"; "film-sample.mkv", "film.720p.sample.mkv". */
    private val PLACED = Regex("""$WORDS[ ._\-]*\d*|sample[._\-].*|.*\S[._\-]$WORDS\d*""", RegexOption.IGNORE_CASE)

    /** What follows the episode's number: the word alone, or as a tag at the end ("1080p-GRP.sample", "GRP-sample"). */
    private val AFTER_EPISODE = Regex("""[ ._\-]*$WORDS|.*\S-$WORDS""", RegexOption.IGNORE_CASE)
    private val EPISODE = Regex("""(?<![\p{L}\d])(?:s\d{1,2}[ ._\-]*e\d{1,4}|\d{1,2}x\d{1,4})(?!\d)""", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("""(?<!\d)(?:19|20)\d{2}(?!\d)""")

    /** [folderName]: the folder [fileName] is directly in; null for the library's own folders. */
    fun isExtra(fileName: String, folderName: String? = null): Boolean {
        if (folderName != null && FOLDER.matches(folderName)) return true
        val name = fileName.substringBeforeLast('.')
        if (!WORD.containsMatchIn(name)) return false
        EPISODE.find(name)?.let { marker ->
            val after = name.substring(marker.range.last + 1)
            // "S01E04.The.Sample.1080p" is a title, "S01E04.1080p.sample-GRP" isn't.
            val words = after.split('.', ' ', '_', '-')
            val tag = words.indexOfFirst { MediaFilenameParser.STRONG_RELEASE_TAG.matches(it) }
            return AFTER_EPISODE.matches(after) || tag >= 0 && words.drop(tag).any { WORD.matches(it) }
        }
        // The title is what is before the last year, as the parser reads it.
        YEAR.findAll(name).lastOrNull { it.range.first > 0 }?.let { return WORD.containsMatchIn(name.substring(it.range.last + 1)) }
        // "Sample (2019)/Sample.mkv" is that film.
        if (folderName != null && WORD.containsMatchIn(MediaFilenameParser.parseFolder(folderName).cleanTitle)) return false
        return PLACED.matches(name)
    }
}
