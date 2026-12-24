package com.drivecinema.app.ui.tv.lists

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.browse.ListSort
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleList
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.lists.DeleteListTexts
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcConfirmDialog
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcIconButton
import com.drivecinema.app.ui.design.dcBleed
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.mobile.home.AccountUiState
import com.drivecinema.app.ui.tv.TvChoiceMenu
import com.drivecinema.app.ui.tv.TvFilterChip
import com.drivecinema.app.ui.tv.TvMenu
import com.drivecinema.app.ui.tv.TvMenuRow
import com.drivecinema.app.ui.tv.grid.TvGridNote
import com.drivecinema.app.ui.tv.grid.TvTitleGrid
import com.drivecinema.app.ui.tv.home.TvTab

/** What is open over the page: the Sort menu, the ⋯ menu or the question before deleting. */
private enum class TvListsDialog { SORT, MORE, DELETE }

/** My Lists: a chip for each list over a [TvTitleGrid] of what is on it. The Watchlist can't be renamed or deleted. */
@Composable
fun TvListsScreen(
    lists: List<TitleList>,
    /** False while the library is read. */
    ready: Boolean,
    selectedId: String,
    onSelect: (listId: String) -> Unit,
    onCardClick: (TitleCard) -> Unit,
    onNewList: () -> Unit,
    onRename: (TitleList) -> Unit,
    onDelete: (TitleList) -> Unit,
    onTab: (TvTab) -> Unit,
    modifier: Modifier = Modifier,
    account: AccountUiState = AccountUiState(),
    onAccountClick: (() -> Unit)? = null
) {
    val listState = rememberLazyListState()
    var sort by rememberSaveable { mutableStateOf(ListSort.ADDED) }
    var dialog by remember { mutableStateOf<TvListsDialog?>(null) }
    // A list deleted on another device leaves the Watchlist.
    val selected = lists.find { it.id == selectedId } ?: lists.first()
    val shown = remember(selected, sort) { selected.sorted(sort) }

    val selectedFocus = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val moreFocus = remember { FocusRequester() }

    fun closeMenu() {
        runCatching { (if (dialog == TvListsDialog.SORT) sortFocus else moreFocus).requestFocus() }
        dialog = null
    }

    // The ⋯ button that had the focus goes away with the deleted list.
    var deleted by remember { mutableStateOf(false) }
    LaunchedEffect(deleted) {
        if (!deleted) return@LaunchedEffect
        withFrameNanos { }
        runCatching { selectedFocus.requestFocus() }
        deleted = false
    }

    TvTitleGrid(
        tab = TvTab.MY_LISTS,
        shown = shown,
        ready = ready,
        barFocus = selectedFocus,
        listState = listState,
        onCardClick = onCardClick,
        onTab = onTab,
        account = account,
        onAccountClick = onAccountClick,
        modifier = modifier,
        showsRating = sort == ListSort.RATING,
        footnote = selected.missingNote,
        empty = {
            if (ready) {
                Text("Nothing to show on this list", style = DcTheme.type.title, color = DcColors.Text2)
                TvGridNote(selected.missingNote ?: "Open a film or series and choose Add to list.")
            }
        },
        menus = { place ->
            when (dialog) {
                TvListsDialog.SORT -> TvChoiceMenu(
                    "Sort by", ListSort.entries, sort, { it.label },
                    { sort = it; listState.requestScrollToItem(0); closeMenu() }, ::closeMenu, place
                )
                TvListsDialog.MORE -> TvMenu(::closeMenu, place, width = 184.dp) { start ->
                    TvMenuRow("Rename list", { closeMenu(); onRename(selected) }, Modifier.focusRequester(start), icon = AppIcons.Edit)
                    TvMenuRow("Delete list", { closeMenu(); dialog = TvListsDialog.DELETE }, icon = AppIcons.DeleteOutline)
                }
                else -> Unit
            }
        }
    ) {
        Row(
            Modifier.weight(1f).dcBleed(DcFocusRoom).horizontalScroll(rememberScrollState()).padding(horizontal = DcFocusRoom),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            lists.forEach { list ->
                key(list.id) {
                    TvFilterChip(
                        list.name, selected = list.id == selected.id,
                        onClick = { onSelect(list.id); listState.requestScrollToItem(0) },
                        (if (list.id == selected.id) Modifier.focusRequester(selectedFocus) else Modifier).widthIn(max = 260.dp).testTag("tv_list_${list.id}"),
                        count = list.cards.size
                    )
                }
            }
            TvFilterChip("New list", selected = false, onNewList, Modifier.testTag("tv_list_new"), leadingIcon = AppIcons.Add)
        }
        TvFilterChip(
            "Sort: ${sort.label}", selected = false, onClick = { dialog = TvListsDialog.SORT },
            Modifier.focusRequester(sortFocus).testTag("tv_grid_sort"), TvLineIcons.ChevronDown
        )
        if (!selected.isWatchlist) {
            DcIconButton(
                AppIcons.MoreVert, "More for ${selected.name}", onClick = { dialog = TvListsDialog.MORE },
                Modifier.size(38.dp).focusRequester(moreFocus).testTag("tv_list_more"), onImage = true
            )
        }
    }

    if (dialog == TvListsDialog.DELETE) {
        DcConfirmDialog(
            title = DeleteListTexts.title(selected.name),
            text = DeleteListTexts.TEXT,
            confirmLabel = DeleteListTexts.CONFIRM,
            onConfirm = {
                dialog = null
                deleted = true
                onSelect(UserListEntity.WATCHLIST_ID)
                onDelete(selected)
            },
            onDismiss = { dialog = null }
        )
    }
}
