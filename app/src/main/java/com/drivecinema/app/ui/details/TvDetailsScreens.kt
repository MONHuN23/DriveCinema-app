package com.drivecinema.app.ui.details

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.semantics.text
import com.drivecinema.app.ui.design.DcIconButton
import com.drivecinema.app.ui.player.PlaybackTimeUtils
import com.drivecinema.app.ui.player.START_OVER_POSITION_MS
import com.drivecinema.app.ui.tv.LocalTvPreview
import com.drivecinema.app.ui.tv.PreviewVideo
import com.drivecinema.app.ui.tv.TvInitialFocus
import com.drivecinema.app.ui.tv.TvPreviewState
import com.drivecinema.app.ui.tv.WhileInFront
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.drivecinema.app.core.browse.COLLECTION_ROW
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.ratingText
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.metadata.MediaInfoFormat
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.collections.TvOpenCollectionTile
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.dcBleed
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.player.WatchState
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.app.ui.tv.home.TvCardRow
import com.drivecinema.app.ui.tv.home.TvPagePivotSpec
import com.drivecinema.app.ui.tv.home.TvPosterCardDefaults
import com.drivecinema.app.ui.tv.home.TvSideMargin
import com.drivecinema.app.ui.tv.home.dimmedUnless
import com.drivecinema.app.ui.tv.home.rememberTvCards
import com.drivecinema.app.ui.tv.home.trackDpadHold
import com.drivecinema.app.ui.tv.lists.LIST_BUTTON
import com.drivecinema.app.ui.tv.lists.TvListMenu
import com.drivecinema.app.ui.tv.lists.rememberTvListMenuState
import com.drivecinema.app.ui.tv.rememberTvReturnFocus

// Task P.5 (was M.4): the TV's film and series pages. The phone's layout put a full-width Play under a tall
// backdrop and four-line episode cards, so on the TV Play spanned the screen and the first episodes needed scrolling
// (user's photos, 2026-10-28). Here: the backdrop on the right, a left column, Play sized to its text, compact rows.

/** The left column's width (design §5: about 470 dp at the TV's 960 × 540 dp). */
private val COLUMN_WIDTH = 470.dp

/** Play is sized to its label, at least this wide and never wider than [PLAY_MAX_WIDTH] (about 40 % of the screen). */
private const val START_OVER_LABEL = "Start from beginning"

private val PLAY_MIN_WIDTH = 200.dp
/** The episode panel at the right: a 16:9 still with the episode's text under it. */
private val PANEL_WIDTH = 368.dp

internal val PLAY_MAX_WIDTH = 380.dp

/** Room for the focused Play, which grows to the right, before the next button. */
private val BUTTON_GAP = 18.dp

/**
 * The details header's picture (`TmdbImages.detailsHeader`, w1280, as on Home) on the right two thirds, fading into
 * the canvas with 5-stop horizontal and vertical scrims so titles, overviews, and episode previews remain crisp even
 * over bright backdrops (IMP-005).
 */
@Composable
private fun TvDetailsBackdrop(url: String?, contentDescription: String) {
    if (url == null) return
    val horizontalScrim = remember {
        Brush.horizontalGradient(
            0.00f to DcColors.Canvas,
            0.20f to DcColors.Canvas.copy(alpha = 0.94f),
            0.45f to DcColors.Canvas.copy(alpha = 0.65f),
            0.72f to DcColors.Canvas.copy(alpha = 0.18f),
            1.00f to DcColors.Canvas.copy(alpha = 0.28f)
        )
    }
    val verticalScrim = remember {
        Brush.verticalGradient(
            0.00f to DcColors.Canvas.copy(alpha = 0.40f),
            0.20f to Color.Transparent,
            0.52f to DcColors.Canvas.copy(alpha = 0.28f),
            0.80f to DcColors.Canvas.copy(alpha = 0.84f),
            1.00f to DcColors.Canvas
        )
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.68f).fillMaxHeight(0.78f)) {
            AsyncImage(model = url, contentDescription = contentDescription, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(horizontalScrim))
            Box(Modifier.fillMaxSize().background(verticalScrim))
        }
    }
}

/** Title, the facts line and the overview, at the top of the left column. */
@Composable
private fun TvHeader(title: String, facts: Facts, overview: String?, overviewLines: Int, titleLines: Int = 2) {
    Text(title, style = DcTheme.type.display, color = DcColors.Text1, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
    FactsText(facts, Modifier.padding(top = 6.dp).testTag("details_facts"))
    overview?.takeIf { it.isNotEmpty() }?.let {
        Text(
            it,
            style = DcTheme.type.body,
            color = DcColors.Text2,
            maxLines = overviewLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}

/**
 * Play, sized to its label; Up goes nowhere (the remote's Back leaves the page); Down goes to [downTo] when given (the
 * selected season's tab: the nearest tab below a wide button could be another season).
 */
@Composable
internal fun TvPlayButton(
    label: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester,
    downTo: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    DcButton(
        label,
        onClick = onClick,
        icon = TvLineIcons.Play,
        growFromStart = true,
        modifier = modifier
            .padding(top = 18.dp)
            .widthIn(min = PLAY_MIN_WIDTH, max = PLAY_MAX_WIDTH)
            .focusRequester(focusRequester)
            .focusProperties {
                up = FocusRequester.Cancel
                if (downTo != null) down = downTo
            }
            .testTag("details_play")
    )
}

/** Focuses Play once it is placed (it can be a frame late), then never again on this page (F-37). */
@Composable
private fun FocusPlayOnce(pageKey: String, hasPlay: Boolean, play: FocusRequester) {
    var done by remember(pageKey) { mutableStateOf(false) }
    LaunchedEffect(pageKey, hasPlay) {
        if (!hasPlay || done) return@LaunchedEffect
        repeat(5) {
            if (runCatching { play.requestFocus() }.getOrDefault(false)) {
                done = true
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
    }
}

/** Where a film's "More Like This" cards come to rest under the top once they have the focus. */
private val SHELF_PIVOT = 314.dp
/** The same when the film's collection has a row too: higher, so the next row shows under the one with the focus. */
private val TWO_SHELVES_PIVOT = 200.dp
private const val OPEN_COLLECTION = "open_collection"
/** What doesn't have the focus: the film above its shelf, and the shelf under the film. */
private const val FILM_BEHIND_ALPHA = 0.7f
private const val SHELF_BEHIND_ALPHA = 0.75f

/**
 * A film's page (FEAT-014): its picture fills the right side; title, facts, overview, the buttons and the copies are on
 * the left. Moving down slides the page up to "More Like This", whose cards open into an info panel.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvMovieDetailsScreen(
    movie: MediaItemEntity,
    progress: PlaybackProgressEntity?,
    onPlayClick: (startPositionMs: Long) -> Unit,
    modifier: Modifier = Modifier,
    /** In the order they would play. */
    copies: List<MediaSourceEntity> = emptyList(),
    related: List<TitleCard> = emptyList(),
    onRelatedClick: (TitleCard) -> Unit = {},
    lists: ListMenuActions? = null,
    collection: TitleCollection? = null,
    onCollectionClick: (TitleCollection) -> Unit = {}
) {
    val startPos = resumePosition(progress)
    val play = remember { FocusRequester() }
    val cards = rememberTvCards()
    // Back from a related film, or from naming a list, focuses what opened it again; any other visit starts on Play (F-37).
    val returning = remember(movie.id) { cards.returnFocus.openedKey != null }
    if (returning) {
        TvInitialFocus(cards.returnFocus, ready = related.isNotEmpty() || collection != null || cards.returnFocus.openedKey == LIST_BUTTON) { runCatching { play.requestFocus() } }
    } else {
        FocusPlayOnce(movie.id, hasPlay = true, play)
    }

    val listMenu = rememberTvListMenuState(cards.returnFocus)

    var focusedShelf by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val pivot = if (collection == null) SHELF_PIVOT else TWO_SHELVES_PIVOT
    val scrolling = remember(density, scroll, pivot) { TvPagePivotSpec(with(density) { pivot.toPx() }) { scroll.value } }

    Box(modifier.fillMaxSize().background(DcColors.Canvas).trackDpadHold(cards.backdrop)) {
        TvFilmBackdrop(TmdbImages.detailsHeader(movie.backdropPath, movie.posterPath), movie.title)
        CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Column(
                    Modifier
                        // The shelf starts at the screen's lower edge, whatever is above it.
                        .heightIn(min = 446.dp)
                        .padding(start = 48.dp, top = 34.dp, bottom = 20.dp)
                        .width(480.dp)
                        .graphicsLayer {
                            alpha = when {
                                focusedShelf == null -> 1f
                                collection == null -> FILM_BEHIND_ALPHA
                                // Only its last lines are left on the screen; the title stands there instead.
                                else -> 0f
                            }
                        }
                ) {
                    Text(movie.title, style = DcTheme.type.display, color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val runtime = movie.runtimeSeconds ?: DetailsViewModel.copyRuntimeSeconds(copies)
                    RatingLine(
                        ratingText(movie.voteAverage), TitleCard(movie.copy(runtimeSeconds = runtime)).facts, DcTheme.type.body, ratingSize = 18.sp,
                        Modifier.padding(top = 6.dp).testTag("details_facts")
                    )
                    movie.overview?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = DcTheme.type.body, color = DcColors.Text2, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                    }
                    Row(
                        // Up from the copies goes to Play, not to the button over their middle.
                        Modifier
                            .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Up) play.requestFocus() } }
                            .focusGroup()
                            // Three buttons are wider than the texts' column.
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .width(760.dp),
                        horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP)
                    ) {
                        val note = progress?.let { WatchState.label(it.positionMs, it.durationMs, it.isCompleted) }
                        TvPlayButton(
                            when {
                                startPos > 0 -> listOfNotNull("Resume", note?.takeIf { it.endsWith("left") }).joinToString(" · ")
                                progress?.isCompleted == true -> "Watch again"
                                else -> "Play"
                            },
                            onClick = { onPlayClick(startPos) },
                            focusRequester = play,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (startPos > 0L) {
                            DcButton(
                                START_OVER_LABEL,
                                onClick = { onPlayClick(START_OVER_POSITION_MS) },
                                kind = DcButtonKind.Secondary,
                                icon = AppIcons.Replay,
                                modifier = Modifier.padding(top = 18.dp).focusProperties { up = FocusRequester.Cancel }.testTag("details_start_over")
                            )
                        }
                        if (lists != null) {
                            DcButton(
                                lists.menu.label,
                                onClick = { listMenu.isOpen = true },
                                kind = DcButtonKind.Secondary,
                                icon = lists.menu.icon,
                                modifier = Modifier.padding(top = 18.dp).widthIn(max = 260.dp).then(listMenu.button).testTag("details_lists")
                            )
                        }
                    }
                    if (copies.isNotEmpty()) FilmCopies(copies)
                }
                @Composable
                fun Shelf(row: TitleRow, tag: String, note: String? = null, end: (@Composable () -> Unit)? = null) {
                    val first = remember { FocusRequester() }
                    Row(Modifier.padding(start = TvSideMargin, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(row.title, style = DcTheme.type.rowTitle.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Text1, modifier = Modifier.alignByBaseline())
                        if (note != null) Text(note, style = DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.alignByBaseline())
                    }
                    TvCardRow(
                        row, cards, onRelatedClick,
                        Modifier
                            .dimmedUnless(SHELF_BEHIND_ALPHA) { focusedShelf == row.id }
                            .onFocusChanged { if (it.hasFocus) focusedShelf = row.id else if (focusedShelf == row.id) focusedShelf = null }
                            .focusRestorer(first)
                            .testTag(tag),
                        cardModifier = { if (it == 0) Modifier.focusRequester(first) else Modifier },
                        end = end
                    )
                }
                if (collection != null) {
                    Shelf(remember(collection, movie) { collection.rowOn(movie) }, "movie_collection", collection.countText) {
                        TvOpenCollectionTile(
                            TvPosterCardDefaults.Shelf.poster, TvPosterCardDefaults.Shelf.height,
                            onClick = {
                                cards.returnFocus.opened(OPEN_COLLECTION)
                                onCollectionClick(collection)
                            },
                            cards.returnFocus.modifierFor(OPEN_COLLECTION)
                        )
                    }
                    if (related.isNotEmpty()) Spacer(Modifier.height(28.dp))
                }
                if (related.isNotEmpty()) Shelf(remember(related) { TitleRow("related", "More Like This", related) }, "movie_related")
                // Room below, so the shelf can slide up.
                if (related.isNotEmpty() || collection != null) Spacer(Modifier.height(if (collection == null) 46.dp else 160.dp))
            }
        }
        if (collection != null && focusedShelf == COLLECTION_ROW) {
            Text(
                movie.title, style = DcTheme.type.headline, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = TvSideMargin, top = 34.dp).width(600.dp).testTag("details_short_title")
            )
        }
        if (lists != null) TvListMenu(listMenu, lists)
    }
}

/** The film's picture from the left column to the right edge, over the whole height, fading into the canvas. */
@Composable
internal fun TvFilmBackdrop(url: String?, contentDescription: String) {
    if (url == null) return
    val canvas = DcColors.Canvas
    val side = remember { Brush.horizontalGradient(0f to canvas, 0.22f to canvas.copy(alpha = 0.86f), 0.58f to canvas.copy(alpha = 0.2f), 1f to Color.Transparent) }
    val down = remember { Brush.verticalGradient(0f to canvas.copy(alpha = 0.1f), 0.4f to Color.Transparent, 0.82f to canvas.copy(alpha = 0.8f), 1f to canvas) }
    Box(Modifier.fillMaxSize().padding(start = 300.dp)) {
        AsyncImage(
            model = url, contentDescription = contentDescription, contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0.56f, 0f), modifier = Modifier.fillMaxSize()
        )
        Box(Modifier.fillMaxSize().background(side).background(down))
    }
}

/** The copies, the one that plays first. The focus goes through them, so every one can be scrolled to and read out. */
@Composable
private fun FilmCopies(copies: List<MediaSourceEntity>) {
    Text("Available copies", style = DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
    Column(Modifier.testTag("movie_copies"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        copies.forEachIndexed { index, copy ->
            val interactionSource = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .dcFocusIndication(
                        interactionSource,
                        DcFocusIndication(
                            DcControlColors(DcColors.Surface2.copy(alpha = 0.9f), DcColors.Text1, DcColors.Focus, DcColors.Text1), 10.dp,
                            focusedScale = 1f, recolorContent = false, style = DcFocusStyle.ElevatedControl
                        )
                    )
                    .focusable(interactionSource = interactionSource)
                    .semantics(mergeDescendants = true) {}
                    .testTag("movie_copy_$index")
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    when (copy.kind) {
                        SourceKind.LOCAL -> TvLineIcons.Library
                        SourceKind.HOST -> TvLineIcons.Desktop
                        SourceKind.DRIVE -> TvLineIcons.Storage
                    },
                    contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(22.dp)
                )
                Text(copyPlace(copy.kind, "This TV"), style = DcTheme.type.label.copy(fontSize = 15.sp), color = DcColors.Text1, maxLines = 1, modifier = Modifier.widthIn(min = 52.dp))
                Text(
                    MediaInfoFormat.infoLine(copy, withSource = false, withLength = false).orEmpty(),
                    style = DcTheme.type.caption, color = DcColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                if (index == 0) Text("Plays this one", style = DcTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Success, maxLines = 1)
            }
        }
    }
}

@Composable
private fun TvColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxHeight().width(COLUMN_WIDTH + 48.dp).padding(start = 48.dp, top = 36.dp),
        content = content
    )
}

/**
 * Which episode the panel shows: the focused one at once. A held arrow key changes it only when released, so scrolling
 * a long season loads no stills. Only the panel reads [shownKey], so a focus move recomposes nothing else.
 */
@Stable
class EpisodePanelState {
    private var focusedKey: String? = null
    private var isKeyRepeating = false
    private var isKeyDown by mutableStateOf(false)
    private var keyPresses by mutableIntStateOf(0)

    /** Null while the focus is outside the episodes: the panel then shows the episode Play starts. */
    var shownKey: String? by mutableStateOf(null)
        private set

    /** The episode the focus rests on, a new value after every key press; null while a key is down. For the preview. */
    internal val resting: Resting? get() = shownKey?.takeIf { !isKeyDown }?.let { Resting(it, keyPresses) }

    fun onEpisodeFocused(key: String) {
        focusedKey = key
        if (!isKeyRepeating) shownKey = key
    }

    /** The episodes lost the focus (Up to the seasons). */
    fun clear() {
        focusedKey = null
        shownKey = null
    }

    /** Sees every key event on the page; never consumes it. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val isDown = event.type == KeyEventType.KeyDown
        if (isDown && !isKeyDown) keyPresses++
        isKeyDown = isDown
        if (event.key !in DpadArrows) return false
        isKeyRepeating = isDown && event.nativeKeyEvent.repeatCount > 0
        if (!isKeyRepeating) shownKey = focusedKey
        return false
    }

    internal data class Resting(val key: String, val keyPresses: Int)

    private companion object {
        val DpadArrows = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)
    }
}

internal fun episodeKey(episode: EpisodeItem): String = episode.id ?: "s${episode.season}e${episode.episode}"

/**
 * A series' details on the TV (Milestone M3): the backdrop on the right; on the left the title, facts, two lines of
 * overview, Play with the episode code and time left, the season tabs, and the season's episodes as compact rows,
 * the first ones on screen without scrolling. A panel on the right always shows one episode, in the same place: the
 * focused one, or the one Play starts.
 */
@Composable
fun TvSeriesDetailsScreen(
    series: SeriesEntity,
    state: SeriesDetailsState,
    onSeasonSelect: (Int) -> Unit,
    onEpisodeClick: (EpisodeItem) -> Unit,
    modifier: Modifier = Modifier,
    panel: EpisodePanelState = remember { EpisodePanelState() },
    /** Task R.2: the Naming check, right of Play (view-only on the TV); null hides it. */
    onNamingCheckClick: (() -> Unit)? = null,
    lists: ListMenuActions? = null
) {
    val seasonEpisodes = state.episodes.filter { it.season == state.selectedSeason }
    val nextEpisode = state.nextEpisode?.takeIf { it.isAvailable }
    val play = remember { FocusRequester() }
    val selectedTab = remember { FocusRequester() }
    val tabs = selectedTab.takeIf { state.seasons.isNotEmpty() }
    val returnFocus = rememberTvReturnFocus()
    val listMenu = rememberTvListMenuState(returnFocus)
    // Back from naming a list lands on its button.
    val returning = remember(series.id) { returnFocus.openedKey != null }
    if (returning) TvInitialFocus(returnFocus) { runCatching { play.requestFocus() } }
    else FocusPlayOnce(series.id, hasPlay = nextEpisode != null, play)

    Box(
        modifier
            .fillMaxSize()
            .background(DcColors.Canvas)
            .onPreviewKeyEvent { panel.onKeyEvent(it) }
    ) {
        TvDetailsBackdrop(TmdbImages.detailsHeader(series.backdropPath, series.posterPath), series.title)
        TvColumn {
            TvHeader(
                series.title,
                facts(series.year?.toString(), seasonCountText(state.seasons.size), voteAverage = series.voteAverage),
                series.overview,
                overviewLines = 2,
                titleLines = 1
            )
            Row(horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP)) {
                if (nextEpisode != null) {
                    // Measured after the other buttons, so they always show whole. The time left is in the panel too.
                    TvPlayButton(
                        playEpisodeLabel(nextEpisode).let { if (lists == null) it else it.substringBefore(" · ") },
                        onClick = { onEpisodeClick(nextEpisode) },
                        focusRequester = play,
                        downTo = tabs,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (onNamingCheckClick != null) {
                    DcButton(
                        SettingsLabels.NAMING_CHECK,
                        onClick = onNamingCheckClick,
                        kind = DcButtonKind.Secondary,
                        icon = TvLineIcons.File,
                        modifier = Modifier
                            .padding(top = 18.dp)
                            .focusProperties {
                                up = FocusRequester.Cancel
                                if (tabs != null) down = tabs
                            }
                            .testTag("details_naming_check")
                    )
                }
                if (lists != null) {
                    // Only the bookmark: the panel's still is right of these.
                    DcIconButton(
                        lists.menu.icon, lists.menu.label, onClick = { listMenu.isOpen = true },
                        Modifier
                            .padding(top = 18.dp)
                            .focusProperties { if (tabs != null) down = tabs }
                            .then(listMenu.button)
                            .testTag("details_lists"),
                        onImage = true
                    )
                }
            }
            if (state.seasons.isNotEmpty()) {
                SeasonTabs(
                    state.seasons,
                    selected = state.selectedSeason,
                    onSelect = onSeasonSelect,
                    modifier = Modifier.padding(top = 14.dp).width(COLUMN_WIDTH).dcBleed(DcFocusRoom),
                    tabModifier = { season -> if (season == state.selectedSeason) Modifier.focusRequester(selectedTab) else Modifier }
                )
            }
            key(state.selectedSeason) {
                // Room at the list's ends and when scrolling, so the focused row's scale and ring aren't clipped (P.7).
                DcFocusRoomScrolling { LazyColumn(
                    state = rememberLazyListState(),
                    modifier = Modifier
                        .width(COLUMN_WIDTH)
                        .weight(1f)
                        .onFocusChanged { if (!it.hasFocus) panel.clear() }
                        .testTag("tv_episode_list"),
                    contentPadding = PaddingValues(top = DcFocusRoom, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(seasonEpisodes, key = { _, it -> episodeKey(it) }, contentType = { _, _ -> "episode" }) { index, episode ->
                        TvEpisodeRow(
                            episode,
                            onClick = { onEpisodeClick(episode) },
                            onFocused = panel::onEpisodeFocused,
                            upTo = tabs?.takeIf { index == 0 }
                        )
                    }
                } }
            }
        }
        val preview = LocalTvPreview.current
        if (preview != null) FollowEpisodes(preview, panel, state.episodes)
        EpisodePanel(
            panel,
            state.episodes,
            start = nextEpisode ?: seasonEpisodes.firstOrNull(),
            fallbackBackdropPath = series.backdropPath ?: series.posterPath,
            preview = preview,
            modifier = Modifier.padding(start = 544.dp, top = 172.dp).width(PANEL_WIDTH)
        )
        if (lists != null) TvListMenu(listMenu, lists)
    }
}

/** A compact row's look: calm OLED elevated slate with crisp border and left #E50914 bar when focused (IMP-005). */
private val tvEpisodeRowColors = DcControlColors(
    container = Color.Transparent,
    content = DcColors.Text1,
    focusedContainer = DcColors.Focus,
    focusedContent = DcColors.Text1
)

/**
 * One episode in one 48 dp line: number, title, its copy's length, the watched check or the time left. [upTo]: the
 * first row's Up goes to the selected season's tab.
 */
@Composable
private fun TvEpisodeRow(episode: EpisodeItem, onClick: () -> Unit, onFocused: (String) -> Unit, upTo: FocusRequester?) {
    val interactionSource = remember { MutableInteractionSource() }
    val key = episodeKey(episode)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .onFocusChanged { if (it.isFocused) onFocused(key) }
            .focusProperties { if (upTo != null) up = upTo }
            .testTag("tv_episode_$key")
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(
                    colors = tvEpisodeRowColors,
                    cornerRadius = DcTokens.Radius.CONTROL.dp,
                    focusedScale = 1.018f,
                    style = DcFocusStyle.ElevatedRow
                )
            )
            .clickable(enabled = episode.isAvailable, interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // One line, wider for running numbers: One Piece's "1141" wrapped to "11 / 41" in 24 dp (F-48).
        Text(
            "${episode.episode}", style = DcTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Text2,
            maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 24.dp)
        )
        Text(
            episode.title.ifEmpty { "Episode ${episode.episode}" },
            style = DcTheme.type.body,
            color = if (episode.isAvailable) DcColors.Text1 else DcColors.Text3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        when {
            !episode.isAvailable -> Text("Missing on Drive", style = DcTheme.type.caption, color = DcColors.Danger)
            episode.isCompleted -> Icon(TvLineIcons.CheckCircle, contentDescription = "Watched", tint = DcColors.Text2, modifier = Modifier.size(20.dp))
            episode.positionMs > 0 -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                episode.watchedFraction()?.let { TvProgressBar(it, Color(0xFF4A4E58), Modifier.width(56.dp)) }
                WatchState.label(episode.positionMs, episode.durationMs, false)?.let {
                    Text(it, style = DcTheme.type.caption.copy(fontWeight = FontWeight.Medium), color = DcColors.Text1)
                }
            }
            else -> episode.info?.let { Text(it.substringBefore(" · "), style = DcTheme.type.caption, color = DcColors.Text2) }
        }
    }
}

/** How much of a started episode was watched, or null when it isn't started or its length is unknown. */
private fun EpisodeItem.watchedFraction(): Float? =
    if (isCompleted || positionMs <= 0 || durationMs <= 0) null else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

@Composable
private fun TvProgressBar(fraction: Float, track: Color, modifier: Modifier = Modifier) {
    Box(modifier.height(4.dp).background(track, RoundedCornerShape(2.dp))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(DcColors.Brand, RoundedCornerShape(2.dp)))
    }
}

/** FEAT-008: plays the episode the focus rests on in the panel's still; every key press stops it. */
@Composable
private fun FollowEpisodes(preview: TvPreviewState, panel: EpisodePanelState, episodes: List<EpisodeItem>) {
    val current by rememberUpdatedState(episodes)
    WhileInFront(preview, panel) {
        snapshotFlow { panel.resting }.collectLatest { resting ->
            val episode = resting?.let { row -> current.find { episodeKey(it) == row.key } }?.takeIf { it.isAvailable }
            val id = episode?.id?.takeIf { it.isNotEmpty() } ?: return@collectLatest
            delay(TvPreviewState.REST_MILLIS)
            preview.play(id, id)
        }
    }
}

/** One episode's still, title, facts and overview, always in the same place. [start] shows while no episode has the focus. */
@Composable
private fun EpisodePanel(
    panel: EpisodePanelState,
    episodes: List<EpisodeItem>,
    start: EpisodeItem?,
    fallbackBackdropPath: String?,
    preview: TvPreviewState?,
    modifier: Modifier = Modifier
) {
    val episode = panel.shownKey?.let { shown -> episodes.find { episodeKey(it) == shown } } ?: start ?: return
    Column(modifier.testTag("tv_episode_panel")) {
        PanelStill(episode, fallbackBackdropPath, preview)
        Text(
            episodeTitle(episode),
            style = DcTheme.type.rowTitle.copy(fontWeight = FontWeight.SemiBold),
            color = DcColors.Text1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 14.dp)
        )
        episodeFacts(episode)?.let { FactsText(it, Modifier.padding(top = 2.dp), style = DcTheme.type.caption) }
        episode.overview?.takeIf { it.isNotEmpty() }?.let {
            Text(
                it,
                style = DcTheme.type.caption,
                color = DcColors.Text2,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/** The panel's picture, with "Watched", or where a started episode resumes from; or the preview, once it has a picture. */
@Composable
private fun PanelStill(episode: EpisodeItem, fallbackBackdropPath: String?, preview: TvPreviewState?) {
    val playing = preview?.playing?.takeIf { it.key == episode.id }
    val shape = RoundedCornerShape(DcTokens.Radius.CARD.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(207.dp)
            .dropShadow(shape, Shadow(radius = 38.dp, color = Color.Black.copy(alpha = 0.6f), offset = DpOffset(0.dp, 18.dp)))
            .clip(shape)
            .background(DcColors.Surface2)
    ) {
        preview?.surface?.let { PreviewVideo(preview, it, Modifier.fillMaxSize()) }
        // Over the video, which has no picture yet, or keeps the last one's frame for a moment.
        if (playing == null) {
            Box(Modifier.fillMaxSize().background(DcColors.Surface2)) {
                TmdbImages.panelStill(episode.stillPath ?: fallbackBackdropPath)?.let {
                    AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
        if (playing != null) {
            StillChip(TvLineIcons.Muted, "Preview")
            if (playing.durationMs > 0) {
                StillProgress(
                    formatMinutes(playing.positionMs),
                    PlaybackTimeUtils.calculateProgress(playing.positionMs, playing.durationMs),
                    endLabel = formatMinutes(playing.durationMs)
                )
            }
        } else {
            if (episode.isCompleted) StillChip(TvLineIcons.CheckCircle, "Watched")
            episode.watchedFraction()?.let { StillProgress("Resume from ${formatMinutes(episode.positionMs)}", it) }
        }
        Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.14f), shape))
    }
}

@Composable
private fun StillChip(icon: ImageVector, label: String) {
    Row(
        Modifier
            .padding(12.dp)
            .height(28.dp)
            .background(DcColors.Canvas.copy(alpha = 0.84f), RoundedCornerShape(DcTokens.Radius.TAG.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(16.dp))
        Text(label, style = DcTheme.type.caption.copy(fontWeight = FontWeight.Medium), color = DcColors.Text1)
    }
}

/** A label over a progress bar along the still's bottom edge. */
@Composable
private fun BoxScope.StillProgress(label: String, fraction: Float, endLabel: String? = null) {
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(92.dp)
            .background(Brush.verticalGradient(listOf(DcColors.Canvas.copy(alpha = 0f), DcColors.Canvas.copy(alpha = 0.88f))))
            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (text in listOfNotNull(label, endLabel)) {
                Text(text, style = DcTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Text1)
            }
        }
        TvProgressBar(
            fraction,
            Color.White.copy(alpha = 0.28f),
            Modifier.fillMaxWidth().semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
        )
    }
}
