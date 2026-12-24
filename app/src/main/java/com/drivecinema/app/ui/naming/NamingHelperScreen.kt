package com.drivecinema.app.ui.naming

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.metadata.TmdbSeriesResult
import com.drivecinema.app.core.naming.NamingGuideState
import com.drivecinema.app.core.naming.NamingLibraryTitle
import com.drivecinema.app.core.naming.NamingPick
import com.drivecinema.app.core.naming.NamingSearchKind
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcBanner
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcStatusChip
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.app.ui.design.DcTextField
import com.drivecinema.app.ui.design.DcTopBar
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.icons.AppIcons

/** What the naming helper's buttons do ([com.drivecinema.app.core.naming.NamingGuideModel]'s calls). */
class NamingHelperActions(
    val setQuery: (String) -> Unit = {},
    val setKind: (NamingSearchKind) -> Unit = {},
    val search: () -> Unit = {},
    val pickSeries: (TmdbSeriesResult) -> Unit = {},
    val pickFilm: (TmdbMetadata) -> Unit = {},
    val pickFromLibrary: (NamingLibraryTitle) -> Unit = {},
    val closePick: () -> Unit = {},
    val openSeason: (Int) -> Unit = {},
    val setLayout: (season: Int, NamingGuide.Layout) -> Unit = { _, _ -> },
    val setExtension: (String) -> Unit = {},
    val retrySeason: (Int) -> Unit = {},
    /** The phone's copy buttons; the TV shows none (view-only, R.0). */
    val copy: (String) -> Unit = {},
    val back: () -> Unit = {}
)

/**
 * The naming helper (Settings → Naming helper; Task R.2, FEAT-011) on the phone and the TV: search TMDB for a series or
 * a film, pick one, and see the folder and file names the app recognises. Back from a picked title returns to the
 * results. The search runs as you type (the shared model's pause), or at once on the keyboard's Search. The phone
 * copies the names; the TV ([TvNamingHelper]) shows them, and offers the [library]'s titles so nothing has to be
 * typed with the remote.
 */
@Composable
fun NamingHelperScreen(
    state: NamingGuideState,
    actions: NamingHelperActions,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    library: List<NamingLibraryTitle> = emptyList(),
    /** FEAT-031: null hides the Create buttons (no Drive library is open). */
    folders: FolderAsking? = null
) {
    BackHandler(enabled = state.picked != null) { actions.closePick() }
    if (isTv) TvNamingHelper(state, actions, library, folders, modifier) else PhoneNamingHelper(state, actions, folders, modifier)
}

/** One key per picked title: its list starts at the top. */
internal fun pickKey(picked: NamingPick?): String? = when (picked) {
    is NamingPick.Series -> seriesResultKey(picked.result.metadata.tmdbId)
    is NamingPick.Film -> filmResultKey(picked.film.tmdbId)
    null -> null
}

/** A series result's key, for its test tag and the TV's return focus. */
internal fun seriesResultKey(tmdbId: Int) = "result_s$tmdbId"

/** A film result's key. */
internal fun filmResultKey(tmdbId: Int) = "result_f$tmdbId"

@Composable
private fun PhoneNamingHelper(state: NamingGuideState, actions: NamingHelperActions, folders: FolderAsking?, modifier: Modifier) {
    val picked = state.picked
    val resultsList = rememberLazyListState()
    val key = pickKey(picked)
    val pickedList = remember(key) { LazyListState() }
    Column(modifier.fillMaxSize().background(DcColors.Canvas)) {
        DcTopBar(NamingTexts.HELPER_TITLE, onBack = { if (picked != null) actions.closePick() else actions.back() })
        LazyColumn(
            state = if (picked == null) resultsList else pickedList,
            modifier = Modifier.weight(1f).testTag("naming_helper_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (picked) {
                null -> searchItems(state, actions)
                is NamingPick.Series -> seriesItems(picked, state.extension, actions, folders)
                is NamingPick.Film -> filmItems(picked, state.extension, actions, folders)
            }
        }
        val table = (picked as? NamingPick.Series)?.openSection?.table
        val count = table?.rows?.count { it.readsBack } ?: 0
        if (table != null && count > 0) {
            Column(Modifier.background(DcColors.Surface1).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                CopyPill(
                    NamingTexts.guideCopy(table), actions.copy, Modifier.fillMaxWidth().testTag("naming_copy_all"),
                    label = NamingTexts.copyAll(count), what = "every episode name", height = 52.dp
                )
            }
        }
    }
}

/** The search field with its icon and, while it searches, a spinner beside it. */
@Composable
internal fun NamingSearchField(state: NamingGuideState, actions: NamingHelperActions, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DcTextField(
            value = state.query,
            onValueChange = actions.setQuery,
            label = NamingTexts.SEARCH_HINT,
            icon = AppIcons.Search,
            imeAction = ImeAction.Search,
            onImeAction = {
                keyboard?.hide()
                actions.search()
            },
            modifier = Modifier.weight(1f).testTag("naming_query")
        )
        if (state.isSearching) {
            CircularProgressIndicator(color = DcColors.Text2, strokeWidth = 2.dp, modifier = Modifier.size(20.dp).testTag("naming_searching"))
        }
    }
}

private fun LazyListScope.searchItems(state: NamingGuideState, actions: NamingHelperActions) {
    val series = state.seriesResults
    val films = state.filmResults
    item(key = "intro") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            if (!state.tmdbAvailable) DcBanner(NamingTexts.NEEDS_TMDB, kind = DcBannerKind.Warning, modifier = Modifier.testTag("naming_needs_tmdb"))
            if (series == null && films == null) {
                Text(NamingTexts.HELPER_INTRO, style = DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 22.sp), color = DcColors.Text2)
            }
            NamingSearchField(state, actions)
            NamingChoice(NamingSearchKind.entries, state.kind, NamingTexts::kindLabel, actions.setKind, "naming_kind", Modifier.fillMaxWidth(), equalWidth = true)
            if (state.searchFailed) DcBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
        }
    }
    val count = series?.size ?: films?.size
    when {
        count == null -> item(key = "example") { GoodNameCard() }
        count == 0 -> item(key = "none") { NoResults(state.query) }
        else -> item(key = "count") {
            Text(NamingTexts.phoneResults(count, state.kind), style = DcTheme.type.body, color = DcColors.Text2, modifier = Modifier.testTag("naming_result_count"))
        }
    }
    items(series.orEmpty(), key = { "s${it.metadata.tmdbId}" }) { result ->
        ResultRow(
            result.metadata,
            NamingSearchKind.SERIES,
            animated = result.animated,
            onClick = { actions.pickSeries(result) },
            modifier = Modifier.testTag("naming_${seriesResultKey(result.metadata.tmdbId)}")
        )
    }
    items(films.orEmpty(), key = { "f${it.tmdbId}" }) { film ->
        val name = NamingGuide.filmPreview(film, state.extension)
        ResultRow(
            film,
            NamingSearchKind.FILMS,
            animated = false,
            name = name,
            onClick = { actions.pickFilm(film) },
            modifier = Modifier.testTag("naming_${filmResultKey(film.tmdbId)}")
        ) { CopyIcon(name, actions.copy, white = true) }
    }
}

@Composable
internal fun NoResults(query: String) {
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(NamingTexts.noResults(query.trim()), style = DcTheme.type.rowTitle, color = DcColors.Text1)
        Text(NamingTexts.NO_RESULTS_HELP, style = DcTheme.type.body, color = DcColors.Text2)
    }
}

@Composable
private fun GoodNameCard() {
    NamingCard("What a good name looks like") {
        Text("Film", style = DcTheme.type.caption, color = DcColors.Text2)
        NamingName("The Lego Movie (2014).mkv", style = DcTheme.type.rowTitle)
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = DcColors.Divider)
        Text("Episode", style = DcTheme.type.caption, color = DcColors.Text2)
        NamingName("Breaking Bad S01E01.mkv", style = DcTheme.type.rowTitle)
        Text(
            "Blue is the year for a film, and the season and episode for a series.",
            style = DcTheme.type.body,
            color = DcColors.Text2,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

/** The picked title: its poster, and whether the app finds it by the name below ([warning] when not). */
@Composable
private fun PickedHead(metadata: TmdbMetadata, kind: NamingSearchKind, isLoading: Boolean, warning: String?) {
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        NamingPoster(metadata.posterPath, 76.dp)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(metadata.title, style = DcTheme.type.headline.copy(fontSize = 20.sp), color = DcColors.Text1, modifier = Modifier.semantics { heading() })
            Text(NamingTexts.kindLine(metadata.year, kind), style = DcTheme.type.body, color = DcColors.Text2)
            when {
                isLoading -> Unit
                warning == null -> DcStatusChip(NamingTexts.FOUND, kind = DcStatusKind.Success)
                else -> NamingNote(warning, warning = true)
            }
        }
    }
}

/**
 * "1  Series folder", the names and their copy buttons (a name is copied without the folder it goes in); with [folders]
 * a button beside each that asks for the folder at [pathOf] the name.
 */
@Composable
private fun StepCard(number: Int, title: String, names: List<String>, copy: (String) -> Unit, folders: FolderAsking? = null, pathOf: (String) -> String = { it }) {
    NamingCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NamingNumber(number)
            Text(title, style = DcTheme.type.body, color = DcColors.Text2)
        }
        names.forEach { name ->
            val path = listOf(pathOf(name))
            val canAsk = folders != null && folders.stateOf(path) == null
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                NamingName(name, Modifier.weight(1f), style = DcTheme.type.rowTitle.copy(fontSize = 17.sp))
                CopyPill(NamingTexts.nameOf(name), copy, white = false, height = 44.dp)
                if (canAsk) CreatePill(folders, path)
            }
            if (folders != null && !canAsk) FolderAskLine(folders, path, Modifier.padding(top = 10.dp), name = name)
        }
    }
}

private fun LazyListScope.seriesItems(picked: NamingPick.Series, extension: String, actions: NamingHelperActions, folders: FolderAsking?) {
    val plan = picked.plan
    item(key = "head") { PickedHead(picked.result.metadata, NamingSearchKind.SERIES, plan == null, NamingTexts.folderCheck(picked.folderFindsShow)) }
    if (picked.isLoading) {
        item(key = "loading") { NamingLoading() }
        return
    }
    if (plan == null) {
        item(key = "failed") { Failed { actions.pickSeries(picked.result) } }
        return
    }
    val section = picked.openSection
    val table = section?.table
    item(key = "folder") { StepCard(1, NamingTexts.SERIES_FOLDER, listOf("${LibraryNames.SERIES_FOLDER}/${picked.folderName}"), actions.copy) }
    if (table != null) item(key = "seasonFolder") { StepCard(2, NamingTexts.SEASON_FOLDER, table.seasonFolders, actions.copy, folders, picked::seasonPath) }
    item(key = "files") {
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NamingNumber(3)
            Text(NamingTexts.EPISODE_FILES, style = DcTheme.type.rowTitle, color = DcColors.Text1, modifier = Modifier.weight(1f))
            FileType(extension, actions)
        }
    }
    item(key = "seasons") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("naming_seasons")) {
            items(picked.orderedSections, key = { it.season }) { s ->
                DcPill(
                    NamingTexts.seasonChoice(s.season, picked.episodeCount(s.season)),
                    onClick = { actions.openSeason(s.season) },
                    white = s.isOpen,
                    height = 44.dp,
                    role = Role.RadioButton,
                    modifier = Modifier.semantics { selected = s.isOpen }.testTag("naming_season_${s.season}")
                )
            }
        }
    }
    if (section == null) return
    val layouts = NamingTexts.layouts(section)
    if (layouts.size > 1) {
        item(key = "layouts") {
            LazyRow {
                item {
                    NamingChoice(layouts, table?.layout ?: section.layout, NamingTexts::layoutLabel, { actions.setLayout(section.season, it) }, "naming_layout_${section.season}")
                }
            }
        }
    }
    if (table == null) {
        item(key = "season") { if (section.failed) Failed { actions.retrySeason(section.season) } else NamingLoading() }
        return
    }
    items(table.rows, key = { "row_${it.episode.seasonNumber}_${it.episode.episodeNumber}" }) { row ->
        NamingRow(
            modifier = Modifier.testTag("naming_row_${section.season}_${row.episode.episodeNumber}"),
            container = DcColors.Surface1,
            trailing = if (row.readsBack) ({ CopyIcon(row.fileName, actions.copy) }) else null
        ) { EpisodeName(row, showFolder = table.seasonFolders.size > 1) }
    }
}

/** An episode and its file's name, or why it has none. */
@Composable
internal fun EpisodeName(row: NamingGuide.Row, showFolder: Boolean) {
    val isTv = DcTheme.formFactor.isTv
    val number = row.episode.episodeNumber
    Text(
        if (isTv) NamingTexts.numberedEpisode(row.episode) else "E${number.toString().padStart(2, '0')} · ${row.episode.name}",
        style = DcTheme.type.caption.copy(fontSize = if (isTv) 14.sp else 13.sp),
        color = DcColors.Text2,
        maxLines = 1
    )
    if (row.readsBack) {
        NamingName(if (showFolder) "${row.seasonFolder}/${row.fileName}" else row.fileName, style = DcTheme.type.rowTitle.copy(fontSize = if (isTv) 18.sp else 15.sp))
    } else {
        NamingNote(NamingTexts.CANT_READ, warning = true)
    }
}

@Composable
internal fun Failed(modifier: Modifier = Modifier, retry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DcBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error)
        DcButton(NamingTexts.RETRY, onClick = retry, kind = DcButtonKind.Secondary, icon = AppIcons.Refresh, modifier = modifier)
    }
}

@Composable
private fun FileType(extension: String, actions: NamingHelperActions) {
    NamingChoice(NamingGuideState.EXTENSIONS, extension, { ".$it" }, actions.setExtension, "naming_type")
}

private fun LazyListScope.filmItems(picked: NamingPick.Film, extension: String, actions: NamingHelperActions, folders: FolderAsking?) {
    val film = picked.film
    val plan = picked.plan
    item(key = "head") { PickedHead(film, NamingSearchKind.FILMS, plan == null, plan?.let(NamingTexts::filmCheck)) }
    if (plan == null) {
        item(key = "loading") { NamingLoading() }
        return
    }
    item(key = "name") {
        NamingCard(raised = true) {
            Text(NamingTexts.FILE_NAME, style = DcTheme.type.body, color = DcColors.Text2)
            NamingName(NamingTexts.filmPath(plan), Modifier.padding(top = 4.dp, bottom = 16.dp).testTag("naming_film_name"), style = DcTheme.type.headline)
            CopyPill(plan.fileName, actions.copy, Modifier.fillMaxWidth())
        }
    }
    item(key = "type") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            FileType(extension, actions)
            Text(NamingTexts.MATCH_TYPE, style = DcTheme.type.body, color = DcColors.Text2)
        }
    }
    item(key = "where") {
        FilmPlace(plan, folders)
    }
    item(key = "becomes") {
        NamingCard(NamingTexts.IN_LIBRARY) {
            // What the app makes of the name: another film when the check says so.
            val shown = plan.appPicks ?: film
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                NamingPoster(shown.posterPath, 52.dp)
                Column {
                    Text(shown.title, style = DcTheme.type.rowTitle, color = DcColors.Text1)
                    Text(NamingTexts.kindLine(shown.year, NamingSearchKind.FILMS), style = DcTheme.type.body, color = DcColors.Text2)
                }
            }
        }
    }
}
