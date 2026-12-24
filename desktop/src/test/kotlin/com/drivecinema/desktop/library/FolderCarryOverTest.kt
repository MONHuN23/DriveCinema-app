package com.drivecinema.desktop.library

import com.drivecinema.desktop.local.FolderKind.BOTH
import com.drivecinema.desktop.local.FolderKind.FILMS
import com.drivecinema.desktop.local.FolderKind.SERIES
import com.drivecinema.desktop.local.LibraryFolder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** FEAT-030: the lists of the three old pages become one, and nothing uploads or streams that didn't. */
class FolderCarryOverTest {
    @get:Rule val temp = TemporaryFolder()

    private fun file(json: String) = File(temp.root, "settings.json").apply { writeText(json) }

    private fun carried(json: String) = DesktopSettings(file(json)).folders.value

    @Test
    fun localFoldersStreamOnlyWhenSharingWasOn() {
        assertEquals(listOf(LibraryFolder("/media", BOTH)), carried("""{"localFolders":["/media"]}"""))
        assertEquals(listOf(LibraryFolder("/media", BOTH, stream = true)), carried("""{"localFolders":["/media"],"host":{"sharing":true}}"""))
    }

    @Test
    fun importFoldersUploadAndNeverStream() = assertEquals(
        listOf(LibraryFolder("/films", FILMS, upload = true), LibraryFolder("/tv", SERIES, upload = true)),
        carried("""{"import":{"MOVIES":"/films","SERIES":"/tv","paused":true},"host":{"sharing":true}}""")
    )

    @Test
    fun aFolderInBothListsIsListedOnce() = assertEquals(
        listOf(LibraryFolder("/films", FILMS, stream = true, upload = true)),
        carried("""{"localFolders":["/films"],"import":{"MOVIES":"/films"},"host":{"sharing":true}}""")
    )

    @Test
    fun nothingWasSet() = assertTrue(carried("{}").isEmpty())

    @Test
    fun theFirstChangeIsKeptAndTheOldKeysStay() {
        val file = file("""{"localFolders":["/media"],"import":{"MOVIES":"/films"}}""")
        DesktopSettings(file).setFolders(emptyList())
        assertTrue("an emptied list isn't carried over again", DesktopSettings(file).folders.value.isEmpty())
        val stored = JSONObject(file.readText())
        assertEquals("/media", stored.getJSONArray("localFolders").getString(0))
        assertEquals("/films", stored.getJSONObject("import").getString("MOVIES"))
        val folder = LibraryFolder("/tv", SERIES, stream = true, upload = true)
        DesktopSettings(file).setFolders(listOf(folder))
        assertEquals(listOf(folder), DesktopSettings(file).folders.value)
    }
}
