package com.drivecinema.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.player.PlayerItemInfo
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.app.core.player.TrackLabels
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.design.drawAccentBar
import com.drivecinema.app.ui.icons.AppIcons

/** The menu that is open in the player. */
enum class PlayerMenuKind { SUBTITLES, AUDIO, DETAILS }

/** The button a menu belongs to: it gets the focus back when the menu closes, and the menu's arrow points at it. */
@Stable
class PlayerMenuAnchor {
    val focus = FocusRequester()
    /** The button's middle, measured from the screen's right edge, in px. */
    var centreFromEnd by mutableStateOf<Float?>(null)
        private set

    fun positionModifier(): Modifier = Modifier.onGloballyPositioned {
        centreFromEnd = it.findRootCoordinates().size.width - it.boundsInRoot().center.x
    }
}

@Composable
fun rememberPlayerMenuAnchors(): Map<PlayerMenuKind, PlayerMenuAnchor> =
    remember { PlayerMenuKind.entries.associateWith { PlayerMenuAnchor() } }

/** One row of a track menu: the language, then the format; [selected] is the track that plays. */
data class TrackChoice(val title: String, val supporting: String?, val selected: Boolean, val enabled: Boolean = true)

object TrackChoices {

    const val UNSUPPORTED = "Not supported on this device"

    /** One row per audio track; only the playing one is selected; a track the device can't play is disabled. */
    fun audio(tracks: List<AudioTrackInfo>): List<TrackChoice> {
        val playing = AudioTrackHelper.playingTrack(tracks)
        return tracks.map { track ->
            TrackChoice(
                title = track.languageDisplay,
                supporting = if (track.isSupported) track.formatDisplay else listOfNotNull(track.formatDisplay, UNSUPPORTED).joinToString(" · "),
                selected = track == playing,
                enabled = track.isSupported
            )
        }
    }

    /** "Off" first (selected while no subtitle shows), then each subtitle track inside the file (K.1). */
    fun subtitles(tracks: List<SubtitleTrackInfo>, isOff: Boolean): List<TrackChoice> =
        listOf(TrackChoice(TrackLabels.OFF, null, selected = isOff)) +
            tracks.map { TrackChoice(it.title, it.details, selected = !isOff && it.isSelected) }
}

@Composable
fun AudioMenu(tracks: List<AudioTrackInfo>, onTrackSelected: (AudioTrackInfo) -> Unit, onClose: () -> Unit, anchor: PlayerMenuAnchor? = null) {
    TrackMenu(
        kind = PlayerMenuKind.AUDIO,
        choices = TrackChoices.audio(tracks),
        onChoose = { index -> onTrackSelected(tracks[index]) },
        onClose = onClose,
        anchor = anchor
    )
}

@Composable
fun SubtitleMenu(
    tracks: List<SubtitleTrackInfo>,
    isOff: Boolean,
    onTrackSelected: (SubtitleTrackInfo) -> Unit,
    onOff: () -> Unit,
    onClose: () -> Unit,
    anchor: PlayerMenuAnchor? = null
) {
    TrackMenu(
        kind = PlayerMenuKind.SUBTITLES,
        choices = TrackChoices.subtitles(tracks, isOff),
        onChoose = { index -> if (index == 0) onOff() else onTrackSelected(tracks[index - 1]) },
        onClose = onClose,
        anchor = anchor
    )
}

/** The remote starts on the current choice (TV); OK or a tap picks a row and closes the menu. */
@Composable
private fun TrackMenu(
    kind: PlayerMenuKind,
    choices: List<TrackChoice>,
    onChoose: (index: Int) -> Unit,
    onClose: () -> Unit,
    anchor: PlayerMenuAnchor?
) {
    val focusIndex = choices.indexOfFirst { it.selected && it.enabled }.takeIf { it >= 0 } ?: choices.indexOfFirst { it.enabled }
    PlayerMenuPopup(kind, anchor, onClose, hasFocusTarget = focusIndex >= 0, padding = PaddingValues(horizontal = 8.dp, vertical = DcFocusRoom), rowGap = 2.dp) { initialFocus ->
        choices.forEachIndexed { index, choice ->
            TrackRow(
                choice,
                onClick = { onChoose(index); onClose() },
                modifier = Modifier
                    .then(if (index == focusIndex) Modifier.focusRequester(initialFocus) else Modifier)
                    .testTag("track_choice_$index")
            )
        }
    }
}

/** Details over the running video: what plays, and the way to its page. */
@Composable
fun DetailsMenu(title: PlayerTitle, info: PlayerItemInfo?, onOpenPage: () -> Unit, onClose: () -> Unit, anchor: PlayerMenuAnchor? = null) {
    val isTv = DcTheme.formFactor.isTv
    val type = DcTheme.type
    PlayerMenuPopup(PlayerMenuKind.DETAILS, anchor, onClose, hasFocusTarget = true, padding = PaddingValues(if (isTv) 20.dp else 16.dp), rowGap = 0.dp) { initialFocus ->
        if (isTv) title.eyebrow?.let { Text(it, style = type.caption, color = DcColors.Text2) }
        Text(title.title, style = type.title.copy(fontWeight = FontWeight.Bold), color = DcColors.Text1)
        info?.overview?.let {
            Text(
                it,
                style = if (isTv) type.caption.copy(lineHeight = 21.sp) else type.body.copy(fontSize = 13.sp),
                color = PlayerTextDim,
                maxLines = if (isTv) 6 else 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (isTv) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                info?.videoLine?.let { DetailsLine("Video", it) }
                info?.source?.let { DetailsLine("Playing from", listOfNotNull(it, info.size).joinToString(" · ")) }
            }
        } else {
            info?.shortLine?.let { Text(it, style = type.caption, color = DcColors.Text2, modifier = Modifier.padding(top = 12.dp)) }
        }
        DcButton(
            text = if (title.code != null) "Open series page" else "Open film page",
            icon = AppIcons.VideoLibrary,
            kind = DcButtonKind.Secondary,
            onClick = onOpenPage,
            growFromStart = true,
            modifier = Modifier.padding(top = 14.dp).focusRequester(initialFocus).testTag("player_open_page_button")
        )
        if (isTv) Text("Stops the video. Your place is saved.", style = type.caption, color = DcColors.Text2, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun DetailsLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(label, style = DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.width(86.dp))
        Text(value, style = DcTheme.type.caption, color = DcColors.Text1)
    }
}

/** Where a menu opens: under the buttons at the top, or above the TV's bottom row. */
private class MenuPlace(val width: Dp, val end: Dp, val edge: Dp, val fromBottom: Boolean = false)

@Composable
private fun menuPlace(kind: PlayerMenuKind): MenuPlace {
    val isDetails = kind == PlayerMenuKind.DETAILS
    return when (playerLayout()) {
        PlayerLayout.TV -> if (isDetails) MenuPlace(380.dp, end = 48.dp, edge = 89.dp) else MenuPlace(310.dp, end = 48.dp, edge = 107.dp, fromBottom = true)
        PlayerLayout.LANDSCAPE -> MenuPlace(276.dp, end = 36.dp, edge = 65.dp)
        PlayerLayout.PORTRAIT -> MenuPlace(if (isDetails) 330.dp else 290.dp, end = 12.dp, edge = 73.dp)
    }
}

/** How much of the picture's right side the open menu takes, so the subtitle can keep clear of it; none upright. */
@Composable
internal fun menuInset(kind: PlayerMenuKind?): Dp {
    if (kind == null || playerLayout() == PlayerLayout.PORTRAIT) return 0.dp
    return menuPlace(kind).let { it.width + it.end + 12.dp }
}

/**
 * FEAT-009: a small menu that opens from its own button and points at it, over the running video. A tap beside it
 * closes it. Back is handled by the player ([MinimalPlayerView] and `PlayerActivity`). Focus can't leave it while open.
 */
@Composable
private fun PlayerMenuPopup(
    kind: PlayerMenuKind,
    anchor: PlayerMenuAnchor?,
    onClose: () -> Unit,
    hasFocusTarget: Boolean,
    padding: PaddingValues,
    rowGap: Dp,
    content: @Composable ColumnScope.(initialFocus: FocusRequester) -> Unit
) {
    val place = menuPlace(kind)
    val initialFocus = remember { FocusRequester() }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(DcTokens.Focus.ANIMATION_MS)) }
    if (DcTheme.formFactor.isTv && hasFocusTarget) {
        LaunchedEffect(Unit) {
            for (attempt in 1..5) {
                withFrameNanos { }
                if (runCatching { initialFocus.requestFocus() }.getOrDefault(false)) break
            }
        }
    }
    DcFocusRoomScrolling {
        Box(
            Modifier
                .fillMaxSize()
                .testTag("player_menu_scrim")
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
                .then(if (place.fromBottom) Modifier else Modifier.statusBarsPadding())
                .graphicsLayer { alpha = shown.value }
        ) {
            val corner = if (place.fromBottom) Alignment.BottomEnd else Alignment.TopEnd
            val shape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .align(corner)
                    .padding(end = place.end)
                    .then(if (place.fromBottom) Modifier.padding(bottom = place.edge, top = 27.dp) else Modifier.padding(top = place.edge, bottom = 16.dp))
                    .width(place.width)
                    .background(DcColors.Surface1, shape)
                    .border(1.dp, DcColors.Outline, shape)
                    .testTag("player_menu")
                    // Taps on the menu itself don't reach the scrim (which closes it).
                    .pointerInput(Unit) { detectTapGestures { } }
                    .focusProperties { onExit = { cancelFocusChange() } }
                    .focusGroup()
                    .verticalScroll(rememberScrollState())
                    // Room inside the scroll, so the first and last rows' focus isn't cut off (TV photos, 2026-10-29).
                    .padding(padding),
                verticalArrangement = Arrangement.spacedBy(rowGap)
            ) { content(initialFocus) }

            val centre = anchor?.centreFromEnd?.let { with(LocalDensity.current) { it.toDp() } }
            if (centre != null) {
                MenuArrow(
                    down = place.fromBottom,
                    Modifier.align(corner).offset(
                        x = -(centre.coerceIn(place.end + 24.dp, place.end + place.width - 24.dp) - ArrowWidth / 2),
                        y = if (place.fromBottom) -(place.edge - ArrowHeight + 1.dp) else place.edge - ArrowHeight + 1.dp
                    )
                )
            }
        }
    }
}

private val ArrowWidth = 18.dp
private val ArrowHeight = 9.dp

/** Covers a gap in the menu's border and draws its two edges on. */
@Composable
private fun MenuArrow(down: Boolean, modifier: Modifier) {
    Canvas(modifier.size(ArrowWidth, ArrowHeight)) {
        val base = if (down) 0f else size.height
        val tip = Offset(size.width / 2, if (down) size.height else 0f)
        drawPath(
            Path().apply {
                moveTo(0f, base)
                lineTo(tip.x, tip.y)
                lineTo(size.width, base)
                close()
            },
            DcColors.Surface1
        )
        drawLine(DcColors.Outline, Offset(0f, base), tip, 1.dp.toPx())
        drawLine(DcColors.Outline, tip, Offset(size.width, base), 1.dp.toPx())
    }
}

/** A track: the one that plays has a red bar and a check. Role RadioButton, so the chosen state is announced. */
@Composable
private fun TrackRow(choice: TrackChoice, onClick: () -> Unit, modifier: Modifier) {
    val isTv = DcTheme.formFactor.isTv
    val container = if (choice.selected) DcColors.Surface3 else Color.Transparent
    val interactionSource = remember { MutableInteractionSource() }
    val alpha = if (choice.enabled) 1f else DcTokens.DISABLED_ALPHA
    val supportingStyle: TextStyle = if (isTv) DcTheme.type.caption else DcTheme.type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(
                    DcControlColors(container, DcColors.Text1, container, DcColors.Text1), DcTokens.Radius.CONTROL.dp,
                    focusedScale = 1f, style = DcFocusStyle.ElevatedControl
                )
            )
            .drawBehind { if (choice.selected) drawAccentBar(DcColors.Brand) }
            .selectable(
                selected = choice.selected,
                interactionSource = interactionSource,
                indication = null,
                enabled = choice.enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
            .heightIn(min = if (isTv) 56.dp else 52.dp)
            .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                choice.title,
                style = DcTheme.type.rowTitle.copy(fontWeight = if (choice.selected) FontWeight.SemiBold else FontWeight.Medium),
                color = DcColors.Text1.copy(alpha = alpha),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            choice.supporting?.let { Text(it, style = supportingStyle, color = DcColors.Text2.copy(alpha = alpha)) }
        }
        if (choice.selected) Icon(AppIcons.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
