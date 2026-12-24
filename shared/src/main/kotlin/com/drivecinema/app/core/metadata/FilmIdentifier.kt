package com.drivecinema.app.core.metadata

/** Why a film isn't taken for sure. */
enum class FilmDoubt {
    /** Neither the file nor its folder has a title and a year. */
    NO_YEAR,
    /** TMDB has no film with that title from that year. */
    NOT_FOUND,
    /** TMDB has several. */
    SEVERAL,
    /** The file is more than 20% longer or shorter than the film. */
    LENGTH,
    /** The app wouldn't read the new name as this film. */
    UNREADABLE
}

data class FilmIdentification(
    /** The film, when it may be named without a question. */
    val film: TmdbMetadata?,
    /** Why not; null for a sure film. */
    val doubt: FilmDoubt?,
    /** What it may be instead, the best first. */
    val candidates: List<TmdbMetadata> = emptyList()
)

/**
 * Tells which film a download is (FEAT-029). Sure only when the title in the file's name, or in its folder's, is exactly
 * the English, Hungarian or original title of one single TMDB film of that year, and the length fits as far as it is
 * known (docs/research/local-folders-and-upload.md §5). Asks only TMDB; renames nothing.
 */
class FilmIdentifier(private val tmdb: TmdbClient) {

    /**
     * [folderName]: the download's own folder; null for a file outside one. Fails when TMDB can't be asked: "not found"
     * must not mean "offline".
     */
    suspend fun identify(fileName: String, folderName: String?, durationSeconds: Int?): Result<FilmIdentification> = runCatching {
        if (!tmdb.hasApiKey()) throw IllegalStateException("TMDB API key is not configured")
        val own = MediaFilenameParser.parseMovie(fileName)
        val folder = folderName?.let { MediaFilenameParser.parseFolder(it) }?.takeIf { it.year != null && (own.year == null || own.year == it.year) }
        val readings = listOfNotNull(own.takeIf { it.year != null }, folder).filter { it.cleanTitle.isNotEmpty() }.distinctBy { titleKey(it.cleanTitle) }
        val searches = readings.map { search(it.cleanTitle, it.year) }
        for ((reading, found) in readings.zip(searches)) {
            val exact = found.filter { it.fits(reading) }.map { it.film }
            if (exact.size == 1) return@runCatching check(exact.single(), fileName, durationSeconds)
            if (exact.size > 1) return@runCatching FilmIdentification(null, FilmDoubt.SEVERAL, exact.take(MAX_CANDIDATES))
        }
        val near = searches.flatten().ifEmpty {
            (readings.ifEmpty { listOf(own) }).filter { it.cleanTitle.isNotEmpty() }.flatMap { reading ->
                search(reading.cleanTitle, null).sortedByDescending { titleKey(reading.cleanTitle) in it.titles }
            }
        }
        FilmIdentification(null, if (readings.isEmpty()) FilmDoubt.NO_YEAR else FilmDoubt.NOT_FOUND, near.map { it.film }.distinctBy { it.tmdbId }.take(MAX_CANDIDATES))
    }

    private class Found(val film: TmdbMetadata, val titles: Set<String>) {
        // Its release date's own year: a film without one gets the searched year.
        fun fits(reading: MovieParseResult) = titleKey(reading.cleanTitle) in titles && film.releaseDate?.take(4)?.toIntOrNull() == reading.year
    }

    private suspend fun search(title: String, year: Int?): List<Found> {
        val english = tmdb.searchMovieCandidates(title, year).getOrThrow()
        val hungarian = tmdb.searchMovieCandidates(title, year, EpisodeTitleMatcher.HUNGARIAN_CODE).getOrThrow().associateBy { it.tmdbId }
        return (english + hungarian.values).distinctBy { it.tmdbId }.map { film ->
            Found(film, listOfNotNull(film.title, film.originalTitle, hungarian[film.tmdbId]?.title).map { titleKey(it) }.toSet())
        }
    }

    private suspend fun check(film: TmdbMetadata, fileName: String, durationSeconds: Int?): FilmIdentification {
        val runtime = durationSeconds?.let { tmdb.getMovieDetails(film.tmdbId).getOrThrow().runtimeSeconds }
        val doubt = when {
            runtime != null && Math.abs(durationSeconds - runtime) > runtime * LENGTH_FITS -> FilmDoubt.LENGTH
            !isReadBack(film, fileName) -> FilmDoubt.UNREADABLE
            else -> return FilmIdentification(film, null)
        }
        return FilmIdentification(null, doubt, listOf(film))
    }

    private fun isReadBack(film: TmdbMetadata, fileName: String): Boolean {
        val name = nameFor(film, fileName)
        val read = FilmLayout.read(null, listOf(name)).getValue(name)
        return read.year == film.year && titleKey(read.cleanTitle) == titleKey(film.title)
    }

    companion object {
        private const val LENGTH_FITS = 0.20
        private const val MAX_CANDIDATES = 4

        /** "Jumanji The Next Level (2019).mkv" for [film]; the extension stays [fileName]'s. */
        fun nameFor(film: TmdbMetadata, fileName: String): String =
            LibraryNames.filmFile(film.title, film.year, LibraryNames.extensionOf(fileName)?.lowercase() ?: "mkv")

        /** Case, accents and punctuation don't matter; unlike for episodes, articles do ("Ring", "The Ring"). */
        fun titleKey(title: String): String = TmdbSeriesMatcher.normalize(EpisodeTitleMatcher.fold(title))
    }
}
