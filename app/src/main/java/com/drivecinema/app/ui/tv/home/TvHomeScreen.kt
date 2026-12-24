package com.drivecinema.app.ui.tv.home

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.homeRows
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalContext
import com.drivecinema.app.ui.design.DcContentTint
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.DcTintIcon
import com.drivecinema.app.ui.design.DcTintText
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.tv.TvArtwork
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.mobile.home.MobileHomeUiState
import com.drivecinema.app.ui.tv.TvInitialFocus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape

/** TV Home's layout (M5-C3), in dp on the TV's 960 × 540 screen. */
internal object TvHomeLayout {
    val ScreenWidth = 960.dp
    /** What the focused card is, under the tabs. */
    val HeroTop = 74.dp
    /** Where the focused row's title is: the rows above it are cut off here. */
    val RowsTop = 214.dp
    /** From there to its cards, and what is left free under them. */
    val RowPivot = 30.dp
    val RowGap = 20.dp
    /** The backdrop's left edge: it fades in from the left. */
    val BackdropStart = 260.dp
    val BackdropHeight = 394.dp
}

/**
 * TV Home (FEAT-007, M5-C3): tabs at the top (Home, Films, Series, My Lists, Search, then the account chip), under them
 * what the focused card is, over its backdrop, and the rows below. The focused row scrolls up to the same place and the
 * tops of the next one's posters show under it. A card opens into its landscape picture once focus rests on it. The
 * first card starts focused; Back from a card, a tab or Settings focuses it again (Task M.3).
 *
 * Focus moves recompose only [TvHomeHero] and the cards that open and close (Task M.1): the backdrop changes once focus
 * rests, and the row titles' colours are read in the draw phase.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvHomeScreen(
    state: MobileHomeUiState,
    onCardClick: (TitleCard) -> Unit,
    onTab: (TvTab) -> Unit,
    onAccountClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cards = rememberTvCards()
    val firstCardFocus = remember { FocusRequester() }
    val homeTabFocus = remember { FocusRequester() }
    // The row that has the focus; the first one while the tabs have it.
    val currentRow = remember { mutableIntStateOf(0) }

    val context = LocalContext.current
    val density = LocalDensity.current
    val rows = remember(state.continueWatching, state.movies, state.series, state.progress, state.lists, state.tmdbCollections) {
        homeRows(state.continueWatching, state.filmCards, state.seriesCards, state.watchlist, state.collections)
    }
    // At a cold start the library arrives after the first frame: the Home tab has the focus until there is a card.
    TvInitialFocus(cards.returnFocus, ready = rows.isNotEmpty()) { runCatching { firstCardFocus.requestFocus() } }
    LaunchedEffect(rows.isEmpty()) {
        withFrameNanos { }
        if (rows.isEmpty()) runCatching { homeTabFocus.requestFocus() }
    }

    // The first card's backdrop shows once its focus has rested; it loads meanwhile (IMP-004).
    val firstBackdrop = rows.firstOrNull()?.cards?.first()?.backdropPath
    LaunchedEffect(cards, firstBackdrop) { cards.prefetcher.prefetch(TvArtwork.backdrop(context, firstBackdrop)) }

    // The card on top. While an arrow is held it waits for the release, like the backdrop.
    var focusedKey by remember { mutableStateOf<String?>(null) }
    val shownKey = remember { mutableStateOf<String?>(null) }
    LaunchedEffect(cards) {
        snapshotFlow { focusedKey to cards.backdrop.isDpadHeld }.collect { (key, held) -> if (!held) shownKey.value = key }
    }
    val hero = remember(rows) {
        derivedStateOf {
            rows.firstNotNullOfOrNull { row -> row.cards.find { row.keyOf(it) == shownKey.value } } ?: rows.firstOrNull()?.cards?.first()
        }
    }

    val pivot = with(density) { TvHomeLayout.RowPivot.toPx() }
    val columnScrolling = remember(pivot) { TvRowPivotSpec(pivot) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DcColors.Canvas)
            .trackDpadHold(cards.backdrop)
    ) {
        // Ambient backdrop of the focused card, once focus has rested (Task M.1), on the right behind the first row.
        TvAmbientBackdrop(
            state = cards.backdrop,
            height = TvHomeLayout.BackdropHeight,
            scrim = TvBackdropScrim.Home,
            label = "tv_home_backdrop_crossfade",
            modifier = Modifier.padding(start = TvHomeLayout.BackdropStart)
        )
        TvHomeHero({ hero.value }, Modifier.padding(top = TvHomeLayout.HeroTop, start = TvSideMargin, end = TvSideMargin))

        TvTopBar(TvTab.HOME, state.account, cards.returnFocus, homeTabFocus, onTab, onAccountClick)

        CompositionLocalProvider(LocalBringIntoViewSpec provides columnScrolling) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = TvHomeLayout.RowsTop)
                    .testTag("tv_home_rows"),
                // Room below, so the last row can scroll up too.
                contentPadding = PaddingValues(bottom = 240.dp)
            ) {
                itemsIndexed(rows, key = { _, row -> row.id }) { rowIndex, row ->
                    TvHomeRow(
                        row = row,
                        index = rowIndex,
                        currentRow = currentRow,
                        cards = cards,
                        onClick = onCardClick,
                        onFocused = { focusedKey = it },
                        cardModifier = { index ->
                            when {
                                rowIndex > 0 -> Modifier
                                index == 0 -> Modifier.focusRequester(firstCardFocus).focusProperties { up = homeTabFocus }
                                else -> Modifier.focusProperties { up = homeTabFocus }
                            }
                        }
                    )
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(34.dp).background(LowerFade))
    }
}

private val LowerFade = Brush.verticalGradient(listOf(DcColors.Canvas.copy(alpha = 0f), DcColors.Canvas.copy(alpha = 0.8f)))

/** One of Home's rows: its title, greyer while another row is the current one and with an arrow down to it, and its cards. */
@Composable
private fun TvHomeRow(
    row: TitleRow,
    index: Int,
    currentRow: MutableIntState,
    cards: TvCards,
    onClick: (TitleCard) -> Unit,
    onFocused: (key: String) -> Unit,
    cardModifier: (index: Int) -> Modifier
) {
    Column(
        modifier = Modifier
            .padding(bottom = TvHomeLayout.RowGap)
            .onFocusChanged { if (it.hasFocus) currentRow.intValue = index }
            .testTag("tv_home_row_$index")
    ) {
        Row(
            Modifier.fillMaxWidth().height(TvHomeLayout.RowPivot).padding(horizontal = TvSideMargin).padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val isCurrent = { currentRow.intValue == index }
            DcTintText(
                row.title, DcTheme.type.label.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
                color = { if (isCurrent()) DcColors.Text1 else DcColors.Text2 }
            )
            Icon(
                TvLineIcons.ChevronDown, contentDescription = null, tint = DcColors.Text3,
                modifier = Modifier.size(18.dp).graphicsLayer { alpha = if (isCurrent()) 0f else 1f }
            )
        }
        TvHomeCardRow(row, cards, onClick, onFocused, Modifier.focusRestorer(), cardModifier)
    }
}

/** Dims a row while it isn't the [current] one. Read in the draw phase: moving between rows redraws them, it recomposes nothing. */
internal fun Modifier.dimmedUnless(dimmed: Float, current: () -> Boolean): Modifier = graphicsLayer {
    alpha = if (current()) 1f else dimmed
    // Dims each draw call instead of the whole row in an offscreen buffer as wide as the screen (IMP-004).
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

@Composable
fun TvAccountChip(
    label: String,
    photoLink: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = DcControlColors(
        container = DcColors.Surface2,
        content = DcColors.Text1,
        focusedContainer = DcColors.Focus,
        focusedContent = DcColors.Text1
    )
    val tint = remember { DcContentTint() }
    val labelStyle = DcTheme.type.label.copy(fontSize = 14.sp)

    Row(
        modifier = modifier
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(
                    colors = colors,
                    cornerRadius = DcTokens.Radius.PILL.dp,
                    focusedScale = 1f,
                    recolorContent = false,
                    contentTint = tint,
                    style = DcFocusStyle.ElevatedPill
                )
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = onClick != null,
                role = Role.Button,
                onClick = { onClick?.invoke() }
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!photoLink.isNullOrEmpty()) {
            AsyncImage(
                model = photoLink,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
            )
        } else {
            DcTintIcon(TvLineIcons.Person, color = { tint.color(colors) }, modifier = Modifier.size(20.dp))
        }

        DcTintText(
            text = label,
            style = labelStyle,
            color = { tint.color(colors) }
        )
    }
}
