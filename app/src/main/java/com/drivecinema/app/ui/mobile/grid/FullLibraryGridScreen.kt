package com.drivecinema.app.ui.mobile.grid

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.mobile.PhoneChip
import com.drivecinema.app.ui.mobile.PhoneMargin
import com.drivecinema.app.ui.mobile.PhoneTitleActions
import com.drivecinema.app.ui.mobile.PhoneTitleCard
import com.drivecinema.app.ui.search.CatalogFilterSaver

/** The Library tab's parts. */
enum class LibraryKind(val label: String) { FILMS("Films"), SERIES("Series"), LISTS("Lists") }

/**
 * The phone's Library tab (FEAT-015): the lists, or Films or Series with the watch-state chips with counts, a format and a sort menu,
 * then the posters. The choices survive a rotation and another tab.
 */
@Composable
fun FullLibraryGridScreen(
    films: List<TitleCard>,
    series: List<TitleCard>,
    kind: LibraryKind,
    onKind: (LibraryKind) -> Unit,
    actions: PhoneTitleActions,
    modifier: Modifier = Modifier,
    listCount: Int = 0,
    /** What is under the switch while [kind] is LISTS. */
    lists: @Composable () -> Unit = {},
    topButtons: @Composable () -> Unit = {},
    collections: List<TitleCollection> = emptyList(),
    grouping: CollectionGrouping = remember { CollectionGrouping() }
) {
    var chosen by rememberSaveable(stateSaver = CatalogFilterSaver) { mutableStateOf(CatalogFilter()) }
    val gridState = rememberLazyGridState()
    val showSeries = kind == LibraryKind.SERIES
    val entries = remember(films, series, showSeries) { catalogEntries(if (showSeries) series else films) }
    val formats = remember(entries) { FormatCategory.entries.filter { format -> format == FormatCategory.ALL || entries.any { it.format == format } } }
    // A format this list doesn't have filters nothing.
    val filter = chosen.copy(format = chosen.format.takeIf { it in formats } ?: FormatCategory.ALL)
    val counts = remember(entries, filter) { CatalogClassifier.watchCounts(entries, filter) }
    val shown = remember(entries, filter, collections, grouping.isOn) {
        val matching = CatalogClassifier.apply(entries, filter)
        if (grouping.isOn) groupCollections(matching, collections, filter.sort) else matching.map { it.item }
    }
    fun update(new: CatalogFilter) {
        chosen = new
        gridState.requestScrollToItem(0)
    }

    Column(modifier.fillMaxSize().background(DcColors.Canvas)) {
        Row(Modifier.fillMaxWidth().padding(start = PhoneMargin, end = 14.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Library", style = DcTheme.type.display, color = DcColors.Text1, modifier = Modifier.weight(1f).semantics { heading() })
            topButtons()
        }
        KindSegments(kind, mapOf(LibraryKind.FILMS to films.size, LibraryKind.SERIES to series.size, LibraryKind.LISTS to listCount)) {
            onKind(it)
            gridState.requestScrollToItem(0)
        }
        if (kind == LibraryKind.LISTS) {
            lists()
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()).padding(horizontal = PhoneMargin).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WatchFilterLabels.forEach { (state, label) ->
                PhoneChip(label, state == filter.watchState, Modifier.testTag("library_filter_$label"), counts[state] ?: 0) { update(filter.copy(watchState = state)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (formats.size > 1) {
                fun name(format: FormatCategory) = if (format == FormatCategory.ALL) "All formats" else format.label
                TextMenu(name(filter.format), formats, filter.format, ::name, "library_format") { update(filter.copy(format = it)) }
            } else {
                Spacer(Modifier)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextMenu(filter.sort.label, CatalogSort.entries, filter.sort, { it.label }, "library_sort", AppIcons.Sort) { update(filter.copy(sort = it)) }
                if (!showSeries && collections.isNotEmpty()) {
                    Box(
                        Modifier.padding(end = 8.dp).size(44.dp).clip(CircleShape).background(if (grouping.isOn) DcColors.Surface3 else Color.Transparent)
                            .toggleable(grouping.isOn, role = Role.Switch) {
                                grouping.turn(it)
                                gridState.requestScrollToItem(0)
                            }.testTag("library_group"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(AppIcons.Collection, contentDescription = "Group collections", tint = if (grouping.isOn) DcColors.Text1 else DcColors.Text3, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    if (filter.isFiltered) "Nothing matches these filters" else if (showSeries) "No series yet" else "No films yet",
                    style = DcTheme.type.rowTitle, color = DcColors.Text1, modifier = Modifier.testTag("library_empty")
                )
                if (filter.isFiltered) DcButton("Clear filters", onClick = { update(filter.cleared()) }, kind = DcButtonKind.Secondary, modifier = Modifier.testTag("library_clear"))
            }
        } else {
            LazyVerticalGrid(
                GridCells.Adaptive(100.dp), Modifier.fillMaxSize().testTag("library_grid"), gridState,
                contentPadding = PaddingValues(start = PhoneMargin, end = PhoneMargin, top = 4.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(13.dp), verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(shown, key = { it.key }) { PhoneTitleCard(it, actions, showsRating = filter.sort == CatalogSort.RATING) }
            }
        }
    }
}

/** The [LibraryKind]s as a segmented control (a pill track with the selected part raised). */
@Composable
private fun KindSegments(kind: LibraryKind, counts: Map<LibraryKind, Int>, onChange: (LibraryKind) -> Unit) {
    Row(
        Modifier.padding(start = PhoneMargin, end = PhoneMargin, top = 6.dp).fillMaxWidth().clip(CircleShape).background(DcColors.Surface1).padding(4.dp).selectableGroup()
    ) {
        counts.forEach { (part, count) ->
            val selected = kind == part
            val color = if (selected) DcColors.Text1 else DcColors.Text3
            Row(
                Modifier.weight(1f).height(44.dp).clip(CircleShape).background(if (selected) DcColors.Surface3 else Color.Transparent)
                    .selectable(selected, role = Role.Tab) { onChange(part) }.testTag("library_kind_${part.label.lowercase()}"),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically
            ) {
                Text(part.label, style = DcTheme.type.label.copy(fontSize = 16.sp), color = color)
                Text(count.toString(), style = DcTheme.type.label.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), color = color.copy(alpha = 0.8f))
            }
        }
    }
}

/** The chosen option as text; a tap opens the others. */
@Composable
internal fun <T> TextMenu(text: String, options: List<T>, selected: T, label: (T) -> String, tag: String, icon: ImageVector? = null, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.height(44.dp).clip(CircleShape).clickable(role = Role.DropdownList) { open = true }.padding(horizontal = 12.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) Icon(icon, contentDescription = "Sort by", tint = DcColors.Text2, modifier = Modifier.size(20.dp))
            Text(text, style = DcTheme.type.label, color = DcColors.Text2)
            if (icon == null) Icon(AppIcons.ExpandMore, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(open, { open = false }, containerColor = DcColors.Surface2) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option), style = DcTheme.type.body, color = DcColors.Text1) },
                    trailingIcon = if (option == selected) { { Icon(AppIcons.Check, contentDescription = "Selected", tint = DcColors.Success) } } else null,
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                    modifier = Modifier.testTag("${tag}_${label(option)}")
                )
            }
        }
    }
}
