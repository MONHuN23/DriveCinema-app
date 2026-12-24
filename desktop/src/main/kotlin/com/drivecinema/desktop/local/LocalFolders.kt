package com.drivecinema.desktop.local

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.core.local.LocalLibraryCrawler
import com.drivecinema.app.core.local.LocalLibraryIndexer
import com.drivecinema.app.core.logging.AppLog
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.drivecinema.desktop.importer.ImportAnswers
import com.drivecinema.desktop.importer.ImportFolderKind
import com.drivecinema.desktop.importer.Recognition
import com.drivecinema.desktop.importer.isInFolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.name

/** A listed folder as the last scan found it. */
data class LocalFolderStatus(
    val path: String,
    val isAvailable: Boolean,
    /** Videos found in the last scan, null before the first scan. */
    val videoCount: Int? = null,
    /** How many of them are films; the others are episodes. */
    val filmCount: Int = 0,
    val linkedToDrive: Int? = null,
    val possibleDuplicates: Int? = null,
    val leftOut: List<LeftOut> = emptyList()
)

data class LocalFoldersState(
    val folders: List<LocalFolderStatus> = emptyList(),
    val isScanning: Boolean = false
)

/**
 * Desktop local library: the listed folders join the catalog as their [NamedTree] shows them, with the same layout rules
 * and the same safe matching as on Android (shared crawler and indexer). Removing a folder or unplugging a drive only
 * hides its copies; nothing is deleted and watch history is never touched.
 */
class LocalFolders(
    private val scope: CoroutineScope,
    private val db: DriveCinemaDatabase,
    private val settings: FolderSettings,
    /** Runs after every scan, e.g. TMDB enrichment so local titles get posters too. */
    private val afterScan: suspend () -> Unit = {},
    /** What a download is, for those the import queue has no name for. */
    private val recognize: suspend (UnnamedDownload) -> Recognition = { Recognition.Unreachable },
    private val answers: ImportAnswers = ImportAnswers(null),
    private val autoScanEveryMs: Long = 60_000,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    /** The view the last crawl read. */
    private var tree: NamedTree? = null
    private val indexer = LocalLibraryIndexer(
        db,
        LocalLibraryCrawler(FileSystemTreeSource { dir ->
            val listed = settings.folders.value
            // Removed while it was being scanned.
            val folder = listed.firstOrNull { it.dir == dir } ?: throw IOException("$dir isn't listed any more")
            NamedTree.read(folder, listed, names).also { tree = it }
        }),
        runInTransaction = { block -> db.useWriterConnection { it.immediateTransaction { block() } } }
    )
    private val lock = Mutex()
    private val lookUpLock = Mutex()
    private val _state = MutableStateFlow(LocalFoldersState(settings.folders.value.map { LocalFolderStatus(it.path, isAvailable(it.path)) }))
    val state: StateFlow<LocalFoldersState> = _state.asStateFlow()

    /** What the known downloads are, by [ImportQueueEntity.keyOf]; as of the last scan. */
    @Volatile var names: Map<String, LibraryName> = emptyMap()
        private set
    /** Looked up in vain; asked again after the next full scan. */
    private val notSure = ConcurrentHashMap.newKeySet<String>()

    init {
        // A download recognised for its upload, or answered by the user, has a name here too.
        scope.launch {
            db.importQueueDao().observeAll().map(::namesIn).distinctUntilChanged().drop(1).collect { changed ->
                val now = answers.names.value + changed
                val keys = (now.keys + names.keys).filter { now[it] != names[it] }
                keys.mapNotNull { settings.folders.value.folderOf(pathOf(it))?.path }.forEach { filesChanged(it) }
            }
        }
    }

    /** At startup and after a sync: hide copies of missing or removed folders, then rescan the rest. */
    fun scanAll() = enqueue {
        notSure.clear()
        scan()
    }

    /** Returns an error message, or null when the folder was added (it is then scanned in the background). */
    suspend fun add(folder: Path): String? {
        val dir = folder.toAbsolutePath().normalize()
        if (!Files.isDirectory(dir)) return "That is not a folder."
        if (!Files.isReadable(dir)) return "DriveCinema can't read that folder."
        val listed = settings.folders.value
        if (listed.any { it.dir == dir }) return "That folder is already in the list."
        listed.firstOrNull { dir.startsWith(it.dir) }?.let { return "That folder is inside ${it.path}, which is already in the list." }
        listed.firstOrNull { it.dir.startsWith(dir) }?.let { return "${it.path} is inside that folder and already in the list." }
        val kind = withContext(ioDispatcher) { kindOf(dir) }
        settings.setFolders(settings.folders.value + LibraryFolder(dir.toString(), kind))
        enqueue { scan() }
        return null
    }

    fun remove(path: String) {
        settings.setFolders(settings.folders.value.filter { it.path != path })
        enqueue { scan() }
    }

    fun setKind(path: String, kind: FolderKind) {
        answers.forgetNames(path)
        settings.changeFolder(path) { it.copy(kind = kind) }
        enqueue {
            notSure.removeIf { isInFolder(pathOf(it).toString(), path) }
            scan(setOf(path))
        }
    }

    val folders: StateFlow<List<LibraryFolder>> get() = settings.folders

    fun setStream(path: String, on: Boolean) = settings.changeFolder(path) { it.copy(stream = on) }

    /** The user says that this copy isn't the title it looks like. */
    suspend fun keepSeparate(sourceKey: String) {
        settings.keepSeparate(sourceKey)
        db.mediaSourceDao().deletePendingMatch(sourceKey)
    }

    private val changed = LinkedHashSet<String>()
    private var autoScan: Job? = null

    /** IMP-009: something is new or gone in the listed folder [path]. Many changes make one scan, at most one a minute. */
    @Synchronized
    fun filesChanged(path: String) {
        changed += path
        if (autoScan == null) autoScan = scope.launch {
            while (true) {
                val paths = takeChanged() ?: break
                enqueue { scan(paths) }.join()
                delay(autoScanEveryMs)
            }
        }
    }

    @Synchronized
    private fun takeChanged(): Set<String>? {
        if (changed.isEmpty()) autoScan = null
        return changed.toSet().ifEmpty { null }.also { changed.clear() }
    }

    /** Reads the listed folders again, or [only] those. */
    private suspend fun scan(only: Set<String>? = null) {
        val saved = settings.folders.value.map { it.path }
        fun known(path: String) = _state.value.folders.firstOrNull { it.path == path }
        _state.value = LocalFoldersState(saved.map { known(it) ?: LocalFolderStatus(it, isAvailable(it)) }, isScanning = true)
        names = answers.names.value + namesIn(db.importQueueDao().observeAll().first())
        val available = saved.filter { isAvailable(it) }
        val unnamed = mutableListOf<UnnamedDownload>()
        val statuses = withContext(ioDispatcher) {
            // Copies in removed or currently missing folders stop being playable (not deleted).
            indexer.retireUnsavedFolders(available.map { FileSystemTreeSource.treeUriOf(Path.of(it)) })
            saved.map { path ->
                if (path !in available) return@map LocalFolderStatus(path, isAvailable = false)
                known(path)?.takeIf { only != null && path !in only && it.isAvailable }?.let { return@map it }
                try {
                    val result = indexer.indexFolder(FileSystemTreeSource.treeUriOf(Path.of(path)), keptSeparate = settings.keptSeparate())
                    unnamed += tree!!.unnamed
                    LocalFolderStatus(path, true, result.videosFound, result.films, result.linkedToExisting, result.possibleDuplicates, tree!!.leftOut)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Scanning $path failed: ${e.message}")
                    LocalFolderStatus(path, isAvailable = false)
                }
            }.also { linkUploads() }
        }
        _state.value = LocalFoldersState(folders = statuses)
        if (unnamed.isNotEmpty()) scope.launch { lookUpLock.withLock { lookUp(unnamed) } }
        runCatching { withContext(ioDispatcher) { afterScan() } }
            .onFailure { AppLog.w(TAG, "After-scan step failed: ${it.message}") }
    }

    /** What the user or the recognizer chose for the files of the import queue. */
    private fun namesIn(rows: List<ImportQueueEntity>): Map<String, LibraryName> = rows
        // A skipped video's place may come from an older version's rules, which took the file's own name.
        .filter { it.targetFolderPath != null && (it.state != ImportState.SKIPPED || it.fileName != Path.of(it.localPath).name) }
        .associate { it.importKey to LibraryName(it.targetFolderPath!!, it.fileName) }

    private suspend fun lookUp(downloads: List<UnnamedDownload>) {
        val found = HashMap<String, LibraryName>()
        for (download in downloads) {
            if (download.key in notSure || download.key in answers.names.value) continue
            when (val result = recognize(download)) {
                is Recognition.Sure -> found[download.key] = LibraryName(result.folderPath, result.fileName)
                is Recognition.Unsure -> notSure += download.key
                Recognition.Unreachable -> break
            }
        }
        if (found.isEmpty()) return
        answers.rememberNames(found)
        val folders = found.keys.mapNotNull { settings.folders.value.folderOf(pathOf(it))?.path }.toSet()
        enqueue { scan(folders) }
    }

    /**
     * BUG-030: an uploaded file and its copy on Drive are the same title, whatever their names say; the queue knows the
     * pair. A copy the user keeps separate stays so, and the watch history isn't touched.
     */
    private suspend fun linkUploads() {
        val dao = db.mediaSourceDao()
        val kept = settings.keptSeparate()
        for (row in db.importQueueDao().withState(ImportState.DONE)) {
            val file = Path.of(row.localPath)
            val key = file.toUri().toString()
            val own = dao.sourceItemId(key)?.takeIf { it.startsWith(LocalLibraryIndexer.LOCAL_ID_PREFIX) } ?: continue
            val onDrive = row.driveFileId?.let { dao.sourceItemId(it) } ?: continue
            if (own == onDrive || key in kept || keyOf(file) != row.importKey) continue
            dao.confirmSameTitle(key, onDrive)
        }
    }

    private fun keyOf(file: Path): String? =
        runCatching { ImportQueueEntity.keyOf(file.toString(), Files.size(file), Files.getLastModifiedTime(file).toMillis()) }.getOrNull()

    /** The file of an [ImportQueueEntity.keyOf]. */
    private fun pathOf(key: String): Path = Path.of(key.substringBeforeLast('|').substringBeforeLast('|'))

    /** What the folder looks like; the user can change it. */
    private fun kindOf(dir: Path): FolderKind {
        val folder = LibraryFolder(dir.toString(), FolderKind.BOTH)
        if (folder.libraryRoots().isNotEmpty()) return FolderKind.BOTH
        val tree = runCatching { NamedTree.read(folder, listOf(folder), emptyMap()) }.getOrNull() ?: return FolderKind.BOTH
        val files = tree.top.all().flatMap { it.files }.toList()
        val episodes = files.count { folder.layoutOf(it.path, emptyMap())?.first == ImportFolderKind.SERIES }
        val films = files.size - episodes + tree.leftOut.count { it.title == "Blu-ray disc" }
        return when {
            films > MOSTLY * episodes -> FolderKind.FILMS
            episodes > MOSTLY * films -> FolderKind.SERIES
            else -> FolderKind.BOTH
        }
    }

    private fun isAvailable(path: String): Boolean = Files.isDirectory(Path.of(path))

    @Volatile private var lastJob: Job? = null

    /** Scans run one after another; this waits for the last one started. */
    internal suspend fun awaitIdle() {
        lastJob?.join()
    }

    private fun enqueue(block: suspend () -> Unit): Job = scope.launch { lock.withLock { block() } }.also { lastJob = it }

    private companion object {
        const val TAG = "LocalFolders"
        /** "95 episodes and a film" is a folder of series. */
        const val MOSTLY = 4
    }
}
