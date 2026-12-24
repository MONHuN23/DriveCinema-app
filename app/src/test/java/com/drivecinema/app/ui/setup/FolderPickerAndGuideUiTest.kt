package com.drivecinema.app.ui.setup

import com.drivecinema.app.core.model.FolderPickerSections
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import com.drivecinema.app.theme.DriveCinemaTheme
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasText
import com.drivecinema.app.core.model.DriveFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.requestFocus
import com.drivecinema.app.core.network.FolderValidationResult
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class FolderPickerAndGuideUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val folders = listOf(
        DriveFolder(id = "m2", name = "Old Movies"),
        DriveFolder(id = "m1", name = "Streaming"),
        DriveFolder(id = "s1", name = "Streaming", ownedByMe = false, ownerName = "Janos"),
        DriveFolder(id = "doc", name = "notes.txt", isFolder = false, mimeType = "text/plain")
    )

    @Test
    fun sectionsPutOwnFoldersFirstAndStreamingOnTop() {
        val sections = FolderPickerSections.from(folders)

        assertEquals(listOf("m1", "m2"), sections.mine.map { it.id })
        assertEquals(listOf("s1"), sections.shared.map { it.id })
        assertTrue("Files are never offered as libraries", (sections.mine + sections.shared).none { it.id == "doc" })
    }

    @Test
    fun pickerLabelsOwnAndSharedFoldersWithoutRawIds() {
        composeTestRule.setContent {
            FolderPickerScreen(
                folders = folders,
                isLoading = false,
                isValidating = false,
                onFolderSelected = {},
                onRefreshClick = {},
                onSignOutClick = {}
            )
        }

        composeTestRule.onNodeWithText("Your Drive").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("ID:", substring = true).assertCountEquals(0)
        composeTestRule.onNodeWithText("Shared by Janos", substring = true).assertIsDisplayed()
    }

    @Test
    fun pickerOffersTheSetupGuide() {
        var guideOpened = 0
        composeTestRule.setContent {
            FolderPickerScreen(
                folders = emptyList(),
                isLoading = false,
                isValidating = false,
                onFolderSelected = {},
                onRefreshClick = {},
                onSignOutClick = {},
                onOpenGuideClick = { guideOpened++ }
            )
        }

        composeTestRule.onNodeWithText("No folders found").assertIsDisplayed()
        composeTestRule.onNodeWithText("How to set up folders").performClick()
        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.onNodeWithText("Setup guide").performClick()
        assertEquals(2, guideOpened)
    }

    /** The TV: the actions beside the title, the remote starting on the first folder, whose inside shows (FEAT-012). */
    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp")
    fun theTvStartsOnTheFirstFolderAndOkUsesTheFocusedOne() {
        var guideOpened = 0
        val used = mutableListOf<String>()
        composeTestRule.setContent {
            DriveCinemaTheme(isTv = true) {
                FolderPickerScreen(
                    folders = folders,
                    isLoading = false,
                    isValidating = false,
                    onFolderSelected = { used += it.id },
                    onRefreshClick = {},
                    onSignOutClick = {},
                    onOpenGuideClick = { guideOpened++ },
                    lookInside = { if (it.id == "m1") FolderValidationResult.Valid("f", null) else null }
                )
            }
        }
        composeTestRule.waitForIdle()

        val rows = composeTestRule.onAllNodes(hasClickAction() and hasText("Streaming"))
        rows[0].assertIsFocused()
        composeTestRule.mainClock.advanceTimeBy(1_000)
        composeTestRule.onNodeWithText("Films folder found").assertIsDisplayed()

        composeTestRule.onNode(hasClickAction() and hasText("Old Movies")).requestFocus()
        composeTestRule.mainClock.advanceTimeBy(1_000)
        composeTestRule.onNodeWithText("Films folder found").assertDoesNotExist()
        composeTestRule.onNode(hasClickAction() and hasText("Old Movies")).performClick()
        assertEquals(listOf("m2"), used)

        composeTestRule.onNodeWithText("Sign out").assertExists()
        composeTestRule.onNodeWithText("Setup guide").performClick()
        assertEquals(1, guideOpened)
    }

    // The Help Center itself (the setup guide before Task P.4) is tested in ui/help/HelpScreensTest and
    // TvHelpFocusTest; the picker's link opening "Set up your folders" in PredictiveBackNavigationTest. Settings' Help
    // Center row (the Account popup's "Setup Guide" before Task P.2) in SettingsScreenTest.sourcesAndHelpRowsOpenTheirScreens.
}
