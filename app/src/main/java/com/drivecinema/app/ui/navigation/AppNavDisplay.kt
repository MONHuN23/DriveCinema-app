package com.drivecinema.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleQuery
import com.drivecinema.app.core.browse.containing
import com.drivecinema.app.core.browse.relatedTitles
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.lists.ListActions
import com.drivecinema.app.core.lists.listMenu
import com.drivecinema.app.core.player.ContinueWatching
import com.drivecinema.app.ui.details.ListMenuActions
import com.drivecinema.app.ui.mobile.grid.LibraryKind
import com.drivecinema.app.ui.mobile.grid.PhoneLists
import com.drivecinema.app.ui.player.Previews
import com.drivecinema.app.ui.details.EpisodeItem
import com.drivecinema.app.ui.details.DetailsViewModel
import com.drivecinema.app.ui.details.MovieDetailsScreen
import com.drivecinema.app.ui.details.SeriesDetailsScreen
import com.drivecinema.app.ui.details.TvMovieDetailsScreen
import com.drivecinema.app.ui.details.TvSeriesDetailsScreen
import com.drivecinema.app.ui.mobile.grid.FullLibraryGridScreen
import com.drivecinema.app.ui.mobile.home.MobileHomeScreen
import com.drivecinema.app.ui.mobile.home.MobileHomeUiState
import com.drivecinema.app.ui.mobile.navigation.MobileBottomNav
import com.drivecinema.app.ui.mobile.navigation.MobileTab
import com.drivecinema.app.ui.mobile.search.SearchScreen
import com.drivecinema.app.ui.perf.PerfScreenTimer
import com.drivecinema.app.ui.help.HelpEntry
import com.drivecinema.app.core.naming.NamingLibraryTitle
import com.drivecinema.app.ui.naming.NamingCheckEntry
import com.drivecinema.app.ui.naming.NamingDeps
import com.drivecinema.app.ui.naming.NamingHelperEntry
import com.drivecinema.app.ui.settings.LocalFoldersEntry
import com.drivecinema.app.ui.settings.PcsActions
import com.drivecinema.app.ui.settings.PcsEntry
import com.drivecinema.app.ui.settings.SettingsActions
import com.drivecinema.app.ui.settings.SettingsEntry
import com.drivecinema.app.ui.settings.SettingsUiState
import com.drivecinema.app.ui.setup.SetupActions
import com.drivecinema.app.ui.setup.SetupEntry
import com.drivecinema.app.ui.setup.SetupUiState
import com.drivecinema.app.ui.tv.LocalTvPreview
import com.drivecinema.app.ui.tv.grid.TvCollectionGridScreen
import com.drivecinema.app.ui.tv.rememberTvPreview
import com.drivecinema.app.ui.tv.home.TvHomeScreen
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.ui.mobile.PhoneQuickCard
import com.drivecinema.app.ui.mobile.PhoneTitleActions
import com.drivecinema.app.ui.mobile.PhoneTopButtons
import com.drivecinema.app.ui.collections.CollectionGrouping
import com.drivecinema.app.ui.collections.PhoneCollectionScreen
import com.drivecinema.app.ui.collections.TvCollectionScreen
import com.drivecinema.app.ui.search.RecentSearches
import com.drivecinema.app.ui.search.TitleQuerySaver
import com.drivecinema.app.ui.tv.home.TvTab
import com.drivecinema.app.ui.tv.lists.TvListNameScreen
import com.drivecinema.app.ui.tv.lists.TvListsScreen
import com.drivecinema.app.ui.tv.search.TvSearchScreen
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private val ScreenBackground = DcColors.Canvas

/** What the library screens ask of the activity: playback and its dialogs. */
class LibraryActions(
    /** Plays a catalog title (film or episode) from its best copy. */
    val play: (mediaItemId: String, title: String, startPositionMs: Long) -> Unit,
    /** The phone's "Pair with TV" button. */
    val pairTv: () -> Unit,
    /** Milestone D: sends a title to a linked TV (phone only). */
    val playOnTv: (mediaItemId: String, title: String) -> Unit = { _, _ -> },
    /** Milestone D: true when "Play on TV" should show (a phone with a linked TV); read in composition, so backed by state. */
    val canPlayOnTv: () -> Boolean = { false },
    /** The episode a series goes on with, for a phone card's Play. */
    val nextEpisode: suspend (seriesId: String) -> ContinueWatchingItem? = { null },
    /** FEAT-008, FEAT-022: the TV's previews of episodes and films. */
    val previews: Previews? = null,
    /** Home has content for the first time (Task M.0's "Fully drawn"). */
    val onHomeReady: () -> Unit = {},
    /** Null: nothing can be put on a list. */
    val lists: ListActions? = null
)

/**
 * Task M.3 (F-38): the phone and TV screens, shown from [navigator]'s back stack. Back pops to the previous screen.
 * Each entry keeps its saveable state (scroll positions, the TV card to refocus) while it is under another screen,
 * and the details screens get their own ViewModel, cleared when they are popped.
 *
 * Every screen is wired here (a step toward F-08); the activity keeps the flows behind [actions], [setupActions] and
 * [settingsActions] and [pcsActions] (sign-in, sync, playback, settings, PCs) and its dialogs. Home's profile chip
 * opens Settings (Task P.2).
 */
@Composable
fun AppNavDisplay(
    navigator: AppNavigator,
    isTv: Boolean,
    homeState: StateFlow<MobileHomeUiState>,
    newDetailsViewModel: () -> DetailsViewModel,
    actions: LibraryActions,
    setup: SetupUiState,
    setupActions: SetupActions,
    settings: SettingsUiState,
    settingsActions: SettingsActions,
    pcsActions: PcsActions,
    modifier: Modifier = Modifier,
    /** Milestone R: TMDB and the Drive folder reader for the naming helper and the Naming check (null: not offered). */
    naming: NamingDeps? = null,
    recentSearches: RecentSearches = remember { RecentSearches() },
    grouping: CollectionGrouping = remember { CollectionGrouping() }
) {
    var mobileTab by rememberSaveable { mutableStateOf(MobileTab.HOME) }
    /** The list shown in My Lists. */
    var listId by rememberSaveable { mutableStateOf(UserListEntity.WATCHLIST_ID) }
    // The phone's: kept while a result is open or another tab shows, and across a rotation.
    var mobileQuery by rememberSaveable(stateSaver = TitleQuerySaver) { mutableStateOf(TitleQuery()) }

    val preview = actions.previews?.takeIf { isTv }?.let { rememberTvPreview(it) }
    CompositionLocalProvider(LocalTvPreview provides preview) { NavDisplay(
        backStack = navigator.backStack,
        modifier = modifier.fillMaxSize().background(ScreenBackground),
        onBack = { navigator.back() },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        // Screens switch at once, as before Navigation 3 (no cross-fade on the TV's slow main thread).
        transitionSpec = { NoTransition },
        popTransitionSpec = { NoTransition },
        predictivePopTransitionSpec = { NoTransition },
        entryProvider = entryProvider {
            entry<Screen.Home> {
                val home by homeState.collectAsStateWithLifecycle()
                PerfScreenTimer("home", key = Unit, ready = !home.isLoading, onReady = actions.onHomeReady)
                if (isTv) {
                    TvHomeScreen(
                        state = home,
                        onCardClick = { card -> card.resume?.let(actions::goOn) ?: navigator.open(card) },
                        onTab = navigator::openTab,
                        onAccountClick = { navigator.open(Screen.Settings) }
                    )
                } else {
                    if (mobileTab != MobileTab.HOME) {
                        BackHandler { mobileTab = MobileTab.HOME }
                    }
                    PhoneTitles(home, navigator, actions) { titles ->
                        MobileHome(
                            tab = mobileTab,
                            onTabSelected = { mobileTab = it },
                            home = home,
                            query = mobileQuery,
                            onQuery = { mobileQuery = it },
                            recentSearches = recentSearches,
                            grouping = grouping,
                            titles = titles,
                            onAccountClick = { navigator.open(Screen.Settings) },
                            actions = actions,
                            listId = listId,
                            onList = { listId = it }
                        )
                    }
                }
            }

            entry<Screen.Grid> { key ->
                val home by homeState.collectAsStateWithLifecycle()
                PerfScreenTimer("grid.${key.kind.title.lowercase()}", key = key.kind, ready = true)
                TvCollectionGridScreen(
                    kind = key.kind,
                    titles = if (key.kind == GridKind.FILMS) home.filmCards else home.seriesCards,
                    onCardClick = navigator::open,
                    onTab = navigator::openTab,
                    account = home.account,
                    onAccountClick = { navigator.open(Screen.Settings) },
                    collections = if (key.kind == GridKind.FILMS) home.collections else emptyList(),
                    grouping = grouping
                )
            }

            entry<Screen.MyLists> {
                val home by homeState.collectAsStateWithLifecycle()
                TvListsScreen(
                    lists = home.lists,
                    ready = !home.isLoading,
                    selectedId = listId,
                    onSelect = { listId = it },
                    onCardClick = navigator::open,
                    onNewList = { navigator.open(Screen.ListName()) },
                    onRename = { navigator.open(Screen.ListName(renameId = it.id)) },
                    onDelete = { actions.lists?.delete(it.id) },
                    onTab = navigator::openTab,
                    account = home.account,
                    onAccountClick = { navigator.open(Screen.Settings) }
                )
            }

            entry<Screen.ListName> { key ->
                val home by homeState.collectAsStateWithLifecycle()
                val renamed = key.renameId?.let { id -> home.lists.find { it.id == id } }
                val card = home.filmCards.find { it.movie?.id == key.movieId } ?: home.seriesCards.find { it.series?.id == key.seriesId }
                // After a restart the library arrives a moment later than this page.
                if (!home.isLoading) {
                    TvListNameScreen(
                        card = card,
                        currentName = renamed?.name,
                        onSave = { name ->
                            if (renamed != null) actions.lists?.rename(renamed.id, name)
                            // From a title's page My Lists isn't what Back shows.
                            else actions.lists?.create(name, card) { if (card == null) listId = it }
                            navigator.back()
                        },
                        onCancel = { navigator.back() },
                        onTab = { tab ->
                            while (navigator.current != Screen.Home && navigator.back()) Unit
                            if (tab != TvTab.HOME) navigator.openTab(tab)
                        },
                        account = home.account,
                        onAccountClick = { navigator.open(Screen.Settings) }
                    )
                }
            }

            entry<Screen.Search> {
                val home by homeState.collectAsStateWithLifecycle()
                // Kept while a result is open; a new search starts empty.
                var query by rememberSaveable(stateSaver = TitleQuerySaver) { mutableStateOf(TitleQuery()) }
                TvSearchScreen(
                    query = query,
                    onQuery = { query = it },
                    library = remember(home.filmCards, home.seriesCards) { home.filmCards + home.seriesCards },
                    recent = recentSearches.words,
                    onSearched = { recentSearches.add(query) },
                    onCardClick = navigator::open,
                    onTab = navigator::openTab,
                    account = home.account,
                    onAccountClick = { navigator.open(Screen.Settings) }
                )
            }

            entry<Screen.Collection> { key ->
                val home by homeState.collectAsStateWithLifecycle()
                val collection = home.collections.find { it.info.collectionId == key.id }
                if (collection == null) {
                    // Its films left the library.
                    LaunchedEffect(home.isLoading) { if (!home.isLoading) navigator.back() }
                } else if (isTv) {
                    TvCollectionScreen(collection, onPlay = { film -> film.movie?.let { actions.play(it.id, it.title, 0L) } }, onFilmClick = navigator::open)
                } else {
                    PhoneTitles(home, navigator, actions) { titles ->
                        PhoneCollectionScreen(collection, titles, onBack = { navigator.back() }, onPairTv = actions.pairTv)
                    }
                }
            }

            entry<Screen.MovieDetails> { key ->
                MovieDetailsEntry(
                    key.id, isTv, homeState, newDetailsViewModel, actions, navigator
                )
            }

            entry<Screen.SeriesDetails> { key ->
                SeriesDetailsEntry(
                    key.id, isTv, homeState, newDetailsViewModel, actions, navigator,
                    onNamingCheck = if (naming != null) {
                        { navigator.open(Screen.NamingCheck(key.id)) }
                    } else null
                )
            }

            entry<Screen.SignIn> { SetupEntry(it, setup, setupActions, isTv) }
            entry<Screen.FolderPicker> { SetupEntry(it, setup, setupActions, isTv) }
            entry<Screen.SetupGuide> {
                HelpEntry(null, isTv, open = { id -> navigator.open(Screen.HelpTopic(id)) }, back = { navigator.back() })
            }
            entry<Screen.HelpTopic> {
                HelpEntry(
                    it.id,
                    isTv,
                    open = { id -> navigator.open(Screen.HelpTopic(id)) },
                    back = { navigator.back() },
                    openNamingHelper = if (naming != null) { { navigator.open(Screen.NamingHelper) } } else null
                )
            }
            entry<Screen.Duplicates> { SetupEntry(it, setup, setupActions, isTv) }
            entry<Screen.Settings> { SettingsEntry(isTv, homeState, settings, settingsActions) }
            entry<Screen.LocalFolders> { LocalFoldersEntry(settings, settingsActions) }
            entry<Screen.Pcs> { PcsEntry(isTv, settings.pcs, pcsActions) }
            entry<Screen.NamingHelper> {
                val home by homeState.collectAsStateWithLifecycle()
                val library = remember(home.series, home.movies) { NamingLibraryTitle.from(home.series, home.movies) }
                if (naming != null) {
                    NamingHelperEntry(
                        naming,
                        isTv,
                        library,
                        hasDrive = home.account.isConnected,
                        syncIsOn = settings.deviceSyncEnabled.value,
                        openSettings = { navigator.open(Screen.Settings) },
                        back = { navigator.back() }
                    )
                }
            }
            entry<Screen.NamingCheck> { key ->
                val series = remember(key.seriesId) { homeState.value.series.find { it.id == key.seriesId } }
                if (naming != null) {
                    NamingCheckEntry(
                        key.seriesId,
                        series?.title.orEmpty(),
                        naming,
                        isTv,
                        series?.posterPath,
                        openHelper = { navigator.replace(Screen.NamingHelper) },
                        back = { navigator.back() }
                    )
                }
            }
        }
    ) }
}

/** A title's or a collection's page; something started may be of a title the library's lists don't have. */
private fun AppNavigator.open(card: TitleCard) = open(
    card.collection?.let { Screen.Collection(it.info.collectionId) }
    ?: if (card.isSeries) Screen.SeriesDetails(card.series?.id ?: card.resume!!.seriesId!!)
    else Screen.MovieDetails(card.movie?.id ?: card.resume!!.id)
)

private fun LibraryActions.goOn(item: ContinueWatchingItem) = play(item.id, ContinueWatching.playerTitle(item), item.positionMs)

/** What the phone's cards do, given to [content], and the quick card a long press on one of them opens. */
@Composable
private fun PhoneTitles(home: MobileHomeUiState, navigator: AppNavigator, actions: LibraryActions, content: @Composable (PhoneTitleActions) -> Unit) {
    val scope = rememberCoroutineScope()
    var quickCard by remember { mutableStateOf<TitleCard?>(null) }
    val canPlayOnTv = actions.canPlayOnTv()
    val titles = remember(home.continueWatching, navigator, actions, canPlayOnTv) {
        suspend fun next(card: TitleCard): ContinueWatchingItem? = card.resume
            ?: card.series?.id?.let { id -> home.continueWatching.find { it.seriesId == id } ?: actions.nextEpisode(id) }

        PhoneTitleActions(
            open = navigator::open,
            play = { card ->
                val film = card.movie
                // A film's saved position is found when it is opened.
                if (film != null) actions.play(film.id, film.title, card.resume?.positionMs ?: 0L)
                else scope.launch { next(card)?.let(actions::goOn) ?: navigator.open(card) }
            },
            playOnTv = if (canPlayOnTv) {
                { card ->
                    val film = card.movie
                    if (film != null) actions.playOnTv(film.id, film.title)
                    else scope.launch { next(card)?.let { actions.playOnTv(it.id, ContinueWatching.playerTitle(it)) } }
                }
            } else null,
            next = ::next,
            quickLook = { quickCard = it }
        )
    }
    content(titles)
    quickCard?.let { PhoneQuickCard(it, titles, onClose = { quickCard = null }) }
}

/** The list button of [card]'s page; [onNewList] opens the TV's page for a new list's name. */
@Composable
private fun LibraryActions.listsFor(card: TitleCard, home: MobileHomeUiState, onNewList: (() -> Unit)?): ListMenuActions? {
    val lists = lists ?: return null
    return remember(card, home.lists) {
        ListMenuActions(
            listMenu(card, home.lists),
            onSet = { listId, onList -> lists.setOnList(listId, card, onList) },
            onNewList = { name -> onNewList?.invoke() ?: lists.create(name, card) }
        )
    }
}

/** The TV's tabs: Home stays under the others, so Back from any of them goes there. */
private fun AppNavigator.openTab(tab: TvTab) {
    val screen = when (tab) {
        TvTab.HOME -> { back(); return }
        TvTab.FILMS -> Screen.Grid(GridKind.FILMS)
        TvTab.SERIES -> Screen.Grid(GridKind.SERIES)
        TvTab.MY_LISTS -> Screen.MyLists
        TvTab.SEARCH -> Screen.Search
    }
    if (current == Screen.Home) open(screen) else replace(screen)
}

private val NoTransition: ContentTransform = EnterTransition.None togetherWith ExitTransition.None

/** The phone's Home with its bottom tabs (Home, Search, Library); the tab survives details and rotation. */
@Composable
private fun MobileHome(
    tab: MobileTab,
    onTabSelected: (MobileTab) -> Unit,
    home: MobileHomeUiState,
    query: TitleQuery,
    onQuery: (TitleQuery) -> Unit,
    recentSearches: RecentSearches,
    grouping: CollectionGrouping,
    titles: PhoneTitleActions,
    onAccountClick: () -> Unit,
    actions: LibraryActions,
    listId: String,
    onList: (String) -> Unit
) {
    var libraryKind by rememberSaveable { mutableStateOf(LibraryKind.FILMS) }
    // Each tab keeps its scroll position while another one shows.
    val tabs = rememberSaveableStateHolder()
    Scaffold(
        bottomBar = { MobileBottomNav(selectedTab = tab, onTabSelected = onTabSelected) },
        containerColor = ScreenBackground
    ) { innerPadding ->
        tabs.SaveableStateProvider(tab) {
            when (tab) {
                MobileTab.HOME -> MobileHomeScreen(
                    state = home,
                    actions = titles,
                    onSeeAll = { kind ->
                        libraryKind = kind
                        if (kind == LibraryKind.LISTS) onList(UserListEntity.WATCHLIST_ID)
                        onTabSelected(MobileTab.LIBRARY)
                    },
                    onPairTvClick = actions.pairTv,
                    onAccountClick = onAccountClick,
                    // The picture goes under the status bar.
                    modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
                    tvLinked = titles.playOnTv != null
                )
                MobileTab.LIBRARY -> FullLibraryGridScreen(
                    films = home.filmCards,
                    series = home.seriesCards,
                    kind = libraryKind,
                    onKind = { libraryKind = it },
                    actions = titles,
                    modifier = Modifier.padding(innerPadding),
                    listCount = home.lists.size,
                    lists = { PhoneLists(home.lists, listId, onList, titles, actions.lists) },
                    topButtons = { PhoneTopButtons(home.account, titles.playOnTv != null, actions.pairTv, onAccountClick) },
                    collections = home.collections,
                    grouping = grouping
                )
                MobileTab.SEARCH -> SearchScreen(
                    query = query,
                    onQuery = onQuery,
                    library = remember(home.filmCards, home.seriesCards) { home.filmCards + home.seriesCards },
                    recent = recentSearches.words,
                    onSearched = { recentSearches.add(query) },
                    actions = titles,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

/**
 * A film's details, the TV's layout or the phone's (Task P.5). Its [DetailsViewModel] belongs to this back stack
 * entry: it survives a rotation and is cleared (stopping its database collectors, F-35) when the entry is popped.
 */
@Composable
private fun MovieDetailsEntry(
    id: String,
    isTv: Boolean,
    homeState: StateFlow<MobileHomeUiState>,
    newViewModel: () -> DetailsViewModel,
    actions: LibraryActions,
    navigator: AppNavigator
) {
    val viewModel = viewModel { newViewModel() }
    LaunchedEffect(viewModel, id) { viewModel.loadMovie(id) }
    val state by viewModel.movieState.collectAsStateWithLifecycle()
    // The card's film, already in memory, shows at once; the database read replaces it.
    val listed = remember(id) { homeState.value.movies.find { it.id == id } }
    val movie = state.movie ?: listed
    if (movie == null) {
        Box(Modifier.fillMaxSize().background(ScreenBackground))
    } else {
        PerfScreenTimer("movieDetails", key = id, ready = state.movie?.id == id && !state.isLoading)
        val play = { startPos: Long -> actions.play(id, movie.title, startPos) }
        val home by homeState.collectAsStateWithLifecycle()
        val related = remember(movie, home.movies, home.progress) { relatedTitles(TitleCard(movie), home.filmCards) }
        val collection = remember(movie, home.collections) { home.collections.containing(movie) }
        val lists = actions.listsFor(TitleCard(movie), home, if (isTv) { { navigator.open(Screen.ListName(movieId = id)) } } else null)
        if (isTv) {
            TvMovieDetailsScreen(
                movie = movie,
                progress = state.progress,
                copies = state.copies,
                related = related,
                onRelatedClick = navigator::open,
                onPlayClick = play,
                lists = lists,
                collection = collection,
                onCollectionClick = { navigator.open(it.card) }
            )
        } else {
            PhoneTitles(home, navigator, actions) { titles ->
                MovieDetailsScreen(
                    movie = movie,
                    progress = state.progress,
                    copies = state.copies,
                    related = related,
                    cardActions = titles,
                    onPlayClick = play,
                    onBackClick = { navigator.back() },
                    onPlayOnTvClick = if (actions.canPlayOnTv()) {
                        { actions.playOnTv(id, movie.title) }
                    } else null,
                    onPairTvClick = actions.pairTv,
                    lists = lists,
                    collection = collection
                )
            }
        }
    }
}

/** A series' details, the TV's layout or the phone's, with an entry-scoped [DetailsViewModel] like [MovieDetailsEntry]. */
@Composable
private fun SeriesDetailsEntry(
    id: String,
    isTv: Boolean,
    homeState: StateFlow<MobileHomeUiState>,
    newViewModel: () -> DetailsViewModel,
    actions: LibraryActions,
    navigator: AppNavigator,
    onNamingCheck: (() -> Unit)? = null
) {
    val viewModel = viewModel { newViewModel() }
    LaunchedEffect(viewModel, id) { viewModel.loadSeries(id) }
    val state by viewModel.seriesState.collectAsStateWithLifecycle()
    val listed = remember(id) { homeState.value.series.find { it.id == id } }
    val series = state.series ?: listed
    if (series == null) {
        Box(Modifier.fillMaxSize().background(ScreenBackground))
    } else {
        PerfScreenTimer("seriesDetails", key = id, ready = state.series?.id == id && !state.isLoading)
        val playEpisode = { episode: EpisodeItem ->
            val fileId = episode.id
            if (!fileId.isNullOrEmpty()) {
                actions.play(fileId, episodeTitle(series.title, episode), episode.positionMs)
            }
        }
        val home by homeState.collectAsStateWithLifecycle()
        val lists = actions.listsFor(TitleCard(series = series), home, if (isTv) { { navigator.open(Screen.ListName(seriesId = id)) } } else null)
        if (isTv) {
            TvSeriesDetailsScreen(
                series = series,
                state = state,
                onSeasonSelect = viewModel::selectSeason,
                onEpisodeClick = playEpisode,
                onNamingCheckClick = onNamingCheck,
                lists = lists
            )
        } else {
            val related = remember(series, home.series, home.progress) { relatedTitles(TitleCard(series = series), home.seriesCards) }
            PhoneTitles(home, navigator, actions) { titles ->
                SeriesDetailsScreen(
                    series = series,
                    state = state,
                    onSeasonSelect = viewModel::selectSeason,
                    onEpisodeClick = playEpisode,
                    onBackClick = { navigator.back() },
                    related = related,
                    cardActions = titles,
                    onPlayOnTvClick = if (actions.canPlayOnTv()) {
                        { episode -> episode.id?.takeIf { it.isNotEmpty() }?.let { actions.playOnTv(it, episodeTitle(series.title, episode)) } }
                    } else null,
                    onPairTvClick = actions.pairTv,
                    onNamingCheckClick = onNamingCheck,
                    lists = lists
                )
            }
        }
    }
}

/** The player's title for an episode: "Show - S1E2 Name". */
private fun episodeTitle(seriesTitle: String, episode: EpisodeItem): String {
    val code = "S${episode.season}E${episode.episode}"
    return if (episode.title.isNotEmpty()) "$seriesTitle - $code ${episode.title}" else "$seriesTitle - $code"
}
