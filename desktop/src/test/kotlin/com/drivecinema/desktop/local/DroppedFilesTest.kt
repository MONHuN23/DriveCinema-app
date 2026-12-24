package com.drivecinema.desktop.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class DroppedFilesTest {
    private val file: Path = Files.createTempDirectory("dropped").resolve("Őrült nők 100% s01e01.mkv")

    private fun dropped(vararg data: Pair<DataFlavor, Any>) = object : Transferable {
        override fun getTransferDataFlavors() = data.map { it.first }.toTypedArray()
        override fun isDataFlavorSupported(flavor: DataFlavor) = data.any { it.first == flavor }
        override fun getTransferData(flavor: DataFlavor) = data.first { it.first == flavor }.second
    }

    @Test
    fun aFileListIsTaken() {
        val transfer = dropped(DataFlavor.javaFileListFlavor to listOf<File>(file.toFile()))
        assertTrue(DroppedFiles.accepts(transfer.transferDataFlavors))
        assertEquals(listOf(file), DroppedFiles.from(transfer))
    }

    /** Wayland: spaces, "%" and "ő" are encoded, lines end with CRLF. */
    @Test
    fun aUriListIsDecoded() {
        val text = "# from Files\r\n${file.toUri().toASCIIString()}\r\nhttps://example.com/x.mkv\r\n"
        val transfer = dropped(DataFlavor("text/uri-list;class=java.lang.String") to text)
        assertTrue(DroppedFiles.accepts(transfer.transferDataFlavors))
        assertEquals(listOf(file), DroppedFiles.from(transfer))
        assertEquals(listOf(file), DroppedFiles.pathsIn(file.toUri().toASCIIString().replaceFirst("file:/+".toRegex(), "file://localhost/")))
    }

    @Test
    fun droppedTextIsNotAFile() {
        assertTrue(!DroppedFiles.accepts(arrayOf(DataFlavor.stringFlavor)))
    }
}
