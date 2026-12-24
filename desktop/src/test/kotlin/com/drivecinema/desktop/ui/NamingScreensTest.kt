package com.drivecinema.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.drivecinema.app.core.naming.NamingCheckFilter
import com.drivecinema.app.core.naming.NamingGuideState
import com.drivecinema.app.core.naming.NamingLibraryTitle
import com.drivecinema.app.core.naming.NamingSearchKind
import com.drivecinema.app.core.naming.NamingTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-011: what the PC's naming helper and Naming check copy and open. */
class NamingScreensTest : SceneTest() {
    private val copied = mutableListOf<String>()

    /** BUG-038. */
    @Test
    fun anEmptySearchNeverSaysNothingWasFound() {
        show { NamingHelperScreen(NamingFixtures.film.copy(query = "", filmResults = null), emptyList(), DesktopNamingHelperActions()) }
        assertFalse(NamingTexts.noResults("") in texts())
        show { NamingHelperScreen(NamingGuideState(query = "xyz", seriesResults = emptyList()), emptyList(), DesktopNamingHelperActions()) }
        assertTrue(NamingTexts.noResults("xyz") in texts())
    }

    @Test
    fun aSeriesGivesItsFoldersOneEpisodeOrAllOfThem() {
        val seasons = mutableListOf<Int>()
        show(height = 1200) { NamingHelperScreen(NamingFixtures.series, emptyList(), DesktopNamingHelperActions(copy = { copied += it }, openSeason = { seasons += it })) }
        click("Copy Night Harbour (2021)")
        assertTrue("says it is copied", "Copied" in texts())
        click("Copy Season 01")
        click("Copy Night Harbour S01E02.mkv")
        click("Copy every episode name")
        assertEquals(listOf("Night Harbour (2021)", "Season 01", "Night Harbour S01E02.mkv"), copied.take(3))
        assertEquals("the name the app can't read is left out", 4, copied[3].lines().size)
        assertTrue(NamingTexts.CANT_READ in texts())
        assertFalse("Copy Night Harbour S01E05.mkv" in descriptions())

        click("Season 2 (6)")
        assertEquals(listOf(2), seasons)
    }

    @Test
    fun aFilmsFolderIsCreatedOnDriveAndOpened() {
        val created = mutableListOf<List<List<String>>>()
        val opened = mutableListOf<String>()
        val drive = DriveFolders(mayWrite = true, create = { created += it; "folder1" }, open = { opened += it })
        show(height = 1200) { NamingHelperScreen(NamingFixtures.film, emptyList(), DesktopNamingHelperActions(), drive = drive) }
        click(NamingTexts.CREATE)
        assertEquals(listOf(listOf(listOf("Films", "The Lego Movie (2014)"))), created)
        click(NamingTexts.OPEN_ON_DRIVE)
        assertEquals(listOf("folder1"), opened)
    }

    @Test
    fun withoutWriteAccessPermissionComesFirstAndAFailureIsSaid() {
        var asked = 0
        val created = mutableListOf<List<List<String>>>()
        val drive = DriveFolders(
            mayWrite = false,
            requestAccess = { onGranted -> asked++; assertTrue(created.isEmpty()); onGranted() },
            create = { created += it; throw java.io.IOException("Drive is full.") }
        )
        show(height = 1200) { NamingHelperScreen(NamingFixtures.series, emptyList(), DesktopNamingHelperActions(), drive = drive) }
        click(NamingTexts.ALLOW_CREATE)
        assertEquals(1, asked)
        assertEquals(listOf(listOf(listOf("Series", "Night Harbour (2021)", "Season 01"))), created)
        assertTrue(NamingTexts.createFailed("Drive is full.") in texts())
        assertFalse(NamingTexts.CREATED in texts())
    }

    @Test
    fun aSeriesWithFilesOnDriveOpensTheirFix() {
        var fixed = 0
        val drive = DriveFolders(mayWrite = true, create = { "" }, files = FilesOnDrive(12) { fixed++ })
        show(height = 1200) { NamingHelperScreen(NamingFixtures.series, emptyList(), DesktopNamingHelperActions(), drive = drive) }
        assertTrue(texts().toString(), "2021 · Series · 12 files on Drive" in texts())
        click(NamingTexts.FIX_ON_DRIVE)
        assertEquals(1, fixed)
    }

    @Test
    fun foldersOtherDevicesWaitForAskForPermissionOnlyWhileItIsMissing() {
        var asked = 0
        var mayWrite by mutableStateOf<Boolean?>(false)
        show {
            NamingHelperScreen(
                NamingGuideState(), emptyList(), DesktopNamingHelperActions(),
                drive = DriveFolders(mayWrite, requestAccess = { asked++ }, create = { "" }, askedFor = 3)
            )
        }
        assertTrue("Your phone or TV asked for 3 folders on Drive" in texts())
        click(NamingTexts.ALLOW_CREATE)
        assertEquals(1, asked)
        mayWrite = true
        settle()
        assertFalse(NamingTexts.askedFor(3) in texts())
        assertFalse(NamingTexts.FIX_ON_DRIVE in texts())
    }

    @Test
    fun theStartOffersTheLibrarysTitlesOfTheChosenKindAndTheRecentNames() {
        val picked = mutableListOf<String>()
        val library = listOf(
            NamingLibraryTitle(NamingSearchKind.SERIES, 1, "Night Harbour", 2021, "/a.jpg"),
            NamingLibraryTitle(NamingSearchKind.FILMS, 3, "Glass Valley", 2022, "/b.jpg")
        )
        show { NamingHelperScreen(NamingGuideState(recent = listOf("Films/Ted (2012).mkv")), library, DesktopNamingHelperActions(pickFromLibrary = { picked += it.title }, copy = { copied += it })) }
        assertFalse("Glass Valley" in texts())
        click("Night Harbour")
        click("Copy Ted (2012).mkv")
        assertEquals(listOf("Night Harbour"), picked)
        assertEquals(listOf("Ted (2012).mkv"), copied)
    }

    @Test
    fun theCheckPutsTheProblemsFirstAndCopiesTheNewNames() {
        val filters = mutableListOf<NamingCheckFilter>()
        show { NamingCheckScreen("Night Harbour", NamingFixtures.check, DesktopNamingCheckActions(copy = { copied += it }, setFilter = { filters += it })) }
        assertTrue(NamingTexts.FIX_FIRST in texts())
        assertTrue("Season 01/night harbour behind the scenes.mkv" in texts())
        click("Copy Night Harbour S01E02.mkv")
        click("Copy all new names")
        click("Copy Night Harbour S01E03.mkv")
        assertEquals(
            listOf("Night Harbour S01E02.mkv", "Season 01/Night Harbour S02E02.mkv → Season 01/Night Harbour S01E02.mkv", "Night Harbour S01E03.mkv"),
            copied
        )
        click("Problems 2")
        assertEquals(listOf(NamingCheckFilter.PROBLEMS), filters)
        assertTrue(NamingTexts.PICK_EPISODE in texts())
    }
}
