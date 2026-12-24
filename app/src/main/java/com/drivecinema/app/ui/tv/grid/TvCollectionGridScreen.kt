package com.drivecinema.app.ui.tv.grid

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.catalogEntries
import com.drivecinema.app.core.browse.groupCollections
import com.drivecinema.app.core.metadata.CatalogClassifier
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.core.metadata.CatalogSort
import com.drivecinema.app.core.metadata.FormatCategory
import com.drivecinema.app.core.metadata.WatchFilterLabels
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.collections.CollectionGrouping
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcSwitchRow
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.mobile.home.AccountUiState
import com.drivecinema.app.ui.navigation.GridKind
import com.drivecinema.app.ui.search.CatalogFilterSaver
import com.drivecinema.app.ui.tv.TvChoiceMenu
import com.drivecinema.app.ui.tv.TvFilterChip
import com.drivecinema.app.ui.tv.TvFilterChips
import com.drivecinema.app.ui.tv.home.TvTab

private enum class TvGridMenu { SORT, SHOW }

/**
 * The Films or Series grid (FEAT-014): the formats with the sort and watch-state menus over a [TvTitleGrid]. Genres have
 * tiles in search. The filters are saved with the screen, so Back from a title finds them and its card.
 */
@Composable
fun TvCollectionGridScreen(
    kind: GridKind,
    titles: List<TitleCard>,
    onCardClick: (TitleCard) -> Unit,
    onTab: (TvTab) -> Unit,
    modifier: Modifier = Modifier,
    account: AccountUiState = AccountUiState(),
    onAccountClick: (() -> Unit)? = null,
    collections: List<TitleCollection> = emptyList(),
    grouping: CollectionGrouping = remember { CollectionGrouping() }
) {
    val listState = rememberLazyListState()
    var chosen by rememberSaveable(stateSaver = CatalogFilterSaver) { mutableStateOf(CatalogFilter()) }
    var menu by remember { mutableStateOf<TvGridMenu?>(null) }
    val entries = remember(titles) { catalogEntries(titles) }
    val formats = remember(entries) {
        FormatCategory.entries.filter { format -> format == FormatCategory.ALL || entries.any { it.format == format } }
    }
    // A format the library doesn't have (any more) filters nothing.
    val filter = chosen.copy(format = chosen.format.takeIf { it in formats } ?: FormatCategory.ALL)
    val matching = remember(entries, filter) { CatalogClassifier.apply(entries, filter) }
    val shown = remember(matching, collections, grouping.isOn) {
        if (grouping.isOn) groupCollections(matching, collections, filter.sort) else matching.map { it.item }
    }

    val formatFocus = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val showFocus = remember { FocusRequester() }
    val hasChips = formats.size > 1

    fun update(new: CatalogFilter) {
        chosen = new
        // Otherwise the list stays where the last choice was scrolled to.
        listState.requestScrollToItem(0)
    }

    fun closeMenu() {
        runCatching { (if (menu == TvGridMenu.SORT) sortFocus else showFocus).requestFocus() }
        menu = null
    }

    TvTitleGrid(
        tab = if (kind == GridKind.FILMS) TvTab.FILMS else TvTab.SERIES,
        shown = shown,
        ready = titles.isNotEmpty(),
        barFocus = if (hasChips) formatFocus else sortFocus,
        listState = listState,
        onCardClick = onCardClick,
        onTab = onTab,
        account = account,
        onAccountClick = onAccountClick,
        modifier = modifier,
        showsRating = filter.sort == CatalogSort.RATING,
        empty = { button ->
            if (titles.isNotEmpty()) {
                Text("Nothing matches these filters", style = DcTheme.type.title, color = DcColors.Text2)
                DcButton("Clear filters", onClick = { update(filter.cleared()) }, kind = DcButtonKind.Secondary, modifier = button.testTag("tv_grid_clear"))
            }
        },
        menus = { place ->
            when (menu) {
                TvGridMenu.SORT -> TvChoiceMenu("Sort by", CatalogSort.entries, filter.sort, { it.label }, { update(filter.copy(sort = it)); closeMenu() }, ::closeMenu, place)
                TvGridMenu.SHOW -> TvChoiceMenu(
                    "Show", WatchFilterLabels.keys.toList(), filter.watchState, WatchFilterLabels::getValue,
                    { update(filter.copy(watchState = it)); closeMenu() }, ::closeMenu, place, width = 312.dp,
                    footer = if (collections.isEmpty()) null else {
                        {
                            DcSwitchRow(
                                "Group collections", grouping.isOn,
                                { on ->
                                    grouping.turn(on)
                                    listState.requestScrollToItem(0)
                                },
                                Modifier.testTag("tv_group_collections"), icon = TvLineIcons.Stack
                            )
                        }
                    }
                )
                null -> Unit
            }
        }
    ) {
        if (hasChips) TvFilterChips(formats, filter.format, { it.label }, "tv_format", formatFocus) { update(filter.copy(format = it)) }
        Text(
            // Films, whether they are in stacks or not.
            if (matching.size == 1) "1 title" else "${matching.size} titles",
            style = DcTheme.type.caption, color = DcColors.Text3,
            modifier = Modifier.padding(start = 8.dp).weight(1f).testTag("tv_grid_count")
        )
        TvFilterChip(
            "Sort: ${filter.sort.label}", selected = false, onClick = { menu = TvGridMenu.SORT },
            Modifier.focusRequester(sortFocus).testTag("tv_grid_sort"), TvLineIcons.ChevronDown
        )
        TvFilterChip(
            "Show: ${WatchFilterLabels.getValue(filter.watchState)}", selected = filter.watchState != null, onClick = { menu = TvGridMenu.SHOW },
            Modifier.focusRequester(showFocus).testTag("tv_grid_watch"), TvLineIcons.ChevronDown
        )
    }
}
