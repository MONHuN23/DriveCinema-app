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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.metadata.TmdbSeriesResult
import com.drivecinema.app.core.naming.NamePart
import com.drivecinema.app.core.naming.NameParts
import com.drivecinema.app.core.naming.NamingGuideState
import com.drivecinema.app.core.naming.NamingLibraryTitle
import com.drivecinema.app.core.naming.NamingPick
import com.drivecinema.app.core.naming.NamingSearchKind
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.auth.WriteAccessState
import com.drivecinema.desktop.naming.OrganizerState
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopGroup
import com.drivecinema.desktop.ui.design.DesktopGroupDivider
import com.drivecinema.desktop.ui.design.DesktopSearchField
import com.drivecinema.desktop.ui.design.DesktopSectionHeader
import com.drivecinema.desktop.ui.design.DesktopStatusChip
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What the naming helper's buttons do (`NamingGuideModel`'s calls). [copy] puts text on the clipboard. */
class DesktopNamingHelperActions(
    val setQuery: (String) -> Unit = {},
    val setKind: (NamingSearchKind) -> Unit = {},
    val search: () -> Unit = {},
    val pickSeries: (TmdbSeriesResult) -> Unit = {},
    val pickFilm: (TmdbMetadata) -> Unit = {},
    val pickFromLibrary: (NamingLibraryTitle) -> Unit = {},
    val closePick: () -> Unit = {},
    val startOver: () -> Unit = {},
    val openSeason: (Int) -> Unit = {},
    val setLayout: (season: Int, NamingGuide.Layout) -> Unit = { _, _ -> },
    val setExtension: (String) -> Unit = {},
    val retrySeason: (Int) -> Unit = {},
    val copy: (String) -> Unit = {},
    val back: () -> Unit = {}
)

/** Creating a title's folders on Drive (FEAT-019): the import's write access, and only when the button is pressed. */
class DriveFolders(
    /** Null: not known yet. */
    val mayWrite: Boolean?,
    val access: WriteAccessState = WriteAccessState.Idle(),
    val requestAccess: (onGranted: () -> Unit) -> Unit = {},
    /** Creates what is missing of each path below the library folder; returns the first one's Drive ID. */
    val create: suspend (List<List<String>>) -> String,
    val open: (folderId: String) -> Unit = {},
    /** FEAT-031: how many folders other devices wait for. */
    val askedFor: Int = 0,
    /** FEAT-028: the picked series' files on Drive; null when it has none there. */
    val files: FilesOnDrive? = null
)

/** [fix] opens the bulk organizer's preview of the series' folder; nothing is renamed before it is confirmed. */
class FilesOnDrive(val count: Int, val fix: () -> Unit)

/**
 * The PC's naming helper (Task R.3, FEAT-011), a page of its own: search TMDB, or take a title of the library, and copy
 * the folder and file names the app recognises. The results stay on the left while a title's names are on the right;
 * in a narrow window one replaces the other. With [drive] (a Drive library is open) it also creates the folders.
 * Files dropped anywhere on the page, or chosen, open the bulk organizer's preview in its place (FEAT-025).
 */
@Composable
fun NamingHelperScreen(
    state: NamingGuideState,
    library: List<NamingLibraryTitle>,
    actions: DesktopNamingHelperActions,
    backLabel: String = "Back",
    drive: DriveFolders? = null,
    organizer: OrganizerState = OrganizerState(),
    organizerActions: BulkOrganizerActions? = null
) {
    var isDropping by remember { mutableStateOf(false) }
    val takesFiles = organizerActions != null && state.tmdbAvailable && !organizer.isBusy
    Box(
        Modifier.fillMaxSize().background(DesktopColors.Background)
            .then(if (takesFiles) Modifier.fileDrop({ isDropping = it }, organizerActions!!.open) else Modifier),
        contentAlignment = Alignment.TopCenter
    ) {
        if (organizerActions != null && organizer.isOpen) OrganizerPreview(organizer, organizerActions, drive)
        else HelperPage(state, library, actions, backLabel, drive, organizer, organizerActions)
        if (isDropping && takesFiles) DropOverlay()
    }
}

@Composable
private fun HelperPage(
    state: NamingGuideState, library: List<NamingLibraryTitle>, actions: DesktopNamingHelperActions, backLabel: String,
    drive: DriveFolders?, organizer: OrganizerState, organizerActions: BulkOrganizerActions?
) {
    val hasResults = state.seriesResults != null || state.filmResults != null || state.picked != null
    val takesFolders = organizerActions != null && state.tmdbAvailable && state.kind == NamingSearchKind.SERIES
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // The results scroll by themselves, next to the picked title's names.
        Column(
            Modifier.fillMaxHeight().then(if (hasResults) Modifier else Modifier.verticalScroll(scroll))
                .widthIn(max = 1280.dp).fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 24.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                DesktopButton(backLabel, onClick = actions.back, kind = DcButtonKind.Tertiary, icon = DesktopIcons.ArrowBack)
                if (organizerActions != null) OrganizerUndo(organizer, organizerActions)
            }
            Text(
                NamingTexts.HELPER_TITLE,
                style = DesktopType.display,
                color = DesktopColors.TextPrimary,
                modifier = Modifier.padding(top = 10.dp).semantics { heading() }
            )
            Text(if (organizerActions != null) HELPER_INTRO else NamingTexts.HELPER_INTRO, style = DesktopType.lead, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 20.dp))
            if (!state.tmdbAvailable) DesktopBanner(NamingTexts.NEEDS_TMDB, Modifier.padding(bottom = 16.dp), kind = DcBannerKind.Warning)
            if (drive != null && drive.askedFor > 0 && drive.mayWrite == false) AskedForFolders(drive)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DesktopSegmented(NamingSearchKind.entries, state.kind, NamingTexts::kindLabel, actions.setKind, height = 48.dp)
                SearchField(state, actions, Modifier.weight(1f))
                // Instead of the drop card, which would push the names down; a drop still works.
                if (hasResults && takesFolders) DesktopButton("Rename a folder", onClick = organizerActions!!.addFolder, kind = DcButtonKind.Secondary, icon = DesktopIcons.Folder)
            }
            if (state.searchFailed) DesktopBanner(NamingTexts.TMDB_FAILED, Modifier.padding(top = 16.dp), kind = DcBannerKind.Error)
            if (organizerActions != null) {
                OrganizerLastBatch(organizer, organizerActions, Modifier.padding(top = 20.dp))
                if (takesFolders && !hasResults) OrganizerDropZone(organizerActions, Modifier.padding(top = 20.dp))
            }
            Spacer(Modifier.height(if (hasResults) 24.dp else 32.dp))
            if (hasResults) Results(state, actions, drive) else Start(state, library, actions)
        }
        if (!hasResults) VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

/** Folders wait for this PC's permission; once it is given they are made by themselves. */
@Composable
private fun AskedForFolders(drive: DriveFolders) = Column(Modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val isWaiting = drive.access is WriteAccessState.WaitingForBrowser
    WhiteBar(
        NamingTexts.askedFor(drive.askedFor), if (isWaiting) NamingTexts.ALLOW_WAITING else NamingTexts.ALLOW_CREATE,
        onClick = { if (!isWaiting) drive.requestAccess {} }, supporting = NamingTexts.ASKED_FOR_HELP
    ) { Icon(DesktopIcons.Folder, contentDescription = null, tint = Color(0xFFB8862B), modifier = Modifier.size(28.dp)) }
    BrowserLink(drive.access)
    (drive.access as? WriteAccessState.Idle)?.errorMessage?.let { DesktopBanner(it, kind = DcBannerKind.Error) }
}

/** Google's page, when no browser opened. */
@Composable
private fun BrowserLink(access: WriteAccessState, modifier: Modifier = Modifier) {
    val waiting = access as? WriteAccessState.WaitingForBrowser
    if (waiting?.browserOpened == false) waiting.authorizationUrl?.let {
        SelectionContainer { Text(it, style = DesktopType.supporting, color = NameKeyBlue, modifier = modifier) }
    }
}

/** The PC does more than the phone's helper ([NamingTexts.HELPER_INTRO]). */
private const val HELPER_INTRO = "Copy the right name for one title, or have a whole folder renamed."

@Composable
private fun SearchField(state: NamingGuideState, actions: DesktopNamingHelperActions, modifier: Modifier) {
    DesktopSearchField(
        state.query, actions.setQuery, NamingTexts.SEARCH_HINT, modifier, height = 56.dp, onEnter = actions.search,
        trailing = if (state.isSearching) ({ CircularProgressIndicator(color = DesktopColors.TextSecondary, strokeWidth = 2.dp, modifier = Modifier.size(18.dp)) }) else null
    )
}

// ---- Before a search ----

@Composable
private fun Start(state: NamingGuideState, library: List<NamingLibraryTitle>, actions: DesktopNamingHelperActions) {
    Column(Modifier.padding(bottom = 40.dp)) {
        SettingsColumns(sideWidth = 340.dp, side = { HowNamesAreBuilt() }) {
            val titles = library.filter { it.kind == state.kind }
            if (titles.isNotEmpty() && state.tmdbAvailable) LibraryTitles(titles, actions.pickFromLibrary)
            if (state.recent.isNotEmpty()) {
                DesktopSectionHeader(NamingTexts.RECENT, supporting = NamingTexts.RECENT_HELP)
                DesktopGroup {
                    state.recent.forEachIndexed { index, path ->
                        if (index > 0) DesktopGroupDivider(startInset = 18.dp)
                        NameRow(path) { CopyButton(NamingTexts.nameOf(path), actions.copy, kind = DcButtonKind.Secondary, small = true) }
                    }
                }
            }
        }
    }
}

private const val POSTERS_PER_ROW = 6

@Composable
private fun LibraryTitles(titles: List<NamingLibraryTitle>, onPick: (NamingLibraryTitle) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(NamingTexts.FROM_LIBRARY, style = DesktopType.title, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
            Text(NamingTexts.FROM_LIBRARY_HELP, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
        }
        if (titles.size > POSTERS_PER_ROW) {
            DesktopButton(if (all) "Show fewer" else "Show all ${titles.size}", onClick = { all = !all }, kind = DcButtonKind.Tertiary, small = true)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        (if (all) titles else titles.take(POSTERS_PER_ROW)).chunked(POSTERS_PER_ROW).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { title ->
                    PosterCard(title.title, title.year?.toString(), TmdbImages.poster(title.posterPath), Modifier.weight(1f), onClick = { onPick(title) })
                }
                repeat(POSTERS_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun HowNamesAreBuilt() {
    SettingsCard(NamingTexts.HOW_BUILT) {
        LabelledName("Film", "The Lego Movie (2014).mkv", "Title", "Year")
        LabelledName("Episode", "Breaking Bad S01E01.mkv", "Series", "Season, episode")
        Text(NamingTexts.WHERE, style = DesktopType.label, color = DesktopColors.TextPrimary, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
        FolderTree(exampleTree)
    }
}

/** A name with what each part of it is written underneath. */
@Composable
private fun LabelledName(what: String, name: String, title: String, key: String) {
    Text(what, style = DesktopType.supporting, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
    Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NameParts.of(name).forEach { part ->
            val isKey = part.kind == NamePart.Kind.KEY
            Column(Modifier.width(IntrinsicSize.Max)) {
                Text(
                    part.text.trim(),
                    style = DesktopType.rowTitle,
                    fontWeight = if (isKey) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isKey) NameKeyBlue else if (part.kind == NamePart.Kind.TITLE) Color.White else DesktopColors.TextTertiary,
                    maxLines = 1
                )
                Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(2.dp).background(if (isKey) NameKeyBlue else DesktopColors.Outline))
                Text(
                    if (isKey) key else if (part.kind == NamePart.Kind.TITLE) title else "File type",
                    style = DesktopType.caption,
                    color = DesktopColors.TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/** A name on a row of its own, with its button at the end. */
@Composable
private fun NameRow(name: String, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(coloredName(name), style = DesktopType.lead, modifier = Modifier.weight(1f))
        trailing()
    }
}

// ---- The results, and the names of the picked one ----

@Composable
private fun Results(state: NamingGuideState, actions: DesktopNamingHelperActions, drive: DriveFolders?) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 900.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                ResultList(state, actions, Modifier.width(372.dp))
                Box(Modifier.weight(1f)) { if (state.picked != null) Picked(state, actions, drive) else if (resultCount(state) > 0) HowNamesAreBuilt() }
            }
        } else if (state.picked != null) {
            Column {
                DesktopButton(NamingTexts.resultCount(resultCount(state)), onClick = actions.closePick, kind = DcButtonKind.Tertiary, icon = DesktopIcons.ArrowBack, small = true)
                Picked(state, actions, drive)
            }
        } else {
            ResultList(state, actions, Modifier.fillMaxWidth())
        }
    }
}

private fun resultCount(state: NamingGuideState) = state.seriesResults?.size ?: state.filmResults?.size ?: 0

@Composable
private fun ResultList(state: NamingGuideState, actions: DesktopNamingHelperActions, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(NamingTexts.resultCount(resultCount(state)), style = DesktopType.body, color = DesktopColors.TextSecondary)
            DesktopButton(NamingTexts.START_OVER, onClick = actions.startOver, kind = DcButtonKind.Tertiary, small = true)
        }
        // The search field can be empty beside a picked title: then nothing was searched (BUG-038).
        if ((state.seriesResults ?: state.filmResults)?.isEmpty() == true && !state.isSearching) {
            Text(NamingTexts.noResults(state.query.trim()), style = DesktopType.rowTitle, color = DesktopColors.TextPrimary)
            Text(NamingTexts.NO_RESULTS_HELP, style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 4.dp))
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(state.seriesResults.orEmpty()) { result ->
                val isPicked = (state.picked as? NamingPick.Series)?.result?.metadata?.tmdbId == result.metadata.tmdbId
                ResultRow(result.metadata, NamingSearchKind.SERIES, isPicked, result.animated, onClick = { actions.pickSeries(result) })
            }
            items(state.filmResults.orEmpty()) { film ->
                val isPicked = (state.picked as? NamingPick.Film)?.film?.tmdbId == film.tmdbId
                ResultRow(film, NamingSearchKind.FILMS, isPicked, animated = false, onClick = { actions.pickFilm(film) }) {
                    CopyIconButton(NamingGuide.filmPreview(film, state.extension), actions.copy)
                }
            }
        }
    }
}

@Composable
private fun ResultRow(
    metadata: TmdbMetadata,
    kind: NamingSearchKind,
    isPicked: Boolean,
    animated: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(3.dp)
            .desktopFocusRing(focused, DcTokens.Radius.CARD.dp)
            .background(if (isPicked) DesktopColors.SurfaceSelected else if (hovered) DesktopColors.Surface else Color.Transparent, RoundedCornerShape(DcTokens.Radius.CARD.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { selected = isPicked }
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).height(36.dp).background(if (isPicked) DesktopColors.Accent else Color.Transparent, CircleShape))
        NamingPoster(metadata.posterPath, 44.dp, Modifier.padding(start = 9.dp, top = 9.dp, bottom = 9.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(metadata.title, style = DesktopType.rowTitle, color = DesktopColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                NamingTexts.kindLine(metadata.year, kind) + if (animated) " · ${NamingTexts.ANIMATION}" else "",
                style = DesktopType.supporting,
                color = DesktopColors.TextSecondary
            )
        }
        trailing()
    }
}

@Composable
private fun Picked(state: NamingGuideState, actions: DesktopNamingHelperActions, drive: DriveFolders?) {
    val picked = state.picked ?: return
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list, contentPadding = PaddingValues(end = 16.dp, bottom = 40.dp)) {
            when (picked) {
                is NamingPick.Series -> seriesItems(picked, state.extension, actions, drive)
                is NamingPick.Film -> item { FilmNames(picked, state.extension, actions, drive) }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(list), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

/** The picked title: its poster, and whether the app finds it by the name below. */
@Composable
private fun PickedHead(metadata: TmdbMetadata, kind: NamingSearchKind, isLoading: Boolean, warning: String?, onDrive: FilesOnDrive? = null) {
    Row(Modifier.padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        NamingPoster(metadata.posterPath, 84.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(metadata.title, style = DesktopType.headline, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
            Text(NamingTexts.kindLine(metadata.year, kind) + onDrive?.let { " · ${NamingTexts.filesOnDrive(it.count)}" }.orEmpty(), style = DesktopType.body, color = DesktopColors.TextSecondary)
            when {
                isLoading -> Unit
                warning == null -> DesktopStatusChip(NamingTexts.FOUND, kind = DcStatusKind.Success, icon = DesktopIcons.Check)
                else -> Text(warning, style = DesktopType.supporting, color = DesktopColors.Warning)
            }
        }
        if (onDrive != null) DesktopButton(NamingTexts.FIX_ON_DRIVE, onDrive.fix, Modifier.align(Alignment.CenterVertically).heightIn(min = 48.dp), icon = DesktopIcons.Edit)
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.seriesItems(picked: NamingPick.Series, extension: String, actions: DesktopNamingHelperActions, drive: DriveFolders?) {
    val plan = picked.plan
    item(key = "head") {
        PickedHead(picked.result.metadata, NamingSearchKind.SERIES, plan == null, NamingTexts.folderCheck(picked.folderFindsShow), drive?.files)
    }
    when {
        picked.isLoading -> item(key = "loading") { NamingLoading() }
        plan == null -> item(key = "failed") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DesktopBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
                DesktopButton(NamingTexts.RETRY, onClick = { actions.pickSeries(picked.result) }, kind = DcButtonKind.Secondary)
            }
        }
        else -> {
            val section = picked.openSection
            val table = section?.table
            item(key = "folders") {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val folder = picked.folderName.orEmpty()
                    StepCard(1, NamingTexts.SERIES_FOLDER, listOf("${LibraryNames.SERIES_FOLDER}/$folder"), actions.copy)
                    if (table != null) {
                        StepCard(2, NamingTexts.SEASON_FOLDER, table.seasonFolders, actions.copy)
                        if (drive != null && table.seasonFolders.isNotEmpty()) {
                            CreateOnDrive(table.seasonFolders.map { listOf(LibraryNames.SERIES_FOLDER, folder, it) }, NamingTexts.SEASON_FOLDER_HELP, drive)
                        }
                    }
                }
            }
            item(key = "season") {
                Column(
                    Modifier.fillMaxWidth().background(DesktopColors.Surface, RoundedCornerShape(topStart = DcTokens.Radius.CARD.dp, topEnd = DcTokens.Radius.CARD.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberCircle(3)
                        Text(NamingTexts.EPISODE_FILES, style = DesktopType.rowTitle, color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f))
                        FileTypeChoice(extension, actions.setExtension)
                        if (table != null) {
                            CopyButton(NamingTexts.guideCopy(table), actions.copy, label = NamingTexts.copyAll(table.rows.count { it.readsBack }), what = "every episode name")
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        picked.orderedSections.forEach { s ->
                            ChoicePill(NamingTexts.seasonChoice(s.season, picked.episodeCount(s.season)), s == section, { actions.openSeason(s.season) })
                        }
                    }
                    val layouts = section?.let(NamingTexts::layouts).orEmpty()
                    if (section != null && layouts.size > 1) {
                        DesktopSegmented(layouts, table?.layout ?: section.layout, NamingTexts::layoutLabel, { actions.setLayout(section.season, it) })
                    }
                    if (section?.isLoading == true && table == null) NamingLoading()
                    if (section?.failed == true && table == null) {
                        DesktopBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
                        DesktopButton(NamingTexts.RETRY, onClick = { actions.retrySeason(section.season) }, kind = DcButtonKind.Secondary, small = true)
                    }
                }
            }
            itemsIndexed(table?.rows.orEmpty(), key = { _, row -> "${row.episode.seasonNumber}_${row.episode.episodeNumber}" }) { index, row ->
                val last = index == table!!.rows.lastIndex
                val corner = if (last) DcTokens.Radius.CARD.dp else 0.dp
                Column(Modifier.background(DesktopColors.Surface, RoundedCornerShape(bottomStart = corner, bottomEnd = corner))) {
                    DesktopGroupDivider(startInset = 18.dp)
                    EpisodeRow(row, showFolder = table.seasonFolders.size > 1, actions.copy)
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(row: NamingGuide.Row, showFolder: Boolean, copy: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("${row.episode.episodeNumber}", style = DesktopType.body, color = DesktopColors.TextTertiary, modifier = Modifier.width(36.dp))
        Text(row.episode.name, style = DesktopType.body, color = DesktopColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.4f))
        if (row.readsBack) {
            Text(coloredName(if (showFolder) "${row.seasonFolder}/${row.fileName}" else row.fileName), style = DesktopType.lead, modifier = Modifier.weight(0.6f))
            CopyIconButton(row.fileName, copy)
        } else {
            Text(NamingTexts.CANT_READ, style = DesktopType.supporting, color = DesktopColors.Warning, modifier = Modifier.weight(0.6f))
        }
    }
}

/** "1  Series folder" and its name with Copy (without the folder it goes in). */
@Composable
private fun StepCard(number: Int, title: String, names: List<String>, copy: (String) -> Unit) {
    SettingsCard(padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberCircle(number)
            Column(Modifier.weight(1f)) {
                Text(title, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                names.forEach { name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(coloredName(name), style = DesktopType.cardTitle, modifier = Modifier.weight(1f))
                        CopyButton(NamingTexts.nameOf(name), copy, kind = DcButtonKind.Secondary, small = true)
                    }
                }
            }
        }
    }
}

/** Creates [paths] on Drive at the press of a button; the first time Google's permission page comes before it. */
@Composable
private fun CreateOnDrive(paths: List<List<String>>, help: String, drive: DriveFolders) = key(paths) {
    val scope = rememberCoroutineScope()
    var isCreating by remember { mutableStateOf(false) }
    var createdId by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val create: () -> Unit = {
        scope.launch {
            isCreating = true
            error = null
            try {
                createdId = drive.create(paths)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = NamingTexts.createFailed(e.message)
            } finally {
                isCreating = false
            }
        }
    }
    val waiting = drive.access as? WriteAccessState.WaitingForBrowser
    SettingsCard(padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(NamingTexts.createTitle(paths.size), style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                paths.forEach { Text(coloredName(it.joinToString("/")), style = DesktopType.cardTitle) }
                Text(help, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                if (drive.mayWrite == false) Text(NamingTexts.ALLOW_HELP, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                if (createdId != null) DesktopStatusChip(NamingTexts.CREATED, kind = DcStatusKind.Success, icon = DesktopIcons.Check)
            }
            val id = createdId
            when {
                id != null -> DesktopButton(NamingTexts.OPEN_ON_DRIVE, onClick = { drive.open(id) }, icon = DesktopIcons.Folder)
                waiting != null -> DesktopButton(NamingTexts.ALLOW_WAITING, onClick = {}, loading = true)
                drive.mayWrite == false -> DesktopButton(NamingTexts.ALLOW_CREATE, onClick = { drive.requestAccess(create) }, icon = DesktopIcons.Add)
                else -> DesktopButton(NamingTexts.CREATE, onClick = create, icon = DesktopIcons.Add, loading = isCreating || drive.mayWrite == null)
            }
        }
        BrowserLink(drive.access, Modifier.padding(top = 12.dp))
        (error ?: (drive.access as? WriteAccessState.Idle)?.errorMessage)?.let { DesktopBanner(it, Modifier.padding(top = 12.dp), kind = DcBannerKind.Error) }
    }
}

@Composable
private fun FileTypeChoice(extension: String, onSelect: (String) -> Unit) {
    DesktopSegmented(NamingGuideState.EXTENSIONS, extension, { ".$it" }, onSelect)
}

@Composable
private fun FilmNames(picked: NamingPick.Film, extension: String, actions: DesktopNamingHelperActions, drive: DriveFolders?) {
    val film = picked.film
    val plan = picked.plan
    PickedHead(film, NamingSearchKind.FILMS, plan == null, plan?.let(NamingTexts::filmCheck))
    if (plan == null) {
        NamingLoading()
        return
    }
    SettingsCard(padding = 24.dp) {
        Text(NamingTexts.FILE_NAME, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
        Row(Modifier.padding(top = 4.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(coloredName(NamingTexts.filmPath(plan)), style = DesktopType.headline, modifier = Modifier.weight(1f))
            CopyButton(plan.fileName, actions.copy, large = true)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            FileTypeChoice(extension, actions.setExtension)
            Text(NamingTexts.MATCH_TYPE, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
        }
    }
    if (drive != null) {
        Spacer(Modifier.height(12.dp))
        CreateOnDrive(listOf(listOf(LibraryNames.FILMS_FOLDER, plan.fileName.substringBeforeLast('.'))), NamingTexts.FILM_FOLDER_HELP, drive)
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard(NamingTexts.WHERE, Modifier.weight(1f).fillMaxHeight()) {
            FolderTree(listOf(TreeLine(0, LibraryNames.FILMS_FOLDER), TreeLine(1, plan.fileName, isFile = true)))
        }
        SettingsCard(NamingTexts.IN_LIBRARY, Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                // What the app makes of the name: another film when the check says so.
                val shown = plan.appPicks ?: film
                NamingPoster(shown.posterPath, 52.dp)
                Column {
                    Text(shown.title, style = DesktopType.rowTitle, color = DesktopColors.TextPrimary)
                    Text(NamingTexts.kindLine(shown.year, NamingSearchKind.FILMS), style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                }
            }
        }
    }
}
