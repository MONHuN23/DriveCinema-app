package com.drivecinema.app.core.naming

import com.drivecinema.app.core.metadata.FolderCheck
import com.drivecinema.app.core.metadata.FolderCheck.FileResult
import com.drivecinema.app.core.metadata.IdentificationDecision
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.MatchEvidence
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.metadata.SeriesFolderListing
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.ui.setup.SettingsLabels

/**
 * The naming helper's wording (Tasks R.2/R.3), the same on the phone, the TV and the desktop. Only words: every
 * name shown comes from R.1 ([NamingGuide], [FolderCheck]), never from a rule here.
 */
object NamingTexts {
    const val HELPER_TITLE = SettingsLabels.NAMING_HELPER
    const val CHECK_TITLE = SettingsLabels.NAMING_CHECK
    const val HELPER_SUPPORTING = "Folder and file names the app recognises"
    const val HELPER_INTRO = "Find a film or series, then copy its name."

    const val SERIES = "Series"
    const val FILMS = "Films"
    fun kindLabel(kind: NamingSearchKind) = if (kind == NamingSearchKind.SERIES) SERIES else FILMS
    const val SEARCH_HINT = "Type a title"
    const val SEARCHING = "Searching TMDB…"
    const val NEEDS_TMDB = "The naming helper needs TMDB, and this copy of DriveCinema has no TMDB key."
    const val TMDB_FAILED = "TMDB couldn't be reached. Check the internet connection and try again."
    const val RETRY = "Try again"
    fun noResults(query: String) = "TMDB has nothing called \"$query\"."
    const val NO_RESULTS_HELP = "Try fewer words, or switch between Series and Films."
    const val START_OVER = "Start over"
    const val ANIMATION = "Animation"
    const val LOADING = "Loading…"

    const val COPY = "Copy"
    /** The names of a season's episodes. */
    fun copyAll(count: Int) = "Copy all $count"
    const val COPIED = "Copied"

    // ---- The naming guide ----

    /** "Series/One Piece (Anime) (1999)/". */
    fun seriesFolderPath(folderName: String) = "${LibraryNames.SERIES_FOLDER}/$folderName/"

    const val FOUND = "DriveCinema finds this title"
    const val FROM_LIBRARY = "From your library"
    const val FROM_LIBRARY_HELP = "Names for a title you already have, without typing."
    const val RECENT = "Looked up recently"
    const val RECENT_HELP = "The last names you opened, ready to copy."
    const val HOW_BUILT = "How a name is built"
    const val WHERE = "Where it goes on Drive"
    const val IN_LIBRARY = "In your library it becomes"
    const val FILE_NAME = "File name"
    const val MATCH_TYPE = "Match the type of your own file."
    const val SEASON_FOLDER = "Season folder"

    // FEAT-019: the folders can be created on Drive.
    fun createTitle(count: Int) = if (count == 1) "Folder on Drive" else "Folders on Drive"
    const val CREATE = "Create on Drive"
    const val ALLOW_CREATE = "Allow and create"
    const val ALLOW_WAITING = "Waiting for your answer in the browser…"
    const val ALLOW_HELP = "Google asks for permission once, in your browser. If it says the app isn't verified, choose Advanced, " +
        "then Go to DriveCinema."
    const val CREATED = "Ready on Drive"
    const val OPEN_ON_DRIVE = "Open on Drive"
    const val FILM_FOLDER_HELP = "A folder for this film. Put your file in it; the file can have any name."
    const val SEASON_FOLDER_HELP = "Put the episodes in it, named as below. Folders you already have are used, not copied."
    fun createFailed(reason: String?) = "Couldn't create the folder. ${reason ?: "Check the internet connection and try again."}"
    const val EPISODE_FILES = "Episode files"

    /** On the PC: what other devices wait for. */
    fun askedFor(folders: Int) = "Your phone or TV asked for ${counted(folders, "folder")} on Drive"
    const val ASKED_FOR_HELP = "Google asks for permission once, in your browser."
    /** FEAT-028: to the bulk organizer's preview of the series' folder. */
    const val FIX_ON_DRIVE = "Fix on Drive"

    // FEAT-031: on the phone and the TV, whose folders the PC creates.
    const val ASK_CREATE = "Create +"
    fun createOnDrive(name: String) = "Create $name on Drive"
    /** "Create both", "Create all 5 seasons", or "Create the other 4" once one of them was asked for. */
    fun createSeasons(left: Int, of: Int) = if (left < of) "Create the other $left" else if (of == 2) "Create both" else "Create all $of seasons"
    fun wishWaiting(name: String?) = if (name == null) "Waiting for the PC" else "$name waits for the PC"
    fun wishReady(name: String?) = if (name == null) CREATED else "$name is ready on Drive"
    const val WISH_HELP = "Your PC makes it the next time DriveCinema runs there."
    const val WISH_FOLDERS_HELP = "Your PC makes the folders the next time DriveCinema runs there."
    const val WISH_NEEDS_SYNC = "Your PC hears about it through ${SettingsLabels.SYNC_WITH_MY_DEVICES}, which is off."
    const val OPEN_SETTINGS = "Open settings"
    const val CANCEL = "Cancel"

    /** Under the folder path: whether the sync's own search, given that name, finds the show. */
    fun folderCheck(findsShow: Boolean?): String? = when (findsShow) {
        true -> null
        // F-48: "Keep the year in the name" was wrong advice: the suggested name always has the year.
        false -> "Careful: with this folder name the app finds a different TMDB show, so these episode names may not be used."
        null -> "Couldn't check this folder name with TMDB."
    }

    const val LAYOUT_SHOW_SEASON = "Show's season"
    const val LAYOUT_ARC_FOLDER = "Arc as its own folder"
    const val LAYOUT_RUNNING_NUMBER = "Running numbers"

    fun layoutLabel(layout: NamingGuide.Layout) = when (layout) {
        NamingGuide.Layout.SHOW_SEASON -> LAYOUT_SHOW_SEASON
        NamingGuide.Layout.ARC_FOLDER -> LAYOUT_ARC_FOLDER
        NamingGuide.Layout.RUNNING_NUMBER -> LAYOUT_RUNNING_NUMBER
    }

    /** The layouts a season offers, the default first; one only: no chips. */
    fun layouts(section: NamingSeasonSection): List<NamingGuide.Layout> = buildList {
        add(NamingGuide.Layout.SHOW_SEASON)
        if (section.arcOffered) add(NamingGuide.Layout.ARC_FOLDER)
        if (section.runningNumbersOffered) add(NamingGuide.Layout.RUNNING_NUMBER)
    }

    /** "Season 2 · Thousand-Year Blood War", "Season 1", "Specials (Season 00)". */
    fun seasonTitle(season: Int, tmdbName: String?): String {
        if (season == 0) return "Specials (Season 00)"
        val name = tmdbName?.trim().orEmpty()
        return if (name.isEmpty() || name.equals("Season $season", ignoreCase = true)) "Season $season" else "Season $season · $name"
    }

    fun episodeCount(count: Int) = if (count == 1) "1 episode" else "$count episodes"

    fun noneOnDrive(count: Int) = "${episodeCount(count)}, none on Drive"

    /** "S02E14". */
    fun episodeCode(season: Int, episode: Int) =
        "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"

    /** What the user is asked about a file that isn't surely this episode. */
    fun episodeQuestion(asked: IdentificationDecision): String {
        val own = asked.episodes.firstOrNull()
        val seasons = asked.alternatives.map { it.seasonNumber }.distinct()
        val evidence = asked.evidence
        return when {
            MatchEvidence.EXTRA_VIDEO in evidence -> "Is this an episode, or only an extra?"
            MatchEvidence.AMBIGUOUS_SEASON in evidence && seasons.size == 2 -> "Season ${seasons[0]} or season ${seasons[1]}?"
            MatchEvidence.AMBIGUOUS_SEASON in evidence && seasons.size != 1 -> "Which season is this from?"
            MatchEvidence.SEASON_CONFLICT in evidence -> {
                val folder = asked.alternatives.firstOrNull { it.episodeNumber == own?.episodeNumber }
                if (folder == null) "The folder and the name say different seasons"
                else "The folder says season ${folder.seasonNumber}, the name says season ${own?.seasonNumber}"
            }
            MatchEvidence.TITLE_CONFLICT in evidence -> "The number and the title are of different episodes"
            MatchEvidence.CLUE_CONFLICT in evidence -> "The name and the file itself say different episodes"
            MatchEvidence.DUPLICATE_TARGET in evidence -> "More than one file is this episode"
            MatchEvidence.MULTI_EPISODE in evidence -> "Are these episodes in one file?"
            MatchEvidence.RUNTIME_CONFLICT in evidence -> "Is it this episode? The length doesn't fit"
            MatchEvidence.SPECIALS_INFERRED in evidence -> "Is it this special?"
            else -> PICK_EPISODE
        }
    }

    /** A row's first line: "E14 · The Blood Warfare · 2023-01-10". */
    fun episodeLine(episode: TmdbEpisode): String =
        listOfNotNull("E${episode.episodeNumber.toString().padStart(2, '0')}", episode.name.takeIf { it.isNotBlank() }, episode.airDate?.takeIf { it.isNotBlank() })
            .joinToString(" · ")

    const val CANT_READ = "The app can't read a name for this episode."

    /** Every file name of a season, one per line ("Copy all"). */
    fun guideCopy(table: NamingGuide.SeasonTable): String =
        table.rows.filter { it.readsBack }.joinToString("\n") { it.fileName }

    /** A season as the choice between seasons names it: "Season 2 (13)", "Specials (3)". */
    fun seasonChoice(season: Int, count: Int) = seasonName(season) + " ($count)"

    fun seasonName(season: Int) = if (season == 0) "Specials" else "Season $season"

    /** "1 file", "3 files". */
    fun counted(count: Int, what: String) = if (count == 1) "1 $what" else "$count ${what}s"

    /** "Night Harbour (2021)". */
    fun showName(show: TmdbMetadata) = show.title + show.year?.let { " ($it)" }.orEmpty()

    /** A recent path without the folder it goes in: what Copy puts on the clipboard. */
    fun nameOf(path: String) = path.removeSuffix("/").substringAfterLast('/')

    /** "Films/Ted (2012).mkv". */
    fun filmPath(plan: NamingGuide.FilmPlan) = filmPath(plan.fileName)

    fun filmPath(fileName: String) = "${LibraryNames.FILMS_FOLDER}/$fileName"

    // ---- The TV's results and names panel (UI task ui/tv-browse-naming) ----

    fun resultCount(count: Int) = if (count == 1) "1 result" else "$count results"

    /** "2003 · Series", "Film". */
    fun kindLine(year: Int?, kind: NamingSearchKind) =
        listOfNotNull(year?.toString(), if (kind == NamingSearchKind.SERIES) "Series" else "Film").joinToString(" · ")

    const val SERIES_FOLDER = "Series folder"
    /** The TV shows the names; copying needs a device with a clipboard. */
    const val TV_COPY = "To copy it, open Naming helper on your phone or PC."
    const val TV_LIBRARY_HELP = "Press OK on a title to see its folder and file names."
    fun tvResults(count: Int, kind: NamingSearchKind) = resultCount(count) + ". " +
        if (kind == NamingSearchKind.SERIES) "Pick one to see its folder and episode names." else "Pick one to see where it goes."
    fun phoneResults(count: Int, kind: NamingSearchKind) =
        if (kind == NamingSearchKind.SERIES) "$count series. Pick one to see its folder and episode names."
        else (if (count == 1) "1 film" else "$count films") + ". Put the file in your Films folder."

    fun filmCheck(plan: NamingGuide.FilmPlan): String? = when (plan.appFindsIt) {
        true -> null
        false -> "Careful: with this name the app finds another film" +
            (plan.appPicks?.let { " (${it.title}${it.year?.let { y -> ", $y" }.orEmpty()})" }.orEmpty()) + "."
        null -> "Couldn't check this name with TMDB."
    }

    // ---- The folder check ----

    const val ALL = "All"
    fun filterLabel(filter: NamingCheckFilter, ready: NamingCheckState.Ready) = when (filter) {
        NamingCheckFilter.ALL -> "$ALL ${ready.report.files.size}"
        NamingCheckFilter.PROBLEMS -> "Problems ${ready.problemCount}"
        NamingCheckFilter.MISSING -> "Missing ${ready.missingCount}"
    }
    const val FIX_FIRST = "Fix these first"
    const val FIX_HELP = "Rename them on Drive. DriveCinema changes nothing by itself."
    /** The PC renames them itself (FEAT-025). */
    const val FIX_NAMES = "Fix names…"
    const val FIX_NAMES_HELP = "You see every new name first. Nothing changes until you confirm."
    const val COPY_NEW_NAMES = "Copy all new names"
    const val RENAME_TO = "Rename to"
    const val MOVE_TO = "Move and rename to"
    const val NEEDS_NAME = "Needs a new name"
    const val TV_PICK = "Choose the episode on your phone or PC."
    fun filesOnDrive(count: Int) = if (count == 1) "1 file on Drive" else "$count files on Drive"

    /** "3 files, 4 missing", or "24 episodes, none on Drive"; [isLocal]: the check read a folder on the PC. */
    fun seasonSummary(season: NamingCheckSeason, isLocal: Boolean = false): String {
        if (!season.hasFiles) return if (isLocal) "${episodeCount(season.episodeCount)}, none on this PC" else noneOnDrive(season.episodeCount)
        val files = season.rows.count { it is NamingCheckRow.File }
        val missing = season.rows.count { it is NamingCheckRow.Missing }
        return (if (files == 1) "1 file" else "$files files") + if (missing > 0) ", $missing missing" else ""
    }
    const val NO_PROBLEMS = "No problems: the app recognises every file."
    const val NOTHING_MISSING = "No aired episode is missing."
    const val LOCAL_SERIES = "The naming check reads Drive folders, and this series is in a folder on a device. " +
        "Settings → ${SettingsLabels.NAMING_HELPER} shows the names to use."
    const val DRIVE_FAILED = "Couldn't read this series' folder on Drive. Check the internet connection and try again."
    const val LOCAL_FAILED = "Couldn't read this series' folder on this PC. Check that its drive is connected and try again."
    fun noShow(folderName: String) = "TMDB finds no show for the folder name \"$folderName\". Name the folder after " +
        "the show, with its year, as the naming helper shows."
    const val PICK_EPISODE = "Which episode is this?"
    const val PICK_INTRO = "Pick the episode this file is; its name to use is shown on the file's row."
    const val CLEAR_PICK = "Not this one"
    const val CHANGE_PICK = "Change episode"

    /** A file's path in the series folder: "Season 01/Breaking Bad S01E01.mkv". */
    fun filePath(file: SeriesFolderListing.ListedFile) = (file.seasonFolderName?.let { "$it/" } ?: "") + file.name

    fun suggestionPath(suggestion: FolderCheck.Suggestion) = (suggestion.seasonFolder?.let { "$it/" } ?: "") + suggestion.fileName

    /** A row's status word. */
    fun status(result: FileResult): String = when (result) {
        is FileResult.Matched -> "Recognised"
        is FileResult.NotRecognised -> "Not recognised"
        is FileResult.Duplicate -> "Two files for one episode"
        is FileResult.SeasonMismatch -> "Folder and file disagree"
    }

    const val MISSING_STATUS = "Not on Drive"
    const val LOCAL_MISSING_STATUS = "Not on this PC"

    /** Why a file is a problem, in one sentence. */
    fun reason(result: FileResult): String? = when (result) {
        is FileResult.Matched -> null
        is FileResult.NotRecognised -> when (result.reason) {
            FolderCheck.Reason.NO_EPISODE_NUMBER -> "No episode number in the name, so the app reads it as episode 1."
            FolderCheck.Reason.SEASON_FOLDER_WITHOUT_NUMBER ->
                "The folder \"${result.file.seasonFolderName}\" has no season number, so the app reads it as season 1."
            FolderCheck.Reason.NOT_ON_TMDB ->
                "The app reads it as ${episodeCode(result.key.season, result.key.episode)}, and TMDB has no such episode."
        }
        is FileResult.Duplicate -> "Another file is also ${episodeCode(result.episode.seasonNumber, result.episode.episodeNumber)}: " +
            result.otherFiles.joinToString(", ") { filePath(it) } + "."
        is FileResult.SeasonMismatch -> "The folder says season ${result.key.season}, the file says season " +
            "${result.fileSays}. The folder wins."
    }

    /** The label of a problem's new name and the name; the folder too when the file has to move. */
    fun newName(suggestion: FolderCheck.Suggestion, file: SeriesFolderListing.ListedFile): Pair<String, String> =
        if (suggestion.inPlace(file)) RENAME_TO to suggestion.fileName else MOVE_TO to suggestionPath(suggestion)

    /** "1. Low Water". */
    fun numberedEpisode(episode: TmdbEpisode) = "${episode.episodeNumber}. ${episode.name}"

    /** Every rename the check suggests (the user's picks too), "old → new", one per line (desktop "Copy all"). */
    fun renameList(ready: NamingCheckState.Ready): String =
        ready.report.files.mapNotNull { result ->
            ready.suggestionFor(result)?.let { "${filePath(result.file)} → ${suggestionPath(it)}" }
        }.joinToString("\n")
}
