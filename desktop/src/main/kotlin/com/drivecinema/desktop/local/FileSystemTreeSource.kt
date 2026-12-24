package com.drivecinema.desktop.local

import com.drivecinema.app.core.local.DocumentTreeSource
import com.drivecinema.app.core.local.LocalDocument
import java.io.IOException
import java.net.URI
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Desktop: a listed folder for the shared crawler, as its [NamedTree] shows it. [read] reads the folder when a crawl
 * starts. The tree and every video are `file:` URIs (VLC plays them directly; they are also the progress keys).
 */
class FileSystemTreeSource(private val read: (Path) -> NamedTree) : DocumentTreeSource {
    private var folders = emptyMap<String, NamedTree.Folder>()

    override fun rootDocumentId(treeUri: String): String {
        val top = read(pathOf(treeUri)).top
        folders = top.all().associateBy { it.id }
        return top.id
    }

    override fun listChildren(treeUri: String, parentDocumentId: String): List<LocalDocument> {
        val folder = folders[parentDocumentId] ?: throw IOException("Folder not available: $parentDocumentId")
        return folder.folders.values.map { LocalDocument(it.id, it.name, LocalDocument.FOLDER_MIME_TYPE) } +
            folder.files.map { LocalDocument(it.path.toString(), it.name, "", it.sizeBytes) }
    }

    override fun documentUri(treeUri: String, documentId: String): String = Paths.get(documentId).toUri().toString()

    companion object {
        /** The tree ID stored for a folder: its `file:` URI. */
        fun treeUriOf(folder: Path): String = folder.toAbsolutePath().normalize().toUri().toString()

        fun pathOf(treeUri: String): Path = Paths.get(URI(treeUri))
    }
}
