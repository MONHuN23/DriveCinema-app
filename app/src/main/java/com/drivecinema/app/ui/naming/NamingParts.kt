package com.drivecinema.app.ui.naming

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.naming.NamePart
import com.drivecinema.app.core.naming.NameParts
import com.drivecinema.app.core.naming.NamingSearchKind
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.icons.AppIcons
import kotlinx.coroutines.delay

// FEAT-011: what the naming helper and the Naming check share on the phone and the TV.

private val NameKeyBlue = Color(0xFF8AB4FF)
internal val FolderYellow = Color(0xFFD9B45B)

/** A file or folder name with the year or the episode number in blue ([NameParts]). */
internal fun coloredName(name: String): AnnotatedString = buildAnnotatedString {
    NameParts.of(name).forEach { part ->
        withStyle(
            when (part.kind) {
                NamePart.Kind.TITLE -> SpanStyle(Color.White, fontWeight = FontWeight.Medium)
                NamePart.Kind.KEY -> SpanStyle(NameKeyBlue, fontWeight = FontWeight.SemiBold)
                NamePart.Kind.PATH, NamePart.Kind.FILE_TYPE -> SpanStyle(DcColors.Text3)
            }
        ) { append(part.text) }
    }
}

/** A name to use, at the size [style] gives. */
@Composable
internal fun NamingName(name: String, modifier: Modifier = Modifier, style: TextStyle = DcTheme.type.body) {
    Text(coloredName(name), style = style, modifier = modifier)
}

private val rowColors = DcControlColors(Color.Transparent, DcColors.Text1, DcColors.Surface3, DcColors.Text1)

/**
 * One line of the naming screens. With [onClick] it is a button (a result, a season header). Without, it only shows
 * information: on the TV it can still take the focus (OK does nothing), so the remote can scroll through a season.
 * Its focus leaves the content's own colours, posters too.
 */
@Composable
internal fun NamingRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = 56.dp,
    container: Color = Color.Transparent,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val isTv = DcTheme.formFactor.isTv
    val interactionSource = remember { MutableInteractionSource() }
    val indication = DcFocusIndication(
        rowColors.copy(container = container), DcTokens.Radius.CARD.dp, focusedScale = 1.018f, recolorContent = false, style = DcFocusStyle.ElevatedRow
    )
    val interactive = when {
        onClick != null -> Modifier
            .dcFocusIndication(interactionSource, indication)
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick)
        isTv -> Modifier.dcFocusIndication(interactionSource, indication).focusable(interactionSource = interactionSource)
        else -> Modifier.background(container, RoundedCornerShape(DcTokens.Radius.CARD.dp))
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(interactive)
            .padding(horizontal = if (isTv) 16.dp else 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 12.dp)
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
        }
    }
}

/** A note under a row: why a file is a problem, or a warning. */
@Composable
internal fun NamingNote(text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    Text(text, style = DcTheme.type.caption, color = if (warning) DcColors.Warning else DcColors.Text2, modifier = modifier)
}

/** A few choices as pills, the chosen one white; [equalWidth] shares the row between them. */
@Composable
internal fun <T> NamingChoice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    equalWidth: Boolean = false
) {
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val isSelected = option == selected
            DcPill(
                label(option),
                onClick = { onSelect(option) },
                white = isSelected,
                height = height,
                role = Role.RadioButton,
                modifier = Modifier
                    .then(if (equalWidth) Modifier.weight(1f) else Modifier)
                    .semantics { this.selected = isSelected }
                    .testTag("${tagPrefix}_$option")
            )
        }
    }
}

/** Whether something was just copied, and what to call when it is: "Copied" stays two seconds after the last press. */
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

/** The phone's copy button (the TV is view-only: none). [what] names it for a screen reader. */
@Composable
internal fun CopyPill(
    text: String,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = NamingTexts.COPY,
    what: String = text,
    white: Boolean = true,
    height: Dp = 48.dp
) {
    val (copied, press) = rememberCopied(text)
    DcPill(
        if (copied) NamingTexts.COPIED else label,
        onClick = { onCopy(text); press() },
        white = white,
        done = copied,
        icon = if (copied) AppIcons.Check else AppIcons.ContentCopy,
        height = height,
        modifier = modifier.semantics { contentDescription = if (copied) "${NamingTexts.COPIED} $what" else "Copy $what" }
    )
}

/** The round copy button at the end of a row, [white] or without a fill. */
@Composable
internal fun CopyIcon(text: String, onCopy: (String) -> Unit, white: Boolean = false) {
    val (copied, press) = rememberCopied(text)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (copied) DcColors.Success.copy(alpha = 0.16f) else if (white) Color.White else Color.Transparent)
            .clickable(role = Role.Button) { onCopy(text); press() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (copied) AppIcons.Check else AppIcons.ContentCopy,
            contentDescription = if (copied) "${NamingTexts.COPIED} $text" else "Copy $text",
            tint = if (copied) DcColors.Success else if (white) DcColors.Ink else DcColors.Text1,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** A card on the screen's background, with an optional title; [raised] stands out more, with an edge. */
@Composable
internal fun NamingCard(title: String? = null, modifier: Modifier = Modifier, raised: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(DcTokens.Radius.CARD.dp)
    Column(
        modifier
            .fillMaxWidth()
            .background(if (raised) DcColors.Surface2 else DcColors.Surface1, shape)
            .then(if (raised) Modifier.border(1.dp, DcColors.Outline, shape) else Modifier)
            .padding(if (DcTheme.formFactor.isTv) 20.dp else 16.dp)
    ) {
        if (title != null) {
            Text(title, style = DcTheme.type.title.copy(fontSize = 18.sp, lineHeight = 24.sp), color = DcColors.Text1, modifier = Modifier.padding(bottom = 10.dp).semantics { heading() })
        }
        content()
    }
}

@Composable
internal fun NamingNumber(number: Int) {
    Box(Modifier.size(26.dp).background(DcColors.Surface3, CircleShape), contentAlignment = Alignment.Center) {
        Text("$number", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DcColors.Text1)
    }
}

/** Folders, each inside the one before, and the video in the last one when [file] is given. */
@Composable
internal fun NamingTree(folders: List<String>, file: String? = null) {
    (folders + listOfNotNull(file)).forEachIndexed { depth, name ->
        val isFile = file != null && depth == folders.size
        Row(
            Modifier.heightIn(min = 30.dp).padding(start = 18.dp * depth),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                if (isFile) AppIcons.Movie else AppIcons.Folder,
                contentDescription = null,
                tint = if (isFile) DcColors.Text3 else FolderYellow,
                modifier = Modifier.size(18.dp)
            )
            Text(if (isFile) coloredName(name) else AnnotatedString(name), style = DcTheme.type.body, color = DcColors.Text1)
        }
    }
}

/** A season group's header in the Naming check: opens and closes the season. */
@Composable
internal fun SeasonHeader(title: String, supporting: String, isOpen: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    NamingRow(
        modifier = modifier.padding(top = 10.dp),
        onClick = onToggle,
        trailing = {
            Icon(
                if (isOpen) AppIcons.ExpandMore else AppIcons.ChevronRight,
                contentDescription = if (isOpen) "Close" else "Open",
                tint = DcColors.Text2,
                modifier = Modifier.size(22.dp)
            )
        }
    ) {
        Text(title, style = DcTheme.type.title, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(supporting, style = DcTheme.type.caption, color = DcColors.Text2)
    }
}

/** A loading line in the flow of the list. */
@Composable
internal fun NamingLoading(text: String = NamingTexts.LOADING) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(color = DcColors.Text2, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        Text(text, style = DcTheme.type.body, color = DcColors.Text2)
    }
}

/** A TMDB poster, or a plain tile without one; [width] wide, 2:3. */
@Composable
internal fun NamingPoster(posterPath: String?, width: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(if (width > 60.dp) DcTokens.Radius.CONTROL.dp else DcTokens.Radius.TAG.dp)
    val size = Modifier.size(width = width, height = width * 1.5f)
    val poster = TmdbImages.poster(posterPath)
    if (poster != null) {
        AsyncImage(
            model = poster,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.then(size).clip(shape).background(DcColors.Surface2)
        )
    } else {
        Box(modifier.then(size).background(DcColors.Surface2, shape))
    }
}

/**
 * A TMDB result: with a [name], the title and the year small over the name to use; without one (a series on the phone,
 * whose names come after picking it), the title itself. Its focus keeps the poster's colours.
 */
@Composable
internal fun ResultRow(
    metadata: TmdbMetadata,
    kind: NamingSearchKind,
    animated: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    name: String? = null,
    trailing: @Composable () -> Unit = {}
) {
    val isTv = DcTheme.formFactor.isTv
    val animation = if (animated) " · ${NamingTexts.ANIMATION}" else ""
    NamingRow(
        modifier = modifier,
        onClick = onClick,
        minHeight = 84.dp,
        container = DcColors.Surface1,
        leading = { NamingPoster(metadata.posterPath, 44.dp, Modifier.testTag("naming_poster_${metadata.tmdbId}")) },
        trailing = {
            trailing()
            Icon(AppIcons.ChevronRight, contentDescription = null, tint = DcColors.Text3, modifier = Modifier.size(22.dp))
        }
    ) {
        if (name != null) {
            Text(
                metadata.title + (metadata.year?.let { " · $it" } ?: "") + animation,
                style = if (isTv) DcTheme.type.body else DcTheme.type.caption.copy(fontSize = 13.sp),
                color = DcColors.Text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            NamingName(name, style = if (isTv) DcTheme.type.rowTitle.copy(fontSize = 20.sp, lineHeight = 26.sp) else DcTheme.type.body)
        } else {
            Text(metadata.title, style = DcTheme.type.rowTitle, color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(NamingTexts.kindLine(metadata.year, kind) + animation, style = DcTheme.type.caption.copy(fontSize = 13.sp), color = DcColors.Text2)
        }
    }
}

/** A status icon in front of a check row. */
@Composable
internal fun StatusIcon(icon: ImageVector, tint: Color, description: String?) {
    Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
}
