package com.drivecinema.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task R.1: the crawlers' season/episode rule, now in one place ([SeriesLayout]). */
class SeriesLayoutTest {

    @Test
    fun seasonFolderGivesTheSeasonAndTheFileTheNumber() {
        val key = SeriesLayout.episodeKey("Season 02", "Show S05E03 Pilot.mkv")
        assertEquals(2 to 3, key.pair)
        assertEquals("the file's own season is kept for the folder check", 5, key.fileSeason)
        assertEquals("Pilot", key.episodeTitle)
        assertFalse(key.seasonFolderWithoutNumber)
    }

    @Test
    fun fileInTheShowFolderGivesBoth() {
        assertEquals(2 to 3, SeriesLayout.episodeKey(null, "Show S02E03.mkv").pair)
        assertEquals("fansub: season 1, running number", 1 to 1171, SeriesLayout.episodeKey(null, "One Piece - 1171.mkv").pair)
        assertEquals("a bare number has no show name: season 1", 1 to 4, SeriesLayout.episodeKey(null, "04 Title.mkv").pair)
    }

    @Test
    fun folderWithoutANumberIsSeasonOneAndSaysSo() {
        val key = SeriesLayout.episodeKey("Specials", "Show S00E01.mkv")
        assertEquals(1 to 1, key.pair)
        assertTrue(key.seasonFolderWithoutNumber)
        assertEquals(0 to 1, SeriesLayout.episodeKey("Season 00", "Show S00E01.mkv").pair)
    }

    /** BUG-022: a file directly in the show folder keeps its own season, 0 too, also without the show's name. */
    @Test
    fun theFilesOwnSeasonCountsWithoutASeasonFolder() {
        val expected = mapOf(
            "Show S00E01.mkv" to (0 to 1), "S00E01.mkv" to (0 to 1), "S02E03.mkv" to (2 to 3), "2x04.mkv" to (2 to 4),
            "Show S02E03.mkv" to (2 to 3), "04.mkv" to (1 to 4), "Show - 1171.mkv" to (1 to 1171), "Pilot.mkv" to (1 to 1)
        )
        for ((name, pair) in expected) assertEquals(name, pair, SeriesLayout.episodeKey(null, name).pair)
    }

    @Test
    fun aFileWithSeveralEpisodesSaysTheLastOne() {
        for (name in listOf("Show S01E01-E02", "Show.S01E01E02.1080p", "S01E01-02", "Show 1x01x02 Pilot", "1x01-1x02", "S01E01-S01E02", "S01E01 - E02 - Pilot")) {
            val key = SeriesLayout.episodeKey("Season 01", "$name.mkv")
            assertEquals(name, listOf(1 to 1, 1 to 2), key.pairs)
        }
        for (name in listOf("Show S01E01", "Show S01E01-720p", "S01E01-10bit", "Show S01E01-24 Hours", "Show 1x01x264", "Show S01E01 - 02 Tango")) {
            assertNull(name, SeriesLayout.episodeKey("Season 01", "$name.mkv").lastEpisode)
        }
    }

    @Test
    fun nameWithoutANumberIsEpisodeOne() {
        val key = SeriesLayout.episodeKey("Season 01", "Behind the scenes.mkv")
        assertEquals(1 to 1, key.pair)
        assertEquals(EpisodeNamePattern.NONE, key.pattern)
        assertNull(key.fileSeason)
    }

    @Test
    fun aSeriesFolderReadsLooseNumbersToo() {
        val names = listOf("Show 1x04.mkv", "Show.E04.1080p.x264.mkv", "Show Ep 4.mkv", "Show 4. rész.mkv", "show_episode_04 [1920x1080].mkv")
        for (name in names) {
            val key = SeriesLayout.episodeKey("Season 02", name)
            assertEquals(name, 2 to 4, key.pair)
            assertTrue(name, key.pattern != EpisodeNamePattern.NONE)
        }
        assertEquals("the file's own season", 3 to 4, SeriesLayout.episodeKey(null, "Show 3x04.mkv").pair)
        assertEquals(EpisodeNamePattern.NONE, SeriesLayout.episodeKey("Season 01", "Show 1920x1080 x264 DDP5.1.mkv").pattern)
    }

    /** BUG-020: a folder name has no extension to cut. */
    @Test
    fun aFolderNameKeepsWhatIsAfterItsDot() {
        assertEquals(MovieParseResult("Mr Robot", 2015), MediaFilenameParser.parseFolder("Mr. Robot (2015)"))
        assertEquals(MovieParseResult("Breaking Bad", 2008), MediaFilenameParser.parseFolder("Breaking Bad (2008)"))
    }

    // ---- FEAT-021: every way to write an episode number ----

    private fun readAll(folder: String?, files: List<String>, show: String? = null) =
        SeriesLayout.episodeKeys(folder, files, show).values.map { it.pair }

    @Test
    fun everySpellingOfSeasonOneEpisodeFiveIsRead() {
        val markers = listOf(
            "05", "5", "005", "E05", "e5", "Ep05", "Ep 5", "Ep.05", "EP-05", "Episode 5", "Episode.05", "episode_05", "#5", "#05",
            "S01E05", "s1e05", "s1e5", "s01e5", "S1.E5", "S01 E05", "S01.E05", "S01-E05", "S01_E05", "S01 - E05", "s01ep05", "S01 Ep 05",
            "S01x05", "1x05", "01x05", "1x5", "1 x 05", "1e05", "01e05", "1e5", "1ep05", "s105", "s0105", "105", "0105",
            "s01 05", "s01.05", "s01-05", "s01_05", "s01 - 05", "s1 5", "s01sdsndns05", "s01 abc 05", "s01abc.05",
            "Season 1 Episode 5", "Season 01 - 05", "season.1.episode.05", "season1episode5",
            "1. évad 5. rész", "1.évad.05.rész", "01 évad 05 rész", "5. rész", "05.rész", "5.epizód", "Staffel 1 Folge 5", "1st Season 05",
            "[05]", "(05)", "S01E05E06", "S01E05-E06", "s01e05v2", "05v2", "E05v2"
        )
        val failed = mutableListOf<String>()
        for (marker in markers) for (separator in listOf(" ", ".", "_", "-", " - ")) {
            val names = listOf(marker, "Show$separator$marker", "Show$separator$marker${separator}1080p${separator}WEB-DL${separator}x264-GRP",
                "[Grp] My${separator}Show$separator$marker [1920x1080 HEVC 10bit AAC5.1][0A1B2C3D]", "Show (2008)$separator$marker${separator}720p",
                "$marker$separator$TITLE", "Show$separator$marker$separator$TITLE")
            for (name in names) {
                val key = SeriesLayout.episodeKey("Season 01", "$name.mkv")
                // "Show - 105" alone may be a running number: see runningNumbersStayRunningNumbers.
                if (separator == " - " && marker in listOf("105", "0105") && key.pair == 1 to 105) continue
                if (key.pair != 1 to 5 || key.pattern == EpisodeNamePattern.NONE) failed += "$name -> ${key.pair} ${key.pattern}"
            }
        }
        assertEquals(failed.joinToString("\n"), 0, failed.size)
    }

    @Test
    fun theOtherFilesTellWhichNumberIsTheEpisode() {
        val expected = listOf(2 to 1, 2 to 2, 2 to 3)
        for (name in listOf("Show - 2 - 0%d", "2-0%d", "02 0%d", "Show 2 - 0%d", "x7 0%d abc", "Show 99 0%d", "20%d", "Show 20%d", "Show - 20%d", "Show.7.0%d.12")) {
            val files = (1..3).map { name.format(it) + ".mkv" }
            assertEquals(name, expected, readAll("Season 02", files))
        }
    }

    @Test
    fun aNumberInTheShowsNameIsNotTheEpisode() {
        assertEquals(listOf(1 to 5), readAll("Season 01", listOf("24 05.mkv"), "24"))
        assertEquals(listOf(1 to 5), readAll("Season 01", listOf("The.100.05.720p.mkv"), "The 100"))
        assertEquals(listOf(1 to 5), readAll("Season 01", listOf("9-1-1 - 05.mkv"), "9 1 1"))
        assertEquals(listOf(1 to 5), readAll("Season 01", listOf("1923 05.mkv"), "1923"))
        assertEquals("episode 24 of 24", listOf(1 to 24), readAll("Season 01", listOf("24.mkv"), "24"))
    }

    @Test
    fun runningNumbersStayRunningNumbers() {
        assertEquals(listOf(1 to 99, 1 to 100, 1 to 101), readAll("Season 01", listOf("99.mkv", "100.mkv", "101.mkv")))
        assertEquals(listOf(1 to 101, 1 to 102), readAll("Season 01", listOf("One Piece - 101.mkv", "One Piece - 102.mkv")))
        assertEquals(listOf(1 to 1, 1 to 2, 1 to 3), readAll("Season 01", listOf("Friends - 101.mkv", "Friends - 102.mkv", "Friends - 103 - Title.mkv")))
        assertEquals(listOf(1 to 1080), readAll("Season 01", listOf("One Piece 1080.mkv")))
        assertEquals(listOf(22 to 1086), readAll("Season 22", listOf("One Piece S22E1086.mkv")))
        assertEquals("marked: not season 1, episode 1", listOf(1 to 101), readAll("Season 01", listOf("Show E101.mkv")))
    }

    @Test
    fun aNumberOfTheTitleOrTheFormatIsNotTheEpisode() {
        assertEquals(1 to 5, SeriesLayout.episodeKey("Season 01", "Show - 1x05 - 10 Things.mkv").pair)
        assertEquals(1 to 5, SeriesLayout.episodeKey("Season 01", "Show 05 Apollo 13.mkv").pair)
        assertEquals(1 to 5, SeriesLayout.episodeKey("Season 01", "Show - 2024 - 05.mkv").pair)
        assertEquals(1 to 5, SeriesLayout.episodeKey("Season 01", "Show 05 1080 DDP5.1 H.264 23.976fps 1.4GB.mkv").pair)
        for (name in listOf("Show 2024-01-05.mkv", "Show (2008) 1080p x265 10bit AAC2.0.mkv", "Pilot.mkv", "Show S01.mkv")) {
            assertEquals(name, EpisodeNamePattern.NONE, SeriesLayout.episodeKey("Season 01", name).pattern)
        }
    }

    @Test
    fun withoutASeasonFolderTheFileGivesTheSeason() {
        for (name in listOf("Show 2x05", "Show s205", "Show S02 E05", "Show s02abc05", "Show Season 2 Episode 5", "Show 2. évad 5. rész")) {
            assertEquals(name, 2 to 5, SeriesLayout.episodeKey(null, "$name.mkv").pair)
        }
        assertEquals("no season folder: a running number", 1 to 205, SeriesLayout.episodeKey(null, "205.mkv").pair)
    }

    @Test
    fun seasonFoldersMayBeWrittenInOtherWays() {
        for (name in listOf("Season.02", "Season_2", "season-02", "2. évad", "02.évad", "Évad 2", "2", "02", "S02")) {
            assertEquals(name, 2, MediaFilenameParser.parseSeasonFolderOrNull(name))
        }
        for (name in listOf("Extras 2", "Bonus 2019", "2019", "Specials")) assertNull(name, MediaFilenameParser.parseSeasonFolderOrNull(name))
    }

    private companion object {
        const val TITLE = "The Title"
    }
}
