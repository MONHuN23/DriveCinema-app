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
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.metadata.FolderCheck
import com.drivecinema.app.core.metadata.FolderCheck.FileResult
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.naming.NamingCheckFilter
import com.drivecinema.app.core.naming.NamingCheckRow
import com.drivecinema.app.core.naming.NamingCheckSeason
import com.drivecinema.app.core.naming.NamingCheckState
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.naming.OrganizerState
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopChoiceRow
import com.drivecinema.desktop.ui.design.DesktopGroup
import com.drivecinema.desktop.ui.design.DesktopGroupDivider
import com.drivecinema.desktop.ui.design.DesktopPopups
import com.drivecinema.desktop.ui.design.DesktopSectionHeader
import com.drivecinema.desktop.ui.design.DesktopStatusChip
import com.drivecinema.desktop.ui.design.desktopFocusRing

/** What the Naming check page's buttons do (`NamingCheckModel`'s calls). */
class DesktopNamingCheckActions(
    val retry: () -> Unit = {},
    val setFilter: (NamingCheckFilter) -> Unit = {},
    val toggleSeason: (Int) -> Unit = {},
    val pick: (fileId: String, FolderCheck.Missing?) -> Unit = { _, _ -> },
    val copy: (String) -> Unit = {},
    val openHelper: () -> Unit = {},
    /** Opens the bulk organizer with the check's files and the episodes picked here. */
    val fixNames: () -> Unit = {},
    val back: () -> Unit = {}
)

/**
 * A series' Naming check on the PC (Task R.3, FEAT-011): the files that need a new name first, each with the name to
 * copy, then TMDB's seasons with every file and the missing episodes. The check itself is read-only; "Fix names" opens
 * the bulk organizer's preview in its place (FEAT-025). [isLocal]: the series' folder is on this PC.
 */
@Composable
fun NamingCheckScreen(
    seriesTitle: String,
    state: NamingCheckState,
    actions: DesktopNamingCheckActions,
    posterPath: String? = null,
    isLocal: Boolean = false,
    drive: DriveFolders? = null,
    organizer: OrganizerState = OrganizerState(),
    organizerActions: BulkOrganizerActions? = null
) {
    if (organizerActions != null && organizer.isOpen) {
        Box(Modifier.fillMaxSize().background(DesktopColors.Background)) { OrganizerPreview(organizer, organizerActions, drive) }
        return
    }
    var pickingFor by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val ready = state as? NamingCheckState.Ready
    val canFix = organizerActions != null && ready?.report?.show != null && ready.report.files.isNotEmpty()
    Box(Modifier.fillMaxSize().background(DesktopColors.Background)) {
        Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 1280.dp).fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 24.dp, bottom = 48.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    DesktopButton(seriesTitle.ifEmpty { "Back" }, onClick = actions.back, kind = DcButtonKind.Tertiary, icon = DesktopIcons.ArrowBack)
                    if (organizerActions != null) OrganizerUndo(organizer, organizerActions)
                }
                Row(Modifier.padding(top = 14.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    NamingPoster(ready?.report?.show?.posterPath ?: posterPath, 84.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(NamingTexts.CHECK_TITLE, style = DesktopType.display, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
                        if (ready != null) {
                            Text(coloredName(NamingTexts.seriesFolderPath(ready.report.listing.seriesFolderName)), style = DesktopType.lead)
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NamingCheckFilter.entries.forEach { filter ->
                                    ChoicePill(NamingTexts.filterLabel(filter, ready), filter == ready.filter, { actions.setFilter(filter) })
                                }
                                // Else it is with the files to fix.
                                if (canFix && !ready.showsProblems) DesktopButton(NamingTexts.FIX_NAMES, onClick = actions.fixNames, kind = DcButtonKind.Tertiary, small = true)
                            }
                        }
                    }
                }
                if (organizerActions != null) OrganizerLastBatch(organizer, organizerActions, Modifier.padding(bottom = 16.dp))
                when (state) {
                    NamingCheckState.Loading -> NamingLoading()
                    NamingCheckState.NoTmdb -> DesktopBanner(NamingTexts.NEEDS_TMDB, kind = DcBannerKind.Warning)
                    NamingCheckState.LocalSeries -> {
                        DesktopBanner(NamingTexts.LOCAL_SERIES)
                        DesktopButton(NamingTexts.HELPER_TITLE, onClick = actions.openHelper, modifier = Modifier.padding(top = 12.dp), kind = DcButtonKind.Secondary)
                    }
                    is NamingCheckState.Failed -> {
                        DesktopBanner(if (state.drive) (if (isLocal) NamingTexts.LOCAL_FAILED else NamingTexts.DRIVE_FAILED) else NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
                        DesktopButton(NamingTexts.RETRY, onClick = actions.retry, modifier = Modifier.padding(top = 12.dp), kind = DcButtonKind.Secondary, icon = DesktopIcons.Refresh)
                    }
                    is NamingCheckState.Ready -> CheckReady(state, actions, isLocal, canFix, onPick = { pickingFor = it })
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
    val file = pickingFor?.let { id -> ready?.report?.files?.firstOrNull { it.file.fileId == id } }
    if (ready != null && file != null) {
        PickEpisodeDialog(ready, file, onPick = { actions.pick(file.file.fileId, it); pickingFor = null }, onDismiss = { pickingFor = null })
    }
}

@Composable
private fun PickEpisodeDialog(ready: NamingCheckState.Ready, file: FileResult, onPick: (FolderCheck.Missing?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DesktopColors.Surface,
        title = { Text(NamingTexts.PICK_EPISODE, color = DesktopColors.TextPrimary) },
        text = {
            DesktopPopups.Track()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(file.file.name, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                Text(NamingTexts.PICK_INTRO, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    ready.report.missing.forEach { m ->
                        DesktopChoiceRow(
                            NamingTexts.episodeCode(m.episode.seasonNumber, m.episode.episodeNumber) + " · " + m.episode.name,
                            selected = ready.picks[file.file.fileId] == m,
                            onClick = { onPick(m) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (ready.picks[file.file.fileId] != null) DesktopButton(NamingTexts.CLEAR_PICK, onClick = { onPick(null) }, kind = DcButtonKind.Tertiary)
        },
        dismissButton = { DesktopButton("Cancel", onClick = onDismiss, kind = DcButtonKind.Secondary) }
    )
}

private val NamingCheckState.Ready.showsProblems get() = filter != NamingCheckFilter.MISSING && problemCount > 0

@Composable
private fun CheckReady(ready: NamingCheckState.Ready, actions: DesktopNamingCheckActions, isLocal: Boolean, canFix: Boolean, onPick: (String) -> Unit) {
    val report = ready.report
    if (report.show == null) DesktopBanner(NamingTexts.noShow(report.listing.seriesFolderName), kind = DcBannerKind.Warning)
    when {
        ready.filter == NamingCheckFilter.PROBLEMS && ready.problemCount == 0 -> Note(NamingTexts.NO_PROBLEMS)
        ready.filter == NamingCheckFilter.MISSING && ready.missingCount == 0 -> Note(NamingTexts.NOTHING_MISSING)
    }
    if (ready.showsProblems) {
        DesktopSectionHeader(NamingTexts.FIX_FIRST, supporting = if (canFix) NamingTexts.FIX_NAMES_HELP else NamingTexts.FIX_HELP) {
            val renames = NamingTexts.renameList(ready)
            if (renames.isNotEmpty()) CopyButton(renames, actions.copy, label = NamingTexts.COPY_NEW_NAMES, what = "all new names", kind = if (canFix) DcButtonKind.Secondary else DcButtonKind.Primary)
            if (canFix) DesktopButton(NamingTexts.FIX_NAMES, onClick = actions.fixNames)
        }
        BoxWithConstraints {
            val columns = if (maxWidth >= 900.dp) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                report.problems.chunked(columns).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { ProblemCard(ready, it, actions.copy, onPick, Modifier.weight(1f).fillMaxHeight()) }
                        if (row.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    if (ready.filter == NamingCheckFilter.PROBLEMS) return
    for (season in ready.seasons) {
        val rows = season.rows(ready.filter)
        if (ready.filter == NamingCheckFilter.MISSING && rows.isEmpty()) continue
        SeasonHeader(season, isLocal, onToggle = { actions.toggleSeason(season.season) })
        if (!season.isOpen) continue
        if (season.isLoading) NamingLoading()
        if (season.failed) DesktopBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
        if (rows.isEmpty()) continue
        DesktopGroup {
            rows.forEachIndexed { index, row ->
                if (index > 0) DesktopGroupDivider(startInset = 18.dp)
                CheckRow(row, isLocal, actions.copy)
            }
        }
    }
}

/** A file to rename: why, its name now, and the name to use, or the question which episode it is. */
@Composable
private fun ProblemCard(ready: NamingCheckState.Ready, result: FileResult, copy: (String) -> Unit, onPick: (String) -> Unit, modifier: Modifier) {
    val suggestion = ready.suggestionFor(result)
    SettingsCard(modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(DesktopIcons.Warning, contentDescription = null, tint = DesktopColors.Warning, modifier = Modifier.padding(top = 1.dp).size(20.dp))
            Column {
                Text(NamingTexts.reason(result).orEmpty(), style = DesktopType.rowTitle, color = DesktopColors.TextPrimary)
                Text(NamingTexts.filePath(result.file), style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (suggestion != null) {
            val (label, name) = NamingTexts.newName(suggestion, result.file)
            Text(label, style = DesktopType.supporting, color = DesktopColors.Warning, modifier = Modifier.padding(start = 32.dp, top = 14.dp))
            Row(Modifier.padding(start = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(coloredName(name), style = DesktopType.title, modifier = Modifier.weight(1f))
                CopyButton(suggestion.fileName, copy, kind = DcButtonKind.Secondary, small = true)
            }
        }
        if (ready.canPick(result)) {
            DesktopButton(
                if (suggestion == null) NamingTexts.PICK_EPISODE else NamingTexts.CHANGE_PICK,
                onClick = { onPick(result.file.fileId) },
                modifier = Modifier.padding(start = 32.dp, top = 14.dp),
                kind = DcButtonKind.Secondary,
                small = true
            )
        }
    }
}

@Composable
private fun SeasonHeader(season: NamingCheckSeason, isLocal: Boolean, onToggle: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 8.dp)
            .desktopFocusRing(focused, DcTokens.Radius.CONTROL.dp)
            .background(if (hovered) DesktopColors.Surface else Color.Transparent, RoundedCornerShape(DcTokens.Radius.CONTROL.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onToggle)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(season.title, style = DesktopType.title, color = DesktopColors.TextPrimary)
        Text(NamingTexts.seasonSummary(season, isLocal), style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.weight(1f))
        Icon(
            if (season.isOpen) DesktopIcons.ExpandMore else DesktopIcons.ChevronRight,
            contentDescription = if (season.isOpen) "Close" else "Open",
            tint = DesktopColors.TextSecondary,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** One episode: its file and how the app reads it, or the name a missing one should have. */
@Composable
private fun CheckRow(row: NamingCheckRow, isLocal: Boolean, copy: (String) -> Unit) {
    val episode: TmdbEpisode?
    val name: String
    var copyName: String? = null
    var chip = (if (isLocal) NamingTexts.LOCAL_MISSING_STATUS else NamingTexts.MISSING_STATUS) to DcStatusKind.Neutral
    when (row) {
        is NamingCheckRow.File -> {
            val result = row.result
            episode = when (result) {
                is FileResult.Matched -> result.episode
                is FileResult.Duplicate -> result.episode
                is FileResult.SeasonMismatch -> result.readAs
                is FileResult.NotRecognised -> null
            }
            name = result.file.name
            chip = if (result is FileResult.Matched) NamingTexts.status(result) to DcStatusKind.Success else NamingTexts.NEEDS_NAME to DcStatusKind.Warning
        }
        is NamingCheckRow.Missing -> {
            episode = row.missing.episode
            name = row.missing.suggestion.fileName
            copyName = name
        }
        is NamingCheckRow.Suggested -> {
            episode = row.row.episode
            name = if (row.row.readsBack) row.row.fileName else NamingTexts.CANT_READ
            copyName = name.takeIf { row.row.readsBack }
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(episode?.let { "E" + "${it.episodeNumber}".padStart(2, '0') }.orEmpty(), style = DesktopType.body, color = DesktopColors.TextTertiary, modifier = Modifier.width(48.dp))
        Text(episode?.name.orEmpty(), style = DesktopType.body, color = DesktopColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.35f))
        Text(coloredName(name), style = DesktopType.lead, modifier = Modifier.weight(0.65f))
        Row(Modifier.widthIn(min = 210.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
            DesktopStatusChip(chip.first, kind = chip.second, icon = if (chip.second == DcStatusKind.Success) DesktopIcons.Check else null)
            copyName?.let { CopyButton(it, copy, kind = DcButtonKind.Secondary, small = true) }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = DesktopType.lead, color = DesktopColors.TextSecondary, modifier = Modifier.padding(vertical = 12.dp))
}
