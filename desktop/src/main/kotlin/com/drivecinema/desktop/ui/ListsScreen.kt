package com.drivecinema.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.browse.ListSort
import com.drivecinema.app.core.browse.TitleList
import com.drivecinema.app.core.lists.DeleteListTexts
import com.drivecinema.app.core.lists.ListActions
import com.drivecinema.app.core.lists.ListMenu
import com.drivecinema.app.core.lists.UserLists
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopConfirmDialog
import com.drivecinema.desktop.ui.design.DesktopMenuItem
import com.drivecinema.desktop.ui.design.DesktopMoreButton
import com.drivecinema.desktop.ui.design.DesktopPopups
import com.drivecinema.desktop.ui.design.DesktopSearchField
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlinx.coroutines.flow.drop

/**
 * My Lists: a chip for each list over a grid of what is on it. The Watchlist can't be renamed or deleted. [selectedId],
 * [sort] and [gridState] live in the caller, so they survive opening a title and coming back.
 */
@Composable
fun ListsScreen(
    lists: List<TitleList>,
    selectedId: String,
    onSelect: (listId: String) -> Unit,
    sort: ListSort,
    onSort: (ListSort) -> Unit,
    top: LibraryTopBar,
    gridState: LazyGridState,
    actions: TitleActions,
    listActions: ListActions
) {
    val selected = lists.find { it.id == selectedId } ?: lists.first()
    val shown = remember(selected, sort) { selected.sorted(sort) }
    var picture by remember(selected.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(gridState) {
        // Another list or order starts at the top; coming back from a title keeps the position.
        snapshotFlow { selectedId to sort }.drop(1).collect { gridState.scrollToItem(0) }
    }
    /** Null for a new list. */
    var renamed by remember { mutableStateOf<TitleList?>(null) }
    var isNaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TitleList?>(null) }

    LibraryFrame(top, gridState) {
        GridBackdrop(picture ?: shown.firstNotNullOfOrNull { it.backdropPath })
        LazyVerticalGrid(
            columns = GridCells.FixedSize(CARD_WIDTH),
            state = gridState,
            contentPadding = PaddingValues(start = PAGE_MARGIN, end = PAGE_MARGIN, top = top.contentTop, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            verticalArrangement = Arrangement.spacedBy(32.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    FlowRow(
                        Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("My Lists", color = DesktopColors.TextPrimary, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
                        lists.forEach { list -> ChoiceChip(list.name, list.id == selected.id, list.cards.size) { onSelect(list.id) } }
                        NewListChip { renamed = null; isNaming = true }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OptionMenu(sort.label, ListSort.entries, { it.label }, sort, onSort, icon = DesktopIcons.Sort, tooltip = "Sort by")
                        if (!selected.isWatchlist) {
                            DesktopMoreButton(
                                selected.name,
                                listOf(
                                    DesktopMenuItem("Rename list") { renamed = selected; isNaming = true },
                                    DesktopMenuItem("Delete list", destructive = true) { deleting = selected }
                                )
                            )
                        }
                    }
                }
            }
            items(shown, key = { it.key }) { card ->
                OpeningCard(card, actions, showsRating = sort == ListSort.RATING, onOpened = { card.backdropPath?.let { picture = it } })
            }
            val note = selected.missingNote ?: "Nothing on this list yet. Open a film or series and choose Add to list.".takeIf { shown.isEmpty() }
            if (note != null) {
                item(key = "note", span = { GridItemSpan(maxLineSpan) }) { Text(note, color = DesktopColors.TextSecondary, fontSize = 14.sp) }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(gridState), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = HEADER_HEIGHT))
    }

    if (isNaming) {
        val list = renamed
        ListNameDialog(
            list?.name,
            onSave = { name ->
                isNaming = false
                if (list == null) listActions.create(name, onCreated = onSelect) else listActions.rename(list.id, name)
            },
            onDismiss = { isNaming = false }
        )
    }
    deleting?.let { list ->
        DesktopConfirmDialog(
            title = DeleteListTexts.title(list.name),
            text = DeleteListTexts.TEXT,
            confirmLabel = DeleteListTexts.CONFIRM,
            onConfirm = { deleting = null; listActions.delete(list.id) },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
private fun NewListChip(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .height(38.dp)
            .desktopFocusRing(focused, 19.dp)
            .background(if (hovered) DesktopColors.SurfaceRaised else Color.Transparent, CircleShape)
            .drawBehind {
                val line = 1.dp.toPx()
                drawRoundRect(
                    Color.White.copy(alpha = 0.3f), Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(size.height / 2),
                    style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                )
            }
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(DesktopIcons.Add, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(18.dp))
        Text("New list", color = DesktopColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Names a new list, or renames the one called [currentName]. */
@Composable
private fun ListNameDialog(currentName: String?, onSave: (name: String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DesktopColors.Surface,
        titleContentColor = DesktopColors.TextPrimary,
        shape = RoundedCornerShape(DcTokens.Radius.SHEET.dp),
        title = { DesktopPopups.Track(); Text(if (currentName == null) "New list" else "Rename list", style = DesktopType.title) },
        text = { ListNameField(currentName.orEmpty(), if (currentName == null) "Add" else "Save", onSave) },
        confirmButton = {},
        dismissButton = { DesktopButton("Cancel", onClick = onDismiss, kind = DcButtonKind.Secondary) }
    )
}

/** A list's name with its save button; Enter saves too. */
@Composable
private fun ListNameField(currentName: String, saveLabel: String, onSave: (name: String) -> Unit) {
    var name by remember { mutableStateOf(currentName) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    val save = { if (name.isNotBlank()) onSave(name) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DesktopSearchField(
            name, { name = it.take(UserLists.MAX_NAME_LENGTH) }, "List name", Modifier.weight(1f).focusRequester(focus),
            height = 40.dp, onEnter = save, icon = null, trailing = {}
        )
        DesktopButton(saveLabel, onClick = save, enabled = name.isNotBlank())
    }
}

/**
 * The list button of a title's page. Its menu has a check on the lists the title is on and stays open; "New list" turns
 * into a name field in place, and the new list gets the title at once.
 */
@Composable
fun ListMenuButton(menu: ListMenu, listActions: ListActions) {
    var open by remember { mutableStateOf(false) }
    var isNaming by remember { mutableStateOf(false) }
    Box {
        DesktopButton(
            menu.label, onClick = { isNaming = false; open = true }, modifier = Modifier.widthIn(max = 320.dp), kind = DcButtonKind.Secondary, raised = true,
            icon = if (menu.isOnAny) DesktopIcons.Bookmark else DesktopIcons.BookmarkBorder, large = true
        )
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            offset = DpOffset(0.dp, 8.dp),
            shape = RoundedCornerShape(14.dp),
            containerColor = DesktopColors.SurfaceRaised,
            modifier = Modifier.width(280.dp)
        ) {
            DesktopPopups.Track()
            menu.options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.name, color = DesktopColors.TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = if (option.isOn) { { Icon(DesktopIcons.Check, contentDescription = null, tint = DesktopColors.Success, modifier = Modifier.size(20.dp)) } } else null,
                    onClick = { listActions.setOnList(option.listId, menu.card, !option.isOn) },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).semantics { toggleableState = ToggleableState(option.isOn) }
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = DesktopColors.Divider)
            if (isNaming) {
                Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                    ListNameField("", "Add") { name -> isNaming = false; listActions.create(name, menu.card) }
                }
            } else {
                DropdownMenuItem(
                    text = { Text("New list", color = DesktopColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
                    leadingIcon = { Icon(DesktopIcons.Add, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(20.dp)) },
                    onClick = { isNaming = true },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                )
            }
        }
    }
}
