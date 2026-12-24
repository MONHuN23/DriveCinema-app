package com.drivecinema.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.player.WatchState
import com.drivecinema.desktop.ui.design.DesktopButton

/** How far each picture of a stack comes out to the right of, and above, the one in front of it. */
private val StepX = 14.dp
private val StepY = 18.dp
/** How dark the pictures are, the front one first; a stack shows this many. */
private val Shades = listOf(0f, 0.22f, 0.48f)
private val PictureShape = RoundedCornerShape(12.dp)

/** A collection in a poster's place (FEAT-017): its first films behind each other, how many it has, and how many are watched. */
@Composable
internal fun FilmStack(collection: TitleCollection) {
    val films = collection.films.take(Shades.size)
    Box(Modifier.fillMaxSize()) {
        for (place in films.indices.reversed()) {
            val after = films.lastIndex - place
            Box(
                Modifier
                    .padding(start = StepX * place, top = StepY * after, end = StepX * after, bottom = StepY * place)
                    .fillMaxSize()
                    .clip(PictureShape)
                    .border(2.dp, DesktopColors.Background, PictureShape)
            ) {
                RemoteImage(TmdbImages.poster(films[place].posterPath), null, Modifier.fillMaxSize())
                if (place > 0) {
                    Box(Modifier.fillMaxSize().background(DesktopColors.Background.copy(alpha = Shades[place])))
                } else {
                    Row(
                        Modifier.padding(8.dp).height(26.dp).background(Badge, RoundedCornerShape(6.dp)).padding(start = 7.dp, end = 9.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(DesktopIcons.Collection, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(15.dp))
                        Text("${collection.films.size}", color = DesktopColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    if (collection.next == null) WatchedBadge()
                    else if (collection.watchedCount > 0) WatchedSegments(collection, Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth())
                }
            }
        }
    }
}

/** A bar with a part for each film, in order; the watched ones are light. The words next to it say the same. */
@Composable
internal fun WatchedSegments(collection: TitleCollection, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        collection.films.forEach {
            val watched = it.progress.state == WatchState.WATCHED
            Box(Modifier.weight(1f).height(4.dp).background(if (watched) Color(0xFFE4E6EA) else Color(0xFF5A5F69), CircleShape))
        }
    }
}

/** What an open stack says beside its pictures: how many films are watched, and the one that comes next. */
@Composable
internal fun CollectionPanel(collection: TitleCollection, actions: TitleActions) {
    Column(Modifier.fillMaxSize().padding(start = 15.dp, end = 12.dp, top = 16.dp)) {
        Text(collection.name, color = DesktopColors.TextPrimary, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(collection.countText, color = DesktopColors.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 5.dp))
        WatchedSegments(collection, Modifier.padding(top = 8.dp).fillMaxWidth())
        val next = collection.next
        if (next != null) {
            Text("Next", color = DesktopColors.TextTertiary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 14.dp))
            Text(next.title, color = DesktopColors.TextPrimary, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(next.yearAndLength, color = DesktopColors.TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
        } else {
            Text("All watched", color = DesktopColors.Success, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
        }
        PanelButtons {
            DesktopButton(collection.toPlay.playLabel(), onClick = { actions.play(collection.toPlay) }, icon = DesktopIcons.PlayArrow, plays = true, small = true)
            DesktopButton("Open", onClick = { actions.open(collection.card) }, kind = DcButtonKind.Secondary, raised = true, small = true)
        }
    }
}

/** A film collection's page (FEAT-017): what comes next, and its films in release order. */
@Composable
fun CollectionScreen(collection: TitleCollection, top: LibraryTopBar, actions: TitleActions, onBack: () -> Unit) {
    val card = collection.card
    val scroll = rememberScrollState()
    LibraryFrame(top, scroll) {
        TitleBackdrop(card.backdropPath, 900.dp, Modifier.graphicsLayer { translationY = -scroll.value.toFloat() }, focusY = -0.6f)
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = top.contentTop, bottom = 14.dp)) {
            Column(Modifier.padding(horizontal = PAGE_MARGIN)) {
                BackPill(onBack)
                PageTitle(collection.name, 56.sp, 66.sp, Modifier.padding(top = 20.dp))
                Text(collection.facts, color = OnPicture, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
                WatchedSegments(collection, Modifier.padding(top = 14.dp).width(280.dp))
                card.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = OnPicture, fontSize = 16.sp, lineHeight = 25.sp, modifier = Modifier.padding(top = 18.dp).widthIn(max = 600.dp))
                }
                DesktopButton(
                    collection.playLabel, onClick = { actions.play(collection.toPlay) }, modifier = Modifier.padding(top = 24.dp),
                    icon = DesktopIcons.PlayArrow, large = true, plays = true
                )
            }
            Spacer(Modifier.height(48.dp))
            TitleShelf(TitleRow("films", "In release order", collection.films), actions)
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = HEADER_HEIGHT))
    }
}
