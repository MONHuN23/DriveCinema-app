package com.drivecinema.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

/** FEAT-020: a film is read from its "Title (Year)" folder or from its own name, without a setting. */
class FilmLayoutTest {

    private val ted = MovieParseResult("Ted", 2012)

    private fun read(folder: String?, vararg files: String) = FilmLayout.read(folder, files.toList())

    @Test
    fun aFilmFolderNamesItsFilmWhateverTheFileIsCalled() {
        for (file in listOf("abc123.mkv", "Teddy.mackó.2013.1080p.mkv", "ted.mkv", "00001.ts")) {
            assertEquals(file, ted, read("Ted (2012)", file).getValue(file))
        }
        assertEquals(ted, read("Ted (2012) [1080p] [GRP.XY]", "x.mkv").getValue("x.mkv"))
        assertEquals(MovieParseResult("Dr Strangelove", 1964), read("Dr. Strangelove (1964)", "x.mkv").getValue("x.mkv"))
    }

    @Test
    fun aFileNamedWithTitleAndYearKeepsItsOwnName() {
        assertEquals(MovieParseResult("Parasite", 2019), read("Oscars (2020)", "Parasite (2019).mkv").getValue("Parasite (2019).mkv"))
    }

    @Test
    fun otherFoldersNameNothing() {
        for (folder in listOf(null, "Action", "Films 2024", "Best of 2020", "Harry Potter (2001-2011)", "(2012)")) {
            assertEquals("$folder", MovieParseResult("Dune", 2021), read(folder, "Dune.2021.mkv").getValue("Dune.2021.mkv"))
        }
    }

    @Test
    fun aFolderOfDifferentFilmsNamesNone() {
        val marvel = read("Marvel (2008)", "Iron.Man.2008.mkv", "Hulk.2008.mkv")
        assertEquals(listOf("Iron Man", "Hulk"), marvel.values.map { it.cleanTitle })
        val remakes = read("Dune (1984)", "Dune.1984.mkv", "Dune.2021.mkv")
        assertEquals(listOf(1984, 2021), remakes.values.map { it.year })
        assertEquals("Show S01E01", read("Show (2008)", "Show.S01E01.mkv").getValue("Show.S01E01.mkv").cleanTitle)
    }

    /** BUG-027: the word alone doesn't make a film an extra. */
    @Test
    fun aFilmWithSampleInItsTitleIsNamedByItsFolderToo() {
        assertEquals(MovieParseResult("The Sample", 2010), read("The Sample (2010)", "the sample.mkv").getValue("the sample.mkv"))
    }

    @Test
    fun twoCopiesOfOneFilmAndASampleAreStillOneFilm() {
        val names = read("Ted (2012)", "Teddy.1080p.mkv", "teddy.2013.720p.mkv", "teddy-sample.mkv")
        assertEquals(listOf(ted, ted), names.values.take(2))
        assertEquals("teddy sample", names.getValue("teddy-sample.mkv").cleanTitle.lowercase())
    }
}
