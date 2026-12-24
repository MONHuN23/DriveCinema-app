package com.drivecinema.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.app.core.devicesync.DeviceSyncController
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.desktop.library.LibraryState
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopConfirmDialog
import com.drivecinema.desktop.ui.design.DesktopGroup
import com.drivecinema.desktop.ui.design.DesktopGroupDivider
import com.drivecinema.desktop.ui.design.DesktopIconTile
import com.drivecinema.desktop.ui.design.DesktopListRow
import com.drivecinema.desktop.ui.design.DesktopSearchField
import com.drivecinema.desktop.ui.design.DesktopSectionHeader
import com.drivecinema.desktop.ui.design.DesktopStatusLine
import com.drivecinema.desktop.ui.design.DesktopSwitchRow

/** What "Library & playback" shows. A null switch isn't available (signed out, or not built in) and hides its section. */
data class GeneralState(
    val library: LibraryState.Ready?,
    val films: Int = 0,
    val series: Int = 0,
    val account: AccountInfo? = null,
    val skipIntro: Boolean? = null,
    val previews: PreviewMode = PreviewMode.MUTED,
    val deviceSync: Boolean? = null,
    /** "Last synced at 10:08", or what went wrong. */
    val deviceSyncStatus: String? = null,
    /** Whether an OpenSubtitles key is saved. */
    val hasOpenSubtitlesKey: Boolean? = null,
    /** Uploads to Drive are allowed. */
    val hasWriteAccess: Boolean = false
)

class GeneralActions(
    val changeFolder: () -> Unit = {},
    val refresh: () -> Unit = {},
    val setSkipIntro: (Boolean) -> Unit = {},
    val setPreviews: (PreviewMode) -> Unit = {},
    val setDeviceSync: (Boolean) -> Unit = {},
    val syncNow: () -> Unit = {},
    /** Null removes it; false: this can't be a key. */
    val setOpenSubtitlesKey: (String?) -> Boolean = { true },
    val getOpenSubtitlesKey: () -> Unit = {},
    val signOut: () -> Unit = {},
    val removeWriteAccess: () -> Unit = {}
)

/** FEAT-011: the settings' first page, with everything the account menu used to hold itself. */
@Composable
fun GeneralScreen(state: GeneralState, actions: GeneralActions) {
    var confirmRemoveAccess by remember { mutableStateOf(false) }
    PageHeader("Library & playback", "Where your films come from, and how they play on this computer.")
    state.library?.let { library ->
        SettingsCard(padding = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                DesktopIconTile(DesktopIcons.Folder, size = 64.dp, tint = FolderYellow)
                Column(Modifier.weight(1f)) {
                    Text("Library folder", style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                    Text(library.folderName, style = DesktopType.sectionTitle, color = DesktopColors.TextPrimary)
                    Text(
                        if (library.isSyncing) "Refreshing…" else librarySummary(state.films, state.series, library.updatedAt),
                        style = DesktopType.body,
                        color = DesktopColors.TextSecondary
                    )
                }
                DesktopButton("Change folder", actions.changeFolder, kind = DcButtonKind.Secondary, icon = DesktopIcons.SwapHoriz, enabled = !library.isSyncing)
                DesktopButton("Refresh", actions.refresh, icon = DesktopIcons.Refresh, loading = library.isSyncing)
            }
        }
    }
    DesktopSectionHeader("Playback")
    DesktopGroup {
        state.skipIntro?.let { on ->
            DesktopSwitchRow(
                SettingsLabels.SKIP_INTRO,
                checked = on,
                onCheckedChange = actions.setSkipIntro,
                supporting = "Shows a Skip intro button when intro times are known, and Next episode as soon as the credits start. " +
                    "Sends the show, season, episode and video length to SkipDB, then to IntroDB if SkipDB has no times.",
                icon = DesktopIcons.FastForward
            )
            DesktopGroupDivider()
        }
        DesktopListRow(
            SettingsLabels.PREVIEWS,
            supporting = "Plays up to 20 seconds of a film in its card while the pointer rests on it. Your watch progress doesn't change.",
            icon = DesktopIcons.Movie,
            trailing = {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreviewMode.entries.forEach { ChoiceChip(it.label, selected = it == state.previews) { actions.setPreviews(it) } }
                }
            }
        )
    }
    state.hasOpenSubtitlesKey?.let { OpenSubtitlesSection(it, actions) }
    state.deviceSync?.let { on ->
        DesktopSectionHeader("Sync")
        DesktopGroup {
            DesktopSwitchRow(
                SettingsLabels.SYNC_WITH_MY_DEVICES,
                checked = on,
                onCheckedChange = actions.setDeviceSync,
                // Off with a status: why it couldn't be turned on, or that Google's page is waiting.
                supporting = state.deviceSyncStatus.takeIf { !on } ?: DeviceSyncController.SWITCH_CAPTION,
                icon = DesktopIcons.Refresh
            )
            if (on) {
                DesktopGroupDivider()
                DesktopListRow(
                    state.deviceSyncStatus ?: "Not synced yet",
                    icon = DesktopIcons.CheckCircle,
                    trailing = { DesktopButton("Sync now", actions.syncNow, kind = DcButtonKind.Secondary) }
                )
            }
        }
    }
    state.account?.let { account ->
        DesktopSectionHeader(SettingsLabels.ACCOUNT)
        DesktopGroup {
            DesktopListRow(
                "Google account",
                supporting = "${account.email}\n" + if (state.hasWriteAccess) "Read access to Drive, and uploads" else "Read access to Drive",
                icon = DesktopIcons.Person,
                trailing = { DesktopStatusLine("Connected") }
            )
            DesktopGroupDivider()
            if (state.hasWriteAccess) {
                DesktopListRow(
                    "Uploads to Drive are allowed",
                    supporting = "Removing the permission signs you out. Files on this computer and on Drive stay as they are.",
                    icon = DesktopIcons.CloudUpload,
                    trailing = { DesktopButton("Remove write access", { confirmRemoveAccess = true }, kind = DcButtonKind.Tertiary, outlined = true) }
                )
                DesktopGroupDivider()
            }
            DesktopListRow(
                SettingsLabels.SIGN_OUT,
                supporting = "Your files and folders stay where they are.",
                icon = DesktopIcons.Logout,
                trailing = { DesktopButton(SettingsLabels.SIGN_OUT, actions.signOut, kind = DcButtonKind.Tertiary, outlined = true) }
            )
        }
    }
    if (confirmRemoveAccess) {
        DesktopConfirmDialog(
            title = "Remove write access?",
            text = "Google can only take back the whole sign-in, so DriveCinema signs out on this computer. Sign in again " +
                "for the normal read-only access; nothing on Drive changes.",
            confirmLabel = "Remove and sign out",
            onConfirm = {
                confirmRemoveAccess = false
                actions.removeWriteAccess()
            },
            onDismiss = { confirmRemoveAccess = false }
        )
    }
}

/** FEAT-026: the user's own key for looking up files by their content; without one nothing is ever sent. */
@Composable
private fun OpenSubtitlesSection(hasKey: Boolean, actions: GeneralActions) {
    var key by remember { mutableStateOf("") }
    var isWrong by remember { mutableStateOf(false) }
    val save = {
        isWrong = key.isBlank() || !actions.setOpenSubtitlesKey(key)
        if (!isWrong) key = ""
    }
    DesktopSectionHeader("Naming helper")
    DesktopGroup {
        DesktopListRow(
            "Recognise files with OpenSubtitles",
            supporting = "For episodes whose names say nothing. Sends a fingerprint of the file (64 bits), not its name or content.",
            icon = DesktopIcons.Search,
            trailing = {
                if (hasKey) {
                    DesktopStatusLine("Key saved")
                    DesktopButton("Remove key", { actions.setOpenSubtitlesKey(null) }, kind = DcButtonKind.Tertiary, outlined = true)
                } else Text("Off, needs a free key", style = DesktopType.body, color = DesktopColors.TextSecondary)
            }
        )
        if (!hasKey) {
            DesktopGroupDivider()
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                KeyStep(1, "Sign in on OpenSubtitles and create an API key there. It's free.") {
                    DesktopButton("Get a key", actions.getOpenSubtitlesKey, kind = DcButtonKind.Secondary, raised = true)
                }
                KeyStep(2, "Paste the key here.") {
                    DesktopSearchField(key, { key = it; isWrong = false }, "OpenSubtitles API key", Modifier.width(360.dp), height = 48.dp, onEnter = save, icon = null, isWrong = isWrong)
                    DesktopButton("Save key", save, enabled = key.isNotBlank())
                }
                if (isWrong) Row(Modifier.padding(start = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(DesktopIcons.Warning, contentDescription = null, tint = DesktopColors.Warning, modifier = Modifier.size(18.dp))
                    Text("This doesn't look like a key. Copy it again from OpenSubtitles.", style = DesktopType.body, color = DesktopColors.Warning)
                }
            }
        }
    }
}

@Composable
private fun KeyStep(number: Int, text: String, controls: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        NumberCircle(number)
        Text(text, style = DesktopType.lead, color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f))
        controls()
    }
}
