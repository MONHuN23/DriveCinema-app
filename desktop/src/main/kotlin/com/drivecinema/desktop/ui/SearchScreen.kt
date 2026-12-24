package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.browse.GenreTile
import com.drivecinema.app.core.browse.SearchKind
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleQuery
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.TitleSearch
import com.drivecinema.app.core.browse.TitleSearchResult
import com.drivecinema.app.core.browse.notStarted
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopSearchField
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Search (FEAT-013). Before anything is typed: recent searches, genres and titles not started yet. Then the best match,
 * large and ready to play, with the other matches and similar titles beside it.
 */
@Composable
fun SearchScreen(
    query: TitleQuery,
    onQuery: (TitleQuery) -> Unit,
    library: List<TitleCard>,
    recent: List<String>,
    /** The words are worth keeping: Enter, or a result was opened or played. */
    onSearched: () -> Unit,
    actions: TitleActions,
    onBack: () -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Keeps the last results while the next ones are worked out; null before the first ones.
    val result by produceState<TitleSearchResult?>(null, query.text, query.genre, library) {
        value = withContext(Dispatchers.Default) { if (query.isBlank) null else TitleSearch.find(query, library) }
    }
    val found = remember(actions, onSearched) {
        TitleActions({ onSearched(); actions.open(it) }, { onSearched(); actions.play(it) }, actions.next, actions.preview)
    }
    ProvideTextStyle(BrowseText) { Column(Modifier.fillMaxSize().background(DesktopColors.Background)) {
        Row(Modifier.padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IconActionButton(DesktopIcons.ArrowBack, "Back", onBack, size = 60.dp, tint = DesktopColors.TextPrimary, background = DesktopColors.SurfaceRaised, hoverBackground = DesktopColors.SurfaceSelected)
            DesktopSearchField(
                query.words, { onQuery(TitleQuery(it)) }, "Search films and series",
                Modifier.weight(1f).focusRequester(focus), height = 60.dp, onEnter = onSearched,
                trailing = if (query.isBlank) { { EscChip() } } else null
            )
        }
        val shown = result
        when {
            query.isBlank -> SearchIdle(library, recent, onQuery, actions)
            shown == null -> Unit
            shown.hits.isEmpty() -> SearchMissed(query.words, library, actions)
            else -> SearchResults(query, onQuery, shown, found)
        }
    } }
}

@Composable
private fun EscChip() {
    Text(
        "Esc closes", color = DesktopColors.TextSecondary, fontSize = 13.sp,
        modifier = Modifier.border(1.dp, DesktopColors.Outline, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp)
    )
}

@Composable
private fun SearchIdle(library: List<TitleCard>, recent: List<String>, onQuery: (TitleQuery) -> Unit, actions: TitleActions) {
    val tiles = remember(library) { TitleSearch.genreTiles(library) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 28.dp)) {
        if (recent.isNotEmpty()) {
            IdleHeader("Recent searches")
            FlowRow(
                Modifier.padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 12.dp, bottom = 30.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                recent.forEach { words -> DesktopButton(words, onClick = { onQuery(TitleQuery(words)) }, kind = DcButtonKind.Secondary, raised = true, icon = DesktopIcons.History) }
            }
        }
        if (tiles.isNotEmpty()) {
            IdleHeader("Browse by genre")
            Column(Modifier.padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 14.dp, bottom = 34.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                tiles.chunked(4).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        line.forEach { tile -> GenreCard(tile, Modifier.weight(1f)) { onQuery(TitleQuery(genre = tile.genre)) } }
                        repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        NotStartedShelf(library, actions)
    }
}

@Composable
private fun NotStartedShelf(library: List<TitleCard>, actions: TitleActions) {
    val cards = remember(library) { notStarted(library) }
    if (cards.isNotEmpty()) TitleShelf(TitleRow("unseen", "Not started yet", cards, showsRating = true), actions)
}

@Composable
private fun IdleHeader(text: String) {
    Text(text, color = DesktopColors.TextPrimary, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = PAGE_MARGIN))
}

@Composable
private fun GenreCard(tile: GenreTile, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .height(150.dp)
            .desktopFocusRing(focused, 14.dp)
            .clip(RoundedCornerShape(14.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
    ) {
        RemoteImage(TmdbImages.backdrop(tile.backdropPath), null, Modifier.fillMaxSize(), alignment = BiasAlignment(0f, -0.3f))
        val dark = DesktopColors.Background
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to dark.copy(alpha = 0.88f), 0.55f to dark.copy(alpha = if (hovered) 0.3f else 0.45f), 1f to dark.copy(alpha = 0.05f))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 18.dp)) {
            Text(tile.genre, color = DesktopColors.TextPrimary, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Text(if (tile.count == 1) "1 title" else "${tile.count} titles", color = OnPicture, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun SearchMissed(words: String, library: List<TitleCard>, actions: TitleActions) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 48.dp)) {
        Text("Nothing called “${words.trim()}” in your library", color = DesktopColors.TextPrimary, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = PAGE_MARGIN))
        Text("Check the spelling, or try one of these.", color = DesktopColors.TextSecondary, fontSize = 16.sp, modifier = Modifier.padding(start = PAGE_MARGIN, top = 8.dp, bottom = 36.dp))
        NotStartedShelf(library, actions)
    }
}

@Composable
private fun SearchResults(query: TitleQuery, onQuery: (TitleQuery) -> Unit, result: TitleSearchResult, actions: TitleActions) {
    Row(Modifier.padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SearchKind.entries.forEach { kind ->
            ChoiceChip(kind.label, query.kind == kind, count = TitleSearch.ofKind(result.hits, kind).size) { onQuery(query.copy(kind = kind)) }
        }
    }
    val hits = TitleSearch.ofKind(result.hits, query.kind)
    val best = hits.firstOrNull()
    if (best == null) {
        Text("No ${query.kind.label.lowercase()} here", color = DesktopColors.TextSecondary, fontSize = 16.sp, modifier = Modifier.padding(start = PAGE_MARGIN, top = 32.dp))
        return
    }
    val bestInAll = result.hits.first()
    BoxWithConstraints(Modifier.fillMaxSize().padding(start = PAGE_MARGIN, top = 24.dp)) {
        val bestWidth = ((maxWidth - PAGE_MARGIN) * 0.325f).coerceAtMost(580.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Column(Modifier.width(bestWidth).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                ResultsHeader(query.genre?.let { "Top rated in $it" } ?: "Best match")
                BestMatch(best, query, actions)
            }
            val groups = listOf("More results" to hits.drop(1), "Similar to ${bestInAll.title}" to result.similar.take(5)).filter { it.second.isNotEmpty() }
            LazyVerticalGrid(
                GridCells.FixedSize(CARD_WIDTH), Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(end = PAGE_MARGIN, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(CARD_GAP), verticalArrangement = Arrangement.spacedBy(CARD_GAP)
            ) {
                groups.forEach { (title, cards) ->
                    item(title, span = { GridItemSpan(maxLineSpan) }) { ResultsHeader(title, cards.size) }
                    items(cards, key = { "$title ${it.key}" }) { card ->
                        OpeningCard(card, actions, caption = listOfNotNull(if (card.isSeries) "Series" else "Film", card.caption).joinToString(" · "))
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsHeader(text: String, count: Int? = null) {
    Row(Modifier.padding(bottom = if (count == null) 12.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = DesktopColors.TextPrimary, fontSize = 22.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (count != null) Text(count.toString(), color = DesktopColors.TextTertiary, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun BestMatch(card: TitleCard, query: TitleQuery, actions: TitleActions) {
    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(DesktopColors.Surface)) {
        RemoteImage(
            TmdbImages.wideBackdrop(card.backdropPath) ?: TmdbImages.poster(card.posterPath), null,
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).pointerHoverIcon(PointerIcon.Hand).clickable { actions.open(card) }
        )
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp)) {
            val match = if (query.genre == null) TitleSearch.matchIn(card.title, query.text) else null
            Text(
                buildAnnotatedString {
                    append(card.title)
                    if (match != null) addStyle(SpanStyle(color = DesktopColors.Background, background = Color(0xFFF5C518)), match.first, match.last + 1)
                },
                color = DesktopColors.TextPrimary, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold
            )
            RatingLine(card.rating, listOfNotNull(if (card.isSeries) "Series" else "Film", card.facts.ifEmpty { null }).joinToString(" · "), Modifier.padding(top = 6.dp), ratingSize = 18.sp, factsSize = 15.sp)
            Text(card.overview.orEmpty(), color = OnPicture, fontSize = 15.sp, lineHeight = 23.sp, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp, bottom = 20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DesktopButton(card.playLabel(rememberNext(card, actions)), onClick = { actions.play(card) }, icon = DesktopIcons.PlayArrow, large = true, plays = true)
                DesktopButton("Details", onClick = { actions.open(card) }, kind = DcButtonKind.Secondary, raised = true, large = true)
            }
        }
    }
}
