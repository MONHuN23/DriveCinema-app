package com.drivecinema.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI polish: the picker's search and the folder it starts on. */
class FolderPickerSectionsTest {

    private val sections = FolderPickerSections.from(
        listOf(
            DriveFolder(id = "m1", name = "Streaming"),
            DriveFolder(id = "m2", name = "Classroom"),
            DriveFolder(id = "s1", name = "2025 tavasz Operációs rendszerek", ownedByMe = false),
            DriveFolder(id = "s2", name = "Family Streaming", ownedByMe = false)
        )
    )

    @Test
    fun searchKeepsMatchesInBothSectionsIgnoringCase() {
        val found = sections.filter("  streaming ")

        assertEquals(listOf("m1"), found.mine.map { it.id })
        assertEquals(listOf("s2"), found.shared.map { it.id })
    }

    @Test
    fun aBlankSearchKeepsEverything() {
        assertSame(sections, sections.filter("   "))
    }

    @Test
    fun searchMatchesAccentedNames() {
        assertEquals(listOf("s1"), sections.filter("operációs").shared.map { it.id })
        assertTrue(sections.filter("nothing like this").isEmpty)
    }

    @Test
    fun searchMatchesWithoutAccentsAndBySharer() {
        val shared = FolderPickerSections(
            mine = emptyList(),
            shared = listOf(DriveFolder("t", "1. Tanulási szokásrendszer", ownedByMe = false, ownerName = "Dorner"))
        )
        assertEquals(listOf("t"), shared.filter("TANULASI").shared.map { it.id })
        assertEquals(listOf("t"), shared.filter("dorner").shared.map { it.id })
    }

    @Test
    fun startsOnTheLibraryInUseThenOnTheRecommendedFolder() {
        assertEquals("s1", sections.suggested(currentFolderId = "s1")?.id)
        assertEquals("m1", sections.suggested(currentFolderId = null)?.id)
        assertEquals(null, FolderPickerSections(emptyList(), sections.shared).suggested(currentFolderId = null))
    }
}
