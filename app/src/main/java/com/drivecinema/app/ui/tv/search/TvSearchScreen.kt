package com.drivecinema.app.ui.tv.search

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import com.drivecinema.app.ui.tv.home.TvPosterCardDefaults
import androidx.compose.foundation.layout.size
import com.drivecinema.app.ui.icons.AppIcons
import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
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
import com.drivecinema.app.ui.design.DcContentTint
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.DcTintText
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.mobile.home.AccountUiState
import com.drivecinema.app.ui.tv.TvFilterChip
import com.drivecinema.app.ui.tv.TvInitialFocus
import com.drivecinema.app.ui.tv.home.TvCardRow
import com.drivecinema.app.ui.tv.home.TvCards
import com.drivecinema.app.ui.tv.home.TvColumn
import com.drivecinema.app.ui.tv.home.TvPagePivotSpec
import com.drivecinema.app.ui.tv.home.TvSideMargin
import com.drivecinema.app.ui.tv.home.TvTab
import com.drivecinema.app.ui.tv.home.TvTopBar
import com.drivecinema.app.ui.tv.home.dimmedUnless
import com.drivecinema.app.ui.tv.home.rememberTvCards
import com.drivecinema.app.ui.tv.home.trackDpadHold
import com.drivecinema.app.ui.tv.home.tvCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HIT_COLUMNS = 4
private const val GENRE_COLUMNS = 4
private const val MAX_RECENT_SHOWN = 4
/** The rows above the focused one. */
private const val PASSED_ROW_ALPHA = 0.3f
/** From the right side's top to the focused row's cards, with the row's title between. */
private val RowPivot = 46.dp
private val RightStart = 364.dp
private val RightTop = 80.dp
/** Inside the right side, room for the first card's focus. */
private val RightInset = 14.dp

/**
 * TV search (FEAT-014): a letter board at the left, and at the right what it finds, while typing. Before that: recent
 * searches, genres and titles not started yet. Right goes from the letters to the results, Left goes back to the
 * letters, and what was typed stays.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSearchScreen(
    query: TitleQuery,
    onQuery: (TitleQuery) -> Unit,
    library: List<TitleCard>,
    recent: List<String>,
    /** The words are worth keeping: a result was opened. */
    onSearched: () -> Unit,
    onCardClick: (TitleCard) -> Unit,
    onTab: (TvTab) -> Unit,
    modifier: Modifier = Modifier,
    account: AccountUiState = AccountUiState(),
    onAccountClick: (() -> Unit)? = null
) {
    val cards = rememberTvCards()
    val listState = rememberLazyListState()
    val tabFocus = remember { FocusRequester() }
    val keysFocus = remember { FocusRequester() }
    /** The first result, or the first suggestion before anything is typed: where Right goes from the letters. */
    val resultsFocus = remember { FocusRequester() }

    // Keeps the last results while the next ones are worked out; null before the first ones.
    val result by produceState<TitleSearchResult?>(null, query.text, query.genre, library) {
        value = withContext(Dispatchers.Default) { if (query.isBlank) null else TitleSearch.find(query, library) }
    }
    val latestQuery by rememberUpdatedState(query)
    val latestOnQuery by rememberUpdatedState(onQuery)
    val type = remember {
        { key: String ->
            listState.requestScrollToItem(0)
            latestOnQuery(latestQuery.typed(key))
        }
    }
    // A recent search or a genre was picked: the focus goes on to what it finds.
    var picked by remember { mutableStateOf(false) }
    val pick = { new: TitleQuery -> picked = true; listState.requestScrollToItem(0); onQuery(new) }
    LaunchedEffect(picked, result) {
        if (!picked || result == null) return@LaunchedEffect
        withFrameNanos { }
        runCatching { resultsFocus.requestFocus() }
        picked = false
    }

    // Back from a result lands on its card (Task M.3); a first visit starts on the letters.
    TvInitialFocus(cards.returnFocus, ready = cards.returnFocus.openedKey == null || query.isBlank || result != null) { keysFocus.requestFocus() }

    val shown = result
    val tiles = remember(library) { TitleSearch.genreTiles(library) }
    val unseen = remember(library) { notStarted(library).takeIf { it.isNotEmpty() }?.let { TitleRow("unseen", "Not started yet", it, showsRating = true) } }
    val column = remember { TvColumn(HIT_COLUMNS) }
    val currentRow = remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val scrolling = remember(density) {
        TvPagePivotSpec(with(density) { RowPivot.toPx() }) { listState.firstVisibleItemScrollOffset.takeIf { listState.firstVisibleItemIndex == 0 } }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(DcColors.Canvas)
            .trackDpadHold(cards.backdrop)
            .onKeyEvent { event -> typedKey(event)?.let { type(it); true } ?: false }
    ) {
        TvTopBar(
            TvTab.SEARCH, account, cards.returnFocus, tabFocus, onTab, onAccountClick,
            Modifier.focusProperties { down = keysFocus }
        )
        Column(Modifier.padding(start = TvSideMargin, top = 90.dp).width(294.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TvTypedField(query.words, "Search films and series", TvLineIcons.Search)
            LetterBoard(
                type,
                Modifier
                    .focusProperties {
                        onExit = {
                            when (requestedFocusDirection) {
                                FocusDirection.Up -> tabFocus.requestFocus()
                                FocusDirection.Down, FocusDirection.Left -> cancelFocusChange()
                            }
                        }
                    }
                    .focusGroup()
                    // A group of its own: the restorer sets what happens on leaving too.
                    .focusRequester(keysFocus)
                    .focusRestorer()
                    .focusGroup()
            )
        }

        CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .padding(start = RightStart, top = RightTop)
                    .fillMaxSize()
                    .focusProperties {
                        onEnter = { if (requestedFocusDirection == FocusDirection.Right) resultsFocus.requestFocus() }
                        onExit = {
                            when (requestedFocusDirection) {
                                FocusDirection.Left -> {
                                    // The next Right finds the first result again.
                                    listState.requestScrollToItem(0)
                                    currentRow.intValue = 0
                                    keysFocus.requestFocus()
                                }
                                FocusDirection.Up -> tabFocus.requestFocus()
                                FocusDirection.Right -> cancelFocusChange()
                            }
                        }
                    }
                    .testTag("tv_search_results"),
                // Room below, so the last row can scroll up too.
                contentPadding = PaddingValues(bottom = 230.dp)
            ) {
                fun cardRow(row: TitleRow, index: Int, isFirst: Boolean, onClick: (TitleCard) -> Unit) = item(row.id) {
                    SearchRow(row, index, currentRow, cards, column, onClick) { if (isFirst && it == 0) Modifier.focusRequester(resultsFocus) else Modifier }
                }
                val openHit = { card: TitleCard -> onSearched(); onCardClick(card) }
                when {
                    query.isBlank || shown == null -> {
                        item("ideas") {
                            SearchIdeas(recent.take(MAX_RECENT_SHOWN), tiles, pick, resultsFocus, Modifier.onFocusChanged { if (it.hasFocus) currentRow.intValue = 0 })
                        }
                        unseen?.let { cardRow(it, 1, isFirst = recent.isEmpty() && tiles.isEmpty(), onCardClick) }
                    }
                    shown.hits.isEmpty() -> {
                        item("missed") {
                            Column(Modifier.padding(start = RightInset, top = 10.dp, end = TvSideMargin, bottom = 24.dp)) {
                                Text("Nothing called “${query.words.trim()}”", style = DcTheme.type.title.copy(fontSize = 20.sp), color = DcColors.Text1)
                                Text("Delete a letter, or try one of these.", style = DcTheme.type.body, color = DcColors.Text2, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                        unseen?.let { cardRow(it, 1, isFirst = true, onCardClick) }
                    }
                    else -> {
                        val hits = TitleSearch.ofKind(shown.hits, query.kind)
                        item("kinds") {
                            Row(
                                Modifier
                                    .onFocusChanged { if (it.hasFocus) currentRow.intValue = 0 }
                                    .padding(start = RightInset, top = 10.dp, bottom = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SearchKind.entries.forEach { kind ->
                                    TvFilterChip(
                                        "${kind.label} ${TitleSearch.ofKind(shown.hits, kind).size}", selected = kind == query.kind, onClick = { onQuery(query.copy(kind = kind)) },
                                        (if (hits.isEmpty() && kind == query.kind) Modifier.focusRequester(resultsFocus) else Modifier).testTag("tv_kind_${kind.label}")
                                    )
                                }
                            }
                        }
                        val rows = hits.chunked(HIT_COLUMNS).mapIndexed { i, row -> TitleRow("hits$i", "", row) }
                        rows.forEachIndexed { i, row -> cardRow(row, i + 1, isFirst = i == 0, openHit) }
                        if (shown.similar.isNotEmpty()) {
                            cardRow(TitleRow("similar", "Similar to ${shown.hits.first().title}", shown.similar), rows.size + 1, isFirst = false, openHit)
                        }
                    }
                }
            }
        }
    }
}

internal const val SPACE = "Space"
internal const val DELETE = "Delete"
internal const val CLEAR = "Clear"
private val LetterRows: List<List<String>> = (('A'..'Z') + ('0'..'9')).map { it.toString() }.chunked(6)

/** What the search is after [key] of the letter board. A picked genre is replaced as a whole. */
internal fun TitleQuery.typed(key: String): TitleQuery = when (key) {
    CLEAR -> TitleQuery()
    DELETE -> TitleQuery(text.dropLast(1))
    SPACE -> if (text.isBlank() || text.endsWith(' ')) this else copy(text = "$text ")
    else -> TitleQuery(text + key.lowercase())
}

/** A keyboard connected to the TV types too. */
internal fun typedKey(event: KeyEvent): String? {
    if (event.type != KeyEventType.KeyDown) return null
    val char = event.utf16CodePoint.toChar()
    return when {
        event.key == Key.Backspace -> DELETE
        event.key == Key.Spacebar -> SPACE
        char.isLetterOrDigit() -> char.toString()
        else -> null
    }
}

/** What the letter board types, with a cursor at its end; [hint] while it is empty. */
@Composable
internal fun TvTypedField(words: String, hint: String, icon: ImageVector? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(DcColors.Surface2, RoundedCornerShape(12.dp))
            .border(1.5.dp, DcColors.Outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.padding(end = 10.dp).size(22.dp))
        Text(
            words.ifEmpty { hint },
            style = DcTheme.type.rowTitle, color = if (words.isEmpty()) DcColors.Text3 else DcColors.Text1,
            // The end of a long search is what is being typed.
            maxLines = 1, overflow = TextOverflow.StartEllipsis,
            modifier = Modifier.weight(1f, fill = false).testTag("tv_search_words")
        )
        Box(Modifier.padding(start = 3.dp).width(2.dp).height(24.dp).background(DcColors.Brand))
    }
}

@Composable
internal fun LetterBoard(onKey: (String) -> Unit, modifier: Modifier) {
    Column(modifier.testTag("tv_search_keys"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LetterRows.plusElement(listOf(SPACE, DELETE, CLEAR)).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key -> LetterKey(key, onKey, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun LetterKey(key: String, onKey: (String) -> Unit, modifier: Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = DcControlColors(DcColors.Surface2, DcColors.Text1, DcColors.Focus, DcColors.Ink)
    val tint = remember { DcContentTint() }
    Box(
        modifier
            .height(44.dp)
            .dcFocusIndication(interactionSource, DcFocusIndication(colors, 9.dp, focusedScale = 1f, contentTint = tint, style = DcFocusStyle.CapsuleFill))
            .clickable(interactionSource, indication = null, role = Role.Button) { onKey(key) }
            .testTag("tv_key_$key"),
        contentAlignment = Alignment.Center
    ) {
        DcTintText(key, DcTheme.type.label.copy(fontSize = if (key.length > 1) 14.sp else 18.sp), color = { tint.color(colors) })
    }
}

/** Before anything is typed: the recent searches and the genres. [first] goes on the first of them. */
@Composable
private fun SearchIdeas(recent: List<String>, tiles: List<GenreTile>, onPick: (TitleQuery) -> Unit, first: FocusRequester, modifier: Modifier) {
    val title = DcTheme.type.rowTitle.copy(fontWeight = FontWeight.SemiBold)
    Column(modifier.fillMaxWidth().padding(start = RightInset, top = 8.dp, end = TvSideMargin, bottom = 18.dp)) {
        if (recent.isNotEmpty()) {
            Text("Recent searches", style = title, color = DcColors.Text1)
            Row(Modifier.padding(top = 12.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                recent.forEachIndexed { i, words ->
                    TvFilterChip(
                        words, selected = false, onClick = { onPick(TitleQuery(words)) },
                        (if (i == 0) Modifier.focusRequester(first) else Modifier).weight(1f, fill = false).testTag("tv_recent_$words"), leadingIcon = AppIcons.History
                    )
                }
            }
        }
        if (tiles.isNotEmpty()) {
            Text("Browse by genre", style = title, color = DcColors.Text1, modifier = Modifier.padding(bottom = 12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                tiles.chunked(GENRE_COLUMNS).forEachIndexed { rowIndex, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        line.forEachIndexed { i, tile ->
                            val isFirst = recent.isEmpty() && rowIndex == 0 && i == 0
                            GenreCard(tile, (if (isFirst) Modifier.focusRequester(first) else Modifier).weight(1f)) { onPick(TitleQuery(genre = tile.genre)) }
                        }
                        repeat(GENRE_COLUMNS - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreCard(tile: GenreTile, modifier: Modifier, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier
            .height(74.dp)
            .tvCard(interactionSource, 74.dp, tile.backdropPath, onClick, onFocusChange = { _, _ -> })
            .clip(RoundedCornerShape(TvPosterCardDefaults.CornerRadius))
            .background(DcColors.Surface2)
            .testTag("tv_genre_${tile.genre}")
    ) {
        AsyncImage(TmdbImages.wideCard(tile.backdropPath), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(DcColors.Canvas.copy(alpha = 0.2f), DcColors.Canvas.copy(alpha = 0.86f)))))
        Text(
            tile.genre, style = DcTheme.type.label.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold), color = DcColors.Text1,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 11.dp, vertical = 8.dp)
        )
    }
}

/** A row of results with its title, if it has one. */
@Composable
private fun SearchRow(
    row: TitleRow,
    index: Int,
    currentRow: MutableIntState,
    cards: TvCards,
    column: TvColumn,
    onClick: (TitleCard) -> Unit,
    cardModifier: (index: Int) -> Modifier
) {
    Column(
        Modifier
            .padding(bottom = 18.dp)
            .onFocusChanged { if (it.hasFocus) currentRow.intValue = index }
            .dimmedUnless(PASSED_ROW_ALPHA) { currentRow.intValue <= index }
    ) {
        if (row.title.isNotEmpty()) {
            Text(
                row.title, style = DcTheme.type.rowTitle.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Text1,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = RightInset, top = 2.dp, end = TvSideMargin, bottom = 10.dp)
            )
        }
        TvCardRow(
            row, cards, onClick,
            startMargin = RightInset, gap = 16.dp,
            column = column, cardModifier = cardModifier
        )
    }
}
