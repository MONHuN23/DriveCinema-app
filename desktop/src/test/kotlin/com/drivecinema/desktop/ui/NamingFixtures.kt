package com.drivecinema.desktop.ui

import com.drivecinema.app.core.metadata.FolderCheck
import com.drivecinema.app.core.metadata.FolderCheck.FileResult
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.metadata.SeriesFolderListing
import com.drivecinema.app.core.metadata.SeriesLayout
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.metadata.TmdbSeason
import com.drivecinema.app.core.metadata.TmdbSeriesResult
import com.drivecinema.app.core.naming.NamingCheckModel
import com.drivecinema.app.core.naming.NamingCheckState
import com.drivecinema.app.core.naming.NamingGuideState
import com.drivecinema.app.core.naming.NamingPick
import com.drivecinema.app.core.naming.NamingSearchKind
import com.drivecinema.app.core.naming.NamingSeasonSection

/** The naming screens' states, made without TMDB or Drive. */
object NamingFixtures {
    private val names = listOf("Low Water", "The Lamp Room", "Salt", "Undertow", "Fog Signal")
    private val show = TmdbSeriesResult(TmdbMetadata(1, "Night Harbour", null, null, null, 2021), "Night Harbour", animated = false)
    private val anime = TmdbSeriesResult(TmdbMetadata(2, "Night Harbour", null, null, null, 1999), "Night Harbour", animated = true)
    private val seasons = listOf(TmdbSeason(0, "Specials", episodeCount = 2), TmdbSeason(1, "Season 1", episodeCount = 5), TmdbSeason(2, "Season 2", episodeCount = 6))
    private const val FOLDER = "Night Harbour (2021)"

    val series: NamingGuideState = run {
        val rows = names.mapIndexed { i, name -> NamingGuide.Row(TmdbEpisode(1, i + 1, name), FOLDER, "Season 01", "Night Harbour S01E0${i + 1}.mkv", readsBack = i != 4) }
        val table = NamingGuide.SeasonTable(1, NamingGuide.Layout.SHOW_SEASON, FOLDER, true, rows)
        NamingGuideState(
            query = "night harbour",
            seriesResults = listOf(show, anime),
            picked = NamingPick.Series(
                show, NamingGuide.SeriesPlan(show.metadata, FOLDER, "Night Harbour", true, seasons), isLoading = false,
                sections = mapOf(0 to NamingSeasonSection(0), 1 to NamingSeasonSection(1, isOpen = true, table = table), 2 to NamingSeasonSection(2))
            )
        )
    }

    val film: NamingGuideState = run {
        val films = listOf(TmdbMetadata(3, "The Lego Movie", null, null, null, 2014), TmdbMetadata(4, "The Lego Movie 2: The Second Part", null, null, null, 2019))
        NamingGuideState(
            kind = NamingSearchKind.FILMS, query = "lego movie", filmResults = films,
            picked = NamingPick.Film(films[0], NamingGuide.FilmPlan(films[0], "The Lego Movie (2014).mkv", appFindsIt = true), isLoading = false)
        )
    }

    /** Episode 1 is fine, 2 says another season than its folder, one file has no number, 3 is missing. */
    val check: NamingCheckState.Ready = run {
        fun file(id: String, name: String) = SeriesFolderListing.ListedFile(id, name, folderId = "s1", seasonFolderName = "Season 01")
        fun episode(n: Int) = TmdbEpisode(1, n, names[n - 1])
        fun key(f: SeriesFolderListing.ListedFile) = SeriesLayout.episodeKey(f.seasonFolderName, f.name)
        val good = file("f1", "Night Harbour S01E01.mkv")
        val wrong = file("f2", "Night Harbour S02E02.mkv")
        val extra = file("f3", "night harbour behind the scenes.mkv")
        NamingCheckModel.ready(
            FolderCheck.Report(
                SeriesFolderListing("show", FOLDER, listOf(good, wrong, extra)), show.metadata, arc = null,
                files = listOf(
                    FileResult.Matched(good, key(good), episode(1)),
                    FileResult.SeasonMismatch(wrong, key(wrong), episode(2), fileSays = 2, suggestion = FolderCheck.Suggestion(episode(2), "Season 01", "Night Harbour S01E02.mkv")),
                    FileResult.NotRecognised(extra, key(extra), FolderCheck.Reason.NO_EPISODE_NUMBER, suggestion = null)
                ),
                missing = listOf(FolderCheck.Missing(episode(3), FolderCheck.Suggestion(episode(3), "Season 01", "Night Harbour S01E03.mkv"))),
                seasons = seasons
            )
        )
    }
}
