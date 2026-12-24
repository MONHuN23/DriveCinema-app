package com.drivecinema.app.ui.setup

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onNodeWithTag
import com.drivecinema.app.core.network.FolderValidationResult
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.drivecinema.app.core.model.DriveFolder
import com.drivecinema.app.theme.DriveCinemaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** UI polish (Option A): the phone's library picker, its top bar, overflow menu, search and folded shared section. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PhoneFolderPickerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val few = listOf(
        DriveFolder(id = "m1", name = "Streaming"),
        DriveFolder(id = "m2", name = "Beadando"),
        DriveFolder(id = "s1", name = "03_alkalom", ownedByMe = false, ownerName = "nagysz")
    )

    private val used = mutableListOf<String>()

    private fun show(
        folders: List<DriveFolder> = few,
        currentFolderId: String? = null,
        onRefresh: () -> Unit = {},
        onSignOut: () -> Unit = {},
        onCancel: (() -> Unit)? = null
    ) {
        composeTestRule.setContent {
            DriveCinemaTheme {
                FolderPickerScreen(
                    folders = folders,
                    isLoading = false,
                    isValidating = false,
                    onFolderSelected = { used += it.id },
                    lookInside = { if (it.id == "m2") FolderValidationResult.Invalid("nothing") else FolderValidationResult.Valid("f", "s") },
                    onRefreshClick = onRefresh,
                    onSignOutClick = onSignOut,
                    currentFolderId = currentFolderId,
                    onCancelClick = onCancel,
                    onOpenGuideClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /**
     * Regression: the picker asked for focus on its first row for the TV's remote, so on the phone that row opened
     * with the focus border and the current folder's "Current" in focus blue instead of its own colour.
     */
    @Test
    fun onThePhoneNoRowStartsFocused() {
        show(currentFolderId = "m1")

        composeTestRule.onNode(hasText("Streaming") and hasClickAction()).assertIsNotFocused()
        composeTestRule.onNodeWithText(FolderPickerTexts.CURRENT, substring = true).assertIsDisplayed()
    }

    @Test
    fun atFirstSetupThereIsNoBackArrow() {
        show()

        composeTestRule.onAllNodesWithContentDescription("Back").assertCountEquals(0)
        composeTestRule.onNodeWithText(FolderPickerTexts.TITLE).assertIsDisplayed()
    }

    @Test
    fun theTopBarRefreshes() {
        var refreshes = 0
        show(onRefresh = { refreshes++ })

        composeTestRule.onNodeWithContentDescription(FolderPickerTexts.REFRESH).performClick()
        assertEquals(1, refreshes)
    }

    /** FEAT-012: the recommended folder is picked to begin with, and only the button uses a folder. */
    @Test
    fun theRecommendedFolderIsPickedAndTheButtonUsesIt() {
        show()

        composeTestRule.mainClock.advanceTimeBy(1_000)
        composeTestRule.onNodeWithText("Films").assertIsDisplayed()
        composeTestRule.onNodeWithText("Use Streaming").performClick()
        composeTestRule.onNodeWithText("03_alkalom").performClick()
        assertEquals(listOf("m1"), used)
        composeTestRule.onNodeWithText("Use 03_alkalom").performClick()
        assertEquals(listOf("m1", "s1"), used)
    }

    @Test
    fun aFolderWithoutALibraryCannotBeUsed() {
        show()

        composeTestRule.onNodeWithText("Beadando").performClick()
        composeTestRule.mainClock.advanceTimeBy(1_000)
        composeTestRule.onNodeWithTag("folder_picker_use").assertIsNotEnabled()
        composeTestRule.onAllNodesWithText("No Films or Series folder and no videos inside").assertCountEquals(2)
    }

    @Test
    fun signOutAsksFirst() {
        var signOuts = 0
        show(onSignOut = { signOuts++ })

        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.onNodeWithText("Sign out").performClick()
        composeTestRule.onNodeWithText("Sign out?").assertIsDisplayed()
        assertEquals(0, signOuts)

        composeTestRule.onNode(hasText("Sign out") and hasAnyAncestor(hasTestTag("dc_confirm_dialog"))).performClick()
        assertEquals(1, signOuts)
    }

    @Test
    fun searchKeepsMatchesAndSaysWhenThereAreNone() {
        show()

        composeTestRule.onNode(hasSetTextAction()).performTextInput("bead")
        composeTestRule.onNodeWithText("Beadando").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("03_alkalom").assertCountEquals(0)

        composeTestRule.onNode(hasSetTextAction()).performTextInput("zzz")
        composeTestRule.onNodeWithText("No folders match \"beadzzz\".").assertIsDisplayed()
    }

    @Test
    fun aSharedCurrentLibraryStaysInSight() {
        show(currentFolderId = "s1")

        composeTestRule.onNodeWithText("03_alkalom").assertIsDisplayed()
        composeTestRule.onNodeWithText(FolderPickerTexts.CURRENT, substring = true).assertIsDisplayed()
    }
}
