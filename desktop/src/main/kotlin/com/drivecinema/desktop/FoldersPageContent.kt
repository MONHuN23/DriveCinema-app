package com.drivecinema.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.local.DuplicateReviews
import com.drivecinema.desktop.auth.SignInController
import com.drivecinema.desktop.host.FirewallState
import com.drivecinema.desktop.host.MediaHost
import com.drivecinema.desktop.host.WindowsFirewall
import com.drivecinema.desktop.importer.ImportQueue
import com.drivecinema.desktop.local.FileSystemTreeSource
import com.drivecinema.desktop.local.FolderChooser
import com.drivecinema.desktop.local.LocalFolders
import com.drivecinema.desktop.ui.FoldersActions
import com.drivecinema.desktop.ui.FoldersPage
import com.drivecinema.desktop.ui.FoldersScreen
import com.drivecinema.desktop.ui.ReviewActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.caprica.vlcj.binding.support.runtime.RuntimeUtil

/** The Folders page on the app's own services; [scope] outlives the page. */
@Composable
internal fun FoldersPageContent(
    localFolders: LocalFolders, importQueue: ImportQueue, mediaHost: MediaHost, signInController: SignInController,
    database: DriveCinemaDatabase, scope: CoroutineScope, openNamingHelper: (() -> Unit)?
) {
    val sources = database.mediaSourceDao()
    val folders by localFolders.folders.collectAsState()
    val posterRows by remember { sources.getFolderPostersFlow() }.collectAsState(emptyList())
    val duplicates by remember { sources.getPendingMatchesFlow().map { DuplicateReviews.load(sources, database.mediaDao()) } }.collectAsState(emptyList())
    var error by remember { mutableStateOf<String?>(null) }
    val host by mediaHost.status.collectAsState()
    // Looked at again for every code shown: the user may have changed the network since.
    val firewall by produceState(FirewallState.OPEN.takeIf { RuntimeUtil.isWindows() }, host.pairingPin) {
        if (value != null && host.pairingPin != null) value = withContext(Dispatchers.IO) { WindowsFirewall.state() }
    }
    val page = FoldersPage(
        folders = folders,
        scan = localFolders.state.collectAsState().value,
        posters = remember(folders, posterRows) {
            folders.associate { folder ->
                val root = FileSystemTreeSource.treeUriOf(folder.dir)
                folder.path to posterRows.filter { it.libraryRootId == root }.map { it.posterPath }
            }
        },
        import = importQueue.status.collectAsState().value,
        writeAccess = signInController.writeAccess.collectAsState().value,
        entries = remember { importQueue.entries }.collectAsState(emptyList()).value,
        questions = importQueue.questions.collectAsState().value,
        answered = importQueue.answered.collectAsState().value,
        uploadPosters = importQueue.posters.collectAsState().value,
        host = host,
        duplicates = duplicates,
        errorMessage = error,
        firewall = firewall
    )
    FoldersScreen(page, FoldersActions(
        add = { scope.launch { FolderChooser.chooseFolder()?.let { error = localFolders.add(it) } } },
        remove = { path ->
            error = null
            scope.launch {
                // Its waiting uploads leave the queue first.
                importQueue.setUpload(path, on = false)
                localFolders.remove(path)
            }
        },
        setKind = { path, kind ->
            scope.launch {
                localFolders.setKind(path, kind)
                importQueue.kindChanged(path)
            }
        },
        setStream = localFolders::setStream,
        setUpload = { path, on, withExisting -> scope.launch { error = importQueue.setUpload(path, on, withExisting) } },
        grantWriteAccess = { signInController.requestWriteAccess { scope.launch { importQueue.refreshAccess() } } },
        review = ReviewActions(
            onAnswer = { key, answer -> importQueue.answer(key, answer) },
            onUploadAnyway = { importQueue.uploadAnyway(it) },
            onDontUpload = { importQueue.dontUpload(it) },
            onUndo = { importQueue.undo(it) },
            search = importQueue::searchAnswers,
            onLeave = importQueue::forgetAnswered
        ),
        pause = importQueue::setPaused,
        resumeAfterStop = importQueue::resumeAfterStop,
        setUploadLimit = importQueue::setUploadLimit,
        retry = { importQueue.retry(it) },
        cancel = { importQueue.cancel(it) },
        clearFinished = { importQueue.clearFinished() },
        startPairing = { mediaHost.startPairing() },
        cancelPairing = mediaHost::cancelPairing,
        removeDevice = mediaHost::removeDevice,
        setAllowVpn = mediaHost::setAllowVpn,
        sameTitle = { key, itemId -> scope.launch { sources.confirmSameTitle(key, itemId) } },
        keepSeparate = { key -> scope.launch { localFolders.keepSeparate(key) } },
        openNamingHelper = openNamingHelper
    ))
}
