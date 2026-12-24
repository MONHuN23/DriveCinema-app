package com.drivecinema.desktop.local

import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File
import java.net.URI
import java.nio.file.Path

/** The files dropped on the window: a file list (Windows, X11), or `text/uri-list` (Wayland, some file managers). */
object DroppedFiles {

    fun accepts(flavors: Array<DataFlavor>): Boolean = flavors.any { it.isFlavorJavaFileListType || isUriList(it) }

    fun from(dropped: Transferable): List<Path> {
        if (dropped.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            val files = runCatching { dropped.getTransferData(DataFlavor.javaFileListFlavor) as List<*> }.getOrNull().orEmpty()
            files.filterIsInstance<File>().map { it.toPath() }.ifEmpty { null }?.let { return it }
        }
        for (flavor in dropped.transferDataFlavors.filter(::isUriList)) {
            val text = runCatching { flavor.getReaderForText(dropped).use { it.readText() } }.getOrNull() ?: continue
            pathsIn(text).ifEmpty { null }?.let { return it }
        }
        return emptyList()
    }

    /** One `file:` URI a line (RFC 2483), "%20" and UTF-8 decoded; comments and other addresses are left out. */
    fun pathsIn(uriList: String): List<Path> = uriList.lineSequence().map { it.trim('\u0000', ' ', '\r') }
        .filter { it.startsWith("file:", ignoreCase = true) }
        // "file://localhost/x" is valid too, but a Path takes no host on Linux.
        .mapNotNull { line -> runCatching { Path.of(URI("file", null, URI(line).path, null)) }.getOrNull() }
        .toList()

    private fun isUriList(flavor: DataFlavor) = flavor.isMimeTypeEqual("text/uri-list")
}
