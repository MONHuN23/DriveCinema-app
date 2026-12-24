package com.drivecinema.desktop.ui

import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.seriesCards
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.desktop.DesktopScreen
import com.drivecinema.desktop.browse.HomeContent
import com.drivecinema.desktop.library.LibraryState

/** A small library for the browsing pages' tests. */
object BrowseFixtures {
    private const val OVERVIEW = "The keeper of a light nobody needs any more sees it answered one night from the open sea. He rows out to look for whoever sent it."

    private fun film(n: Int, title: String, genres: String, rating: Double, year: Int = 2000 + n) = MediaItemEntity(
        "m$n", MediaType.MOVIE, title, year = year, runtimeSeconds = 6240, parentFolderId = "films", posterPath = "/p$n.jpg", backdropPath = "/b$n.jpg",
        overview = OVERVIEW, genres = genres, voteAverage = rating, originalLanguage = "en"
    )

    val films = listOf(
        film(1, "The Last Lighthouse", "Mystery, Drama", 8.7), film(2, "Night Harbour", "Crime", 8.1), film(3, "Red Sand", "Adventure", 7.2),
        film(4, "Paper Moons", "Animation", 7.9), film(5, "Slow Orbit", "Mystery", 6.4), film(6, "Amélie's Garden", "Drama", 8.3),
        film(7, "Lost Glove", "Comedy", 5.9), film(8, "Glass Road", "Adventure, Drama", 7.7), film(9, "The Clockmaker", "Mystery", 7.1),
        film(10, "Low Tide", "Drama", 6.8)
    )
    val show = SeriesEntity("s1", "Seven Havens", year = 2026, posterPath = "/p3.jpg", backdropPath = "/b3.jpg", overview = OVERVIEW, genres = "Animation, Adventure", voteAverage = 8.8)
    val otherShow = SeriesEntity("s2", "Night Signal", year = 2024, posterPath = "/p5.jpg", backdropPath = "/b5.jpg", overview = OVERVIEW, genres = "Mystery", voteAverage = 7.4)
    val episodes = (1..8).map {
        MediaItemEntity("e$it", MediaType.EPISODE, "Episode title $it", parentFolderId = "s", seriesId = "s1", seasonNumber = if (it < 6) 1 else 2, episodeNumber = if (it < 6) it else it - 5, backdropPath = "/b$it.jpg", overview = "$it. $OVERVIEW")
    }
    val resume = ContinueWatchingItem("e2", "Seven Havens", MediaType.EPISODE, "/p3.jpg", "/b2.jpg", 840_000, 1_380_000, 5, "s1", "S1E2", episodeTitle = "Into the Storm")

    private val progress = mapOf(
        "film:m2" to TitleProgress.of(1_000_000, 6_240_000, false), "film:m3" to TitleProgress.of(0, 6_240_000, true)
    )
    val unwatched = HomeContent(films = filmCards(films), series = seriesCards(listOf(show, otherShow)))
    val started = HomeContent(
        listOf(resume, ContinueWatchingItem("m2", "Night Harbour", MediaType.MOVIE, "/p2.jpg", "/b2.jpg", 1_000_000, 6_240_000, 4)),
        filmCards(films, progress), seriesCards(listOf(show, otherShow))
    )

    val top = LibraryTopBar(
        LibraryState.Ready("Streaming"), AccountInfo("Sample Name", "sample@example.com", null), section = DesktopScreen.Home, onSection = {}, onSearch = {},
        menu = AccountMenuActions(onRefresh = {}, onSettings = {}, onOpenGuide = {}, onSignOut = {})
    )
}
