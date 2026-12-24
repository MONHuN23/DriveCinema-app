package com.drivecinema.app.core.naming

import com.drivecinema.app.core.naming.NamePart.Kind.FILE_TYPE
import com.drivecinema.app.core.naming.NamePart.Kind.KEY
import com.drivecinema.app.core.naming.NamePart.Kind.PATH
import com.drivecinema.app.core.naming.NamePart.Kind.TITLE
import org.junit.Assert.assertEquals
import org.junit.Test

class NamePartsTest {
    private fun parts(name: String) = NameParts.of(name).map { it.text to it.kind }

    @Test
    fun whatTheAppLooksForIsItsOwnPart() {
        assertEquals(listOf("Films/" to PATH, "The Lego Movie " to TITLE, "(2014)" to KEY, ".mkv" to FILE_TYPE), parts("Films/The Lego Movie (2014).mkv"))
        assertEquals(listOf("Breaking Bad " to TITLE, "S01E01" to KEY, ".mp4" to FILE_TYPE), parts("Breaking Bad S01E01.mp4"))
        assertEquals(listOf("Season " to TITLE, "02" to KEY), parts("Season 02"))
        assertEquals(listOf("Series/" to PATH, "Breaking Bad " to TITLE, "(2008)" to KEY, "/" to PATH), parts("Series/Breaking Bad (2008)/"))
        assertEquals(listOf("One Piece - " to TITLE, "1086" to KEY, ".mkv" to FILE_TYPE), parts("One Piece - 1086.mkv"))
        assertEquals(listOf("Breaking Bad - " to TITLE, "S01E01" to KEY, " - Pilot" to TITLE, ".mkv" to FILE_TYPE), parts("Breaking Bad - S01E01 - Pilot.mkv"))
    }

    @Test
    fun aNameWithoutThemStaysWhole() {
        assertEquals(listOf("Night Harbour part three" to TITLE, ".mkv" to FILE_TYPE), parts("Night Harbour part three.mkv"))
        assertEquals(listOf("Mr. Robot" to TITLE), parts("Mr. Robot"))
        assertEquals(listOf("Blade Runner 2049 " to TITLE, "(2017)" to KEY), parts("Blade Runner 2049 (2017)"))
    }
}
