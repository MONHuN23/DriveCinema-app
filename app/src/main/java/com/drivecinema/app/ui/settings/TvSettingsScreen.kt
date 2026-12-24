package com.drivecinema.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcBanner
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcChevron
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.DcGroup
import com.drivecinema.app.ui.design.DcListRow
import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.design.dcRowColors
import com.drivecinema.app.ui.design.drawAccentBar
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.mobile.home.AccountUiState
import com.drivecinema.app.ui.setup.DeviceSyncTexts
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.app.ui.setup.SkipIntroTexts
import com.drivecinema.app.ui.tv.TvInitialFocus
import com.drivecinema.app.ui.tv.TvReturnFocus
import com.drivecinema.app.ui.tv.rememberTvReturnFocus

/** The TV Settings' left pane. */
enum class SettingsCategory(val label: String, val description: String) {
    Library(SettingsLabels.LIBRARY, "Your Google Drive library folder"),
    Sources(SettingsLabels.SOURCES, "Where videos come from besides Drive"),
    Playback(SettingsLabels.PLAYBACK, "How episodes play"),
    HelpAndAbout(SettingsLabels.HELP_AND_ABOUT, "Guides and credits"),
    /** At the bottom of the pane, as the account itself. */
    Account(SettingsLabels.ACCOUNT, "The Google account this TV uses");

    val icon: ImageVector
        get() = when (this) {
            Library -> TvLineIcons.Library
            Sources -> TvLineIcons.Storage
            Playback -> TvLineIcons.FastForward
            HelpAndAbout -> TvLineIcons.Help
            Account -> TvLineIcons.Person
        }
}

/**
 * One focusable row of the right pane; [key] lets Back from the screen it opened put the focus on it again. [note] shows
 * under the rows while this one has the focus: what the switch sends or stores, in full.
 */
private class PaneRow(val key: String, val note: String? = null, val content: @Composable (Modifier) -> Unit)

private val PANE_ROW_HEIGHT = 70.dp

/** Where a row's text starts: a divider starts there too. */
private val DIVIDER_INSET = 59.5.dp

private const val PREVIEWS_NOTE =
    "Plays up to 20 seconds from the video’s own source, and doesn’t change your watch progress. When it is off, or the connection is slow, the picture stays still."

/**
 * Task P.2, redrawn in Milestone M3: the TV's Settings, two panes (decision D-P4): categories on the left with the
 * account below them, the chosen one's rows on the right. The first category gets the focus; moving through the
 * categories shows each one's rows; Right enters the rows, Left or Back returns to the category; Back from the
 * categories returns to Home, whose account chip gets the focus again. Back from a screen opened here puts the focus on
 * the row that opened it.
 */
@Composable
fun TvSettingsScreen(state: SettingsScreenState, actions: SettingsActions, modifier: Modifier = Modifier) {
    var selected by rememberSaveable { mutableStateOf(SettingsCategory.Library) }
    val categoryFocus = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val firstRowFocus = remember { FocusRequester() }
    val returnFocus = rememberTvReturnFocus()
    var rowsHaveFocus by remember { mutableStateOf(false) }
    // Read by the dividers' drawing and the note only, so moving between rows recomposes none of them.
    val focusedRow = remember { mutableStateOf<String?>(null) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }

    TvInitialFocus(returnFocus) { runCatching { categoryFocus.getValue(selected).requestFocus() } }
    BackHandler(enabled = rowsHaveFocus) { runCatching { categoryFocus.getValue(selected).requestFocus() } }

    val rows = paneRows(selected, state, actions, returnFocus, onSignOut = { confirmSignOut = true })

    fun categoryModifier(category: SettingsCategory) = Modifier
        .focusRequester(categoryFocus.getValue(category))
        .onFocusChanged { if (it.isFocused) selected = category }
        .focusProperties { right = if (rows.isNotEmpty()) firstRowFocus else FocusRequester.Cancel }
        .testTag("tv_settings_category_${category.name}")
    val enterRows = { if (rows.isNotEmpty()) runCatching { firstRowFocus.requestFocus() } }

    DcFocusRoomScrolling {
        Box(modifier = modifier.fillMaxSize().background(DcColors.Canvas)) {
            Text(
                SettingsLabels.SETTINGS,
                style = DcTheme.type.headline,
                color = DcColors.Text1,
                modifier = Modifier.padding(start = 48.dp, top = 36.dp)
            )
            Column(
                modifier = Modifier.padding(start = 48.dp, top = 96.dp).width(236.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (SettingsCategory.entries - SettingsCategory.Account).forEach { category ->
                    TvSettingsCategoryRow(category, category == selected, onClick = { enterRows() }, categoryModifier(category))
                }
            }
            TvSettingsAccountRow(
                state.account,
                selected = selected == SettingsCategory.Account,
                onClick = { enterRows() },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 48.dp, bottom = 31.dp)
                    .width(236.dp)
                    .then(categoryModifier(SettingsCategory.Account))
            )
            Box(Modifier.padding(start = 312.dp, top = 36.dp, bottom = 31.dp).width(1.dp).fillMaxHeight().background(DcColors.Divider))

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { rowsHaveFocus = it.hasFocus }
                    .focusGroup()
                    .padding(start = 340.dp, end = 48.dp, top = 36.dp)
            ) {
                Text(selected.label, style = DcTheme.type.headline, color = DcColors.Text1)
                Text(
                    libraryCounts(state.filmCount, state.seriesCount)?.takeIf { selected == SettingsCategory.Library } ?: selected.description,
                    style = DcTheme.type.body,
                    color = DcColors.Text2,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Column(
                    modifier = Modifier
                        .padding(top = 14.dp - DcFocusRoom)
                        .testTag("tv_settings_rows")
                        .verticalScroll(rememberScrollState())
                        .padding(top = DcFocusRoom, bottom = 31.dp)
                ) {
                    DcGroup {
                        if (selected == SettingsCategory.Account) TvAccountHeader(state.account)
                        rows.forEachIndexed { index, row ->
                            key(selected, row.key) {
                                row.content(
                                    Modifier
                                        .heightIn(min = PANE_ROW_HEIGHT)
                                        .rowDivider(focusedRow, row.key, above = rows.getOrNull(index - 1)?.key)
                                        .then(if (index == 0) Modifier.focusRequester(firstRowFocus) else Modifier)
                                        .then(returnFocus.modifierFor(row.key))
                                        .onFocusChanged {
                                            if (it.isFocused) focusedRow.value = row.key
                                            else if (focusedRow.value == row.key) focusedRow.value = null
                                        }
                                        .focusProperties {
                                            left = categoryFocus.getValue(selected)
                                            if (index == 0) up = FocusRequester.Cancel
                                            if (index == rows.lastIndex) down = FocusRequester.Cancel
                                        }
                                        .testTag("tv_settings_row_${row.key}")
                                )
                            }
                        }
                    }
                    PaneNote(selected, state, rows, focusedRow)
                }
            }
        }
    }

    if (confirmSignOut) {
        SignOutDialog(
            onConfirm = {
                confirmSignOut = false
                actions.signOut()
            },
            onDismiss = { confirmSignOut = false }
        )
    }
}

/** The line between this row and the one [above]; none next to the focused row, whose border is there. */
private fun Modifier.rowDivider(focusedRow: State<String?>, key: String, above: String?): Modifier =
    if (above == null) this else drawBehind {
        val focused = focusedRow.value
        if (focused != key && focused != above) {
            val start = DIVIDER_INSET.toPx()
            drawRect(DcColors.Divider, Offset(start, 0f), Size(size.width - start - 1.5.dp.toPx(), 1.dp.toPx()))
        }
    }

private fun paneRows(
    category: SettingsCategory,
    state: SettingsScreenState,
    actions: SettingsActions,
    returnFocus: TvReturnFocus,
    onSignOut: () -> Unit
): List<PaneRow> {
    /** A row that opens another screen: Back from it focuses the row again. */
    fun opening(key: String, open: () -> Unit): () -> Unit = {
        returnFocus.opened(key)
        open()
    }
    return when (category) {
        SettingsCategory.Library -> buildList {
            if (state.account.isConnected) {
                add(PaneRow("refresh") {
                    RefreshLibraryRow(state.isRefreshingLibrary, actions.refreshLibrary, it, refreshedAt = state.libraryRefreshedAt)
                })
                add(PaneRow("switch") {
                    DcListRow(
                        SettingsLabels.SWITCH_LIBRARY_FOLDER,
                        supporting = "Pick another Drive folder as your library",
                        icon = TvLineIcons.Swap,
                        onClick = opening("switch", actions.switchLibraryFolder),
                        modifier = it,
                        trailing = { DcChevron() }
                    )
                })
            }
            if (state.pendingDuplicateCount > 0) {
                add(PaneRow("duplicates") {
                    DuplicatesRow(state.pendingDuplicateCount, opening("duplicates", actions.reviewDuplicates), it, showBadge = false)
                })
            }
            actions.openNamingHelper?.let { open ->
                add(PaneRow("naming") { NamingHelperRow(opening("naming", open), it) })
            }
        }

        SettingsCategory.Sources -> buildList {
            if (state.canAddLocalFolders) {
                add(PaneRow("local") {
                    DcListRow(
                        SettingsLabels.LOCAL_FOLDERS,
                        supporting = localFolderSummary(state.localFolderCount, canAdd = true, isTv = true),
                        icon = TvLineIcons.Folder,
                        onClick = opening("local", actions.openLocalFolders),
                        modifier = it,
                        trailing = { DcChevron() }
                    )
                })
            }
            add(PaneRow("pcs") {
                DcListRow(
                    SettingsLabels.MY_PCS,
                    supporting = state.pcSummary,
                    icon = TvLineIcons.Desktop,
                    onClick = opening("pcs", actions.openPcs),
                    modifier = it,
                    trailing = { DcChevron() }
                )
            })
            // Milestone D: the TV links phones once it is signed in (it plays from its own library).
            if (state.account.isConnected) {
                add(PaneRow("linkedPhones") {
                    DcListRow(
                        SettingsLabels.LINKED_PHONES,
                        supporting = "Phones that can start Play on TV here",
                        icon = TvLineIcons.Phone,
                        onClick = actions.openLinkedDevices,
                        modifier = it,
                        trailing = { DcChevron() }
                    )
                })
            }
        }

        SettingsCategory.Playback -> buildList {
            add(PaneRow("skipIntro", note = SkipIntroTexts.SWITCH_CAPTION) {
                SkipIntroRow(state.skipIntroEnabled, actions.setSkipIntro, it, supporting = "A Skip intro button when intro times are known")
            })
            add(PaneRow("previews", note = PREVIEWS_NOTE) {
                val mode = state.previewMode
                DcListRow(
                    SettingsLabels.PREVIEWS,
                    supporting = "The film or episode you rest on starts to play",
                    icon = TvLineIcons.Preview,
                    onClick = { actions.setPreviewMode(PreviewMode.entries[(mode.ordinal + 1) % PreviewMode.entries.size]) },
                    modifier = it,
                    trailing = { Text(mode.label, style = DcTheme.type.label, color = DcColors.Text1) }
                )
            })
            // Milestone Q: needs the Google sign-in, like Refresh.
            if (state.account.isConnected) {
                add(PaneRow("deviceSync", note = DeviceSyncTexts.SWITCH_CAPTION) {
                    DeviceSyncRow(
                        state.deviceSyncEnabled, state.deviceSyncStatus, actions.setDeviceSync, it,
                        caption = "Resume points and watched marks"
                    )
                })
            }
        }

        SettingsCategory.HelpAndAbout -> listOf(
            PaneRow("help") {
                DcListRow(
                    SettingsLabels.HELP_CENTER,
                    supporting = "Setup, devices, sharing, problems",
                    icon = TvLineIcons.Help,
                    onClick = opening("help", actions.openHelp),
                    modifier = it,
                    trailing = { DcChevron() }
                )
            },
            PaneRow("about") {
                DcListRow(
                    SettingsLabels.ABOUT,
                    icon = TvLineIcons.Info,
                    onClick = opening("about", actions.openAbout),
                    modifier = it,
                    trailing = { DcChevron() }
                )
            }
        )

        SettingsCategory.Account -> listOf(
            PaneRow("signOut") {
                DcListRow(
                    SettingsLabels.SIGN_OUT,
                    supporting = "Asks first. Watch history stays on this TV",
                    icon = TvLineIcons.Logout,
                    destructive = true,
                    onClick = onSignOut,
                    modifier = it
                )
            }
        )
    }
}

/** What a pane says below its rows (never focusable). */
@Composable
private fun PaneNote(category: SettingsCategory, state: SettingsScreenState, rows: List<PaneRow>, focusedRow: State<String?>) {
    if (category == SettingsCategory.Sources && !state.canAddLocalFolders) {
        DcBanner(
            TV_NO_FOLDER_PICKER,
            kind = DcBannerKind.Warning,
            modifier = Modifier.padding(top = 16.dp).testTag("tv_settings_no_folder_picker")
        )
        return
    }
    val text = when (category) {
        SettingsCategory.HelpAndAbout -> SkipIntroTexts.ATTRIBUTION
        SettingsCategory.Account -> "Only this TV signs out. Your phone and other devices stay signed in."
        else -> rows.find { it.key == focusedRow.value }?.note
    } ?: return
    Text(
        text,
        style = DcTheme.type.caption,
        color = DcColors.Text2,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp).testTag("tv_settings_note")
    )
}

/** The left pane's rows: white border = the focus, red bar = the chosen one. The label stays light on dark (BUG-013). */
@Composable
private fun Modifier.leftPaneRow(selected: Boolean, onClick: () -> Unit): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = dcRowColors(container = if (selected) DcColors.Surface2 else Color.Transparent)
    return this
        .fillMaxWidth()
        .dcFocusIndication(
            interactionSource,
            DcFocusIndication(colors, DcTokens.Radius.CONTROL.dp, focusedScale = 1.018f, style = DcFocusStyle.ElevatedRow)
        )
        .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick)
        .drawBehind { if (selected) drawAccentBar(DcColors.Brand) }
}

@Composable
private fun TvSettingsCategoryRow(category: SettingsCategory, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = if (selected) DcColors.Text1 else DcColors.Text2
    Row(
        modifier = modifier.height(52.dp).leftPaneRow(selected, onClick).padding(horizontal = 17.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(category.icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Text(category.label, style = DcTheme.type.rowTitle, color = color, maxLines = 1)
    }
}

/** The account at the bottom of the left pane, always readable: who, and whether Drive is connected. */
@Composable
private fun TvSettingsAccountRow(account: AccountUiState, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.height(64.dp).leftPaneRow(selected, onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsAvatar(account, size = 36.dp)
        Column {
            Text(
                account.name(),
                style = DcTheme.type.rowTitle,
                color = if (selected) DcColors.Text1 else DcColors.Text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            DriveStatus(account, connected = "Drive connected", style = DcTheme.type.caption, gap = 6.dp)
        }
    }
}

/** The Account pane's first line, above Sign out. */
@Composable
private fun TvAccountHeader(account: AccountUiState) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        SettingsAvatar(account, size = 56.dp)
        Column(Modifier.weight(1f)) {
            Text(account.name(), style = DcTheme.type.rowTitle, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
            account.email?.takeIf { it.isNotEmpty() && it != account.name() }?.let {
                Text(it, style = DcTheme.type.body.copy(lineHeight = 22.sp), color = DcColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        DriveStatus(
            account,
            connected = "Google Drive connected",
            style = DcTheme.type.caption.copy(fontWeight = FontWeight.Medium),
            gap = 8.dp
        )
    }
}

private fun AccountUiState.name(): String =
    displayName?.takeIf { it.isNotEmpty() } ?: email?.takeIf { it.isNotEmpty() } ?: SettingsLabels.ACCOUNT

@Composable
private fun DriveStatus(account: AccountUiState, connected: String, style: TextStyle, gap: Dp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
        Box(Modifier.size(8.dp).background(if (account.isConnected) DcColors.SuccessDot else DcColors.Text3, CircleShape))
        Text(
            if (account.isConnected) connected else "Not connected",
            style = style,
            color = if (account.isConnected) DcColors.Success else DcColors.Text2,
            maxLines = 1
        )
    }
}
