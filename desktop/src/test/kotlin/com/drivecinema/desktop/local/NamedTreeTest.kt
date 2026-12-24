package com.drivecinema.desktop.local

import com.drivecinema.app.core.database.entity.ImportQueueEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

/** FEAT-030: a listed folder as the library reads it, whatever its files are called. */
class NamedTreeTest {
    @get:Rule val temp = TemporaryFolder()
    private val dir: Path get() = temp.root.toPath()

    private fun file(relative: String): Path = dir.resolve(relative).also { Files.createDirectories(it.parent); Files.write(it, ByteArray(10)) }

    private fun read(kind: FolderKind, names: Map<String, LibraryName> = emptyMap(), others: List<LibraryFolder> = emptyList()) =
        LibraryFolder(dir.toString(), kind).let { NamedTree.read(it, others + it, names) }

    /** "Films/Dune (2021).mkv" for every file. */
    private fun paths(tree: NamedTree): List<String> {
        fun all(folder: NamedTree.Folder, prefix: String): List<String> = folder.files.map { prefix + it.name } + folder.folders.values.flatMap { all(it, "$prefix${it.name}/") }
        return all(tree.top, "").sorted()
    }

    private fun key(file: Path) = ImportQueueEntity.keyOf(file.toString(), Files.size(file), Files.getLastModifiedTime(file).toMillis())

    @Test
    fun organisedFilesStayWhereTheyAre() {
        file("Films/Dune (2021).mkv")
        file("Films/Heat (1995)/Heat (1995).mkv")
        file("Series/Ted (2024)/Season 01/Ted S01E01.mkv")
        file("Backup/Old (1999).mkv")
        val expected = listOf("Films/Dune (2021).mkv", "Films/Heat (1995)/Heat (1995).mkv", "Series/Ted (2024)/Season 01/Ted S01E01.mkv")
        assertEquals("beside Films and Series nothing is read", expected, paths(read(FolderKind.BOTH)))
        assertTrue(read(FolderKind.BOTH).unnamed.isEmpty())
    }

    @Test
    fun aDownloadTakesItsKnownNameAndUntilThenItsOwnPlace() {
        val film = file("Dune.2021.2160p.UHD.BluRay.HuN-GRP/Dune.2021.2160p.UHD.BluRay.HuN-GRP.mkv")
        val unknown = read(FolderKind.FILMS)
        assertEquals(listOf(film), unknown.unnamed.map { it.file })
        assertEquals(listOf("Films/Dune.2021.2160p.UHD.BluRay.HuN-GRP/Dune.2021.2160p.UHD.BluRay.HuN-GRP.mkv"), paths(unknown))
        val known = read(FolderKind.FILMS, mapOf(key(film) to LibraryName("Films", "Dune (2021).mkv")))
        assertEquals(listOf("Films/Dune (2021).mkv"), paths(known))
        assertEquals("still the real file", film, known.top.all().flatMap { it.files }.single().path)
        assertTrue(known.unnamed.isEmpty())
    }

    @Test
    fun aReleaseFolderOfASeriesBecomesItsShowAndSeason() {
        file("Solar.Opposites.S03.1080p.WEB-DL.HUN.ENG-VARYG/Solar.Opposites.S03E01.1080p-VARYG.mkv")
        assertEquals(listOf("Series/Solar Opposites/Season 03/Solar.Opposites.S03E01.1080p-VARYG.mkv"), paths(read(FolderKind.SERIES)))
        // Beside the show's own folder it isn't a second show.
        file("Solar Opposites (2020)/Season 02/Solar Opposites S02E01.mkv")
        assertEquals(
            listOf("Series/Solar Opposites (2020)/Season 02/Solar Opposites S02E01.mkv", "Series/Solar Opposites (2020)/Season 03/Solar.Opposites.S03E01.1080p-VARYG.mkv"),
            paths(read(FolderKind.SERIES))
        )
    }

    @Test
    fun aMixedFolderIsReadByEachName() {
        file("Dune (2021).mkv")
        file("Ted.S01E01.1080p-GRP.mkv")
        val paths = paths(read(FolderKind.BOTH))
        assertEquals(listOf("Films/Dune (2021).mkv", "Ted.S01E01.1080p-GRP.mkv"), paths)
    }

    @Test
    fun whatCantBeUsedIsSaid() {
        file("Jumanji.The.Next.Level.2019.2160p-GRP/Sample/Jumanji.The.Next.Level.2019.2160p-GRP.Sample.mkv")
        file("Jumanji.Welcome.To.The.Jungle.2017.COMPLETE.BLURAY-GRP/BDMV/STREAM/00001.m2ts")
        val tree = read(FolderKind.FILMS)
        assertTrue(paths(tree).isEmpty())
        assertEquals(
            setOf("Sample" to "Jumanji The Next Level, a short sample.", "Blu-ray disc" to "Jumanji Welcome To The Jungle can't be used. Make an .mkv of it."),
            tree.leftOut.map { it.title to it.text }.toSet()
        )
    }

    @Test
    fun anotherListedFolderInsideAndHiddenFoldersAreLeftToThemselves() {
        file("Dune (2021).mkv")
        file("Inner/Heat (1995).mkv")
        file(".trash/Alien (1979).mkv")
        assertEquals(listOf("Films/Dune (2021).mkv"), paths(read(FolderKind.FILMS, others = listOf(LibraryFolder(dir.resolve("Inner").toString())))))
    }
}
