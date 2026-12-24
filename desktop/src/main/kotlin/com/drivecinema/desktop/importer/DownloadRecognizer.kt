package com.drivecinema.desktop.importer

import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.metadata.CachedTmdbEpisodeSource
import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.ContainerHeaderReader
import com.drivecinema.app.core.metadata.ContainerInfo
import com.drivecinema.app.core.metadata.EpisodeIdentifier
import com.drivecinema.app.core.metadata.EpisodeTitleMatcher
import com.drivecinema.app.core.metadata.FilmDoubt
import com.drivecinema.app.core.metadata.FilmIdentifier
import com.drivecinema.app.core.metadata.FilmIdentifier.Companion.titleKey
import com.drivecinema.app.core.metadata.IdentificationDecision
import com.drivecinema.app.core.metadata.IdentifyBatchOptions
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.MediaFilenameParser
import com.drivecinema.app.core.metadata.MovieParseResult
import com.drivecinema.app.core.metadata.SeriesFolderSearch
import com.drivecinema.app.core.metadata.TmdbClient
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.metadata.TmdbSeriesResult
import com.drivecinema.app.core.model.DriveFolder
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.desktop.naming.LocalByteRangeReader
import com.drivecinema.desktop.naming.LocalSeriesFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.name

sealed interface Recognition {
    /** Uploads by itself: [folderPath] ("Series/Ted (2024)/Season 01") and [fileName] on Drive. */
    data class Sure(val folderPath: String, val fileName: String, val posterPath: String? = null) : Recognition
    data class Unsure(val question: ImportQuestion) : Recognition
    /** TMDB or Drive couldn't be asked: nothing is known, and nothing is guessed. */
    data object Unreachable : Recognition
}

/**
 * Tells which film or episode a download is, and its name in the library (FEAT-029), by the strict rule of
 * docs/research/local-folders-and-upload.md §5: [FilmIdentifier] for films; for episodes the show must be certain (its
 * folder is in the library already, or TMDB has exactly one show with that title, or the user said so) and
 * [EpisodeIdentifier] sure. Reads names and headers only; the local files stay as they are.
 */
class DownloadRecognizer(
    private val tmdb: TmdbClient,
    private val answers: ImportAnswers,
    private val readHeader: (Path) -> ContainerInfo? = ::headerOf,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private class Show(val choice: ShowChoice, val details: TmdbMetadata) {
        /** "Echo" of "Echo (Anime) (2024)": the files' names start with it. */
        val fileTitle = MediaFilenameParser.parseFolder(choice.folderName).cleanTitle
    }

    /** What TMDB said, for the files of one download; asked again later, since new episodes come. */
    private inner class Asked(val at: Long) {
        val episodes = CachedTmdbEpisodeSource(tmdb)
        val shows = HashMap<String, Show>()
    }

    private val lock = Mutex()
    private var asked = Asked(Long.MIN_VALUE)

    /** [showsOnDrive]: the names of the library's show folders on Drive; only asked for an episode. */
    suspend fun recognize(kind: ImportFolderKind, root: Path, file: Path, showsOnDrive: () -> List<String>): Recognition = lock.withLock {
        withContext(ioDispatcher) {
            if (asked.at == Long.MIN_VALUE || clock() - asked.at > KEPT_MS) asked = Asked(clock())
            try {
                if (kind == ImportFolderKind.MOVIES && MediaFilenameParser.parseMarkedEpisode(file.name) == null) film(root, file)
                else episode(kind, root, file, showsOnDrive)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "\"${file.name}\" couldn't be looked up: ${e.message}")
                Recognition.Unreachable
            }
        }
    }

    private suspend fun film(root: Path, file: Path): Recognition {
        val folder = ImportFileRules.downloadFolder(root, file)
        val seconds = readHeader(file)?.durationSeconds
        val found = FilmIdentifier(tmdb).identify(file.name, folder?.name, seconds).getOrThrow()
        val film = found.film
        // One film's own folder, unlike "Crime": which of its videos is the film?
        val others = folder != null && (MediaFilenameParser.isReleaseFolder(folder.name) || MediaFilenameParser.parseFolder(folder.name).year != null) &&
            ImportFileRules.videosBelow(folder).size > 1
        if (film != null && !others) return Recognition.Sure(LibraryNames.FILMS_FOLDER, FilmIdentifier.nameFor(film, file.name), film.posterPath)
        val candidates = listOfNotNull(film) + found.candidates
        val only = candidates.singleOrNull()
        val question = ImportQuestion("Which film is this?", candidates.map { filmAnswer(it, file.name) })
        return Recognition.Unsure(when (found.doubt) {
            null -> question.isIt(only!!).copy(note = "There are several videos in this download.")
            FilmDoubt.LENGTH -> question.isIt(only!!).copy(fileSeconds = seconds, filmSeconds = runtimeOf(only))
            // The same title and year: the length tells them apart.
            FilmDoubt.SEVERAL -> question.copy(
                title = "Which ${candidates.first().title} is this?", note = severalNote(candidates),
                answers = candidates.map { film -> filmAnswer(film, file.name, runtimeOf(film)) }
            )
            else -> if (candidates.isEmpty()) question.copy(note = "TMDB has no film with this name.") else question
        })
    }

    /** "Two films from 2018 have this title." */
    private fun severalNote(films: List<TmdbMetadata>): String {
        val year = films.map { it.year }.distinct().singleOrNull()?.let { " from $it" }.orEmpty()
        return "${if (films.size == 2) "Two" else films.size} films$year have this title."
    }

    private fun ImportQuestion.isIt(film: TmdbMetadata) =
        copy(title = "Is this really ${film.title}?", posterPath = film.posterPath, answers = answers.map { it.copy(label = "Yes, it's ${film.title}") })

    private fun filmAnswer(film: TmdbMetadata, fileName: String, seconds: Int? = null) = ImportAnswer(
        film.title, LibraryNames.FILMS_FOLDER, FilmIdentifier.nameFor(film, fileName),
        note = listOfNotNull(film.year?.toString(), seconds?.let { "${it / 60} min" }).joinToString(" · ").ifEmpty { null }, posterPath = film.posterPath
    )

    private suspend fun runtimeOf(film: TmdbMetadata) = tmdb.getMovieDetails(film.tmdbId).getOrNull()?.runtimeSeconds

    private fun showAnswer(show: ShowChoice, posterPath: String?) = ImportAnswer(show.title, show = show, note = show.year?.toString(), posterPath = posterPath)

    /**
     * What "Choose…" offers for [question] about [fileName]: films or shows called [query] (while it is empty, the
     * others with the file's own title), or every episode of the question's show, whatever [query] says. Throws when
     * TMDB can't be asked.
     */
    suspend fun search(question: ImportQuestion, fileName: String, query: String): List<ImportAnswer> = withContext(ioDispatcher) {
        val show = question.show
        if (show != null) return@withContext episodesOf(show, fileName)
        val title = query.trim().ifEmpty {
            if (question.asksShow) MediaFilenameParser.parseMarkedEpisode(fileName)?.let { MediaFilenameParser.parseFolder(it.cleanShowName).cleanTitle }.orEmpty()
            else MediaFilenameParser.parseMovie(fileName).cleanTitle
        }
        val found = when {
            title.isEmpty() -> emptyList()
            question.asksShow -> tmdb.searchSeriesCandidates(title).getOrThrow().let { found -> found.map { showAnswer(choiceOf(it, found), it.metadata.posterPath) } }
            else -> tmdb.searchMovieCandidates(title).getOrThrow().map { filmAnswer(it, fileName) }
        }
        if (query.isNotBlank()) found else found.filter { other -> question.answers.none { it.show?.tmdbId == other.show?.tmdbId && it.fileName == other.fileName } }
    }

    private suspend fun episodesOf(choice: ShowChoice, fileName: String): List<ImportAnswer> = coroutineScope {
        val show = Show(choice, tmdb.getTvDetails(choice.tmdbId).getOrThrow())
        val own = MediaFilenameParser.parseMarkedEpisode(fileName)?.season
        val seasons = tmdb.seasons(choice.tmdbId).getOrThrow()
        // The file's own season first, then the specials.
        seasons.sortedBy { it.seasonNumber }.sortedBy { if (it.seasonNumber == own) 0 else if (it.seasonNumber == 0) 1 else 2 }
            .map { season -> async { tmdb.getSeasonEpisodes(choice.tmdbId, season.seasonNumber).getOrThrow().map { episodeAnswer(show, it, fileName, season.posterPath) } } }
            .awaitAll().flatten()
    }

    private fun episodeAnswer(show: Show, episode: TmdbEpisode, fileName: String, posterPath: String?) = ImportAnswer(
        labelOf(listOf(episode)), "${LibraryNames.SERIES_FOLDER}/${show.choice.folderName}/${LibraryNames.seasonFolder(episode.seasonNumber)}",
        LibraryNames.episodeFile(show.fileTitle, episode.seasonNumber, episode.episodeNumber, LibraryNames.extensionOf(fileName)?.lowercase() ?: "mkv"),
        note = episode.name, posterPath = posterPath ?: show.details.posterPath
    )

    private suspend fun episode(kind: ImportFolderKind, root: Path, file: Path, showsOnDrive: () -> List<String>): Recognition {
        val folder = ImportFileRules.downloadFolder(root, file)?.takeIf { MediaFilenameParser.isReleaseFolder(it.name) }
        // The folder and the file may each say the show; what only one of them says ("cal.s01e01.mkv") is enough.
        val titles = listOfNotNull(
            folder?.let { MediaFilenameParser.parseReleaseFolder(it.name) },
            MediaFilenameParser.parseMarkedEpisode(file.name)?.let { MediaFilenameParser.parseFolder(it.cleanShowName) }
        ).filter { it.cleanTitle.isNotEmpty() }.distinctBy { titleKey(it.cleanTitle) }
        // Without a name the answer counts only for this folder's videos.
        val showKey = titles.firstOrNull()?.let(::keyOf) ?: "path ${folder ?: file.parent.takeIf { it != root } ?: file}"
        val ownShows = if (kind == ImportFolderKind.SERIES) showFoldersIn(root) else emptyList()
        val candidates = mutableListOf<ImportAnswer>()
        // What the user said counts, also when the folder's and the file's titles are two shows.
        val shows = toldShow(showKey)?.let { listOf(it) }
            ?: titles.mapNotNull { findShow(it, showsOnDrive, ownShows, candidates) }.distinctBy { it.choice.tmdbId }
        val show = shows.singleOrNull() ?: return (shows.map { showAnswer(it.choice, it.details.posterPath) } + candidates).distinctBy { it.show?.tmdbId }.take(MAX_ANSWERS).let { found ->
            val title = titles.firstOrNull()?.cleanTitle
            Recognition.Unsure(ImportQuestion(
                if (found.isEmpty() || title == null) "Which series is this?" else "Which $title is this?", found, showKey,
                note = if (found.isEmpty() && title != null) "TMDB has no series called \"$title\"." else null
            ))
        }

        val header = readHeader(file)
        val files = videosWith(file, folder).map { if (it.id == file.toString()) it.copy(container = header, durationSeconds = header?.durationSeconds) else it }
        val options = IdentifyBatchOptions(
            season = folder?.name?.takeIf { !SEVERAL_SEASONS.containsMatchIn(it) }?.let { MediaFilenameParser.parseSeasonFolderOrNull(it) },
            folderTitle = show.fileTitle,
            otherTitles = titles.map { it.cleanTitle }
        )
        suspend fun decide(picked: List<TmdbEpisode>? = null): IdentificationDecision =
            EpisodeIdentifier(asked.episodes).identify(show.details, files, options.copy(picks = picked?.let { mapOf(file.toString() to it) }.orEmpty()))
                .getOrThrow().decisions.first { it.file.id == file.toString() }

        val decision = decide()
        val place = placeOf(show, decision)
        if (decision.autoChecked && place != null) return place
        val maybe = (listOf(decision.episodes).filter { it.isNotEmpty() } + decision.alternatives.map { listOf(it) }).ifEmpty { specialsNear(show, file).map { listOf(it) } }
        val posters = asked.episodes.seasons(show.choice.tmdbId).getOrThrow().associate { it.seasonNumber to it.posterPath }
        val title = NamingTexts.episodeQuestion(decision)
        val question = ImportQuestion(
            if (title == NamingTexts.PICK_EPISODE) "Which episode of ${show.choice.title} is this?" else title,
            maybe.take(MAX_ANSWERS).mapNotNull { episodes ->
                placeOf(show, decide(episodes))?.let {
                    val poster = posters[episodes.first().seasonNumber] ?: show.details.posterPath
                    ImportAnswer(labelOf(episodes), it.folderPath, it.fileName, note = episodes.joinToString(" / ") { episode -> episode.name }, posterPath = poster)
                }
            }, showKey, posterPath = show.details.posterPath, show = show.choice
        )
        return Recognition.Unsure(missingEpisode(show, file, decision, question) ?: question)
    }

    private fun placeOf(show: Show, decision: IdentificationDecision): Recognition.Sure? {
        val target = decision.target ?: return null
        val season = target.seasonFolder ?: return null
        return Recognition.Sure("${LibraryNames.SERIES_FOLDER}/${show.choice.folderName}/$season", target.fileName, show.details.posterPath)
    }

    private fun labelOf(episodes: List<TmdbEpisode>) =
        episodes.joinToString(" / ") { if (it.seasonNumber == 0) "Special ${it.episodeNumber}" else NamingTexts.episodeCode(it.seasonNumber, it.episodeNumber) }

    /** The show the user chose for [key]. */
    private suspend fun toldShow(key: String): Show? {
        val told = answers.show(key) ?: return null
        // Not under the key alone: the user may take the answer back.
        return asked.shows["told $key"]?.takeIf { it.choice == told } ?: Show(told, tmdb.getTvDetails(told.tmdbId).getOrThrow()).also { asked.shows["told $key"] = it }
    }

    /** The show when it is certain; else what it may be is added to [candidates]. */
    private suspend fun findShow(title: MovieParseResult, showsOnDrive: () -> List<String>, ownShows: List<String>, candidates: MutableList<ImportAnswer>): Show? {
        val key = keyOf(title)
        toldShow(key)?.let { return it }
        asked.shows[key]?.let { return it }
        val choice = inLibrary(title, showsOnDrive()) ?: inLibrary(title, ownShows) ?: onTmdb(title, candidates) ?: return null
        return Show(choice, tmdb.getTvDetails(choice.tmdbId).getOrThrow()).also { asked.shows[key] = it }
    }

    /** The show whose folder is there already, as the sync finds it by the folder's name. */
    private suspend fun inLibrary(title: MovieParseResult, folders: List<String>): ShowChoice? {
        val shows = folders.filter { !MediaFilenameParser.isReleaseFolder(it) }.map { DriveFolder(it, it) }
        val match = DriveFolderMatcher.matchShow(title.cleanTitle + title.year?.let { " ($it)" }.orEmpty(), shows) as? FolderMatch.Existing ?: return null
        val show = SeriesFolderSearch.findFolder(tmdb, match.folder.name).getOrThrow()?.show ?: return null
        return ShowChoice(show.tmdbId, show.title, show.year, match.folder.name)
    }

    /** The only show TMDB has with exactly this title, in English, Hungarian or its own language. */
    private suspend fun onTmdb(title: MovieParseResult, candidates: MutableList<ImportAnswer>): ShowChoice? {
        val english = tmdb.searchSeriesCandidates(title.cleanTitle, title.year).getOrThrow()
        val hungarian = tmdb.searchSeriesCandidates(title.cleanTitle, title.year, EpisodeTitleMatcher.HUNGARIAN_CODE).getOrThrow()
        val results = (english + hungarian).distinctBy { it.metadata.tmdbId }
        fun titlesOf(show: TmdbSeriesResult) = listOfNotNull(
            show.metadata.title, show.originalName, hungarian.firstOrNull { it.metadata.tmdbId == show.metadata.tmdbId }?.metadata?.title
        ).map { titleKey(it) }
        val exact = results.filter { titleKey(title.cleanTitle) in titlesOf(it) && (title.year == null || it.metadata.year == title.year) }
        if (exact.size == 1) return choiceOf(exact.single(), results)
        candidates += (exact + results).distinct().take(MAX_ANSWERS).map { showAnswer(choiceOf(it, results), it.metadata.posterPath) }
        return null
    }

    private fun choiceOf(found: TmdbSeriesResult, results: List<TmdbSeriesResult>) = found.metadata.let { show ->
        ShowChoice(show.tmdbId, show.title, show.year, LibraryNames.seriesFolder(show.title, show.year, LibraryNames.needsAnimeTag(found, results)))
    }

    /** The videos read together with [file]: its download's, or it alone. */
    private fun videosWith(file: Path, folder: Path?): List<CandidateFile> {
        val inFolder = folder?.let { runCatching { LocalSeriesFiles.read(listOf(it)).files }.getOrNull() }.orEmpty()
            .filter { ImportFileRules.isUpload(Path.of(it.id)) }
        return if (inFolder.any { it.id == file.toString() }) inFolder else LocalSeriesFiles.read(listOf(file)).files
    }

    /** [question] for a number after the season's last: "Season 3 ends at episode 11." */
    private suspend fun missingEpisode(show: Show, file: Path, decision: IdentificationDecision, question: ImportQuestion): ImportQuestion? {
        val (season, number) = MediaFilenameParser.parseMarkedEpisode(file.name)?.let { it.season to it.episode } ?: return null
        val count = asked.episodes.seasons(show.choice.tmdbId).getOrThrow().firstOrNull { it.seasonNumber == season }?.episodeCount ?: return null
        if (decision.episodes.isNotEmpty() || number <= count) return null
        return question.copy(title = "Which episode of ${show.choice.title} is this?", note = "Season $season ends at episode $count.", episode = number, lastEpisode = count)
    }

    /** The specials that aired after [file]'s season began and before the next one: releases number them on ("S03E12"). */
    private suspend fun specialsNear(show: Show, file: Path): List<TmdbEpisode> {
        val season = MediaFilenameParser.parseMarkedEpisode(file.name)?.season ?: return emptyList()
        val seasons = asked.episodes.seasons(show.choice.tmdbId).getOrThrow()
        if (seasons.none { it.seasonNumber == 0 }) return emptyList()
        val start = seasons.firstOrNull { it.seasonNumber == season }?.airDate?.ifBlank { null } ?: return emptyList()
        val end = seasons.firstOrNull { it.seasonNumber == season + 1 }?.airDate?.ifBlank { null } ?: "9999"
        return asked.episodes.episodes(show.choice.tmdbId, 0).getOrThrow().filter { it.airDate.orEmpty() >= start && it.airDate.orEmpty() < end }.sortedBy { it.airDate }
    }

    private fun showFoldersIn(root: Path): List<String> =
        Files.list(root).use { files -> files.filter { it.isDirectory() }.map { it.name }.toList() }.filter { !MediaFilenameParser.isSeasonFolder(it) }

    private fun keyOf(title: MovieParseResult) = titleKey(title.cleanTitle) + title.year?.let { " $it" }.orEmpty()

    private companion object {
        const val TAG = "DownloadRecognizer"
        const val MAX_ANSWERS = 4
        const val KEPT_MS = 10 * 60_000L

        /** "S01-S07", "Season 1-3": the folder's number isn't its files' season. */
        val SEVERAL_SEASONS = Regex("""(?<![a-z])(?:seasons?|s)[ ._]*\d{1,2}[ ._]*-[ ._]*(?:seasons?|s)?[ ._]*\d{1,2}(?!\d)|complete""", RegexOption.IGNORE_CASE)

        fun headerOf(file: Path): ContainerInfo? {
            if (LibraryNames.extensionOf(file.name)?.lowercase() !in ContainerHeaderReader.EXTENSIONS) return null
            return try {
                LocalByteRangeReader(file).use { ContainerHeaderReader.read(it) }
            } catch (e: IOException) {
                null
            }
        }
    }
}
