package com.drivecinema.desktop.local

import com.drivecinema.app.core.metadata.VideoFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Lets the user pick a folder or files: the desktop's own dialog when available (zenity / kdialog), otherwise Swing. */
object FolderChooser {

    suspend fun chooseFolder(title: String = "Choose a folder with Films and/or Series"): Path? {
        nativeDialog(
            listOf("zenity", "--file-selection", "--directory", "--title=$title", "--filename=$home/"),
            listOf("kdialog", "--getexistingdirectory", home, "--title", title)
        )?.let { return it.firstOrNull() }
        return swingDialog(title) { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }.firstOrNull()
    }

    /** Several videos of one folder; empty when cancelled. */
    suspend fun chooseVideos(title: String): List<Path> {
        nativeDialog(
            // A line each: a path may hold zenity's own separator, "|".
            listOf("zenity", "--file-selection", "--multiple", "--separator=\n", "--title=$title", "--filename=$home/"),
            listOf("kdialog", "--getopenfilename", home, "--multiple", "--separate-output", "--title", title)
        )?.let { return it }
        return swingDialog(title) {
            isMultiSelectionEnabled = true
            fileFilter = FileNameExtensionFilter("Videos", *VideoFiles.VIDEO_EXTENSIONS.toTypedArray())
        }
    }

    private val home: String get() = System.getProperty("user.home")

    /** null = no native dialog tool; empty = dialog shown but cancelled. */
    private suspend fun nativeDialog(vararg commands: List<String>): List<Path>? = withContext(Dispatchers.IO) {
        for (command in commands) {
            val process = try {
                ProcessBuilder(command).redirectErrorStream(false).start()
            } catch (_: Exception) {
                continue // tool not installed
            }
            val output = process.inputStream.bufferedReader().readText().trim()
            val exit = process.waitFor()
            return@withContext if (exit == 0) output.lines().filter { it.isNotEmpty() }.map { Path.of(it) } else emptyList()
        }
        null
    }

    /** Windows (and Linux without zenity/kdialog): Swing's chooser with the system look, e.g. the Windows style. */
    private suspend fun swingDialog(title: String, setUp: JFileChooser.() -> Unit): List<Path> = onSwingThread {
        useSystemLookAndFeel()
        val chooser = JFileChooser(System.getProperty("user.home")).apply {
            dialogTitle = title
            isAcceptAllFileFilterUsed = false
            setUp()
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) emptyList()
        else (if (chooser.isMultiSelectionEnabled) chooser.selectedFiles.toList() else listOfNotNull(chooser.selectedFile)).map { it.toPath() }
    }

    /**
     * Runs [block] on the Swing event thread. Not `Dispatchers.Main`: the desktop app has no
     * kotlinx-coroutines-swing, so Main is missing there and "Add folder" failed on Windows.
     */
    internal suspend fun <T> onSwingThread(block: () -> T): T = suspendCancellableCoroutine { continuation ->
        SwingUtilities.invokeLater {
            runCatching(block).fold({ continuation.resume(it) }, { continuation.resumeWithException(it) })
        }
    }

    private var lookAndFeelSet = false

    private fun useSystemLookAndFeel() {
        if (lookAndFeelSet) return
        lookAndFeelSet = true
        // Compose doesn't draw with Swing's look and feel, so this only changes Swing dialogs like this one.
        runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    }
}
