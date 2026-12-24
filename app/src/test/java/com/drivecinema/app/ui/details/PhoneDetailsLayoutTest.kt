package com.drivecinema.app.ui.details

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.player.START_OVER_POSITION_MS
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task P.5: the phone's details pages (design §5): one facts line, genres as text, season tabs, full-width Play. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1600dp")
class PhoneDetailsLayoutTest {

    @get:Rule
    val rule = createComposeRule()

    private val series = SeriesEntity(id = "bb", title = "Breaking Bad", year = 2008, voteAverage = 8.9, genres = "Drama, Crime")

    private val episodes = (1..2).flatMap { season ->
        (1..3).map { EpisodeItem(id = "s${season}e$it", title = "Episode $season-$it", season = season, episode = it) }
    }

    @Test
    fun theSeriesHeaderHasTheRatingAndOneFactsLine() {
        rule.setContent {
            DriveCinemaTheme {
                SeriesDetailsScreen(
                    series = series,
                    state = SeriesDetailsState(series = series, seasons = listOf(1, 2), selectedSeason = 1, episodes = episodes, nextEpisode = episodes[0]),
                    onSeasonSelect = {}, onEpisodeClick = {}, onBackClick = {}
                )
            }
        }

        rule.onNodeWithText("2008 · 2 seasons · Drama").assertExists()
        rule.onNodeWithText("8.9").assertExists()
        rule.onNodeWithText("Play S1E1").assertWidthIsAtLeast(300.dp)
    }

    @Test
    fun theSeasonTabsShowTheSelectedSeasonAndSwitchIt() {
        val picked = mutableListOf<Int>()
        rule.setContent {
            DriveCinemaTheme {
                SeriesDetailsScreen(
                    series = series,
                    state = SeriesDetailsState(series = series, seasons = listOf(1, 2), selectedSeason = 1, episodes = episodes),
                    onSeasonSelect = { picked += it }, onEpisodeClick = {}, onBackClick = {}
                )
            }
        }

        rule.onNodeWithTag("season_tab_1").assertIsSelected()
        rule.onNodeWithTag("season_tab_2").assertIsNotSelected()
        rule.onNodeWithText("2. Episode 1-2").assertExists()
        rule.onNodeWithText("2. Episode 2-2").assertDoesNotExist()

        rule.onNodeWithTag("season_tab_2").performClick()
        assertEquals(listOf(2), picked)
    }

    @Test
    fun anEpisodeNotStartedShowsItsLength() {
        val episode = EpisodeItem(id = "e", title = "Pilot", season = 1, episode = 1, info = "58 min · 1080p", voteAverage = 8.2)
        rule.setContent { DriveCinemaTheme { EpisodeRowItem(episode = episode, fallbackBackdropPath = null, onClick = {}) } }

        rule.onNodeWithTag("episode_info_line", useUnmergedTree = true).assertTextEquals("58 min · 1080p")
    }

    @Test
    fun theFilmHeaderHasOneFactsLine() {
        val movie = MediaItemEntity(
            id = "m", type = MediaType.MOVIE, title = "Dune: Part Two", year = 2024, parentFolderId = "films",
            runtimeSeconds = 166 * 60, voteAverage = 8.4, genres = "Science Fiction, Adventure"
        )
        rule.setContent { DriveCinemaTheme { MovieDetailsScreen(movie = movie, progress = null, onPlayClick = {}, onBackClick = {}) } }

        rule.onNodeWithText("2024 · 2h 46m · Science Fiction").assertExists()
        rule.onNodeWithText("Play").assertWidthIsAtLeast(300.dp)
    }

    @Test
    fun aStartedFilmResumesOrPlaysFromTheStartAndMarksTheCopyThatPlays() {
        val movie = MediaItemEntity(id = "m", type = MediaType.MOVIE, title = "Dune", parentFolderId = "films")
        val progress = PlaybackProgressEntity("m", positionMs = 3_360_000, durationMs = 6_240_000, isCompleted = false)
        val copies = listOf(
            MediaSourceEntity("content://dune", "m", SourceKind.LOCAL, widthPx = 1280, heightPx = 720),
            MediaSourceEntity("drive-dune", "m", SourceKind.DRIVE)
        )
        val plays = mutableListOf<Long>()
        rule.setContent { DriveCinemaTheme { MovieDetailsScreen(movie, progress, onPlayClick = { plays += it }, onBackClick = {}, copies = copies) } }

        rule.onNodeWithText("48 min left").assertExists()
        rule.onNodeWithText("Resume").performClick()
        rule.onNodeWithText("From the start").performClick()
        assertEquals(listOf(3_360_000L, START_OVER_POSITION_MS), plays)
        rule.onNode(hasText("This phone") and hasText("Plays this one")).assertExists()
        rule.onNode(hasText("Drive") and hasText("Plays this one")).assertDoesNotExist()
    }

    @Test
    fun aLongPressOnAnEpisodeSendsItToTheLinkedTv() {
        var sent = 0
        var played = 0
        rule.setContent { DriveCinemaTheme { EpisodeRowItem(episodes[0], fallbackBackdropPath = null, onClick = { played++ }, onPlayOnTvClick = { sent++ }) } }

        rule.onNodeWithText("1. Episode 1-1").performTouchInput { longClick() }
        rule.onNodeWithTag("episode_play_on_tv").performClick()
        assertEquals(1 to 0, sent to played)
    }
}
