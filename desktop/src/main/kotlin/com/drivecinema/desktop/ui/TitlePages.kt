package com.drivecinema.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.runtimeText
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.metadata.MediaInfoFormat
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.player.WatchState
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.desktop.browse.MovieDetails
import com.drivecinema.desktop.browse.SeriesDetails
import com.drivecinema.desktop.ui.design.DesktopButton

/** A film's page (FEAT-013): its picture across the window, the copies with the one that plays, then similar films. */
@Composable
fun MovieDetailsScreen(
    details: MovieDetails?,
    related: List<TitleCard>,
    top: LibraryTopBar,
    actions: TitleActions,
    onPlay: (fromStart: Boolean) -> Unit,
    onBack: () -> Unit,
    /** After the other buttons: the app's [ListMenuButton]. */
    listButton: @Composable () -> Unit = {},
    collection: TitleCollection? = null
) {
    // Starts at the top once the film is there.
    val scroll = key(details == null) { rememberScrollState() }
    LibraryFrame(top, scroll) {
        if (details == null) {
            CircularProgressIndicator(color = DesktopColors.Accent, modifier = Modifier.align(Alignment.Center))
            BackPill(onBack, Modifier.padding(start = PAGE_MARGIN, top = top.contentTop))
            return@LibraryFrame
        }
        val progress = details.progress?.let { TitleProgress.of(it.positionMs, it.durationMs, it.isCompleted) } ?: TitleProgress()
        val card = TitleCard(movie = details.movie, progress = progress)
        TitleBackdrop(card.backdropPath, 900.dp, Modifier.graphicsLayer { translationY = -scroll.value.toFloat() }, focusY = -0.6f)
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = top.contentTop, bottom = 14.dp)) {
            Column(Modifier.padding(horizontal = PAGE_MARGIN)) {
                BackPill(onBack)
                PageTitle(card.title, 60.sp, 70.sp, Modifier.padding(top = 20.dp))
                RatingLine(card.rating, listOfNotNull(card.year?.toString(), runtimeText(details.movie.runtimeSeconds), genresText(card)).joinToString(" · "), Modifier.padding(top = 10.dp))
                card.overview?.takeIf { it.isNotBlank() }?.let { Text(it, color = OnPicture, fontSize = 17.sp, lineHeight = 27.sp, modifier = Modifier.padding(top = 14.dp).widthIn(max = 640.dp)) }
                val started = progress.state == WatchState.IN_PROGRESS
                if (started) {
                    Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        WatchBar(progress.fraction, Modifier.width(320.dp))
                        Text(progress.note.orEmpty(), color = OnPicture, fontSize = 14.sp)
                    }
                }
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesktopButton(card.playLabel(), onClick = { onPlay(false) }, icon = DesktopIcons.PlayArrow, large = true, plays = true)
                    if (started) DesktopButton("Start from beginning", onClick = { onPlay(true) }, kind = DcButtonKind.Secondary, raised = true, icon = DesktopIcons.Replay, large = true)
                    listButton()
                }
                if (details.sources.isNotEmpty()) Copies(details.sources)
            }
            Spacer(Modifier.height(36.dp))
            if (collection != null) {
                TitleShelf(collection.rowOn(details.movie), actions, onSeeAll = { actions.open(collection.card) }, seeAll = "Open collection", note = collection.countText)
            }
            if (related.isNotEmpty()) TitleShelf(TitleRow("related", "More Like This", related), actions)
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = HEADER_HEIGHT))
    }
}

private fun genresText(card: TitleCard): String? = card.genres.take(3).joinToString(", ").ifEmpty { null }

@Composable
private fun Copies(sources: List<MediaSourceEntity>) {
    Text("Available copies", color = DesktopColors.TextPrimary, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 26.dp, bottom = 10.dp))
    Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // They come in the order they would play.
        sources.forEachIndexed { index, source ->
            Row(
                Modifier.fillMaxWidth().height(46.dp).background(Color(0xD11E2128), RoundedCornerShape(10.dp)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(if (source.kind == SourceKind.DRIVE) DesktopIcons.Storage else DesktopIcons.DesktopWindows, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(20.dp))
                Text(if (source.kind == SourceKind.LOCAL) "This PC" else MediaInfoFormat.sourceLabel(source.kind), color = DesktopColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(100.dp))
                Text(MediaInfoFormat.infoLine(source, withSource = false, withLength = false).orEmpty(), color = Color(0xFFC3C6CB), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (index == 0) Text("Plays this one", color = DesktopColors.Success, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * A series' page (FEAT-013): seasons as tabs and short episode rows; beside them the still and description of the
 * episode under the pointer, or of [next], the one to go on with.
 */
@Composable
fun SeriesDetailsScreen(
    details: SeriesDetails?,
    next: ContinueWatchingItem?,
    top: LibraryTopBar,
    onPlayEpisode: (MediaItemEntity) -> Unit,
    onBack: () -> Unit,
    /** Task R.3: the series' Naming check; null hides the button. No badge yet (Task R.6). */
    onNamingCheck: (() -> Unit)? = null,
    /** After Play: the app's [ListMenuButton]. */
    listButton: @Composable () -> Unit = {}
) {
    val listState = key(details == null) { rememberLazyListState() }
    LibraryFrame(top, listState) {
        if (details == null) {
            CircularProgressIndicator(color = DesktopColors.Accent, modifier = Modifier.align(Alignment.Center))
            BackPill(onBack, Modifier.padding(start = PAGE_MARGIN, top = top.contentTop))
            return@LibraryFrame
        }
        val card = TitleCard(series = details.series)
        val nextEpisode = details.seasons.values.flatten().firstOrNull { it.id == next?.id }
        var pickedSeason by remember(card.key) { mutableStateOf<Int?>(null) }
        var lookedAt by remember(card.key) { mutableStateOf<String?>(null) }
        val season = pickedSeason ?: details.seasons.entries.firstOrNull { nextEpisode in it.value }?.key ?: details.seasons.keys.firstOrNull()
        val episodes = details.seasons[season].orEmpty()
        val shown = episodes.firstOrNull { it.id == lookedAt } ?: nextEpisode?.takeIf { it in episodes } ?: episodes.firstOrNull()

        TitleBackdrop(card.backdropPath, 900.dp)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val space = maxWidth - PAGE_MARGIN * 2
            val listWidth = (space * 0.52f).coerceAtMost(760.dp)
            LazyColumn(Modifier.width(listWidth + PAGE_MARGIN * 2).fillMaxHeight(), listState, contentPadding = PaddingValues(start = PAGE_MARGIN, end = PAGE_MARGIN, top = top.contentTop, bottom = 40.dp)) {
                item(key = "about") {
                    BackPill(onBack)
                    PageTitle(card.title, 56.sp, 66.sp, Modifier.padding(top = 18.dp))
                    val seasons = details.seasons.size
                    RatingLine(card.rating, listOfNotNull(card.year?.toString(), "$seasons season${if (seasons == 1) "" else "s"}", genresText(card)).joinToString(" · "), Modifier.padding(top = 8.dp))
                    card.overview?.takeIf { it.isNotBlank() }?.let { Text(it, color = OnPicture, fontSize = 16.sp, lineHeight = 25.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp).widthIn(max = 700.dp)) }
                    Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (next != null && nextEpisode != null) {
                            val left = WatchState.label(next.positionMs, next.durationMs, isCompleted = false)
                            DesktopButton(listOfNotNull(card.playLabel(next), left).joinToString(" · "), onClick = { onPlayEpisode(nextEpisode) }, icon = DesktopIcons.PlayArrow, large = true, plays = true)
                        }
                        listButton()
                        if (onNamingCheck != null) DesktopButton(SettingsLabels.NAMING_CHECK, onClick = onNamingCheck, kind = DcButtonKind.Secondary, raised = true, icon = DesktopIcons.InsertDriveFile, large = true)
                    }
                    FlowRow(Modifier.padding(top = 22.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        details.seasons.keys.forEach { number -> SeasonTab("Season $number", number == season) { pickedSeason = number; lookedAt = null } }
                    }
                }
                items(episodes, key = { it.id }) { episode ->
                    val saved = details.progress[episode.id]
                    EpisodeRow(
                        episode,
                        saved?.let { TitleProgress.of(it.positionMs, it.durationMs, it.isCompleted) } ?: TitleProgress(),
                        length = details.sources[episode.id]?.let { MediaInfoFormat.durationLabel(it.durationMs) },
                        hot = episode == shown,
                        onLook = { lookedAt = episode.id },
                        onPlay = { onPlayEpisode(episode) }
                    )
                }
            }
            if (shown != null) {
                val saved = details.progress[shown.id]
                EpisodePanel(
                    shown,
                    if (saved == null || saved.isCompleted) 0f else TitleProgress.of(saved.positionMs, saved.durationMs, false).fraction,
                    info = details.sources[shown.id]?.let { MediaInfoFormat.shortLine(it) },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = PAGE_MARGIN, bottom = 56.dp).width((space - listWidth - 48.dp).coerceAtMost(784.dp)),
                    onPlay = { onPlayEpisode(shown) }
                )
            }
        }
    }
}

@Composable
private fun SeasonTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        Modifier.width(IntrinsicSize.Max).clip(RoundedCornerShape(6.dp)).hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
            .selectable(selected, role = Role.Tab, onClick = onClick).padding(start = 12.dp, end = 12.dp, top = 8.dp)
    ) {
        Text(label, color = if (selected || hovered) DesktopColors.TextPrimary else DesktopColors.TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp).background(if (selected) DesktopColors.Accent else Color.Transparent, CircleShape))
    }
}

/** Resting the pointer (or the keyboard) on a row shows the episode beside the list; a click plays it. */
@Composable
private fun EpisodeRow(episode: MediaItemEntity, progress: TitleProgress, length: String?, hot: Boolean, onLook: () -> Unit, onPlay: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(hovered, focused) { if (hovered || focused) onLook() }
    val watched = progress.state == WatchState.WATCHED
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .padding(bottom = 4.dp)
            .fillMaxWidth()
            .height(56.dp)
            .background(if (hot) Color(0xFF262B37) else Color(0xB816181D), shape)
            .border(1.5.dp, if (hot) Color.White else Color.Transparent, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onPlay)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("${episode.episodeNumber ?: "?"}", color = DesktopColors.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 24.dp))
        Text(episode.title, color = if (watched) Color(0xFFC3C6CB) else DesktopColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (progress.fraction > 0f) WatchBar(progress.fraction, Modifier.width(90.dp), track = Color(0xFF4A4E58))
        (progress.note ?: length)?.let { Text(it, color = Color(0xFFC3C6CB), fontSize = 14.sp, maxLines = 1) }
        if (watched) Icon(DesktopIcons.CheckCircle, contentDescription = null, tint = DesktopColors.Success, modifier = Modifier.size(20.dp))
        if (hot) {
            Box(Modifier.size(34.dp).background(DesktopColors.Accent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(DesktopIcons.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun EpisodePanel(episode: MediaItemEntity, fraction: Float, info: String?, modifier: Modifier, onPlay: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).shadow(24.dp, shape).clip(shape).background(DesktopColors.SurfaceRaised)
                .border(1.dp, Color(0x24FFFFFF), shape).pointerHoverIcon(PointerIcon.Hand)
                .clickable(role = Role.Button, onClick = onPlay).semantics { contentDescription = "Play this episode" }
        ) {
            RemoteImage(TmdbImages.backdrop(episode.backdropPath ?: episode.posterPath), null, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.Center).size(76.dp).background(Color(0xBD0C0D10), CircleShape), contentAlignment = Alignment.Center) {
                Icon(DesktopIcons.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
            if (fraction > 0f) WatchBar(fraction, Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp).padding(bottom = 18.dp).fillMaxWidth(), track = Color(0xB30C0D10))
        }
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("E${episode.episodeNumber ?: "?"}. ${episode.title}", color = DesktopColors.TextPrimary, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (info != null) Text(info, color = DesktopColors.TextSecondary, fontSize = 14.sp, maxLines = 1)
        }
        // Always three lines high, so the picture stays in its place from one episode to the next.
        Text(episode.overview.orEmpty(), color = OnPicture, fontSize = 15.sp, lineHeight = 23.sp, minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
internal fun PageTitle(text: String, size: TextUnit, line: TextUnit, modifier: Modifier) {
    Text(text, color = DesktopColors.TextPrimary, fontSize = size, lineHeight = line, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
internal fun BackPill(onBack: () -> Unit, modifier: Modifier = Modifier) {
    WithTooltip(tooltipText("Back", "Esc"), modifier) {
        DesktopButton("Back", onClick = onBack, kind = DcButtonKind.Secondary, raised = true, icon = DesktopIcons.ArrowBack, small = true)
    }
}
