package com.drivecinema.app.ui.details

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.ratingText
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.mobile.PhoneTitleActions
import com.drivecinema.app.ui.mobile.PhoneTitleRow
import com.drivecinema.app.ui.mobile.PhoneWatchBar
import com.drivecinema.app.ui.player.PlaybackTimeUtils
import com.drivecinema.app.ui.player.WatchState
import com.drivecinema.app.ui.setup.SettingsLabels

/**
 * A series' page on the phone (FEAT-015): its picture with the title on it, the overview, Play with the episode it
 * starts, the seasons as tabs with their episodes, and "More Like This".
 */
@Composable
fun SeriesDetailsScreen(
    series: SeriesEntity,
    state: SeriesDetailsState,
    onSeasonSelect: (Int) -> Unit,
    onEpisodeClick: (EpisodeItem) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    related: List<TitleCard> = emptyList(),
    /** What the cards under "More Like This" do. */
    cardActions: PhoneTitleActions = PhoneTitleActions({}, {}),
    /** Milestone D: "Play on TV" for an episode; null hides it (no TV linked). */
    onPlayOnTvClick: ((EpisodeItem) -> Unit)? = null,
    onPairTvClick: (() -> Unit)? = null,
    /** Task R.2: the Naming check (this series' files against TMDB); null hides it. */
    onNamingCheckClick: (() -> Unit)? = null,
    lists: ListMenuActions? = null
) {
    val seasonEpisodes = state.episodes.filter { it.season == state.selectedSeason }
    val nextEpisode = state.nextEpisode
    val playFocusRequester = remember { FocusRequester() }

    // F-37: Play gets the initial focus once per series. Progress and copies re-emit (player returned, a sync) with
    // new EpisodeItems; keying on nextEpisode moved the focus back to Play while the user scrolled the episodes.
    val hasPlay = nextEpisode != null && nextEpisode.isAvailable
    var initialFocusDone by remember(series.id) { mutableStateOf(false) }
    LaunchedEffect(series.id, hasPlay) {
        if (!hasPlay || initialFocusDone) return@LaunchedEffect
        // Play is in a lazy item, which can be laid out a frame after this effect starts: try on the next frames.
        repeat(5) {
            if (runCatching { playFocusRequester.requestFocus() }.getOrDefault(false)) {
                initialFocusDone = true
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(DcColors.Canvas)) {
        LazyColumn(modifier = Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 28.dp)) {
            item(key = "header", contentType = "header") {
                val facts = listOfNotNull(series.year?.toString(), seasonCountText(state.seasons.size), TitleCard(series = series).genres.firstOrNull())
                PhoneDetailsHeader(
                    TmdbImages.detailsHeader(series.backdropPath, series.posterPath), 340.dp, series.title,
                    ratingText(series.voteAverage), facts.joinToString(" · ")
                ) {
                    series.overview?.takeIf { it.isNotEmpty() }?.let { FoldedOverview(it) }
                    if (nextEpisode != null && hasPlay) {
                        DcButton(
                            playEpisodeLabel(nextEpisode),
                            onClick = { onEpisodeClick(nextEpisode) },
                            icon = AppIcons.PlayArrow,
                            modifier = Modifier.padding(top = 12.dp).fillMaxWidth().focusRequester(playFocusRequester).testTag("details_play")
                        )
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (onPlayOnTvClick != null && nextEpisode != null && hasPlay) PlayOnTvButton({ onPlayOnTvClick(nextEpisode) }, Modifier.weight(1f))
                        if (onNamingCheckClick != null) {
                            DcButton(
                                SettingsLabels.NAMING_CHECK,
                                onClick = onNamingCheckClick,
                                kind = DcButtonKind.Secondary,
                                icon = AppIcons.InsertDriveFile,
                                modifier = Modifier.weight(1f).testTag("details_naming_check")
                            )
                        }
                        if (lists != null) PhoneListButton(lists)
                    }
                }
            }
            if (state.seasons.isNotEmpty()) {
                item(key = "seasons", contentType = "seasons") {
                    SeasonTabs(
                        state.seasons,
                        selected = state.selectedSeason,
                        onSelect = onSeasonSelect,
                        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
                    )
                }
            }
            items(seasonEpisodes, key = { it.id ?: "s${it.season}e${it.episode}" }, contentType = { "episode" }) { episode ->
                EpisodeRowItem(
                    episode = episode,
                    fallbackBackdropPath = series.backdropPath ?: series.posterPath,
                    onClick = { onEpisodeClick(episode) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                    onPlayOnTvClick = onPlayOnTvClick?.takeIf { episode.isAvailable }?.let { send -> { send(episode) } }
                )
            }
            if (related.isNotEmpty()) item(key = "related") { PhoneTitleRow(TitleRow("related", "More Like This", related), cardActions) }
        }
        PhoneDetailsBar(onBackClick, tvLinked = onPlayOnTvClick != null, onPairTvClick)
    }
}

/** The overview's first [lines]; [more] shows the rest, when there is more. */
@Composable
internal fun FoldedOverview(text: String, modifier: Modifier = Modifier.padding(top = 10.dp), lines: Int = 2, more: String = "More", less: String = "Less") {
    var open by rememberSaveable { mutableStateOf(false) }
    var isCut by remember(text) { mutableStateOf(false) }
    Text(
        text, style = phoneOverviewStyle(), color = DcColors.Text2, maxLines = if (open) Int.MAX_VALUE else lines, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!open) isCut = it.hasVisualOverflow }, modifier = modifier
    )
    if (isCut || open) {
        Text(
            if (open) less else more, style = DcTheme.type.label, color = DcColors.Text1,
            modifier = Modifier.clickable(role = Role.Button) { open = !open }.padding(top = 12.dp, bottom = 12.dp, end = 16.dp).testTag("overview_more")
        )
    }
}

/**
 * One episode on the phone: the still, "2. Title", and "Watched", the time left or its length; the one being watched
 * is on a lighter ground with a play mark. With a linked TV a long press offers "Play on TV".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeRowItem(
    episode: EpisodeItem,
    fallbackBackdropPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Milestone D: this episode on the linked TV; null without one. */
    onPlayOnTvClick: (() -> Unit)? = null
) {
    var menuOpen by remember { mutableStateOf(false) }
    val watch = WatchState.of(episode.positionMs, episode.isCompleted)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DcTokens.Radius.CARD.dp))
            .background(if (watch == WatchState.IN_PROGRESS) DcColors.Surface2 else Color.Transparent)
            .combinedClickable(
                enabled = episode.isAvailable,
                role = Role.Button,
                onLongClickLabel = if (onPlayOnTvClick != null) "Play on TV" else null,
                onLongClick = if (onPlayOnTvClick != null) { { menuOpen = true } } else null,
                onClick = onClick
            )
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(132.dp, 74.dp).clip(RoundedCornerShape(DcTokens.Radius.CONTROL.dp)).background(DcColors.Surface2)) {
            TmdbImages.wideCard(episode.stillPath ?: fallbackBackdropPath)?.let {
                AsyncImage(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (watch == WatchState.IN_PROGRESS && episode.durationMs > 0) {
                PhoneWatchBar(
                    PlaybackTimeUtils.calculateProgress(episode.positionMs, episode.durationMs),
                    Modifier.align(Alignment.BottomCenter).padding(8.dp), height = 4.dp, track = DcColors.Canvas.copy(alpha = 0.76f)
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                "${episode.episode}. ${episode.title.ifEmpty { "Episode ${episode.episode}" }}", style = DcTheme.type.rowTitle,
                color = if (episode.isAvailable) DcColors.Text1 else DcColors.Text3, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            val note = if (episode.isAvailable) WatchState.label(episode.positionMs, episode.durationMs, episode.isCompleted) ?: episode.info else "Missing on Drive"
            note?.let { Text(it, style = DcTheme.type.body, color = DcColors.Text3, modifier = Modifier.padding(top = 2.dp).testTag("episode_info_line")) }
            DropdownMenu(menuOpen, { menuOpen = false }, containerColor = DcColors.Surface3) {
                DropdownMenuItem(
                    text = { Text("Play on TV", style = DcTheme.type.body, color = DcColors.Text1) },
                    leadingIcon = { Icon(AppIcons.Tv, contentDescription = null, tint = DcColors.Text1) },
                    onClick = {
                        menuOpen = false
                        onPlayOnTvClick?.invoke()
                    },
                    modifier = Modifier.testTag("episode_play_on_tv")
                )
            }
        }
        when (watch) {
            WatchState.WATCHED -> Icon(AppIcons.Check, contentDescription = null, tint = DcColors.Success, modifier = Modifier.padding(end = 6.dp).size(24.dp))
            WatchState.IN_PROGRESS -> Box(Modifier.size(38.dp).background(DcColors.Brand, CircleShape), contentAlignment = Alignment.Center) {
                Icon(AppIcons.PlayArrow, contentDescription = null, tint = DcColors.OnBrand, modifier = Modifier.size(24.dp))
            }
            WatchState.NOT_STARTED -> Unit
        }
    }
}
