package com.drivecinema.desktop.naming

import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.MediaFilenameParser
import com.drivecinema.app.core.metadata.SeriesFolderListing
import com.drivecinema.app.core.metadata.VideoFiles
import com.drivecinema.app.core.model.DriveFolder
import com.drivecinema.app.core.naming.FilePlace
import com.drivecinema.app.core.naming.StoredFile
import com.drivecinema.desktop.importer.DriveFolderMatcher
import com.drivecinema.desktop.importer.DriveWriteClient
import com.drivecinema.desktop.importer.FolderMatch
import com.drivecinema.desktop.importer.ImportFileRules
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/** The videos of one show to organize, and the folder they are in: a path, or a Drive ID. */
data class SeriesFiles(
    val kind: StorageKind,
    val rootId: String,
    val rootName: String,
    val files: List<CandidateFile>,
    /** The user chose the folder, not single files in it: its name says more than theirs. */
    val isFolder: Boolean = true
)

/** Where the files go: the series folder, its season folders, and every file a new name could collide with. */
data class SeriesPlace(
    val kind: StorageKind,
    val rootId: String,
    val rootName: String,
    val seasonFolders: List<DriveFolder>,
    val stored: List<StoredFile>
) {
    /** The existing folder of that season whatever its style ("S1"); else where the new one will be. */
    fun targetFolder(seasonFolder: String?): String {
        if (seasonFolder == null) return rootId
        val season = MediaFilenameParser.parseSeasonFolderOrNull(seasonFolder)
        return when (val match = season?.let { DriveFolderMatcher.matchSeason(it, seasonFolders) }) {
            is FolderMatch.Existing -> match.folder.id
            is FolderMatch.Ambiguous -> match.candidates.first().id
            else -> if (kind == StorageKind.LOCAL) Path.of(rootId, seasonFolder).toString() else NEW_FOLDER + seasonFolder
        }
    }

    /** "Ted (2024)/Season 01/Ted S01E01.mkv"; a folder elsewhere is shown by its own name. */
    fun pathOf(place: FilePlace): String = when {
        place.folder == rootId -> "$rootName/"
        place.folder.startsWith(NEW_FOLDER) -> "$rootName/${place.folder.removePrefix(NEW_FOLDER)}/"
        kind == StorageKind.LOCAL -> {
            val folder = Path.of(place.folder)
            if (folder.parent == Path.of(rootId)) "$rootName/${folder.name}/" else "${folder.name}/"
        }
        else -> seasonFolders.firstOrNull { it.id == place.folder }?.let { "$rootName/${it.name}/" }.orEmpty()
    } + place.name

    companion object {
        /** Before the name of a Drive folder that doesn't exist yet: it has no ID. */
        const val NEW_FOLDER = "new:"
    }
}

/** Reads dropped or chosen files and folders on this computer. Read-only. */
object LocalSeriesFiles {
    /** Throws an [IOException] whose message is for the user. */
    fun read(chosen: List<Path>): SeriesFiles {
        val found = LinkedHashMap<Path, CandidateFile>()
        val roots = LinkedHashSet<Path>()
        for (path in chosen.map { it.toAbsolutePath().normalize() }) {
            val folder = if (path.isDirectory()) path else path.parent
            val subfolders = if (path.isDirectory()) children(path).filter { it.isDirectory() } else emptyList()
            val isSeason = folder.parent != null && MediaFilenameParser.isSeasonFolder(folder.name) && subfolders.none { MediaFilenameParser.isSeasonFolder(it.name) }
            val seasonName = folder.name.takeIf { isSeason }
            val videos = if (path.isDirectory()) {
                videosIn(path).map { it to seasonName } + subfolders.filter { !it.name.startsWith(".") }.flatMap { sub -> videosIn(sub).map { it to sub.name } }
            } else {
                listOf(path).filter { ImportFileRules.isCandidate(it.name) && Files.isRegularFile(it) }.map { it to seasonName }
            }
            if (videos.isEmpty()) continue
            // add(), not +=: a Path is also an Iterable<Path>.
            roots.add(if (isSeason) folder.parent else folder)
            videos.forEach { (file, season) -> found[file] = CandidateFile(file.toString(), file.name, file.parent.toString(), season) }
        }
        if (found.isEmpty()) throw IOException("No videos found. Choose a series folder, its season folders, or episodes.")
        if (roots.size > 1) throw IOException("These are in different folders. Choose the files of one series folder at a time.")
        val root = roots.single()
        return SeriesFiles(StorageKind.LOCAL, root.toString(), root.name, found.values.toList(), isFolder = chosen.any { it.isDirectory() })
    }

    fun place(root: Path, sourceFolders: Collection<Path>): SeriesPlace {
        val seasons = if (root.isDirectory()) children(root).filter { it.isDirectory() } else emptyList()
        val folders = (sourceFolders + listOf(root) + seasons).distinct().filter { it.isDirectory() }
        val stored = folders.flatMap { folder ->
            // Folders too: a file can't take a folder's name either.
            children(folder).map { StoredFile(it.toString(), FilePlace(folder.toString(), it.name)) }
        }
        return SeriesPlace(StorageKind.LOCAL, root.toString(), root.name, seasons.map { DriveFolder(it.toString(), it.name) }, stored)
    }

    /** A series folder as the Naming check reads it. */
    fun listing(root: Path): SeriesFolderListing {
        val seasons = children(root).filter { it.isDirectory() && !it.name.startsWith(".") }
        fun files(folder: Path, seasonName: String?) =
            videosIn(folder).map { SeriesFolderListing.ListedFile(it.toString(), it.name, folder.toString(), seasonName) }
        return SeriesFolderListing(root.toString(), root.name, files(root, null) + seasons.flatMap { files(it, it.name) }, seasons.map { it.name })
    }

    /**
     * The series folder of a show's local copies: the one below "Series" ("Season 1" too if that is where they are).
     * Null when they aren't in one folder.
     */
    fun rootOf(videos: List<Path>): Path? = videos.mapNotNull { video ->
        val folder = video.parent ?: return@mapNotNull null
        val above = folder.parent
        if (above != null && (MediaFilenameParser.isSeasonFolder(folder.name) || above.parent?.name.equals("Series", ignoreCase = true))) above else folder
    }.distinct().singleOrNull()

    private fun children(folder: Path): List<Path> = Files.list(folder).use { it.toList() }.sortedBy { it.name.lowercase() }

    private fun videosIn(folder: Path): List<Path> = children(folder).filter { ImportFileRules.isCandidate(it.name) && Files.isRegularFile(it) }
}

/** The same from Drive, where every folder is listed whole: a new name must not collide with a subtitle either. */
object DriveSeriesFiles {
    fun read(drive: DriveWriteClient, rootId: String, rootName: String): Pair<SeriesFiles, SeriesPlace> {
        val top = drive.listChildren(rootId)
        val seasons = top.filter { it.isFolder }
        val folders = listOf(Triple(rootId, null, top)) + seasons.map { Triple(it.id, it.name, drive.listChildren(it.id)) }
        val files = folders.flatMap { (folder, seasonName, children) ->
            children.filter { !it.isFolder && VideoFiles.isVideo(it.mimeType, it.name) }
                .map { CandidateFile(it.id, it.name, folder, seasonName, it.durationMs?.let { ms -> (ms / 1000).toInt() }, it.sizeBytes) }
        }
        val stored = folders.flatMap { (folder, _, children) -> children.map { StoredFile(it.id, FilePlace(folder, it.name)) } }
        return SeriesFiles(StorageKind.DRIVE, rootId, rootName, files) to
            SeriesPlace(StorageKind.DRIVE, rootId, rootName, seasons.map { it.asFolder() }, stored)
    }
}
