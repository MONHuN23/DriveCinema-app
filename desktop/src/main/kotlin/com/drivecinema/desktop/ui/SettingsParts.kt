package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.naming.NamePart
import com.drivecinema.app.core.naming.NameParts
import com.drivecinema.app.ui.design.DcTokens

// FEAT-011: the pieces the settings pages and the naming helper share.

/** A page's content with a panel [sideWidth] wide beside it; in a narrow window the panel goes below. */
@Composable
fun SettingsColumns(sideWidth: Dp, side: @Composable () -> Unit, main: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 520.dp + 24.dp + sideWidth) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), content = main)
                Box(Modifier.width(sideWidth)) { side() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(content = main)
                side()
            }
        }
    }
}

/** A card of its own with an optional title: the side panels and the big status rows. */
@Composable
fun SettingsCard(title: String? = null, modifier: Modifier = Modifier, padding: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().background(DesktopColors.Surface, RoundedCornerShape(DcTokens.Radius.CARD.dp)).padding(padding)
    ) {
        if (title != null) {
            Text(title, style = DesktopType.title, color = DesktopColors.TextPrimary, modifier = Modifier.padding(bottom = 6.dp).semantics { heading() })
        }
        content()
    }
}

/** "1" in a circle and what to do; words to press are between asterisks ([boldParts]). */
@Composable
fun NumberedStep(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        NumberCircle(number)
        Text(boldParts(text), style = DesktopType.lead, color = DesktopColors.TextPrimary, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun NumberCircle(number: Int) {
    Box(Modifier.size(26.dp).background(DesktopColors.SurfaceSelected, CircleShape), contentAlignment = Alignment.Center) {
        Text("$number", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DesktopColors.TextPrimary)
    }
}

/** "Choose *Add a PC*." with the part between asterisks in bold. */
fun boldParts(text: String): AnnotatedString = buildAnnotatedString {
    text.split('*').forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}

/** The six boxes of a pairing code; [active] is the box typed into next. A screen reader reads the code, not the boxes. */
@Composable
fun CodeBoxes(code: String, active: Int? = null, boxHeight: Dp = 58.dp) {
    Row(
        Modifier.clearAndSetSemantics { contentDescription = "Code ${code.toList().joinToString(" ")}" },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(6) { index ->
            Box(
                Modifier
                    .weight(1f, fill = false)
                    .size(width = 44.dp, height = boxHeight)
                    .background(DesktopColors.SurfaceRaised, RoundedCornerShape(DcTokens.Radius.CONTROL.dp))
                    .border(
                        if (index == active) 2.dp else 1.5.dp,
                        if (index == active) DesktopColors.FocusRing else DesktopColors.Outline,
                        RoundedCornerShape(DcTokens.Radius.CONTROL.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(code.getOrNull(index)?.toString().orEmpty(), fontSize = 25.sp, fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary)
            }
        }
    }
}

/** The dashed edge of something that isn't there yet. */
fun Modifier.dashedBorder(radius: Dp, color: Color = DesktopColors.Outline, width: Dp = 1.5.dp): Modifier = drawBehind {
    drawRoundRect(
        color,
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
    )
}

val NameKeyBlue = Color(0xFF8AB4FF)

/** A file or folder name with the year or the episode number in blue ([NameParts]). */
fun coloredName(name: String): AnnotatedString = buildAnnotatedString {
    NameParts.of(name).forEach { part ->
        withStyle(
            when (part.kind) {
                NamePart.Kind.TITLE -> SpanStyle(Color.White, fontWeight = FontWeight.Medium)
                NamePart.Kind.KEY -> SpanStyle(NameKeyBlue, fontWeight = FontWeight.SemiBold)
                NamePart.Kind.PATH, NamePart.Kind.FILE_TYPE -> SpanStyle(DesktopColors.TextTertiary)
            }
        ) { append(part.text) }
    }
}

/** One line of a [FolderTree]: how deep it is, its name, and whether it is a video or a folder. */
data class TreeLine(val depth: Int, val name: String, val isFile: Boolean = false)

/** Where a film and an episode go, the example the settings pages and the naming helper show. */
val exampleTree = listOf(
    TreeLine(0, "Films"),
    TreeLine(1, "The Lego Movie (2014).mkv", isFile = true),
    TreeLine(0, "Series"),
    TreeLine(1, "Breaking Bad (2008)"),
    TreeLine(2, "Season 01"),
    TreeLine(3, "Breaking Bad S01E01.mkv", isFile = true)
)

/** Folders and files as they sit on Drive, each a step to the right of the folder it is in. */
@Composable
fun FolderTree(lines: List<TreeLine>, rowHeight: Dp = 28.dp, indent: Dp = 16.dp, style: TextStyle = DesktopType.supporting) {
    Column {
        lines.forEach { line ->
            Row(
                Modifier.heightIn(min = rowHeight).padding(start = indent * line.depth),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (line.isFile) DesktopIcons.Movie else DesktopIcons.Folder,
                    contentDescription = null,
                    tint = if (line.isFile) DesktopColors.TextTertiary else FolderYellow,
                    modifier = Modifier.size(17.dp)
                )
                Text(if (line.isFile) coloredName(line.name) else AnnotatedString(line.name), style = style, color = DesktopColors.TextPrimary)
            }
        }
    }
}

val FolderYellow = Color(0xFFD9B45B)
