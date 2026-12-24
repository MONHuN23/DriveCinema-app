package com.drivecinema.desktop.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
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
import com.drivecinema.app.core.player.PlayerItemInfo
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.app.core.player.TrackLabels
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.player.PlaybackTimeUtils
import com.drivecinema.desktop.player.AudioTrackOption
import com.drivecinema.desktop.player.VlcTracks
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlin.math.roundToInt

/** The menu that is open in the player. */
enum class PlayerMenu { SUBTITLES, AUDIO, DETAILS }

/** What the controls show; [positionMs] is where the timeline stands (also while it is dragged). */
data class PlayerControlsState(
    val title: PlayerTitle,
    val info: PlayerItemInfo? = null,
    val isPlaying: Boolean = true,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val volume: Int = 100,
    val isMuted: Boolean = false,
    val subtitles: List<AudioTrackOption> = emptyList(),
    val selectedSubtitle: Int = VlcTracks.OFF,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val selectedAudio: Int = -1,
    val previousEpisode: String? = null,
    val nextEpisode: String? = null,
    val isFullscreen: Boolean = false,
    val menu: PlayerMenu? = null
)

class PlayerControlsActions(
    val back: () -> Unit = {},
    val togglePause: () -> Unit = {},
    val seekBy: (deltaMs: Long) -> Unit = {},
    /** The timeline is being dragged to this fraction; [seekEnd] when it is let go. */
    val seekDrag: (fraction: Float) -> Unit = {},
    val seekEnd: () -> Unit = {},
    val previousEpisode: () -> Unit = {},
    val nextEpisode: () -> Unit = {},
    val setVolume: (percent: Int) -> Unit = {},
    val toggleMute: () -> Unit = {},
    val selectSubtitle: (id: Int) -> Unit = {},
    val selectAudio: (id: Int) -> Unit = {},
    val toggleFullscreen: () -> Unit = {},
    val openMenu: (PlayerMenu?) -> Unit = {},
    /** The film's or series' page; null when there is none to open. */
    val openPage: (() -> Unit)? = null
)

internal const val SEEK_STEP_MS = 10_000L
private const val MAX_VOLUME = 150

/** Softer than the primary text, brighter than the secondary: running text over the picture. */
internal val PlayerTextDim = Color(0xFFD3D6DB)
internal val PlayerRedHover = Color(0xFFDB1420)
private val PillIdle = Color(0x24FFFFFF)

internal fun playerScrim(alpha: Float) = DesktopColors.Background.copy(alpha = alpha)

/** Back, the two title lines, and Details on the right. */
@Composable
internal fun PlayerTopBar(state: PlayerControlsState, actions: PlayerControlsActions, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(playerScrim(.82f), playerScrim(0f))))
            .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 100.dp)
    ) {
        PlayerBackButton(actions.back)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            state.title.eyebrow?.let {
                Text(it, color = PlayerTextDim, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                state.title.title, color = DesktopColors.TextPrimary, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        MenuButton(PlayerMenu.DETAILS, "Details", DesktopIcons.Info, state, actions, opensDown = true, width = 360.dp, padding = PaddingValues(20.dp)) {
            DetailsContent(state.title, state.info, actions.openPage)
        }
    }
}

@Composable
internal fun PlayerBackButton(onBack: () -> Unit) =
    IconActionButton(DesktopIcons.ArrowBack, tooltipText("Back", "Esc"), onBack, iconSize = 24.dp, hoverBackground = DesktopColors.Outline)

/** The timeline and the row of buttons under it. In a narrow window the labelled buttons keep only their icons. */
@Composable
internal fun PlayerBottomBar(state: PlayerControlsState, actions: PlayerControlsActions, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to playerScrim(0f), .48f to playerScrim(.6f), 1f to playerScrim(.94f)))
            .padding(start = 24.dp, end = 24.dp, top = 110.dp, bottom = 20.dp)
    ) {
        val showLabels = maxWidth >= 1050.dp
        Column {
            ThinSlider(
                fraction = PlaybackTimeUtils.calculateProgress(state.positionMs, state.durationMs),
                onChange = actions.seekDrag,
                onChangeFinished = actions.seekEnd,
                enabled = state.durationMs > 0,
                description = "Position in the video",
                barHeight = 5.dp,
                activeBarHeight = 8.dp,
                thumbSize = 16.dp,
                hoverLabel = { PlaybackTimeUtils.formatTime((it * state.durationMs).toLong()) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.previousEpisode?.let {
                    PlayerIconButton(DesktopIcons.SkipPrevious, "Previous: $it", actions.previousEpisode)
                }
                SeekButton(forward = false, actions)
                IconActionButton(
                    if (state.isPlaying) DesktopIcons.Pause else DesktopIcons.PlayArrow,
                    tooltipText(if (state.isPlaying) "Pause" else "Play", "Space"),
                    actions.togglePause,
                    size = 52.dp,
                    iconSize = 30.dp,
                    background = DesktopColors.Accent,
                    hoverBackground = PlayerRedHover
                )
                SeekButton(forward = true, actions)
                state.nextEpisode?.let {
                    WithTooltip(tooltipText("Next: $it", "N")) {
                        PlayerPill("Next episode", actions.nextEpisode, icon = DesktopIcons.SkipNext, showLabel = showLabels)
                    }
                }
                Spacer(Modifier.width(0.dp))
                VolumeControl(state, actions)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(PlaybackTimeUtils.formatTime(state.positionMs)) }
                        if (state.durationMs > 0) {
                            withStyle(SpanStyle(color = DesktopColors.TextSecondary)) {
                                append(" · ${PlaybackTimeUtils.formatTime(state.durationMs - state.positionMs)} left")
                            }
                        }
                    },
                    color = DesktopColors.TextPrimary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).weight(1f)
                )
                if (state.subtitles.isNotEmpty()) {
                    TrackMenuButton(
                        PlayerMenu.SUBTITLES, "Subtitles", DesktopIcons.Subtitles, state, actions, showLabels,
                        listOf(AudioTrackOption(VlcTracks.OFF, TrackLabels.OFF)) + state.subtitles, state.selectedSubtitle, actions.selectSubtitle
                    )
                }
                if (state.audioTracks.size > 1) {
                    TrackMenuButton(
                        PlayerMenu.AUDIO, "Audio", DesktopIcons.Audiotrack, state, actions, showLabels,
                        state.audioTracks, state.selectedAudio, actions.selectAudio
                    )
                }
                PlayerIconButton(
                    if (state.isFullscreen) DesktopIcons.FullscreenExit else DesktopIcons.Fullscreen,
                    tooltipText(if (state.isFullscreen) "Exit full screen" else "Full screen", "F"),
                    actions.toggleFullscreen,
                    iconSize = 28.dp
                )
            }
        }
    }
}

@Composable
private fun PlayerIconButton(icon: ImageVector, tooltip: String, onClick: () -> Unit, iconSize: Dp = 26.dp) =
    IconActionButton(icon, tooltip, onClick, iconSize = iconSize, hoverBackground = DesktopColors.Outline)

@Composable
private fun SeekButton(forward: Boolean, actions: PlayerControlsActions) {
    val seconds = (SEEK_STEP_MS / 1000).toInt()
    val label = if (forward) tooltipText("Forward $seconds seconds", "→") else tooltipText("Back $seconds seconds", "←")
    IconActionButton(
        DesktopIcons.Replay, label, { actions.seekBy(if (forward) SEEK_STEP_MS else -SEEK_STEP_MS) },
        hoverBackground = DesktopColors.Outline
    ) { SeekIcon(forward, seconds, contentDescription = label) }
}

/** VLC allows up to 150 %; the mark on the bar stands at 100 %. */
@Composable
private fun VolumeControl(state: PlayerControlsState, actions: PlayerControlsActions) {
    val silent = state.isMuted || state.volume == 0
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PlayerIconButton(
            if (silent) DesktopIcons.VolumeOff else DesktopIcons.VolumeUp,
            tooltipText(if (state.isMuted) "Unmute" else "Mute", "M"),
            actions.toggleMute,
            iconSize = 24.dp
        )
        ThinSlider(
            fraction = if (state.isMuted) 0f else state.volume / MAX_VOLUME.toFloat(),
            onChange = { actions.setVolume((it * MAX_VOLUME).roundToInt()) },
            color = DesktopColors.TextPrimary,
            description = "Volume",
            mark = 100f / MAX_VOLUME,
            hoverLabel = { "${(it * MAX_VOLUME).roundToInt()} %" },
            modifier = Modifier.width(104.dp)
        )
    }
}

/** A rounded button with a label: the labelled controls (40 dp), the messages (44 dp) and the end screen (48 dp). */
@Composable
internal fun PlayerPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    container: Color = PillIdle,
    hoverContainer: Color = DesktopColors.Outline,
    content: Color = Color.White,
    border: Color = Color.Transparent,
    height: Dp = 40.dp,
    showLabel: Boolean = true,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .desktopFocusRing(focused, height / 2)
            .height(height)
            .clip(shape)
            .background(if (hovered && enabled) hoverContainer else container)
            .border(1.5.dp, border, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(start = if (icon != null && showLabel) 14.dp else if (showLabel) 20.dp else 9.dp, end = if (showLabel) 18.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = label.takeIf { !showLabel }, tint = content, modifier = Modifier.size(22.dp))
        if (showLabel) {
            Text(label, color = content, fontSize = if (height >= 48.dp) 15.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
internal fun SkipIntroButton(onClick: () -> Unit, modifier: Modifier = Modifier) =
    PictureButton("Skip intro", tooltipText("Skip intro", "S"), onClick, modifier)

/** FEAT-018: offered over the end credits; [next] is the next episode's label. */
@Composable
internal fun NextEpisodePromptButton(next: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    PictureButton("Next episode", tooltipText("Next: $next", "N"), onClick, modifier)

@Composable
private fun PictureButton(label: String, tooltip: String, onClick: () -> Unit, modifier: Modifier) {
    WithTooltip(tooltip, modifier) {
        PlayerPill(
            label, onClick, icon = DesktopIcons.SkipNext, height = 48.dp,
            container = DesktopColors.Surface.copy(alpha = .92f), border = Color.White.copy(alpha = .55f)
        )
    }
}

@Composable
private fun TrackMenuButton(
    menu: PlayerMenu,
    label: String,
    icon: ImageVector,
    state: PlayerControlsState,
    actions: PlayerControlsActions,
    showLabel: Boolean,
    tracks: List<AudioTrackOption>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    MenuButton(menu, label, icon, state, actions, opensDown = false, width = 290.dp, padding = PaddingValues(8.dp), showLabel = showLabel) {
        tracks.forEach { track ->
            TrackRow(track, track.id == selected) { onSelect(track.id); actions.openMenu(null) }
        }
    }
}

/** A labelled button, light while its [menu] is open, and the menu that points at it. */
@Composable
private fun MenuButton(
    menu: PlayerMenu,
    label: String,
    icon: ImageVector,
    state: PlayerControlsState,
    actions: PlayerControlsActions,
    opensDown: Boolean,
    width: Dp,
    padding: PaddingValues,
    showLabel: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val open = state.menu == menu
    val light = DesktopColors.TextPrimary
    Box {
        PlayerPill(
            label, { actions.openMenu(if (open) null else menu) }, icon = icon, showLabel = showLabel,
            container = if (open) light else PillIdle,
            hoverContainer = if (open) light else DesktopColors.Outline,
            content = if (open) DesktopColors.Background else Color.White
        )
        if (open) MenuPopup(opensDown, width, padding, onClose = { actions.openMenu(null) }, content)
    }
}

/**
 * Puts a menu above or below its button, against the window's right margin, and tells its arrow ([onArrow], in the
 * menu's own px) where the button's middle is.
 */
internal class PlayerMenuPosition(
    private val opensDown: Boolean,
    private val gap: Int,
    private val margin: Int,
    private val onArrow: (Float) -> Unit = {}
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (windowSize.width - margin - popupContentSize.width).coerceAtLeast(0)
        val y = if (opensDown) anchorBounds.bottom + gap else anchorBounds.top - gap - popupContentSize.height
        onArrow(anchorBounds.center.x - x.toFloat())
        return IntOffset(x, y.coerceAtLeast(0))
    }
}

private val ArrowHeight = 8.dp

/** Up and Down move through the rows and Enter picks one; a click beside the menu closes it, Esc comes from the window. */
@Composable
private fun MenuPopup(opensDown: Boolean, width: Dp, padding: PaddingValues, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var arrowX by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val position = remember(opensDown, density) {
        with(density) { PlayerMenuPosition(opensDown, gap = 5.dp.roundToPx(), margin = 24.dp.roundToPx()) { arrowX = it } }
    }
    Popup(position, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        val focusManager = LocalFocusManager.current
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(
            Modifier
                .drawBehind { drawMenuPanel(arrowX, opensDown) }
                .padding(top = if (opensDown) ArrowHeight else 0.dp, bottom = if (opensDown) 0.dp else ArrowHeight)
                .width(width)
                .heightIn(max = 520.dp)
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Next)
                        Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Previous)
                        else -> false
                    }
                }
                .focusRequester(focus)
                .focusable()
                .verticalScroll(rememberScrollState())
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
    }
}

/** The menu's panel with the arrow in one outline, so the border has no seam. */
private fun DrawScope.drawMenuPanel(arrowX: Float, arrowOnTop: Boolean) {
    val arrow = ArrowHeight.toPx()
    val radius = 16.dp.toPx()
    val top = if (arrowOnTop) arrow else 0f
    val bottom = if (arrowOnTop) size.height else size.height - arrow
    val x = arrowX.coerceIn(radius + arrow, size.width - radius - arrow)
    val panel = Path().apply {
        addRoundRect(RoundRect(0f, top, size.width, bottom, CornerRadius(radius)))
    }
    val tip = Path().apply {
        val base = if (arrowOnTop) top + 1f else bottom - 1f
        moveTo(x - arrow, base)
        lineTo(x, if (arrowOnTop) 0f else size.height)
        lineTo(x + arrow, base)
        close()
    }
    val outline = Path().apply { op(panel, tip, PathOperation.Union) }
    drawPath(outline, DesktopColors.Surface)
    drawPath(outline, DesktopColors.Outline, style = Stroke(1.dp.toPx()))
}

/** A track: the language, then the format; the one that plays has a red bar and a check. */
@Composable
private fun TrackRow(track: AudioTrackOption, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val radius = DcTokens.Radius.CONTROL.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .desktopFocusRing(focused, radius)
            .background(
                if (selected) DesktopColors.SurfaceSelected else if (hovered) DesktopColors.SurfaceRaised else Color.Transparent,
                RoundedCornerShape(radius)
            )
            .drawBehind {
                if (selected) {
                    val inset = 8.dp.toPx()
                    drawRoundRect(
                        DesktopColors.Accent, Offset(0f, inset), Size(3.5.dp.toPx(), size.height - 2 * inset), CornerRadius(2.dp.toPx())
                    )
                }
            }
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .selectable(selected, interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                track.label, color = DesktopColors.TextPrimary, fontSize = 15.sp, lineHeight = 21.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            track.detail?.let {
                Text(it, color = DesktopColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) Icon(DesktopIcons.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

/** Details over the running video: what plays, from where, and the way to its page. */
@Composable
private fun DetailsContent(title: PlayerTitle, info: PlayerItemInfo?, onOpenPage: (() -> Unit)?) {
    title.eyebrow?.let { Text(it, color = DesktopColors.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp) }
    Text(title.title, color = DesktopColors.TextPrimary, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
    info?.overview?.let {
        Text(
            it, color = PlayerTextDim, fontSize = 14.sp, lineHeight = 21.sp, maxLines = 8, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        info?.videoLine?.let { DetailsLine("Video", it) }
        info?.source?.let { DetailsLine("Playing from", listOfNotNull(it, info.size).joinToString(" · ")) }
    }
    if (onOpenPage != null) {
        PlayerPill(
            if (title.code != null) "Open series page" else "Open film page", onOpenPage, icon = DesktopIcons.VideoLibrary,
            container = DesktopColors.SurfaceSelected, modifier = Modifier.padding(top = 12.dp)
        )
        Text("Stops the video. Your place is saved.", color = DesktopColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun DetailsLine(label: String, value: String) {
    Row {
        Text(label, color = DesktopColors.TextSecondary, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.width(102.dp))
        Text(value, color = DesktopColors.TextPrimary, fontSize = 14.sp, lineHeight = 21.sp)
    }
}

/**
 * Thin bar for seeking and volume: thicker on hover, with a thumb while hovered or dragged. Click or drag anywhere;
 * reports fractions 0–1 through [onChange], then [onChangeFinished] on release. [hoverLabel] names the point under
 * the mouse; [mark] is a small line on the bar.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ThinSlider(
    fraction: Float,
    onChange: (Float) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    onChangeFinished: () -> Unit = {},
    enabled: Boolean = true,
    color: Color = DesktopColors.Accent,
    barHeight: Dp = 4.dp,
    activeBarHeight: Dp = 6.dp,
    thumbSize: Dp = 14.dp,
    mark: Float? = null,
    hoverLabel: ((Float) -> String)? = null
) {
    // The gesture handlers outlive recompositions; always call the latest callbacks (they capture the duration).
    val change by rememberUpdatedState(onChange)
    val finished by rememberUpdatedState(onChangeFinished)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(1) }
    var mouseX by remember { mutableFloatStateOf(0f) }
    val active = enabled && (hovered || dragging)
    val height by animateDpAsState(if (active) activeBarHeight else barHeight)
    val thumbPx = with(LocalDensity.current) { thumbSize.toPx() }
    val current = fraction.coerceIn(0f, 1f)
    fun at(x: Float) = (x / widthPx).coerceIn(0f, 1f)

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .height(24.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .semantics { contentDescription = description; progressBarRangeInfo = ProgressBarRangeInfo(current, 0f..1f) }
            .hoverable(interaction, enabled)
            .onPointerEvent(PointerEventType.Move) { mouseX = it.changes.first().position.x }
            .onPointerEvent(PointerEventType.Enter) { mouseX = it.changes.first().position.x }
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { change(at(it.x)); finished() }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true; change(at(it.x)) },
                    onDragEnd = { dragging = false; finished() },
                    onDragCancel = { dragging = false; finished() }
                ) { pointer, _ -> pointer.consume(); change(at(pointer.position.x)) }
            }
    ) {
        Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(Color(0x4DFFFFFF)))
        Box(Modifier.fillMaxWidth(current).height(height).clip(RoundedCornerShape(50)).background(color))
        if (mark != null) {
            Box(Modifier.offset { IntOffset((mark * widthPx).roundToInt() - 1, 0) }.size(2.dp, 12.dp).background(PlayerTextDim, RoundedCornerShape(1.dp)))
        }
        if (active) {
            Box(
                Modifier
                    .offset { IntOffset((current * widthPx - thumbPx / 2).roundToInt(), 0) }
                    .size(thumbSize)
                    .background(color, CircleShape)
            )
            if (hoverLabel != null) {
                val point = at(mouseX)
                Box(Modifier.offset { IntOffset((point * widthPx).roundToInt() - 1, 0) }.size(2.dp, height + 6.dp).background(Color.White))
                HoverLabel(hoverLabel(point), centreX = point * widthPx, widthPx)
            }
        }
    }
}

/** A light bubble above the bar, centred on [centreX] but never past the bar's ends. Takes no room of its own. */
@Composable
private fun HoverLabel(text: String, centreX: Float, barWidth: Int) {
    Text(
        text,
        color = DesktopColors.Background,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .layout { measurable, _ ->
                val label = measurable.measure(Constraints())
                layout(0, 0) {
                    val x = (centreX - label.width / 2).coerceIn(0f, (barWidth - label.width).coerceAtLeast(0).toFloat())
                    label.place(x.roundToInt(), -label.height - 14.dp.roundToPx())
                }
            }
            .background(DesktopColors.TextPrimary, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    )
}
