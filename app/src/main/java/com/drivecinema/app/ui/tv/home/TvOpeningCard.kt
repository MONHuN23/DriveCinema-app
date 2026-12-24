package com.drivecinema.app.ui.tv.home

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.TitleRow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.collections.FilmStack
import com.drivecinema.app.ui.collections.ThisFilm
import com.drivecinema.app.ui.collections.WatchedSegments
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.details.RatingLine
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.player.WatchState
import com.drivecinema.app.ui.tv.CardPreview
import com.drivecinema.app.ui.tv.TvArtwork
import com.drivecinema.app.ui.tv.TvArtworkPrefetcher
import com.drivecinema.app.ui.tv.TvReturnFocus
import com.drivecinema.app.ui.tv.rememberTvArtworkPrefetcher
import com.drivecinema.app.ui.tv.rememberTvReturnFocus
import com.drivecinema.app.ui.tv.tvPrefetchRange
import kotlinx.coroutines.launch

/**
 * Which of a TV screen's cards is open (FEAT-007): the focused one, once focus has rested [REST_MILLIS] with no D-pad
 * arrow held. Any focus move closes it at once.
 */
@Stable
class TvOpenCardState(private val backdrop: TvAmbientBackdropState) {
    private var focusedKey: String? by mutableStateOf(null)

    var openKey: String? by mutableStateOf(null)
        private set

    fun onFocusChanged(key: String, focused: Boolean) {
        // A focused card reports again when a sync gives it another backdrop: it stays open.
        if (focused == (focusedKey == key)) return
        focusedKey = key.takeIf { focused }
        openKey = null
    }

    suspend fun followFocus() {
        snapshotFlow { focusedKey to backdrop.isDpadHeld }.collectAfterRest(REST_MILLIS) { (key, held) ->
            if (!held) openKey = key
        }
    }

    companion object {
        const val REST_MILLIS = 400L
        const val OPENING_MILLIS = 200
    }
}

/** TV screens' side margins. */
internal val TvSideMargin = 48.dp

/** What one screen's opening cards share: the open one, the backdrop behind them, and the card Back returns to. */
@Stable
internal class TvCards(val backdrop: TvAmbientBackdropState, val open: TvOpenCardState, val returnFocus: TvReturnFocus, val prefetcher: TvArtworkPrefetcher) {
    fun onFocusChanged(key: String, focused: Boolean, backdropPath: String?) {
        backdrop.onCardFocused(focused, backdropPath)
        open.onFocusChanged(key, focused)
    }
}

@Composable
internal fun rememberTvCards(): TvCards {
    // The backdrop follows the focus when the card opens.
    val backdrop = remember { TvAmbientBackdropState(restMillis = TvOpenCardState.REST_MILLIS) }
    val open = remember(backdrop) { TvOpenCardState(backdrop) }
    // Back from what a card, a tab or the account chip opened lands on it again (Task M.3).
    val returnFocus = rememberTvReturnFocus()
    val prefetcher = rememberTvArtworkPrefetcher()
    LaunchedEffect(open) { open.followFocus() }
    return remember(open, returnFocus, prefetcher) { TvCards(backdrop, open, returnFocus, prefetcher) }
}

/** The column Up and Down keep between a grid's rows. */
internal class TvColumn(val count: Int) {
    var current = 0
}

/** For a row of a grid with the focus requesters of its [cards]: Up and Down enter it in the column they left. */
internal fun Modifier.entersIn(column: TvColumn, cards: List<FocusRequester>): Modifier = focusProperties {
    onEnter = {
        if (requestedFocusDirection == FocusDirection.Down || requestedFocusDirection == FocusDirection.Up) {
            cards[minOf(column.current, cards.lastIndex)].requestFocus()
        }
    }
}

/**
 * One row of opening cards (FEAT-007, FEAT-014), in search and on a film's page. It scrolls by itself and keeps the
 * focused card inside the margins. With a [column] the row is part of a grid; otherwise give it a `focusRestorer`.
 */
@Composable
internal fun TvCardRow(
    row: TitleRow,
    cards: TvCards,
    onClick: (TitleCard) -> Unit,
    modifier: Modifier = Modifier,
    startMargin: Dp = TvSideMargin,
    gap: Dp = 20.dp,
    column: TvColumn? = null,
    cardModifier: (index: Int) -> Modifier = { Modifier },
    /** A last tile after the cards. */
    end: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val size = TvPosterCardDefaults.Shelf
    val rowState = rememberLazyListState()
    val inColumn = remember(column, row.cards.size) { if (column == null) emptyList() else List(minOf(column.count, row.cards.size)) { FocusRequester() } }
    DcFocusRoomScrolling(room = startMargin) {
        LazyRow(
            state = rowState,
            modifier = if (column == null) modifier else modifier.entersIn(column, inColumn),
            contentPadding = PaddingValues(start = startMargin, end = TvSideMargin),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            itemsIndexed(row.cards, key = { _, item -> row.keyOf(item) }) { index, card ->
                val key = row.keyOf(card)
                TvOpeningCard(
                    card = card,
                    itemKey = key,
                    size = size,
                    showsRating = row.showsRating,
                    open = cards.open,
                    onClick = {
                        if (card.key != row.currentKey) {
                            cards.returnFocus.opened(key)
                            onClick(card)
                        }
                    },
                    onFocusChange = { focused, backdropPath ->
                        cards.onFocusChanged(key, focused, backdropPath)
                        if (focused) {
                            column?.current = index
                            for (next in tvPrefetchRange(index, row.cards.size)) {
                                cards.prefetcher.prefetch(TvArtwork.poster(context, density, row.cards[next].posterPath, size.openPoster))
                            }
                        }
                    },
                    modifier = cards.returnFocus.modifierFor(key)
                        .then(inColumn.getOrNull(index)?.let { Modifier.focusRequester(it) } ?: Modifier)
                        .then(cardModifier(index))
                        .testTag("tv_home_card_$key"),
                    isCurrent = card.key == row.currentKey,
                    onOpeningFrame = { rowState.slideIntoMargin(key) }
                )
            }
            if (end != null) item(key = "end") { end() }
        }
    }
}

/**
 * Opens and closes a card: [opening] goes to 1 while [open] says it is the one with [itemKey], and back to 0.
 * [onOpeningFrame] runs once each width on the way is laid out. Returns whether the card is the open one.
 */
@Composable
internal fun animateOpening(open: TvOpenCardState, itemKey: String, opening: Animatable<Float, AnimationVector1D>, onOpeningFrame: () -> Unit = {}): Boolean {
    val isOpen by remember(open, itemKey) { derivedStateOf { open.openKey == itemKey } }
    val onFrame by rememberUpdatedState(onOpeningFrame)
    LaunchedEffect(isOpen) {
        val target = if (isOpen) 1f else 0f
        if (opening.value == target) return@LaunchedEffect
        val animation = launch { opening.animateTo(target, tween(TvOpenCardState.OPENING_MILLIS, easing = EaseOut)) }
        if (!isOpen) return@LaunchedEffect
        while (animation.isActive) {
            withFrameNanos { }
            onFrame()
        }
        withFrameNanos { } // the last width is laid out
        onFrame()
    }
    return isOpen
}

/**
 * A poster of the TV's browsing screens. While it is the open one it is a little larger and an info panel shows to its
 * right, or, with [panelOnLeft], to its left. [opening] is how far it has opened; a row that places its cards by it
 * passes its own.
 */
@Composable
internal fun TvOpeningCard(
    card: TitleCard,
    itemKey: String,
    size: TvCardSize,
    showsRating: Boolean,
    open: TvOpenCardState,
    onClick: () -> Unit,
    onFocusChange: (Boolean, String?) -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    panelOnLeft: Boolean = false,
    opening: Animatable<Float, AnimationVector1D> = remember { Animatable(0f) },
    onOpeningFrame: () -> Unit = {}
) {
    val isOpen = animateOpening(open, itemKey, opening, onOpeningFrame)
    val opened = remember(opening) { { opening.value } }
    val showsPanel by remember(opening) { derivedStateOf { opening.value > 0f } }

    val context = LocalContext.current
    val density = LocalDensity.current
    val request = remember(context, density, card.posterPath, size) { TvArtwork.poster(context, density, card.posterPath, size.openPoster) }
    val collection = card.collection
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(TvPosterCardDefaults.CornerRadius)

    Box(
        Modifier
            // The sizes are read while measuring: opening lays the row out again and recomposes nothing. The row keeps
            // its height, the open card reaches past it above and below, over its neighbours.
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints())
                val height = size.height.roundToPx()
                layout(placeable.width, height) { placeable.place(0, (height - placeable.height) / 2, zIndex = opening.value) }
            }
            .then(modifier)
            .tvCard(interactionSource, size.height, card.backdropPath, onClick, onFocusChange, opened)
            .layout { measurable, _ ->
                val placeable = measurable.measure(
                    Constraints.fixed(
                        lerp(size.poster.roundToPx(), size.open.roundToPx(), opening.value),
                        lerp(size.height.roundToPx(), size.openHeight.roundToPx(), opening.value)
                    )
                )
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .clip(shape)
            // Beside a stack's pictures the page shows, until the panel opens.
            .drawBehind { drawRect(DcColors.Surface1, alpha = if (collection == null) 1f else opening.value) }
    ) {
        val video = Modifier
            .wrapContentSize(if (panelOnLeft) Alignment.TopEnd else Alignment.TopStart, unbounded = true)
            .size(size.open, size.videoHeight)
        CardPreview(card, itemKey, isOpen, video, caption = { VideoCaption(card, size) }) {
            Box(
                Modifier
                    .layout { measurable, area ->
                        val width = lerp(size.poster.roundToPx(), size.openPoster.roundToPx(), opening.value)
                        val placeable = measurable.measure(Constraints.fixed(width, area.maxHeight))
                        layout(area.maxWidth, area.maxHeight) { placeable.place(if (panelOnLeft) area.maxWidth - width else 0, 0) }
                    }
                    .clip(shape)
                    .then(if (collection == null) Modifier else Modifier.semantics { contentDescription = "${card.title}, ${card.facts}" })
            ) {
                if (collection != null) {
                    FilmStack(collection, opened) { film -> StackPicture(film, size.openPoster) }
                } else {
                    TvCardImage(card.title, request, titleLines = 3)
                    if (isCurrent) ThisFilm()
                    if (card.watchedFraction > 0f) CardProgress(card.watchedFraction)
                    if (card.progress.state == WatchState.WATCHED && card.resume == null) WatchedBadge()
                }
                if (showsRating) card.rating?.let { RatingBadge(it, Modifier.graphicsLayer { alpha = 1f - opening.value }) }
            }
            if (isOpen || showsPanel) {
                val panel = Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .padding(start = if (panelOnLeft) 0.dp else size.openPoster)
                    .size(size.panel, size.openHeight)
                    .graphicsLayer { alpha = opening.value }
                    .padding(start = 14.dp, top = 14.dp, end = 12.dp, bottom = 10.dp)
                    .testTag("tv_home_card_panel")
                if (collection != null) CollectionPanel(collection, panel) else TitlePanel(card, panel)
            }
        }
    }
}

/** What is playing in an open card, under the video. */
@Composable
private fun VideoCaption(card: TitleCard, size: TvCardSize) {
    Column(
        Modifier.fillMaxSize().padding(top = size.videoHeight).background(DcColors.Surface1).padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.Center
    ) {
        val style = DcTheme.type.caption.copy(fontSize = 14.sp, lineHeight = 18.sp)
        Text(card.title, style = style.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // The smaller cards have room for the title only.
        if (size.openHeight - size.videoHeight > 40.dp) Text(card.facts, style = style, color = DcColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One of a stack's pictures, [posterWidth] wide at most. */
@Composable
internal fun StackPicture(film: TitleCard, posterWidth: Dp) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val poster = remember(context, density, film.posterPath, posterWidth) { TvArtwork.poster(context, density, film.posterPath, posterWidth) }
    TvCardImage(film.title, poster, titleLines = 3, description = null)
}

/** Slides the row left by what the item with [key] reaches past the row's end margin. */
private fun LazyListState.slideIntoMargin(key: String) {
    val item = layoutInfo.visibleItemsInfo.find { it.key == key } ?: return
    val over = item.offset + item.size - (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding)
    if (over > 0) dispatchRawDelta(over.toFloat())
}

@Composable
internal fun BoxScope.CardProgress(fraction: Float) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
            .fillMaxWidth()
            .height(4.dp)
            .clip(shape)
            .background(DcColors.Canvas.copy(alpha = 0.72f))
    ) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(DcColors.Brand))
    }
}

@Composable
private fun RatingBadge(rating: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(8.dp)
            .height(24.dp)
            .background(DcColors.Canvas.copy(alpha = 0.84f), RoundedCornerShape(DcTokens.Radius.TAG.dp))
            .padding(start = 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(TvLineIcons.Star, contentDescription = null, tint = DcColors.RatingStar, modifier = Modifier.size(14.dp))
        Text(rating, style = DcTheme.type.caption.copy(fontWeight = FontWeight.Bold), color = DcColors.Text1)
    }
}

@Composable
private fun BoxScope.WatchedBadge() {
    Box(
        Modifier.align(Alignment.TopEnd).padding(7.dp).size(26.dp).background(DcColors.Canvas.copy(alpha = 0.84f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(AppIcons.Check, contentDescription = "Watched", tint = DcColors.Success, modifier = Modifier.size(18.dp))
    }
}

/** A film's or series' panel: title, rating, year, length and genre, and up to four lines of overview, as many as fit. */
@Composable
private fun TitlePanel(card: TitleCard, modifier: Modifier) {
    val small = DcTheme.type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp)
    Column(modifier) {
        PanelTitle(card.title)
        if (card.rating != null || card.yearAndLength.isNotEmpty()) {
            RatingLine(card.rating, card.yearAndLength, small, ratingSize = 15.sp, Modifier.padding(top = 5.dp).height(20.dp), gap = 4.dp)
        }
        card.genres.firstOrNull()?.let { Text(it, style = small, color = DcColors.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        card.overview?.takeIf { it.isNotBlank() }?.let {
            Text(
                it, style = DcTheme.type.caption.copy(fontSize = 14.sp, lineHeight = 19.sp), color = DcColors.Text2,
                maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).weight(1f, fill = false)
            )
        }
    }
}

/** A collection's panel: how many of its films are watched, and the one that comes next. */
@Composable
private fun CollectionPanel(collection: TitleCollection, modifier: Modifier) {
    val type = DcTheme.type
    val small = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp)
    Column(modifier) {
        PanelTitle(collection.name)
        Text(collection.countText, style = type.caption.copy(fontSize = 14.sp, lineHeight = 19.sp), color = DcColors.Text2, modifier = Modifier.padding(top = 5.dp))
        WatchedSegments(collection, Modifier.padding(top = 7.dp))
        val label = type.label.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        val next = collection.next
        if (next == null) {
            Text("All watched", style = label, color = DcColors.Success, modifier = Modifier.padding(top = 14.dp))
        } else {
            Text("Next", style = small, color = DcColors.Text3, modifier = Modifier.padding(top = 14.dp))
            Text(next.title, style = label, color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(next.yearAndLength, style = small, color = DcColors.Text2, maxLines = 1)
        }
    }
}

@Composable
private fun PanelTitle(title: String) = Text(
    title, style = DcTheme.type.rowTitle.copy(fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold), color = DcColors.Text1,
    maxLines = 3, overflow = TextOverflow.Ellipsis
)
