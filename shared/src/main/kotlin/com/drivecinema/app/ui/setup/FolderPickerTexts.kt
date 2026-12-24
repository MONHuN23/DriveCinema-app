package com.drivecinema.app.ui.setup

import com.drivecinema.app.core.network.FolderValidationResult

/** The words of "Choose your library" (FEAT-012), the same on the phone, the TV and the PC. */
object FolderPickerTexts {
    const val TITLE = "Choose your library"
    const val INTRO = "Pick the Drive folder that holds your Films and Series folders."
    const val REFRESH = "Refresh"
    const val SETUP_GUIDE = "Setup guide"
    const val SIGN_OUT = "Sign out"
    const val SEARCH = "Search folders"
    const val RECOMMENDED = "Recommended"
    const val YOUR_DRIVE = "Your Drive"
    const val SHARED_WITH_YOU = "Shared with you"
    const val CURRENT = "Current library"
    const val INSIDE = "Inside this folder"
    const val LOOKING = "Looking inside…"
    const val USE = "Use this folder"
    const val LATER = "You can change it later in Settings."
    const val TV_USE = "OK uses this folder. $LATER"
    const val PICK_ONE = "Pick a folder to see what is inside."

    fun sharedBy(ownerName: String?): String = "Shared by ${ownerName ?: "another account"}"

    fun noMatch(query: String): String = "No folders match \"${query.trim()}\"."

    /** The library folders found inside. */
    fun folders(inside: FolderValidationResult?): List<String> {
        val valid = inside as? FolderValidationResult.Valid ?: return emptyList()
        return listOfNotNull("Films".takeIf { valid.filmsFolderId != null }, "Series".takeIf { valid.seriesFolderId != null })
    }

    /** What was found, one line each; empty for a folder that can't be the library or couldn't be read. */
    fun findings(inside: FolderValidationResult?): List<String> {
        val folders = folders(inside)
        return when {
            folders.isNotEmpty() -> folders.map { "$it folder found" }
            inside is FolderValidationResult.Valid -> listOf("Videos found")
            else -> emptyList()
        }
    }

    /** One line about the inside; null is a folder Drive couldn't show. */
    fun line(inside: FolderValidationResult?): String = when (inside) {
        is FolderValidationResult.Valid -> "Has ${folders(inside).joinToString(" and ").ifEmpty { "videos" }} inside"
        is FolderValidationResult.Invalid -> "No Films or Series folder and no videos inside"
        null -> "Couldn't look inside"
    }
}
