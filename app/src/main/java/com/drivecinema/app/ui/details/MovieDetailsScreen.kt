package com.drivecinema.app.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.ratingText
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.metadata.MediaInfoFormat
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcIconButton
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.mobile.PhoneCastButton
import com.drivecinema.app.ui.mobile.PhoneMargin
import com.drivecinema.app.ui.mobile.PhoneRowTitle
import com.drivecinema.app.ui.mobile.PhoneTitleActions
import com.drivecinema.app.ui.mobile.PhoneTitleRow
import com.drivecinema.app.ui.mobile.PhoneWatchBar
import com.drivecinema.app.ui.player.PlaybackTimeUtils
import com.drivecinema.app.ui.player.START_OVER_POSITION_MS
import com.drivecinema.app.ui.player.WatchState
import java.util.Locale

/** Where a film goes on: 0 (its start) until 10 s of it were watched, and once it is finished. */
fun resumePosition(progress: PlaybackProgressEntity?): Long =
    progress?.takeIf { !it.isCompleted && it.positionMs > 10_000L }?.positionMs ?: 0L

/**
 * A film's page on the phone (FEAT-015): its picture with the title on it, how far it was watched, Play, the overview,
 * every copy with the one that plays marked, and "More Like This".
 */
@Composable
fun MovieDetailsScreen(
    movie: MediaItemEntity,
    progress: PlaybackProgressEntity?,
    onPlayClick: (startPositionMs: Long) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The available copies, in the order they are tried. */
    copies: List<MediaSourceEntity> = emptyList(),
    related: List<TitleCard> = emptyList(),
    /** What the cards under "More Like This" do. */
    cardActions: PhoneTitleActions = PhoneTitleActions({}, {}),
    /** Milestone D: "Play on TV"; null hides it (no TV linked). */
    onPlayOnTvClick: (() -> Unit)? = null,
    onPairTvClick: (() -> Unit)? = null,
    lists: ListMenuActions? = null,
    collection: TitleCollection? = null
) {
    val startPos = resumePosition(progress)
    val playFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.yield()
        runCatching { playFocusRequester.requestFocus() }
    }

    Box(modifier = modifier.fillMaxSize().background(DcColors.Canvas)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 28.dp)) {
            val runtime = movie.runtimeSeconds ?: DetailsViewModel.copyRuntimeSeconds(copies)
            PhoneDetailsHeader(
                TmdbImages.detailsHeader(movie.backdropPath, movie.posterPath), 360.dp, movie.title,
                ratingText(movie.voteAverage), TitleCard(movie.copy(runtimeSeconds = runtime)).facts
            ) {
                if (progress != null && startPos > 0L) {
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val fraction = PlaybackTimeUtils.calculateProgress(startPos, progress.durationMs)
                        if (fraction > 0f) PhoneWatchBar(fraction, Modifier.weight(1f))
                        WatchState.label(startPos, progress.durationMs, isCompleted = false)?.let {
                            Text(it, style = DcTheme.type.body, color = DcColors.Text2)
                        }
                    }
                }
                DcButton(
                    if (startPos > 0L) "Resume" else if (progress?.isCompleted == true) "Watch again" else "Play",
                    onClick = { onPlayClick(startPos) },
                    icon = AppIcons.PlayArrow,
                    modifier = Modifier.padding(top = 12.dp).fillMaxWidth().focusRequester(playFocusRequester).testTag("details_play")
                )
                if (onPlayOnTvClick != null || startPos > 0L || lists != null) {
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (onPlayOnTvClick != null) PlayOnTvButton(onPlayOnTvClick, Modifier.weight(1f))
                        if (startPos > 0L) {
                            DcButton(
                                "From the start", onClick = { onPlayClick(START_OVER_POSITION_MS) }, kind = DcButtonKind.Secondary,
                                icon = AppIcons.Replay, modifier = Modifier.weight(1f).testTag("details_from_start")
                            )
                        }
                        if (lists != null) PhoneListButton(lists)
                    }
                }
                movie.overview?.takeIf { it.isNotEmpty() }?.let {
                    FoldedOverview(it, Modifier.padding(top = 18.dp), lines = 3, more = "Show more", less = "Show less")
                }
                if (copies.isNotEmpty()) FilmCopies(copies)
            }
            if (collection != null) {
                PhoneTitleRow(
                    remember(collection, movie) { collection.rowOn(movie) }, cardActions,
                    onSeeAll = { cardActions.open(collection.card) }, seeAll = "Open", note = collection.countText
                )
            }
            if (related.isNotEmpty()) PhoneTitleRow(TitleRow("related", "More Like This", related), cardActions)
        }
        PhoneDetailsBar(onBackClick, tvLinked = onPlayOnTvClick != null, onPairTvClick)
    }
}

@Composable
private fun FilmCopies(copies: List<MediaSourceEntity>) {
    PhoneRowTitle("Available copies", Modifier.padding(top = 24.dp, bottom = 10.dp))
    Column(Modifier.testTag("movie_copies"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        copies.forEachIndexed { index, copy ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).background(DcColors.Surface2, RoundedCornerShape(DcTokens.Radius.CARD.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                val icon = when (copy.kind) {
                    SourceKind.LOCAL -> AppIcons.Smartphone
                    SourceKind.HOST -> AppIcons.DesktopWindows
                    SourceKind.DRIVE -> AppIcons.Storage
                }
                Icon(icon, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f)) {
                    Text(copyPlace(copy.kind, "This phone"), style = DcTheme.type.label.copy(fontSize = 15.sp), color = DcColors.Text1)
                    MediaInfoFormat.infoLine(copy, withSource = false, withLength = false)?.let {
                        Text(it, style = DcTheme.type.caption.copy(fontSize = 13.sp), color = DcColors.Text3)
                    }
                }
                if (index == 0) Text("Plays this one", style = DcTheme.type.label.copy(fontSize = 13.sp), color = DcColors.Success)
            }
        }
    }
}

/** The top of a phone page: the picture ([pictureHeight] high) fading out under the title, the facts and [content]. */
@Composable
internal fun PhoneDetailsHeader(
    pictureUrl: String?,
    pictureHeight: Dp,
    title: String,
    rating: String?,
    facts: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Box {
        val dark = DcColors.Canvas
        val shade = remember { Brush.verticalGradient(0f to dark.copy(alpha = 0.55f), 0.34f to dark.copy(alpha = 0f), 0.6f to dark.copy(alpha = 0.25f), 1f to dark) }
        AsyncImage(pictureUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(pictureHeight))
        Box(Modifier.fillMaxWidth().height(pictureHeight + 1.dp).background(shade))
        Column(Modifier.fillMaxWidth().padding(start = PhoneMargin, end = PhoneMargin, top = pictureHeight - 102.dp)) {
            Text(title, style = DcTheme.type.display.copy(fontSize = 32.sp, lineHeight = 38.sp), color = DcColors.Text1, modifier = Modifier.semantics { heading() })
            RatingLine(rating, facts, DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 22.sp), ratingSize = 17.sp, Modifier.padding(top = 6.dp).testTag("details_facts"))
            content()
        }
    }
}

@Composable
internal fun phoneOverviewStyle(): TextStyle = DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 22.sp)

/** Back and the cast button, over the picture; they stay while the page scrolls. */
@Composable
internal fun PhoneDetailsBar(onBack: () -> Unit, tvLinked: Boolean, onPairTv: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        DcIconButton(AppIcons.ArrowBack, contentDescription = "Back", onClick = onBack, onImage = true)
        if (onPairTv != null) PhoneCastButton(tvLinked, onPairTv)
    }
}

internal fun formatMinutes(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
