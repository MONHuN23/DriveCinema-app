package com.drivecinema.app.ui.tv.grid

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.mobile.home.AccountUiState
import com.drivecinema.app.ui.tv.TvArtwork
import com.drivecinema.app.ui.tv.TvInitialFocus
import com.drivecinema.app.ui.tv.home.TvAmbientBackdrop
import com.drivecinema.app.ui.tv.home.TvBackdropScrim
import com.drivecinema.app.ui.tv.home.TvColumn
import com.drivecinema.app.ui.tv.home.TvPosterCardDefaults
import com.drivecinema.app.ui.tv.home.TvRowPivotSpec
import com.drivecinema.app.ui.tv.home.TvSideMargin
import com.drivecinema.app.ui.tv.home.TvTab
import com.drivecinema.app.ui.tv.home.TvTopBar
import com.drivecinema.app.ui.tv.home.rememberTvCards
import com.drivecinema.app.ui.tv.home.trackDpadHold
import com.drivecinema.app.ui.tv.tvPrefetchRange

object TvCollectionGridDefaults {
    const val ColumnCount: Int = 5
    /** Where the filters are, under the tabs, and the rows under them. */
    val BarTop = 78.dp
    val RowsTop = 122.dp
    /** The backdrop's left edge: it fades in from the left. */
    val BackdropStart = 320.dp
    val BackdropHeight = 360.dp
}

/** The empty grid's button among the cards' keys, for the focus. */
private const val EMPTY_BUTTON = "empty:button"

/**
 * What the Films, Series and My Lists pages share: Home's tabs, a [bar] of choices, then rows of five cards that open
 * into an info panel. Up from the cards lands on [barFocus], whatever is nearest.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvTitleGrid(
    tab: TvTab,
    shown: List<TitleCard>,
    /** Once there is something to focus: a sync that adds a film later doesn't pull the focus back to the first card. */
    ready: Boolean,
    barFocus: FocusRequester,
    listState: LazyListState,
    onCardClick: (TitleCard) -> Unit,
    onTab: (TvTab) -> Unit,
    account: AccountUiState,
    onAccountClick: (() -> Unit)?,
    /** In the cards' place while [shown] is empty; the modifier is for its button, if it has one. */
    empty: @Composable ColumnScope.(button: Modifier) -> Unit,
    modifier: Modifier = Modifier,
    showsRating: Boolean = false,
    footnote: String? = null,
    menus: @Composable BoxScope.(place: Modifier) -> Unit = {},
    bar: @Composable RowScope.() -> Unit
) {
    val cards = rememberTvCards()
    val columns = TvCollectionGridDefaults.ColumnCount
    val rows = remember(shown, showsRating) { shown.chunked(columns).mapIndexed { i, row -> TitleRow("$i", "", row, showsRating = showsRating) } }

    val tabFocus = remember { FocusRequester() }
    val firstCardFocus = remember { FocusRequester() }
    val emptyFocus = remember { FocusRequester() }
    fun focusContent() {
        val focused = runCatching { (if (shown.isEmpty()) emptyFocus else firstCardFocus).requestFocus() }.getOrDefault(false)
        if (!focused) runCatching { barFocus.requestFocus() }
    }
    TvInitialFocus(cards.returnFocus, ready) { focusContent() }

    val column = remember { TvColumn(columns) }
    val currentRow = remember { intArrayOf(0) }
    // The focused card (or EMPTY_BUTTON), null while the bars have the focus. When a change takes it off the screen or
    // into another row, which is a list of its own, the system would give the focus to the first tab.
    val focused = remember { arrayOfNulls<String>(1) }
    val focusLost = remember(shown) {
        val key = focused[0]
        val index = shown.indexOfFirst { it.key == key }
        if (index >= 0) cards.returnFocus.opened(shown[index].key)
        key != null && (index < 0 || index / columns != currentRow[0])
    }
    LaunchedEffect(shown) {
        if (!focusLost) return@LaunchedEffect
        val row = shown.indexOfFirst { it.key == focused[0] } / columns
        listState.requestScrollToItem(maxOf(row, 0))
        withFrameNanos { }
        if (!cards.returnFocus.restore()) focusContent()
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val pivot = with(density) { TvPosterCardDefaults.FocusRoom.toPx() }
    val rowScrolling = remember(pivot) { TvRowPivotSpec(pivot) }

    Box(modifier = modifier.fillMaxSize().background(DcColors.Canvas).trackDpadHold(cards.backdrop)) {
        TvAmbientBackdrop(
            state = cards.backdrop,
            height = TvCollectionGridDefaults.BackdropHeight,
            scrim = TvBackdropScrim.Grid,
            label = "tv_grid_backdrop_crossfade",
            modifier = Modifier.padding(start = TvCollectionGridDefaults.BackdropStart)
        )

        Column(Modifier.onFocusChanged { if (it.hasFocus) focused[0] = null }) {
            TvTopBar(tab, account, cards.returnFocus, tabFocus, onTab, onAccountClick, Modifier.focusProperties { down = barFocus })
        }
        Row(
            modifier = Modifier
                .padding(top = TvCollectionGridDefaults.BarTop, start = TvSideMargin, end = TvSideMargin)
                .fillMaxWidth()
                .onFocusChanged { if (it.hasFocus) focused[0] = null }
                .focusProperties { up = tabFocus },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = bar
        )

        if (shown.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 220.dp, start = TvSideMargin, end = TvSideMargin),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                empty(
                    Modifier
                        .focusProperties { up = barFocus }
                        .focusRequester(emptyFocus)
                        .onFocusChanged { if (it.isFocused) focused[0] = EMPTY_BUTTON }
                )
            }
        } else {
            CompositionLocalProvider(LocalBringIntoViewSpec provides rowScrolling) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = TvCollectionGridDefaults.RowsTop)
                        .focusProperties {
                            onExit = {
                                when (requestedFocusDirection) {
                                    FocusDirection.Up -> barFocus.requestFocus()
                                    FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                                }
                            }
                        }
                        .testTag("tv_grid"),
                    // Room below, so the last row can scroll up under the filters too.
                    contentPadding = PaddingValues(top = TvPosterCardDefaults.FocusRoom, bottom = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(TvPosterCardDefaults.GridRowSpacing)
                ) {
                    itemsIndexed(rows) { rowIndex, row ->
                        TvGridRow(
                            row, cards, onCardClick, column,
                            cardModifier = { if (rowIndex == 0 && it == 0) Modifier.focusRequester(firstCardFocus) else Modifier },
                            onFocused = { index ->
                                focused[0] = row.cards[index].key
                                currentRow[0] = rowIndex
                                for (next in tvPrefetchRange(rowIndex * columns + index, shown.size, columns)) {
                                    cards.prefetcher.prefetch(TvArtwork.poster(context, density, shown[next].posterPath, TvPosterCardDefaults.Grid.openPoster))
                                }
                            }
                        )
                    }
                    if (footnote != null) item { TvGridNote(footnote, Modifier.padding(horizontal = TvSideMargin)) }
                }
            }
        }

        menus(Modifier.align(Alignment.TopEnd).padding(top = TvCollectionGridDefaults.RowsTop, end = TvSideMargin))
    }
}

@Composable
internal fun TvGridNote(text: String, modifier: Modifier = Modifier) =
    Text(text, style = DcTheme.type.caption, color = DcColors.Text2, modifier = modifier.testTag("tv_grid_note"))
