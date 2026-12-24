package com.drivecinema.app.ui.mobile.home

import com.drivecinema.app.ui.icons.AppIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import com.drivecinema.app.ui.TmdbImages
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import com.drivecinema.app.core.browse.ROW_LIMIT
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.homePicks
import com.drivecinema.app.core.browse.homeRows
import com.drivecinema.app.core.browse.resumeCards
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcIconButton
import com.drivecinema.app.ui.details.RatingLine
import com.drivecinema.app.ui.mobile.PhoneMargin
import com.drivecinema.app.ui.mobile.PhoneTitleActions
import com.drivecinema.app.ui.mobile.PhoneTitleRow
import com.drivecinema.app.ui.mobile.PhoneTopButtons
import com.drivecinema.app.ui.mobile.PhoneWatchBar
import com.drivecinema.app.ui.mobile.grid.LibraryKind
import java.time.LocalDate

/**
 * The phone's Home (FEAT-015): on top the title to go on with, or, with nothing started, one of the day's picks; under
 * it Continue Watching, the shelves, Films and Series. The picture goes under the status bar.
 */
@Composable
fun MobileHomeScreen(
    state: MobileHomeUiState,
    actions: PhoneTitleActions,
    /** "See all" of Films, Series or the Watchlist. */
    onSeeAll: (LibraryKind) -> Unit,
    onPairTvClick: (() -> Unit)? = null,
    onAccountClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** A TV is linked: the cast button gets a green dot. */
    tvLinked: Boolean = false
) {
    val films = state.filmCards
    val series = state.seriesCards
    val picks = remember(films, series) { homePicks(films + series, LocalDate.now().toEpochDay()) }
    var pick by rememberSaveable { mutableIntStateOf(0) }
    val resume = remember(state.continueWatching, films, series) { resumeCards(state.continueWatching.take(1), films, series).firstOrNull() }
    val hero = resume ?: if (picks.isEmpty()) null else picks[pick % picks.size]
    val rows = remember(state.continueWatching, films, series, state.lists, state.tmdbCollections) {
        homeRows(state.continueWatching, films, series, state.watchlist, state.collections)
    }

    LazyColumn(modifier.fillMaxSize().background(DcColors.Canvas).testTag("mobile_home"), contentPadding = PaddingValues(bottom = 28.dp)) {
        item(key = "hero") {
            Box {
                if (hero != null) HomeHero(hero, actions, onAnother = if (resume == null && picks.size > 1) { { pick++ } } else null)
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = PhoneMargin, end = 14.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "DriveCinema", color = DcColors.Brand, style = DcTheme.type.headline.copy(fontWeight = FontWeight.Black),
                        modifier = Modifier.weight(1f)
                    )
                    PhoneTopButtons(state.account, tvLinked, onPairTvClick, onAccountClick)
                }
            }
        }
        if (rows.isEmpty() && hero == null && !state.isLoading) {
            item(key = "empty") {
                Text("No films or series yet", style = DcTheme.type.body, color = DcColors.Text2, modifier = Modifier.padding(horizontal = PhoneMargin, vertical = 48.dp))
            }
        }
        items(rows, key = { it.id }) { row ->
            val seeAll = when (row.id) {
                TitleRow.FILMS -> LibraryKind.FILMS
                TitleRow.SERIES -> LibraryKind.SERIES
                TitleRow.WATCHLIST -> LibraryKind.LISTS
                else -> null
            }
            PhoneTitleRow(
                if (seeAll != null) row.copy(cards = row.cards.take(ROW_LIMIT)) else row, actions,
                onSeeAll = seeAll?.let { { onSeeAll(it) } }
            )
        }
    }
}

@Composable
private fun HomeHero(card: TitleCard, actions: PhoneTitleActions, onAnother: (() -> Unit)?) {
    val isResume = card.resume != null
    val dark = DcColors.Canvas
    val shade = remember { Brush.verticalGradient(0f to dark.copy(alpha = 0.55f), 0.24f to dark.copy(alpha = 0f), 0.5f to dark.copy(alpha = 0.2f), 0.78f to dark.copy(alpha = 0.86f), 1f to dark) }
    Box(Modifier.fillMaxWidth().heightIn(min = if (isResume) 420.dp else 500.dp).testTag("home_hero"), contentAlignment = Alignment.BottomStart) {
        AsyncImage(
            TmdbImages.detailsHeader(card.backdropPath, card.posterPath), contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()
        )
        Box(Modifier.matchParentSize().background(shade))
        // Room at the top for the bar, however large the text is.
        Column(Modifier.fillMaxWidth().padding(start = PhoneMargin, end = PhoneMargin, top = 120.dp)) {
            Text(if (isResume) "Continue where you left off" else "Tonight's pick, not started yet", style = DcTheme.type.label, color = DcColors.Text1)
            Text(card.title, style = DcTheme.type.display.copy(fontSize = 32.sp, lineHeight = 38.sp), color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            RatingLine(card.rating, if (isResume) card.resumeFacts else card.facts, DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 22.sp), ratingSize = 17.sp, Modifier.padding(top = 6.dp))
            if (isResume) {
                if (card.watchedFraction > 0f) PhoneWatchBar(card.watchedFraction, Modifier.padding(top = 12.dp))
            } else {
                Text(card.overview.orEmpty(), style = DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = DcColors.Text2, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
            val next by produceState(card.resume, card) { value = actions.next(card) }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DcButton(card.playLabel(next), onClick = { actions.play(card) }, icon = AppIcons.PlayArrow, modifier = Modifier.weight(1f).testTag("hero_play"))
                DcButton("Details", onClick = { actions.open(card) }, kind = DcButtonKind.Secondary, icon = AppIcons.Info, modifier = Modifier.testTag("hero_details"))
                if (onAnother != null) {
                    DcIconButton(AppIcons.Refresh, "Another pick", onAnother, Modifier.background(DcColors.Surface2, CircleShape).testTag("hero_another"))
                }
            }
        }
    }
}
