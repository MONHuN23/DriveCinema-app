package com.drivecinema.desktop.importer

import com.drivecinema.app.core.model.DriveFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path
import java.nio.file.Paths

/** Task I.1, identification: the Drive folder for a local file, or "needs review" when it can't be placed safely. */
class ImportTargetResolverTest {

    private val movies = Paths.get("media", "Movies").toAbsolutePath()
    private val series = Paths.get("media", "TV").toAbsolutePath()

    @Test
    fun filmsGoToFilmsWhateverTheirSubfolder() {
        assertEquals(upload("Films", file = "Dune (2021).mkv"), resolve(ImportFolderKind.MOVIES, movies, "Dune (2021).mkv"))
        assertEquals(upload("Films", file = "Heat (1995).mkv"), resolve(ImportFolderKind.MOVIES, movies, "Crime/Heat (1995).mkv"))
    }

    /** FEAT-029, BUG-026: a download's name says neither its film nor its show; no folder is made from it. */
    @Test
    fun aDownloadIsLookedUpInsteadOfTakenByItsName() {
        listOf("Crime/Heat.1995.1080p.mkv", "Inception (2010)/Inception.2010.1080p.mkv", "Rick.and.Morty.S02E04.mkv").forEach {
            assertLookedUp(ImportFolderKind.MOVIES, movies, it)
        }
        listOf(
            "Show.S01E05.mkv",
            "Californication.S01-S07.BDrip.Hun.Eng.x264-DenZo/S01/cal.s01e01.bdrip-denzo.mkv",
            "Solar.Opposites.S03.1080p.WEB.H264-VARYG/Solar.Opposites.S03E12.1080p-VARYG.mkv",
            "Season 01/Ted.S01E01.mkv"
        ).forEach { assertLookedUp(ImportFolderKind.SERIES, series, it) }
        assertEquals("a number may be a show's name", upload("Series", "24", "Season 01", file = "24 S01E01.mkv"), resolve(ImportFolderKind.SERIES, series, "24/24 S01E01.mkv"))
    }

    private fun assertLookedUp(kind: ImportFolderKind, root: Path, relative: String) =
        assertTrue(relative, (resolve(kind, root, relative) as? ImportTarget.NeedsReview)?.canRecognize == true)

    @Test
    fun episodesKeepTheLocalShowFolderNameAndGetASeasonFolder() {
        assertEquals(
            upload("Series", "Ted (2024)", "Season 01", file = "Ted.S01E03.mkv"),
            resolve(ImportFolderKind.SERIES, series, "Ted (2024)/Season 1/Ted.S01E03.mkv")
        )
        assertEquals(
            upload("Series", "Ted (2024)", "Season 02", file = "03 - Pilot.mkv"),
            resolve(ImportFolderKind.SERIES, series, "Ted (2024)/S2/03 - Pilot.mkv")
        )
        assertEquals(
            upload("Series", "Ted (2024)", "Season 02", file = "Ted.S02E01.mkv"),
            resolve(ImportFolderKind.SERIES, series, "Ted (2024)/Ted.S02E01.mkv")
        )
    }

    @Test
    fun unclearFilesNeedReviewInsteadOfAGuessedFolder() {
        listOf(
            "Extras/Show/Making of.mkv",
            "Show/Extras/Show.S01E01.mkv",
            "Show/Season 1/Behind the scenes.mkv",
            "Show/Season 1/Disc 1/Show.S01E01.mkv",
            "Random video.mkv",
            "Show/Season 1/notes.txt"
        ).forEach { relative ->
            assertTrue(relative, resolve(ImportFolderKind.SERIES, series, relative) is ImportTarget.NeedsReview)
        }
        assertTrue(ImportTargetResolver.resolve(ImportFolderKind.MOVIES, movies, Paths.get("elsewhere", "x.mkv").toAbsolutePath()) is ImportTarget.NeedsReview)
    }

    /** BUG-023: "S02E04.mkv" directly in its show's folder went to Season 01. */
    @Test
    fun aNameWithoutTheShowKeepsItsOwnSeason() {
        mapOf("S02E04.mkv" to "Season 02", "S00E01.mkv" to "Season 00", "2x04.mkv" to "Season 02").forEach { (name, season) ->
            assertEquals(upload("Series", "Breaking Bad", season, file = name), resolve(ImportFolderKind.SERIES, series, "Breaking Bad/$name"))
        }
    }

    /** IMP-008: the crawlers' own rules, so what the app reads from Drive isn't sent to review. */
    @Test
    fun namesTheCrawlersReadArePlacedToo() {
        listOf("One Piece - 1171.mkv", "Ep 4.mkv", "4. rész.mkv", "1x04.mkv").forEach { name ->
            assertEquals(name, upload("Series", "One Piece", "Season 01", file = name), resolve(ImportFolderKind.SERIES, series, "One Piece/$name"))
        }
        assertEquals("the season folder wins, as in the crawler", upload("Series", "Show", "Season 01", file = "Show.S02E03.mkv"),
            resolve(ImportFolderKind.SERIES, series, "Show/Season 1/Show.S02E03.mkv"))
        assertEquals(upload("Films", "Inception (2010)", file = "movie.mkv"), resolve(ImportFolderKind.MOVIES, movies, "Inception (2010)/movie.mkv"))
    }

    @Test
    fun existingShowFolderIsReusedEvenWithDifferentSpelling() {
        val existing = listOf(folder("1", "ted (2024)"), folder("2", "Ted Lasso"))
        assertEquals(FolderMatch.Existing(existing[0]), DriveFolderMatcher.matchShow("Ted (2024)", existing))
        assertEquals(FolderMatch.Existing(existing[0]), DriveFolderMatcher.matchShow("Ted.2024", existing))
        assertEquals(FolderMatch.Missing, DriveFolderMatcher.matchShow("Ted (1990)", existing))
    }

    @Test
    fun aShowNameWithoutAYearFindsTheFolderWithOne() {
        // Found on the device: "Westworld.S02E01…" (no year) created a second "Westworld" next to "Westworld (2016)".
        val westworld = folder("w", "Westworld (2016)")
        assertEquals(FolderMatch.Existing(westworld), DriveFolderMatcher.matchShow("Westworld", listOf(westworld)))
        assertEquals(FolderMatch.Existing(folder("x", "Westworld")), DriveFolderMatcher.matchShow("Westworld (2016)", listOf(folder("x", "Westworld"))))
        val two = listOf(folder("a", "Ted (2012)"), folder("b", "Ted (2024)"))
        assertTrue("two years and no year given: ask", DriveFolderMatcher.matchShow("Ted", two) is FolderMatch.Ambiguous)
        assertEquals("the same year wins over a yearless folder", FolderMatch.Existing(two[1]),
            DriveFolderMatcher.matchShow("Ted (2024)", two + folder("c", "Ted")))
    }

    @Test
    fun existingSeasonFolderIsReusedWhateverItsNamingStyle() {
        val existing = listOf(folder("s1", "S01"), folder("s2", "Season 2"), folder("x", "Extras"))
        assertEquals(FolderMatch.Existing(existing[0]), DriveFolderMatcher.matchSeason(1, existing))
        assertEquals(FolderMatch.Existing(existing[1]), DriveFolderMatcher.matchSeason(2, existing))
        assertEquals(FolderMatch.Missing, DriveFolderMatcher.matchSeason(3, existing))
    }

    @Test
    fun twoPossibleFoldersAreAmbiguousUnlessOneHasTheExactName() {
        val two = listOf(folder("a", "Season 1"), folder("b", "S1"))
        assertTrue(DriveFolderMatcher.matchSeason(1, two) is FolderMatch.Ambiguous)
        val withExact = two + folder("c", "Season 01")
        assertEquals(FolderMatch.Existing(withExact[2]), DriveFolderMatcher.matchSeason(1, withExact))
        val files = listOf(folder("f", "Season 01", isFolder = false))
        assertEquals("files are never taken for folders", FolderMatch.Missing, DriveFolderMatcher.matchSeason(1, files))
    }

    private fun resolve(kind: ImportFolderKind, root: Path, relative: String): ImportTarget =
        ImportTargetResolver.resolve(kind, root, root.resolve(relative.split('/').joinToString(java.io.File.separator)))

    private fun upload(vararg folders: String, file: String) = ImportTarget.Upload(folders.toList(), file)

    private fun folder(id: String, name: String, isFolder: Boolean = true) = DriveFolder(id, name, isFolder = isFolder)
}
