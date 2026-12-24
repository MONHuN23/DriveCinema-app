package com.drivecinema.desktop.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.drivecinema.app.ui.icons.MaterialIconPaths as P

/**
 * Task L.2: the Material Icons the desktop UI uses, as vectors. Emoji came from the system's emoji font, so they looked
 * different (or were missing) on Fedora, Ubuntu and Windows; these look the same everywhere. The path data is shared
 * with Android in [com.drivecinema.app.ui.icons.MaterialIconPaths].
 */
object DesktopIcons {
    val PlayArrow by icon("PlayArrow", P.PLAY_ARROW)
    val Pause by icon("Pause", P.PAUSE)
    /** Circular arrow for "back 10 s"; mirrored for "forward 10 s" (see [SeekIcon]). */
    val Replay by icon("Replay", P.REPLAY)
    val SkipNext by icon("SkipNext", P.SKIP_NEXT)
    val SkipPrevious by icon("SkipPrevious", P.SKIP_PREVIOUS)
    val VideoLibrary by icon("VideoLibrary", P.VIDEO_LIBRARY)
    val VolumeUp by icon("VolumeUp", P.VOLUME_UP)
    val VolumeOff by icon("VolumeOff", P.VOLUME_OFF)
    val Fullscreen by icon("Fullscreen", P.FULLSCREEN)
    val FullscreenExit by icon("FullscreenExit", P.FULLSCREEN_EXIT)
    val Subtitles by icon("Subtitles", P.SUBTITLES)
    val Audiotrack by icon("Audiotrack", P.AUDIOTRACK)
    val ArrowBack by icon("ArrowBack", P.ARROW_BACK)
    val ExpandMore by icon("ExpandMore", P.EXPAND_MORE)
    val ChevronRight by icon("ChevronRight", P.CHEVRON_RIGHT)
    val Search by icon("Search", P.SEARCH)
    val Refresh by icon("Refresh", P.REFRESH)
    val Add by icon("Add", P.ADD)
    val Check by icon("Check", P.CHECK)
    val CheckCircle by icon("CheckCircle", P.CHECK_CIRCLE)
    val Star by icon("Star", P.STAR)
    val Info by icon("Info", P.INFO)
    val Warning by icon("Warning", P.WARNING)
    val Folder by icon("Folder", P.FOLDER)
    val Storage by icon("Storage", P.STORAGE)
    val CloudUpload by icon("CloudUpload", P.CLOUD_UPLOAD)
    val WifiTethering by icon("WifiTethering", P.WIFI_TETHERING)
    val DesktopWindows by icon("DesktopWindows", P.DESKTOP_WINDOWS)
    val HelpOutline by icon("HelpOutline", P.HELP_OUTLINE)
    val Logout by icon("Logout", P.LOGOUT)
    val Close by icon("Close", P.CLOSE)
    val Tv by icon("Tv", P.TV)
    // Milestone P
    val Smartphone by icon("Smartphone", P.SMARTPHONE)
    val Lock by icon("Lock", P.LOCK)
    val Wifi by icon("Wifi", P.WIFI)
    val VpnKey by icon("VpnKey", P.VPN_KEY)
    val Movie by icon("Movie", P.MOVIE)
    val Article by icon("Article", P.ARTICLE)
    val ContentCopy by icon("ContentCopy", P.CONTENT_COPY)
    val InsertDriveFile by icon("InsertDriveFile", P.INSERT_DRIVE_FILE)
    // FEAT-011
    val Settings by icon("Settings", P.SETTINGS)
    val Person by icon("Person", P.PERSON)
    val SwapHoriz by icon("SwapHoriz", P.SWAP_HORIZ)
    val FastForward by icon("FastForward", P.FAST_FORWARD)
    val MoreVert by icon("MoreVert", P.MORE_VERT)
    // FEAT-013
    val ChevronLeft by icon("ChevronLeft", P.CHEVRON_LEFT)
    val History by icon("History", P.HISTORY)
    val Bookmark by icon("Bookmark", P.BOOKMARK)
    val BookmarkBorder by icon("BookmarkBorder", P.BOOKMARK_BORDER)
    val Collection by icon("Collection", P.COLLECTION)
    /** Material "swap_vert", for the Films/Series sort menu; desktop-only, so its path lives here. */
    val Sort by icon("Sort", SWAP_VERT)
    // The bulk organizer's (FEAT-025), desktop-only too: Material "undo", "stop", "download" and "arrow_forward".
    val Undo by icon("Undo", UNDO)
    val Stop by icon("Stop", STOP)
    val Drop by icon("Drop", DOWNLOAD)
    val ArrowForward by icon("ArrowForward", ARROW_FORWARD)
    // The import page's (FEAT-029): a file that waits, and a title without a poster.
    val Clock by icon("Clock", P.CLOCK)
    val Edit by icon("Edit", P.EDIT)
    val FilmStrip by icon("FilmStrip", FILM_STRIP)

    /** Every icon, for the test that checks each path parses. */
    internal val all: List<ImageVector>
        get() = listOf(
            PlayArrow, Pause, Replay, SkipNext, SkipPrevious, VideoLibrary, VolumeUp, VolumeOff, Fullscreen, FullscreenExit, Subtitles, Audiotrack, ArrowBack, ExpandMore, ChevronRight, Search, Refresh, Add, Check, CheckCircle, Star, Info, Warning, Folder, Storage, CloudUpload, WifiTethering, DesktopWindows, HelpOutline, Logout, Close, Tv,
            Smartphone, Lock, Wifi, VpnKey, Movie, Article, ContentCopy, InsertDriveFile, Settings, Person, SwapHoriz, FastForward, MoreVert, ChevronLeft, History, Bookmark, BookmarkBorder, Collection, Sort, Undo, Stop, Drop, ArrowForward, Clock, Edit, FilmStrip
        )
}

private const val UNDO =
    "M12.5 8c-2.65 0-5.05.99-6.9 2.6L2 7v9h9l-3.62-3.62c1.39-1.16 3.16-1.88 5.12-1.88 3.54 0 6.55 2.31 7.6 5.5l2.37-.78C21.08 11.03 17.15 8 12.5 8z"
private const val STOP = "M6 6h12v12H6z"
private const val DOWNLOAD = "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z"
private const val ARROW_FORWARD = "M12 4l-1.41 1.41L16.17 11H4v2h12.17l-5.58 5.59L12 20l8-8z"
private const val FILM_STRIP =
    "M1.2 0h21.6v24H1.2zM3.6 2.4v3.6h3V2.4zM3.6 10.2v3.6h3v-3.6zM3.6 18v3.6h3V18zM17.4 2.4v3.6h3V2.4zM17.4 10.2v3.6h3v-3.6zM17.4 18v3.6h3V18z"
private const val SWAP_VERT = "M16 17.01V10h-2v7.01h-3L15 21l4-3.99h-3zM9 3L5 6.99h3V14h2V6.99h3L9 3z"

/** Built on first use; tinted by `Icon`, so the fill colour here doesn't matter. */
private fun icon(name: String, pathData: String): Lazy<ImageVector> = lazy {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(pathData), fill = SolidColor(Color.Black))
        .build()
}
