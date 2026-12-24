package com.drivecinema.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.IdentificationDecision
import com.drivecinema.app.core.metadata.MatchEvidence
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbSeason
import com.drivecinema.app.core.naming.BulkRenameState
import com.drivecinema.app.core.naming.FilePlace
import com.drivecinema.app.core.naming.NamingSearchKind
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.auth.WriteAccessState
import com.drivecinema.desktop.naming.OrganizeAction
import com.drivecinema.desktop.naming.OrganizerState
import com.drivecinema.desktop.naming.SeriesPlace
import com.drivecinema.desktop.naming.StorageKind
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopChoiceRow
import com.drivecinema.desktop.ui.design.DesktopConfirmDialog
import com.drivecinema.desktop.ui.design.DesktopPopups
import com.drivecinema.desktop.ui.design.DesktopSearchField
import com.drivecinema.desktop.ui.design.desktopFocusRing

/** How long a file plays before it is decided. */
const val FILE_PREVIEW_MS = 5_000L

/** More missing episodes than this are chosen from the list, not from the question's own answers. */
private const val MAX_GUESSES = 4

/** The one file that plays now, in its card or in the episode picker. */
private class FilePlayer {
    var playing by mutableStateOf<CandidateFile?>(null)
    var video by mutableStateOf<State<ImageBitmap?>?>(null)

    fun toggle(file: CandidateFile) { playing = if (playing?.id == file.id) null else file }
}

/**
 * The preview (FEAT-025), a whole page: first a question for every file the app isn't sure of, then the recognised ones
 * by season, and below them, always in sight, what happens to them.
 */
@Composable
fun OrganizerPreview(state: OrganizerState, actions: BulkOrganizerActions, drive: DriveFolders?) {
    val player = remember { FilePlayer() }
    LaunchedEffect(player.playing) {
        val file = player.playing ?: return@LaunchedEffect
        try {
            actions.preview?.invoke(file) { player.video = it }
        } finally {
            player.video = null
            if (player.playing == file) player.playing = null
        }
    }
    if (state.progress != null) {
        Progress(state, state.progress)
        return
    }
    var pickingFor by remember { mutableStateOf<String?>(null) }
    var givenSeason by remember(state.source?.rootId, state.show?.tmdbId) { mutableStateOf<Int?>(null) }
    val ready = (state.files as? BulkRenameState.Ready)?.takeIf { state.plan != null && state.place != null && state.showResults == null }
    val seasons by produceState(emptyList<TmdbSeason>(), state.show?.tmdbId, ready == null) {
        if (ready != null) value = actions.seasons().sortedBy { if (it.seasonNumber == 0) Int.MAX_VALUE else it.seasonNumber }
    }
    val list = rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val side = maxOf(40.dp, (maxWidth - 1200.dp) / 2)
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = side, end = side, top = 24.dp, bottom = 32.dp)) {
                item(key = "head") { Head(state, actions) }
                when {
                    state.isReading -> item(key = "reading") { NamingLoading() }
                    state.show == null || state.showResults != null -> Unit
                    state.files is BulkRenameState.Failed -> item(key = "failed") {
                        Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            DesktopBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
                            DesktopButton(NamingTexts.RETRY, onClick = actions.retry, kind = DcButtonKind.Secondary, icon = DesktopIcons.Refresh)
                        }
                    }
                    ready == null -> item(key = "loading") { NamingLoading() }
                    else -> {
                        // An answered question stays where it is; a recognised file whose episode is changed stays in its season.
                        val (questions, known) = ready.identification.decisions.partition { !it.autoChecked || it.isPicked && it.file.id in state.asked }
                        if (questions.isNotEmpty() || state.looking != null || state.notice != null || givenSeason != null) {
                            item(key = "decide") {
                                DecideHeader(state, ready, questions, seasons, givenSeason, onSeason = { givenSeason = it; actions.setSeason(it) })
                            }
                        }
                        items(questions, key = { "decide:${it.file.id}" }) { QuestionCard(it, state, ready, actions, player, onOther = { pickingFor = it.file.id }) }
                        if (known.isNotEmpty()) recognised(known, state, ready, actions, onChange = { pickingFor = it })
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(list), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
        if (ready != null) ApplyBar(state, ready, actions, drive, onAsk = { player.playing = null })
    }
    val picking = ready?.identification?.decisions?.firstOrNull { it.file.id == pickingFor }
    if (picking != null) {
        val close = { pickingFor = null; player.playing = null }
        EpisodePicker(picking, ready, state, seasons, actions, player, onPick = { actions.pick(picking.file.id, it); close() }, onDismiss = close)
    }
}

private val IdentificationDecision.isPicked get() = MatchEvidence.USER_PICKED in evidence

// ---- The show, and what runs ----

@Composable
private fun Head(state: OrganizerState, actions: BulkOrganizerActions) {
    var isSearching by remember(state.show) { mutableStateOf(state.show == null) }
    var query by remember { mutableStateOf("") }
    val source = state.source
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DesktopButton("Choose other files", onClick = actions.close, kind = DcButtonKind.Tertiary, icon = DesktopIcons.ArrowBack)
        if (source == null) return@Column
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            NamingPoster(state.show?.posterPath, 72.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    state.show?.let(NamingTexts::showName) ?: "Which series is this?",
                    style = DesktopType.display, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() }
                )
                val where = if (source.kind == StorageKind.DRIVE) "${source.rootName} on Drive" else source.rootId
                Text(NamingTexts.counted(source.files.size, "video") + " in $where", style = DesktopType.lead, color = DesktopColors.TextSecondary)
            }
            if (!isSearching) DesktopButton("Not this series?", onClick = { isSearching = true }, kind = DcButtonKind.Secondary, icon = DesktopIcons.Search)
        }
        if (isSearching && !state.isBusy) {
            DesktopSearchField(query, { query = it }, NamingTexts.SEARCH_HINT, Modifier.fillMaxWidth(), onEnter = { actions.searchShow(query) })
            state.showResults?.let { results ->
                if (results.isEmpty()) Text(NamingTexts.noResults(query.trim()), style = DesktopType.body, color = DesktopColors.TextSecondary)
                results.forEach { show ->
                    DesktopChoiceRow(show.title, selected = show.tmdbId == state.show?.tmdbId, onClick = { actions.chooseShow(show) }, supporting = NamingTexts.kindLine(show.year, NamingSearchKind.SERIES))
                }
            }
        }
        state.error?.let { DesktopBanner(it, kind = DcBannerKind.Warning) }
        state.warnings.forEach { DesktopBanner(it, kind = DcBannerKind.Warning) }
    }
}

@Composable
private fun Progress(state: OrganizerState, progress: Pair<Int, Int>) {
    val (done, total) = progress
    Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            val doing = if (state.isUndoing) "Undoing" else "Renaming"
            Text(if (total == 0) "Working…" else "$doing $done of $total", style = DesktopType.display, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
            Text((state.show?.let(NamingTexts::showName) ?: state.last?.title).orEmpty(), style = DesktopType.lead, color = DesktopColors.TextSecondary)
            LinearProgressIndicator(
                { if (total == 0) 0f else done.toFloat() / total }, Modifier.padding(top = 20.dp).fillMaxWidth().height(8.dp),
                color = DesktopColors.Accent, trackColor = DesktopColors.SurfaceRaised, gapSize = 0.dp, drawStopIndicator = {}
            )
        }
    }
}

// ---- The files to decide ----

@Composable
private fun DecideHeader(
    state: OrganizerState, ready: BulkRenameState.Ready, questions: List<IdentificationDecision>, seasons: List<TmdbSeason>, season: Int?, onSeason: (Int?) -> Unit
) {
    val left = ready.needDecision
    Column(Modifier.padding(top = 28.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f)) {
                Text(if (left > 0) "$left to decide" else "All decided", style = DesktopType.sectionTitle, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
                if (left > 0) Text("Watch a few seconds if the name doesn't help.", style = DesktopType.body, color = DesktopColors.TextSecondary)
            }
            val needsSeason = season != null || questions.any { !it.isPicked && (it.episodes.isEmpty() || MatchEvidence.AMBIGUOUS_SEASON in it.evidence) }
            if (needsSeason && seasons.isNotEmpty()) {
                Row(Modifier.weight(1.4f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                    Text("Files without a season are from", style = DesktopType.body, color = DesktopColors.TextSecondary)
                    SeasonPills(seasons, season, Modifier.weight(1f, fill = false), onPick = { onSeason(it.takeIf { it != season }) })
                }
            }
        }
        state.looking?.let { (done, total) ->
            // The answers can be given meanwhile.
            Text("Looking into the unclear files: $done of $total", style = DesktopType.supporting, color = DesktopColors.TextSecondary)
            LinearProgressIndicator({ done.toFloat() / total }, Modifier.fillMaxWidth(), color = DesktopColors.Accent, trackColor = DesktopColors.SurfaceRaised)
        }
        state.notice?.let { DesktopBanner(it, kind = DcBannerKind.Warning) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeasonPills(seasons: List<TmdbSeason>, chosen: Int?, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    FlowRow(modifier.background(DesktopColors.SurfaceRaised, RoundedCornerShape(24.dp)).padding(4.dp).selectableGroup()) {
        seasons.forEach { ChoicePill(NamingTexts.seasonName(it.seasonNumber), it.seasonNumber == chosen, { onPick(it.seasonNumber) }, container = Color.Transparent) }
    }
}

/** What a file may be, the best guess first: what the identifier found, else the few episodes no recognised file is. */
private fun answersOf(asked: IdentificationDecision, picked: List<TmdbEpisode>?, ready: BulkRenameState.Ready): List<List<TmdbEpisode>> {
    val found = listOf(asked.episodes).filter { it.isNotEmpty() } + asked.alternatives.map { listOf(it) }
    if (found.isNotEmpty() || MatchEvidence.AMBIGUOUS_SEASON in asked.evidence) return found
    // A picked one isn't missing any more, but stays in its place.
    val open = ready.identification.missing + picked.orEmpty()
    return open.distinctBy { it.key }.takeIf { it.size <= MAX_GUESSES }.orEmpty().sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber })).map { listOf(it) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionCard(
    decision: IdentificationDecision, state: OrganizerState, ready: BulkRenameState.Ready, actions: BulkOrganizerActions, player: FilePlayer, onOther: () -> Unit
) {
    val file = decision.file
    val place = state.place ?: return
    val asked = state.asked[file.id] ?: decision
    val picked = decision.episodes.takeIf { decision.isPicked }
    val found = answersOf(asked, picked, ready)
    val answers = if (picked == null || found.any { it.isSame(picked) }) found else found.plusElement(picked)
    SettingsCard(modifier = Modifier.padding(bottom = 12.dp), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            if (actions.preview != null) PreviewTile(file, player, Modifier.weight(0.4f, fill = false).widthIn(max = 320.dp))
            Column(Modifier.weight(1f)) {
                Text(NamingTexts.episodeQuestion(asked), style = DesktopType.title, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
                Text(oldName(place, file), style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 2.dp))
                FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    answers.forEach { answer ->
                        val isOn = picked != null && answer.isSame(picked)
                        ChoicePill(
                            "${codesOf(answer)} · ${answer.joinToString(" / ") { it.name }}", isOn, { actions.pick(file.id, answer.takeIf { !isOn }) },
                            height = 44.dp, container = DesktopColors.SurfaceSelected, icon = DesktopIcons.Check.takeIf { isOn },
                            note = "best guess".takeIf { answer.isSame(asked.episodes) }
                        )
                    }
                    DesktopButton("Another episode…", onClick = onOther, Modifier.heightIn(min = 44.dp), kind = DcButtonKind.Tertiary, outlined = true, description = "Pick the episode of ${file.name}")
                }
                Row(
                    Modifier.padding(top = 8.dp).heightIn(min = DcTokens.DESKTOP.smallButtonHeight.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val target = decision.target
                    when {
                        picked == null || target == null -> Text("Keeps its old name until you answer.", style = DesktopType.body, color = DesktopColors.TextSecondary)
                        !ready.canCheck(decision) -> Text(NamingTexts.CANT_READ, style = DesktopType.body, color = DesktopColors.Warning)
                        else -> {
                            val isOn = file.id in ready.checked
                            Icon(DesktopIcons.ArrowForward, contentDescription = null, tint = if (isOn) DesktopColors.Success else DesktopColors.TextTertiary, modifier = Modifier.size(18.dp))
                            Text(
                                coloredName(place.pathOf(FilePlace(place.targetFolder(target.seasonFolder), target.fileName)).removePrefix("${place.rootName}/")),
                                style = DesktopType.lead, modifier = Modifier.weight(1f, fill = false)
                            )
                            // Another file is the same episode: only on a second word.
                            if (!isOn) DesktopButton("Rename it anyway", onClick = { actions.setChecked(file.id, true) }, kind = DcButtonKind.Secondary, small = true)
                            DesktopButton("Leave it as it is", onClick = { actions.pick(file.id, null) }, kind = DcButtonKind.Tertiary, small = true)
                        }
                    }
                }
                TakenName(state, file.id)
            }
        }
    }
}

/** The plan leaves a file out whose new name is another file's. */
@Composable
private fun TakenName(state: OrganizerState, fileId: String) {
    val taken = state.plan?.collisions?.get(fileId) ?: return
    Text("There is another \"${taken.name}\", so this file keeps its name.", style = DesktopType.supporting, color = DesktopColors.Warning)
}

private fun List<TmdbEpisode>.isSame(other: List<TmdbEpisode>) = map { it.key } == other.map { it.key }

private fun codesOf(episodes: List<TmdbEpisode>) = episodes.joinToString(", ") { NamingTexts.episodeCode(it.seasonNumber, it.episodeNumber) }

private fun titleOf(episode: TmdbEpisode, ready: BulkRenameState.Ready) =
    listOfNotNull(episode.name, ready.identification.hungarianTitles[episode.key]?.takeIf { it != episode.name }).joinToString(" · ")

/** "Season 02/x.mkv": without the series folder it is in. */
private fun oldName(place: SeriesPlace, file: CandidateFile) = place.pathOf(FilePlace(file.folder, file.name)).removePrefix("${place.rootName}/")

/** A few seconds of the file, played in its place. */
@Composable
private fun PreviewTile(file: CandidateFile, player: FilePlayer, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val isPlaying = player.playing?.id == file.id
    val video = player.video.takeIf { isPlaying }
    val played = remember { Animatable(0f) }
    LaunchedEffect(video) {
        played.snapTo(0f)
        if (video != null) played.animateTo(1f, tween(FILE_PREVIEW_MS.toInt(), easing = LinearEasing))
    }
    val shape = RoundedCornerShape(DcTokens.Radius.CONTROL.dp)
    Box(
        modifier.aspectRatio(16f / 9f)
            .desktopFocusRing(focused, DcTokens.Radius.CONTROL.dp)
            .clip(shape)
            .background(DesktopColors.Background)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button) { player.toggle(file) }
            .semantics { contentDescription = if (isPlaying) "Stop the preview of ${file.name}" else "Play 5 seconds of ${file.name}" }
    ) {
        if (isPlaying) {
            if (video != null) PreviewPicture(video)
            else CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = DesktopColors.TextSecondary, strokeWidth = 2.dp)
            Row(
                Modifier.align(Alignment.TopEnd).padding(10.dp).background(DesktopColors.Background.copy(alpha = 0.8f), CircleShape).padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(DesktopIcons.Stop, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(18.dp))
                Text("Stop", style = DesktopType.supporting, fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary)
            }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).drawBehind {
                drawRect(Color.White.copy(alpha = 0.3f))
                drawRect(DesktopColors.Accent, size = Size(size.width * played.value, size.height))
            })
        } else {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(48.dp).background(if (hovered) DesktopColors.Outline else DesktopColors.SurfaceSelected, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(DesktopIcons.PlayArrow, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(28.dp))
                }
                Text("Preview 5 seconds", style = DesktopType.label, color = DesktopColors.TextPrimary)
            }
            file.durationSeconds?.let {
                Text("${(it + 30) / 60} min", style = DesktopType.caption, color = DesktopColors.TextSecondary, modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 10.dp, vertical = 8.dp))
            }
        }
    }
}

// ---- The recognised files ----

private fun LazyListScope.recognised(
    known: List<IdentificationDecision>, state: OrganizerState, ready: BulkRenameState.Ready, actions: BulkOrganizerActions, onChange: (String) -> Unit
) {
    val place = state.place ?: return
    item(key = "recognised") {
        Column(Modifier.padding(top = 28.dp)) {
            Text("${known.size} recognised", style = DesktopType.sectionTitle, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
            Text("Untick a file to leave it as it is.", style = DesktopType.body, color = DesktopColors.TextSecondary)
        }
    }
    val order = compareBy<IdentificationDecision>({ it.episodes.first().seasonNumber }, { it.episodes.first().episodeNumber })
    known.sortedWith(order).groupBy { place.targetFolder(it.target?.seasonFolder) }.forEach { (folder, rows) ->
        item(key = "folder:$folder") {
            Row(Modifier.padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(DesktopIcons.Folder, contentDescription = null, tint = FolderYellow, modifier = Modifier.size(20.dp))
                val path = place.pathOf(FilePlace(folder, "")).removeSuffix("/")
                // A series folder that is made for the files is worth seeing.
                Text(if (place.rootId == state.source?.rootId) path.removePrefix("${place.rootName}/") else path, style = DesktopType.rowTitle, fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
                Text(NamingTexts.counted(rows.size, "file"), style = DesktopType.lead, color = DesktopColors.TextSecondary)
            }
        }
        itemsIndexed(rows, key = { _, row -> row.file.id }) { index, row ->
            KnownRow(row, place, state, ready, actions, isFirst = index == 0, isLast = index == rows.lastIndex, onChange = { onChange(row.file.id) })
        }
    }
}

@Composable
private fun KnownRow(
    decision: IdentificationDecision, place: SeriesPlace, state: OrganizerState, ready: BulkRenameState.Ready, actions: BulkOrganizerActions,
    isFirst: Boolean, isLast: Boolean, onChange: () -> Unit
) {
    val file = decision.file
    val target = decision.target ?: return
    val isRight = FilePlace(file.folder, file.name) == FilePlace(place.targetFolder(target.seasonFolder), target.fileName)
    val top = if (isFirst) DcTokens.Radius.CARD.dp else 0.dp
    val bottom = if (isLast) DcTokens.Radius.CARD.dp else 0.dp
    Column(Modifier.background(DesktopColors.Surface, RoundedCornerShape(top, top, bottom, bottom))) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Checkbox(
                checked = file.id in ready.checked,
                onCheckedChange = { actions.setChecked(file.id, it) },
                enabled = ready.canCheck(decision),
                colors = CheckboxDefaults.colors(checkedColor = Color.White, uncheckedColor = DesktopColors.TextTertiary, checkmarkColor = DesktopColors.Background),
                modifier = Modifier.size(40.dp).semantics { contentDescription = "Apply to ${file.name}" }
            )
            Column(Modifier.weight(0.18f)) {
                Text(codesOf(decision.episodes), style = DesktopType.body, fontWeight = FontWeight.Medium, color = DesktopColors.TextPrimary)
                Text(decision.episodes.joinToString(" / ") { titleOf(it, ready) }, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
            }
            Text(oldName(place, file), style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.weight(0.31f))
            Row(Modifier.weight(0.34f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(DesktopIcons.ArrowForward, contentDescription = null, tint = DesktopColors.TextTertiary, modifier = Modifier.size(18.dp))
                Column {
                    Text(coloredName(target.fileName), style = DesktopType.lead)
                    val subtitles = state.plan?.ops?.firstOrNull { it.fileId == file.id }?.companions.orEmpty().size
                    if (subtitles > 0) Text(if (subtitles == 1) "and its subtitle" else "and its $subtitles subtitles", style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                    TakenName(state, file.id)
                }
            }
            Text(
                if (isRight) "Already right" else reasonOf(decision),
                style = DesktopType.supporting, color = if (isRight) DesktopColors.Success else DesktopColors.TextSecondary, modifier = Modifier.weight(0.17f)
            )
            DesktopButton("Change", onClick = onChange, kind = DcButtonKind.Tertiary, small = true, description = "Pick the episode of ${file.name}")
        }
        if (!isLast) Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopColors.Divider))
    }
}

/** The one reason that says the most. */
private fun reasonOf(decision: IdentificationDecision): String = REASONS.firstOrNull { it.first in decision.evidence }?.second.orEmpty()

private val REASONS = listOf(
    MatchEvidence.USER_PICKED to "Your choice",
    MatchEvidence.PARSED_SEASON_EPISODE to "Number in the name",
    MatchEvidence.EXACT_TITLE_EN to "English title",
    MatchEvidence.EXACT_TITLE_HU to "Hungarian title",
    MatchEvidence.EXACT_TITLE_ORIG to "Original title",
    MatchEvidence.AIR_DATE_MATCH to "Air date",
    MatchEvidence.RUNNING_NUMBER_MAPPED to "Running number",
    MatchEvidence.CONTAINER_TAG to "Said in the file",
    MatchEvidence.FOLDER_CONSENSUS to "Numbered like the others",
    MatchEvidence.FOLDER_SEASON to "Season known"
)

// ---- What happens to them ----

private fun label(action: OrganizeAction) = when (action) {
    OrganizeAction.RENAME -> "Rename here"
    OrganizeAction.UPLOAD -> "Upload to Drive"
    OrganizeAction.RENAME_AND_UPLOAD -> "Rename and upload"
}

/** What happens to the ticked files, and the only button that does it, after one more question ([onAsk]: it is shown). */
@Composable
private fun ApplyBar(state: OrganizerState, ready: BulkRenameState.Ready, actions: BulkOrganizerActions, drive: DriveFolders?, onAsk: () -> Unit) {
    val isLocal = state.source?.kind == StorageKind.LOCAL
    var action by remember { mutableStateOf(OrganizeAction.RENAME) }
    var confirming by remember { mutableStateOf(false) }
    val plan = state.plan ?: return
    val count = if (action.uploads) ready.checked.size else plan.ops.size
    val subtitles = plan.ops.sumOf { it.companions.size }
    val needsDrive = !isLocal || action.uploads
    // A file that plays can't be renamed on Windows.
    LaunchedEffect(confirming) { if (confirming) onAsk() }
    val verb = when (action) {
        OrganizeAction.RENAME -> "Rename"
        OrganizeAction.UPLOAD -> "Upload"
        OrganizeAction.RENAME_AND_UPLOAD -> "Rename and upload"
    }
    val doIt = "$verb ${NamingTexts.counted(count, "file")}"
    val undecided = when (val left = ready.needDecision) {
        0 -> null
        1 -> "1 file is undecided and will keep its old name."
        else -> "$left files are undecided and will keep their old names."
    }
    Column(Modifier.fillMaxWidth().background(DesktopColors.SurfaceRaised), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopColors.Outline))
        Row(
            Modifier.widthIn(max = 1280.dp).fillMaxWidth().padding(horizontal = 40.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            if (isLocal) DesktopSegmented(OrganizeAction.entries, action, ::label, { action = it }, height = 48.dp, container = DesktopColors.Background)
            Column(Modifier.weight(1f)) {
                val about = when {
                    action == OrganizeAction.UPLOAD -> "The files here keep their names. Copies go to ${state.uploadFolder}, without subtitles."
                    action.uploads -> "The files are renamed here, then uploaded to ${state.uploadFolder}, without subtitles."
                    plan.ops.isEmpty() -> "The ticked files already have the right names."
                    else -> (if (subtitles > 0) "${NamingTexts.counted(subtitles, "subtitle")} renamed along with the videos. " else "") + "You can undo it."
                }
                Text(about, style = DesktopType.body, color = DesktopColors.TextPrimary)
                if (undecided != null) Text(undecided, style = DesktopType.supporting, color = DesktopColors.Warning)
                if (needsDrive && drive == null) Text("Open your Drive library first.", style = DesktopType.supporting, color = DesktopColors.Warning)
                if (needsDrive && drive?.mayWrite == false) Text(NamingTexts.ALLOW_HELP, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                if (needsDrive) (drive?.access as? WriteAccessState.Idle)?.errorMessage?.let { Text(it, style = DesktopType.supporting, color = DesktopColors.Danger) }
            }
            when {
                needsDrive && drive?.access is WriteAccessState.WaitingForBrowser -> DesktopButton(NamingTexts.ALLOW_WAITING, onClick = {}, loading = true, large = true)
                needsDrive && drive?.mayWrite == false ->
                    DesktopButton("Allow changes on Drive", onClick = { drive.requestAccess { confirming = true } }, enabled = count > 0, large = true)
                else -> DesktopButton(doIt, onClick = { confirming = true }, enabled = count > 0 && (!needsDrive || drive?.mayWrite == true), large = true)
            }
        }
    }
    if (confirming) DesktopConfirmDialog(
        title = "$doIt?",
        text = when {
            !isLocal -> "They get their new names and folders on Drive, for everyone who can see them. You can undo it afterwards."
            action == OrganizeAction.UPLOAD -> "The videos are uploaded to ${state.uploadFolder} under the new names."
            action == OrganizeAction.RENAME -> "They get their new names and folders on this PC" +
                (if (subtitles > 0) ", with ${NamingTexts.counted(subtitles, "subtitle")}" else "") + ". You can undo it afterwards."
            else -> "They get their new names on this PC, then the videos are uploaded to ${state.uploadFolder}."
        },
        confirmLabel = doIt,
        onConfirm = { confirming = false; actions.apply(action) },
        onDismiss = { confirming = false },
        destructive = false,
        note = undecided
    )
}

// ---- Any episode of the show ----

@Composable
private fun EpisodePicker(
    decision: IdentificationDecision, ready: BulkRenameState.Ready, state: OrganizerState, seasons: List<TmdbSeason>,
    actions: BulkOrganizerActions, player: FilePlayer, onPick: (List<TmdbEpisode>?) -> Unit, onDismiss: () -> Unit
) {
    val file = decision.file
    val likely = decision.episodes + state.asked[file.id]?.alternatives.orEmpty() + ready.identification.missing
    var chosen by remember { mutableStateOf(likely.firstOrNull()?.seasonNumber) }
    val season = chosen ?: seasons.firstOrNull()?.seasonNumber
    val episodes by produceState<Result<List<TmdbEpisode>>?>(null, season) {
        value = null
        if (season != null) value = actions.episodes(season)
    }
    val taken = remember(ready) { ready.identification.decisions.filter { it.file.id != file.id && it.file.id in ready.checked }.flatMap { it.episodes }.map { it.key }.toSet() }
    LaunchedEffect(Unit) { player.playing = null }
    Dialog(onDismissRequest = onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        DesktopPopups.Track()
        Column(Modifier.padding(16.dp).widthIn(max = 840.dp).fillMaxWidth().background(DesktopColors.Surface, RoundedCornerShape(DcTokens.Radius.SHEET.dp)).padding(24.dp)) {
            Text(NamingTexts.PICK_EPISODE, style = DesktopType.cardTitle, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
            Text(file.name, style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
            Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (actions.preview != null) PreviewTile(file, player, Modifier.weight(0.7f, fill = false).widthIn(max = 320.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SeasonPills(seasons, season, onPick = { chosen = it })
                    val shown = episodes
                    when {
                        shown == null -> NamingLoading()
                        shown.isFailure -> DesktopBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
                        else -> Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                            shown.getOrThrow().forEach { episode ->
                                EpisodeRow(
                                    episode, titleOf(episode, ready), if (episode.key in taken) "has a file" else "missing",
                                    isSelected = decision.isPicked && decision.episodes.any { it.key == episode.key }, onClick = { onPick(listOf(episode)) }
                                )
                            }
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 24.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                if (decision.isPicked) DesktopButton(NamingTexts.CLEAR_PICK, onClick = { onPick(null) }, kind = DcButtonKind.Tertiary)
                DesktopButton("Cancel", onClick = onDismiss, kind = DcButtonKind.Secondary)
            }
        }
    }
}

@Composable
private fun EpisodeRow(episode: TmdbEpisode, title: String, note: String, isSelected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth()
            .desktopFocusRing(focused, DcTokens.Radius.CONTROL.dp)
            .background(if (isSelected) DesktopColors.SurfaceSelected else if (hovered) DesktopColors.SurfaceRaised else Color.Transparent, RoundedCornerShape(DcTokens.Radius.CONTROL.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(codesOf(listOf(episode)), style = DesktopType.rowTitle, fontWeight = FontWeight.SemiBold, color = NameKeyBlue, modifier = Modifier.width(60.dp))
        Text(title, style = DesktopType.rowTitle, color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(note, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
    }
}
