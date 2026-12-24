package com.drivecinema.desktop.importer

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.desktop.local.FolderKind
import com.drivecinema.desktop.local.FolderSettings
import com.drivecinema.desktop.local.LibraryFolder
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.nio.file.Path

private val ImportFolderKind.folderKind get() = if (this == ImportFolderKind.MOVIES) FolderKind.FILMS else FolderKind.SERIES

/** Lists [folder] as the [kind]'s one and switches its upload on; null switches it off. */
internal suspend fun ImportQueue.setFolder(settings: FolderSettings, kind: ImportFolderKind, folder: Path?): String? {
    if (folder == null) return setUpload(settings.folders.value.first { it.kind == kind.folderKind }.path, on = false)
    if (settings.folders.value.none { it.dir == folder }) settings.setFolders(settings.folders.value + LibraryFolder(folder.toString(), kind.folderKind))
    return setUpload(folder.toString(), on = true)
}

/** "Upload all" of the [kind]'s folder, until its files are in the queue. */
internal suspend fun ImportQueue.uploadExisting(settings: FolderSettings, db: DriveCinemaDatabase, kind: ImportFolderKind) {
    val folder = settings.folders.value.firstOrNull { it.kind == kind.folderKind } ?: return
    setUpload(folder.path, on = true, withExisting = true)
    withTimeout(5_000) { while (db.importQueueDao().withState(ImportState.SKIPPED).any { isInFolder(it.localPath, folder.path) }) delay(10) }
}
