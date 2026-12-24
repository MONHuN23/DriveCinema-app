package com.drivecinema.desktop.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.player.WatchState
import com.drivecinema.desktop.library.LibraryState
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a title's card, hero or page can do. [next]: the episode a series goes on with (null for a film). */
class TitleActions(
    val open: (TitleCard) -> Unit,
    val play: (TitleCard) -> Unit,
    val next: suspend (TitleCard) -> ContinueWatchingItem? = { null },
    /** Null while previews are off. */
    val preview: PlayPreview? = null
)

/** FEAT-022: plays a card's film until it is over or cancelled, and hands over its picture once there is one. */
typealias PlayPreview = suspend (card: TitleCard, onPicture: (State<ImageBitmap?>) -> Unit) -> Unit

/** The browsing pages' side margin. */
internal val PAGE_MARGIN = 56.dp
internal val CARD_GAP = 20.dp
internal val CARD_WIDTH = 208.dp
private val CARD_HEIGHT = 312.dp
private val WIDE_WIDTH = 320.dp
private val WIDE_HEIGHT = 180.dp
// An open poster card (M5-C4): a larger poster with a narrow panel, a little over its own place and its caption.
private val OPEN_POSTER_WIDTH = 248.dp
private val OPEN_HEIGHT = 372.dp
private val PANEL_WIDTH = 216.dp
private val OPEN_SHIFT_X = 12.dp
private val OPEN_SHIFT_Y = 4.dp
private const val OPEN_DELAY_MS = 280L
/** From an open card to its preview: a pointer passing by starts no stream. */
private const val PREVIEW_DELAY_MS = 430L

/** A little lighter than secondary text: it stands on pictures. */
internal val OnPicture = Color(0xFFD0D3D8)
private val RatingYellow = Color(0xFFF5C518)
internal val Badge = Color(0xDB0C0D10)
private val CardShape = RoundedCornerShape(12.dp)
private val CardColor = Color(0xFF1A1D24)

/** The browsing pages' text, without the theme's wide letter spacing. */
internal val BrowseText = TextStyle(letterSpacing = 0.sp)

/** A page under the top bar, which lies over the page's picture; [scroll] is the page's own. */
@Composable
internal fun LibraryFrame(top: LibraryTopBar, scroll: ScrollableState, content: @Composable BoxScope.() -> Unit) {
    ProvideTextStyle(BrowseText) {
        Box(Modifier.fillMaxSize().background(DesktopColors.Background)) {
            content()
            Column {
                TopBar(top, isScrolled = scroll.canScrollBackward)
                (top.library as? LibraryState.Ready)?.message?.let { Banner(it) }
            }
        }
    }
}

/** Where a page's text starts: under the top bar, and under its message while there is one. */
internal val LibraryTopBar.contentTop: Dp
    get() = if ((library as? LibraryState.Ready)?.message != null) 140.dp else 92.dp

/** A title's picture across the window, dark on the left and at the bottom, where the text and the rows are. */
@Composable
internal fun TitleBackdrop(path: String?, height: Dp, modifier: Modifier = Modifier, focusY: Float = -0.4f) {
    Box(modifier.fillMaxWidth().height(height)) {
        Crossfade(TmdbImages.wideBackdrop(path), animationSpec = tween(400)) { url ->
            RemoteImage(url, null, Modifier.fillMaxSize(), alignment = BiasAlignment(0f, focusY), placeholder = Color.Transparent)
        }
        val dark = DesktopColors.Background
        Box(
            Modifier.fillMaxSize()
                .background(Brush.horizontalGradient(0f to dark, 0.22f to dark.copy(alpha = 0.94f), 0.4f to dark.copy(alpha = 0.7f), 0.7f to dark.copy(alpha = 0f)))
                .background(
                    Brush.verticalGradient(
                        0f to dark.copy(alpha = 0.35f), 0.22f to dark.copy(alpha = 0f), 0.52f to dark.copy(alpha = 0.12f),
                        0.82f to dark.copy(alpha = 0.82f), 0.995f to dark
                    )
                )
        )
    }
}

/** A star, the rating and [facts]: "8.7  2022 · 1h 44m · Mystery". */
@Composable
internal fun RatingLine(rating: String?, facts: String, modifier: Modifier = Modifier, ratingSize: TextUnit = 20.sp, factsSize: TextUnit = 16.sp, color: Color = OnPicture) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (rating != null) {
            Icon(DesktopIcons.Star, contentDescription = "Rating", tint = RatingYellow, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(rating, color = DesktopColors.TextPrimary, fontSize = ratingSize, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
        }
        Text(facts, color = color, fontSize = factsSize, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun WatchBar(fraction: Float, modifier: Modifier = Modifier, track: Color = Color(0x3DFFFFFF)) {
    Box(modifier.height(5.dp).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(DesktopColors.Accent))
    }
}

/** The episode [card]'s play button starts, once it is known. */
@Composable
internal fun rememberNext(card: TitleCard, actions: TitleActions): ContinueWatchingItem? =
    key(card.key) { produceState(card.resume, card) { value = card.resume ?: actions.next(card) }.value }

/**
 * A poster (or, [isWide], a 16:9 picture). Resting the pointer on it opens the card over its neighbours, which stay where
 * they are: what the title is about, a play button and "Details". A click on the picture opens the title's page.
 */
@Composable
internal fun OpeningCard(
    card: TitleCard,
    actions: TitleActions,
    modifier: Modifier = Modifier,
    isWide: Boolean = false,
    showsRating: Boolean = false,
    caption: String? = card.caption,
    onOpened: () -> Unit = {},
    /** The page the card is on is this title's: it is marked and doesn't open. */
    isCurrent: Boolean = false
) {
    val width = if (isWide) WIDE_WIDTH else CARD_WIDTH
    val height = if (isWide) WIDE_HEIGHT else CARD_HEIGHT
    val panel = if (isWide) WIDE_WIDTH else PANEL_WIDTH
    val openWidth = if (isWide) WIDE_WIDTH else OPEN_POSTER_WIDTH
    val openHeight = if (isWide) WIDE_HEIGHT else OPEN_HEIGHT
    val shiftX = if (isWide) 0.dp else OPEN_SHIFT_X
    val shiftY = if (isWide) 0.dp else OPEN_SHIFT_Y
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val press = remember { MutableInteractionSource() }
    val focused by press.collectIsFocusedAsState()
    var open by remember { mutableStateOf(false) }
    var toLeft by remember { mutableStateOf(false) }
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val needed = with(LocalDensity.current) { (openWidth + panel + 12.dp - shiftX).toPx() }
    val opened by animateFloatAsState(if (open) 1f else 0f, tween(200))
    LaunchedEffect(hovered, isCurrent) {
        if (hovered && !isCurrent) {
            delay(OPEN_DELAY_MS)
            place[0]?.takeIf { it.isAttached }?.let { toLeft = it.positionInRoot().x + needed > it.findRootCoordinates().size.width }
            onOpened()
        }
        open = hovered && !isCurrent
    }
    val lit = !isCurrent && (hovered || focused || opened > 0f)
    var video by remember { mutableStateOf<State<ImageBitmap?>?>(null) }
    LaunchedEffect(open, actions.preview) {
        val preview = actions.preview
        if (!open || preview == null) return@LaunchedEffect
        try {
            delay(PREVIEW_DELAY_MS)
            preview(card) { video = it }
        } finally {
            video = null
        }
    }

    Column(modifier.zIndex(if (lit) 1f else 0f).width(width).onGloballyPositioned { place[0] = it }) {
        val pictureWidth = width + (openWidth - width) * opened
        val cardHeight = height + (openHeight - height) * opened
        Box(Modifier.size(width, height)) {
            Box(
                Modifier
                    .wrapContentSize(if (toLeft) Alignment.TopEnd else Alignment.TopStart, unbounded = true)
                    .offset(x = shiftX * (if (toLeft) opened else -opened), y = -shiftY * opened)
                    .size(pictureWidth + panel * opened, cardHeight)
                    .then(if (opened > 0f) Modifier.shadow(24.dp * opened, CardShape) else Modifier)
                    .halo(lit)
                    .clip(CardShape)
                    // Beside a stack's pictures the page shows, until the panel opens.
                    .background(CardColor.copy(alpha = if (card.collection == null) 1f else opened))
                    .hoverable(hover)
            ) {
                Box(
                    Modifier
                        .align(if (toLeft) Alignment.TopEnd else Alignment.TopStart)
                        .size(pictureWidth, cardHeight)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(press, indication = null, enabled = !isCurrent, role = Role.Button) { actions.open(card) }
                        .semantics { contentDescription = card.title }
                ) {
                    val stack = card.collection
                    if (stack != null) FilmStack(stack) else CardPicture(card, isWide, showsRating)
                    if (isWide) video?.let { PreviewPicture(it) }
                    if (isCurrent) {
                        Box(Modifier.fillMaxSize().background(DesktopColors.Background.copy(alpha = 0.45f)))
                        Text(
                            "This film", color = DesktopColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).background(Badge, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
                val playing = video.takeIf { !isWide }
                if (playing != null) {
                    PlayingCard(card, actions, playing)
                } else if (opened > 0f) {
                    Box(
                        Modifier
                            .align(if (toLeft) Alignment.TopStart else Alignment.TopEnd)
                            .width(panel * opened).fillMaxHeight()
                            .wrapContentWidth(if (toLeft) Alignment.End else Alignment.Start, unbounded = true)
                            .width(panel).fillMaxHeight().alpha(opened)
                    ) { card.collection?.let { CollectionPanel(it, actions) } ?: if (isWide) WidePanel(card, actions) else CardPanel(card, actions) }
                }
                if (lit || isCurrent) Box(Modifier.matchParentSize().border(2.dp, if (lit) Color.White else DesktopColors.TextTertiary, CardShape))
            }
        }
        Column(Modifier.alpha(1f - opened).padding(start = 2.dp, end = 2.dp, top = 9.dp)) {
            Text(card.title, color = DesktopColors.TextPrimary, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(caption.orEmpty(), color = DesktopColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Only this reads the frames, so a new one redraws the picture and nothing else. */
@Composable
internal fun PreviewPicture(video: State<ImageBitmap?>, modifier: Modifier = Modifier) {
    video.value?.let { Image(it, null, modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/** An open poster card while its film plays: the picture across the whole card, and what it is under it. */
@Composable
private fun BoxScope.PlayingCard(card: TitleCard, actions: TitleActions, video: State<ImageBitmap?>) {
    Column(
        Modifier
            .matchParentSize()
            .background(CardColor)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = null, indication = null, role = Role.Button) { actions.open(card) }
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { PreviewPicture(video) }
        Column(Modifier.padding(horizontal = 15.dp, vertical = 10.dp)) {
            Text(card.title, color = DesktopColors.TextPrimary, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CardButtons(card, actions, top = 9.dp)
        }
    }
}

/** A soft ring just outside the card. */
private fun Modifier.halo(show: Boolean): Modifier = if (!show) this else drawBehind {
    val out = 5.dp.toPx()
    drawRoundRect(Color(0x1FFFFFFF), Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(12.dp.toPx() + out))
}

@Composable
private fun BoxScope.CardPicture(card: TitleCard, isWide: Boolean, showsRating: Boolean) {
    val url = if (isWide) TmdbImages.backdrop(card.backdropPath) ?: TmdbImages.poster(card.posterPath) else TmdbImages.poster(card.posterPath)
    RemoteImage(url, null, Modifier.fillMaxSize())
    if (url == null) {
        Text(card.title, color = DesktopColors.TextPrimary, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(12.dp))
    }
    val rating = card.rating
    if (showsRating && rating != null) {
        Row(
            Modifier.padding(8.dp).height(26.dp).background(Badge, RoundedCornerShape(6.dp)).padding(start = 7.dp, end = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(DesktopIcons.Star, contentDescription = null, tint = RatingYellow, modifier = Modifier.size(15.dp))
            Text(rating, color = DesktopColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
    if (card.resume == null && card.progress.state == WatchState.WATCHED) WatchedBadge()
    if (card.watchedFraction > 0f) {
        WatchBar(card.watchedFraction, Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp).padding(bottom = 11.dp).fillMaxWidth(), track = Color(0xBF0C0D10))
    }
}

@Composable
internal fun BoxScope.WatchedBadge() {
    Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).background(Badge, CircleShape), contentAlignment = Alignment.Center) {
        Icon(DesktopIcons.Check, contentDescription = "Watched", tint = DesktopColors.Success, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun WidePanel(card: TitleCard, actions: TitleActions) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(card.title, color = DesktopColors.TextPrimary, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        card.note?.let { Text(it, color = DesktopColors.TextPrimary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 2.dp)) }
        Text(
            card.overview.orEmpty(), color = Color(0xFFC3C6CB), fontSize = 14.sp, lineHeight = 21.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp).weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DesktopButton(card.playLabel(rememberNext(card, actions)), onClick = { actions.play(card) }, icon = DesktopIcons.PlayArrow, plays = true)
            DesktopButton("Details", onClick = { actions.open(card) }, kind = DcButtonKind.Secondary, raised = true)
        }
    }
}

/** Beside an open poster; the buttons follow the description directly. */
@Composable
private fun CardPanel(card: TitleCard, actions: TitleActions) {
    Column(Modifier.fillMaxSize().padding(start = 15.dp, end = 12.dp, top = 16.dp)) {
        Text(card.title, color = DesktopColors.TextPrimary, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (card.progress.state == WatchState.IN_PROGRESS) card.note?.let {
            Text(it, color = DesktopColors.TextPrimary, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
        }
        RatingLine(card.rating, card.yearAndLength, Modifier.padding(top = 4.dp), ratingSize = 15.sp, factsSize = 13.sp, color = DesktopColors.TextSecondary)
        card.genres.firstOrNull()?.let { Text(it, color = DesktopColors.TextTertiary, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 1) }
        card.overview?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = OnPicture, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
        }
        CardButtons(card, actions)
    }
}

@Composable
private fun CardButtons(card: TitleCard, actions: TitleActions, top: Dp = 13.dp) = PanelButtons(top) {
    DesktopButton(card.playLabel(rememberNext(card, actions)), onClick = { actions.play(card) }, icon = DesktopIcons.PlayArrow, plays = true, small = true)
    DesktopButton("Details", onClick = { actions.open(card) }, kind = DcButtonKind.Secondary, raised = true, small = true)
}

/** A card's two buttons, under each other when the words are too long for one line. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PanelButtons(top: Dp = 13.dp, content: @Composable () -> Unit) {
    FlowRow(Modifier.padding(top = top), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** A row of [OpeningCard]s with its title and a [note]; [onSeeAll] puts [seeAll] at the end of that line; arrow buttons at its ends move it by a screenful. */
@Composable
internal fun TitleShelf(row: TitleRow, actions: TitleActions, count: Int? = null, onSeeAll: (() -> Unit)? = null, seeAll: String = "See all", note: String? = count?.toString()) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val height = if (row.isWide) WIDE_HEIGHT else CARD_HEIGHT
    Column(Modifier.padding(bottom = 34.dp)) {
        Row(Modifier.fillMaxWidth().height(32.dp).padding(horizontal = PAGE_MARGIN), verticalAlignment = Alignment.CenterVertically) {
            Text(row.title, color = DesktopColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (note != null) Text(note, color = DesktopColors.TextTertiary, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp))
            Spacer(Modifier.weight(1f))
            if (onSeeAll != null) SeeAll(seeAll, onSeeAll)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fit = ((maxWidth - PAGE_MARGIN * 2 + CARD_GAP) / ((if (row.isWide) WIDE_WIDTH else CARD_WIDTH) + CARD_GAP)).toInt()
            val move = { by: Int -> scope.launch { state.animateScrollToItem((state.firstVisibleItemIndex + by * (fit - 1).coerceAtLeast(1)).coerceAtLeast(0)) }; Unit }
            LazyRow(
                // The whole width, however few cards it has: an open card needs the room.
                modifier = Modifier.fillMaxWidth(),
                state = state,
                contentPadding = PaddingValues(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(CARD_GAP)
            ) {
                items(row.cards, key = { row.keyOf(it) }) { OpeningCard(it, actions, isWide = row.isWide, showsRating = row.showsRating, isCurrent = it.key == row.currentKey) }
            }
            if (state.canScrollBackward) ShelfArrow(DesktopIcons.ChevronLeft, "Previous", Modifier.padding(start = 6.dp), height) { move(-1) }
            if (state.canScrollForward) ShelfArrow(DesktopIcons.ChevronRight, "Next", Modifier.align(Alignment.TopEnd).padding(end = 12.dp), height) { move(1) }
        }
    }
}

@Composable
private fun ShelfArrow(icon: ImageVector, label: String, modifier: Modifier, cardHeight: Dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier
            .padding(top = 12.dp + cardHeight / 2 - 36.dp)
            .size(44.dp, 72.dp)
            .background(if (hovered) DesktopColors.SurfaceSelected else Color(0xF01E2128), CardShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = label, tint = DesktopColors.TextPrimary, modifier = Modifier.size(28.dp)) }
}

@Composable
private fun SeeAll(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (hovered) DesktopColors.SurfaceRaised else Color.Transparent)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Text(label, color = DesktopColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Icon(DesktopIcons.ChevronRight, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(20.dp))
    }
}

/** A choice in a row of them, light when [selected]: "Anime", "Films 12". */
@Composable
internal fun ChoiceChip(label: String, selected: Boolean, count: Int? = null, height: Dp = 38.dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val content = if (selected) DesktopColors.Background else DesktopColors.TextPrimary
    Row(
        Modifier
            .height(height)
            .desktopFocusRing(focused, height / 2)
            .background(if (selected) DesktopColors.TextPrimary else if (hovered) DesktopColors.SurfaceSelected else DesktopColors.SurfaceRaised, CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .selectable(selected, interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(label, color = content, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (count != null) Text(count.toString(), color = content.copy(alpha = 0.78f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
