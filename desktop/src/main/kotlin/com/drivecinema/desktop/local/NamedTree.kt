package com.drivecinema.desktop.local

import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.metadata.ExtraVideos
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.MediaFilenameParser
import com.drivecinema.app.core.metadata.VideoFiles
import com.drivecinema.desktop.importer.ImportFileRules
import com.drivecinema.desktop.importer.ImportFolderKind
import com.drivecinema.desktop.importer.ImportTarget
import com.drivecinema.desktop.importer.ImportTargetResolver
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/** A download's place in the library: "Series/Ted (2024)/Season 01" and "Ted S01E01.mkv". */
data class LibraryName(val folderPath: String, val fileName: String)

/** Something in a folder that isn't in the library, and why. */
data class LeftOut(val title: String, val text: String)

/** A download whose film or show isn't known yet. */
class UnnamedDownload(val key: String, val kind: ImportFolderKind, val root: Path, val file: Path)

/**
 * The named view (FEAT-030): a listed folder as the library, a phone and a TV see it, in the layout of the Drive library.
 * Recognised downloads are under their library names, everything else under its own; samples and Blu-ray discs are left
 * out. Only the names are made up: every file keeps its real path, which is what watch progress goes by, and nothing on
 * the disk changes.
 */
class NamedTree private constructor(val top: Folder, val leftOut: List<LeftOut>, val unnamed: List<UnnamedDownload>) {

    class NamedFile(val path: Path, val name: String, val sizeBytes: Long)

    /** [id]: one text for each folder of the view, as many of them aren't on the disk. */
    class Folder(val id: String, val name: String) {
        val folders = LinkedHashMap<String, Folder>()
        val files = mutableListOf<NamedFile>()

        fun all(): Sequence<Folder> = sequenceOf(this) + folders.values.asSequence().flatMap { it.all() }

        internal fun child(name: String) = folders.getOrPut(name.trim().lowercase()) { Folder("$id/${name.trim()}", name) }
    }

    companion object {
        /**
         * Reads [folder]. [listed]: all listed folders; one inside this one keeps its own files. [names]: the known
         * downloads, by [ImportQueueEntity.keyOf]. [followLinks]: false for what other devices see. Throws when a folder
         * can't be read, so a part is never taken for the whole.
         */
        fun read(folder: LibraryFolder, listed: List<LibraryFolder>, names: Map<String, LibraryName>, followLinks: Boolean = true): NamedTree {
            val dir = folder.dir
            val realRoot = dir.toRealPath()
            val roots = folder.libraryRoots()
            val others = listed.map { it.dir }.filter { it != dir }
            val top = Folder(dir.toString(), dir.name)
            val leftOut = mutableListOf<LeftOut>()
            val unnamed = mutableListOf<UnnamedDownload>()
            val linkOptions = if (followLinks) emptyArray() else arrayOf(LinkOption.NOFOLLOW_LINKS)

            fun mayEnter(child: Path) = child !in others && (child.parent != dir || (if (roots.isEmpty()) !Files.isHidden(child) else child in roots.values)) &&
                child.toRealPath().let { if (followLinks) !Files.isSymbolicLink(child) || !child.startsWith(it) else it.startsWith(realRoot) }

            fun place(file: Path, beside: List<String>) {
                val (kind, root) = folder.layoutOf(file, roots) ?: return
                val size = Files.size(file)
                val target = ImportTargetResolver.resolve(kind, root, file, beside)
                val key = ImportQueueEntity.keyOf(file.toString(), size, Files.getLastModifiedTime(file).toMillis())
                // A file in the library's own style says itself what it is.
                val known = if (target is ImportTarget.Upload) null else names[key]
                if (known == null && target is ImportTarget.NeedsReview && target.canRecognize) unnamed += UnnamedDownload(key, kind, root, file)
                val path = known?.folderPath?.split('/') ?: ownPlace(kind, root, file, top.folders[LibraryNames.SERIES_FOLDER.lowercase()]?.folders?.values.orEmpty())
                path.fold(top) { parent, name -> parent.child(name) }.files += NamedFile(file, known?.fileName ?: file.name, size)
            }

            fun read(current: Path) {
                val children = Files.list(current).use { it.toList() }.filter { !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
                val (folders, others) = children.partition { it.isDirectory(*linkOptions) }
                val videos = others.filter { VideoFiles.isVideo(null, it.name) && Files.isRegularFile(it, *linkOptions) }
                val (extras, own) = videos.partition { ExtraVideos.isExtra(it.name, current.name) }
                extras.forEach { leftOut += extra(dir, it) }
                val beside = own.map { it.name }
                own.forEach { place(it, beside) }
                for (child in folders.filter(::mayEnter)) {
                    if (child.resolve("BDMV").isDirectory()) leftOut += LeftOut("Blu-ray disc", "${titleOf(child.name)} can't be used. Make an .mkv of it.")
                    else read(child)
                }
            }
            read(dir)
            return NamedTree(top, leftOut, unnamed)
        }

        /**
         * Where a file that isn't a known download goes: where it is; a release folder of a series says its show and
         * season. A release rarely names the year: "Solar.Opposites.S03" joins "Solar Opposites (2020)" of [shows].
         */
        private fun ownPlace(kind: ImportFolderKind, root: Path, file: Path, shows: Collection<Folder>): List<String> {
            val folders = root.relativize(file).map { it.name }.dropLast(1)
            if (kind == ImportFolderKind.MOVIES) return listOf(LibraryNames.FILMS_FOLDER) + folders
            // The crawler reads the show from the names of episodes that are in no show's folder.
            val first = folders.firstOrNull() ?: return emptyList()
            val marked = MediaFilenameParser.parseMarkedEpisode(file.name)
            val isSeason = MediaFilenameParser.isSeasonFolder(first) && first.any { it.isLetter() }
            if (!isSeason && !MediaFilenameParser.isReleaseFolder(first)) return listOf(LibraryNames.SERIES_FOLDER) + folders
            if (isSeason && marked != null) return emptyList()
            val show = if (isSeason) MediaFilenameParser.parseFolder(root.name) else MediaFilenameParser.parseReleaseFolder(first)
            if (show.cleanTitle.isEmpty()) return emptyList()
            val season = marked?.season ?: MediaFilenameParser.parseSeasonFolder(first)
            val beside = shows.singleOrNull { show.year == null && MediaFilenameParser.parseFolder(it.name).cleanTitle.equals(show.cleanTitle, ignoreCase = true) }
            return listOf(LibraryNames.SERIES_FOLDER, beside?.name ?: LibraryNames.seriesFolder(show.cleanTitle, show.year, animeTag = false), LibraryNames.seasonFolder(season))
        }

        private fun extra(root: Path, file: Path): LeftOut {
            val folder = ImportFileRules.downloadFolder(root, file)?.name?.takeIf { MediaFilenameParser.isReleaseFolder(it) }
            val title = folder?.let(::titleOf) ?: MediaFilenameParser.parseMarkedEpisode(file.name)?.cleanShowName ?: MediaFilenameParser.parseMovie(file.name).cleanTitle
            val isTrailer = "trailer" in file.name.lowercase() || "trailer" in file.parent.name.lowercase()
            return if (isTrailer) LeftOut("Trailer", "$title, a trailer.") else LeftOut("Sample", "$title, a short sample.")
        }

        private fun titleOf(folderName: String) =
            (if (MediaFilenameParser.isReleaseFolder(folderName)) MediaFilenameParser.parseReleaseFolder(folderName) else MediaFilenameParser.parseFolder(folderName)).cleanTitle.ifEmpty { folderName }
    }
}
