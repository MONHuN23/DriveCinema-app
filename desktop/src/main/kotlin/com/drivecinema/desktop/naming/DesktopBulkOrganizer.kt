package com.drivecinema.desktop.naming

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.metadata.IdentificationDecision
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.MatchEvidence
import com.drivecinema.app.core.metadata.MediaFilenameParser
import com.drivecinema.app.core.metadata.SeriesFolderSearch
import com.drivecinema.app.core.metadata.TmdbClient
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.naming.BulkRenameModel
import com.drivecinema.app.core.naming.BulkRenamePlan
import com.drivecinema.app.core.naming.BulkRenameState
import com.drivecinema.app.core.naming.FilePlace
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.desktop.importer.ImportQueue
import com.drivecinema.desktop.importer.isInFolder
import com.drivecinema.desktop.local.LocalFolders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Path

enum class OrganizeAction(val renames: Boolean, val uploads: Boolean) {
    RENAME(true, false),
    /** Under the new names; the files on the computer keep theirs. */
    UPLOAD(false, true),
    RENAME_AND_UPLOAD(true, true)
}

/** What a run did, for the screen. */
data class OrganizeResult(
    /** "12 files renamed". */
    val message: String,
    /** "Night Harbour (2021), with 3 subtitles". */
    val about: String = "",
    /** File name to why it couldn't be done. */
    val errors: List<Pair<String, String>> = emptyList(),
    val stopped: String? = null,
    /** The batch it is about, which can be undone; null: nothing was renamed. */
    val batchId: String? = null,
    val isUndo: Boolean = false
)

data class OrganizerState(
    val source: SeriesFiles? = null,
    val isReading: Boolean = false,
    /** Why the files couldn't be read. */
    val error: String? = null,
    val show: TmdbMetadata? = null,
    /** TMDB's answers to the user's own search; null: not searched. */
    val showResults: List<TmdbMetadata>? = null,
    val files: BulkRenameState = BulkRenameState.Idle,
    /** The files the user was asked about, by ID, as they were then: an answered question stays where it is, with its choices. */
    val asked: Map<String, IdentificationDecision> = emptyMap(),
    val place: SeriesPlace? = null,
    val plan: BulkRenamePlan? = null,
    /** "Series/Ted (2024)": where an upload goes. */
    val uploadFolder: String? = null,
    val warnings: List<String> = emptyList(),
    /** Files looked into and all of them, while their headers, subtitles and hashes are read (FEAT-026). */
    val looking: Pair<Int, Int>? = null,
    /** Why some couldn't be looked into. */
    val notice: String? = null,
    /** Files done and all of them, while a batch runs. */
    val progress: Pair<Int, Int>? = null,
    val isUndoing: Boolean = false,
    val result: OrganizeResult? = null,
    /** The newest batch, to undo or to finish. */
    val last: RenameBatch? = null
) {
    val isBusy: Boolean get() = isReading || progress != null
}

/**
 * The bulk organizer (FEAT-025): the videos of one show, dropped, chosen or from a Naming check, get the names and
 * season folders the app reads. It only reads until the user confirms ([apply]); every batch can be undone.
 */
class DesktopBulkOrganizer(
    private val scope: CoroutineScope,
    private val tmdb: TmdbClient,
    private val journal: RenameUndoJournal,
    private val importQueue: ImportQueue,
    private val localFolders: LocalFolders,
    db: DriveCinemaDatabase,
    /** After a change on Drive. */
    private val refreshLibrary: () -> Unit = {},
    /** The local library folders other devices play from; empty when sharing is off. */
    private val sharedFolders: () -> List<String> = { emptyList() },
    /** After a batch, also an undone one. */
    private val onChanged: () -> Unit = {},
    private val clues: FileClues = FileClues(importQueue::openDrive),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val sources = db.mediaSourceDao()
    private val progress = db.playbackProgressDao()
    private val model = BulkRenameModel(scope, tmdb)
    private val _state = MutableStateFlow(OrganizerState())
    val state: StateFlow<OrganizerState> = _state.asStateFlow()
    private var job: Job? = null
    private var lookJob: Job? = null
    /** The files looked into already, also when nothing was found. */
    private var lookedInto: Set<String> = emptySet()
    private var picks: Map<String, List<TmdbEpisode>> = emptyMap()

    init {
        scope.launch {
            model.state.collect { files ->
                // After an answer the old plan stays until the new one is there, so the page doesn't blink; apply() makes its own.
                _state.update { if (files is BulkRenameState.Ready) it.copy(files = files, asked = askedOf(files, it.asked)) else it.copy(files = files, plan = null, warnings = emptyList()) }
                showPlan()
                lookInto(files)
            }
        }
        refreshLast()
    }

    private fun askedOf(files: BulkRenameState.Ready, before: Map<String, IdentificationDecision>): Map<String, IdentificationDecision> {
        val (picked, others) = files.identification.decisions.partition { MatchEvidence.USER_PICKED in it.evidence }
        return before.filterKeys { id -> picked.any { it.file.id == id } } + others.filter { !it.autoChecked }.associateBy { it.file.id }
    }

    /** Files or a folder of this computer; [show]: the one the user has open in the naming helper. */
    fun open(paths: List<Path>, show: TmdbMetadata? = null) = read(show) { LocalSeriesFiles.read(paths) to null }

    /** The series of a Naming check, with the episodes the user picked there. */
    fun openLocalSeries(root: Path, show: TmdbMetadata, picks: Map<String, List<TmdbEpisode>>) =
        read(show, picks) { LocalSeriesFiles.read(listOf(root)) to null }

    fun openDriveSeries(folderId: String, folderName: suspend () -> String, show: TmdbMetadata, picks: Map<String, List<TmdbEpisode>> = emptyMap()) = read(show, picks) {
        DriveSeriesFiles.read(importQueue.openDrive() ?: throw IOException("Sign in and open your Drive library first."), folderId, folderName())
    }

    private fun read(show: TmdbMetadata?, picks: Map<String, List<TmdbEpisode>> = emptyMap(), files: suspend () -> Pair<SeriesFiles, SeriesPlace?>) {
        if (_state.value.isBusy) return
        lookJob?.cancel()
        lookedInto = emptySet()
        model.clear()
        this.picks = picks
        _state.value = OrganizerState(isReading = true, last = _state.value.last)
        job = scope.launch {
            try {
                val (source, place) = withContext(ioDispatcher) { files() }
                    .let { (source, place) -> (if (source.kind == StorageKind.LOCAL) source.copy(files = clues.headers(source.files)) else source) to place }
                _state.update { it.copy(source = source, place = place) }
                val found = show ?: guessShow(source)
                _state.update { it.copy(isReading = false) }
                if (found != null) chooseShow(found)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                _state.update { it.copy(isReading = false, source = null, error = e.message ?: "The files couldn't be read.") }
            }
        }
    }

    /** The show the folder's name finds, or the name most files start with; single files say it before their folder does. */
    private suspend fun guessShow(source: SeriesFiles): TmdbMetadata? {
        suspend fun byFolder() = SeriesFolderSearch.findFolder(tmdb, source.rootName).getOrNull()?.show
        suspend fun byFiles() = source.files.map { MediaFilenameParser.parseEpisode(it.name).cleanShowName }.filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }
            ?.let { SeriesFolderSearch.findFolder(tmdb, it.key).getOrNull()?.show }
        return if (source.isFolder) byFolder() ?: byFiles() else byFiles() ?: byFolder()
    }

    fun searchShow(query: String) {
        if (query.isBlank()) return
        scope.launch {
            val results = tmdb.searchSeriesCandidates(query.trim()).getOrNull()?.map { it.metadata }
            _state.update {
                if (results == null) it.copy(error = NamingTexts.TMDB_FAILED) else it.copy(showResults = results, error = null)
            }
        }
    }

    fun chooseShow(show: TmdbMetadata) {
        val source = _state.value.source ?: return
        if (_state.value.isBusy) return
        lookJob?.cancel()
        _state.update { it.copy(show = show, looking = null, notice = null, showResults = null, error = null, result = null, plan = null, asked = emptyMap()) }
        job = scope.launch {
            val folder = seriesFolderOf(source, show)
            val isInPlace = folder.second
            if (source.kind == StorageKind.LOCAL) {
                val place = readPlace(source, folder.first)
                _state.update { it.copy(place = place) }
            }
            _state.update { it.copy(uploadFolder = "${LibraryNames.SERIES_FOLDER}/${it.place!!.rootName}") }
            val title = if (isInPlace) MediaFilenameParser.parseFolder(source.rootName).cleanTitle else null
            model.load(show, source.files, title, picks)
        }
    }

    /** The files' own folder when it is the show's already (true), else a new one, named so the app finds the show. */
    private suspend fun seriesFolderOf(source: SeriesFiles, show: TmdbMetadata): Pair<Path?, Boolean> {
        if (source.kind == StorageKind.DRIVE) return null to true
        val root = Path.of(source.rootId)
        val isRelease = MediaFilenameParser.isReleaseFolder(source.rootName)
        val isShows = !isRelease && (root.parent?.fileName?.toString().equals(LibraryNames.SERIES_FOLDER, ignoreCase = true) ||
            SeriesFolderSearch.findFolder(tmdb, source.rootName).getOrNull()?.show?.tmdbId == show.tmdbId)
        if (isShows) return root to true
        val results = tmdb.searchSeriesCandidates(show.title).getOrNull().orEmpty()
        val animeTag = results.firstOrNull { it.metadata.tmdbId == show.tmdbId }?.let { LibraryNames.needsAnimeTag(it, results) } ?: false
        return (if (isRelease) root.parent ?: root else root).resolve(LibraryNames.seriesFolder(show.title, show.year, animeTag)) to false
    }

    private suspend fun readPlace(source: SeriesFiles, root: Path?): SeriesPlace = withContext(ioDispatcher) {
        LocalSeriesFiles.place(root!!, source.files.map { Path.of(it.folder) }.distinct())
    }

    fun retry() = model.retry()
    fun setSeason(season: Int?) = model.setSeason(season)
    fun pick(fileId: String, episodes: List<TmdbEpisode>?) = model.pick(fileId, episodes)
    fun setChecked(fileId: String, checked: Boolean) = model.setChecked(fileId, checked)
    suspend fun seasons() = model.seasons()
    suspend fun episodes(season: Int) = model.episodes(season)

    fun close() {
        if (_state.value.progress != null) return
        job?.cancel()
        lookJob?.cancel()
        model.clear()
        _state.value = OrganizerState(last = _state.value.last)
    }

    /** Reads more of the files whose names left them undecided, once each, then asks again what they are (FEAT-026). */
    private fun lookInto(files: BulkRenameState) {
        val state = _state.value
        val source = state.source ?: return
        val place = state.place ?: return
        if (files !is BulkRenameState.Ready || state.progress != null || lookJob?.isActive == true) return
        val undecided = files.identification.decisions
            .filter { !it.autoChecked && MatchEvidence.USER_PICKED !in it.evidence && it.file.id !in lookedInto }.map { it.file }
        if (undecided.isEmpty()) return
        lookJob = scope.launch {
            _state.update { it.copy(looking = 0 to undecided.size, notice = null) }
            val found = clues.lookInto(undecided, source.kind, place.stored) { done ->
                _state.update { if (it.looking == null) it else it.copy(looking = done to undecided.size) }
            }
            ensureActive()
            lookedInto = lookedInto + undecided.map { it.id }
            val byId = found.files.associateBy { it.id }
            val now = source.files.map { byId[it.id] ?: it }
            _state.update { it.copy(source = source.copy(files = now), looking = null, notice = found.notice) }
            if (now != source.files) model.update(now)
        }
    }

    private suspend fun showPlan() {
        val state = _state.value
        val ready = state.files as? BulkRenameState.Ready ?: return
        val place = state.place ?: return
        val plan = ready.plan(place.stored, "preview", place::targetFolder)
        val warnings = if (place.kind == StorageKind.LOCAL) warningsFor(plan) else emptyList()
        _state.update { if (it.files === ready) it.copy(plan = plan, warnings = warnings) else it }
    }

    private suspend fun warningsFor(plan: BulkRenamePlan): List<String> = buildList {
        val left = plan.ops.associate { LocalFileMover.pathOf(it.from) to LocalFileMover.pathOf(it.to) }
        val lost = left.filter { (from, to) -> (from in left.values || to in left) && progress.getProgress(keyOf(from)) != null }
        if (lost.isNotEmpty()) {
            add("Watch history can't follow a file whose old name goes to another file: " + lost.keys.joinToString { "\"${it.fileName}\"" } + ".")
        }
        if (plan.ops.any { op -> sharedFolders().any { isInFolder(op.from.folder, it) } }) {
            add("This folder is shared with your other devices. What they have watched from this PC stays with the old names.")
        }
    }

    /** Carries out the ticked rows, after the user confirmed them. */
    fun apply(action: OrganizeAction) {
        val before = _state.value
        val ready = before.files as? BulkRenameState.Ready ?: return
        val source = before.source ?: return
        run {
            val decisions = ready.identification.decisions.filter { it.file.id in ready.checked }
            var positions = decisions.associate { it.file.id to it.file.id }
            var renamed: RenameOutcome? = null
            if (action.renames) {
                val id = journal.newId()
                val outcome = if (source.kind == StorageKind.DRIVE) renameOnDrive(ready, source, id) else {
                    // The folder may have changed since the preview.
                    val place = readPlace(source, Path.of(before.place!!.rootId))
                    val plan = ready.plan(place.stored, id, place::targetFolder)
                    executor().batchOf(plan, id, StorageKind.LOCAL, NamingTexts.showName(ready.show)).takeIf { it.steps.isNotEmpty() }
                        ?.let { runLocal(it) { executor -> executor.apply(it, LocalFileMover()) } }
                }
                renamed = outcome
                outcome?.let { positions = positions + positionsOf(it.batch) { step -> LocalFileMover.pathOf(step).toString() } }
            }
            val uploadErrors = mutableListOf<Pair<String, String>>()
            var queued = 0
            if (action.uploads && source.kind == StorageKind.LOCAL) for (decision in decisions) {
                val target = decision.target ?: continue
                val folder = listOfNotNull(before.uploadFolder, target.seasonFolder).joinToString("/")
                val refused = importQueue.enqueueDirect(Path.of(positions.getValue(decision.file.id)), folder, target.fileName)
                if (refused == null) queued++ else uploadErrors += decision.file.name to refused
            }
            val message = when {
                !action.uploads -> renamedText(renamed)
                renamed == null -> "${countOf(queued)} on the way to Drive"
                renamed.batch.remaining == 0 && queued == videosOf(renamed.batch).size -> "${countOf(queued)} renamed, now uploading"
                else -> "${renamedText(renamed)}, $queued on the way to Drive"
            }
            OrganizeResult(message, NamingTexts.showName(ready.show) + subtitlesText(renamed), errorsOf(renamed) + uploadErrors, renamed?.stopped, renamed?.batch?.id)
        }
    }

    private suspend fun renameOnDrive(ready: BulkRenameState.Ready, source: SeriesFiles, id: String): RenameOutcome? = withContext(ioDispatcher) {
        val drive = importQueue.openDrive() ?: throw IOException("Sign in and open your Drive library first.")
        var place = DriveSeriesFiles.read(drive, source.rootId, source.rootName).second
        val missing = ready.plan(place.stored, id, place::targetFolder).ops.map { it.to.folder }
            .filter { it.startsWith(SeriesPlace.NEW_FOLDER) }.distinct()
        place = place.copy(seasonFolders = place.seasonFolders + missing.map { drive.createFolder(it.removePrefix(SeriesPlace.NEW_FOLDER), source.rootId) })
        val batch = executor().batchOf(ready.plan(place.stored, id, place::targetFolder), id, StorageKind.DRIVE, NamingTexts.showName(ready.show), importQueue.openLibraryId())
        if (batch.steps.isEmpty()) null else executor().apply(batch, DriveFileMover(drive)).also { refreshLibrary() }
    }

    /** The files of the last batch that didn't get their names: tried again. */
    fun retryRemaining() = runLast(isUndo = false) { batch, executor, mover -> executor.apply(batch, mover) }

    fun undoLast() = runLast(isUndo = true) { batch, executor, mover -> executor.undo(batch, mover) }

    private fun runLast(isUndo: Boolean, action: (RenameBatch, BulkRenameExecutor, FileMover) -> RenameOutcome) {
        val batch = _state.value.last ?: return
        run(isUndo) {
            val outcome = if (batch.kind == StorageKind.LOCAL) {
                runLocal(batch) { action(batch, it, LocalFileMover()) }
            } else withContext(ioDispatcher) {
                val drive = importQueue.openDrive() ?: throw IOException("Sign in and open your Drive library first.")
                action(batch, executor(), DriveFileMover(drive)).also { refreshLibrary() }
            }
            val videos = videosOf(outcome.batch)
            val back = videos.count { steps -> steps.none { it.done } }
            val (message, about) = when {
                outcome.batch.undone -> "The old names are back" to ". New folders stay, even if they are empty now."
                isUndo -> "${countOf(back)} of ${videos.size} have the old names back" to ""
                else -> renamedText(outcome) to subtitlesText(outcome)
            }
            OrganizeResult(message, batch.title + about, errorsOf(outcome), outcome.stopped, batch.id, isUndo)
        }
    }

    private fun run(isUndo: Boolean = false, work: suspend () -> OrganizeResult) {
        if (_state.value.isBusy) return
        _state.update { it.copy(progress = 0 to 0, isUndoing = isUndo, looking = null, result = null, error = null) }
        // Not a child of the page: leaving it doesn't stop a batch in the middle.
        scope.launch {
            // Windows doesn't rename a file that is still being read.
            lookJob?.cancelAndJoin()
            val result = try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Batch failed: ${e.message}")
                OrganizeResult("The batch couldn't be completed.", stopped = e.message ?: "It couldn't be started.")
            }
            model.clear()
            _state.value = OrganizerState(result = result, last = latest())
            onChanged()
        }
    }

    private fun executor() = BulkRenameExecutor(journal) { done, total -> _state.update { it.copy(progress = done to total) } }

    /** Local moves, with what depends on a file's path: the import queue's entries and the watch history. */
    private suspend fun runLocal(batch: RenameBatch, action: (BulkRenameExecutor) -> RenameOutcome): RenameOutcome {
        val before = positionsOf(batch) { LocalFileMover.pathOf(it) }
        lateinit var outcome: RenameOutcome
        var moved = emptyMap<Path, Path>()
        importQueue.renaming(before.values) {
            outcome = withContext(ioDispatcher) { action(executor()) }
            val after = positionsOf(outcome.batch) { LocalFileMover.pathOf(it) }
            moved = before.map { (id, path) -> path to after.getValue(id) }.filter { (from, to) -> from != to }.toMap()
            moved
        }
        if (moved.isEmpty()) return outcome
        val links = moveHistory(moved, batch.historyLinks)
        return outcome.copy(batch = outcome.batch.copy(historyLinks = links).also { withContext(ioDispatcher) { journal.save(it) } })
    }

    /**
     * Watch history is kept by a copy's path ([keyOf]) and never rewritten: the old path's entry in the catalog is
     * linked to the title the file is now, so what was watched shows there. Returns the links made, for the undo.
     */
    private suspend fun moveHistory(moved: Map<Path, Path>, earlier: List<HistoryLink>): List<HistoryLink> {
        // Files that are back at an old path: that path means its first title again, before the folders are read.
        val back = earlier.filter { link -> moved.values.any { keyOf(it) == link.sourceKey } }
        for (link in back) if (sources.sourceItemId(link.sourceKey) == link.to) sources.relinkSource(link.sourceKey, link.from)
        localFolders.scanAll()
        localFolders.awaitIdle()
        val made = moved.filter { (from, to) -> from !in moved.values && to !in moved }.mapNotNull { (from, to) ->
            val key = keyOf(from)
            if (progress.getProgress(key) == null) return@mapNotNull null
            val old = sources.sourceItemId(key) ?: return@mapNotNull null
            val new = sources.sourceItemId(keyOf(to))?.takeIf { it != old } ?: return@mapNotNull null
            sources.relinkSource(key, new)
            HistoryLink(key, old, new)
        }
        return earlier - back.toSet() + made
    }

    /** Each video's place now: where its last finished step put it. */
    private fun <T> positionsOf(batch: RenameBatch, at: (FilePlace) -> T): Map<String, T> =
        batch.steps.filter { it.fileId == it.video }.groupBy { it.fileId }
            .mapValues { (_, steps) -> at(steps.lastOrNull { it.done }?.to ?: steps.first().from) }

    private fun errorsOf(outcome: RenameOutcome?): List<Pair<String, String>> = outcome?.errors.orEmpty().map { (video, reason) ->
        val name = outcome!!.batch.steps.firstOrNull { it.video == video }?.from?.name ?: video
        // The screen shows the name in front of it; a subtitle's stays.
        name to reason.removePrefix("\"$name\" ").replaceFirstChar { it.uppercase() }
    }

    private fun renamedText(outcome: RenameOutcome?): String {
        if (outcome == null) return "The files already have the right names"
        val left = outcome.batch.remaining
        val renamed = "${countOf(videosOf(outcome.batch).size - left)} renamed"
        return if (left == 0) renamed else "$renamed, $left ${if (left == 1) "wasn't" else "weren't"}"
    }

    private fun videosOf(batch: RenameBatch) = batch.steps.groupBy { it.video }.values

    private fun subtitlesText(outcome: RenameOutcome?): String {
        val count = outcome?.batch?.steps.orEmpty().filter { it.fileId != it.video }.groupBy { it.fileId }.values.count { steps -> steps.all { it.done } }
        return if (count == 0) "" else ", with " + NamingTexts.counted(count, "subtitle")
    }

    private fun countOf(count: Int) = NamingTexts.counted(count, "file")

    private fun latest(): RenameBatch? =
        journal.latest { it.kind == StorageKind.LOCAL || it.libraryId == importQueue.openLibraryId() }

    /** Another page may have applied or undone a batch, or another library may be open. */
    fun refreshLast() {
        scope.launch {
            val last = withContext(ioDispatcher) { latest() }
            _state.update { if (it.isBusy) it else it.copy(last = last) }
        }
    }

    private fun keyOf(path: Path) = path.toUri().toString()

    private companion object {
        const val TAG = "BulkOrganizer"
    }
}
