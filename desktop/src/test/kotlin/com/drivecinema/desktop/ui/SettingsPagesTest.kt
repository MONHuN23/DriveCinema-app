package com.drivecinema.desktop.ui

import androidx.compose.foundation.layout.Column
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-011: what the settings pages show and do in the states that differ. */
class SettingsPagesTest : SceneTest() {

    @Test
    fun theOpenSubtitlesKeyIsSavedAndNeverShownAgain() {
        val saved = mutableListOf<String?>()
        var opened = 0
        val actions = GeneralActions(setOpenSubtitlesKey = { saved += it; it?.contains(' ') != true }, getOpenSubtitlesKey = { opened++ })
        show { Column { GeneralScreen(GeneralState(null, hasOpenSubtitlesKey = false), actions) } }
        click("Get a key")
        assertEquals(1, opened)
        type("OpenSubtitles API key", "not a key")
        click("Save key")
        assertTrue("This doesn't look like a key. Copy it again from OpenSubtitles." in texts())
        type("OpenSubtitles API key", "abcdefgh12345678")
        click("Save key")
        assertEquals(listOf<String?>("not a key", "abcdefgh12345678"), saved)

        show { Column { GeneralScreen(GeneralState(null, hasOpenSubtitlesKey = true), actions) } }
        assertTrue("Key saved" in texts())
        click("Remove key")
        assertEquals(null, saved.last())
    }
}
