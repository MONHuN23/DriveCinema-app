package com.drivecinema.app.ui.collections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.player.WatchState

/** How far each picture of a stack comes out to the right of, and above, the one in front of it. */
private val StepX = 10.dp
private val StepY = 12.dp
/** How dark the pictures are, the front one first; a stack shows this many. */
private val Shades = listOf(0f, 0.22f, 0.48f)
private val PictureShape = RoundedCornerShape(12.dp)

/** How a stack's pictures lie when it has opened. */
internal class StackFan(val width: Dp, val step: Dp)

/** How many of a collection's films its stack shows. */
internal val TitleCollection.stackSize: Int get() = minOf(films.size, Shades.size)

/**
 * A collection in a poster's place (FEAT-017): its first films behind each other, how many it has, and how many are
 * watched. While its card opens ([opened], 0 to 1) that last part goes, and with a [fan] the pictures come out from
 * behind each other: each one as wide as [StackFan.width], [StackFan.step] after the one before.
 */
@Composable
internal fun FilmStack(collection: TitleCollection, opened: () -> Float = { 0f }, fan: StackFan? = null, picture: @Composable BoxScope.(film: TitleCard) -> Unit) {
    val films = collection.films.take(collection.stackSize)
    Box(Modifier.fillMaxSize().testTag("film_stack")) {
        for (place in films.indices.reversed()) {
            val after = films.lastIndex - place
            Box(
                Modifier
                    // Read while measuring and drawing: opening recomposes nothing.
                    .layout { measurable, area ->
                        val behind = if (fan == null) 1f else 1f - opened()
                        val width = (fan?.width?.roundToPx() ?: area.maxWidth) - (StepX * films.lastIndex * behind).roundToPx()
                        val height = area.maxHeight - (StepY * films.lastIndex * behind).roundToPx()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        val step = if (fan == null) StepX else lerp(fan.step, StepX, behind)
                        layout(area.maxWidth, area.maxHeight) { placeable.place((step * place).roundToPx(), (StepY * after * behind).roundToPx()) }
                    }
                    .clip(PictureShape)
                    .background(DcColors.Surface2)
                    .border(1.5.dp, DcColors.Canvas, PictureShape)
            ) {
                picture(films[place])
                if (place > 0) {
                    Box(Modifier.fillMaxSize().drawBehind { drawRect(DcColors.Canvas, alpha = Shades[place] * if (fan == null) 1f else 1f - opened()) })
                } else {
                    StackCount(films = collection.films.size)
                    if (collection.next == null) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(7.dp).size(24.dp).background(DcColors.Canvas.copy(alpha = 0.84f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) { Icon(AppIcons.Check, contentDescription = "Watched", tint = DcColors.Success, modifier = Modifier.size(16.dp)) }
                    } else if (collection.watchedCount > 0) {
                        WatchedSegments(collection, Modifier.align(Alignment.BottomCenter).padding(10.dp).graphicsLayer { alpha = 1f - opened() })
                    }
                }
            }
        }
    }
}

@Composable
private fun StackCount(films: Int) {
    Row(
        Modifier.padding(7.dp).height(24.dp).background(DcColors.Canvas.copy(alpha = 0.84f), RoundedCornerShape(6.dp)).padding(start = 5.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(TvLineIcons.Stack, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(15.dp))
        Text("$films", style = DcTheme.type.caption.copy(fontWeight = FontWeight.Bold), color = DcColors.Text1)
    }
}

/** A bar with a part for each film, in order; the watched ones are light. The words next to it say the same. */
@Composable
internal fun WatchedSegments(collection: TitleCollection, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        collection.films.forEach {
            val watched = it.progress.state == WatchState.WATCHED
            Box(Modifier.weight(1f).height(4.dp).background(if (watched) Color(0xFFE4E6EA) else Color(0xFF5A5F69), CircleShape))
        }
    }
}

/** Marks the film whose page this is among the others of its collection. */
@Composable
internal fun BoxScope.ThisFilm() {
    Box(Modifier.fillMaxSize().background(DcColors.Canvas.copy(alpha = 0.5f)))
    Text(
        "This film", style = DcTheme.type.caption.copy(fontWeight = FontWeight.Bold), color = DcColors.Text1,
        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).background(DcColors.Canvas.copy(alpha = 0.84f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** "Watched" or "Up next" at one of the collection page's films; nothing at the others. */
@Composable
internal fun FilmPlace(film: TitleCard, collection: TitleCollection, modifier: Modifier = Modifier) {
    val watched = film.progress.state == WatchState.WATCHED
    if (!watched && film != collection.next) return
    Text(
        if (watched) "Watched" else "Up next", style = DcTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
        color = if (watched) DcColors.Success else DcColors.Text1, maxLines = 1, modifier = modifier
    )
}
