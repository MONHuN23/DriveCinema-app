package com.drivecinema.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.browse.ROW_LIMIT
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.homePicks
import com.drivecinema.app.core.browse.homeRows
import com.drivecinema.app.core.browse.resumeCards
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.desktop.DesktopScreen
import com.drivecinema.desktop.browse.BrowseKind
import com.drivecinema.desktop.browse.HomeContent
import com.drivecinema.desktop.library.LibraryState
import com.drivecinema.desktop.ui.design.DesktopButton
import java.time.LocalDate

private val HERO_HEIGHT = 500.dp
private val HERO_PICTURE = 720.dp

/**
 * Home (FEAT-013): on top the title to go on with, or, with nothing started, one of the day's picks ([pick] is where
 * "Another pick" got to); under it Continue Watching, the shelves, Films and Series.
 */
@Composable
fun HomeScreen(
    content: HomeContent,
    top: LibraryTopBar,
    listState: LazyListState,
    pick: Int,
    onPick: (Int) -> Unit,
    actions: TitleActions,
    onSeeAll: (DesktopScreen) -> Unit
) {
    LibraryFrame(top, listState) {
        if (content.isEmpty) {
            EmptyLibrary(top.library as? LibraryState.Ready)
            return@LibraryFrame
        }
        val picks = remember(content) { homePicks(content.titles, LocalDate.now().toEpochDay()) }
        val resume = remember(content) { resumeCards(content.continueWatching.take(1), content.films, content.series).firstOrNull() }
        val hero = resume ?: if (picks.isEmpty()) null else picks[pick % picks.size]
        val rows = remember(content) { homeRows(content.continueWatching, content.films, content.series, content.lists.first().cards, content.collections) }

        if (hero != null) {
            TitleBackdrop(hero.backdropPath, HERO_PICTURE, Modifier.graphicsLayer {
                translationY = -when (listState.firstVisibleItemIndex) {
                    0 -> listState.firstVisibleItemScrollOffset.toFloat()
                    1 -> HERO_HEIGHT.toPx() + listState.firstVisibleItemScrollOffset
                    else -> HERO_PICTURE.toPx()
                }
            })
        }
        LazyColumn(Modifier.fillMaxSize(), listState) {
            item(key = "hero") {
                if (hero != null) HomeHero(hero, actions, onAnother = { onPick(pick + 1) }.takeIf { resume == null && picks.size > 1 })
                else Spacer(Modifier.height(top.contentTop))
            }
            items(rows, key = { it.id }) { row ->
                val page = when (row.id) {
                    TitleRow.FILMS -> DesktopScreen.Browse(BrowseKind.FILMS)
                    TitleRow.SERIES -> DesktopScreen.Browse(BrowseKind.SERIES)
                    TitleRow.WATCHLIST -> DesktopScreen.MyLists
                    else -> null
                }
                TitleShelf(row.copy(cards = row.cards.take(ROW_LIMIT)), actions, count = row.cards.size.takeIf { page != null }, onSeeAll = page?.let { { onSeeAll(it) } })
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = HEADER_HEIGHT))
    }
}

@Composable
private fun HomeHero(card: TitleCard, actions: TitleActions, onAnother: (() -> Unit)?) {
    val isResume = card.resume != null
    Column(Modifier.fillMaxWidth().height(HERO_HEIGHT).padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 136.dp)) {
        Text(
            if (isResume) "Continue where you left off" else "Tonight's pick, not started yet",
            color = DesktopColors.TextPrimary, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold
        )
        Text(card.title, color = DesktopColors.TextPrimary, fontSize = 56.sp, lineHeight = 66.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        RatingLine(card.rating, if (isResume) card.resumeFacts else card.facts, Modifier.padding(top = 10.dp))
        Text(card.overview.orEmpty(), color = OnPicture, fontSize = 16.sp, lineHeight = 25.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp).width(600.dp))
        if (card.watchedFraction > 0f && isResume) WatchBar(card.watchedFraction, Modifier.padding(top = 16.dp).width(440.dp))
        Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DesktopButton(card.playLabel(rememberNext(card, actions)), onClick = { actions.play(card) }, icon = DesktopIcons.PlayArrow, large = true, plays = true)
            DesktopButton("Details", onClick = { actions.open(card) }, kind = DcButtonKind.Secondary, raised = true, icon = DesktopIcons.Info, large = true)
            if (onAnother != null) DesktopButton("Another pick", onClick = onAnother, kind = DcButtonKind.Secondary, raised = true, icon = DesktopIcons.Refresh, large = true)
        }
    }
}
