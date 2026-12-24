package com.drivecinema.app.ui.naming

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.naming.NamingGuideState
import com.drivecinema.app.core.naming.NamingLibraryTitle
import com.drivecinema.app.core.naming.NamingPick
import com.drivecinema.app.core.naming.NamingSearchKind
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.core.naming.NamePart
import com.drivecinema.app.core.naming.NameParts
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcBanner
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.DcStatusChip
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.tv.TvInitialFocus
import com.drivecinema.app.ui.tv.TvReturnFocus
import com.drivecinema.app.ui.tv.home.TvPosterCard
import com.drivecinema.app.ui.tv.rememberTvReturnFocus

/**
 * The TV's naming helper (UI task ui/tv-browse-naming, FEAT-011), without copy buttons: the library's titles before a search, the
 * results with their names, and a picked title's folders and files, whose folders it can ask the PC for (FEAT-031). The search field starts focused, a pick focuses
 * its season (or the film's name), and Back focuses the picked result again. Every episode takes the focus, so the
 * remote scrolls through a season.
 */
@Composable
internal fun TvNamingHelper(state: NamingGuideState, actions: NamingHelperActions, library: List<NamingLibraryTitle>, folders: FolderAsking?, modifier: Modifier = Modifier) {
    val picked = state.picked
    val key = pickKey(picked)
    val fieldFocus = remember { FocusRequester() }
    val pickedFocus = remember { FocusRequester() }
    val returnFocus = rememberTvReturnFocus()
    val resultsList = rememberLazyListState()

    TvInitialFocus(returnFocus) { runCatching { fieldFocus.requestFocus() } }
    val pickedReady = when (picked) {
        is NamingPick.Series -> !picked.isLoading
        is NamingPick.Film -> !picked.isLoading
        null -> false
    }
    LaunchedEffect(key, pickedReady) {
        if (key == null) {
            // Back from a pick: the result it came from (a frame later, once the list is placed again).
            withFrameNanos { }
            returnFocus.restore()
        } else if (pickedReady) {
            repeat(5) {
                if (runCatching { pickedFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                withFrameNanos { }
            }
        }
    }

    Column(modifier.fillMaxSize().background(DcColors.Canvas).padding(start = 48.dp - DcFocusRoom, end = 48.dp - DcFocusRoom, top = 26.dp)) {
        when (picked) {
            null -> {
                Row(Modifier.padding(horizontal = DcFocusRoom), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Text(NamingTexts.HELPER_TITLE, style = DcTheme.type.headline, color = DcColors.Text1, modifier = Modifier.semantics { heading() })
                    NamingSearchField(state, actions, Modifier.weight(1f).focusRequester(fieldFocus))
                    NamingChoice(NamingSearchKind.entries, state.kind, NamingTexts::kindLabel, actions.setKind, "naming_kind", height = 52.dp)
                }
                Column(Modifier.padding(horizontal = DcFocusRoom)) {
                    if (!state.tmdbAvailable) DcBanner(NamingTexts.NEEDS_TMDB, Modifier.padding(top = 14.dp).testTag("naming_needs_tmdb"), kind = DcBannerKind.Warning)
                    if (state.searchFailed) DcBanner(NamingTexts.TMDB_FAILED, Modifier.padding(top = 14.dp), kind = DcBannerKind.Error)
                }
                if (state.seriesResults == null && state.filmResults == null) TvStart(state, library, actions, returnFocus)
                else TvResults(state, actions, returnFocus, resultsList)
            }
            is NamingPick.Series -> TvSeries(picked, actions, folders, pickedFocus)
            is NamingPick.Film -> TvFilm(picked, folders, pickedFocus)
        }
    }
}

@Composable
private fun TvStart(state: NamingGuideState, library: List<NamingLibraryTitle>, actions: NamingHelperActions, returnFocus: TvReturnFocus) {
    val titles = library.filter { it.kind == state.kind }
    Row(Modifier.fillMaxSize().padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f)) {
            if (titles.isNotEmpty() && state.tmdbAvailable) {
                Text(NamingTexts.FROM_LIBRARY, style = DcTheme.type.title, color = DcColors.Text1, modifier = Modifier.padding(start = DcFocusRoom))
                Text(NamingTexts.TV_LIBRARY_HELP, style = DcTheme.type.body, color = DcColors.Text2, modifier = Modifier.padding(start = DcFocusRoom, top = 2.dp, bottom = 6.dp))
                DcFocusRoomScrolling {
                    LazyRow(contentPadding = PaddingValues(DcFocusRoom), horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.testTag("naming_library")) {
                        items(titles, key = { it.tmdbId }) { title ->
                            TvPosterCard(
                                title = title.title,
                                posterPath = title.posterPath,
                                backdropPath = null,
                                onClick = {
                                    // Back from its names goes to the results, where it is too.
                                    returnFocus.opened(if (title.kind == NamingSearchKind.SERIES) seriesResultKey(title.tmdbId) else filmResultKey(title.tmdbId))
                                    actions.pickFromLibrary(title)
                                },
                                modifier = Modifier.testTag("naming_library_${title.tmdbId}"),
                                width = 114.dp
                            )
                        }
                    }
                }
            }
        }
        NamingCard(NamingTexts.HOW_BUILT, Modifier.width(332.dp).padding(end = DcFocusRoom)) {
            LabelledName("The Lego Movie (2014).mkv", "Title", "Year")
            LabelledName("Breaking Bad S01E01.mkv", "Series", "Season, episode")
            NamingTree(listOf(LibraryNames.SERIES_FOLDER, "Breaking Bad (2008)", "Season 01"))
        }
    }
}

/** A name with what each part of it is written underneath. */
@Composable
private fun LabelledName(name: String, title: String, key: String) {
    Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        NameParts.of(name).forEach { part ->
            val isKey = part.kind == NamePart.Kind.KEY
            Column(Modifier.width(IntrinsicSize.Max)) {
                NamingName(part.text.trim())
                Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(2.dp).background(if (isKey) Color(0xFF8AB4FF) else DcColors.Outline))
                Text(
                    if (isKey) key else if (part.kind == NamePart.Kind.TITLE) title else "File type",
                    style = DcTheme.type.caption.copy(fontSize = 12.sp),
                    color = DcColors.Text2,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TvResults(state: NamingGuideState, actions: NamingHelperActions, returnFocus: TvReturnFocus, list: LazyListState) {
    val series = state.seriesResults.orEmpty()
    val films = state.filmResults.orEmpty()
    val count = series.size + films.size
    if (count == 0) {
        Box(Modifier.padding(start = DcFocusRoom, top = 14.dp)) { NoResults(state.query) }
        return
    }
    Text(
        NamingTexts.tvResults(count, state.kind),
        style = DcTheme.type.body,
        color = DcColors.Text2,
        modifier = Modifier.padding(start = DcFocusRoom, top = 18.dp, bottom = 4.dp).testTag("naming_result_count")
    )
    DcFocusRoomScrolling {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().testTag("naming_helper_list"),
            contentPadding = PaddingValues(start = DcFocusRoom, end = DcFocusRoom, top = DcFocusRoom, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(series, key = { "s${it.metadata.tmdbId}" }) { result ->
                val key = seriesResultKey(result.metadata.tmdbId)
                ResultRow(
                    result.metadata,
                    NamingSearchKind.SERIES,
                    animated = result.animated,
                    name = NamingGuide.seriesPreview(result, series).folderName,
                    onClick = { returnFocus.opened(key); actions.pickSeries(result) },
                    modifier = returnFocus.modifierFor(key).testTag("naming_$key")
                )
            }
            items(films, key = { "f${it.tmdbId}" }) { film ->
                val key = filmResultKey(film.tmdbId)
                ResultRow(
                    film,
                    NamingSearchKind.FILMS,
                    animated = false,
                    name = NamingGuide.filmPreview(film, state.extension),
                    onClick = { returnFocus.opened(key); actions.pickFilm(film) },
                    modifier = returnFocus.modifierFor(key).testTag("naming_$key")
                )
            }
        }
    }
}

/** The way back in words (the remote's Back does it), and whether the app finds the title by the name shown. */
@Composable
private fun TvPickedTop(isLoading: Boolean, warning: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = DcFocusRoom), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(AppIcons.ArrowBack, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(22.dp))
        Text(NamingTexts.HELPER_TITLE, style = DcTheme.type.label, color = DcColors.Text2, modifier = Modifier.padding(end = 14.dp))
        when {
            isLoading -> Unit
            warning == null -> DcStatusChip(NamingTexts.FOUND, kind = DcStatusKind.Success)
            else -> NamingNote(warning, warning = true)
        }
    }
}

@Composable
private fun TvSeries(picked: NamingPick.Series, actions: NamingHelperActions, folders: FolderAsking?, firstFocus: FocusRequester) {
    val show = picked.result.metadata
    val plan = picked.plan
    val section = picked.openSection
    TvPickedTop(plan == null, NamingTexts.folderCheck(picked.folderFindsShow))
    Row(Modifier.fillMaxSize().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DcFocusRoomScrolling {
            LazyColumn(
                Modifier.width(240.dp + DcFocusRoom * 2).fillMaxHeight().focusGroup().testTag("naming_seasons"),
                contentPadding = PaddingValues(start = DcFocusRoom, end = DcFocusRoom, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "title") {
                    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        NamingPoster(show.posterPath, 120.dp, Modifier.testTag("naming_picked_poster"))
                        Text(show.title, style = DcTheme.type.title, color = DcColors.Text1, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(NamingTexts.kindLine(show.year, NamingSearchKind.SERIES), style = DcTheme.type.body, color = DcColors.Text2)
                    }
                }
                items(if (plan == null) emptyList() else picked.orderedSections, key = { it.season }) { s ->
                    DcPill(
                        NamingTexts.seasonChoice(s.season, picked.episodeCount(s.season)),
                        onClick = { actions.openSeason(s.season) },
                        white = s.isOpen,
                        height = 44.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (s.season == (section?.season ?: picked.orderedSections.first().season)) Modifier.focusRequester(firstFocus) else Modifier)
                            .semantics { selected = s.isOpen }
                            .testTag("naming_season_${s.season}")
                    )
                }
            }
        }
        DcFocusRoomScrolling {
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight().focusGroup().testTag("naming_helper_list"),
                contentPadding = PaddingValues(start = DcFocusRoom, end = DcFocusRoom, top = DcFocusRoom, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    picked.isLoading -> item { NamingLoading() }
                    plan == null -> item { Failed(Modifier.focusRequester(firstFocus)) { actions.pickSeries(picked.result) } }
                    section == null -> Unit
                    else -> {
                        val table = section.table
                        item(key = "folders") {
                            NamingCard {
                                Text(NamingTexts.SERIES_FOLDER, style = DcTheme.type.caption, color = DcColors.Text2)
                                NamingName("${LibraryNames.SERIES_FOLDER}/${picked.folderName}", Modifier.testTag("naming_folder"), style = DcTheme.type.rowTitle)
                                if (table != null) {
                                    Text(NamingTexts.SEASON_FOLDER, style = DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.padding(top = 10.dp))
                                    table.seasonFolders.forEach { NamingName(it, style = DcTheme.type.rowTitle) }
                                }
                            }
                        }
                        if (folders != null && table != null && table.seasonFolders.isNotEmpty()) {
                            item(key = "ask") { TvAskForSeasons(folders, picked, table.seasonFolders) }
                        }
                        val layouts = NamingTexts.layouts(section)
                        if (layouts.size > 1) {
                            item(key = "layouts") {
                                NamingChoice(
                                    layouts, table?.layout ?: section.layout, NamingTexts::layoutLabel,
                                    { actions.setLayout(section.season, it) }, "naming_layout_${section.season}", Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }
                        if (table == null) {
                            item(key = "season") { if (section.failed) Failed { actions.retrySeason(section.season) } else NamingLoading() }
                        } else {
                            items(table.rows, key = { "row_${it.episode.seasonNumber}_${it.episode.episodeNumber}" }) { row ->
                                NamingRow(Modifier.testTag("naming_row_${section.season}_${row.episode.episodeNumber}"), minHeight = 58.dp) {
                                    EpisodeName(row, showFolder = table.seasonFolders.size > 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvFilm(picked: NamingPick.Film, folders: FolderAsking?, firstFocus: FocusRequester) {
    val film: TmdbMetadata = picked.film
    val plan = picked.plan
    TvPickedTop(plan == null, plan?.let(NamingTexts::filmCheck))
    Row(Modifier.fillMaxSize().padding(start = DcFocusRoom, end = DcFocusRoom, top = 20.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        NamingPoster(film.posterPath, 268.dp, Modifier.testTag("naming_picked_poster"))
        // A long title and a folder that was asked for don't fit together.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column {
                Text(film.title, style = DcTheme.type.display.copy(fontSize = 32.sp, lineHeight = 40.sp), color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(NamingTexts.kindLine(film.year, NamingSearchKind.FILMS), style = DcTheme.type.body, color = DcColors.Text2)
            }
            if (plan == null) {
                NamingLoading()
                return@Column
            }
            NamingRow(Modifier.focusRequester(firstFocus).testTag("naming_film_name"), minHeight = 96.dp, container = DcColors.Surface1) {
                Text(NamingTexts.FILE_NAME, style = DcTheme.type.caption, color = DcColors.Text2)
                NamingName(plan.fileName, style = DcTheme.type.headline.copy(fontSize = 26.sp))
            }
            FilmPlace(plan, folders)
            Text(NamingTexts.TV_COPY, style = DcTheme.type.body, color = DcColors.Text2)
        }
    }
}
