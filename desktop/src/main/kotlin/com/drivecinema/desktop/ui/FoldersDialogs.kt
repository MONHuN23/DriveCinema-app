package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.core.local.DuplicateReview
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.desktop.auth.WriteAccessState
import com.drivecinema.desktop.host.FirewallState
import com.drivecinema.desktop.host.HostStatus
import com.drivecinema.desktop.importer.AnsweredQuestion
import com.drivecinema.desktop.importer.ReviewItem
import com.drivecinema.desktop.local.LocalFolderStatus
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopGroup
import com.drivecinema.desktop.ui.design.DesktopGroupDivider
import com.drivecinema.desktop.ui.design.DesktopIconTile
import com.drivecinema.desktop.ui.design.DesktopPopups
import com.drivecinema.desktop.ui.design.DesktopSectionHeader
import com.drivecinema.desktop.ui.design.desktopFocusRing
import com.drivecinema.desktop.ui.design.desktopStatusColors
import kotlinx.coroutines.delay

// FEAT-030: what opens over the Folders page, and the possible duplicates at its end.

/** What to do about the Windows firewall, in one line. */
internal fun firewallTip(state: FirewallState): String = when (state) {
    FirewallState.OPEN -> "Windows may ask about the firewall. Allow *Private networks* only."
    FirewallState.PUBLIC_NETWORK -> "Windows blocks devices on this *Public* network. Set it to *Private*."
    FirewallState.APP_BLOCKED -> "The Windows firewall blocks DriveCinema. Allow it on *Private networks*."
}

/** Darkens the window; a click beside [content] or Esc closes it. */
@Composable
private fun Veil(maxWidth: Dp, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, scrimColor = Color(0xD9050608))) {
        DesktopPopups.Track()
        Box(Modifier.fillMaxSize().pointerInput(onDismiss) { awaitPointerEventScope { while (true) if (awaitPointerEvent().let { e -> e.type == PointerEventType.Release && e.changes.none { it.isConsumed } }) onDismiss() } }
            .padding(start = 20.dp, end = 20.dp, top = 84.dp, bottom = 40.dp), Alignment.TopCenter) {
            Box(
                Modifier.widthIn(max = maxWidth).fillMaxWidth().shadow(30.dp, RoundedCornerShape(20.dp))
                    // A click on the panel itself isn't one beside it.
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
                    .verticalScroll(rememberScrollState())
            ) { content() }
        }
    }
}

@Composable
private fun Panel(title: String, maxWidth: Dp = 520.dp, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Veil(maxWidth, onDismiss) {
    Column(Modifier.fillMaxWidth().background(DesktopColors.SurfaceRaised, RoundedCornerShape(20.dp)).padding(30.dp)) {
        Text(title, style = DesktopType.sectionTitle, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
        content()
    }
}

/** The questions, one at a time; it closes by itself a moment after the last answer. */
@Composable
internal fun AnswerDialog(items: List<ReviewItem>, last: AnsweredQuestion?, actions: ReviewActions, onClose: () -> Unit) {
    val isDone = items.all { it.answered != null }
    LaunchedEffect(isDone) {
        if (!isDone) return@LaunchedEffect
        delay(3500)
        onClose()
    }
    Veil(820.dp, onClose) { ImportReviewCard(items, last, actions) }
}

/** IMP-010: the window is closing while [uploading] goes up (null: not known yet). Leaving the question keeps the app open. */
@Composable
internal fun CloseDialog(uploading: ImportQueueEntity?, onClose: () -> Unit, onKeep: () -> Unit) = Panel("Close while a file uploads?", 460.dp, onDismiss = onKeep) {
    Text(
        "It stops now and goes on from ${uploading?.let(::percentOf) ?: "there"} the next time you open DriveCinema.",
        style = DesktopType.lead, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 10.dp, bottom = 24.dp)
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
        DesktopButton("Close", onClose, kind = DcButtonKind.Secondary, raised = true)
        DesktopButton("Keep uploading", onKeep)
    }
}

/** Upload was switched on: do the videos that are already there go up too? */
@Composable
internal fun ExistingVideosDialog(status: LocalFolderStatus?, posters: List<String>, onPick: (withExisting: Boolean) -> Unit, onDismiss: () -> Unit) {
    val count = status?.videoCount
    Panel(existingTitle(status), onDismiss = onDismiss) {
        Row(Modifier.padding(top = 22.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PileTile("Upload only new ones", posters, isFaint = true, Modifier.weight(1f)) { onPick(false) }
            PileTile(if (count == null) "Upload all" else "Upload all $count", posters, isFaint = false, Modifier.weight(1f)) { onPick(true) }
        }
        DesktopButton("Cancel", onDismiss, Modifier.fillMaxWidth(), quiet = true)
    }
}

@Composable
private fun PileTile(label: String, posters: List<String>, isFaint: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier.desktopFocusRing(focused, 16.dp).background(if (hovered) DesktopColors.Outline else DesktopColors.SurfaceSelected, RoundedCornerShape(16.dp))
            .hoverable(interaction).pointerHoverIcon(PointerIcon.Hand).clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 14.dp, top = 24.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.size(120.dp, 78.dp)) {
            val first = posters.firstOrNull()
            listOf(Triple(first, -30, -10f), Triple(first, 30, 10f), Triple(posters.getOrNull(1) ?: first, 0, 0f)).forEachIndexed { index, (poster, x, turn) ->
                CasePoster(poster, 48.dp, 5.dp, Modifier.offset((36 + x).dp, 2.dp).rotate(turn).alpha(if (isFaint && index < 2) 0.22f else 1f))
            }
        }
        Text(label, style = DesktopType.lead.copy(lineHeight = 20.sp), fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary, textAlign = TextAlign.Center)
    }
}

/** The three steps to allow uploads, and what the permission means. */
@Composable
internal fun AllowUploadsDialog(writeAccess: WriteAccessState, onGrant: () -> Unit, onDismiss: () -> Unit) = Panel("Allow uploads first", 620.dp, onDismiss) {
    Column(Modifier.padding(top = 18.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        NumberedStep(1, "Press the button. Your browser opens Google's page.")
        NumberedStep(2, "Google says the app isn't verified. Choose *Advanced*, then *Go to DriveCinema*.")
        NumberedStep(3, "Allow access, then come back here.")
    }
    when (writeAccess) {
        is WriteAccessState.WaitingForBrowser -> {
            DesktopButton("Waiting for your answer in the browser…", onClick = {}, loading = true, large = true)
            if (!writeAccess.browserOpened) writeAccess.authorizationUrl?.let {
                Text("Open this link if no browser opened:", style = DesktopType.supporting, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 12.dp))
                SelectionContainer { Text(it, style = DesktopType.supporting, color = NameKeyBlue) }
            }
        }
        is WriteAccessState.Idle -> {
            writeAccess.errorMessage?.let { DesktopBanner(it, Modifier.padding(bottom = 12.dp), kind = DcBannerKind.Error) }
            DesktopButton("Allow uploads to Drive", onGrant, icon = DesktopIcons.CloudUpload, large = true)
        }
    }
    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            "Google's page says \"see, edit, create and delete\". DriveCinema creates folders and uploads videos.",
            "It renames or moves files on Drive only when you confirm the new names in the Naming helper or a Naming check.",
            "It never deletes anything on Drive, and the files on this computer stay as they are.",
            "You can take the permission back in Library & playback at any time."
        ).forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(DesktopIcons.Check, contentDescription = null, tint = DesktopColors.Success, modifier = Modifier.size(20.dp))
                Text(it, style = DesktopType.body, color = DesktopColors.TextSecondary)
            }
        }
    }
    DesktopButton("Cancel", onDismiss, Modifier.padding(top = 16.dp).fillMaxWidth(), quiet = true)
}

/** The code to type on the phone or TV, and where. While it shows, a port is open for pairing. */
@Composable
internal fun PairDialog(host: HostStatus, isStreaming: Boolean, firewall: FirewallState?, onNewCode: () -> Unit, onClose: () -> Unit) = Panel("Pair a device", onDismiss = onClose) {
    val pin = host.pairingPin
    if (!isStreaming) Text("Switch on Stream for a folder first.", style = DesktopType.lead, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 12.dp))
    else if (pin != null) {
        Text("Shown while this panel is open", style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
        CodeBoxes(pin)
        Text("On the phone or TV", style = DesktopType.label, color = DesktopColors.TextPrimary, modifier = Modifier.padding(top = 24.dp, bottom = 12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberedStep(1, "Open *Settings*, then *${SettingsLabels.MY_PCS}*.")
            NumberedStep(2, "Choose *${SettingsLabels.ADD_A_PC}*.")
            NumberedStep(3, "Enter this code.")
        }
        host.homeAddresses.firstOrNull()?.let {
            SelectionContainer {
                Text("If the device doesn't find this computer, type its address: $it", style = DesktopType.supporting, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 20.dp))
            }
        }
        if (firewall != null) Text(boldParts(firewallTip(firewall)), style = DesktopType.supporting, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 8.dp))
    } else {
        host.pairingMessage?.let { DesktopBanner(it, Modifier.padding(top = 16.dp)) }
        DesktopButton("Show a new code", onNewCode, Modifier.padding(top = 16.dp), DcButtonKind.Secondary, raised = true)
    }
    DesktopButton("Close", onClose, Modifier.padding(top = 20.dp).fillMaxWidth(), quiet = true)
}

/** What waits, what is done and what couldn't go up. */
@Composable
internal fun QueueDialog(page: FoldersPage, actions: FoldersActions, onClose: () -> Unit) = Panel("Uploads", 720.dp, onClose) {
    val rows = page.entries.filter { it.state != ImportState.UPLOADING && it.state != ImportState.SKIPPED && it.importKey !in page.questions }
    var reviewing by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(top = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (rows.isEmpty()) Text("Nothing else is waiting.", style = DesktopType.body, color = DesktopColors.TextSecondary)
        rows.forEach { entry ->
            QueueRow(entry, page.uploadPosters[entry.importKey]) { action ->
                when (action) {
                    ImportRowAction.CANCEL -> actions.cancel(entry.importKey)
                    ImportRowAction.RETRY -> actions.retry(entry.importKey)
                    ImportRowAction.REVIEW -> reviewing = entry.importKey.takeIf { it != reviewing }
                }
            }
            if (entry.state == ImportState.NEEDS_REVIEW && reviewing == entry.importKey) ReviewHelp(entry, actions)
        }
    }
    Row {
        if (rows.any { it.state == ImportState.DONE || it.state == ImportState.CANCELLED }) DesktopButton("Clear finished", actions.clearFinished, Modifier.weight(1f), quiet = true)
        DesktopButton("Close", onClose, Modifier.weight(1f), quiet = true)
    }
}

@Composable
private fun QueueRow(entry: ImportQueueEntity, posterPath: String?, onAction: (ImportRowAction) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ReviewPoster(posterPath, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(middleEllipsis(libraryTitle(entry), 56), style = DesktopType.lead, fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary)
            FromFile(entry)
            queueDetails(entry)?.let { Text(it, style = DesktopType.supporting, color = DesktopColors.TextSecondary) }
        }
        importChip(entry.state)?.let { (text, kind) ->
            val color = desktopStatusColors(kind).content
            val icon = when (entry.state) {
                ImportState.DONE -> DesktopIcons.CheckCircle
                ImportState.QUEUED -> DesktopIcons.Clock
                ImportState.CANCELLED -> DesktopIcons.Close
                else -> DesktopIcons.Warning
            }
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Text(text, style = DesktopType.body, color = color)
        }
        importRowAction(entry.state)?.let { DesktopButton(it.label, { onAction(it) }, small = true, quiet = true, description = "${it.label}, ${entry.fileName}") }
    }
}

/** What to do about a file the app can't place: it is only read, so the name is changed by hand. */
@Composable
private fun ReviewHelp(entry: ImportQueueEntity, actions: FoldersActions) {
    Column(Modifier.fillMaxWidth().background(DesktopColors.SurfaceSelected, RoundedCornerShape(12.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Rename the file in its folder, and it uploads under the new name. The Naming helper can rename a whole series for you.", style = DesktopType.body, color = DesktopColors.TextPrimary)
        SelectionContainer { Text(entry.localPath, style = DesktopType.supporting, color = DesktopColors.TextSecondary) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            actions.openNamingHelper?.let { DesktopButton(SettingsLabels.NAMING_HELPER, it, kind = DcButtonKind.Secondary, icon = DesktopIcons.Article, small = true) }
            DesktopButton("Try again", { actions.retry(entry.importKey) }, kind = DcButtonKind.Tertiary, small = true)
        }
    }
}

/** Files that may be copies of a title already in the library. */
@Composable
internal fun PossibleDuplicates(duplicates: List<DuplicateReview>, actions: FoldersActions) {
    DesktopSectionHeader("Possible duplicates", supporting = "Same title? Then the local copy plays and they share watch progress.")
    DesktopGroup {
        duplicates.forEachIndexed { index, review ->
            if (index > 0) DesktopGroupDivider()
            DuplicateRow(review, actions)
        }
    }
}

/** One file and the titles it may be; usually one, so the question names it. */
@Composable
private fun DuplicateRow(review: DuplicateReview, actions: FoldersActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DesktopIconTile(DesktopIcons.InsertDriveFile, tint = DesktopColors.TextSecondary)
            Column(Modifier.weight(1f)) {
                Text(review.fileName, style = DesktopType.body.copy(fontFamily = FontFamily.Monospace), color = DesktopColors.TextPrimary)
                val only = review.candidates.singleOrNull()
                Text(
                    if (only != null) "Is it the same as ${only.label}?" else "Is it the same as one of these?",
                    style = DesktopType.supporting,
                    color = DesktopColors.TextSecondary
                )
            }
            if (review.candidates.size == 1) DuplicateButtons(review, actions)
        }
        if (review.candidates.size > 1) {
            review.candidates.forEach { candidate ->
                Row(Modifier.padding(start = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(candidate.label, style = DesktopType.label.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f))
                    DesktopButton(
                        "Yes, same",
                        onClick = { actions.sameTitle(review.sourceKey, candidate.mediaItemId) },
                        small = true,
                        description = "Yes, same as ${candidate.label}"
                    )
                }
            }
            DesktopButton("No, keep separate", { actions.keepSeparate(review.sourceKey) }, Modifier.padding(start = 60.dp), DcButtonKind.Secondary, small = true)
        }
    }
}

@Composable
private fun DuplicateButtons(review: DuplicateReview, actions: FoldersActions) {
    DesktopButton("Yes, same", { actions.sameTitle(review.sourceKey, review.candidates.first().mediaItemId) }, small = true)
    DesktopButton("No, keep separate", { actions.keepSeparate(review.sourceKey) }, kind = DcButtonKind.Secondary, small = true)
}
