package com.drivecinema.desktop.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.catalogEntries
import com.drivecinema.app.core.browse.groupCollections
import com.drivecinema.app.core.metadata.CatalogClassifier
import com.drivecinema.app.core.metadata.CatalogEntry
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.core.metadata.CatalogSort
import com.drivecinema.app.core.metadata.FormatCategory
import com.drivecinema.app.core.metadata.WatchFilterLabels
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.player.WatchState
import com.drivecinema.desktop.browse.BrowseKind
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopSwitchTrack
import com.drivecinema.desktop.ui.design.DesktopPopups
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Task L.1, FEAT-013: every film or every series as a grid of opening cards, with format, genre and watch-state filters.
 * [filter] and [gridState] live in the caller, so they survive opening a title and coming back.
 */
@Composable
fun BrowseScreen(
    kind: BrowseKind,
    cards: List<TitleCard>,
    filter: CatalogFilter,
    onFilter: (CatalogFilter) -> Unit,
    top: LibraryTopBar,
    gridState: LazyGridState,
    actions: TitleActions,
    collections: List<TitleCollection> = emptyList(),
    isGrouped: Boolean = false,
    onGroup: (Boolean) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val entries = remember(cards) { catalogEntries(cards) }
    val matching = remember(entries, filter) { CatalogClassifier.apply(entries, filter) }
    val shown = remember(matching, collections, isGrouped) {
        if (isGrouped) groupCollections(matching, collections, filter.sort) else matching.map { it.item }
    }
    // The picture behind the header is of the card opened last.
    var picture by remember(kind) { mutableStateOf<String?>(null) }
    // A new sort or filter starts at the top; coming back from a title keeps the position.
    val change = { new: CatalogFilter ->
        onFilter(new)
        scope.launch { gridState.scrollToItem(0) }
        Unit
    }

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
                // The count is of films, whether they are in stacks or not.
                GridHeader(kind, entries, matching.size, filter, change) {
                    if (collections.isNotEmpty()) {
                        GroupSwitch(isGrouped) { on ->
                            onGroup(on)
                            scope.launch { gridState.scrollToItem(0) }
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    if (cards.isEmpty()) GridNote("No ${kind.label.lowercase()} in your library yet")
                    else GridNote("Nothing matches these filters") { change(filter.cleared()) }
                }
            }
            items(shown, key = { it.key }) { card ->
                OpeningCard(card, actions, showsRating = filter.sort == CatalogSort.RATING, onOpened = { card.backdropPath?.let { picture = it } })
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(gridState), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = HEADER_HEIGHT))
    }
}

@Composable
internal fun GridBackdrop(path: String?) {
    val dark = DesktopColors.Background
    Box(Modifier.fillMaxWidth().height(430.dp)) {
        Crossfade(TmdbImages.wideBackdrop(path), animationSpec = tween(500)) {
            RemoteImage(it, null, Modifier.fillMaxSize().alpha(0.5f), alignment = BiasAlignment(0f, -0.5f), placeholder = Color.Transparent)
        }
        Box(
            Modifier.fillMaxSize()
                .background(Brush.horizontalGradient(0f to dark, 0.55f to dark.copy(alpha = 0.5f), 1f to dark.copy(alpha = 0.3f)))
                .background(Brush.verticalGradient(0f to dark.copy(alpha = 0.5f), 0.4f to dark.copy(alpha = 0.55f), 1f to dark))
        )
    }
}

/** The title, how many titles there are, and the filters; in a narrow window they take two lines. */
@Composable
private fun GridHeader(kind: BrowseKind, entries: List<CatalogEntry<TitleCard>>, shown: Int, filter: CatalogFilter, onFilter: (CatalogFilter) -> Unit, groupSwitch: @Composable () -> Unit) {
    val counts = remember(entries, filter) { CatalogClassifier.watchCounts(entries, filter) }
    val genres = remember(entries) { CatalogClassifier.genreFacets(entries).map { it.genre }.sorted() }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(kind.label, color = DesktopColors.TextPrimary, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
            Text(
                if (filter.isFiltered) "$shown of ${entries.size}" else entries.size.toString(),
                color = DesktopColors.TextSecondary, fontSize = 18.sp, modifier = Modifier.padding(end = 20.dp)
            )
            FormatCategory.entries.forEach { format ->
                ChoiceChip(format.label, filter.format == format) { onFilter(filter.copy(format = format)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            groupSwitch()
            WatchFilterControl(filter.watchState, counts) { onFilter(filter.copy(watchState = it)) }
            OptionMenu(
                label = filter.genre ?: "All genres",
                choices = listOf<String?>(null) + genres,
                choiceLabel = { it ?: "All genres" },
                selected = filter.genre,
                onChoose = { onFilter(filter.copy(genre = it)) }
            )
            OptionMenu(
                label = filter.sort.label,
                choices = CatalogSort.entries,
                choiceLabel = { it.label },
                selected = filter.sort,
                onChoose = { onFilter(filter.copy(sort = it)) },
                icon = DesktopIcons.Sort,
                tooltip = "Sort by"
            )
        }
    }
}

private val FILTER_HEIGHT = 40.dp

/** "Group collections": the films of a collection as one stack. */
@Composable
private fun GroupSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .height(FILTER_HEIGHT)
            .desktopFocusRing(focused, FILTER_HEIGHT / 2)
            .clip(CircleShape)
            .background(if (hovered) DesktopColors.SurfaceSelected else DesktopColors.SurfaceRaised)
            .border(1.dp, Color(0x1AFFFFFF), CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .toggleable(on, interaction, indication = null, role = Role.Switch, onValueChange = onChange)
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(DesktopIcons.Collection, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(18.dp))
        Text("Group collections", color = DesktopColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        DesktopSwitchTrack(on)
    }
}

/** All / Unwatched / In progress / Watched as one control; the chosen one is light on dark, never brand red. */
@Composable
private fun WatchFilterControl(selected: WatchState?, counts: Map<WatchState?, Int>, onSelect: (WatchState?) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .height(FILTER_HEIGHT)
            .background(DesktopColors.Surface, CircleShape)
            .padding(3.dp)
            .selectableGroup()
    ) {
        WatchFilterLabels.forEach { (state, label) -> Segment(label, counts.getValue(state), selected = state == selected) { onSelect(state) } }
    }
}

@Composable
private fun Segment(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier
            .fillMaxHeight()
            .desktopFocusRing(focused, (FILTER_HEIGHT - 6.dp) / 2)
            .clip(CircleShape)
            .background(
                when {
                    selected -> DesktopColors.TextPrimary
                    hovered -> DesktopColors.SurfaceRaised
                    else -> Color.Transparent
                }
            )
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .selectable(selected, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        val content = if (selected) DesktopColors.Background else if (hovered) DesktopColors.TextPrimary else Color(0xFFC3C6CB)
        Text(label, color = content, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(count.toString(), color = content.copy(alpha = 0.78f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Pill that opens a menu of [choices], with a check on the [selected] one (genre, sort). */
@Composable
internal fun <T> OptionMenu(
    label: String,
    choices: List<T>,
    choiceLabel: (T) -> String,
    selected: T,
    onChoose: (T) -> Unit,
    icon: ImageVector? = null,
    tooltip: String? = null
) {
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box {
        val pill = @Composable {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .height(FILTER_HEIGHT)
                    .desktopFocusRing(focused, FILTER_HEIGHT / 2)
                    .clip(CircleShape)
                    .background(if (hovered || open) DesktopColors.SurfaceSelected else DesktopColors.SurfaceRaised)
                    .border(1.dp, if (open) Color.White else Color(0x1AFFFFFF), CircleShape)
                    .hoverable(interaction)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(interactionSource = interaction, indication = null, role = Role.DropdownList) { open = true }
                    .padding(start = if (icon != null) 12.dp else 14.dp, end = 9.dp)
            ) {
                icon?.let { Icon(it, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(18.dp)) }
                Text(label, color = DesktopColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Icon(DesktopIcons.ExpandMore, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(20.dp))
            }
        }
        if (tooltip != null) WithTooltip(tooltip) { pill() } else pill()
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            offset = DpOffset(0.dp, 6.dp),
            shape = RoundedCornerShape(14.dp),
            containerColor = DesktopColors.SurfaceRaised
        ) {
            DesktopPopups.Track()
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choiceLabel(choice), color = DesktopColors.TextPrimary, fontSize = 14.sp) },
                    leadingIcon = {
                        if (choice == selected) Icon(DesktopIcons.Check, contentDescription = "Selected", tint = DesktopColors.Accent, modifier = Modifier.size(20.dp))
                        else Spacer(Modifier.size(20.dp))
                    },
                    onClick = { open = false; onChoose(choice) },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                )
            }
        }
    }
}

@Composable
private fun GridNote(text: String, onClear: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 160.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text, color = DesktopColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (onClear != null) DesktopButton("Clear filters", onClick = onClear, kind = DcButtonKind.Secondary, raised = true)
    }
}
