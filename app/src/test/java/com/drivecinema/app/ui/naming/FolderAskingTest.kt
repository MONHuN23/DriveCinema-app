package com.drivecinema.app.ui.naming

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.drivecinema.app.core.devicesync.FolderAnswer
import com.drivecinema.app.core.devicesync.FolderWishFile
import com.drivecinema.app.core.devicesync.FolderWishes
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.metadata.TmdbSeason
import com.drivecinema.app.core.naming.NamingGuideState
import com.drivecinema.app.core.naming.NamingPick
import com.drivecinema.app.core.naming.NamingSeasonSection
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.theme.DriveCinemaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEAT-031: the buttons that ask the PC for a folder, on the phone and with the TV's remote. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp")
class FolderAskingTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var focusManager: FocusManager
    private val wishes = FolderWishes(null)
    private var settingsOpened = 0

    private val batman = TmdbMetadata(414906, "The Batman", null, null, null, 2022)
    private val film = NamingGuideState(
        picked = NamingPick.Film(batman, NamingGuide.FilmPlan(batman, "The Batman (2022).mkv", appFindsIt = true, appPicks = batman), isLoading = false)
    )
    private val season22 = "Series/One Piece (Anime) (1999)/Season 22"

    private fun show(state: NamingGuideState, isTv: Boolean = false, syncIsOn: Boolean = true, answered: FolderWishFile? = null) {
        rule.setContent {
            DriveCinemaTheme(isTv = isTv) {
                focusManager = LocalFocusManager.current
                val file by wishes.file.collectAsState()
                NamingHelperScreen(
                    state, NamingHelperActions(), isTv,
                    folders = FolderAsking(answered ?: file, syncIsOn, wishes::ask, { it.forEach(wishes::cancel) }, { settingsOpened++ })
                )
            }
        }
        rule.waitForIdle()
    }

    private fun scrollTo(tag: String) = rule.onNodeWithTag("naming_helper_list").performScrollToNode(hasTestTag(tag))

    private fun move(direction: FocusDirection) {
        rule.runOnUiThread { focusManager.moveFocus(direction) }
        rule.waitForIdle()
    }

    private fun asked() = wishes.file.value.wishes.keys

    @Test
    fun aFilmsFolderIsAskedForInTheCardThatThenShowsItAndCanBeCancelled() {
        show(film)
        scrollTo("naming_ask")
        rule.onAllNodesWithText("The Batman (2022)").assertCountEquals(0)

        rule.onNodeWithTag("naming_ask").assertTextEquals(NamingTexts.ASK_CREATE).performClick()
        assertEquals(setOf("Films/The Batman (2022)"), asked())
        rule.onNodeWithText("The Batman (2022)").assertExists()
        rule.onNodeWithTag("naming_ask_state").assertTextEquals("Waiting for the PC")
        rule.onNodeWithText(NamingTexts.WISH_HELP).assertExists()

        rule.onNodeWithTag("naming_ask").assertTextEquals("Cancel").performClick()
        assertEquals(emptySet<String>(), asked())
        rule.onAllNodesWithText("The Batman (2022)").assertCountEquals(0)
    }

    @Test
    fun aSeasonIsAskedForBesideItsCopyButton() {
        show(NamingFixtures.picked())
        rule.onNodeWithTag("naming_ask").performClick()
        assertEquals(setOf(season22), asked())
        rule.onNodeWithTag("naming_ask_state").assertTextEquals("Season 22 waits for the PC")
    }

    @Test
    fun withoutDeviceSyncAWaitingFolderPointsToTheSwitch() {
        show(NamingFixtures.picked(), syncIsOn = false)
        rule.onNodeWithTag("naming_ask").performClick()
        rule.onNodeWithText(NamingTexts.WISH_NEEDS_SYNC).assertExists()
        rule.onNodeWithTag("naming_ask_settings").performClick()
        assertEquals(1, settingsOpened)
    }

    @Test
    fun aReadyFolderHasNoButton() {
        show(NamingFixtures.picked(), answered = FolderWishFile(mapOf(season22 to 5), mapOf(season22 to FolderAnswer(5, 6))))
        rule.onNodeWithTag("naming_ask_state").assertTextEquals("Season 22 is ready on Drive")
        rule.onAllNodesWithTag("naming_ask").assertCountEquals(0)
    }

    @Test
    fun aRefusedFolderSaysWhyAndCanBeAskedForAgain() {
        show(NamingFixtures.picked(), answered = FolderWishFile(mapOf(season22 to 5), mapOf(season22 to FolderAnswer(5, 6, "No library is open."))))
        rule.onNodeWithTag("naming_ask_state").assertTextEquals("No library is open.")
        rule.onNodeWithTag("naming_ask").assertTextEquals(NamingTexts.RETRY).performClick()
        assertEquals(setOf(season22), asked())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp")
    fun theRemoteAsksForAFilmsFolderAndKeepsItsFocus() {
        show(film, isTv = true)
        rule.onNodeWithTag("naming_film_name").assertIsFocused()
        move(FocusDirection.Down)
        rule.onNodeWithTag("naming_ask").assertIsFocused().performClick()
        assertEquals(setOf("Films/The Batman (2022)"), asked())
        rule.onNodeWithTag("naming_ask").assertIsFocused().assertTextEquals("Cancel").performClick()
        rule.onNodeWithTag("naming_ask").assertIsFocused().assertTextEquals(NamingTexts.ASK_CREATE)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp")
    fun theRemoteAsksForEverySeasonButTheSpecialsAndTheFocusStays() {
        show(NamingFixtures.picked(), isTv = true)
        move(FocusDirection.Right)
        repeat(4) { move(FocusDirection.Up) }
        rule.onNodeWithTag("naming_ask").assertIsFocused().assertTextEquals("Create Season 22 on Drive")
        move(FocusDirection.Right)
        rule.onNodeWithTag("naming_ask_all").assertIsFocused().assertTextEquals("Create both").performClick()

        assertEquals(setOf("Series/One Piece (Anime) (1999)/Season 01", season22), asked())
        rule.onAllNodesWithTag("naming_ask_all").assertCountEquals(0)
        rule.onNodeWithTag("naming_ask").assertIsFocused().assertTextEquals("Cancel")
    }

    /** BUG-034: TMDB lists an announced season, still without episodes. */
    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp")
    fun aSeasonWithoutEpisodesIsNotAskedForWithTheOthers() {
        val state = NamingFixtures.picked()
        val series = state.picked as NamingPick.Series
        val plan = NamingFixtures.plan.copy(seasons = NamingFixtures.plan.seasons + TmdbSeason(23, "Season 23", episodeCount = 0))
        show(state.copy(picked = series.copy(plan = plan, sections = series.sections + (23 to NamingSeasonSection(23)))), isTv = true)

        rule.onNodeWithTag("naming_ask_all").assertTextEquals("Create both").performClick()
        assertEquals(setOf("Series/One Piece (Anime) (1999)/Season 01", season22), asked())
    }

    @Test
    fun withoutADriveLibraryThereIsNothingToAskFor() {
        rule.setContent { DriveCinemaTheme { NamingHelperScreen(NamingFixtures.picked(), NamingHelperActions(), isTv = false) } }
        rule.onAllNodesWithTag("naming_ask").assertCountEquals(0)
    }
}
