package com.drivecinema.app.ui.mobile.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.TitleList
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.seriesCards
import com.drivecinema.app.core.browse.titleCollections
import com.drivecinema.app.core.browse.titleLists
import com.drivecinema.app.core.browse.titleProgress
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.dao.MediaDao
import com.drivecinema.app.core.database.dao.SeriesEpisodeCount
import com.drivecinema.app.core.database.dao.WatchHistoryRow
import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.database.entity.TmdbCollectionEntity
import com.drivecinema.app.core.database.entity.UserListEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

@Immutable
data class AccountUiState(
    val displayName: String? = null,
    val email: String? = null,
    val photoLink: String? = null,
    val isConnected: Boolean = false
)

/** Immutable: every change is a new copy with new lists, so the screens skip what did not change (IMP-004). */
@Immutable
data class MobileHomeUiState(
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val movies: List<MediaItemEntity> = emptyList(),
    val series: List<SeriesEntity> = emptyList(),
    val isLoading: Boolean = false,
    val account: AccountUiState = AccountUiState(),
    /** How far each started title was watched, by its card key. */
    val progress: Map<String, TitleProgress> = emptyMap(),
    val userLists: List<UserListEntity> = emptyList(),
    val listItems: List<ListItemEntity> = emptyList(),
    val tmdbCollections: List<TmdbCollectionEntity> = emptyList()
) {
    /** [movies] and [series] as cards, made on first use. */
    val filmCards: List<TitleCard> by lazy { filmCards(movies, progress) }
    val seriesCards: List<TitleCard> by lazy { seriesCards(series, progress) }

    /** The Watchlist first, then the user's own. */
    val lists: List<TitleList> by lazy { titleLists(userLists, listItems, filmCards + seriesCards) }
    val watchlist: List<TitleCard> get() = lists.first().cards

    /** The film collections this library has more than one film of. */
    val collections: List<TitleCollection> by lazy { titleCollections(filmCards, tmdbCollections) }

    val hasContinueWatching: Boolean
        get() = continueWatching.isNotEmpty()
}

class MobileHomeViewModel(
    mediaDao: MediaDao,
    initialAccount: AccountUiState = AccountUiState(),
    /** The app passes `ContinueWatching.flow` (one card per series, Milestone J.2). */
    continueWatching: Flow<List<ContinueWatchingItem>> = mediaDao.getContinueWatchingFlow(),
    /** The app passes `MediaSourceDao.getWatchHistoryFlow()`; it feeds the cards' progress. */
    watchHistory: Flow<List<WatchHistoryRow>> = flowOf(emptyList()),
    episodeCounts: Flow<List<SeriesEpisodeCount>> = mediaDao.getEpisodeCountsFlow(),
    /** The app passes `UserListDao`'s flows. */
    userLists: Flow<List<UserListEntity>> = flowOf(emptyList()),
    listItems: Flow<List<ListItemEntity>> = flowOf(emptyList())
) : ViewModel() {

    private val _accountState = MutableStateFlow(initialAccount)

    fun updateAccount(account: AccountUiState) {
        _accountState.value = account
    }

    val uiState: StateFlow<MobileHomeUiState> = combine(
        continueWatching,
        mediaDao.getAllMoviesFlow(),
        mediaDao.getAllSeriesFlow(),
        _accountState,
        combine(watchHistory, episodeCounts, ::titleProgress)
    ) { continueWatching, movies, series, account, progress ->
        MobileHomeUiState(
            continueWatching = continueWatching,
            movies = movies,
            series = series,
            isLoading = false,
            account = account,
            progress = progress
        )
    }.let { library ->
        combine(library, userLists, listItems, mediaDao.getCollectionsFlow()) { home, lists, items, collections ->
            home.copy(userLists = lists, listItems = items, tmdbCollections = collections)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MobileHomeUiState(isLoading = true, account = initialAccount)
    )
}
