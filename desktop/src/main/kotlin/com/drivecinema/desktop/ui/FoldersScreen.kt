package com.drivecinema.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.core.local.DuplicateReview
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.desktop.auth.WriteAccessState
import com.drivecinema.desktop.host.FirewallState
import com.drivecinema.desktop.host.HostStatus
import com.drivecinema.desktop.host.PairedDevice
import com.drivecinema.desktop.importer.AnsweredQuestion
import com.drivecinema.desktop.importer.ImportQuestion
import com.drivecinema.desktop.importer.ImportStatus
import com.drivecinema.desktop.importer.ReviewItem
import com.drivecinema.desktop.importer.reviewItems
import com.drivecinema.desktop.local.FolderKind
import com.drivecinema.desktop.local.LibraryFolder
import com.drivecinema.desktop.local.LocalFolderStatus
import com.drivecinema.desktop.local.LocalFoldersState
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopConfirmDialog
import com.drivecinema.desktop.ui.design.DesktopPopups
import com.drivecinema.desktop.ui.design.desktopFocusRing

/** Everything the Folders page shows (FEAT-030). */
data class FoldersPage(
    val folders: List<LibraryFolder>,
    val scan: LocalFoldersState = LocalFoldersState(),
    /** TMDB poster paths of what is in each folder, by its path. */
    val posters: Map<String, List<String>> = emptyMap(),
    val import: ImportStatus = ImportStatus(),
    val writeAccess: WriteAccessState = WriteAccessState.Idle(),
    val entries: List<ImportQueueEntity> = emptyList(),
    val questions: Map<String, ImportQuestion> = emptyMap(),
    val answered: List<AnsweredQuestion> = emptyList(),
    /** By importKey. */
    val uploadPosters: Map<String, String> = emptyMap(),
    val host: HostStatus = HostStatus(),
    val duplicates: List<DuplicateReview> = emptyList(),
    val errorMessage: String? = null,
    /** Null: not on Windows. */
    val firewall: FirewallState? = FirewallState.OPEN
)

class FoldersActions(
    val add: () -> Unit = {},
    val remove: (path: String) -> Unit = {},
    val setKind: (path: String, FolderKind) -> Unit = { _, _ -> },
    val setStream: (path: String, Boolean) -> Unit = { _, _ -> },
    val setUpload: (path: String, on: Boolean, withExisting: Boolean) -> Unit = { _, _, _ -> },
    val grantWriteAccess: () -> Unit = {},
    val review: ReviewActions = ReviewActions(),
    val pause: (Boolean) -> Unit = {},
    val resumeAfterStop: () -> Unit = {},
    val setUploadLimit: (bytesPerSecond: Long) -> Unit = {},
    val retry: (importKey: String) -> Unit = {},
    val cancel: (importKey: String) -> Unit = {},
    val clearFinished: () -> Unit = {},
    val startPairing: () -> Unit = {},
    val cancelPairing: () -> Unit = {},
    val removeDevice: (deviceId: String) -> Unit = {},
    val setAllowVpn: (Boolean) -> Unit = {},
    val sameTitle: (sourceKey: String, mediaItemId: String) -> Unit = { _, _ -> },
    val keepSeparate: (sourceKey: String) -> Unit = {},
    /** Null when the naming helper isn't built in. */
    val openNamingHelper: (() -> Unit)? = null
)

/**
 * FEAT-030: the folders on this PC, each with its kind and two switches (Stream, Upload to Drive); below them the upload
 * running now and the paired devices. Whatever needs an answer or a permission opens over the page.
 */
@Composable
fun FoldersScreen(page: FoldersPage, actions: FoldersActions) {
    var isAnswering by remember { mutableStateOf(false) }
    var isPairing by remember { mutableStateOf(false) }
    var showsQueue by remember { mutableStateOf(false) }
    var switchingOn by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    var removingDevice by remember { mutableStateOf<PairedDevice?>(null) }
    val questions = reviewItems(page.entries, page.questions, page.answered)
    fun statusOf(path: String) = page.scan.folders.firstOrNull { it.path == path }

    Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Folders", style = DesktopType.display.copy(fontSize = 30.sp, lineHeight = 38.sp), color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f).semantics { heading() })
        DesktopButton("Add folder", actions.add, Modifier.heightIn(min = 44.dp), icon = DesktopIcons.Add)
    }
    page.errorMessage?.let { DesktopBanner(it, Modifier.padding(bottom = 26.dp), kind = DcBannerKind.Warning) }
    page.host.error?.let { DesktopBanner(it, Modifier.padding(bottom = 26.dp), kind = DcBannerKind.Warning) }
    AnswerCall(questions.filter { it.answered == null }) { isAnswering = true }
    if (page.folders.isEmpty()) NoFolders()
    else Grid(page.folders) { folder, modifier ->
        FolderCard(
            folder, statusOf(folder.path), page.scan.isScanning, page.posters[folder.path].orEmpty(), modifier,
            onKind = { actions.setKind(folder.path, it) },
            onRemove = { removing = folder.path },
            onStream = { actions.setStream(folder.path, it) },
            onUpload = { on ->
                // Without a library or the drive the queue says what is missing.
                val canAsk = page.import.libraryName != null && statusOf(folder.path)?.isAvailable != false
                if (on && canAsk) switchingOn = folder.path else actions.setUpload(folder.path, on, false)
            }
        )
    }
    Halves(
        { Uploading(page, actions, onPermission = { switchingOn = "" }, onQueue = { showsQueue = true }) },
        { MyDevices(page, actions, onPair = { isPairing = true; actions.startPairing() }, onRemove = { removingDevice = it }) }
    )
    if (page.duplicates.isNotEmpty()) PossibleDuplicates(page.duplicates, actions)

    if (isAnswering) AnswerDialog(questions, page.answered.lastOrNull(), actions.review) { isAnswering = false }
    if (isPairing) PairDialog(page.host, page.folders.any { it.stream }, page.firewall, actions.startPairing) { isPairing = false; actions.cancelPairing() }
    if (showsQueue) QueueDialog(page, actions) { showsQueue = false }
    switchingOn?.let { path ->
        val status = statusOf(path)
        fun switchOn(withExisting: Boolean) { switchingOn = null; actions.setUpload(path, true, withExisting) }
        when {
            page.import.hasWriteAccess == false -> AllowUploadsDialog(page.writeAccess, actions.grantWriteAccess) { switchingOn = null }
            // Only the permission was asked for, or there is nothing to ask about.
            path.isEmpty() -> LaunchedEffect(Unit) { switchingOn = null }
            status?.videoCount == 0 -> LaunchedEffect(Unit) { switchOn(false) }
            else -> ExistingVideosDialog(status, page.posters[path].orEmpty(), onPick = ::switchOn) { switchingOn = null }
        }
    }
    removing?.let { path ->
        DesktopConfirmDialog(
            title = "Remove \"${folderName(path)}\"?",
            text = "Its videos leave your library and aren't streamed or uploaded any more. Nothing is deleted from this computer or from Drive, and your watch history is kept.",
            confirmLabel = "Remove",
            onConfirm = { removing = null; actions.remove(path) },
            onDismiss = { removing = null }
        )
    }
    removingDevice?.let { device ->
        DesktopConfirmDialog(
            title = "Remove ${device.name}?",
            text = "It can no longer play this computer's films. Pair it again to get them back.",
            confirmLabel = "Remove",
            onConfirm = { removingDevice = null; actions.removeDevice(device.deviceId) },
            onDismiss = { removingDevice = null }
        )
    }
}

/** The one white bar: questions wait. */
@Composable
private fun AnswerCall(open: List<ReviewItem>, onAnswer: () -> Unit) {
    if (open.isEmpty()) return
    val count = open.sumOf { it.importKeys.size }
    WhiteBar(if (count == 1) "1 file needs your answer" else "$count files need your answer", "Answer", onAnswer, Modifier.padding(bottom = 26.dp)) {
        ReviewPoster(open.first().poster, 38.dp, Modifier.rotate(-5f))
    }
}

/** The white bar over a page: something waits for the user. */
@Composable
internal fun WhiteBar(text: String, button: String, onClick: () -> Unit, modifier: Modifier = Modifier, supporting: String? = null, leading: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(start = 18.dp, end = 13.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(text, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = DesktopColors.Background)
            if (supporting != null) Text(supporting, style = DesktopType.body, color = DesktopColors.Background.copy(alpha = 0.7f))
        }
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        val focused by interaction.collectIsFocusedAsState()
        Box(
            // The usual white ring would vanish on the white bar; this one takes 3 dp around the button.
            Modifier.then(if (focused) Modifier.background(NameKeyBlue, CircleShape).padding(3.dp) else Modifier.padding(3.dp))
                .background(if (hovered) DesktopColors.SurfaceSelected else DesktopColors.Background, CircleShape)
                .hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .heightIn(min = 44.dp).padding(horizontal = 18.dp),
            Alignment.Center
        ) { Text(button, style = DesktopType.label, color = DesktopColors.TextPrimary) }
    }
}

@Composable
private fun NoFolders() {
    Column(
        Modifier.fillMaxWidth().dashedBorder(18.dp).padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Add your first folder", style = DesktopType.sectionTitle, color = DesktopColors.TextPrimary)
        Text("Its films and series join your library. Your files are never deleted, renamed or moved.", style = DesktopType.lead, color = DesktopColors.TextSecondary)
    }
}

/** Three cards in a row, fewer in a narrow window. */
@Composable
private fun Grid(folders: List<LibraryFolder>, card: @Composable (LibraryFolder, Modifier) -> Unit) {
    BoxWithConstraints {
        val columns = if (maxWidth < 500.dp) 1 else if (maxWidth < 740.dp) 2 else 3
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            folders.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    row.forEach { folder -> key(folder.path) { card(folder, Modifier.weight(1f).fillMaxHeight()) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private val FolderKind.icon get() = if (this == FolderKind.FILMS) DesktopIcons.Movie else DesktopIcons.VideoLibrary

@Composable
private fun FolderCard(
    folder: LibraryFolder, status: LocalFolderStatus?, isScanning: Boolean, posters: List<String>, modifier: Modifier,
    onKind: (FolderKind) -> Unit, onRemove: () -> Unit, onStream: (Boolean) -> Unit, onUpload: (Boolean) -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val isOff = status?.isAvailable == false
    Box(modifier.background(DesktopColors.Surface, RoundedCornerShape(18.dp)).hoverable(interaction)) {
        Column {
            Box(Modifier.fillMaxWidth().height(176.dp).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)), Alignment.BottomCenter) {
                FolderCase(folder.kind.icon, if (isOff) emptyList() else posters.take(2), hovered, if (isOff) Modifier.greyedOut() else Modifier)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopColors.Divider))
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp)) {
                Text(folder.kind.label, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary, modifier = Modifier.semantics { heading() })
                SubLine { WithTooltip(folder.path) { Text(middleEllipsis(folder.path, 34), style = SubStyle, color = DesktopColors.TextTertiary, maxLines = 1) } }
                Found(folder, status, isScanning)
            }
            Spacer(Modifier.weight(1f))
            SwitchLine(DesktopIcons.Tv, "Stream", folder.stream, "Stream ${folder.path} to my devices", onChange = onStream)
            SwitchLine(DesktopIcons.CloudUpload, "Upload to Drive", folder.upload, "Upload ${folder.path} to Drive", onChange = onUpload)
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            var open by remember { mutableStateOf(false) }
            IconActionButton(
                DesktopIcons.MoreVert, "More for ${folder.path}", { open = true }, iconSize = 20.dp,
                tint = if (open) DesktopColors.TextPrimary else DesktopColors.TextSecondary,
                background = if (open) DesktopColors.SurfaceSelected else Color.Transparent, hoverBackground = DesktopColors.SurfaceSelected
            )
            if (open) Pop(atEnd = true, width = 252.dp, onDismiss = { open = false }) {
                FolderKind.entries.forEach { kind ->
                    PopItem(kind.label, DesktopIcons.Check.takeIf { kind == folder.kind }) { open = false; if (kind != folder.kind) onKind(kind) }
                }
                Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(DesktopColors.Outline))
                PopItem("Remove from the list", DesktopIcons.Close) { open = false; onRemove() }
            }
        }
    }
}

private val SubStyle = DesktopType.supporting.copy(lineHeight = 20.sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubLine(content: @Composable () -> Unit) =
    Box(Modifier.heightIn(min = 28.dp), Alignment.CenterStart) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
    }

/** "1 film · 2 left out": what the last scan found, and on a click what it can't use. */
@Composable
private fun Found(folder: LibraryFolder, status: LocalFolderStatus?, isScanning: Boolean) {
    // Not BoxWithConstraints: the cards of a row ask how tall they would be.
    var width by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxWidth().onSizeChanged { width = with(density) { it.width.toDp() } }) {
        var open by remember { mutableStateOf(false) }
        SubLine {
            val leftOut = status?.leftOut.orEmpty()
            Text(foundText(folder, status, isScanning) + if (leftOut.isEmpty()) "" else " ·", style = SubStyle, color = DesktopColors.TextTertiary)
            if (leftOut.isNotEmpty()) {
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                Text(
                    "${leftOut.size} left out", style = SubStyle.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextPrimary,
                    modifier = Modifier.desktopFocusRing(focused, 4.dp).pointerHoverIcon(PointerIcon.Hand)
                        .clickable(interaction, indication = null, role = Role.Button) { open = true }
                        .padding(vertical = 4.dp)
                        .drawBehind { drawLine(DesktopColors.TextTertiary, Offset(0f, size.height - 1.dp.toPx()), Offset(size.width, size.height - 1.dp.toPx()), 1.dp.toPx()) }
                )
            }
        }
        if (open) Pop(atEnd = false, width = width, onDismiss = { open = false }) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                status?.leftOut.orEmpty().forEach {
                    Column {
                        Text(it.title, style = SubStyle.copy(fontWeight = FontWeight.SemiBold), color = DesktopColors.TextPrimary)
                        Text(it.text, style = SubStyle, color = DesktopColors.TextSecondary)
                    }
                }
            }
        }
    }
}

/** A folder with its posters sticking out; they rise a little while the pointer is on the card. */
@Composable
private fun FolderCase(icon: ImageVector, posters: List<String>, hovered: Boolean, modifier: Modifier) {
    Box(modifier.size(188.dp, 148.dp)) {
        Box(Modifier.offset(y = 24.dp).size(76.dp, 13.dp).background(CaseBack, RoundedCornerShape(topStart = 9.dp, topEnd = 12.dp)))
        Box(Modifier.padding(top = 36.dp).fillMaxWidth().fillMaxHeight().background(CaseBack, RoundedCornerShape(topStart = 4.dp, topEnd = 12.dp)))
        posters.forEachIndexed { index, poster ->
            val (x, y, turn) = when {
                posters.size == 1 -> Triple(0f, if (hovered) -10f else 0f, 0f)
                index == 0 -> if (hovered) Triple(-38f, -8f, -11f) else Triple(-32f, 2f, -8f)
                else -> if (hovered) Triple(38f, -12f, 10f) else Triple(32f, -2f, 7f)
            }
            val nowX by animateFloatAsState(x, Rise)
            val nowY by animateFloatAsState(y, Rise)
            val nowTurn by animateFloatAsState(turn, Rise)
            // 82 × 123, its bottom edge 20 above the case's.
            CasePoster(poster, 82.dp, 6.dp, Modifier.offset(53.dp, 5.dp).graphicsLayer { translationX = nowX.dp.toPx(); translationY = nowY.dp.toPx(); rotationZ = nowTurn })
        }
        Box(
            Modifier.padding(top = 94.dp).fillMaxWidth().fillMaxHeight().shadow(12.dp, CaseFrontShape).background(CaseFront, CaseFrontShape),
            Alignment.Center
        ) { Icon(icon, contentDescription = null, tint = Color(0xFFC9CED8), modifier = Modifier.size(26.dp)) }
    }
}

private val CaseBack = Color(0xFF343944)
private val CaseFront = Color(0xFF454B58)
private val CaseFrontShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
private val Rise = tween<Float>(350, easing = CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f))

/** A poster lying on something, with its shadow. */
@Composable
internal fun CasePoster(posterPath: String?, width: Dp, radius: Dp, modifier: Modifier = Modifier) =
    RemoteImage(posterPath?.let(TmdbImages::poster), contentDescription = null, modifier = modifier.size(width, width * 1.5f).shadow(8.dp, RoundedCornerShape(radius)).clip(RoundedCornerShape(radius)), placeholder = DesktopColors.SurfaceSelected)

/** Grey and faint: its drive isn't connected. */
private fun Modifier.greyedOut() = drawWithContent {
    val paint = Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }); alpha = 0.45f }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), paint)
        drawContent()
        canvas.restore()
    }
}

/** A line that is one switch: its icon and name, and the track at the end. */
@Composable
internal fun SwitchLine(icon: ImageVector, label: String, isOn: Boolean, description: String, horizontal: Dp = 20.dp, onChange: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val color = if (isOn || hovered) DesktopColors.TextPrimary else DesktopColors.TextSecondary
    Row(
        Modifier.fillMaxWidth().desktopFocusRing(focused, 10.dp).hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
            .toggleable(isOn, interaction, indication = null, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = description }
            .heightIn(min = 44.dp).padding(horizontal = horizontal, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(label, style = DesktopType.label.copy(fontWeight = FontWeight.Medium), color = color, modifier = Modifier.weight(1f))
        val track by animateColorAsState(if (isOn) DesktopColors.SuccessDot else DesktopColors.Outline, tween(180))
        val at by animateDpAsState(if (isOn) 17.dp else 0.dp, tween(180))
        Box(Modifier.size(42.dp, 25.dp).background(track, CircleShape).padding(3.dp)) { Box(Modifier.offset(x = at).size(19.dp).background(Color.White, CircleShape)) }
    }
}

/** A small panel under what was clicked. */
@Composable
internal fun Pop(atEnd: Boolean, width: Dp, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val place = remember(atEnd, gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val x = if (atEnd) anchorBounds.right - popupContentSize.width else anchorBounds.left
                val below = anchorBounds.bottom + gap
                val y = if (below + popupContentSize.height <= windowSize.height) below else anchorBounds.top - gap - popupContentSize.height
                return IntOffset(x.coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width)), y.coerceAtLeast(0))
            }
        }
    }
    Popup(place, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        DesktopPopups.Track()
        Column(Modifier.width(width).shadow(18.dp, RoundedCornerShape(14.dp)).background(DesktopColors.SurfaceSelected, RoundedCornerShape(14.dp)).padding(8.dp), content = content)
    }
}

@Composable
internal fun PopItem(label: String, icon: ImageVector?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().desktopFocusRing(focused, 9.dp).background(if (hovered) DesktopColors.Outline else Color.Transparent, RoundedCornerShape(9.dp))
            .hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(20.dp)) { icon?.let { Icon(it, contentDescription = null, tint = DesktopColors.TextPrimary) } }
        Text(label, style = DesktopType.label.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextPrimary)
    }
}

/** The page's lower half: uploads and devices, one above the other in a narrow window. */
@Composable
private fun Halves(uploads: @Composable ColumnScope.() -> Unit, devices: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.padding(top = 46.dp)) {
        if (maxWidth >= 740.dp) Row(horizontalArrangement = Arrangement.spacedBy(44.dp)) {
            Column(Modifier.weight(1.25f), content = uploads)
            Column(Modifier.weight(1f), content = devices)
        } else Column(verticalArrangement = Arrangement.spacedBy(36.dp)) {
            Column(content = uploads)
            Column(content = devices)
        }
    }
}

@Composable
private fun HalfHeader(title: String, action: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f).semantics { heading() })
        action()
    }
    Spacer(Modifier.height(12.dp))
}

/** IMP-010: what the uploads leave of the connection. */
@Composable
private fun SpeedLimit(limit: Long, onPick: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun label(bytes: Long) = if (bytes == 0L) "No limit" else "Up to ${bytes / MEGABYTE} MB/s"
    Box {
        DesktopButton("Speed: ${label(limit).replaceFirstChar(Char::lowercase)}", { open = true }, quiet = true)
        if (open) Pop(atEnd = true, width = 200.dp, onDismiss = { open = false }) {
            SPEED_LIMITS.forEach { bytes -> PopItem(label(bytes), if (bytes == limit) DesktopIcons.Check else null) { open = false; onPick(bytes) } }
        }
    }
}

private const val MEGABYTE = 1024L * 1024
private val SPEED_LIMITS = listOf(0L, 1, 2, 5, 10, 20).map { it * MEGABYTE }

/** The upload running now or where it stopped, and in one line what else is in the queue. */
@Composable
private fun ColumnScope.Uploading(page: FoldersPage, actions: FoldersActions, onPermission: () -> Unit, onQueue: () -> Unit) {
    val status = page.import
    val isHeld = status.pausedByUser || status.stoppedReason != null
    val running = page.entries.firstOrNull { it.state == ImportState.UPLOADING }
        ?: page.entries.filter { it.state == ImportState.QUEUED && it.bytesUploaded > 0 }.maxByOrNull { it.updatedAt }
    val hasWork = page.entries.any { it.state == ImportState.UPLOADING || it.state == ImportState.QUEUED }
    HalfHeader("Uploading") {
        if (hasWork || page.folders.any { it.upload }) SpeedLimit(status.uploadLimit, actions.setUploadLimit)
        if (isHeld) DesktopButton("Resume", { if (status.stoppedReason != null) actions.resumeAfterStop() else actions.pause(false) }, icon = DesktopIcons.PlayArrow, quiet = true)
        else if (hasWork) DesktopButton("Pause", { actions.pause(true) }, icon = DesktopIcons.Pause, quiet = true)
    }
    status.stoppedReason?.let { DesktopBanner(it, Modifier.padding(bottom = 16.dp), kind = DcBannerKind.Warning) }
    if (status.hasWriteAccess == false && page.folders.any { it.upload }) {
        Text("Uploads wait for your permission.", style = DesktopType.body, color = DesktopColors.Warning)
        DesktopButton("Allow uploads to Drive", onPermission, Modifier.padding(top = 10.dp, bottom = 16.dp), DcButtonKind.Secondary, DesktopIcons.CloudUpload)
    } else if (running == null) {
        Text(if (status.pausedByUser) "Paused. New videos wait until you resume." else "Nothing is uploading.", style = DesktopType.body, color = DesktopColors.TextSecondary)
    }
    running?.let { UploadNow(it, page.uploadPosters[it.importKey], isHeld) { actions.cancel(it.importKey) } }
    queueLine(page.entries.filter { it != running && it.importKey !in page.questions }.map { it.state })?.let {
        DesktopButton(it, onQueue, Modifier.padding(top = 10.dp).offset(x = (-17).dp), quiet = true)
    }
}

private fun shareOf(entry: ImportQueueEntity) = if (entry.sizeBytes > 0) (entry.bytesUploaded.toFloat() / entry.sizeBytes).coerceIn(0f, 1f) else 0f

/** "31%". */
internal fun percentOf(entry: ImportQueueEntity) = "${(shareOf(entry) * 100).toInt()}%"

@Composable
private fun UploadNow(entry: ImportQueueEntity, posterPath: String?, isHeld: Boolean, onCancel: () -> Unit) {
    val share = shareOf(entry)
    val percent = percentOf(entry)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        ReviewPoster(posterPath, 92.dp)
        Column(Modifier.weight(1f)) {
            Text(libraryTitle(entry), fontSize = 17.sp, lineHeight = 24.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FromFile(entry)
            Box(Modifier.padding(top = 14.dp, bottom = 8.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(DesktopColors.SurfaceSelected)) {
                Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(DesktopColors.Accent, CircleShape))
            }
            Row {
                Text(if (isHeld) "Paused at $percent" else percent, style = SubStyle, color = DesktopColors.TextSecondary, modifier = Modifier.weight(1f))
                Text(uploadedOf(entry), style = SubStyle, color = DesktopColors.TextSecondary)
            }
        }
        IconActionButton(DesktopIcons.Close, "Cancel this upload", onCancel, iconSize = 20.dp, tint = DesktopColors.TextSecondary, hoverBackground = DesktopColors.SurfaceRaised)
    }
}

/** "from Dune.2021.1080p.mkv", for a file that gets another name on Drive. */
@Composable
internal fun FromFile(entry: ImportQueueEntity) {
    originalName(entry)?.let { name ->
        WithTooltip(name) { Text("from $name", style = SubStyle, color = DesktopColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** The paired devices, drawn with something from the folders on their screens. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.MyDevices(page: FoldersPage, actions: FoldersActions, onPair: () -> Unit, onRemove: (PairedDevice) -> Unit) {
    val devices = page.host.devices
    HalfHeader("My devices") { DesktopButton("Pair", onPair, icon = DesktopIcons.Add, quiet = true) }
    val posters = page.folders.filter { it.stream }.flatMap { page.posters[it.path].orEmpty() }.distinct()
    if (devices.isEmpty()) Text("Pair your phone or TV to play these folders on it.", style = DesktopType.body, color = DesktopColors.TextSecondary)
    else FlowRow(Modifier.heightIn(min = 104.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp), itemVerticalAlignment = Alignment.Bottom) {
        devices.forEachIndexed { index, device ->
            Device(device, deviceLabel(device, devices), posters.ifEmpty { null }?.let { it[index % it.size] }) { onRemove(device) }
        }
    }
    Spacer(Modifier.height(16.dp))
    val host = page.host
    SwitchLine(DesktopIcons.VpnKey, "Away from home, with Tailscale", host.allowVpn, "Away from home, with Tailscale", horizontal = 0.dp, onChange = actions.setAllowVpn)
    if (host.allowVpn && host.isSharing) Text(
        if (host.vpnAddresses.isEmpty()) "Tailscale isn't running on this computer. Get it from tailscale.com and sign in on both devices."
        else "Address: ${host.vpnAddresses.joinToString(", ")}",
        style = SubStyle, color = DesktopColors.TextTertiary, modifier = Modifier.padding(start = 32.dp)
    )
}

@Composable
private fun Device(device: PairedDevice, label: String, posterPath: String?, onRemove: () -> Unit) {
    val kind = deviceKind(device.name)
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box {
        WithTooltip("${device.name}. ${pairedDeviceLine(device.pairedAt, device.lastSeenAt)}") {
            Column(
                Modifier.desktopFocusRing(focused, 10.dp).pointerHoverIcon(PointerIcon.Hand)
                    .clickable(interaction, indication = null, role = Role.Button) { open = true }.semantics { contentDescription = device.name },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DeviceDrawing(kind, posterPath)
                Text(label, style = DesktopType.label.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 132.dp))
            }
        }
        if (open) Pop(atEnd = false, width = 210.dp, onDismiss = { open = false }) {
            PopItem(if (kind == DeviceKind.PHONE) "Remove this phone" else if (kind == DeviceKind.TV) "Remove this TV" else "Remove this PC", DesktopIcons.Close) { open = false; onRemove() }
        }
    }
}

/** 82 dp high: a phone, or a screen on a foot. */
@Composable
private fun DeviceDrawing(kind: DeviceKind, posterPath: String?) {
    if (kind == DeviceKind.PHONE) Box(Modifier.size(42.dp, 82.dp).background(CaseFront, RoundedCornerShape(7.dp)).padding(3.dp), Alignment.Center) {
        DeviceScreen(posterPath, 20.dp, Modifier.clip(RoundedCornerShape(4.dp)))
    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(132.dp, 74.dp).background(CaseFront, RoundedCornerShape(5.dp)).padding(4.dp), Alignment.Center) { DeviceScreen(posterPath, 28.dp, Modifier) }
        Box(Modifier.size(62.dp, 8.dp).drawBehind {
            val slope = 5.dp.toPx()
            drawPath(Path().apply { moveTo(slope, 0f); lineTo(size.width - slope, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, CaseFront)
        })
    }
}

@Composable
private fun DeviceScreen(posterPath: String?, play: Dp, modifier: Modifier) {
    Box(modifier.fillMaxWidth().fillMaxHeight().background(DesktopColors.Background), Alignment.Center) {
        if (posterPath != null) RemoteImage(TmdbImages.poster(posterPath), contentDescription = null, modifier = Modifier.fillMaxWidth().fillMaxHeight(), alignment = BiasAlignment(0f, -0.2f), placeholder = DesktopColors.Background)
        Box(Modifier.size(play).background(Color.White, CircleShape), Alignment.Center) {
            Icon(DesktopIcons.PlayArrow, contentDescription = null, tint = DesktopColors.Background, modifier = Modifier.size(play * 0.7f))
        }
    }
}
