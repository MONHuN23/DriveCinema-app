package com.drivecinema.app.ui.mobile.grid

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.drivecinema.app.core.browse.ListSort
import com.drivecinema.app.core.browse.TitleList
import com.drivecinema.app.core.lists.DeleteListTexts
import com.drivecinema.app.core.lists.ListActions
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcConfirmDialog
import com.drivecinema.app.ui.design.DcIconButton
import com.drivecinema.app.ui.details.ListNameField
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.mobile.PhoneChip
import com.drivecinema.app.ui.mobile.PhoneMargin
import com.drivecinema.app.ui.mobile.PhoneTitleActions
import com.drivecinema.app.ui.mobile.PhoneTitleCard

/** The Library's Lists part: a chip for each list, then what is on the chosen one. The Watchlist can't be renamed or deleted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneLists(
    lists: List<TitleList>,
    selectedId: String,
    onSelect: (listId: String) -> Unit,
    actions: PhoneTitleActions,
    listActions: ListActions?
) {
    var sort by rememberSaveable { mutableStateOf(ListSort.ADDED) }
    /** The list being named: an empty id is a new one. */
    var namingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val selected = lists.find { it.id == selectedId } ?: lists.first()
    val shown = remember(selected, sort) { selected.sorted(sort) }

    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()).padding(horizontal = PhoneMargin).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        lists.forEach { list ->
            PhoneChip(list.name, list.id == selected.id, Modifier.testTag("library_list_${list.id}"), list.cards.size) {
                onSelect(list.id)
                gridState.requestScrollToItem(0)
            }
        }
        DcIconButton(AppIcons.Add, "New list", { namingId = "" }, Modifier.size(44.dp).background(DcColors.Surface2, CircleShape).testTag("library_list_new"))
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextMenu(sort.label, ListSort.entries, sort, { it.label }, "library_sort", AppIcons.Sort) {
            sort = it
            gridState.requestScrollToItem(0)
        }
        if (!selected.isWatchlist) ListMoreButton(selected, onRename = { namingId = selected.id }, onDelete = { deletingId = selected.id })
    }
    LazyVerticalGrid(
        GridCells.Adaptive(100.dp), Modifier.fillMaxSize().testTag("library_grid"), gridState,
        contentPadding = PaddingValues(start = PhoneMargin, end = PhoneMargin, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        items(shown, key = { it.key }) { PhoneTitleCard(it, actions, showsRating = sort == ListSort.RATING) }
        val note = selected.missingNote ?: "Nothing on this list yet. Open a film or series and tap its bookmark.".takeIf { shown.isEmpty() }
        if (note != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(note, style = DcTheme.type.body, color = DcColors.Text3, modifier = Modifier.testTag("library_list_note"))
            }
        }
    }

    namingId?.let { id ->
        val renamed = lists.find { it.id == id }
        // A sheet, not a Dialog: there the focused name field never stops measuring itself (seen in PhoneListsTest).
        ModalBottomSheet(
            onDismissRequest = { namingId = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = DcColors.Surface1,
            contentWindowInsets = { WindowInsets.navigationBars.union(WindowInsets.ime) }
        ) {
            Column(Modifier.padding(start = PhoneMargin, end = PhoneMargin, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (renamed == null) "New list" else "Rename list", style = DcTheme.type.title, color = DcColors.Text1)
                ListNameField(renamed?.name.orEmpty(), if (renamed == null) "Add" else "Save", onSave = { name ->
                    namingId = null
                    if (renamed == null) listActions?.create(name, onCreated = onSelect) else listActions?.rename(renamed.id, name)
                })
            }
        }
    }
    lists.find { it.id == deletingId }?.let { list ->
        DcConfirmDialog(
            title = DeleteListTexts.title(list.name),
            text = DeleteListTexts.TEXT,
            confirmLabel = DeleteListTexts.CONFIRM,
            onConfirm = { deletingId = null; listActions?.delete(list.id) },
            onDismiss = { deletingId = null }
        )
    }
}

@Composable
private fun ListMoreButton(list: TitleList, onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        DcIconButton(AppIcons.MoreVert, "More for ${list.name}", { open = true }, Modifier.size(44.dp).testTag("library_list_more"))
        DropdownMenu(open, { open = false }, containerColor = DcColors.Surface2) {
            listOf(Triple("Rename list", AppIcons.Edit, onRename), Triple("Delete list", AppIcons.DeleteOutline, onDelete)).forEach { (label, icon, onClick) ->
                DropdownMenuItem(
                    text = { Text(label, style = DcTheme.type.body, color = DcColors.Text1) },
                    leadingIcon = { Icon(icon, contentDescription = null, tint = DcColors.Text1) },
                    onClick = { open = false; onClick() }
                )
            }
        }
    }
}
