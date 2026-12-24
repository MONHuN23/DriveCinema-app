package com.drivecinema.desktop.importer

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.core.devicesync.FolderMaker
import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.MediaInfoFormat
import com.drivecinema.desktop.auth.DesktopTokenProvider
import com.drivecinema.desktop.auth.OAuthException
import com.drivecinema.desktop.local.FolderSettings
import com.drivecinema.desktop.local.LibraryFolder
import com.drivecinema.desktop.local.UnnamedDownload
import com.drivecinema.desktop.local.changeFolder
import com.drivecinema.desktop.local.folderOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/** Where the folders and the pause switch are kept (desktop: settings.json). */
interface ImportSettings : FolderSettings {
    fun importPaused(): Boolean
    fun setImportPaused(paused: Boolean)
    /** When "Clear finished" was last pressed. */
    fun importClearedAt(): Long
    fun setImportClearedAt(ms: Long)
    /** IMP-010: bytes per second uploads may use; 0 = no limit. */
    fun uploadLimit(): Long
    fun setUploadLimit(bytesPerSecond: Long)
}

/** What the Folders page shows besides the queue itself. */
data class ImportStatus(
    /** Null until known (the first token refresh after a restart tells). */
    val hasWriteAccess: Boolean? = null,
    val libraryName: String? = null,
    val pausedByUser: Boolean = false,
    /** Set when the queue stopped by itself (Drive full, daily upload limit, sign-in needed). */
    val stoppedReason: String? = null,
    val isRunning: Boolean = false,
    /** IMP-010: bytes per second; 0 = no limit. */
    val uploadLimit: Long = 0
)

/**
 * Task I.1: watches the listed folders, queues finished videos of those that upload in `import_queue` and uploads them
 * one at a time into the matching Drive folders. The queue survives restarts (an interrupted upload resumes from its stored
 * session). Local files are only read: never moved, renamed or deleted.
 *
 * Videos already in a folder when its upload is switched on are listed as [ImportState.SKIPPED], not uploaded, unless
 * the user asks for all; files that arrive later go up by themselves.
 *
 * FEAT-029: a download's name says neither its film nor its show for sure, so [recognizer] looks those up. Only a sure
 * match uploads, under its library name; about any other the user is asked ([answers]).
 *
 * FEAT-025: the bulk organizer queues files under names of its own ([enqueueDirect]), and renames local files only
 * inside [renaming], so a file with a new name isn't uploaded a second time.
 */
class ImportQueue(
    private val scope: CoroutineScope,
    db: DriveCinemaDatabase,
    private val settings: ImportSettings,
    /** Builds the Drive client for a signed-in session (tests use a fake Drive). */
    private val driveFor: (DesktopTokenProvider) -> DriveWriteClient = { DriveWriteClient(it) },
    private val uploaderFor: (DriveWriteClient) -> ResumableUploader = { ResumableUploader(it, bytesPerSecond = settings::uploadLimit) },
    /** Runs once uploads finish, e.g. a library refresh so the new titles appear. */
    private val afterUploads: suspend () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    /** Null in tests that need no TMDB: a download's name then waits for review. */
    private val recognizer: DownloadRecognizer? = null,
    private val answers: ImportAnswers = ImportAnswers(null),
    private val quietPeriodMs: Long = 2 * 60_000,
    private val tickMs: Long = 2_000,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** false in tests: they call [scanOnce] and [uploadNext] themselves instead of the background loop. */
    private val runLoop: Boolean = true
) {
    private val dao = db.importQueueDao()
    private val _status = MutableStateFlow(
        ImportStatus(pausedByUser = settings.importPaused(), uploadLimit = settings.uploadLimit())
    )
    val status: StateFlow<ImportStatus> = _status.asStateFlow()
    private val clearedAt = MutableStateFlow(settings.importClearedAt())
    /** Without what "Clear finished" hid. */
    val entries: Flow<List<ImportQueueEntity>> = combine(dao.observeAll(), clearedAt) { entries, cleared ->
        entries.filterNot { (it.state == ImportState.DONE || it.state == ImportState.CANCELLED) && it.updatedAt <= cleared }
    }
    /** What is asked about the entries that need review, by importKey. */
    val questions: StateFlow<Map<String, ImportQuestion>> = answers.questions

    private val _answered = MutableStateFlow<List<AnsweredQuestion>>(emptyList())
    /** What the user answered since the import page was opened, for Undo; the last one last. */
    val answered: StateFlow<List<AnsweredQuestion>> = _answered.asStateFlow()
    /** TMDB poster paths, by importKey. */
    val posters: StateFlow<Map<String, String>> = answers.posters

    private val lock = Mutex()
    private var tokens: DesktopTokenProvider? = null
    private var libraryRootId: String? = null
    private var drive: DriveWriteClient? = null
    private var uploader: ResumableUploader? = null
    private var resolver: DriveFolderPathResolver? = null
    @Volatile private var detector: FinishedFileDetector? = null
    /** The folders [detector] watches: those that were there when it started. */
    private var watchedFolders: List<LibraryFolder>? = null
    private val _changedFolders = MutableSharedFlow<String>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Listed folders with a new, gone or renamed video, or that were connected or disconnected (IMP-009). */
    val changedFolders: SharedFlow<String> = _changedFolders.asSharedFlow()
    private var loop: Job? = null
    @Volatile private var current: Pair<String, Job>? = null
    @Volatile private var uploadedSinceRefresh = false
    private var interruptedRequeued = false
    private var lookedUpAt = 0L
    /** The free space no queued file fitted in, and when it was read. */
    private var tooLittleSpace: Pair<Long, Long>? = null

    init {
        // Apart from the uploads: new videos also join the library while a long upload runs, or without one.
        if (runLoop) scope.launch {
            while (isActive) {
                runCatching { scanOnce() }.onFailure { if (it is CancellationException) throw it; AppLog.w(TAG, "Scan failed: ${it.message}") }
                delay(tickMs)
            }
        }
    }

    /** Signed in with a library folder: checks write access, then runs the queue when there is something to watch. */
    fun attach(tokenProvider: DesktopTokenProvider, libraryRootId: String, libraryName: String) {
        if (tokens === tokenProvider && this.libraryRootId == libraryRootId) return
        detach()
        tokens = tokenProvider
        this.libraryRootId = libraryRootId
        drive = driveFor(tokenProvider).also { uploader = uploaderFor(it); resolver = DriveFolderPathResolver(it, libraryRootId) }
        _status.update { it.copy(libraryName = libraryName, hasWriteAccess = null, stoppedReason = null) }
        tooLittleSpace = null
        // What it found without a library isn't in the queue.
        stopWatching()
        scope.launch {
            // Uploads that were running when the app stopped go back to the queue, once per app start.
            if (!interruptedRequeued) {
                interruptedRequeued = true
                dao.requeueInterrupted()
                answers.outdated.forEach { key ->
                    if (dao.get(key)?.state == ImportState.NEEDS_REVIEW) dao.setState(key, ImportState.NEEDS_REVIEW, WAITING, clock())
                }
            }
            refreshAccess()
        }
    }

    fun detach() {
        loop?.cancel()
        loop = null
        tokens = null
        libraryRootId = null
        _status.update { it.copy(isRunning = false, hasWriteAccess = null, libraryName = null) }
    }

    /** After a restart the granted scopes are known only once a token was fetched; also called after write access was granted. */
    suspend fun refreshAccess() {
        val provider = tokens ?: return
        val hasAccess = withContext(ioDispatcher) {
            runCatching { provider.getAccessToken() }
            provider.hasDriveWriteAccess
        }
        _status.update { it.copy(hasWriteAccess = hasAccess) }
        restartLoop()
    }

    /**
     * FEAT-019 (the naming helper): creates what is missing of each of [paths] below the library folder and returns the
     * Drive ID of the first one. Folders already there are reused. Its own resolver, not the uploads' one: that
     * remembers folders, also one deleted on Drive since.
     */
    suspend fun createFolders(paths: List<List<String>>): String {
        val root = libraryRootId ?: throw IOException("No Drive library is open.")
        val folders = DriveFolderPathResolver(drive!!, root)
        return withContext(ioDispatcher) { paths.map(folders::resolve).first() }
    }

    /** FEAT-031: makes the folders a phone or TV asked for; null while there is no library or it may not be written. */
    fun folderMaker(): FolderMaker? = if (libraryRootId == null || _status.value.hasWriteAccess != true) null else ::makeWished

    private suspend fun makeWished(path: List<String>): String? = try {
        if (path.any { LibraryNames.clean(it) != it }) throw IllegalArgumentException("Not a library folder name: $path")
        createFolders(listOf(path))
        null
    } catch (e: NeedsReviewException) {
        e.message
    } catch (e: IllegalArgumentException) {
        AppLog.w(TAG, "Folder wish refused: ${e.message}")
        "This folder doesn't fit the library."
    }

    /** The open library's Drive client, for the bulk organizer (FEAT-025); null while no library is open. */
    fun openDrive(): DriveWriteClient? = drive.takeIf { libraryRootId != null }

    fun openLibraryId(): String? = libraryRootId

    /**
     * Switches the upload of the listed folder [path] on or off; returns an error message or null. The videos already in
     * it stay on this PC, unless [withExisting].
     */
    suspend fun setUpload(path: String, on: Boolean, withExisting: Boolean = false): String? {
        val folder = settings.folders.value.firstOrNull { it.path == path } ?: return null
        val root = libraryRootId
        if (on) {
            // Without the library the videos already in the folder couldn't be listed as skipped, and would all upload.
            if (root == null) return "Sign in and choose your Drive library first."
            if (!folder.dir.isDirectory()) return "That folder isn't connected."
            markExistingAsSkipped(folder, root)
        }
        settings.changeFolder(path) { it.copy(upload = on) }
        if (on) {
            if (withExisting) scope.launch { placeAgain(dao.withState(ImportState.SKIPPED).filter { belongsTo(folder, it) }) }
        } else {
            // The queue also runs without folders (enqueueDirect), so what this one had waiting is taken out of it.
            current?.takeIf { (key, _) -> dao.get(key)?.let { belongsTo(folder, it) } == true }?.second?.cancelAndJoin()
            lock.withLock {
                for (entry in waitingOf(folder, ImportState.QUEUED, ImportState.UPLOADING, ImportState.NEEDS_REVIEW)) {
                    dao.setState(entry.importKey, ImportState.SKIPPED, null, clock())
                    answers.close(entry.importKey)
                }
            }
        }
        restartLoop()
        return null
    }

    /** The listed folder [path] is read as another kind now: what waits in it gets its place again. */
    suspend fun kindChanged(path: String) {
        val folder = settings.folders.value.firstOrNull { it.path == path } ?: return
        lock.withLock {
            for (entry in waitingOf(folder, ImportState.QUEUED, ImportState.SKIPPED, ImportState.NEEDS_REVIEW)) {
                val file = Path.of(entry.localPath)
                val (kind, root) = folder.layoutOf(file) ?: continue
                val target = ImportTargetResolver.resolve(kind, root, file, videoNamesIn(file.parent))
                answers.close(entry.importKey)
                val state = if (entry.state == ImportState.SKIPPED) entry.state else ImportState.QUEUED
                dao.update(entryOf(file, entry.sizeBytes, entry.lastModifiedMs, target, entry.libraryRootId, state).copy(createdAt = entry.createdAt))
            }
        }
        lookedUpAt = 0
    }

    private suspend fun waitingOf(folder: LibraryFolder, vararg states: ImportState) = states.flatMap { dao.withState(it) }.filter { belongsTo(folder, it) }

    private fun belongsTo(folder: LibraryFolder, entry: ImportQueueEntity) = settings.folders.value.folderOf(Path.of(entry.localPath))?.path == folder.path

    /** IMP-010: the running upload keeps to it from its next chunk. */
    fun setUploadLimit(bytesPerSecond: Long) {
        settings.setUploadLimit(bytesPerSecond)
        _status.update { it.copy(uploadLimit = bytesPerSecond) }
    }

    /** The importKey of the file going up right now. */
    val uploadingKey: String? get() = current?.first

    fun setPaused(paused: Boolean) {
        settings.setImportPaused(paused)
        _status.update { it.copy(pausedByUser = paused, stoppedReason = if (paused) it.stoppedReason else null) }
        if (paused) current?.second?.cancel() else restartLoop()
    }

    /** Failed, cancelled, skipped or reviewed entries go back into the queue (needs review: resolved again first). */
    fun retry(importKey: String) = scope.launch {
        val entry = dao.get(importKey) ?: return@launch
        if (entry.state != ImportState.UPLOADING && entry.state != ImportState.DONE) placeAgain(listOf(entry))
    }

    /** The user's answer to one of [questions]. A show is remembered, and answers for all its waiting files. */
    fun answer(importKey: String, answer: ImportAnswer): Job = settle(importKey, "Uploads as ${answer.pickedName}") { asked ->
        val showKey = asked.getValue(importKey).showKey
        if (answer.show != null && showKey != null) {
            answers.rememberShow(showKey, answer.show)
            placeAgain(dao.withState(ImportState.NEEDS_REVIEW).filter { it.importKey in asked })
        } else if (answer.folderPath != null && answer.fileName != null) lock.withLock {
            val entry = dao.get(importKey)?.takeIf { it.state == ImportState.NEEDS_REVIEW } ?: return@withLock
            put(entry, Place(answer.folderPath, answer.fileName, posterPath = answer.posterPath))
        }
    }

    /** The user says that a file with an empty part is as it should be. */
    fun uploadAnyway(importKey: String): Job = settle(importKey, "Uploads as it is") {
        lock.withLock {
            if (dao.get(importKey)?.state != ImportState.NEEDS_REVIEW) return@withLock
            answers.allowUploadAnyway(importKey)
            dao.setState(importKey, ImportState.QUEUED, null, clock())
        }
    }

    /** "Don't upload", for every file the question is about. */
    fun dontUpload(importKey: String): Job = settle(importKey, "Stays on this PC, not uploaded") { asked -> asked.keys.forEach { stopUpload(it) } }

    private fun settle(importKey: String, text: String, work: suspend (Map<String, ImportQuestion>) -> Unit): Job {
        val question = questions.value[importKey]
        // A second click on a question that is being answered.
        if (question == null || _answered.value.any { it.asked[importKey] == question }) return Job().apply { complete() }
        val asked = if (question.asksShow) questions.value.filterValues { it.asksShow && it.showKey == question.showKey } else mapOf(importKey to question)
        val job = scope.launch(start = CoroutineStart.LAZY) { work(asked) }
        _answered.update { it + AnsweredQuestion(asked, text, job) }
        job.start()
        return job
    }

    /** Takes an answer back and asks again; what is on Drive already stays there. */
    fun undo(answer: AnsweredQuestion) = scope.launch {
        if (answer !in _answered.value) return@launch
        answer.work?.cancelAndJoin()
        answers.forget(answer.asked)
        for ((importKey, question) in answer.asked) {
            // First out of the queue, so its upload doesn't start again once it is stopped.
            lock.withLock { askAgain(importKey, question) }
            current?.takeIf { it.first == importKey }?.second?.cancelAndJoin()
            lock.withLock { askAgain(importKey, question) }
        }
        // An answer given later about the same files rested on this one: a show's episode.
        _answered.update { answers ->
            val at = answers.indexOf(answer)
            answers.filterIndexed { i, other -> i < at || (i > at && other.asked.keys.none { it in answer.asked }) }
        }
    }

    private suspend fun askAgain(importKey: String, question: ImportQuestion) {
        val entry = dao.get(importKey)
        if (entry == null || entry.state == ImportState.DONE) return answers.close(importKey)
        answers.ask(importKey, question)
        dao.update(entry.copy(
            state = ImportState.NEEDS_REVIEW, message = question.title, sessionUri = null, bytesUploaded = 0, updatedAt = clock(),
            // Only the empty part was asked: the file has its place.
            fileName = if (question.canUploadAnyway) entry.fileName else Path.of(entry.localPath).fileName.toString(),
            targetFolderPath = entry.targetFolderPath.takeIf { question.canUploadAnyway }
        ))
    }

    /** The user has left the questions: no more Undo. */
    fun forgetAnswered() = _answered.update { answers -> answers.filter { it.work?.isActive == true } }

    /** "Choose…": what else the file may be ([DownloadRecognizer.search]). */
    suspend fun searchAnswers(importKey: String, query: String): List<ImportAnswer> {
        val question = questions.value[importKey] ?: return emptyList()
        val entry = dao.get(importKey) ?: return emptyList()
        return recognizer?.search(question, entry.fileName, query).orEmpty()
    }

    /** Stops this file's upload (if running) and keeps it out of the queue; the partial upload on Drive simply expires. */
    fun cancel(importKey: String) = scope.launch { stopUpload(importKey) }

    private suspend fun stopUpload(importKey: String) {
        // Wait until the upload has really stopped, so a Retry right after starts cleanly.
        current?.takeIf { it.first == importKey }?.second?.cancelAndJoin()
        lock.withLock {
            val entry = dao.get(importKey) ?: return@withLock
            if (entry.state != ImportState.DONE) {
                dao.update(entry.copy(state = ImportState.CANCELLED, sessionUri = null, message = null, updatedAt = clock()))
                answers.close(importKey)
            }
        }
    }

    /** Asked again after all ("Don't upload", then Retry): the answer given before doesn't hide it. */
    private fun ask(importKey: String, question: ImportQuestion) {
        _answered.update { answers -> answers.filterNot { it.asked[importKey] == question } }
        answers.ask(importKey, question)
    }

    /** Only hides them (BUG-029): the entries are what tells an uploaded or cancelled video from a new one. */
    fun clearFinished() {
        settings.setImportClearedAt(clock())
        clearedAt.value = settings.importClearedAt()
    }

    /** One detection pass: newly finished videos of the folders that upload are queued (or listed as needing review). */
    suspend fun scanOnce() {
        val root = libraryRootId
        lock.withLock {
            val found = withContext(ioDispatcher) { watch() }
            for (file in found) {
                if (root == null) break
                val target = resolveTarget(file.path) ?: continue
                insert(file.path, file.sizeBytes, file.lastModifiedMs, target, root, ImportState.QUEUED)
                if (target is ImportTarget.NeedsReview && target.canRecognize) lookedUpAt = 0
            }
        }
        if (root == null || recognizer == null || clock() - lookedUpAt < LOOK_UP_AGAIN_MS) return
        lookedUpAt = clock()
        placeAgain(dao.withState(ImportState.NEEDS_REVIEW).filter { it.message == WAITING && it.libraryRootId == root && isConnected(it) })
    }

    /** What finished since the last look; tells [changedFolders] about it and about what is gone. */
    private fun watch(): List<FinishedFile> {
        val listed = settings.folders.value
        val there = listed.filter { it.dir.isDirectory() }
        val watched = watchedFolders
        if (detector == null || watched?.map { it.path } != there.map { it.path }) {
            // A drive that was plugged in or out, not a folder the user has just added or removed: that is read anyway.
            if (watched != null) listed.filter { folder -> watched.any { it.path == folder.path } != there.any { it.path == folder.path } }.forEach { _changedFolders.tryEmit(it.path) }
            detector?.close()
            detector = FinishedFileDetector(there.map { it.dir }, StabilityTracker(quietPeriodMs, clock))
            watchedFolders = there
        }
        val found = detector?.tick().orEmpty()
        (found.map { it.path } + detector?.goneIn.orEmpty()).mapNotNull { listed.folderOf(it)?.path }.distinct().forEach { _changedFolders.tryEmit(it) }
        return found
    }

    private fun stopWatching() {
        detector?.close()
        detector = null
    }

    /** [folderPath] and [fileName] on Drive; or why there is none, and what to ask. */
    private class Place(val folderPath: String?, val fileName: String, val message: String? = null, val question: ImportQuestion? = null, val posterPath: String? = null)

    /** Finds the place of each of [entries] again and queues those that have one. Not in [lock]: TMDB may take long. */
    private suspend fun placeAgain(entries: List<ImportQueueEntity>) {
        val shows = lazy { showsOnDrive() }
        for (entry in entries) {
            val file = Path.of(entry.localPath)
            // What the user or the recognizer chose stays; a skipped video's place may come from an older version's rules.
            val isChosen = entry.targetFolderPath != null && (entry.state != ImportState.SKIPPED || entry.fileName != file.fileName.toString())
            val place = (if (isChosen) null else placeOf(file, shows)) ?: Place(entry.targetFolderPath, entry.fileName)
            lock.withLock {
                // Cancelled, renamed or sent under another name meanwhile: that counts.
                val current = dao.get(entry.importKey)
                if (current?.state == entry.state && current.targetFolderPath == entry.targetFolderPath) put(current, place)
            }
        }
    }

    private suspend fun put(entry: ImportQueueEntity, place: Place) {
        val state = if (place.message == null) ImportState.QUEUED else ImportState.NEEDS_REVIEW
        // The question first: an entry never needs review without the answers it could have.
        if (place.question == null) answers.close(entry.importKey) else ask(entry.importKey, place.question)
        place.posterPath?.let { answers.setPoster(entry.importKey, it) }
        dao.update(entry.copy(state = state, fileName = place.fileName, targetFolderPath = place.folderPath, message = place.message, updatedAt = clock()))
    }

    private suspend fun placeOf(file: Path, showsOnDrive: Lazy<List<String>>): Place? {
        val (kind, folder) = watched(file) ?: return null
        val name = file.name
        val target = ImportTargetResolver.resolve(kind, folder, file, videoNamesIn(file.parent))
        if (target is ImportTarget.Upload) return Place(target.folderPath.joinToString("/"), name)
        target as ImportTarget.NeedsReview
        if (!target.canRecognize || recognizer == null) return Place(null, name, target.reason)
        return when (val found = recognizer.recognize(kind, folder, file) { showsOnDrive.value }) {
            is Recognition.Sure -> Place(found.folderPath, found.fileName, posterPath = found.posterPath)
            is Recognition.Unsure -> Place(null, name, found.question.title, found.question)
            Recognition.Unreachable -> Place(null, name, WAITING)
        }
    }

    /** What a download of a folder that doesn't upload is (FEAT-030); nothing is asked about it. */
    suspend fun recognize(download: UnnamedDownload): Recognition =
        recognizer?.recognize(download.kind, download.root, download.file) { if (libraryRootId == null) emptyList() else showsOnDrive() } ?: Recognition.Unreachable

    private fun showsOnDrive(): List<String> {
        val drive = drive ?: throw IOException("No Drive library is open.")
        val root = libraryRootId ?: throw IOException("No Drive library is open.")
        val series = drive.listChildren(root).filter { it.isFolder && it.name.trim().equals(ImportTargetResolver.SERIES_FOLDER, ignoreCase = true) }
        return series.flatMap { drive.listChildren(it.id) }.filter { it.isFolder }.map { it.name }
    }

    /**
     * FEAT-025: queues [localPath] for upload as [targetFileName] in [targetFolderPath] ("Series/Ted (2024)/Season 01");
     * the local file keeps its name. Returns why it can't be, or null.
     */
    suspend fun enqueueDirect(localPath: Path, targetFolderPath: String, targetFileName: String): String? {
        val root = libraryRootId ?: return "Sign in and choose your Drive library first."
        val path = watchedPath(localPath)
        val (size, modified) = withContext(ioDispatcher) { stampOf(path) } ?: return "The file can't be read."
        val error = lock.withLock {
            val key = ImportQueueEntity.keyOf(path.toString(), size, modified)
            val known = dao.get(key)
            when (known?.state) {
                ImportState.DONE -> return@withLock "Already uploaded as \"${known.fileName}\"."
                ImportState.UPLOADING -> return@withLock "It is being uploaded right now."
                else -> Unit
            }
            val entry = ImportQueueEntity(
                importKey = key,
                localPath = path.toString(),
                fileName = targetFileName,
                sizeBytes = size,
                lastModifiedMs = modified,
                targetFolderPath = targetFolderPath,
                libraryRootId = root,
                state = ImportState.QUEUED,
                createdAt = known?.createdAt ?: clock(),
                updatedAt = clock()
            )
            if (known == null) dao.insert(entry) else dao.update(entry)
            answers.close(key)
            null
        }
        if (error == null && loop?.isActive != true) restartLoop()
        return error
    }

    /**
     * FEAT-025: runs [move], which renames local videos and returns what it moved (old path to new one). Nothing is
     * detected or started meanwhile, and the entries follow their files, so an uploaded or skipped video isn't taken for
     * a new one. Throws before anything is moved when one of [files] can't be renamed now.
     */
    suspend fun renaming(files: Collection<Path>, move: suspend () -> Map<Path, Path>) = lock.withLock {
        val paths = files.toSet()
        dao.withState(ImportState.UPLOADING).firstOrNull { Path.of(it.localPath) in paths }
            ?.let { throw IOException("\"${Path.of(it.localPath).fileName}\" is being uploaded. Wait until it is done, or cancel its upload.") }
        // Without the library an uploaded file couldn't be told from a new one later.
        if (libraryRootId == null && files.any { watchedFolderOf(it) != null }) {
            throw IOException("These files are in an import folder. Sign in and open your Drive library first.")
        }
        // Whatever happens to the app's window: moved files and their entries belong together.
        withContext(NonCancellable) { follow(move()) }
    }

    private suspend fun follow(moved: Map<Path, Path>) {
        if (moved.isEmpty()) return
        val entries = dao.observeAll().first().groupBy { Path.of(it.localPath) }
        val stale = mutableListOf<String>()
        val renamed = mutableListOf<ImportQueueEntity>()
        for ((from, movedTo) in moved) {
            val to = watchedPath(movedTo)
            val (size, modified) = withContext(ioDispatcher) { stampOf(to) } ?: continue
            val key = ImportQueueEntity.keyOf(to.toString(), size, modified)
            val entry = entries[from].orEmpty().firstOrNull { it.sizeBytes == size && it.lastModifiedMs == modified }
            if (entry == null) {
                // In the folder but not in the list (not found yet, or cleared by an older version): only when asked.
                val target = resolveTarget(to).takeIf { watchedFolderOf(from) != null } ?: continue
                renamed += entryOf(to, size, modified, target, libraryRootId!!, ImportState.SKIPPED)
                continue
            }
            stale += entry.importKey
            val hasOwnTarget = watchedFolderOf(from) == null || entry.fileName != from.fileName.toString()
            if (entry.state == ImportState.DONE || hasOwnTarget) {
                renamed += entry.copy(importKey = key, localPath = to.toString())
                continue
            }
            val target = resolveTarget(to) ?: continue
            val state = when (entry.state) {
                ImportState.CANCELLED -> ImportState.SKIPPED
                ImportState.NEEDS_REVIEW -> ImportState.QUEUED
                else -> entry.state
            }
            renamed += entryOf(to, size, modified, target, entry.libraryRootId, state).copy(createdAt = entry.createdAt)
        }
        // shortcut: a crash between the moves and here leaves the files without entries, and those in a watched folder
        // upload again; entries written before the moves would be needed if that ever happens.
        renamed.forEach { if (dao.insert(it) == -1L) dao.update(it) }
        (stale - renamed.map { it.importKey }.toSet()).forEach { dao.delete(it); answers.close(it) }
        lookedUpAt = 0
    }

    private fun stampOf(path: Path): Pair<Long, Long>? =
        runCatching { Files.size(path) to Files.getLastModifiedTime(path).toMillis() }.getOrNull()

    /** The folder that uploads [file], if any. */
    private fun uploadFolderOf(file: Path): LibraryFolder? = settings.folders.value.folderOf(file)?.takeIf { it.upload }

    private fun watched(file: Path): Pair<ImportFolderKind, Path>? = uploadFolderOf(file)?.layoutOf(file)

    private fun watchedFolderOf(file: Path): Path? = uploadFolderOf(file)?.dir

    /** BUG-031: whether [entry]'s folder, or its drive, is there. */
    private fun isConnected(entry: ImportQueueEntity): Boolean {
        val file = Path.of(entry.localPath)
        return (settings.folders.value.folderOf(file)?.dir ?: file.root ?: return true).isDirectory()
    }

    /** [file] spelled as the detector finds it: Windows also opens "tv\\SHOW.mkv", but entries go by the text. */
    private suspend fun watchedPath(file: Path): Path = withContext(ioDispatcher) {
        val folder = settings.folders.value.folderOf(file)?.dir ?: return@withContext file
        runCatching { folder.resolve(folder.toRealPath().relativize(file.toRealPath())) }.getOrDefault(file)
    }

    /** What is free on Drive for the next upload; null: unlimited, or it couldn't be read (a full Drive then refuses). */
    private suspend fun freeSpace(root: String): Long? {
        tooLittleSpace?.let { (free, readAt) -> if (clock() - readAt < LOOK_UP_AGAIN_MS) return free }
        tooLittleSpace = null
        return withContext(ioDispatcher) {
            try {
                drive!!.freeSpace(root)
            } catch (e: IOException) {
                AppLog.w(TAG, "Free space unknown: ${e.message}")
                null
            }
        }
    }

    /** The oldest queued file that fits on Drive (IMP-010); the others say what they need and wait. */
    private suspend fun nextThatFits(root: String): ImportQueueEntity? {
        suspend fun queued() = dao.withState(ImportState.QUEUED).filter { it.libraryRootId == root }.let { entries ->
            withContext(ioDispatcher) { entries.filter { isConnected(it) } }
        }
        if (queued().isEmpty()) return null
        val free = freeSpace(root)
        return lock.withLock {
            val waiting = queued()
            for (entry in waiting) {
                val message = if (free == null || entry.sizeBytes <= free) null
                else "Needs ${MediaInfoFormat.sizeLabel(entry.sizeBytes)}, ${MediaInfoFormat.sizeLabel(free) ?: "nothing"} free on Drive"
                if (message != entry.message) dao.setState(entry.importKey, ImportState.QUEUED, message, clock())
            }
            val next = waiting.firstOrNull { free == null || it.sizeBytes <= free }
            if (next == null && free != null && waiting.isNotEmpty() && tooLittleSpace == null) tooLittleSpace = free to clock()
            next?.also { dao.setState(it.importKey, ImportState.UPLOADING, null, clock()); tooLittleSpace = null }
        }
    }

    /** Uploads the oldest queued file that fits; false when there was nothing to do. */
    suspend fun uploadNext(): Boolean {
        val root = libraryRootId ?: return false
        val entry = nextThatFits(root) ?: return false
        try {
            // A child of the caller (the queue loop), so stopping the loop also stops the upload.
            coroutineScope {
                val job = launch(ioDispatcher) { upload(entry) }
                current = entry.importKey to job
                job.join()
            }
        } finally {
            current = null
            // Stopped while running (cancel, pause, loop restart): back to the queue unless cancel() already marked it.
            withContext(NonCancellable) {
                lock.withLock {
                    dao.get(entry.importKey)?.takeIf { it.state == ImportState.UPLOADING }?.let {
                        dao.setState(it.importKey, ImportState.QUEUED, null, clock())
                    }
                }
            }
        }
        return true
    }

    private suspend fun upload(entry: ImportQueueEntity) {
        val key = entry.importKey
        try {
            val folderPath = entry.targetFolderPath?.split('/') ?: throw NeedsReviewException("No Drive folder for this file.")
            val parentId = resolver!!.resolve(folderPath)
            val request = UploadRequest(
                Path.of(entry.localPath), entry.fileName, parentId, entry.sizeBytes, entry.lastModifiedMs, allowEmptyPart = answers.mayUploadAnyway(key)
            )
            // The session is stored before any data goes out, so a restart resumes instead of uploading a second copy.
            val outcome = uploader!!.upload(
                request,
                storedSessionUri = entry.sessionUri,
                onSession = { uri -> runBlocking { dao.setSession(key, uri, clock()) } },
                onProgress = { bytes -> runBlocking { dao.setProgress(key, bytes) } }
            )
            val (fileId, note) = when (outcome) {
                is UploadOutcome.Uploaded -> outcome.fileId to null
                is UploadOutcome.AlreadyOnDrive -> outcome.fileId to "Already on Drive"
            }
            // Also when it was stopped at the last moment: the file is on Drive, and must not be asked about or sent again.
            withContext(NonCancellable) {
                lock.withLock {
                    dao.get(key)?.let {
                        dao.update(it.copy(state = ImportState.DONE, driveFileId = fileId, message = note, sessionUri = null, bytesUploaded = it.sizeBytes, updatedAt = clock()))
                    }
                }
            }
            uploadedSinceRefresh = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: EmptyPartException) {
            val question = ImportQuestion(
                "This download looks unfinished", canUploadAnyway = true, note = "A part of the file is empty.",
                posterPath = answers.posters.value[key], emptyPercent = (e.offset * 100 / entry.sizeBytes).toInt()
            )
            ask(key, question)
            dao.setState(key, ImportState.NEEDS_REVIEW, question.title, clock())
        } catch (e: NeedsReviewException) {
            dao.setState(key, ImportState.NEEDS_REVIEW, e.message, clock())
        } catch (e: DriveApiException) {
            if (e.quotaExhausted) {
                dao.setState(key, ImportState.QUEUED, null, clock())
                stop(if (e.reason == "storageQuotaExceeded") "Your Google Drive is full. Free some space, then resume." else "Google's daily upload limit is reached. Resume tomorrow.")
            } else {
                dao.setState(key, ImportState.FAILED, e.message, clock())
            }
        } catch (e: OAuthException) {
            dao.setState(key, ImportState.QUEUED, null, clock())
            stop(if (e.requiresSignIn) "Your Google sign-in has expired. Sign in again to continue." else "Couldn't reach Google. Uploads continue when you resume.")
        } catch (e: IOException) {
            AppLog.w(TAG, "Upload of ${entry.fileName} failed: ${e.message}")
            // Its drive was pulled out: it goes on when it's back.
            if (isConnected(entry)) dao.setState(key, ImportState.FAILED, e.message ?: "Upload failed", clock())
            else dao.setState(key, ImportState.QUEUED, null, clock())
        }
    }

    private fun stop(reason: String) {
        _status.update { it.copy(stoppedReason = reason) }
        loop?.cancel()
        loop = null
        _status.update { it.copy(isRunning = false) }
    }

    /** Resume after the queue stopped by itself (Drive full, daily limit, offline). */
    fun resumeAfterStop() {
        tooLittleSpace = null
        _status.update { it.copy(stoppedReason = null) }
        restartLoop()
    }

    private fun restartLoop() {
        loop?.cancel()
        val ready = libraryRootId != null && _status.value.hasWriteAccess == true &&
            !_status.value.pausedByUser && _status.value.stoppedReason == null
        _status.update { it.copy(isRunning = ready) }
        if (!ready || !runLoop) return
        loop = scope.launch {
            while (isActive) {
                while (isActive && uploadNext()) Unit
                if (uploadedSinceRefresh) {
                    uploadedSinceRefresh = false
                    runCatching { afterUploads() }.onFailure { AppLog.w(TAG, "Refresh after uploads failed: ${it.message}") }
                }
                delay(tickMs)
            }
        }
    }

    private suspend fun markExistingAsSkipped(folder: LibraryFolder, root: String) {
        val existing = withContext(ioDispatcher) {
            FinishedFileDetector(listOf(folder.dir), StabilityTracker(0, clock), watchService = null).use { it.fullScan() }
                .filter { settings.folders.value.folderOf(it)?.path == folder.path }
        }
        for ((directory, files) in existing.groupBy { it.parent }) {
            val names = videoNamesIn(directory)
            for (path in files) {
                val (size, modified) = stampOf(path) ?: continue
                val (kind, layoutRoot) = folder.layoutOf(path) ?: continue
                insert(path, size, modified, ImportTargetResolver.resolve(kind, layoutRoot, path, names), root, ImportState.SKIPPED)
            }
        }
    }

    private fun resolveTarget(file: Path): ImportTarget? {
        val (kind, folder) = watched(file) ?: return null
        return ImportTargetResolver.resolve(kind, folder, file, videoNamesIn(file.parent))
    }

    /** The videos of one folder: together they tell what a number in a name means (IMP-008). */
    private fun videoNamesIn(directory: Path): List<String> =
        directory.toFile().list().orEmpty().filter { ImportFileRules.isUpload(directory.resolve(it)) }

    private suspend fun insert(path: Path, size: Long, modified: Long, target: ImportTarget, root: String, state: ImportState) {
        dao.insert(entryOf(path, size, modified, target, root, state))
    }

    private fun entryOf(path: Path, size: Long, modified: Long, target: ImportTarget, root: String, state: ImportState): ImportQueueEntity {
        val now = clock()
        val message = (target as? ImportTarget.NeedsReview)?.let {
            when {
                !it.canRecognize || recognizer == null -> it.reason
                // Looked up when the user asks for it.
                state == ImportState.SKIPPED -> null
                else -> WAITING
            }
        }
        return ImportQueueEntity(
            importKey = ImportQueueEntity.keyOf(path.toString(), size, modified),
            localPath = path.toString(),
            fileName = path.fileName.toString(),
            sizeBytes = size,
            lastModifiedMs = modified,
            targetFolderPath = (target as? ImportTarget.Upload)?.folderPath?.joinToString("/"),
            libraryRootId = root,
            state = if (message != null) ImportState.NEEDS_REVIEW else state,
            message = message,
            createdAt = now,
            updatedAt = now
        )
    }

    private companion object {
        const val TAG = "ImportQueue"
        /** Not looked up yet, or TMDB or Drive couldn't be reached; goes on by itself. */
        const val WAITING = "Waiting to be looked up on TMDB."
        const val LOOK_UP_AGAIN_MS = 5 * 60_000L
    }
}

/** Whether the file at [path] is in [folder] or below it. */
fun isInFolder(path: String, folder: String): Boolean = Path.of(path).startsWith(Path.of(folder))
