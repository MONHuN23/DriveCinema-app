package com.drivecinema.app.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.collections.FilmStack
import com.drivecinema.app.ui.collections.ThisFilm
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcIconButton
import com.drivecinema.app.ui.details.RatingLine
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.mobile.home.AccountUiState
import com.drivecinema.app.ui.player.WatchState

/** The phone screens' side margin. */
internal val PhoneMargin = 16.dp

/** What a title's card can do on the phone. */
@Immutable
class PhoneTitleActions(
    val open: (TitleCard) -> Unit,
    /** Goes on with the title: a film where it was left, a series with its next episode. */
    val play: (TitleCard) -> Unit,
    /** Null while no TV is linked. */
    val playOnTv: ((TitleCard) -> Unit)? = null,
    /** The episode [play] would start, for the button's words. */
    val next: suspend (TitleCard) -> ContinueWatchingItem? = { it.resume },
    /** A long press on a card: its quick card. */
    val quickLook: (TitleCard) -> Unit = open
)

/**
 * A film or series: the picture with its badges, the title, and a line about it. A tap opens it, or, for something
 * started (a wide card), goes on with it; a long press shows the quick card.
 */
@Composable
internal fun PhoneTitleCard(card: TitleCard, actions: PhoneTitleActions, modifier: Modifier = Modifier, isWide: Boolean = false, showsRating: Boolean = false, isCurrent: Boolean = false) {
    Column(
        modifier
            // Rounder corners would cut into the text at the bottom.
            .clip(RoundedCornerShape(4.dp))
            .combinedClickable(
                enabled = !isCurrent,
                role = Role.Button,
                onLongClickLabel = "Show more about it",
                // A collection's page is as short as a quick card.
                onLongClick = if (card.collection == null) { { actions.quickLook(card) } } else null,
                onClickLabel = if (card.resume != null) "Play" else null,
                onClick = { if (card.resume != null) actions.play(card) else actions.open(card) }
            )
    ) {
        val rating = card.rating.takeIf { showsRating }
        if (card.collection != null) {
            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                FilmStack(card.collection!!) { film ->
                    AsyncImage(TmdbImages.poster(film.posterPath), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        } else Box(Modifier.fillMaxWidth().aspectRatio(if (isWide) 16f / 9f else 2f / 3f).clip(RoundedCornerShape(12.dp)).background(DcColors.Surface2)) {
            val url = if (isWide) TmdbImages.wideCard(card.backdropPath ?: card.posterPath) else TmdbImages.poster(card.posterPath)
            if (url != null) {
                AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(AppIcons.Movie, contentDescription = null, tint = DcColors.Text3, modifier = Modifier.align(Alignment.Center).size(32.dp))
            }
            if (isCurrent) ThisFilm()
            if (rating != null) {
                Row(
                    Modifier.padding(6.dp).height(24.dp).background(DcColors.Canvas.copy(alpha = 0.86f), RoundedCornerShape(6.dp)).padding(start = 6.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(AppIcons.Star, contentDescription = "Rated", tint = DcColors.RatingStar, modifier = Modifier.size(14.dp))
                    Text(rating, style = DcTheme.type.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = DcColors.Text1)
                }
            }
            if (card.resume == null && card.progress.state == WatchState.WATCHED) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).background(DcColors.Canvas.copy(alpha = 0.86f), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Icon(AppIcons.Check, contentDescription = "Watched", tint = DcColors.Success, modifier = Modifier.size(16.dp)) }
            }
            if (card.watchedFraction > 0f) {
                PhoneWatchBar(card.watchedFraction, Modifier.align(Alignment.BottomCenter).padding(8.dp), height = 4.dp, track = DcColors.Canvas.copy(alpha = 0.76f))
            }
        }
        Text(
            card.title, style = DcTheme.type.label.copy(lineHeight = 18.sp), color = DcColors.Text1,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp)
        )
        val about = card.collection?.countText ?: if (card.resume != null || card.progress.state == WatchState.IN_PROGRESS) card.note
        else listOfNotNull(card.year?.toString(), card.genres.firstOrNull()).joinToString(" · ")
        Text(about.orEmpty(), style = DcTheme.type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp), color = DcColors.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A row of cards under its title, with a [note] below that; [onSeeAll] puts [seeAll] at the end of the title's line. */
@Composable
internal fun PhoneTitleRow(row: TitleRow, actions: PhoneTitleActions, modifier: Modifier = Modifier, onSeeAll: (() -> Unit)? = null, seeAll: String = "See all", note: String? = null) {
    Column(modifier.padding(top = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = PhoneMargin), verticalAlignment = Alignment.CenterVertically) {
            PhoneRowTitle(row.title, Modifier.weight(1f))
            if (onSeeAll != null) {
                Row(
                    Modifier.height(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "$seeAll ${row.title}", onClick = onSeeAll)
                        .padding(start = 12.dp, end = 8.dp).testTag("see_all_${row.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(seeAll, style = DcTheme.type.label, color = DcColors.Text2)
                    Icon(AppIcons.ChevronRight, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (note != null) Text(note, style = DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.padding(start = PhoneMargin, bottom = 10.dp))
        LazyRow(
            Modifier.padding(top = if (onSeeAll != null) 0.dp else 10.dp).testTag("phone_row_${row.id}"),
            contentPadding = PaddingValues(horizontal = PhoneMargin), horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(row.cards, key = { row.keyOf(it) }) { PhoneTitleCard(it, actions, Modifier.width(if (row.isWide) 212.dp else 122.dp), row.isWide, row.showsRating, isCurrent = it.key == row.currentKey) }
        }
    }
}

@Composable
internal fun PhoneRowTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = DcTheme.type.title.copy(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold), color = DcColors.Text1,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.semantics { heading() }
    )
}

@Composable
internal fun PhoneWatchBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 5.dp, track: Color = Color.White.copy(alpha = 0.25f)) {
    LinearProgressIndicator(
        progress = { fraction }, modifier = modifier.fillMaxWidth().height(height).clip(CircleShape),
        color = DcColors.Brand, trackColor = track, gapSize = 0.dp, drawStopIndicator = {}
    )
}

/** A choice in a row of chips, light when it is the [selected] one. */
@Composable
internal fun PhoneChip(text: String, selected: Boolean, modifier: Modifier = Modifier, count: Int? = null, onClick: () -> Unit) {
    val content = if (selected) DcColors.Ink else DcColors.Text1
    Row(
        modifier.height(44.dp).clip(CircleShape).background(if (selected) DcColors.Text1 else DcColors.Surface2)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text, style = DcTheme.type.label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis,
            // Not a weight: in a row that scrolls sideways that is no width at all (BUG-018).
            modifier = Modifier.widthIn(max = 190.dp)
        )
        if (count != null) Text(count.toString(), style = DcTheme.type.label.copy(fontWeight = FontWeight.Medium), color = content.copy(alpha = 0.8f))
    }
}

/** The round cast button (link a TV; a green dot once one is linked) and the account's picture (Settings). */
@Composable
internal fun PhoneTopButtons(account: AccountUiState, tvLinked: Boolean, onPairTv: (() -> Unit)?, onAccount: (() -> Unit)?) {
    Row {
        if (onPairTv != null) PhoneCastButton(tvLinked, onPairTv)
        if (onAccount != null) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onAccount)
                    .semantics { contentDescription = "Account and settings" }.testTag("home_account"),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(44.dp).background(DcColors.Surface1.copy(alpha = 0.72f), CircleShape), contentAlignment = Alignment.Center) {
                    if (account.photoLink.isNullOrEmpty()) {
                        Icon(AppIcons.Person, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(24.dp))
                    } else {
                        AsyncImage(account.photoLink, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(32.dp).clip(CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PhoneCastButton(tvLinked: Boolean, onClick: () -> Unit) {
    Box {
        DcIconButton(AppIcons.Cast, if (tvLinked) "Pair TV (a TV is linked)" else "Pair TV", onClick, Modifier.testTag("home_pair_tv"), onImage = true)
        if (tvLinked) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 8.dp).size(11.dp).background(DcColors.Surface1, CircleShape)
                    .padding(2.dp).background(DcColors.SuccessDot, CircleShape).testTag("home_tv_linked_dot")
            )
        }
    }
}

/** What a long press on a card shows: the title in short, with Play, Play on TV and Details. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneQuickCard(card: TitleCard, actions: PhoneTitleActions, onClose: () -> Unit) {
    val next by produceState(card.resume, card) { value = actions.next(card) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = DcColors.Surface1,
        dragHandle = null,
        contentWindowInsets = { WindowInsets.navigationBars }
    ) {
        Box(Modifier.verticalScroll(rememberScrollState()).testTag("quick_card")) {
            AsyncImage(TmdbImages.backdrop(card.backdropPath), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(188.dp))
            Box(Modifier.fillMaxWidth().height(189.dp).background(Brush.verticalGradient(0f to DcColors.Surface1.copy(alpha = 0.1f), 0.55f to DcColors.Surface1.copy(alpha = 0.5f), 1f to DcColors.Surface1)))
            Box(Modifier.align(Alignment.TopCenter).padding(top = 10.dp).size(40.dp, 4.dp).background(Color.White.copy(alpha = 0.7f), CircleShape))
            Column(Modifier.padding(start = PhoneMargin, end = PhoneMargin, top = 104.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    AsyncImage(
                        TmdbImages.poster(card.posterPath), contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp, 144.dp).clip(RoundedCornerShape(12.dp)).background(DcColors.Surface3)
                    )
                    Column {
                        Text(card.title, style = DcTheme.type.headline.copy(fontSize = 24.sp, lineHeight = 30.sp), color = DcColors.Text1, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        RatingLine(card.rating, card.facts, DcTheme.type.body, ratingSize = 17.sp, Modifier.padding(top = 4.dp))
                        card.note?.let {
                            val watched = card.resume == null && card.progress.state == WatchState.WATCHED
                            Text(it, style = DcTheme.type.label, color = if (watched) DcColors.Success else DcColors.Text1, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                card.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 22.sp), color = DcColors.Text2, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                }
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DcButton(card.playLabel(next), onClick = { onClose(); actions.play(card) }, icon = AppIcons.PlayArrow, modifier = Modifier.weight(1f).testTag("quick_play"))
                    actions.playOnTv?.let { send ->
                        DcButton("Play on TV", onClick = { onClose(); send(card) }, kind = DcButtonKind.Secondary, icon = AppIcons.Tv, modifier = Modifier.weight(1f).testTag("quick_play_on_tv"))
                    }
                }
                DcButton("Details", onClick = { onClose(); actions.open(card) }, kind = DcButtonKind.Secondary, modifier = Modifier.padding(top = 10.dp).fillMaxWidth().testTag("quick_details"))
            }
        }
    }
}
