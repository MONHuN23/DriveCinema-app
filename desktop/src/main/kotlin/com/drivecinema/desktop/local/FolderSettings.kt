package com.drivecinema.desktop.local

import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.MediaFilenameParser
import com.drivecinema.desktop.importer.ImportFolderKind
import kotlinx.coroutines.flow.StateFlow
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/** What is in a listed folder. [BOTH]: `Films` and `Series` folders inside, or a mix that each file's name tells apart. */
enum class FolderKind(val label: String) { FILMS("Films"), SERIES("Series"), BOTH("Films and series") }

/** A folder on this PC (FEAT-030). It always plays here; [stream] and [upload] say what else happens with its videos. */
data class LibraryFolder(val path: String, val kind: FolderKind = FolderKind.BOTH, val stream: Boolean = false, val upload: Boolean = false) {
    val dir: Path get() = Path.of(path)

    /** The `Films` and `Series` folders of a [FolderKind.BOTH] folder; without any, everything in it is read by its name. */
    fun libraryRoots(): Map<ImportFolderKind, Path> {
        if (kind != FolderKind.BOTH) return emptyMap()
        val inside = runCatching { Files.list(dir).use { files -> files.filter { it.isDirectory() }.toList() } }.getOrDefault(emptyList())
        fun named(name: String) = inside.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
        return listOfNotNull(
            named(LibraryNames.FILMS_FOLDER)?.let { ImportFolderKind.MOVIES to it },
            named(LibraryNames.SERIES_FOLDER)?.let { ImportFolderKind.SERIES to it }
        ).toMap()
    }

    /** How [file] in this folder is read, and from which folder on; null: it is beside `Films` and `Series`, where nothing is read. */
    fun layoutOf(file: Path, roots: Map<ImportFolderKind, Path> = libraryRoots()): Pair<ImportFolderKind, Path>? = when {
        kind == FolderKind.FILMS -> ImportFolderKind.MOVIES to dir
        kind == FolderKind.SERIES -> ImportFolderKind.SERIES to dir
        roots.isEmpty() || file.parent == dir -> {
            val isEpisode = MediaFilenameParser.parseMarkedEpisode(file.name) != null || file.parent != dir && MediaFilenameParser.isSeasonFolder(file.parent.name)
            (if (isEpisode) ImportFolderKind.SERIES else ImportFolderKind.MOVIES) to dir
        }
        else -> roots.entries.firstOrNull { file.startsWith(it.value) }?.toPair()
    }
}

/** The listed folder [file] belongs to: the innermost one. */
fun List<LibraryFolder>.folderOf(file: Path): LibraryFolder? = filter { file.startsWith(it.dir) }.maxByOrNull { it.dir.nameCount }

/** Where the folder list is kept (settings.json). */
interface FolderSettings {
    val folders: StateFlow<List<LibraryFolder>>
    fun setFolders(folders: List<LibraryFolder>)

    /** Local copies the user said are another title than the one they look like, by source key. */
    fun keptSeparate(): Set<String>
    fun keepSeparate(sourceKey: String)
}

fun FolderSettings.changeFolder(path: String, change: (LibraryFolder) -> LibraryFolder) =
    setFolders(folders.value.map { if (it.path == path) change(it) else it })
