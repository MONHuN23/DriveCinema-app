package com.drivecinema.desktop

import com.drivecinema.desktop.browse.BrowseKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Screens of the desktop app. */
sealed interface DesktopScreen {
    data object SignIn : DesktopScreen
    data object Home : DesktopScreen
    data object Search : DesktopScreen
    /** Task L.1: every film or every series, with sort and filters. */
    data class Browse(val kind: BrowseKind) : DesktopScreen
    /** The Help Center (Task P.4), at [topicId] when a page links to one (Task P.6). */
    data class SetupGuide(val topicId: String? = null) : DesktopScreen
    /** FEAT-011: the settings' first page, "Library & playback". */
    data object General : DesktopScreen
    /** FEAT-030: the folders on this PC, their streaming and uploads, and the paired devices. */
    data object Folders : DesktopScreen
    /** The Watchlist and the user's own lists. */
    data object MyLists : DesktopScreen
    /** Task I.2: play films stored on another PC. */
    data object Pcs : DesktopScreen
    data class MovieDetails(val itemId: String, val title: String) : DesktopScreen
    data class SeriesDetails(val seriesId: String, val title: String) : DesktopScreen
    /** A film collection, by its TMDB id (FEAT-017). */
    data class Collection(val id: Int) : DesktopScreen
    /** Task R.3: the naming helper. */
    data object NamingHelper : DesktopScreen
    /** Task R.3: a series' Naming check, opened from its page. */
    data class NamingCheck(val seriesId: String, val title: String) : DesktopScreen
    /** [fromStart]: "Start over" instead of resuming. */
    data class Player(val itemId: String, val title: String, val fromStart: Boolean = false) : DesktopScreen
}

/**
 * Task P.6 (decision D-P3): the pages shown inside the settings shell. The naming helper and the Help Center are in its
 * side list too, but open on top of it, so Back returns to the settings (FEAT-011).
 */
val DesktopScreen.isSettingsPage: Boolean
    get() = this == DesktopScreen.General || this == DesktopScreen.Folders || this == DesktopScreen.Pcs

/** Back stack for the desktop app: Esc / the Back button pop one screen, never below the root. */
class DesktopNavigator(start: DesktopScreen = DesktopScreen.SignIn) {

    private val stack = MutableStateFlow(listOf(start))

    val backStack: StateFlow<List<DesktopScreen>> = stack.asStateFlow()

    val current: DesktopScreen get() = stack.value.last()

    val canGoBack: Boolean get() = stack.value.size > 1

    fun navigate(screen: DesktopScreen) {
        if (current == screen) return
        stack.value = stack.value + screen
    }

    /**
     * Task P.6 (D-P3): opens a settings page. From another settings page it takes that page's place, so moving through
     * the side list never stacks pages and one Esc returns to the library; from anywhere else it opens on top.
     */
    fun openSettingsPage(page: DesktopScreen) {
        if (current == page) return
        if (current.isSettingsPage && page.isSettingsPage) replace(page) else navigate(page)
    }

    /** Swaps the top screen, e.g. the player moving on to the next episode (Back still returns to the series). */
    fun replace(screen: DesktopScreen) {
        stack.value = stack.value.dropLast(1) + screen
    }

    /** From the player to a film's or series' page: back to it when the player was opened from there, else in the player's place. */
    fun leaveTo(page: DesktopScreen) {
        if (stack.value.getOrNull(stack.value.size - 2) == page) back() else replace(page)
    }

    /** Replaces the whole stack, e.g. after sign-in (Home) or sign-out (SignIn). */
    fun resetTo(screen: DesktopScreen) {
        stack.value = listOf(screen)
    }

    /**
     * Task L.1: the Home / Films / Series / My Lists tabs (and Ctrl+1 to 4). The others sit one step above Home, so
     * Esc from them goes Home; whatever was open (details, search…) is closed.
     */
    fun openSection(screen: DesktopScreen) {
        stack.value = if (screen == DesktopScreen.Home) listOf(DesktopScreen.Home) else listOf(DesktopScreen.Home, screen)
    }

    companion object {
        /** The tab to highlight: the section the current screen was opened from (Home when none). Takes the collected back stack. */
        fun sectionOf(stack: List<DesktopScreen>): DesktopScreen =
            stack.getOrNull(1)?.takeIf { (it is DesktopScreen.Browse || it == DesktopScreen.MyLists) && stack.first() == DesktopScreen.Home }
                ?: DesktopScreen.Home
    }

    /** Returns false when already at the root (nothing popped). */
    fun back(): Boolean {
        if (!canGoBack) return false
        stack.value = stack.value.dropLast(1)
        return true
    }
}
