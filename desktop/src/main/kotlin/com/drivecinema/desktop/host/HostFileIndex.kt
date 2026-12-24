package com.drivecinema.desktop.host

import com.drivecinema.app.core.metadata.VideoFiles
import com.drivecinema.desktop.local.LibraryFolder
import com.drivecinema.desktop.local.LibraryName
import com.drivecinema.desktop.local.NamedTree
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/** One entry of a shared folder listing. */
data class HostEntry(val id: String, val name: String, val isFolder: Boolean, val sizeBytes: Long?)

/**
 * What the PC shares (Task I.2): its folders that stream, read-only, as their [NamedTree] shows them. Clients never see
 * paths: every folder and file has an ID (a file's is an HMAC of its path with a secret only this PC knows), stable
 * across restarts, so source keys and watch progress stay valid. Only videos and folders are listed or served; hidden
 * entries and anything outside the streaming folders (including through links) are not.
 */
class HostFileIndex(
    /** All listed folders: one that doesn't stream may be inside one that does. */
    private val listed: () -> List<LibraryFolder>,
    private val names: () -> Map<String, LibraryName>,
    secret: ByteArray,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private class SharedFolder(val root: LibraryFolder, val folder: NamedTree.Folder)

    private var lastRebuild = Long.MIN_VALUE / 2
    private val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }
    private val files = ConcurrentHashMap<String, Path>()
    private val folders = ConcurrentHashMap<String, SharedFolder>()

    fun id(path: Path): String = id(path.toString())

    private fun id(text: String): String = synchronized(mac) {
        Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(text.toByteArray(Charsets.UTF_8))).take(22)
    }

    /** The shared folders that exist right now. */
    fun roots(): List<HostEntry> = streaming().map { HostEntry(id(it.dir), it.dir.name, isFolder = true, sizeBytes = null) }

    /** Children of a shared folder; null for an unknown or non-shared ID. A crawl starts at a root, which is read again. */
    fun children(folderId: String): List<HostEntry>? {
        val root = streaming().firstOrNull { id(it.dir) == folderId }
        if (root != null) read(root) else if (!folders.containsKey(folderId)) rebuild()
        val shared = folders[folderId]?.takeIf { shared -> streaming().any { it.path == shared.root.path } } ?: return null
        val inside = shared.folder.folders.values.map { HostEntry(id(it.id), it.name, true, null) } +
            shared.folder.files.map { HostEntry(id(it.path), it.name, false, it.sizeBytes) }
        return inside.sortedBy { it.name.lowercase() }
    }

    /** The video file for an ID, or null (unknown, not a video, or outside the shared folders). */
    fun file(fileId: String): Path? {
        // Unknown (e.g. after a restart): the folders are read once to learn the IDs again.
        if (!files.containsKey(fileId)) rebuild()
        return files[fileId]?.takeIf { isShared(it) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) && VideoFiles.isVideo(null, it.name) }
    }

    /** At most every [REBUILD_INTERVAL_MS], so unknown IDs can't keep the disk busy. */
    @Synchronized
    private fun rebuild() {
        if (clock() - lastRebuild < REBUILD_INTERVAL_MS) return
        lastRebuild = clock()
        streaming().forEach { read(it) }
    }

    private fun read(root: LibraryFolder) {
        val rootId = id(root.dir)
        try {
            val tree = NamedTree.read(root, listed(), names(), followLinks = false)
            for (folder in tree.top.all()) {
                folders[if (folder === tree.top) rootId else id(folder.id)] = SharedFolder(root, folder)
                folder.files.forEach { files[id(it.path)] = it.path }
            }
        } catch (e: IOException) {
            folders -= rootId
        } catch (e: UncheckedIOException) {
            folders -= rootId
        }
    }

    private fun streaming(): List<LibraryFolder> = listed().filter { it.stream && it.dir.isDirectory() }

    /** Whether the innermost listed folder around [path] streams, after resolving links. */
    private fun isShared(path: Path): Boolean {
        val real = runCatching { path.toRealPath() }.getOrNull() ?: return false
        return listed().mapNotNull { folder -> runCatching { folder to folder.dir.toRealPath() }.getOrNull() }
            .filter { (_, dir) -> real.startsWith(dir) }.maxByOrNull { (_, dir) -> dir.nameCount }?.first?.stream == true
    }

    private companion object {
        const val REBUILD_INTERVAL_MS = 30_000L
    }
}
