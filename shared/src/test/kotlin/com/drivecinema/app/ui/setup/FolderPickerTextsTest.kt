package com.drivecinema.app.ui.setup

import com.drivecinema.app.core.network.FolderValidationResult.Invalid
import com.drivecinema.app.core.network.FolderValidationResult.Valid
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderPickerTextsTest {
    @Test
    fun saysWhatIsInside() {
        val both = Valid(filmsFolderId = "f", seriesFolderId = "s")
        assertEquals("Has Films and Series inside", FolderPickerTexts.line(both))
        assertEquals(listOf("Films folder found", "Series folder found"), FolderPickerTexts.findings(both))
        assertEquals("Has Series inside", FolderPickerTexts.line(Valid(seriesFolderId = "s", hasDirectVideos = true)))
        assertEquals("Has videos inside", FolderPickerTexts.line(Valid(hasDirectVideos = true)))
        assertEquals(listOf("Videos found"), FolderPickerTexts.findings(Valid(hasDirectVideos = true)))
    }

    @Test
    fun aFolderThatCannotBeTheLibraryAndOneThatCouldNotBeReadDiffer() {
        assertEquals("No Films or Series folder and no videos inside", FolderPickerTexts.line(Invalid("reason")))
        assertEquals("Couldn't look inside", FolderPickerTexts.line(null))
        assertEquals(emptyList<String>(), FolderPickerTexts.findings(Invalid("reason")) + FolderPickerTexts.findings(null))
    }
}
