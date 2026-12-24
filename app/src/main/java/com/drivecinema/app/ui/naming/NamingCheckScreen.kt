package com.drivecinema.app.ui.naming

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.drivecinema.app.core.metadata.FolderCheck
import com.drivecinema.app.core.metadata.FolderCheck.FileResult
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.naming.NamingCheckFilter
import com.drivecinema.app.core.naming.NamingCheckRow
import com.drivecinema.app.core.naming.NamingCheckState
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcBanner
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcChoiceRow
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.DcTopBar
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.icons.AppIcons

/** What the Naming check's buttons do ([com.drivecinema.app.core.naming.NamingCheckModel]'s calls). */
class NamingCheckActions(
    val retry: () -> Unit,
    val setFilter: (NamingCheckFilter) -> Unit,
    val toggleSeason: (Int) -> Unit,
    /** The phone's "Which episode is this?": the file is that missing episode (null: not this one). */
    val pick: (fileId: String, FolderCheck.Missing?) -> Unit,
    val copy: (String) -> Unit,
    val openHelper: () -> Unit,
    val back: () -> Unit
)

/**
 * A series page's Naming check on the phone and the TV (design R.0 §3, FEAT-011): the files that need a new name first,
 * each with the reason and the name to use, then TMDB's seasons with every file and the missing episodes. All /
 * Problems / Missing filter it. Read-only, no badge (Task R.6). The TV is view-only: no copy and no episode picking;
 * every row takes the focus, the filter starts focused.
 */
@Composable
fun NamingCheckScreen(
    seriesTitle: String,
    state: NamingCheckState,
    actions: NamingCheckActions,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    /** The series' own poster, until the check has found the show. */
    posterPath: String? = null
) {
    val firstFocus = remember { FocusRequester() }
    var pickingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val ready = state as? NamingCheckState.Ready
    val poster = ready?.report?.show?.posterPath ?: posterPath
    val files = ready?.let { NamingTexts.filesOnDrive(it.report.files.size) }

    if (isTv) {
        val key = when (state) {
            is NamingCheckState.Ready -> "ready"
            is NamingCheckState.Failed -> "failed"
            NamingCheckState.LocalSeries -> "local"
            else -> null
        }
        LaunchedEffect(key) {
            if (key == null) return@LaunchedEffect
            repeat(5) {
                if (runCatching { firstFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                withFrameNanos { }
            }
        }
        Row(modifier.fillMaxSize().background(DcColors.Canvas).padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.width(180.dp).padding(top = 34.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NamingPoster(poster, 160.dp, Modifier.padding(bottom = 6.dp))
                Text(seriesTitle, style = DcTheme.type.title.copy(fontSize = 20.sp), color = DcColors.Text1, maxLines = 3, overflow = TextOverflow.Ellipsis)
                files?.let { Text(it, style = DcTheme.type.body, color = DcColors.Text2) }
            }
            DcFocusRoomScrolling {
                CheckList(state, actions, firstFocus, PaddingValues(start = DcFocusRoom, end = 48.dp, top = 30.dp, bottom = 32.dp), onPick = {}) {
                    Text(NamingTexts.CHECK_TITLE, style = DcTheme.type.headline, color = DcColors.Text1, modifier = Modifier.semantics { heading() })
                }
            }
        }
    } else {
        Column(modifier.fillMaxSize().background(DcColors.Canvas)) {
            DcTopBar(NamingTexts.CHECK_TITLE, onBack = actions.back)
            CheckList(state, actions, firstFocus, PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp), onPick = { pickingFor = it }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    NamingPoster(poster, 56.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(seriesTitle, style = DcTheme.type.title, color = DcColors.Text1)
                        val line = listOfNotNull(ready?.report?.show?.year?.toString(), files).joinToString(" · ")
                        if (line.isNotEmpty()) Text(line, style = DcTheme.type.body, color = DcColors.Text2)
                    }
                }
            }
        }
    }

    val file = pickingFor?.let { id -> ready?.report?.files?.firstOrNull { it.file.fileId == id } }
    if (!isTv && ready != null && file != null) {
        PickEpisodeDialog(
            file = file,
            missing = ready.report.missing,
            picked = ready.picks[file.file.fileId],
            onPick = { missing ->
                actions.pick(file.file.fileId, missing)
                pickingFor = null
            },
            onDismiss = { pickingFor = null }
        )
    }
}

@Composable
private fun CheckList(
    state: NamingCheckState,
    actions: NamingCheckActions,
    firstFocus: FocusRequester,
    padding: PaddingValues,
    onPick: (String) -> Unit,
    head: @Composable () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("naming_check_list"),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "head") { head() }
        when (state) {
            NamingCheckState.Loading -> item(key = "loading") { NamingLoading() }
            NamingCheckState.NoTmdb -> item(key = "noTmdb") { DcBanner(NamingTexts.NEEDS_TMDB, kind = DcBannerKind.Warning) }
            NamingCheckState.LocalSeries -> item(key = "local") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DcBanner(NamingTexts.LOCAL_SERIES, modifier = Modifier.testTag("naming_check_local"))
                    DcButton(
                        NamingTexts.HELPER_TITLE,
                        onClick = actions.openHelper,
                        kind = DcButtonKind.Secondary,
                        modifier = Modifier.focusRequester(firstFocus)
                    )
                }
            }
            is NamingCheckState.Failed -> item(key = "failed") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DcBanner(if (state.drive) NamingTexts.DRIVE_FAILED else NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
                    DcButton(
                        NamingTexts.RETRY,
                        onClick = actions.retry,
                        kind = DcButtonKind.Secondary,
                        icon = AppIcons.Refresh,
                        modifier = Modifier.focusRequester(firstFocus).testTag("naming_check_retry")
                    )
                }
            }
            is NamingCheckState.Ready -> readyItems(state, actions, firstFocus, onPick)
        }
    }
}

private fun LazyListScope.readyItems(
    ready: NamingCheckState.Ready,
    actions: NamingCheckActions,
    firstFocus: FocusRequester,
    onPick: (String) -> Unit
) {
    val report = ready.report
    item(key = "filter") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            if (report.show == null) DcBanner(NamingTexts.noShow(report.listing.seriesFolderName), kind = DcBannerKind.Warning)
            NamingChoice(
                options = NamingCheckFilter.entries,
                selected = ready.filter,
                label = { NamingTexts.filterLabel(it, ready) },
                onSelect = actions.setFilter,
                tagPrefix = "naming_filter",
                modifier = Modifier.focusRequester(firstFocus),
                height = if (DcTheme.formFactor.isTv) 40.dp else 44.dp
            )
        }
    }
    when {
        ready.filter == NamingCheckFilter.PROBLEMS && ready.problemCount == 0 -> item(key = "noProblems") { NamingNote(NamingTexts.NO_PROBLEMS) }
        ready.filter == NamingCheckFilter.MISSING && ready.missingCount == 0 -> item(key = "noMissing") { NamingNote(NamingTexts.NOTHING_MISSING) }
    }
    if (ready.filter != NamingCheckFilter.MISSING && ready.problemCount > 0) {
        item(key = "fix") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(NamingTexts.FIX_FIRST, style = DcTheme.type.title, color = DcColors.Text1, modifier = Modifier.semantics { heading() })
                Text(NamingTexts.FIX_HELP, style = DcTheme.type.body, color = DcColors.Text2)
            }
        }
        items(report.problems, key = { "problem_${it.file.fileId}" }) { ProblemRow(ready, it, actions.copy, onPick) }
        val renames = NamingTexts.renameList(ready)
        if (renames.isNotEmpty()) {
            item(key = "copyRenames") {
                if (!DcTheme.formFactor.isTv) {
                    CopyPill(renames, actions.copy, Modifier.fillMaxWidth(), label = NamingTexts.COPY_NEW_NAMES, what = "all new names", white = false)
                }
            }
        }
    }
    if (ready.filter == NamingCheckFilter.PROBLEMS) return
    for (season in ready.seasons) {
        val rows = season.rows(ready.filter)
        // Filtered: only the seasons with something to show.
        if (ready.filter == NamingCheckFilter.MISSING && rows.isEmpty()) continue
        item(key = "season_${season.season}") {
            SeasonHeader(
                title = season.title,
                supporting = NamingTexts.seasonSummary(season),
                isOpen = season.isOpen,
                onToggle = { actions.toggleSeason(season.season) },
                modifier = Modifier.testTag("naming_check_season_${season.season}")
            )
        }
        if (!season.isOpen) continue
        when {
            season.isLoading -> item(key = "loading_${season.season}") { NamingLoading() }
            season.failed -> item(key = "failed_${season.season}") { DcBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error) }
        }
        items(rows, key = { rowKey(season.season, it) }) { CheckRow(it, actions.copy, Modifier.testTag("naming_${rowKey(season.season, it)}")) }
    }
}

private fun rowKey(season: Int, row: NamingCheckRow): String = when (row) {
    is NamingCheckRow.File -> "file_${row.result.file.fileId}"
    is NamingCheckRow.Missing -> "missing_${season}_${row.missing.episode.episodeNumber}"
    is NamingCheckRow.Suggested -> "suggested_${season}_${row.row.episode.episodeNumber}"
}

/** A file to rename: why, its name now, and the name to use, or the question which episode it is (asked on the phone). */
@Composable
private fun ProblemRow(ready: NamingCheckState.Ready, result: FileResult, copy: (String) -> Unit, onPick: (String) -> Unit) {
    val isTv = DcTheme.formFactor.isTv
    val suggestion = ready.suggestionFor(result)
    val id = result.file.fileId
    val tag = Modifier.testTag("naming_problem_$id")
    val texts: @Composable ColumnScope.() -> Unit = {
        Text(NamingTexts.reason(result).orEmpty(), style = DcTheme.type.rowTitle, color = DcColors.Text1)
        Text(NamingTexts.filePath(result.file), style = DcTheme.type.body, color = DcColors.Text2)
        if (suggestion != null) {
            val (label, name) = NamingTexts.newName(suggestion, result.file)
            Text(label, style = DcTheme.type.caption, color = DcColors.Warning, modifier = Modifier.padding(top = 8.dp))
            NamingName(name, style = DcTheme.type.rowTitle.copy(fontSize = if (isTv) 20.sp else 17.sp, lineHeight = 24.sp))
        } else if (isTv && ready.canPick(result)) {
            NamingNote(NamingTexts.TV_PICK, Modifier.padding(top = 4.dp))
        }
    }
    if (isTv) {
        NamingRow(tag, container = DcColors.Surface1, leading = { StatusIcon(AppIcons.Warning, DcColors.Warning, null) }, content = texts)
        return
    }
    NamingCard(modifier = tag) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusIcon(AppIcons.Warning, DcColors.Warning, null)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = texts)
        }
        if (suggestion != null) CopyPill(suggestion.fileName, copy, Modifier.fillMaxWidth().padding(top = 14.dp), white = false)
        if (ready.canPick(result)) {
            DcPill(
                if (suggestion == null) NamingTexts.PICK_EPISODE else NamingTexts.CHANGE_PICK,
                onClick = { onPick(id) },
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp).testTag("naming_pick_$id")
            )
        }
    }
}

/** One episode: its file and how the app reads it, or the name a missing one should have. */
@Composable
private fun CheckRow(row: NamingCheckRow, copy: (String) -> Unit, modifier: Modifier) {
    val isTv = DcTheme.formFactor.isTv
    val episode: TmdbEpisode?
    val name: String?
    var copyName: String? = null
    var status = NamingTexts.MISSING_STATUS
    when (row) {
        is NamingCheckRow.File -> {
            episode = when (val result = row.result) {
                is FileResult.Matched -> result.episode
                is FileResult.Duplicate -> result.episode
                is FileResult.SeasonMismatch -> result.readAs
                is FileResult.NotRecognised -> null
            }
            name = row.result.file.name
            status = if (row.isProblem) NamingTexts.NEEDS_NAME else NamingTexts.status(row.result)
        }
        is NamingCheckRow.Missing -> {
            episode = row.missing.episode
            name = row.missing.suggestion.fileName
            copyName = name
        }
        is NamingCheckRow.Suggested -> {
            episode = row.row.episode
            name = row.row.fileName.takeIf { row.row.readsBack }
            copyName = name
        }
    }
    NamingRow(
        modifier = modifier,
        leading = {
            when {
                row.isMissing -> StatusIcon(AppIcons.CloudUpload, DcColors.Text3, null)
                row.isProblem -> StatusIcon(AppIcons.Warning, DcColors.Warning, null)
                else -> StatusIcon(AppIcons.CheckCircle, DcColors.Success, null)
            }
        },
        trailing = if (isTv || copyName == null) null else ({ CopyIcon(copyName, copy) })
    ) {
        episode?.let { Text(NamingTexts.numberedEpisode(it), style = DcTheme.type.body, color = DcColors.Text1) }
        if (name != null) NamingName(name) else NamingNote(NamingTexts.CANT_READ, warning = true)
        NamingNote(status, warning = row.isProblem)
    }
}

/** The phone's "Which episode is this?": the season's missing episodes; the pick gives the file the episode's name. */
@Composable
private fun PickEpisodeDialog(
    file: FileResult,
    missing: List<FolderCheck.Missing>,
    picked: FolderCheck.Missing?,
    onPick: (FolderCheck.Missing?) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(DcColors.Surface1, RoundedCornerShape(DcTokens.Radius.SHEET.dp))
                .padding(20.dp)
                .testTag("naming_pick_dialog"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(NamingTexts.PICK_EPISODE, style = DcTheme.type.title, color = DcColors.Text1)
            Text(file.file.name, style = DcTheme.type.caption, color = DcColors.Text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(NamingTexts.PICK_INTRO, style = DcTheme.type.caption, color = DcColors.Text2)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                missing.forEach { m ->
                    DcChoiceRow(
                        NamingTexts.episodeCode(m.episode.seasonNumber, m.episode.episodeNumber) + " · " + m.episode.name,
                        selected = m == picked,
                        onClick = { onPick(m) }
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                if (picked != null) DcButton(NamingTexts.CLEAR_PICK, onClick = { onPick(null) }, kind = DcButtonKind.Tertiary)
                DcButton("Cancel", onClick = onDismiss, kind = DcButtonKind.Secondary)
            }
        }
    }
}
