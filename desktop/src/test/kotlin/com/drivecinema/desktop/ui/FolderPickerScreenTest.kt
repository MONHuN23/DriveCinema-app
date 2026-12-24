package com.drivecinema.desktop.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.drivecinema.app.core.model.DriveFolder
import com.drivecinema.app.core.model.FolderPickerSections
import com.drivecinema.app.core.network.FolderValidationResult
import com.drivecinema.desktop.library.LibraryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPickerScreenTest : SceneTest() {
    private val folders = FolderPickerSections.from(
        listOf(DriveFolder("d", "Documents"), DriveFolder("s", "Streaming"), DriveFolder("m", "Movie night", ownedByMe = false, ownerName = "Kitti"))
    )
    private val used = mutableListOf<String>()

    private fun picker(state: LibraryState.ChoosingFolder) = show(1280, 800) {
        FolderPickerScreen(state, onChoose = { used += it.id }, onCancel = {}, onRetry = {}, lookInside = {
            if (it.id == "s") FolderValidationResult.Valid("f", "s") else FolderValidationResult.Invalid("nothing")
        })
    }

    @Test
    fun startsOnTheRecommendedFolderAndShowsWhatIsInside() {
        picker(LibraryState.ChoosingFolder(folders, isLoading = false))
        assertTrue(texts().containsAll(listOf("Films folder found", "Series folder found", "Shared by Kitti")))
        click("Use this folder")
        assertEquals(listOf("s"), used)
    }

    @Test
    fun aFolderWithoutALibraryCannotBeUsed() {
        picker(LibraryState.ChoosingFolder(folders, isLoading = false))
        click("Documents")
        assertTrue("No Films or Series folder and no videos inside" in texts())
        val use = nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Use this folder" } }
        assertTrue(SemanticsProperties.Disabled in use.config)
    }

    @Test
    fun saysWhichFolderIsBeingRead() {
        picker(LibraryState.ChoosingFolder(folders, isLoading = false, switchingTo = "Streaming"))
        assertTrue(texts().any { it.startsWith("Reading \"Streaming\"") })
        click("Use this folder")
        assertEquals(emptyList<String>(), used)
    }
}
