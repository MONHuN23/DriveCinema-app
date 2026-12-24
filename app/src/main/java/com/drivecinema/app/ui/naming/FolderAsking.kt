package com.drivecinema.app.ui.naming

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drivecinema.app.core.devicesync.DeviceSyncRunner.Trigger
import com.drivecinema.app.core.devicesync.FolderWishFile
import com.drivecinema.app.core.devicesync.FolderWishState
import com.drivecinema.app.core.devicesync.FolderWishes
import com.drivecinema.app.core.metadata.LibraryNames
import com.drivecinema.app.core.metadata.NamingGuide
import com.drivecinema.app.core.naming.NamingPick
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.icons.AppIcons

// FEAT-031: the naming helper's buttons that ask the PC for a folder on Drive.

/** The folders asked for so far ([file]) and what the buttons do; a folder goes by its path below the library. */
class FolderAsking(
    val file: FolderWishFile,
    /** Without "Sync with my devices" the PC never hears of a wish. */
    val syncIsOn: Boolean = true,
    val ask: (List<String>) -> Unit = {},
    val cancel: (List<String>) -> Unit = {},
    val openSettings: () -> Unit = {}
) {
    fun stateOf(path: String): FolderWishState? = FolderWishes.stateOf(file, path)

    /** Of [paths] together; null while one of them wasn't asked for. */
    fun stateOf(paths: List<String>): FolderWishState? {
        val states = paths.map { stateOf(it) ?: return null }
        return states.firstOrNull { it is FolderWishState.Failed } ?: states.firstOrNull { it == FolderWishState.Waiting } ?: FolderWishState.Ready
    }
}

@Composable
internal fun rememberFolderAsking(wishes: FolderWishes, sync: (Trigger) -> Unit, syncIsOn: Boolean, openSettings: () -> Unit): FolderAsking {
    val file by wishes.file.collectAsStateWithLifecycle()
    // The PC may have answered since the last sync.
    LaunchedEffect(Unit) { if (file.wishes.keys.any { file.answerTo(it) == null }) sync(Trigger.FOREGROUND) }
    return FolderAsking(
        file,
        syncIsOn,
        ask = { wishes.ask(it); sync(Trigger.LIST_CHANGED) },
        cancel = { it.forEach(wishes::cancel); sync(Trigger.LIST_CHANGED) },
        openSettings = openSettings
    )
}

internal fun NamingPick.Series.seasonPath(seasonFolder: String) = "${LibraryNames.SERIES_FOLDER}/$folderName/$seasonFolder"

/** The phone's "Create +" beside a season folder's Copy. */
@Composable
internal fun CreatePill(folders: FolderAsking, paths: List<String>) {
    DcPill(
        NamingTexts.ASK_CREATE,
        onClick = { folders.ask(paths) },
        white = true,
        height = 44.dp,
        modifier = Modifier.semantics { contentDescription = NamingTexts.createOnDrive(paths.joinToString()) }.testTag("naming_ask")
    )
}

/**
 * The button that asks for the folders at [paths], and once they are asked for, how it goes: waiting for the PC, ready, or why
 * it couldn't be made. [name] is the folder in the words shown (null: "it"). One button all along, so it keeps the TV's focus.
 */
@Composable
internal fun FolderAskLine(
    folders: FolderAsking,
    paths: List<String>,
    modifier: Modifier = Modifier,
    name: String? = null,
    create: String = NamingTexts.ASK_CREATE,
    atEnd: Boolean = true,
    /** Under the button until it is pressed. */
    hint: String? = null,
    buttonFocus: FocusRequester = remember { FocusRequester() },
    beside: @Composable RowScope.() -> Unit = {}
) {
    val isTv = DcTheme.formFactor.isTv
    val state = folders.stateOf(paths)
    val isReady = state == FolderWishState.Ready
    val needsSync = state == FolderWishState.Waiting && !folders.syncIsOn
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            // From an episode the remote comes to this folder's button, not to "Create both".
            Modifier.fillMaxWidth().focusRestorer(buttonFocus).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, if (atEnd) Alignment.End else Alignment.Start)
        ) {
            // The TV's button says "Ready" itself: something has to hold the focus.
            if (state != null && !(isTv && isReady)) {
                val color = if (isReady) DcColors.Success else DcColors.Warning
                Icon(
                    if (isReady) AppIcons.Check else if (state == FolderWishState.Waiting) AppIcons.Clock else AppIcons.Warning,
                    contentDescription = null, tint = color, modifier = Modifier.size(20.dp)
                )
                Text(
                    when (state) {
                        FolderWishState.Waiting -> NamingTexts.wishWaiting(name)
                        FolderWishState.Ready -> NamingTexts.wishReady(name)
                        is FolderWishState.Failed -> state.reason
                    },
                    style = DcTheme.type.label, color = color, modifier = Modifier.weight(1f, fill = atEnd).testTag("naming_ask_state")
                )
            }
            if (isTv || !isReady) {
                DcPill(
                    when (state) {
                        null -> create
                        FolderWishState.Waiting -> NamingTexts.CANCEL
                        FolderWishState.Ready -> NamingTexts.wishReady(name)
                        is FolderWishState.Failed -> NamingTexts.RETRY
                    },
                    onClick = {
                        when (state) {
                            FolderWishState.Waiting -> folders.cancel(paths.filter { folders.stateOf(it) == FolderWishState.Waiting })
                            FolderWishState.Ready -> Unit
                            else -> folders.ask(paths.filter { folders.stateOf(it).let { one -> one == null || one is FolderWishState.Failed } })
                        }
                    },
                    white = state == null,
                    done = isReady,
                    bare = !isTv && state == FolderWishState.Waiting,
                    // "Create +" has its own.
                    icon = if (isReady) AppIcons.Check else if (state == null && create != NamingTexts.ASK_CREATE) AppIcons.Add else null,
                    height = if (atEnd) 44.dp else 48.dp,
                    modifier = Modifier
                        .focusRequester(buttonFocus)
                        .then(if (state == null) Modifier.semantics { contentDescription = NamingTexts.createOnDrive(paths.joinToString()) } else Modifier)
                        .testTag("naming_ask")
                )
            }
            // Beside Cancel on the TV: one line less on its low screen.
            if (isTv && needsSync) SettingsPill(folders)
            beside()
        }
        val help = when (state) {
            null -> hint
            FolderWishState.Waiting -> if (needsSync) NamingTexts.WISH_NEEDS_SYNC else NamingTexts.WISH_HELP
            else -> null
        }
        if (help != null) Text(help, style = DcTheme.type.body, color = DcColors.Text2)
        if (!isTv && needsSync) SettingsPill(folders)
    }
}

@Composable
private fun SettingsPill(folders: FolderAsking) =
    DcPill(NamingTexts.OPEN_SETTINGS, onClick = folders.openSettings, height = 44.dp, modifier = Modifier.testTag("naming_ask_settings"))

/** "Where it goes on Drive" for a film, with the button that asks for a folder of its own; then the file goes in that. */
@Composable
internal fun FilmPlace(plan: NamingGuide.FilmPlan, folders: FolderAsking?) {
    val folder = plan.fileName.substringBeforeLast('.')
    val paths = listOf("${LibraryNames.FILMS_FOLDER}/$folder")
    NamingCard(NamingTexts.WHERE) {
        NamingTree(listOfNotNull(LibraryNames.FILMS_FOLDER, folder.takeIf { folders?.stateOf(paths) != null }), plan.fileName)
        if (folders != null) FolderAskLine(folders, paths, Modifier.padding(top = 10.dp))
    }
}

/** The TV's buttons for the shown season's folder ([shown]) and for every season's (not the specials', nor an announced one's without episodes). */
@Composable
internal fun TvAskForSeasons(folders: FolderAsking, picked: NamingPick.Series, shown: List<String>) {
    // A season not loaded yet has the usual folder; one with an arc's own folder is asked for where it is shown.
    val all = picked.orderedSections.filter { it.season > 0 && picked.episodeCount(it.season) > 0 && it.layout == NamingGuide.Layout.SHOW_SEASON }
        .map { "${LibraryNames.SERIES_FOLDER}/${picked.plan?.folderName}/${LibraryNames.seasonFolder(it.season)}" }
    val left = all.filter { folders.stateOf(it) == null }
    val buttonFocus = remember { FocusRequester() }
    val name = shown.singleOrNull() ?: NamingTexts.counted(shown.size, "folder")
    FolderAskLine(
        folders, shown.map(picked::seasonPath), Modifier.padding(vertical = 8.dp),
        name = name, create = NamingTexts.createOnDrive(name), atEnd = false, hint = NamingTexts.WISH_FOLDERS_HELP, buttonFocus = buttonFocus
    ) {
        if (left.size > 1) {
            DcPill(
                NamingTexts.createSeasons(left.size, all.size),
                // This button goes away: the focus mustn't go with it.
                onClick = { buttonFocus.requestFocus(); folders.ask(left) },
                icon = AppIcons.Add,
                height = 48.dp,
                modifier = Modifier.testTag("naming_ask_all")
            )
        }
    }
}
