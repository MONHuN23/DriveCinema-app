package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlinx.coroutines.delay

// FEAT-011: what the naming helper and the Naming check share.

/** A few choices in one pill, the chosen one white. */
@Composable
fun <T> DesktopSegmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    container: Color = DesktopColors.SurfaceRaised
) {
    Row(modifier.background(container, CircleShape).padding(4.dp).selectableGroup()) {
        options.forEach { option -> ChoicePill(label(option), option == selected, { onSelect(option) }, height = height - 8.dp, container = Color.Transparent) }
    }
}

/** One choice of several, white when it is the chosen one; [note] is a quieter word after [text]. */
@Composable
fun ChoicePill(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    container: Color = DesktopColors.SurfaceRaised,
    icon: ImageVector? = null,
    note: String? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val content = if (isSelected) DesktopColors.Background else DesktopColors.TextPrimary
    Row(
        modifier
            .height(height)
            .desktopFocusRing(focused, height / 2)
            .background(if (isSelected) Color.White else if (hovered) DesktopColors.SurfaceSelected else container, CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics { selected = isSelected }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(text, style = DesktopType.label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (note != null) Text(note, style = DesktopType.body, color = content.copy(alpha = 0.8f), maxLines = 1)
    }
}

/** Counts the presses, and is back at 0 two seconds after the last one: how long "Copied" stays. */
@Composable
private fun rememberCopied(key: Any?): Pair<Boolean, () -> Unit> {
    var presses by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(presses) {
        if (presses > 0) {
            delay(2_000)
            presses = 0
        }
    }
    return (presses > 0) to { presses++ }
}

/** Copies [text]; green "Copied" for two seconds. [what] names it for a screen reader. */
@Composable
fun CopyButton(
    text: String,
    onCopy: (String) -> Unit,
    label: String = NamingTexts.COPY,
    what: String = text,
    kind: DcButtonKind = DcButtonKind.Primary,
    small: Boolean = false,
    large: Boolean = false,
    enabled: Boolean = true
) {
    val (copied, press) = rememberCopied(text)
    DesktopButton(
        if (copied) NamingTexts.COPIED else label,
        onClick = { onCopy(text); press() },
        kind = kind,
        icon = if (copied) DesktopIcons.Check else DesktopIcons.ContentCopy,
        small = small,
        large = large,
        enabled = enabled,
        done = copied,
        description = if (copied) "${NamingTexts.COPIED} $what" else "Copy $what"
    )
}

/** The round copy button at the end of a row. */
@Composable
fun CopyIconButton(text: String, onCopy: (String) -> Unit) {
    val (copied, press) = rememberCopied(text)
    IconActionButton(
        if (copied) DesktopIcons.Check else DesktopIcons.ContentCopy,
        tooltip = if (copied) NamingTexts.COPIED else "Copy $text",
        onClick = { onCopy(text); press() },
        size = 40.dp,
        iconSize = 18.dp,
        tint = if (copied) DesktopColors.Success else DesktopColors.TextPrimary,
        background = DesktopColors.SurfaceRaised
    )
}

@Composable
fun NamingPoster(posterPath: String?, width: Dp, modifier: Modifier = Modifier) {
    RemoteImage(
        TmdbImages.poster(posterPath),
        contentDescription = null,
        modifier = modifier.width(width).aspectRatio(2f / 3f).clip(RoundedCornerShape(if (width > 60.dp) DcTokens.Radius.CONTROL.dp else DcTokens.Radius.TAG.dp))
    )
}

@Composable
fun NamingLoading() {
    Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(color = DesktopColors.TextSecondary, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        Text(NamingTexts.LOADING, style = DesktopType.body, color = DesktopColors.TextSecondary)
    }
}
