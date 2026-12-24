package com.drivecinema.desktop.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.metadata.TmdbSeason
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.local.DroppedFiles
import com.drivecinema.desktop.naming.OrganizeAction
import com.drivecinema.desktop.naming.OrganizerState
import com.drivecinema.desktop.naming.RenameBatch
import com.drivecinema.desktop.naming.StorageKind
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopConfirmDialog
import com.drivecinema.desktop.ui.design.DesktopIconTile
import java.nio.file.Path
import kotlinx.coroutines.delay

/** What the bulk organizer's controls do (`DesktopBulkOrganizer`'s calls). */
class BulkOrganizerActions(
    val open: (List<Path>) -> Unit = {},
    val addFiles: () -> Unit = {},
    val addFolder: () -> Unit = {},
    val searchShow: (String) -> Unit = {},
    val chooseShow: (TmdbMetadata) -> Unit = {},
    val retry: () -> Unit = {},
    val setSeason: (Int?) -> Unit = {},
    val pick: (fileId: String, List<TmdbEpisode>?) -> Unit = { _, _ -> },
    val setChecked: (fileId: String, Boolean) -> Unit = { _, _ -> },
    val seasons: suspend () -> List<TmdbSeason> = { emptyList() },
    val episodes: suspend (season: Int) -> Result<List<TmdbEpisode>> = { Result.success(emptyList()) },
    /** Plays a few seconds of a file and hands over its picture; null without VLC. */
    val preview: (suspend (CandidateFile, onPicture: (State<ImageBitmap?>) -> Unit) -> Unit)? = null,
    val apply: (OrganizeAction) -> Unit = {},
    val retryRemaining: () -> Unit = {},
    val undoLast: () -> Unit = {},
    val close: () -> Unit = {}
)

/** Files are chosen, or a batch runs: the preview takes the page. */
val OrganizerState.isOpen: Boolean get() = source != null || isReading || progress != null

/** Takes files and folders dropped from the file manager; [onHover] while they are held over it. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun Modifier.fileDrop(onHover: (Boolean) -> Unit, onDrop: (List<Path>) -> Unit): Modifier {
    val hover by rememberUpdatedState(onHover)
    val drop by rememberUpdatedState(onDrop)
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = hover(true)
            override fun onExited(event: DragAndDropEvent) = hover(false)
            override fun onEnded(event: DragAndDropEvent) = hover(false)
            override fun onDrop(event: DragAndDropEvent): Boolean {
                hover(false)
                val files = DroppedFiles.from(event.awtTransferable)
                if (files.isNotEmpty()) drop(files)
                return files.isNotEmpty()
            }
        }
    }
    return dragAndDropTarget({ DroppedFiles.accepts(it.awtTransferable.transferDataFlavors) }, target)
}

/** Over the whole page while files are held above it. */
@Composable
fun DropOverlay() {
    Column(
        Modifier.fillMaxSize().background(DesktopColors.Background.copy(alpha = 0.9f)).padding(24.dp)
            .dashedBorder(DcTokens.Radius.SHEET.dp, Color.White, 2.dp).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
    ) {
        DesktopIconTile(DesktopIcons.Drop, size = 88.dp, tint = DesktopColors.Background, container = Color.White)
        Text("Drop to see the new names", style = DesktopType.display, color = DesktopColors.TextPrimary)
        Text("Nothing is renamed until you confirm.", style = DesktopType.lead, color = DesktopColors.TextSecondary)
    }
}

/** The way to a whole folder's names for those who don't drop one. */
@Composable
fun OrganizerDropZone(actions: BulkOrganizerActions, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth()
            .background(DesktopColors.Surface, RoundedCornerShape(DcTokens.Radius.CARD.dp))
            .dashedBorder(DcTokens.Radius.CARD.dp, DesktopColors.TextTertiary.copy(alpha = 0.6f))
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        DesktopIconTile(DesktopIcons.Drop, size = 64.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Rename a whole folder", style = DesktopType.sectionTitle, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
            Text(
                "Drop a series folder or its episodes anywhere on this page. You see every new name first.",
                style = DesktopType.lead,
                color = DesktopColors.TextSecondary
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DesktopButton("Add files", onClick = actions.addFiles, kind = DcButtonKind.Secondary, raised = true)
            DesktopButton("Add folder", onClick = actions.addFolder, icon = DesktopIcons.Folder)
        }
    }
}

/** How long the card of a run without problems stays; its undo is then the page's [OrganizerUndo]. */
private const val DONE_MS = 10_000L

private val OrganizerState.isAboutLast get() = last != null && result?.batchId == last.id

/** The undo of the last batch at the top of the page, while no card offers it. */
@Composable
fun OrganizerUndo(state: OrganizerState, actions: BulkOrganizerActions) {
    val last = state.last?.takeIf { it.remaining == 0 && !state.isAboutLast } ?: return
    var confirmUndo by remember { mutableStateOf(false) }
    DesktopButton("Undo last rename", onClick = { confirmUndo = true }, kind = DcButtonKind.Tertiary, icon = DesktopIcons.Undo)
    if (confirmUndo) UndoDialog(last, actions) { confirmUndo = false }
}

/** What the last run did, with Undo and the files it couldn't rename; also a batch of an earlier start that isn't complete. */
@Composable
fun OrganizerLastBatch(state: OrganizerState, actions: BulkOrganizerActions, modifier: Modifier = Modifier, doneMs: Long = DONE_MS) {
    val result = state.result
    val last = state.last
    val unfinished = last?.takeIf { it.remaining > 0 && !state.isAboutLast }
    if (state.error == null && result == null && unfinished == null) return
    var confirmUndo by remember { mutableStateOf(false) }
    LaunchedEffect(result, confirmUndo) {
        if (result != null && result.errors.isEmpty() && result.stopped == null && !confirmUndo) {
            delay(doneMs)
            actions.close()
        }
    }
    // Of an undo that is not complete, only the undo goes on.
    val buttons: @Composable RowScope.(isUndo: Boolean) -> Unit = { isUndo ->
        if (last != null && last.remaining > 0 && !isUndo) {
            DesktopButton(if (last.remaining == 1) "Retry this one" else "Retry these ${last.remaining}", onClick = actions.retryRemaining, icon = DesktopIcons.Refresh)
        }
        if (last?.steps.orEmpty().any { it.done }) {
            DesktopButton("Undo", onClick = { confirmUndo = true }, kind = DcButtonKind.Secondary, icon = DesktopIcons.Undo, raised = true)
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        state.error?.let { DesktopBanner(it, kind = DcBannerKind.Warning) }
        if (result != null) {
            val problems = result.errors + listOfNotNull(result.stopped?.let { null to it })
            val look = if (problems.isNotEmpty()) Look.WARNING else if (result.isUndo) Look.UNDO else Look.DONE
            ResultCard(look, result.message, result.about, problems) { if (state.isAboutLast) buttons(result.isUndo) }
        }
        if (unfinished != null) {
            val videos = unfinished.steps.map { it.video }.distinct().size
            val about = NamingTexts.counted(videos, "file") + (if (unfinished.kind == StorageKind.DRIVE) " on Drive" else "") + ", ${unfinished.remaining} not renamed"
            ResultCard(Look.WARNING, "Last renamed: ${unfinished.title}", about) { buttons(false) }
        }
    }
    if (confirmUndo && last != null) UndoDialog(last, actions) { confirmUndo = false }
}

@Composable
private fun UndoDialog(last: RenameBatch, actions: BulkOrganizerActions, close: () -> Unit) = DesktopConfirmDialog(
    title = "Undo the last batch?",
    text = "The files of \"${last.title}\" get their old names and folders back. Uploads and new folders stay.",
    confirmLabel = "Undo",
    onConfirm = { close(); actions.undoLast() },
    onDismiss = close,
    destructive = false
)

private enum class Look { DONE, WARNING, UNDO }

/** [problems]: a file's name, or null for the whole run, and what went wrong. */
@Composable
private fun ResultCard(
    look: Look, title: String, about: String, problems: List<Pair<String?, String>> = emptyList(), buttons: @Composable RowScope.() -> Unit
) {
    SettingsCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            when (look) {
                Look.DONE -> DesktopIconTile(DesktopIcons.Check, 56.dp, DesktopColors.Success, DesktopColors.Success.copy(alpha = 0.14f))
                Look.WARNING -> DesktopIconTile(DesktopIcons.Warning, 56.dp, DesktopColors.Warning, DesktopColors.Warning.copy(alpha = 0.12f))
                Look.UNDO -> DesktopIconTile(DesktopIcons.Undo, 56.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = DesktopType.cardTitle, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
                if (about.isNotEmpty()) Text(about, style = DesktopType.body, color = DesktopColors.TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = buttons)
        }
        if (problems.isNotEmpty()) {
            Box(Modifier.padding(top = 16.dp, bottom = 10.dp).fillMaxWidth().height(1.dp).background(DesktopColors.Divider))
            problems.forEach { (name, reason) ->
                Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (name != null) Text(name, style = DesktopType.body, color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f))
                    Text(reason, style = DesktopType.body, color = DesktopColors.Warning, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
