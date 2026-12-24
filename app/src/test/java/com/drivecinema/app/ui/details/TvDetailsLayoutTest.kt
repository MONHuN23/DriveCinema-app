package com.drivecinema.app.ui.details

import com.drivecinema.app.core.database.entity.SourceKind
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.browse.TitleKeys
import com.drivecinema.app.core.browse.TitleCard
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.player.START_OVER_POSITION_MS
import com.drivecinema.app.ui.design.dcFocusOverflow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.drivecinema.app.ui.design.assertFocusFitsVertically
import com.drivecinema.app.ui.design.DcTokens

/**
 * Task P.5 (was M.4): the TV's film and series pages at the TV's 960 × 540 dp. The user's photos (2026-10-28) showed
 * Play across the whole screen and the episodes below the fold.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvDetailsLayoutTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var focusManager: FocusManager

    private val series = SeriesEntity(
        id = "avatar", title = "Avatar Seven Havens", year = 2026, voteAverage = 9.1,
        overview = "A long overview. ".repeat(30)
    )

    private fun episodes(watchedUpTo: Int = 3) = (1..8).map {
        EpisodeItem(
            id = "e$it", title = "Episode title $it", season = 1, episode = it, info = "22 min · 1080p",
            isCompleted = it <= watchedUpTo,
            positionMs = if (it == watchedUpTo + 1) 600_000 else 0, durationMs = if (it == watchedUpTo + 1) 1_320_000 else 0,
            overview = "What happens in episode $it."
        )
    }

    private fun seriesState(watchedUpTo: Int = 3): SeriesDetailsState {
        val episodes = episodes(watchedUpTo)
        return SeriesDetailsState(
            series = series, seasons = listOf(1, 2), selectedSeason = 1, episodes = episodes,
            nextEpisode = episodes.firstOrNull { !it.isCompleted }
        )
    }

    private fun move(direction: FocusDirection) {
        rule.runOnUiThread { focusManager.moveFocus(direction) }
        rule.waitForIdle()
    }

    private fun showSeries(
        state: androidx.compose.runtime.MutableState<SeriesDetailsState> = mutableStateOf(seriesState()),
        panel: EpisodePanelState = EpisodePanelState()
    ) {
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                focusManager = LocalFocusManager.current
                TvSeriesDetailsScreen(series, state.value, onSeasonSelect = {}, onEpisodeClick = {}, panel = panel)
            }
        }
        rule.waitForIdle()
    }

    private fun playWidth() = rule.onNodeWithTag("details_play").getUnclippedBoundsInRoot().width

    @Test
    fun theSeriesPlayButtonIsSizedToItsLabelAndStartsFocused() {
        showSeries()

        val play = rule.onNodeWithTag("details_play")
        play.assertIsFocused()
        play.assertTextEquals("Resume S1E4 · 12 min left")
        assertTrue("Play is ${playWidth()}", playWidth() < 960.dp * 0.4f)
        assertTrue("Play is ${playWidth()}", playWidth() >= 200.dp)
    }

    @Test
    fun theFirstEpisodesAreOnScreenWithoutScrolling() {
        showSeries()

        for (episode in 1..4) rule.onNodeWithTag("tv_episode_e$episode").assertIsDisplayed()
        rule.onNodeWithText("2026 · 2 seasons · rated 9.1").assertExists()
    }

    @Test
    fun downGoesFromPlayToTheSeasonsThenTheEpisodes() {
        showSeries()

        move(FocusDirection.Down)
        rule.onNodeWithTag("season_tab_1").assertIsFocused()
        move(FocusDirection.Down)
        rule.onNodeWithTag("tv_episode_e1").assertIsFocused()
        move(FocusDirection.Down)
        rule.onNodeWithTag("tv_episode_e2").assertIsFocused()

        move(FocusDirection.Up)
        move(FocusDirection.Up)
        rule.onNodeWithTag("season_tab_1").assertIsFocused()
        move(FocusDirection.Up)
        rule.onNodeWithTag("details_play").assertIsFocused()
    }

    @Test
    fun aReEmissionKeepsFocusOnTheFocusedEpisode() {
        // F-37 on the TV page: new progress must not pull the focus back to Play.
        val state = mutableStateOf(seriesState(watchedUpTo = 3))
        showSeries(state)
        rule.onNodeWithTag("tv_episode_e4").requestFocus().assertIsFocused()

        state.value = seriesState(watchedUpTo = 4)
        rule.waitForIdle()

        rule.onNodeWithTag("tv_episode_e4").assertIsFocused()
        rule.onNodeWithTag("details_play").assertTextEquals("Resume S1E5 · 12 min left")
    }

    @Test
    fun thePanelIsAlwaysThereAndShowsTheFocusedEpisodeAtOnce() {
        showSeries()
        // On Play: the episode it starts.
        rule.onNodeWithText("E4. Episode title 4").assertIsDisplayed()
        rule.onNodeWithText("Resume from 10:00").assertIsDisplayed()
        val place = rule.onNodeWithTag("tv_episode_panel").getUnclippedBoundsInRoot()
        assertEquals(544f, place.left.value, 0.5f)
        assertEquals(172f, place.top.value, 0.5f)

        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("tv_episode_e3").requestFocus()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("E3. Episode title 3").assertIsDisplayed()
        rule.onNodeWithText("What happens in episode 3.").assertIsDisplayed()
        rule.onNodeWithText("Watched").assertIsDisplayed()
        assertEquals(place.top, rule.onNodeWithTag("tv_episode_panel").getUnclippedBoundsInRoot().top)

        rule.onNodeWithTag("season_tab_1").requestFocus()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("E4. Episode title 4").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class) // keyDown / keyUp
    @Test
    fun aHeldKeyChangesThePanelOnlyAfterItIsReleased() {
        val panel = EpisodePanelState()
        rule.mainClock.autoAdvance = false
        showSeries(panel = panel)
        rule.mainClock.advanceTimeBy(100) // Play takes the first focus, as when the page opens
        rule.onNodeWithTag("tv_episode_e1").requestFocus()
        rule.mainClock.advanceTimeBy(100)
        assertEquals("e1", panel.shownKey)

        // Down for a second: one step, the wait before key repeat, then a step every 50 ms to the last episode.
        rule.onNodeWithTag("tv_episode_e1").performKeyInput { keyDown(Key.DirectionDown); advanceEventTime(1_000) }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("tv_episode_e8").assertIsFocused()
        assertEquals("only the first step while the key is down", "e2", panel.shownKey)

        rule.onNodeWithTag("tv_episode_e8").performKeyInput { keyUp(Key.DirectionDown) }
        rule.mainClock.advanceTimeBy(100)
        assertEquals("e8", panel.shownKey)
    }

    @Test
    fun theSelectedSeasonsLineSpansItsLabelCentred() {
        // P.7 (device check 2026-10-29): the line was a short stub at the bottom left of the tab.
        showSeries()

        val tab = rule.onNodeWithTag("season_tab_1").getUnclippedBoundsInRoot()
        val line = rule.onNodeWithTag("season_tab_line_1", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val labelWidth = tab.width - 24.dp // the tab's padding, 12 dp each side
        assertTrue("line ${line.width}, label $labelWidth", line.width >= labelWidth - 1.dp)
        val leftGap = line.left - tab.left
        val rightGap = tab.right - line.right
        assertTrue("gaps $leftGap / $rightGap", (leftGap - rightGap).value in -1f..1f)
    }

    @Test
    fun theFocusedFirstSeasonTabIsNotClippedByItsScrollingRow() {
        // P.7: the row clipped the left side of Season 1's scaled focus box.
        showSeries()
        move(FocusDirection.Down)
        rule.onNodeWithTag("season_tab_1").assertIsFocused()

        val row = rule.onNodeWithTag("season_tabs").getUnclippedBoundsInRoot()
        val tab = rule.onNodeWithTag("season_tab_1").getUnclippedBoundsInRoot()
        val room = tab.left - row.left
        assertTrue("room $room", room >= dcFocusOverflow(tab.width))
    }

    @Test
    fun focusedEpisodeRowsAreNotClippedByTheList() {
        // P.7 follow-up (TV photo, 2026-10-29): the first episode's ring was cut off at the top of the list.
        showSeries()
        repeat(8) {
            rule.onNodeWithTag("tv_episode_e${it + 1}").requestFocus()
            rule.waitForIdle()
            rule.onNodeWithTag("tv_episode_e${it + 1}")
                .assertFocusFitsVertically(rule.onNodeWithTag("tv_episode_list"), scale = DcTokens.Focus.ROW_SCALE, what = "episode ${it + 1}")
        }
    }

    @Test
    fun theFocusedEpisodePanelShowsAStartedEpisodesProgressOnce() {
        // P.7: the panel showed the bar on the still and a second one under the facts line.
        val panel = EpisodePanelState()
        rule.mainClock.autoAdvance = false
        showSeries(panel = panel)
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("tv_episode_e4").requestFocus() // started: 10 of 22 minutes
        rule.mainClock.advanceTimeBy(200)
        assertEquals("e4", panel.shownKey)

        val bars = rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo) and hasAnyAncestor(hasTestTag("tv_episode_panel")),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertEquals(1, bars.size)
    }

    @Test
    fun theFilmPageHasACompactPlayThatStartsFocused() {
        val movie = MediaItemEntity(
            id = "dune", type = MediaType.MOVIE, title = "Dune Part One", year = 2021, parentFolderId = "films",
            runtimeSeconds = 155 * 60, voteAverage = 7.8, overview = "Paul Atreides. ".repeat(40)
        )
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                TvMovieDetailsScreen(
                    movie,
                    progress = PlaybackProgressEntity(mediaItemId = "dune", positionMs = 14_000, durationMs = 9_300_000),
                    onPlayClick = {},
                    copies = listOf(copy(SourceKind.DRIVE, 1080, "MKV"))
                )
            }
        }
        rule.waitForIdle()

        val play = rule.onNodeWithTag("details_play")
        play.assertIsFocused().assertIsDisplayed()
        play.assertTextEquals("Resume · 154 min left")
        assertTrue("Play is ${playWidth()}", playWidth() < 960.dp * 0.4f)
        rule.onNodeWithText("7.8").assertExists()
        rule.onNodeWithText("2021 · 2h 35m").assertExists()
        rule.onNodeWithTag("movie_copy_0").assertIsDisplayed().assertTextEquals("Drive", "1080p · MKV", "Plays this one")
    }

    private fun copy(kind: SourceKind, height: Int, container: String) = MediaSourceEntity(
        sourceKey = "$kind", mediaItemId = "dune", kind = kind, heightPx = height, widthPx = height * 16 / 9, container = container, durationMs = 9_300_000
    )

    private fun film(id: String, title: String, genres: String? = "Science Fiction, Adventure") = MediaItemEntity(
        id = id, type = MediaType.MOVIE, title = title, year = 2021, parentFolderId = "films", genres = genres,
        overview = "Paul Atreides. ".repeat(40)
    )

    private fun showFilm(
        related: List<MediaItemEntity>,
        positionMs: Long = 600_000,
        plays: MutableList<Long> = mutableListOf(),
        opened: MutableList<String> = mutableListOf()
    ) {
        // The tallest page: a two-line title, two copies and both buttons.
        val movie = film("dune", "Dune Part One and the Very Long Subtitle of the Extended Edition")
        rule.setContent {
            DriveCinemaTheme(isTv = true) {
                focusManager = LocalFocusManager.current
                TvMovieDetailsScreen(
                    movie,
                    progress = PlaybackProgressEntity(mediaItemId = "dune", positionMs = positionMs, durationMs = 9_300_000),
                    onPlayClick = { plays += it },
                    copies = listOf(copy(SourceKind.HOST, 1080, "MKV"), copy(SourceKind.DRIVE, 720, "MP4")),
                    related = related.map { TitleCard(it) },
                    onRelatedClick = { opened += it.movie!!.id }
                )
            }
        }
        rule.waitForIdle()
    }

    private fun isShelfCard(id: String) = hasTestTag("tv_home_card_${TitleKeys.film(id)}")

    @Test
    fun theRelatedShelfPeeksInAndDownGoesThroughTheCopiesToIt() {
        val opened = mutableListOf<String>()
        showFilm(listOf(film("two", "Dune Part Two"), film("arrival", "Arrival")), opened = opened)
        val two = rule.onNode(isShelfCard("two"))
        val start = rule.onNodeWithTag("details_play").getUnclippedBoundsInRoot().top

        rule.onNodeWithTag("details_play").assertIsFocused()
        move(FocusDirection.Right)
        rule.onNodeWithTag("details_start_over").assertIsFocused()
        move(FocusDirection.Down)
        rule.onNodeWithTag("movie_copy_0").assertIsFocused().assertIsDisplayed()
        move(FocusDirection.Down)
        rule.onNodeWithTag("movie_copy_1").assertIsFocused().assertIsDisplayed()
        move(FocusDirection.Down)
        two.assertIsFocused()
        val card = two.getUnclippedBoundsInRoot()
        assertTrue("card at ${card.top}..${card.bottom}", card.top >= 0.dp && card.bottom <= 540.dp)

        two.performClick()
        assertEquals(listOf("two"), opened)
        repeat(3) { move(FocusDirection.Up) }
        rule.onNodeWithTag("details_play").assertIsFocused()
        assertEquals("the page is back at its top", start, rule.onNodeWithTag("details_play").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun aStartedFilmCanResumeOrStartOverAndShowsTheCopysRuntime() {
        val plays = mutableListOf<Long>()
        showFilm(emptyList(), plays = plays)

        rule.onNodeWithText("2021 · 2h 35m · ", substring = true).assertExists()
        rule.onNodeWithTag("details_play").performClick()
        rule.onNodeWithTag("details_start_over").performClick()
        assertEquals(listOf(600_000L, START_OVER_POSITION_MS), plays)
    }

    @Test
    fun aNewFilmWithNothingRelatedListsItsCopies() {
        showFilm(emptyList(), positionMs = 0)

        rule.onNodeWithTag("details_play").assertTextEquals("Play")
        rule.onNodeWithTag("details_start_over").assertDoesNotExist()
        rule.onNodeWithTag("movie_related").assertDoesNotExist()
        rule.onNodeWithTag("movie_copy_0").assertIsDisplayed()
        rule.onNodeWithTag("movie_copy_1").assertIsDisplayed().assertTextEquals("Drive", "720p · MP4")
    }
}
