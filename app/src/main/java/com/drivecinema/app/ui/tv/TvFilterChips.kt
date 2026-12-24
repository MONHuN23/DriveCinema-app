package com.drivecinema.app.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcContentTint
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.DcTintIcon
import com.drivecinema.app.ui.design.DcTintText
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.icons.AppIcons

/** One choice as a row of chips; [selectedFocus] goes on the [selected] one. */
@Composable
internal fun <T> TvFilterChips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    tag: String,
    selectedFocus: FocusRequester,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            key(option) {
                TvFilterChip(
                    label = label(option),
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    modifier = (if (option == selected) Modifier.focusRequester(selectedFocus) else Modifier)
                        .testTag("${tag}_${label(option)}")
                )
            }
        }
    }
}

/** A chip that reads over any backdrop (BUG-012): dark, or light when [selected]. [icon] goes after the words. */
@Composable
internal fun TvFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leadingIcon: ImageVector? = null,
    count: Int? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = DcControlColors(
        container = if (selected) DcColors.Text1 else DcColors.Surface2.copy(alpha = 0.92f),
        content = if (selected) DcColors.Ink else DcColors.Text1,
        focusedContainer = DcColors.Focus,
        focusedContent = DcColors.Text1
    )
    val tint = remember { DcContentTint() }
    Row(
        modifier = modifier
            .height(38.dp)
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(colors, DcTokens.Radius.PILL.dp, focusedScale = 1f, contentTint = tint, style = DcFocusStyle.ElevatedControl)
            )
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) DcTintIcon(leadingIcon, color = { tint.color(colors) }, modifier = Modifier.size(18.dp))
        val style = DcTheme.type.label.copy(fontSize = 14.sp, lineHeight = 20.sp)
        DcTintText(label, style, color = { tint.color(colors) }, modifier = Modifier.weight(1f, fill = false))
        if (count != null) DcTintText(count.toString(), style.copy(fontWeight = FontWeight.Medium), color = { tint.color(colors).copy(alpha = 0.75f) })
        if (icon != null) DcTintIcon(icon, color = { tint.color(colors) }, modifier = Modifier.size(18.dp))
    }
}

/**
 * All of a pill's choices in a card over the screen (FEAT-014). The focus starts on the [selected] one and stays
 * inside; OK picks, Back leaves it as it was.
 */
@Composable
internal fun <T> TvChoiceMenu(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 232.dp,
    /** Under the choices, after a line. */
    footer: (@Composable () -> Unit)? = null
) {
    TvMenu(onClose, modifier, title, width) { start ->
        options.forEach { option ->
            val isSelected = option == selected
            TvMenuRow(label(option), { onSelect(option) }, if (isSelected) Modifier.focusRequester(start) else Modifier, isSelected, Role.RadioButton)
        }
        if (footer != null) {
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(DcColors.Outline))
            footer()
        }
    }
}

/** A menu's card. Give [content]'s requester to the row the focus starts on; the arrows stay inside, Back runs [onClose]. */
@Composable
internal fun TvMenu(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    width: Dp = 232.dp,
    content: @Composable ColumnScope.(start: FocusRequester) -> Unit
) {
    val start = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { runCatching { start.requestFocus() } }
    Column(
        modifier
            .width(width)
            .shadow(24.dp, RoundedCornerShape(16.dp))
            .background(DcColors.Surface2, RoundedCornerShape(16.dp))
            .border(1.dp, DcColors.Outline, RoundedCornerShape(16.dp))
            .focusProperties { onExit = { if (requestedFocusDirection in Arrows) cancelFocusChange() } }
            .focusGroup()
            .padding(8.dp)
            .testTag("tv_choice_menu")
    ) {
        if (title != null) Text(title, style = DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        // Many lists: the rows scroll under the title.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { content(start) }
    }
}

/** One line of a [TvMenu]; [selected] puts a check at its end. */
@Composable
internal fun TvMenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    role: Role = Role.Button,
    icon: ImageVector? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(
                    DcControlColors(Color.Transparent, DcColors.Text1, DcColors.Focus, DcColors.Text1), 10.dp,
                    focusedScale = 1f, recolorContent = false, style = DcFocusStyle.ElevatedPill
                )
            )
            .clickable(interactionSource, indication = null, role = role, onClick = onClick)
            .semantics { this.selected = selected }
            .testTag("tv_choice_$label")
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(20.dp))
        Text(label, style = DcTheme.type.label, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (selected) Icon(AppIcons.Check, contentDescription = null, tint = DcColors.Success, modifier = Modifier.size(22.dp))
    }
}

private val Arrows = setOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down)
