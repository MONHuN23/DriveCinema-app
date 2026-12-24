package com.drivecinema.app.core.metadata

/**
 * Which name a film is read from, its file's or its folder's (FEAT-020), used by the Drive crawl and the local-folder
 * crawl. A folder named "Title (Year)" that holds one film names it, whatever the file is called. The file's own name
 * is used everywhere else: for a file named "Title (Year)" itself, and in a folder with different films ("Marvel (2008)").
 */
object FilmLayout {

    /** "Ted (2012)", "Ted (2012) [1080p]": the year in brackets. "Films 2024" or "Best of 2020" is a folder of films. */
    private val NAMED = Regex("""^.+[(\[](?:19|20)\d{2}[)\]](?:\s+[\[({][^\])}]*[\])}])*\s*$""")

    /** Whether [name], a folder's or a file's without its extension, is "Title (Year)" in the library's own style. */
    fun isNamed(name: String): Boolean = NAMED.matches(name)

    /** How each of [fileNames], all the videos directly in the folder [folderName], is read; null: the folder can't name a film. */
    fun read(folderName: String?, fileNames: List<String>): Map<String, MovieParseResult> {
        val own = fileNames.associateWith { MediaFilenameParser.parseMovie(it) }
        if (folderName == null || !isNamed(folderName)) return own
        val folder = MediaFilenameParser.parseFolder(folderName).takeIf { it.year != null && it.cleanTitle.isNotEmpty() } ?: return own
        // A sample keeps its own name and doesn't make the folder one of several films.
        val films = own.filterKeys { !ExtraVideos.isExtra(it, folderName) }
        val oneFilm = films.values.distinctBy { it.cleanTitle.lowercase() }.size == 1 &&
            films.values.mapNotNull { it.year }.distinct().size <= 1 &&
            films.keys.none { MediaFilenameParser.parseMarkedEpisode(it) != null }
        if (!oneFilm) return own
        return own.mapValues { (name, parsed) ->
            if (name in films && !isNamed(name.substringBeforeLast('.'))) folder else parsed
        }
    }
}
