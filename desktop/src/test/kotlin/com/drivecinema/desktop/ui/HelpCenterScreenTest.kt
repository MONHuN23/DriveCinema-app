package com.drivecinema.desktop.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import com.drivecinema.app.ui.setup.SetupGuideContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpCenterScreenTest : SceneTest() {
    private var helperOpened = 0

    private fun search(text: String) {
        nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.SetText) }.action!!.invoke(AnnotatedString(text))
        settle()
    }

    @Test
    fun startsOnTheFoldersAndOpensTheNamingHelper() {
        show { HelpCenterScreen(onBack = {}, onNamingHelper = { helperOpened++ }) }
        assertTrue(texts().containsAll(listOf("It should look like this", "The Lego Movie (2014).mkv", SetupGuideContent.GOOD_TO_KNOW)))
        click(SetupGuideContent.OPEN_NAMING_HELPER)
        assertEquals(1, helperOpened)
    }

    @Test
    fun searchNarrowsTheTopicsAndAPickShowsItsText() {
        show { HelpCenterScreen(onBack = {}) }
        search("tailscale")
        assertFalse("Skip intro" in texts())
        click("Stream from your PC")
        assertTrue("PC shares its folders" in texts())
        search("zzz")
        assertTrue(SetupGuideContent.nothingFound("zzz") in texts())
    }
}
