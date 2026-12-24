package com.drivecinema.desktop.importer

import com.drivecinema.app.core.metadata.EpisodeNamePattern
import com.drivecinema.app.core.metadata.FilmLayout
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.MediaFilenameParser
import com.drivecinema.app.core.metadata.SeriesLayout
import com.drivecinema.app.core.model.DriveFolder
import java.nio.file.Path
import kotlin.io.path.name

/** What kind of media the user keeps in a local import folder (Task I.1). */
enum class ImportFolderKind { MOVIES, SERIES }

sealed interface ImportTarget {
    /**
     * Upload [fileName] into this folder path under the Drive library root, e.g. `["Films"]` or
     * `["Series", "Ted (2024)", "Season 01"]`. The file keeps its local name.
     */
    data class Upload(val folderPath: List<String>, val fileName: String) : ImportTarget

    /**
     * Not uploaded: shown on the "needs review" list with the reason. [canRecognize]: it has a download's name, and
     * [DownloadRecognizer] may tell what it is.
     */
    data class NeedsReview(val reason: String, val canRecognize: Boolean = false) : ImportTarget
}

/**
 * Task I.1, identification: where a finished local file goes on Drive, read with the crawlers' own rules
 * ([FilmLayout], [SeriesLayout], IMP-008): films into `Films/`, episodes into `Series/<Show>/Season NN/`.
 * Only for names in the library's own style; a download's name says neither the film nor the show for sure
 * ([ImportTarget.NeedsReview.canRecognize]). Anything else goes to "needs review" instead of a guessed folder.
 */
object ImportTargetResolver {
    const val FILMS_FOLDER = LibraryNames.FILMS_FOLDER
    const val SERIES_FOLDER = LibraryNames.SERIES_FOLDER

    /** [videosBeside]: the names of all videos in [file]'s folder, which tell what a number in its name means. */
    fun resolve(kind: ImportFolderKind, root: Path, file: Path, videosBeside: Collection<String> = emptyList()): ImportTarget {
        val parts = root.relativize(file).map { it.name }
        val fileName = parts.lastOrNull() ?: return ImportTarget.NeedsReview("Not inside the import folder.")
        if (parts.any { it == ".." }) return ImportTarget.NeedsReview("Not inside the import folder.")
        if (!ImportFileRules.isCandidate(fileName)) return ImportTarget.NeedsReview("Not a video file.")
        val marked = MediaFilenameParser.parseMarkedEpisode(fileName)
        val names = (videosBeside + fileName).distinct()
        return when (kind) {
            ImportFolderKind.MOVIES ->
                // Same rule as the crawler: "Show.S01E04" is an episode wherever it is.
                if (marked != null) looseEpisode()
                else film(parts.getOrNull(parts.size - 2), fileName, names)
            ImportFolderKind.SERIES -> when {
                parts.size == 1 -> if (marked != null) looseEpisode()
                else ImportTarget.NeedsReview("Put it in a folder named after the show, or name it like \"Show.S01E02\".")
                // BUG-026: such a folder never names a show. "24" does.
                MediaFilenameParser.isReleaseFolder(parts[0]) || MediaFilenameParser.isSeasonFolder(parts[0]) && parts[0].any { it.isLetter() } ->
                    ImportTarget.NeedsReview("\"${parts[0]}\" isn't a show's name. Put it in a folder named after the show.", canRecognize = true)
                parts.size == 2 -> episodeInFolder(parts[0], null, fileName, names)
                parts.size == 3 ->
                    if (MediaFilenameParser.parseSeasonFolderOrNull(parts[1]) != null) episodeInFolder(parts[0], parts[1], fileName, names)
                    else ImportTarget.NeedsReview("\"${parts[1]}\" is not a season folder (Season 1, S01).")
                else -> ImportTarget.NeedsReview("Too many folders: use Show/Season NN/episode.")
            }
        }
    }

    private fun looseEpisode() = ImportTarget.NeedsReview("Put it in a folder named after the show.", canRecognize = true)

    /** A film named only by its folder ("Inception (2010)/movie.mkv") takes the folder along. */
    private fun film(folder: String?, fileName: String, names: List<String>): ImportTarget {
        val read = FilmLayout.read(folder, names).getValue(fileName)
        return when {
            folder != null && read != MediaFilenameParser.parseMovie(fileName) -> ImportTarget.Upload(listOf(FILMS_FOLDER, folder.trim()), fileName)
            FilmLayout.isNamed(fileName.substringBeforeLast('.')) -> ImportTarget.Upload(listOf(FILMS_FOLDER), fileName)
            else -> ImportTarget.NeedsReview("Name it like \"Title (Year)\".", canRecognize = true)
        }
    }

    private fun episodeInFolder(show: String, seasonFolder: String?, fileName: String, names: List<String>): ImportTarget {
        val key = SeriesLayout.episodeKeys(seasonFolder, names, MediaFilenameParser.parseFolder(show).cleanTitle).getValue(fileName)
        if (key.pattern == EpisodeNamePattern.NONE) return ImportTarget.NeedsReview("No episode number (S01E02) in the file name.")
        return episode(show, key.season, fileName)
    }

    /** The Drive folder name for a season: "Season 01". */
    fun seasonFolderName(season: Int): String = "Season %02d".format(season)

    private fun episode(show: String, season: Int, fileName: String): ImportTarget {
        val showFolder = show.trim()
        if (showFolder.isEmpty()) return ImportTarget.NeedsReview("No show name.")
        return ImportTarget.Upload(listOf(SERIES_FOLDER, showFolder, seasonFolderName(season)), fileName)
    }
}

/** Result of looking for an existing Drive folder before creating one (existing folders are never renamed or moved). */
sealed interface FolderMatch {
    data class Existing(val folder: DriveFolder) : FolderMatch
    /** No folder fits; it would be created (only with the approved write scope). */
    data object Missing : FolderMatch
    /** More than one folder fits and none has the exact name: needs review, nothing is created. */
    data class Ambiguous(val candidates: List<DriveFolder>) : FolderMatch
}

object DriveFolderMatcher {

    /**
     * A show folder: the same name (case and spacing ignored); else the same title and year ("Ted 2024" = "Ted (2024)");
     * else the same title where only one side has a year ("Westworld" = "Westworld (2016)": episodes named
     * "Westworld.S02E01" carry no year). Two different years never match ("Ted (1990)" ≠ "Ted (2024)").
     */
    fun matchShow(wanted: String, existing: List<DriveFolder>): FolderMatch {
        val folders = existing.filter { it.isFolder }
        folders.filter { normalize(it.name) == normalize(wanted) }.let { exact -> pick(exact)?.let { return it } }
        val wantedShow = MediaFilenameParser.parseFolder(wanted)
        val sameTitle = folders.map { it to MediaFilenameParser.parseFolder(it.name) }
            .filter { (_, parsed) -> parsed.cleanTitle.equals(wantedShow.cleanTitle, ignoreCase = true) }
        pick(sameTitle.filter { (_, parsed) -> parsed.year == wantedShow.year }.map { it.first })?.let { return it }
        val oneYearMissing = sameTitle.filter { (_, parsed) -> parsed.year == null || wantedShow.year == null }.map { it.first }
        return pick(oneYearMissing) ?: FolderMatch.Missing
    }

    /** A season folder: the exact "Season NN" name, else any folder with that season number ("Season 1", "S01"). */
    fun matchSeason(season: Int, existing: List<DriveFolder>): FolderMatch {
        val folders = existing.filter { it.isFolder }
        folders.filter { normalize(it.name) == normalize(ImportTargetResolver.seasonFolderName(season)) }
            .let { exact -> pick(exact)?.let { return it } }
        return pick(folders.filter { MediaFilenameParser.parseSeasonFolderOrNull(it.name) == season }) ?: FolderMatch.Missing
    }

    private fun pick(matches: List<DriveFolder>): FolderMatch? = when (matches.size) {
        0 -> null
        1 -> FolderMatch.Existing(matches.single())
        else -> FolderMatch.Ambiguous(matches)
    }

    private fun normalize(name: String): String = name.trim().replace(Regex("""\s+"""), " ").lowercase()
}
