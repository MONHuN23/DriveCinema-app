package com.drivecinema.desktop

import com.drivecinema.app.core.browse.ListSort
import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleQuery
import com.drivecinema.app.core.browse.TitleSearch
import com.drivecinema.app.core.browse.containing
import com.drivecinema.app.core.browse.relatedTitles
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.lists.ListActions
import com.drivecinema.app.core.lists.listMenu
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.player.ContinueWatching
import com.drivecinema.desktop.ui.ListMenuButton
import com.drivecinema.desktop.ui.ListsScreen
import com.drivecinema.desktop.ui.TitleActions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.drivecinema.app.core.devicesync.AppDataClient
import com.drivecinema.app.core.devicesync.DeviceSync
import com.drivecinema.app.core.devicesync.DeviceSyncController
import com.drivecinema.app.core.devicesync.DeviceSyncIdentity
import com.drivecinema.app.core.devicesync.DeviceSyncRunner.Trigger
import com.drivecinema.app.core.devicesync.DeviceSyncSwitch
import com.drivecinema.app.core.devicesync.FolderWishes
import com.drivecinema.app.core.lists.UserLists
import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.metadata.TmdbClient
import com.drivecinema.app.core.skipintro.SkipIntroLookup
import com.drivecinema.desktop.library.DesktopSkipIntro
import com.drivecinema.app.core.network.GoogleDriveGateway
import com.drivecinema.app.core.sync.DriveLibrarySyncEngine
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.naming.NamingCheckModel
import com.drivecinema.app.core.naming.NamingCheckState
import com.drivecinema.app.core.naming.NamingGuideModel
import com.drivecinema.app.core.naming.NamingLibraryTitle
import com.drivecinema.app.core.naming.NamingPick
import com.drivecinema.app.core.sync.FolderQueueCrawler
import com.drivecinema.desktop.naming.DesktopNaming
import com.drivecinema.desktop.naming.LocalSeriesFiles
import com.drivecinema.desktop.naming.OrganizerState
import com.drivecinema.desktop.naming.RenameUndoJournal
import com.drivecinema.desktop.ui.DesktopNamingCheckActions
import com.drivecinema.desktop.ui.DesktopNamingHelperActions
import com.drivecinema.desktop.ui.CloseDialog
import com.drivecinema.desktop.ui.DriveFolders
import com.drivecinema.desktop.ui.FilesOnDrive
import com.drivecinema.desktop.ui.NamingCheckScreen
import com.drivecinema.desktop.ui.NamingHelperScreen
import com.drivecinema.desktop.auth.BrowserLauncher
import com.drivecinema.desktop.auth.DesktopOAuthConfig
import com.drivecinema.desktop.auth.DesktopSignIn
import com.drivecinema.desktop.auth.OAuthTokenClient
import com.drivecinema.desktop.auth.SessionRepository
import com.drivecinema.desktop.auth.SignInController
import com.drivecinema.desktop.auth.SignInUiState
import com.drivecinema.desktop.browse.BrowseKind
import com.drivecinema.desktop.browse.BrowseModels
import com.drivecinema.desktop.ui.AccountMenuActions
import com.drivecinema.desktop.ui.BrowseScreen
import com.drivecinema.desktop.ui.BulkOrganizerActions
import com.drivecinema.desktop.ui.FILE_PREVIEW_MS
import com.drivecinema.desktop.ui.CollectionScreen
import com.drivecinema.desktop.ui.LibraryTopBar
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.drivecinema.desktop.browse.HomeContent
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.desktop.library.DesktopDatabase
import com.drivecinema.desktop.library.DesktopSettings
import com.drivecinema.desktop.library.LibraryService
import com.drivecinema.desktop.library.LibraryState
import com.drivecinema.desktop.local.FileSystemTreeSource
import com.drivecinema.desktop.library.LibraryFolderSetting
import com.drivecinema.desktop.importer.DownloadRecognizer
import com.drivecinema.desktop.importer.ImportAnswers
import com.drivecinema.desktop.importer.ImportQueue
import com.drivecinema.desktop.host.MediaHost
import com.drivecinema.desktop.host.DesktopPcs
import com.drivecinema.desktop.host.DesktopPairedHostStore
import com.drivecinema.app.core.host.HostLibrarySync
import com.drivecinema.desktop.ui.PcsActions
import com.drivecinema.desktop.ui.PcsScreen
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.drivecinema.desktop.security.CredentialStores
import com.drivecinema.desktop.ui.AccountInfo
import com.drivecinema.desktop.ui.appIconPainter
import com.drivecinema.desktop.ui.DiscoveringScreen
import com.drivecinema.desktop.ui.DriveCinemaDesktopTheme
import com.drivecinema.desktop.ui.FolderPickerScreen
import com.drivecinema.desktop.ui.HomeScreen
import com.drivecinema.desktop.ui.ImageLoader
import com.drivecinema.desktop.ui.LocalImageLoader
import com.drivecinema.desktop.ui.MovieDetailsScreen
import com.drivecinema.desktop.ui.PlaybackRequest
import com.drivecinema.desktop.ui.PlayerScreen
import com.drivecinema.desktop.player.DesktopPlayback
import com.drivecinema.desktop.player.DriveStreamProxy
import com.drivecinema.desktop.player.ProgressRecorder
import com.drivecinema.desktop.player.ResolvedRequest
import com.drivecinema.desktop.player.SlowChoice
import com.drivecinema.desktop.player.playClip
import com.drivecinema.desktop.player.playPreview
import com.drivecinema.desktop.player.VlcAvailability
import com.drivecinema.desktop.player.HostStreamProxy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.window.WindowPlacement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import com.drivecinema.desktop.ui.SearchScreen
import com.drivecinema.desktop.ui.SeriesDetailsScreen
import com.drivecinema.desktop.ui.HelpCenterScreen
import com.drivecinema.desktop.ui.SettingsPage
import com.drivecinema.desktop.ui.SettingsScaffold
import com.drivecinema.desktop.ui.SettingsShellActions
import com.drivecinema.desktop.ui.GeneralActions
import com.drivecinema.desktop.ui.GeneralScreen
import com.drivecinema.desktop.ui.GeneralState
import com.drivecinema.desktop.ui.design.DesktopPopups
import com.drivecinema.desktop.ui.importLeft
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import com.drivecinema.desktop.local.FolderChooser
import com.drivecinema.desktop.local.LocalFolders
import com.drivecinema.app.core.metadata.OpenSubtitlesClient
import com.drivecinema.desktop.naming.DesktopBulkOrganizer
import com.drivecinema.desktop.naming.FileClues
import com.drivecinema.desktop.naming.OpenSubtitlesKey
import com.drivecinema.desktop.naming.StorageKind
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.drivecinema.desktop.ui.SignInScreen
import com.drivecinema.desktop.ui.PlayerMenu
import com.drivecinema.desktop.ui.PlayerNeighbours
import com.drivecinema.app.core.player.PlayerItemInfo
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import kotlin.system.exitProcess
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Progress writes run one at a time and outlive the player screen. */
@OptIn(ExperimentalCoroutinesApi::class)
private val progressScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

fun main() {
    LinuxUiScale.apply()?.let { AppLog.i("DriveCinemaDesktop", "UI scale ${it}x from Xft.dpi") }
    val dataDir = AppDataDirectory.ensure()
    AppLog.i("DriveCinemaDesktop", "Data directory: ${dataDir.absolutePath}")

    val oauthConfig = DesktopOAuthConfig.load()
    val credentialStore = CredentialStores.forCurrentOs(dataDir)
    AppLog.i("DriveCinemaDesktop", "Sign-in is stored in the ${credentialStore.description}")
    if (!oauthConfig.isConfigured) AppLog.w("DriveCinemaDesktop", "Desktop OAuth client not configured (local.properties)")

    // Library: the shared database and sync engine, the same code as on Android.
    // Library calls (Drive listing, TMDB, images); large folders can answer slowly. Streaming uses its own client.
    val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    DesktopDatabase.newerSchemaVersion(dataDir)?.let { stored ->
        AppLog.w("DriveCinemaDesktop", "Database version $stored is newer than this app (${DriveCinemaDatabase.SCHEMA_VERSION})")
        javax.swing.JOptionPane.showMessageDialog(
            null,
            "Your DriveCinema data was saved by a newer version of the app.\n" +
                "Install the latest DriveCinema to open it. Your library and watch history are kept.",
            "DriveCinema",
            javax.swing.JOptionPane.ERROR_MESSAGE
        )
        exitProcess(1)
    }
    val database = DesktopDatabase.open(dataDir)
    val settings = DesktopSettings(File(dataDir, "settings.json"))
    val gateway = GoogleDriveGateway(httpClient)
    val tmdbClient = TmdbClient(httpClient, apiKey = DesktopBuildConfig.tmdbApiKey)
    // Milestone R: the naming helper and the Naming check (TMDB, series folders read read-only).
    val naming = DesktopNaming(tmdbClient, tmdbAvailable = DesktopBuildConfig.tmdbApiKey.isNotEmpty(), FolderQueueCrawler(httpClient))
    val syncEngine = DriveLibrarySyncEngine(FolderQueueCrawler(httpClient), database.mediaDao(), database.syncMetadataDao(), tmdbClient, userLists = UserLists(database.userListDao()))
    val browse = BrowseModels(database)
    // Task I.2: other PCs this computer streams from (pairings in a user-private file).
    val hostSync = HostLibrarySync(
        database,
        DesktopPairedHostStore(File(dataDir, "paired-hosts.json")),
        runInTransaction = { block -> database.useWriterConnection { it.immediateTransaction { block() } } }
    )
    val playback = DesktopPlayback(database, hosts = hostSync)
    val imageLoader = ImageLoader(File(dataDir, "cache/images"), httpClient)
    // Milestone O: its own plain HTTP client (never the Drive client); jpackage sets the version property.
    val appVersion = System.getProperty("jpackage.app-version") ?: "dev"
    // FEAT-026: asks only with the user's own key, and also without the Drive client.
    val openSubtitlesKey = OpenSubtitlesKey(File(dataDir, "opensubtitles-key"))
    val openSubtitles = OpenSubtitlesClient(OpenSubtitlesClient.httpClient(appVersion), openSubtitlesKey::get)
    val skipIntro = DesktopSkipIntro(
        settings,
        SkipIntroLookup.create(
            File(dataDir, "cache/skip-intro-cache.json"),
            tmdbClient,
            userAgent = "DriveCinema/$appVersion (Desktop)"
        ),
        database.mediaDao()
    )

    application {
        val navigator = remember { DesktopNavigator() }
        val scope = rememberCoroutineScope()
        val signIn = remember { DesktopSignIn(oauthConfig) }
        val signInController = remember {
            SignInController(
                scope, oauthConfig.isConfigured,
                signIn = { onUrl -> signIn.signIn(onUrl) },
                sessions = SessionRepository(credentialStore, OAuthTokenClient(oauthConfig)),
                grantWriteAccess = { current, onUrl -> signIn.grantDriveWriteAccess(current, onUrl) },
                grantDeviceSync = { current, onUrl -> signIn.grantDeviceSync(current, onUrl) },
                revoke = { token -> OAuthTokenClient(oauthConfig).revoke(token) }
            ).also { it.restoreSession() }
        }
        val library = remember { LibraryService(scope, gateway, syncEngine, settings) }
        val importAnswers = remember { ImportAnswers(File(dataDir, "import-answers.json")) }
        val importQueue = remember {
            ImportQueue(scope, database, settings, afterUploads = { library.refresh() }, recognizer = DownloadRecognizer(tmdbClient, importAnswers), answers = importAnswers)
        }
        val folderWishes = remember { FolderWishes(File(dataDir, "folder-wishes.json")) }
        // Milestone Q: watch progress through the Google account's Drive app folder, when switched on.
        val deviceSync = remember {
            DeviceSyncController(
                switch = object : DeviceSyncSwitch {
                    override fun isEnabled() = settings.deviceSyncEnabled()
                    override fun setEnabled(enabled: Boolean) = settings.setDeviceSyncEnabled(enabled)
                },
                needsPermissionText = "Google didn't give DriveCinema its app folder. Turn \"Sync with my devices\" on again to allow it.",
                accessToken = {
                    (signInController.state.value as? SignInUiState.SignedIn)?.session?.tokenProvider?.let { tokens ->
                        withContext(Dispatchers.IO) { runCatching { tokens.getAccessToken() }.getOrNull() }
                    }
                },
                sync = DeviceSync(
                    database.deviceSyncDao(),
                    database.userListDao(),
                    AppDataClient(httpClient),
                    DeviceSyncIdentity(settings.deviceSyncId(), desktopDeviceName(), "desktop"),
                    folderWishes,
                    folderMaker = importQueue::folderMaker
                )::run
            )
        }
        LaunchedEffect(deviceSync) { deviceSync.syncListChanges(database.userListDao().lastChangeFlow()) }
        // FEAT-031: a PC left running makes the folders asked for on the phone or TV, and at once when it may write.
        LaunchedEffect(deviceSync) {
            while (true) {
                delay(FOLDER_WISHES_EVERY_MS)
                deviceSync.syncNow(Trigger.FOREGROUND)
            }
        }
        LaunchedEffect(deviceSync) {
            importQueue.status.map { it.hasWriteAccess == true }.distinctUntilChanged().collect { mayWrite ->
                if (mayWrite && folderWishes.unanswered.value.isNotEmpty()) deviceSync.syncNow(Trigger.REFRESH)
            }
        }
        val localFolders = remember {
            LocalFolders(scope, database, settings, afterScan = { syncEngine.enrichExistingCatalog() }, recognize = importQueue::recognize, answers = importAnswers).also { it.scanAll() }
        }
        LaunchedEffect(localFolders) { importQueue.changedFolders.collect(localFolders::filesChanged) }
        // BUG-030: what was uploaded is on Drive's list now, so its two copies become one title.
        LaunchedEffect(localFolders) {
            library.state.map { (it as? LibraryState.Ready)?.isSyncing == true }.distinctUntilChanged().drop(1).filter { !it }.collect { localFolders.scanAll() }
        }
        val mediaHost = remember {
            MediaHost(dataDir, settings, folders = { settings.folders.value }, names = { localFolders.names })
        }
        LaunchedEffect(mediaHost) { settings.folders.collect { withContext(Dispatchers.IO) { mediaHost.foldersChanged() } } }
        val pcs = remember { DesktopPcs(scope, hostSync, ownHostId = { runCatching { mediaHost.hostId() }.getOrNull() }, afterSync = { syncEngine.enrichExistingCatalog() }) }
        val hostProxy = remember { HostStreamProxy(hostSync) }
        // FEAT-025: renames the user's files, only after they confirmed the preview. In the app's scope: a batch goes on
        // when its page is left.
        val organizerFor = { onChanged: () -> Unit ->
            DesktopBulkOrganizer(
                scope, tmdbClient, RenameUndoJournal(File(dataDir, "rename-journal")), importQueue, localFolders, database,
                refreshLibrary = { library.refresh() },
                sharedFolders = { settings.folders.value.filter { it.stream }.map { it.path } },
                onChanged = onChanged,
                clues = FileClues(importQueue::openDrive, openSubtitles)
            )
        }
        // The player's open menu; up here because the window handles Esc.
        var playerMenu by remember { mutableStateOf<PlayerMenu?>(null) }
        val windowState = rememberWindowState(size = DpSize(1280.dp, 800.dp))
        val isFullscreen = windowState.placement == WindowPlacement.Fullscreen
        val toggleFullscreen = {
            windowState.placement = if (isFullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen
        }
        val quit = {
            hostProxy.close()
            mediaHost.close()
            database.close()
            exitApplication()
        }
        var isClosing by remember { mutableStateOf(false) }
        Window(
            onCloseRequest = { if (importQueue.uploadingKey == null) quit() else isClosing = true },
            title = "DriveCinema",
            icon = remember { appIconPainter() },
            state = windowState,
            onPreviewKeyEvent = { event ->
                if (event.type != KeyEventType.KeyDown) return@Window false
                when (val action = DesktopKeys.action(event.key, event.isCtrlPressed, isFullscreen, navigator.current, library.state.value, playerMenu != null, DesktopPopups.isOpen)) {
                    null -> false
                    DesktopKeyAction.CloseMenu -> { playerMenu = null; true }
                    DesktopKeyAction.LeaveFullscreen -> { windowState.placement = WindowPlacement.Floating; true }
                    DesktopKeyAction.Back -> navigator.back()
                    DesktopKeyAction.CloseFolderPicker -> { library.closeFolderPicker(); true }
                    DesktopKeyAction.OpenSearch -> { navigator.navigate(DesktopScreen.Search); true }
                    is DesktopKeyAction.OpenSection -> { navigator.openSection(action.screen); true }
                    DesktopKeyAction.Ignore -> true
                }
            }
        ) {
            DriveCinemaDesktopTheme {
                CompositionLocalProvider(LocalImageLoader provides imageLoader) {
                    DesktopApp(
                        navigator, signInController, library, browse, playback, localFolders, importQueue, mediaHost, pcs, hostProxy,
                        libraryFolder = { email -> settings.libraryFolder(email) },
                        isFullscreen = isFullscreen,
                        onToggleFullscreen = toggleFullscreen,
                        playerMenu = playerMenu,
                        onPlayerMenu = { playerMenu = it },
                        onLeavePlayer = { if (windowState.placement == WindowPlacement.Fullscreen) windowState.placement = WindowPlacement.Floating },
                        storageNotice = if (credentialStore.isSystemKeyring) null else
                            "No system keyring found: your sign-in is kept in a file only your user can read.",
                        skipIntro = skipIntro,
                        deviceSync = deviceSync,
                        folderWishes = folderWishes,
                        naming = naming,
                        organizerFor = organizerFor,
                        recentSearches = RecentSearches(settings::recentSearches, settings::setRecentSearches),
                        collectionGrouping = CollectionGrouping(settings::groupsCollections, settings::setGroupsCollections),
                        previewSetting = PreviewSetting(settings::previewMode, settings::setPreviewMode),
                        openSubtitlesKey = openSubtitlesKey
                    )
                    if (isClosing) {
                        val key = remember { importQueue.uploadingKey }
                        val uploading = remember { importQueue.entries }.collectAsState(emptyList()).value.firstOrNull { it.importKey == key }
                        CloseDialog(uploading, onClose = quit, onKeep = { isClosing = false })
                    }
                }
            }
        }
    }
}

/** What needs the open Drive library's write access; null without a library: there is nowhere to create a folder. */
@Composable
private fun driveFolders(
    importQueue: ImportQueue, signInController: SignInController, scope: CoroutineScope, folderWishes: FolderWishes? = null, files: FilesOnDrive? = null
): DriveFolders? {
    val status by importQueue.status.collectAsState()
    val writeAccess by signInController.writeAccess.collectAsState()
    if (status.libraryName == null) return null
    return DriveFolders(
        mayWrite = status.hasWriteAccess,
        access = writeAccess,
        requestAccess = { onGranted ->
            signInController.requestWriteAccess { scope.launch { importQueue.refreshAccess(); onGranted() } }
        },
        create = importQueue::createFolders,
        open = { BrowserLauncher.open("https://drive.google.com/drive/folders/$it") },
        askedFor = folderWishes?.unanswered?.collectAsState()?.value?.size ?: 0,
        files = files
    )
}

/** The Drive folder of the library's show [tmdbId] and the number of its files (FEAT-028); of two folders the fuller one. */
private fun seriesOnDrive(database: DriveCinemaDatabase, tmdbId: Int): Flow<Pair<String, Int>?> =
    database.mediaDao().getAllSeriesFlow().map { all ->
        all.filter { it.tmdbId == tmdbId && DesktopNaming.isDriveSeries(it.id) }
            .map { show -> show.id to database.mediaSourceDao().getAvailableSourcesForSeriesFlow(show.id).first().count { it.kind == SourceKind.DRIVE } }
            .filter { it.second > 0 }.maxByOrNull { it.second }
    }

/** The first look for VLC takes a while: not on the UI thread. */
@Composable
private fun canPlay(): Boolean = produceState(false) { value = withContext(Dispatchers.IO) { VlcAvailability.isAvailable } }.value

/** [proxy]: plays files on Drive; [canPlay]: VLC is there. */
private fun organizerActions(
    organizer: DesktopBulkOrganizer, scope: CoroutineScope, proxy: DriveStreamProxy?, canPlay: Boolean, open: (List<Path>) -> Unit
) = BulkOrganizerActions(
    open = open,
    addFiles = { scope.launch { FolderChooser.chooseVideos("Choose episodes of one series").ifEmpty { null }?.let(open) } },
    addFolder = { scope.launch { FolderChooser.chooseFolder("Choose a series folder")?.let { open(listOf(it)) } } },
    searchShow = organizer::searchShow,
    chooseShow = organizer::chooseShow,
    retry = organizer::retry,
    setSeason = organizer::setSeason,
    pick = organizer::pick,
    setChecked = organizer::setChecked,
    seasons = organizer::seasons,
    episodes = organizer::episodes,
    preview = if (!canPlay || organizer.state.value.source?.kind == StorageKind.DRIVE && proxy == null) null else { file, onPicture ->
        val isDrive = organizer.state.value.source?.kind == StorageKind.DRIVE
        // After the opening scene, where the title often is; a short file from its start.
        val startMs = (file.durationSeconds ?: 0) * 1000L / 10
        (if (isDrive) proxy?.urlFor(file.id) else Path.of(file.id).toUri().toString())
            ?.let { playClip(it, startMs.coerceAtMost(MAX_PREVIEW_START_MS), withSound = true, FILE_PREVIEW_MS, onPicture) }
    },
    apply = organizer::apply,
    retryRemaining = organizer::retryRemaining,
    undoLast = organizer::undoLast,
    close = organizer::close
)

private const val MAX_PREVIEW_START_MS = 120_000L
private const val FOLDER_WISHES_EVERY_MS = 5 * 60_000L

/** Where the search page's recent searches are kept. */
class RecentSearches(val load: () -> List<String>, val save: (List<String>) -> Unit)

/** Where the Films page's "Group collections" is kept. */
class CollectionGrouping(val load: () -> Boolean, val save: (Boolean) -> Unit)

/** Where the settings' "Previews" is kept. */
class PreviewSetting(val load: () -> PreviewMode, val save: (PreviewMode) -> Unit)

@Composable
fun DesktopApp(
    navigator: DesktopNavigator,
    signInController: SignInController,
    library: LibraryService,
    browse: BrowseModels,
    playback: DesktopPlayback,
    localFolders: LocalFolders,
    importQueue: ImportQueue,
    mediaHost: MediaHost,
    pcs: DesktopPcs,
    hostProxy: HostStreamProxy,
    libraryFolder: (accountEmail: String) -> LibraryFolderSetting?,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    playerMenu: PlayerMenu?,
    onPlayerMenu: (PlayerMenu?) -> Unit,
    onLeavePlayer: () -> Unit,
    storageNotice: String? = null,
    skipIntro: DesktopSkipIntro? = null,
    deviceSync: DeviceSyncController? = null,
    folderWishes: FolderWishes? = null,
    naming: DesktopNaming? = null,
    organizerFor: ((onChanged: () -> Unit) -> DesktopBulkOrganizer)? = null,
    recentSearches: RecentSearches = RecentSearches({ emptyList() }, {}),
    collectionGrouping: CollectionGrouping = CollectionGrouping({ true }, {}),
    previewSetting: PreviewSetting = PreviewSetting({ PreviewMode.OFF }, {}),
    openSubtitlesKey: OpenSubtitlesKey? = null
) {
    var hasOpenSubtitlesKey by remember { mutableStateOf(openSubtitlesKey?.get() != null) }
    var previewMode by remember { mutableStateOf(previewSetting.load()) }
    var groupsCollections by remember { mutableStateOf(collectionGrouping.load()) }
    var skipIntroOn by remember { mutableStateOf(skipIntro?.isEnabled() ?: false) }
    val deviceSyncOn = deviceSync?.enabled?.collectAsState()?.value
    val deviceSyncStatus = deviceSync?.status?.collectAsState()?.value
    val backStack by navigator.backStack.collectAsState()
    val signInState by signInController.state.collectAsState()
    val libraryState by library.state.collectAsState()
    val scope = rememberCoroutineScope()
    val session = (signInState as? SignInUiState.SignedIn)?.session
    val clipboard = LocalClipboardManager.current
    // Task R.3: the naming helper's search and loaded seasons stay while the app runs (moving between pages keeps them).
    val namingGuide = remember(naming) { naming?.let { NamingGuideModel(NamingGuide(it.tmdb), scope, it.tmdbAvailable) } }
    val helperOrganizer = remember(organizerFor != null) { organizerFor?.invoke {} }

    // Task L.1: library content, scroll positions and the views' sort/filters live here, above the screens, so
    // they are kept while the app runs (opening a title and coming back returns to the same place).
    val homeContent by remember { browse.home() }.collectAsState(HomeContent())
    val homeList = rememberLazyListState()
    val browseGrids = BrowseKind.entries.associateWith { rememberLazyGridState() }
    var browseFilters by remember { mutableStateOf(BrowseKind.entries.associateWith { CatalogFilter() }) }
    val listActions = remember { ListActions(UserLists(playback.database.userListDao()), scope) }
    var listId by remember { mutableStateOf(UserListEntity.WATCHLIST_ID) }
    var listSort by remember { mutableStateOf(ListSort.ADDED) }
    val listGrid = rememberLazyGridState()
    var homePick by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf(TitleQuery()) }
    // Kept while a title found is open, empty the next time search opens.
    val searchIsOpen = DesktopScreen.Search in backStack
    LaunchedEffect(searchIsOpen) { if (!searchIsOpen) searchQuery = TitleQuery() }

    // One streaming proxy per signed-in session (it streams with that session's tokens).
    val proxy = remember(session) { session?.let { DriveStreamProxy(it.tokenProvider) } }
    DisposableEffect(proxy) { onDispose { proxy?.close() } }

    // Signing in starts the library and opens Home; signing out stops it and returns to sign-in.
    LaunchedEffect(session) {
        if (session != null) {
            library.start(session)
            navigator.resetTo(DesktopScreen.Home)
        } else {
            library.stop()
            if (navigator.current != DesktopScreen.SignIn && signInState !is SignInUiState.NotConfigured) {
                navigator.resetTo(DesktopScreen.SignIn)
            }
        }
    }

    // Task I.1: the import queue runs while signed in with a chosen library (and only with write access).
    val readyLibrary = (libraryState as? LibraryState.Ready)?.folderName
    LaunchedEffect(session, readyLibrary) {
        val folder = session?.let { libraryFolder(it.user.emailAddress) }
        if (session != null && readyLibrary != null && folder != null) {
            importQueue.attach(session.tokenProvider, folder.folderId, folder.folderName)
            pcs.syncAll()
        } else {
            importQueue.detach()
        }
    }

    // Milestone Q: sync after each library sync (start, Refresh), when a video closes and when the window gets the focus.
    val librarySyncing = (libraryState as? LibraryState.Ready)?.isSyncing
    LaunchedEffect(session, librarySyncing) {
        if (session != null && librarySyncing == false) deviceSync?.syncNow(Trigger.REFRESH)
    }
    val isPlaying = backStack.last() is DesktopScreen.Player
    var wasPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(isPlaying) {
        if (wasPlaying && !isPlaying) deviceSync?.syncNow(Trigger.PLAYER_CLOSED)
        wasPlaying = isPlaying
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) {
        if (windowFocused && session != null && librarySyncing == false) deviceSync?.syncNow(Trigger.FOREGROUND)
    }

    // Folder discovery and choice take over the window until a library exists.
    if (session != null) {
        when (val state = libraryState) {
            LibraryState.Discovering -> { DiscoveringScreen(); return }
            is LibraryState.ChoosingFolder -> {
                FolderPickerScreen(
                    state = state,
                    onChoose = library::chooseFolder,
                    onCancel = library::closeFolderPicker,
                    onRetry = library::openFolderPicker,
                    lookInside = library::lookInside
                )
                return
            }
            else -> Unit
        }
    }

    val openMovie = { id: String, title: String -> navigator.navigate(DesktopScreen.MovieDetails(id, title)) }
    val openSeries = { id: String, title: String -> navigator.navigate(DesktopScreen.SeriesDetails(id, title)) }
    val play = { id: String, title: String, fromStart: Boolean -> navigator.navigate(DesktopScreen.Player(id, title, fromStart)) }
    val playNext = { item: ContinueWatchingItem -> play(item.id, ContinueWatching.playerTitle(item), false) }
    val titleActions = remember(browse, proxy, previewMode) {
        TitleActions(
            open = { card ->
                val seriesId = card.series?.id ?: card.resume?.seriesId
                val collection = card.collection
                if (collection != null) navigator.navigate(DesktopScreen.Collection(collection.info.collectionId))
                else if (seriesId != null) openSeries(seriesId, card.title) else openMovie(card.movie?.id ?: card.resume!!.id, card.title)
            },
            play = { card ->
                val resume = card.resume
                val movie = card.movie
                val series = card.series
                when {
                    resume != null -> playNext(resume)
                    movie != null -> play(movie.id, movie.title, false)
                    series != null -> scope.launch { browse.nextEpisode(series.id)?.let(playNext) }
                }
            },
            next = { card -> card.series?.let { browse.nextEpisode(it.id) } },
            preview = if (previewMode == PreviewMode.OFF) null else { card, onPicture ->
                playPreview(card, withSound = previewMode == PreviewMode.SOUND, resolve = { playback.resolve(it, fromStart = false, proxy, hostProxy) }, onPicture)
            }
        )
    }
    val readyState = libraryState as? LibraryState.Ready
    val account = session?.user?.let { AccountInfo(it.displayName, it.emailAddress, it.photoLink) }
    val openNamingHelper: (() -> Unit)? = if (naming != null) { { navigator.navigate(DesktopScreen.NamingHelper) } } else null
    // Only the menu's words: the queue itself changes with every uploaded chunk.
    val importLeft by remember {
        importQueue.entries.map { entries -> importLeft(entries.map { it.state }) }.distinctUntilChanged()
    }.collectAsState(null)
    val signOut = {
        // Milestone Q: the next sign-in is read-only; turning sync on again asks for the app folder.
        deviceSync?.disable()
        folderWishes?.clear()
        signInController.signOut()
    }
    val setDeviceSync = { on: Boolean ->
        val sync = deviceSync
        if (sync != null) scope.launch {
            if (!on) {
                sync.disable()
            } else {
                sync.showStatus("Waiting for Google in your browser…")
                val refused = signInController.requestDeviceSyncAccess { url, opened ->
                    if (!opened) sync.showStatus("Open this page to allow sync: $url")
                }
                if (refused == null) sync.turnOn() else sync.grantRefused(refused)
            }
        }
        Unit
    }
    val topBar = LibraryTopBar(
        library = libraryState,
        account = account,
        section = DesktopNavigator.sectionOf(backStack),
        onSection = navigator::openSection,
        onSearch = { navigator.navigate(DesktopScreen.Search) },
        menu = AccountMenuActions(
            onRefresh = library::refresh.takeIf { readyState != null && !readyState.isSyncing },
            onSettings = { navigator.openSettingsPage(DesktopScreen.General) },
            onNamingHelper = openNamingHelper,
            onFolders = { navigator.openSettingsPage(DesktopScreen.Folders) },
            importLeft = importLeft,
            onOpenGuide = { navigator.navigate(DesktopScreen.SetupGuide()) },
            onSignOut = signOut.takeIf { session != null },
            titleCount = homeContent.films.size + homeContent.series.size
        )
    )

    // Task P.6 (D-P3): the settings shell's side list; its pages take each other's place.
    val shell = SettingsShellActions(
        open = navigator::openSettingsPage,
        back = { navigator.back() },
        account = account
    )

    when (val screen = backStack.last()) {
        DesktopScreen.SignIn -> SignInScreen(
            posters = produceState(emptyList<String>()) { value = naming?.tmdb?.popularPosters().orEmpty() }.value,
            state = signInState,
            onSignIn = signInController::startSignIn,
            onCancel = signInController::cancel,
            onPreviewLayout = { navigator.resetTo(DesktopScreen.Home) },
            storageNotice = storageNotice,
            onOpenGuide = { navigator.navigate(DesktopScreen.SetupGuide()) }
        )
        is DesktopScreen.SetupGuide -> HelpCenterScreen(onBack = { navigator.back() }, initialTopicId = screen.topicId, onNamingHelper = openNamingHelper)
        DesktopScreen.General -> SettingsScaffold(SettingsPage.GENERAL, shell) {
            GeneralScreen(
                GeneralState(
                    library = readyState,
                    films = homeContent.films.size,
                    series = homeContent.series.size,
                    account = account,
                    skipIntro = if (skipIntro != null) skipIntroOn else null,
                    previews = previewMode,
                    deviceSync = deviceSyncOn.takeIf { session != null },
                    deviceSyncStatus = deviceSyncStatus,
                    hasOpenSubtitlesKey = if (openSubtitlesKey != null) hasOpenSubtitlesKey else null,
                    hasWriteAccess = importQueue.status.collectAsState().value.hasWriteAccess == true
                ),
                GeneralActions(
                    changeFolder = library::openFolderPicker,
                    refresh = library::refresh,
                    setSkipIntro = {
                        skipIntroOn = it
                        skipIntro?.setEnabled(it)
                    },
                    setPreviews = {
                        previewMode = it
                        previewSetting.save(it)
                    },
                    setDeviceSync = setDeviceSync,
                    syncNow = { scope.launch { deviceSync?.syncNow(Trigger.REFRESH) } },
                    setOpenSubtitlesKey = { key ->
                        (openSubtitlesKey?.set(key) ?: false).also { hasOpenSubtitlesKey = openSubtitlesKey?.get() != null }
                    },
                    getOpenSubtitlesKey = { BrowserLauncher.open("https://www.opensubtitles.com/en/consumers") },
                    signOut = signOut,
                    removeWriteAccess = signInController::removeWriteAccessAndSignOut
                )
            )
        }
        DesktopScreen.Folders -> SettingsScaffold(SettingsPage.FOLDERS, shell) {
            FoldersPageContent(localFolders, importQueue, mediaHost, signInController, playback.database, scope, openNamingHelper)
        }
        DesktopScreen.Pcs -> SettingsScaffold(SettingsPage.PCS, shell) {
            val state by pcs.state.collectAsState()
            PcsScreen(
                state = state,
                actions = PcsActions(
                    onSearch = pcs::search,
                    onPair = { address, pin -> pcs.pair(address, pin, vpnAddress = "") },
                    onSetVpnAddress = pcs::setVpnAddress,
                    onRemove = { pcs.remove(it) },
                    onCheckNow = { pcs.syncAll() }
                )
            )
        }
        DesktopScreen.NamingHelper -> {
            val guide = namingGuide
            if (guide != null) {
                val state by guide.state.collectAsState()
                val titles by remember {
                    val media = playback.database.mediaDao()
                    combine(media.getAllSeriesFlow(), media.getAllMoviesFlow()) { series, movies -> NamingLibraryTitle.from(series, movies) }
                }.collectAsState(emptyList())
                val show = (state.picked as? NamingPick.Series)?.result?.metadata
                val onDrive = remember(show?.tmdbId) { show?.let { seriesOnDrive(playback.database, it.tmdbId) } ?: flowOf(null) }.collectAsState(null).value
                val drive = driveFolders(
                    importQueue, signInController, scope, folderWishes,
                    files = if (show == null || onDrive == null || helperOrganizer == null || naming == null) null else FilesOnDrive(onDrive.second) {
                        helperOrganizer.openDriveSeries(
                            onDrive.first,
                            folderName = {
                                val tokens = (signInController.state.value as? SignInUiState.SignedIn)?.session?.tokenProvider ?: throw IOException("Sign in first.")
                                naming.folderName(tokens, onDrive.first)
                            },
                            show
                        )
                    }
                )
                val canPlay = canPlay()
                val organizer = helperOrganizer?.state?.collectAsState()?.value
                LaunchedEffect(helperOrganizer, drive == null) { helperOrganizer?.refreshLast() }
                NamingHelperScreen(
                    state,
                    titles,
                    DesktopNamingHelperActions(
                        setQuery = guide::setQuery,
                        setKind = guide::setKind,
                        search = guide::search,
                        pickSeries = guide::pickSeries,
                        pickFilm = guide::pickFilm,
                        pickFromLibrary = guide::pickFromLibrary,
                        closePick = guide::closePick,
                        startOver = guide::startOver,
                        openSeason = guide::openSeason,
                        setLayout = guide::setLayout,
                        setExtension = guide::setExtension,
                        retrySeason = guide::retrySeason,
                        copy = { clipboard.setText(AnnotatedString(it)) },
                        back = { navigator.back() }
                    ),
                    backLabel = if (backStack.getOrNull(backStack.lastIndex - 1)?.isSettingsPage == true) "Settings" else "Back",
                    drive = drive,
                    organizer = organizer ?: OrganizerState(),
                    organizerActions = helperOrganizer?.let { o ->
                        organizerActions(o, scope, proxy, canPlay) { paths -> o.open(paths, (guide.state.value.picked as? NamingPick.Series)?.result?.metadata) }
                    }
                )
            }
        }
        is DesktopScreen.NamingCheck -> {
            // Its own scope: leaving the page stops a check still running.
            val checkScope = rememberCoroutineScope()
            val isDrive = DesktopNaming.isDriveSeries(screen.seriesId)
            // A show of this PC's folders: where its files are (FEAT-025). Null once looked up: they are elsewhere.
            val local by produceState<Result<Path?>?>(if (isDrive) Result.success(null) else null, screen) {
                if (!isDrive) value = runCatching {
                    playback.database.mediaSourceDao().getAvailableSourcesForSeriesFlow(screen.seriesId).first()
                        .filter { it.kind == SourceKind.LOCAL }.map { FileSystemTreeSource.pathOf(it.sourceKey) }.let(LocalSeriesFiles::rootOf)
                }
            }
            val localRoot = local?.getOrNull()
            val model = remember(screen, naming, local) {
                naming?.takeIf { local != null }?.let { deps ->
                    NamingCheckModel(
                        checkScope,
                        deps.tmdb,
                        deps.tmdbAvailable,
                        isDriveSeries = isDrive || localRoot != null,
                        listing = {
                            if (localRoot != null) return@NamingCheckModel withContext(Dispatchers.IO) { LocalSeriesFiles.listing(localRoot) }
                            val tokens = (signInController.state.value as? SignInUiState.SignedIn)?.session?.tokenProvider
                                ?: throw java.io.IOException("Not signed in")
                            deps.readSeriesFolder(tokens, screen.seriesId)
                        }
                    ).also { it.load() }
                }
            }
            if (model != null) {
                val state by model.state.collectAsState()
                val organizer = remember(model) { organizerFor?.invoke { model.load() } }
                val drive = driveFolders(importQueue, signInController, scope)
                val canPlay = canPlay()
                NamingCheckScreen(
                    seriesTitle = screen.title,
                    state = state,
                    actions = DesktopNamingCheckActions(
                        retry = model::load,
                        setFilter = model::setFilter,
                        toggleSeason = model::toggleSeason,
                        pick = model::pick,
                        copy = { clipboard.setText(AnnotatedString(it)) },
                        openHelper = { navigator.replace(DesktopScreen.NamingHelper) },
                        fixNames = {
                            val ready = model.state.value as? NamingCheckState.Ready
                            val show = ready?.report?.show
                            if (show != null) {
                                val picks = ready.picks.mapValues { (_, missing) -> listOf(missing.episode) }
                                if (localRoot != null) organizer?.openLocalSeries(localRoot, show, picks)
                                else organizer?.openDriveSeries(screen.seriesId, { ready.report.listing.seriesFolderName }, show, picks)
                            }
                        },
                        back = { navigator.back() }
                    ),
                    isLocal = localRoot != null,
                    drive = drive,
                    organizer = organizer?.state?.collectAsState()?.value ?: OrganizerState(),
                    organizerActions = organizer?.let { o -> organizerActions(o, scope, proxy, canPlay) { o.open(it) } }
                )
            }
        }
        DesktopScreen.Home -> {
            HomeScreen(
                content = homeContent,
                top = topBar,
                listState = homeList,
                pick = homePick,
                onPick = { homePick = it },
                actions = titleActions,
                onSeeAll = { page ->
                    if (page == DesktopScreen.MyLists) listId = UserListEntity.WATCHLIST_ID
                    navigator.openSection(page)
                }
            )
        }
        is DesktopScreen.Browse -> BrowseScreen(
            kind = screen.kind,
            cards = homeContent.cards(screen.kind),
            filter = browseFilters.getValue(screen.kind),
            onFilter = { browseFilters = browseFilters + (screen.kind to it) },
            top = topBar,
            gridState = browseGrids.getValue(screen.kind),
            actions = titleActions,
            collections = if (screen.kind == BrowseKind.FILMS) homeContent.collections else emptyList(),
            isGrouped = groupsCollections,
            onGroup = {
                groupsCollections = it
                collectionGrouping.save(it)
            }
        )
        DesktopScreen.MyLists -> ListsScreen(
            lists = homeContent.lists,
            selectedId = listId,
            onSelect = { listId = it },
            sort = listSort,
            onSort = { listSort = it },
            top = topBar,
            gridState = listGrid,
            actions = titleActions,
            listActions = listActions
        )
        DesktopScreen.Search -> {
            var recent by remember { mutableStateOf(recentSearches.load()) }
            SearchScreen(
                query = searchQuery,
                onQuery = { searchQuery = it },
                library = homeContent.titles,
                recent = recent,
                onSearched = {
                    val kept = TitleSearch.withRecent(recent, searchQuery.text)
                    if (kept != recent) {
                        recent = kept
                        recentSearches.save(kept)
                    }
                },
                actions = titleActions,
                onBack = { navigator.back() }
            )
        }
        is DesktopScreen.Collection -> {
            val collection = homeContent.collections.find { it.info.collectionId == screen.id }
            // Null once its films left the library.
            if (collection == null) LaunchedEffect(Unit) { navigator.back() }
            else CollectionScreen(collection, topBar, titleActions, onBack = { navigator.back() })
        }
        is DesktopScreen.MovieDetails -> {
            val details by remember(screen.itemId) { browse.movie(screen.itemId) }.collectAsState(null)
            MovieDetailsScreen(
                details = details,
                related = remember(details?.movie, homeContent) { details?.let { relatedTitles(TitleCard(movie = it.movie), homeContent.films) }.orEmpty() },
                top = topBar,
                actions = titleActions,
                onPlay = { fromStart -> play(screen.itemId, screen.title, fromStart) },
                onBack = { navigator.back() },
                listButton = { details?.let { ListMenuButton(listMenu(TitleCard(movie = it.movie), homeContent.lists), listActions) } },
                collection = details?.let { homeContent.collections.containing(it.movie) }
            )
        }
        is DesktopScreen.SeriesDetails -> {
            val details by remember(screen.seriesId) { browse.series(screen.seriesId) }.collectAsState(null)
            val next by produceState<ContinueWatchingItem?>(null, screen.seriesId, details?.progress) { value = browse.nextEpisode(screen.seriesId) }
            SeriesDetailsScreen(
                details = details,
                next = next,
                top = topBar,
                onPlayEpisode = { episode -> play(episode.id, "${screen.title} · ${episode.title}", false) },
                onBack = { navigator.back() },
                onNamingCheck = if (naming != null) {
                    { navigator.navigate(DesktopScreen.NamingCheck(screen.seriesId, screen.title)) }
                } else null,
                listButton = { details?.let { ListMenuButton(listMenu(TitleCard(series = it.series), homeContent.lists), listActions) } }
            )
        }
        is DesktopScreen.Player -> {
            // Outside the key below: moving on to the next episode must not leave full screen.
            DisposableEffect(Unit) { onDispose { onLeavePlayer() } }
            // Report F-31: everything about one episode is keyed by its screen. produceState keeps its old value when
            // its keys change, so without this the next episode opened the previous one's stream (from the start)
            // under the new title, with the previous "next episode" and progress key, until a second click.
            key(screen) {
                DisposableEffect(Unit) { onDispose { onPlayerMenu(null) } }
                // Bumped after "Install VLC" succeeds, to resolve the title again without leaving the screen.
                var resolveAttempt by remember(screen) { mutableIntStateOf(0) }
                var slowChoice by remember(screen) { mutableStateOf(SlowChoice.ASK) }
                val resolved by produceState(ResolvedRequest(PlaybackRequest.Loading, null), screen, proxy, resolveAttempt, slowChoice) {
                    value = playback.resolve(screen.itemId, screen.fromStart, proxy, hostProxy, slowChoice)
                }
                val recorder = remember(resolved.progressKey) {
                    resolved.progressKey?.let { ProgressRecorder(playback.database.playbackProgressDao(), it) }
                }
                val nextEpisode by produceState<Pair<String, String>?>(null, screen.itemId) {
                    value = playback.nextEpisode(screen.itemId)
                }
                val previousEpisode by produceState<Pair<String, String>?>(null, screen.itemId) {
                    value = playback.previousEpisode(screen.itemId)
                }
                val nextInfo by produceState<PlayerItemInfo?>(null, nextEpisode) {
                    value = nextEpisode?.let { playback.info(it.first) }
                }
                val page by produceState<DesktopScreen?>(null, screen.itemId) { value = playback.page(screen.itemId) }
                // Read again once the copy's own facts (codec, resolution) are saved.
                var techSaved by remember(screen) { mutableIntStateOf(0) }
                val info by produceState<PlayerItemInfo?>(null, resolved.progressKey, techSaved) {
                    value = playback.info(screen.itemId, resolved.progressKey)
                }
                PlayerScreen(
                    title = screen.title,
                    request = resolved.request,
                    info = info,
                    menu = playerMenu,
                    onMenu = onPlayerMenu,
                    neighbours = PlayerNeighbours(previousEpisode?.second, nextEpisode?.second, nextInfo),
                    onPreviousEpisode = {
                        previousEpisode?.let { (id, title) -> navigator.replace(DesktopScreen.Player(id, title, fromStart = false)) }
                    },
                    onNextEpisode = {
                        nextEpisode?.let { (id, title) ->
                            // Moving on counts as having watched this one (Milestone J.1).
                            recorder?.let { progressScope.launch { it.markWatched() } }
                            navigator.replace(DesktopScreen.Player(id, title, fromStart = false))
                        }
                    },
                    onOpenPage = page?.let { { navigator.leaveTo(it) } },
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    // Saved outside the screen's lifetime so the last position survives leaving the player.
                    onProgress = { position, duration -> recorder?.let { progressScope.launch { it.record(position, duration) } } },
                    onFinished = { duration -> recorder?.let { progressScope.launch { it.recordFinished(duration) } } },
                    onBack = { navigator.back() },
                    findSegments = skipIntro?.takeIf { skipIntroOn }?.let { lookup -> { lengthMs -> lookup.find(screen.itemId, lengthMs) } },
                    onRetry = { resolveAttempt++ },
                    onSlowChoice = { fromPc -> slowChoice = if (fromPc) SlowChoice.PLAY_FROM_PC else SlowChoice.PLAY_FALLBACK },
                    // Task L.3: progress is keyed by the copy's source key, so the details land on the copy that played.
                    onTechInfo = { tech ->
                        resolved.progressKey?.let { key ->
                            progressScope.launch {
                                playback.database.mediaSourceDao().updatePlayedTech(
                                    key, tech.widthPx, tech.heightPx, tech.durationMs, tech.videoCodec,
                                    tech.audioCodec, tech.audioChannels, tech.frameRate, isHdr = null
                                )
                                techSaved++
                            }
                        }
                    }
                )
            }
        }
    }
}

/** Milestone Q: how this PC is named in its sync file ("Windows 11 · HOME-PC"). */
private fun desktopDeviceName(): String {
    val host = System.getenv("COMPUTERNAME") ?: System.getenv("HOSTNAME")
    return listOfNotNull(System.getProperty("os.name"), host?.takeIf { it.isNotBlank() }).joinToString(" · ").ifEmpty { "DriveCinema PC" }
}
