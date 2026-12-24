package com.drivecinema.desktop.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.ui.DesktopColors
import com.drivecinema.desktop.ui.DesktopIcons
import com.drivecinema.desktop.ui.DesktopType
import com.drivecinema.desktop.ui.IconActionButton
import com.drivecinema.desktop.ui.boldParts

/** A desktop control's fill and content colour in its current state. */
@Immutable
data class DesktopControlColors(val container: Color, val content: Color)

/**
 * A desktop button's colours: the page's one main action is white (FEAT-011), never brand red. Hovering lifts it one
 * step; a disabled filled button keeps a quiet shape and its content at 38 %.
 */
fun desktopButtonColors(kind: DcButtonKind, hovered: Boolean, enabled: Boolean = true): DesktopControlColors {
    if (!enabled) {
        val filled = kind == DcButtonKind.Primary || kind == DcButtonKind.Secondary
        return DesktopControlColors(
            container = if (filled) DesktopColors.SurfaceRaised else Color.Transparent,
            content = DesktopColors.TextPrimary.copy(alpha = DcTokens.DISABLED_ALPHA)
        )
    }
    return when (kind) {
        DcButtonKind.Primary -> DesktopControlColors(
            if (hovered) lerp(Color.White, Color.Black, 0.12f) else Color.White,
            DesktopColors.Background
        )
        DcButtonKind.Secondary -> DesktopControlColors(
            if (hovered) DesktopColors.SurfaceSelected else DesktopColors.SurfaceRaised,
            DesktopColors.TextPrimary
        )
        DcButtonKind.Tertiary -> DesktopControlColors(
            if (hovered) DesktopColors.SurfaceRaised else Color.Transparent,
            DesktopColors.TextPrimary
        )
        DcButtonKind.Destructive -> DesktopControlColors(
            if (hovered) DesktopColors.DangerContainer else Color.Transparent,
            DesktopColors.Danger
        )
    }
}

/** A banner's background and icon colour; information is never brand red. */
fun desktopBannerColors(kind: DcBannerKind): DesktopControlColors = when (kind) {
    DcBannerKind.Info -> DesktopControlColors(DesktopColors.Surface, DesktopColors.TextSecondary)
    DcBannerKind.Warning -> DesktopControlColors(DesktopColors.Surface, DesktopColors.Warning)
    DcBannerKind.Error -> DesktopControlColors(DesktopColors.DangerContainer, DesktopColors.Danger)
}

/** A status chip's background and text colour. */
fun desktopStatusColors(kind: DcStatusKind): DesktopControlColors = when (kind) {
    DcStatusKind.Success -> DesktopControlColors(DesktopColors.Success.copy(alpha = 0.14f), DesktopColors.Success)
    DcStatusKind.Warning -> DesktopControlColors(DesktopColors.Warning.copy(alpha = 0.12f), DesktopColors.Warning)
    DcStatusKind.Neutral -> DesktopControlColors(DesktopColors.SurfaceSelected, DesktopColors.TextSecondary)
    DcStatusKind.Brand -> DesktopControlColors(DesktopColors.AccentContainer, DesktopColors.TextPrimary)
}

/** Keyboard focus: a white ring with a small gap around the control (design §3.5). */
fun Modifier.desktopFocusRing(focused: Boolean, cornerRadius: Dp): Modifier = drawWithContent {
    drawContent()
    if (focused) {
        val ring = DcTokens.Focus.RING_WIDTH.dp.toPx()
        val outset = DcTokens.Focus.RING_GAP.dp.toPx() + ring / 2
        drawRoundRect(
            color = DesktopColors.FocusRing,
            topLeft = Offset(-outset, -outset),
            size = Size(size.width + 2 * outset, size.height + 2 * outset),
            cornerRadius = CornerRadius(cornerRadius.toPx() + outset),
            style = Stroke(ring)
        )
    }
}

/**
 * The desktop's button, a pill 40 dp high ([small] 36, [large] 48): hover, a keyboard focus ring; [outlined] draws a
 * thin edge round a text-only one; while [loading] it ignores clicks.
 */
@Composable
fun DesktopButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: DcButtonKind = DcButtonKind.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    small: Boolean = false,
    large: Boolean = false,
    outlined: Boolean = false,
    /** Brand red: only what starts a video on the browsing pages (FEAT-013). */
    plays: Boolean = false,
    /** A secondary button one step lighter: it stands on a picture or a card. */
    raised: Boolean = false,
    /** Just done ("Copied"): green. */
    done: Boolean = false,
    /** A text button that steps back until the pointer is on it. */
    quiet: Boolean = false,
    /** For a screen reader, when [text] alone doesn't say what it is about ("Copy"). */
    description: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val colors = when {
        done -> desktopStatusColors(DcStatusKind.Success)
        plays -> DesktopControlColors(if (hovered) lerp(DesktopColors.Accent, Color.White, 0.12f) else DesktopColors.Accent, Color.White)
        quiet -> desktopButtonColors(DcButtonKind.Tertiary, hovered, enabled).let { if (hovered) it else it.copy(content = DesktopColors.TextSecondary) }
        raised -> DesktopControlColors(if (hovered) DesktopColors.Outline else DesktopColors.SurfaceSelected, DesktopColors.TextPrimary)
        else -> desktopButtonColors(kind, hovered, enabled)
    }
    val height = when {
        small -> DcTokens.DESKTOP.smallButtonHeight.dp
        large -> 48.dp
        else -> DcTokens.DESKTOP.buttonHeight.dp
    }
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = height)
            .desktopFocusRing(focused, height / 2)
            .background(colors.container, CircleShape)
            .then(if (outlined) Modifier.border(1.dp, DesktopColors.Outline, CircleShape) else Modifier)
            .hoverable(interactionSource, enabled)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = { if (!loading) onClick() }
            )
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = if (large) 20.dp else if (small) 14.dp else 17.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        if (loading) {
            CircularProgressIndicator(color = colors.content, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.content, modifier = Modifier.size(if (large) 20.dp else 18.dp))
        }
        Text(
            text,
            style = if (large) DesktopType.label.copy(fontSize = 16.sp) else DesktopType.label,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** A group of rows on Surface 1; separate rows with [DesktopGroupDivider]. */
@Composable
fun DesktopGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DesktopColors.Surface, RoundedCornerShape(DcTokens.Radius.CARD.dp)),
        content = content
    )
}

/** Between two rows; it starts under the row's text ([DesktopListRow]'s icon, or its larger tile at 78 dp). */
@Composable
fun DesktopGroupDivider(startInset: Dp = 58.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(1.dp)
            .background(DesktopColors.Divider)
    )
}

/**
 * A row in a [DesktopGroup]: optional icon (on a rounded [tile] for things such as folders), title, optional supporting
 * text ([mono] for a path), trailing actions. With [onClick] the whole row is clickable and lights up on hover.
 */
@Composable
fun DesktopListRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: ImageVector? = null,
    tile: Boolean = false,
    mono: Boolean = false,
    minHeight: Dp = 64.dp,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val radius = DcTokens.Radius.CARD.dp
    val clickModifier = if (onClick != null) {
        Modifier
            .desktopFocusRing(focused, radius)
            .background(if (hovered) DesktopColors.SurfaceRaised else Color.Transparent, RoundedCornerShape(radius))
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .then(clickModifier)
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (icon != null && tile) DesktopIconTile(icon)
        else if (icon != null) Icon(icon, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = DesktopType.rowTitle, color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (supporting != null) {
                Text(
                    supporting,
                    style = if (mono) DesktopType.supporting.copy(fontFamily = FontFamily.Monospace) else DesktopType.supporting,
                    color = DesktopColors.TextSecondary
                )
            }
        }
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), content = trailing)
        }
    }
}

/** An icon on a rounded square: a folder, a device. */
@Composable
fun DesktopIconTile(
    icon: ImageVector,
    size: Dp = 44.dp,
    tint: Color = DesktopColors.TextPrimary,
    container: Color = DesktopColors.SurfaceSelected
) {
    Box(Modifier.size(size).background(container, RoundedCornerShape(size * 0.27f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.52f))
    }
}

/**
 * A row in a single-choice menu (P.8: the player's audio and subtitle tracks): a check in front of the chosen one on
 * Surface 3; hover one step up; the keyboard focus ring. Role RadioButton.
 */
@Composable
fun DesktopChoiceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val radius = DcTokens.Radius.CONTROL.dp
    val container = when {
        hovered -> DesktopColors.SurfaceRaised
        selected -> DesktopColors.SurfaceSelected
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .desktopFocusRing(focused, radius)
            .background(container, RoundedCornerShape(radius))
            .hoverable(interactionSource)
            .selectable(selected = selected, interactionSource = interactionSource, indication = null, role = Role.RadioButton, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .heightIn(min = DcTokens.DESKTOP.buttonHeight.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(DesktopIcons.Check, contentDescription = "Selected", tint = DesktopColors.TextPrimary, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = DesktopType.rowTitle, color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (supporting != null) {
                Text(supporting, style = DesktopType.caption, color = DesktopColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A row with an on/off switch; a click anywhere on the row or Space flips it once. */
@Composable
fun DesktopSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val alpha = if (enabled) 1f else DcTokens.DISABLED_ALPHA
    Row(
        modifier = modifier
            .desktopFocusRing(focused, DcTokens.Radius.CARD.dp)
            .toggleable(checked, interactionSource, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = DesktopColors.TextSecondary.copy(alpha = alpha), modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = DesktopType.rowTitle, color = DesktopColors.TextPrimary.copy(alpha = alpha))
            if (supporting != null) {
                Text(supporting, style = DesktopType.supporting, color = DesktopColors.TextSecondary.copy(alpha = alpha))
            }
        }
        DesktopSwitchTrack(checked)
    }
}

/** The switch itself, drawn only: the row around it takes the click. */
@Composable
fun DesktopSwitchTrack(checked: Boolean) {
    Box(
        Modifier
            .size(width = 46.dp, height = 28.dp)
            .background(if (checked) DesktopColors.Accent else DesktopColors.SurfaceSelected, RoundedCornerShape(14.dp))
            .padding(4.dp)
    ) {
        Box(
            Modifier
                .offset(x = if (checked) 18.dp else 0.dp)
                .size(20.dp)
                .background(if (checked) Color.White else Color(0xFFC8CBD0), CircleShape)
        )
    }
}

/** A note in a page: icon and text that says what to do; words to press are between asterisks. */
@Composable
fun DesktopBanner(text: String, modifier: Modifier = Modifier, kind: DcBannerKind = DcBannerKind.Info) {
    val colors = desktopBannerColors(kind)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.container, RoundedCornerShape(DcTokens.Radius.CARD.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            if (kind == DcBannerKind.Info) DesktopIcons.Info else DesktopIcons.Warning,
            contentDescription = null,
            tint = colors.content,
            modifier = Modifier.size(20.dp)
        )
        Text(boldParts(text), style = DesktopType.body, color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f))
    }
}

/** A small tinted pill: "64 videos", "Done", "Needs review"; a warning brings its icon. */
@Composable
fun DesktopStatusChip(
    text: String,
    modifier: Modifier = Modifier,
    kind: DcStatusKind = DcStatusKind.Neutral,
    icon: ImageVector? = DesktopIcons.Warning.takeIf { kind == DcStatusKind.Warning }
) {
    val colors = desktopStatusColors(kind)
    Row(
        modifier = modifier
            .background(colors.container, CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = colors.content, modifier = Modifier.size(15.dp))
        Text(
            text,
            style = DesktopType.supporting.copy(fontWeight = FontWeight.Medium),
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** A dot and a few words on the state of a connection: "Drive connected", "Reachable at home". */
@Composable
fun DesktopStatusLine(text: String, color: Color = DesktopColors.Success, dot: Color = DesktopColors.SuccessDot) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Text(text, style = DesktopType.supporting, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Task P.6: one entry of a side list (the settings shell, the Help Center's topics): lit on hover, filled when it is
 * the page shown, the keyboard focus ring when tabbed to.
 */
@Composable
fun DesktopSideItem(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val radius = DcTokens.Radius.CONTROL.dp
    val content = when {
        !enabled -> DesktopColors.TextTertiary
        isSelected -> DesktopColors.TextPrimary
        else -> DesktopColors.TextSecondary
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .desktopFocusRing(focused, radius)
            .background(
                when {
                    isSelected -> DesktopColors.SurfaceSelected
                    hovered && enabled -> DesktopColors.SurfaceRaised
                    else -> Color.Transparent
                },
                RoundedCornerShape(radius)
            )
            .hoverable(interactionSource, enabled)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics { selected = isSelected }
            .drawBehind {
                if (isSelected) drawRoundRect(
                    DesktopColors.Accent,
                    topLeft = Offset(0f, 10.dp.toPx()),
                    size = Size(3.5.dp.toPx(), size.height - 20.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx())
                )
            }
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(
            label,
            style = DesktopType.label.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Pop-ups on screen now (menus, dialogs). The window sees Esc before they do, so while one is open it leaves the key
 * to it instead of going back a page.
 */
object DesktopPopups {
    private var count by mutableIntStateOf(0)
    val isOpen: Boolean get() = count > 0

    /** Call inside a pop-up's content. */
    @Composable
    fun Track() {
        DisposableEffect(Unit) {
            count++
            onDispose { count-- }
        }
    }
}

/** What a row's "More" menu offers. */
class DesktopMenuItem(val label: String, val destructive: Boolean = false, val onClick: () -> Unit)

/** The three dots at the end of a row and their menu; [what] names the row for a screen reader ("More for Films"). */
@Composable
fun DesktopMoreButton(what: String, items: List<DesktopMenuItem>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconActionButton(DesktopIcons.MoreVert, "More for $what", onClick = { open = true }, size = 40.dp, iconSize = 20.dp, tint = DesktopColors.TextPrimary)
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(DcTokens.Radius.CARD.dp),
            containerColor = DesktopColors.SurfaceRaised
        ) {
            DesktopPopups.Track()
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.label, style = DesktopType.label, color = if (item.destructive) DesktopColors.Danger else DesktopColors.TextPrimary) },
                    onClick = { open = false; item.onClick() },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                )
            }
        }
    }
}

/**
 * Task P.6 (decision D-P2): a question before something that can't be undone in one click (removing a folder, a
 * device, a PC, or write access). The confirm button is red text when [destructive].
 */
@Composable
fun DesktopConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
    /** Something to know first, in amber. */
    note: String? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DesktopColors.Surface,
        titleContentColor = DesktopColors.TextPrimary,
        textContentColor = DesktopColors.TextSecondary,
        shape = RoundedCornerShape(DcTokens.Radius.SHEET.dp),
        title = { DesktopPopups.Track(); Text(title, style = DesktopType.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text, style = DesktopType.body)
                if (note != null) Text(note, style = DesktopType.body, color = DesktopColors.Warning)
            }
        },
        confirmButton = {
            DesktopButton(confirmLabel, onClick = onConfirm, kind = if (destructive) DcButtonKind.Destructive else DcButtonKind.Primary)
        },
        dismissButton = { DesktopButton("Cancel", onClick = onDismiss, kind = DcButtonKind.Secondary) }
    )
}

/** Task P.6: a section title, an optional line under it, and its actions on the right ("Queue" · Clear finished). */
@Composable
fun DesktopSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 28.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = DesktopType.title, color = DesktopColors.TextPrimary)
            if (supporting != null) Text(supporting, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
        }
        actions()
    }
}

/**
 * A search field with its [hint] inside while empty (FEAT-011, FEAT-012). Enter runs [onEnter]; [trailing] (a spinner)
 * takes the place of the button that empties it.
 */
@Composable
fun DesktopSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    height: Dp = 52.dp,
    onEnter: (() -> Unit)? = null,
    icon: ImageVector? = DesktopIcons.Search,
    isWrong: Boolean = false,
    trailing: (@Composable () -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // The search page's own field is a large pill (FEAT-013).
    val shape = RoundedCornerShape(if (height >= 60.dp) height / 2 else DcTokens.Radius.CARD.dp)
    val style = DesktopType.lead.copy(fontSize = if (height < 50.dp) 15.sp else if (height >= 60.dp) 22.sp else if (height > 54.dp) 17.sp else 16.sp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        interactionSource = interaction,
        textStyle = style.copy(color = DesktopColors.TextPrimary),
        cursorBrush = SolidColor(DesktopColors.TextPrimary),
        modifier = modifier
            .semantics { contentDescription = hint }
            .onPreviewKeyEvent { event ->
                val enter = onEnter != null && event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)
                if (enter) onEnter?.invoke()
                enter
            },
        decorationBox = { field ->
            Row(
                Modifier
                    .height(height)
                    .background(DesktopColors.Surface, shape)
                    .border(1.5.dp, if (isWrong) DesktopColors.Warning else if (focused) DesktopColors.FocusRing else DesktopColors.Outline, shape)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (icon != null) Icon(icon, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(22.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(hint, style = style, color = DesktopColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (trailing != null) {
                    trailing()
                } else if (value.isNotEmpty()) {
                    IconActionButton(DesktopIcons.Close, "Clear search", onClick = { onValueChange("") }, size = 32.dp, iconSize = 18.dp, tint = DesktopColors.TextSecondary)
                }
            }
        }
    )
}
