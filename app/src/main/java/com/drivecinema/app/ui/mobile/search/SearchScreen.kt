package com.drivecinema.app.ui.mobile.search

import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.key
import coil.compose.AsyncImage
import com.drivecinema.app.ui.icons.AppIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.design.DcIconButton
import com.drivecinema.app.ui.details.RatingLine
import com.drivecinema.app.ui.mobile.PhoneChip
import com.drivecinema.app.ui.mobile.PhoneMargin
import com.drivecinema.app.ui.mobile.PhoneRowTitle
import com.drivecinema.app.ui.mobile.PhoneTitleActions
import com.drivecinema.app.ui.mobile.PhoneTitleRow
import com.drivecinema.app.ui.player.WatchState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The phone's search (FEAT-015). Before anything is typed: recent searches, genres and titles not started yet. Then the
 * matches, best first: a row opens its page, the red button plays it at once.
 */
@Composable
fun SearchScreen(
    query: TitleQuery,
    onQuery: (TitleQuery) -> Unit,
    library: List<TitleCard>,
    recent: List<String>,
    /** The words are worth keeping: the keyboard's search key, or a result was opened or played. */
    onSearched: () -> Unit,
    actions: PhoneTitleActions,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalFocusManager.current
    // Keeps the last results while the next ones are worked out; null before the first ones.
    val result by produceState<TitleSearchResult?>(null, query.text, query.genre, library) {
        value = withContext(Dispatchers.Default) { if (query.isBlank) null else TitleSearch.find(query, library) }
    }
    val found = remember(actions, onSearched) {
        PhoneTitleActions({ onSearched(); actions.open(it) }, { onSearched(); actions.play(it) }, actions.playOnTv, actions.next, actions.quickLook)
    }
    val tiles = remember(library) { TitleSearch.genreTiles(library) }
    val unseen = remember(library) { TitleRow("unseen", "Not started yet", notStarted(library), showsRating = true) }

    Column(modifier.fillMaxSize().background(DcColors.Canvas)) {
        SearchField(query, onQuery, onSearch = { onSearched(); keyboard.clearFocus() })
        val shown = result
        when {
            query.isBlank -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
                if (recent.isNotEmpty()) item("recent") { RecentSearchChips(recent) { onQuery(TitleQuery(it)) } }
                if (tiles.isNotEmpty()) item("genres") { GenreTiles(tiles) { onQuery(TitleQuery(genre = it)) } }
                if (unseen.cards.isNotEmpty()) item("unseen") { PhoneTitleRow(unseen, actions) }
            }
            shown == null -> Unit
            shown.hits.isEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
                item("missed") {
                    Column(Modifier.padding(start = PhoneMargin, end = PhoneMargin, top = 36.dp, bottom = 8.dp)) {
                        Text("Nothing called “${query.words.trim()}”", style = DcTheme.type.title.copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold), color = DcColors.Text1)
                        Text("Check the spelling, or try one of these.", style = DcTheme.type.rowTitle.copy(fontWeight = FontWeight.Normal), color = DcColors.Text3, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (unseen.cards.isNotEmpty()) item("unseen") { PhoneTitleRow(unseen, actions) }
            }
            else -> {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = PhoneMargin, vertical = 8.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SearchKind.entries.forEach { kind ->
                        PhoneChip(kind.label, kind == query.kind, Modifier.testTag("search_kind_${kind.label}"), TitleSearch.ofKind(shown.hits, kind).size) { onQuery(query.copy(kind = kind)) }
                    }
                }
                // A new search starts at its best match.
                key(query.text, query.genre) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
                        items(TitleSearch.ofKind(shown.hits, query.kind), key = { it.key }) { ResultRow(it, query, found) }
                        if (shown.similar.isNotEmpty()) {
                            item("similar") { PhoneTitleRow(TitleRow("similar", "Similar to ${shown.hits.first().title}", shown.similar), found) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: TitleQuery, onQuery: (TitleQuery) -> Unit, onSearch: () -> Unit) {
    TextField(
        value = query.words,
        onValueChange = { onQuery(TitleQuery(it)) },
        placeholder = { Text("Search films and series", style = DcTheme.type.rowTitle.copy(fontWeight = FontWeight.Normal), color = DcColors.Text3) },
        textStyle = DcTheme.type.rowTitle,
        leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(24.dp)) },
        trailingIcon = if (query.words.isEmpty()) null else { { DcIconButton(AppIcons.Close, "Clear", { onQuery(TitleQuery()) }) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = DcColors.Surface2, unfocusedContainerColor = DcColors.Surface2,
            focusedTextColor = DcColors.Text1, unfocusedTextColor = DcColors.Text1, cursorColor = DcColors.Brand,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
        ),
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PhoneMargin, vertical = 6.dp).testTag("search_field")
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearchChips(recent: List<String>, onPick: (String) -> Unit) {
    PhoneRowTitle("Recent searches", Modifier.padding(start = PhoneMargin, top = 14.dp, bottom = 10.dp))
    FlowRow(
        Modifier.padding(horizontal = PhoneMargin), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        recent.forEach { words ->
            Row(
                Modifier.height(44.dp).clip(CircleShape).background(DcColors.Surface2).clickable(role = Role.Button) { onPick(words) }
                    .padding(horizontal = 14.dp).testTag("recent_$words"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(AppIcons.History, contentDescription = null, tint = DcColors.Text3, modifier = Modifier.size(18.dp))
                Text(words, style = DcTheme.type.label, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun GenreTiles(tiles: List<GenreTile>, onPick: (String) -> Unit) {
    PhoneRowTitle("Browse by genre", Modifier.padding(start = PhoneMargin, top = 24.dp, bottom = 10.dp))
    Column(Modifier.padding(horizontal = PhoneMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                line.forEach { tile ->
                    Box(
                        Modifier.weight(1f).height(84.dp).clip(RoundedCornerShape(14.dp)).background(DcColors.Surface2)
                            .clickable(role = Role.Button) { onPick(tile.genre) }.testTag("genre_${tile.genre}")
                    ) {
                        AsyncImage(TmdbImages.wideCard(tile.backdropPath), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(DcColors.Canvas.copy(alpha = 0.88f), DcColors.Canvas.copy(alpha = 0.2f)))))
                        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text(tile.genre, style = DcTheme.type.label.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (tile.count == 1) "1 title" else "${tile.count} titles", style = DcTheme.type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp), color = DcColors.Text2)
                        }
                    }
                }
                if (line.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ResultRow(card: TitleCard, query: TitleQuery, actions: PhoneTitleActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(role = Role.Button, onLongClickLabel = "Show more about it", onLongClick = { actions.quickLook(card) }) { actions.open(card) }
            .padding(start = PhoneMargin, end = 14.dp, top = 6.dp, bottom = 6.dp)
            .testTag("result_${card.key}"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsyncImage(
            TmdbImages.poster(card.posterPath), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(64.dp, 96.dp).clip(RoundedCornerShape(10.dp)).background(DcColors.Surface2)
        )
        Column(Modifier.weight(1f)) {
            val match = if (query.genre == null) TitleSearch.matchIn(card.title, query.text) else null
            Text(
                buildAnnotatedString {
                    append(card.title)
                    if (match != null) addStyle(SpanStyle(color = DcColors.Ink, background = DcColors.RatingStar), match.first, match.last + 1)
                },
                style = DcTheme.type.rowTitle.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            RatingLine(card.rating, listOfNotNull(if (card.isSeries) "Series" else "Film", card.facts.ifEmpty { null }).joinToString(" · "), DcTheme.type.body, ratingSize = 14.sp, Modifier.padding(top = 2.dp))
            card.note?.let {
                Text(it, style = DcTheme.type.label, color = if (card.progress.state == WatchState.WATCHED) DcColors.Success else DcColors.Text1, maxLines = 1)
            }
        }
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { actions.play(card) }.testTag("result_play_${card.key}"),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(44.dp).background(DcColors.Brand, CircleShape), contentAlignment = Alignment.Center) {
                Icon(AppIcons.PlayArrow, contentDescription = "Play ${card.title}", tint = DcColors.OnBrand, modifier = Modifier.size(26.dp))
            }
        }
    }
}
