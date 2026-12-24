package com.drivecinema.app.ui.tv.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.ui.collections.FilmStack
import com.drivecinema.app.ui.collections.StackFan
import com.drivecinema.app.ui.collections.stackSize
import com.drivecinema.app.ui.tv.CardPreview
import com.drivecinema.app.ui.tv.TvArtwork
import com.drivecinema.app.ui.tv.tvPrefetchRange

/** Home's cards: posters that become the title's landscape picture, with every word about them in [TvHomeHero]. */
internal object TvHomeCardDefaults {
    val Height = 190.dp
    val Width = 127.dp
    val LandscapeWidth = 338.dp
    /** From picture to picture of an open collection. */
    val FanStep = 105.dp
    /** How much of the next poster an open card covers. */
    val Overlap = 52.dp
    val Gap = 16.dp
    /** The posters that have gone past the left margin. */
    const val PassedAlpha = 0.55f

    fun openWidth(card: TitleCard): Dp = card.collection?.let { Width + FanStep * (it.stackSize - 1) } ?: LandscapeWidth
}

/** One of Home's rows (M5-C3). The card with the focus is always the first one inside the left margin. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvHomeCardRow(
    row: TitleRow,
    cards: TvCards,
    onClick: (TitleCard) -> Unit,
    onFocused: (key: String) -> Unit,
    modifier: Modifier = Modifier,
    cardModifier: (index: Int) -> Modifier = { Modifier }
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val rowState = rememberLazyListState()
    val scrolling = remember(density) { TvRowPivotSpec(with(density) { TvSideMargin.toPx() }) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling) {
        LazyRow(
            state = rowState,
            modifier = modifier,
            // Room at the end, so the last card can stand at the left margin too.
            contentPadding = PaddingValues(start = TvSideMargin, end = TvHomeLayout.ScreenWidth - TvSideMargin - TvHomeCardDefaults.Width),
            horizontalArrangement = Arrangement.spacedBy(TvHomeCardDefaults.Gap)
        ) {
            itemsIndexed(row.cards, key = { _, item -> row.keyOf(item) }) { index, card ->
                val key = row.keyOf(card)
                TvHomeCard(
                    card = card,
                    itemKey = key,
                    open = cards.open,
                    onClick = {
                        cards.returnFocus.opened(key)
                        onClick(card)
                    },
                    onFocusChange = { focused, backdropPath ->
                        cards.onFocusChanged(key, focused, backdropPath)
                        if (focused) {
                            onFocused(key)
                            for (next in tvPrefetchRange(index, row.cards.size)) {
                                cards.prefetcher.prefetch(TvArtwork.poster(context, density, row.cards[next].posterPath, TvHomeCardDefaults.Width))
                            }
                        }
                    },
                    // The focus rests here, so the next card's picture can load: a held arrow gets to none of this.
                    onOpened = { cards.prefetcher.prefetch(TvArtwork.backdrop(context, row.cards.getOrNull(index + 1)?.backdropPath)) },
                    modifier = Modifier
                        .graphicsLayer { alpha = if (index < rowState.firstVisibleItemIndex) TvHomeCardDefaults.PassedAlpha else 1f }
                        .then(cards.returnFocus.modifierFor(key))
                        .then(cardModifier(index))
                        .testTag("tv_home_card_$key")
                )
            }
        }
    }
}

/**
 * A poster, or a collection's stack. While it is the open one it widens into the title's landscape picture, over a part
 * of the next poster; a stack's pictures come out from behind each other.
 */
@Composable
internal fun TvHomeCard(
    card: TitleCard,
    itemKey: String,
    open: TvOpenCardState,
    onClick: () -> Unit,
    onFocusChange: (Boolean, String?) -> Unit,
    modifier: Modifier = Modifier,
    onOpened: () -> Unit = {}
) {
    val opening = remember { Animatable(0f) }
    val opened = remember { { opening.value } }
    val isOpen = animateOpening(open, itemKey, opening)
    val showsPicture by remember { derivedStateOf { opening.value > 0f } }
    if (isOpen) LaunchedEffect(Unit) { onOpened() }

    val context = LocalContext.current
    val density = LocalDensity.current
    val width = TvHomeCardDefaults.Width
    val openWidth = TvHomeCardDefaults.openWidth(card)
    val poster = remember(context, density, card.posterPath) { TvArtwork.poster(context, density, card.posterPath, width) }
    val collection = card.collection
    val interactionSource = remember { MutableInteractionSource() }
    val about = card.heroFacts.joinToString(" · ")

    Box(
        Modifier
            // The widths are read while measuring: opening recomposes nothing. The row leaves the open card less room
            // than it takes, so it covers a part of the next poster.
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints())
                val covers = ((TvHomeCardDefaults.Overlap + TvHomeCardDefaults.Gap) * opening.value).roundToPx()
                layout(placeable.width - covers, placeable.height) { placeable.place(0, 0, zIndex = opening.value) }
            }
            .then(modifier)
            .semantics { stateDescription = about }
            .tvCard(interactionSource, TvHomeCardDefaults.Height, card.backdropPath, onClick, onFocusChange, opened)
            .layout { measurable, _ ->
                val size = Constraints.fixed(lerp(width.roundToPx(), openWidth.roundToPx(), opening.value), TvHomeCardDefaults.Height.roundToPx())
                val placeable = measurable.measure(size)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .clip(RoundedCornerShape(TvPosterCardDefaults.CornerRadius))
            // Around a stack's pictures the page shows.
            .drawBehind { if (collection == null) drawRect(DcColors.Surface1) }
    ) {
        if (collection != null) {
            val fan = remember { StackFan(width, TvHomeCardDefaults.FanStep) }
            Box(Modifier.semantics { contentDescription = card.title }) { FilmStack(collection, opened, fan) { film -> StackPicture(film, width) } }
        } else {
            val video = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(openWidth, TvHomeCardDefaults.Height)
            CardPreview(card, itemKey, isOpen, video) {
                // Under the landscape picture until that has loaded, and in its place when a title has none.
                TvCardImage(card.title, poster, titleLines = 3, alignment = PictureAlignment)
                if (isOpen || showsPicture) {
                    val picture = remember(context, card.backdropPath) { TvArtwork.backdrop(context, card.backdropPath) }
                    if (picture != null) {
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = opening.value }.testTag("tv_home_card_picture")) {
                            TvCardImage(card.title, picture, titleLines = 1, description = null, alignment = PictureAlignment)
                        }
                    }
                }
            }
            if (card.watchedFraction > 0f) CardProgress(card.watchedFraction)
        }
    }
}

/** A little above the middle, where the faces are. */
private val PictureAlignment = BiasAlignment(0f, -0.4f)
