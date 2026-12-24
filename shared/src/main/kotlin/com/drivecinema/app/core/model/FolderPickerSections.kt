package com.drivecinema.app.core.model

import java.text.Normalizer
import java.util.Locale

/** Folders grouped for display: the user's own Drive first, then folders other people shared with them. */
data class FolderPickerSections(
    val mine: List<DriveFolder>,
    val shared: List<DriveFolder>
) {
    val isEmpty: Boolean get() = mine.isEmpty() && shared.isEmpty()

    /**
     * The search box: folders whose name or sharer contains [query], ignoring case and accents, so "tanulasi" finds
     * "Tanulási"; a blank query keeps them all.
     */
    fun filter(query: String): FolderPickerSections {
        val needle = fold(query.trim())
        if (needle.isEmpty()) return this
        fun matches(folder: DriveFolder) = fold(folder.name).contains(needle) || folder.ownerName?.let { fold(it).contains(needle) } == true
        return FolderPickerSections(mine.filter(::matches), shared.filter(::matches))
    }

    /** The folder chosen to begin with: the library in use, else the first recommended one, else none. */
    fun suggested(currentFolderId: String?): DriveFolder? {
        val all = mine + shared
        return all.firstOrNull { it.id == currentFolderId } ?: all.firstOrNull(::isRecommended)
    }

    companion object {
        const val RECOMMENDED_NAME = "Streaming"

        private val accents = Regex("\\p{Mn}+")

        private fun fold(text: String): String = accents.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

        fun isRecommended(folder: DriveFolder): Boolean =
            folder.name.trim().equals(RECOMMENDED_NAME, ignoreCase = true)

        /** "Streaming" folders first, then alphabetical; files (non-folders) are left out. */
        fun from(folders: List<DriveFolder>): FolderPickerSections {
            val order = compareBy<DriveFolder>({ !isRecommended(it) }, { it.name.lowercase() })
            val onlyFolders = folders.filter { it.isFolder }.distinctBy { it.id }
            return FolderPickerSections(
                mine = onlyFolders.filter { it.ownedByMe }.sortedWith(order),
                shared = onlyFolders.filter { !it.ownedByMe }.sortedWith(order)
            )
        }
    }
}
