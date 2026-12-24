package com.drivecinema.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.desktop.DesktopScreen
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopSideItem
import com.drivecinema.desktop.ui.design.DesktopStatusLine

/**
 * The pages of the desktop's settings (task P.6, FEAT-011), in the side list's order under their [group]. The naming
 * helper and the Help Center are in the list too, but open as pages of their own ([DesktopScreen.isSettingsPage]).
 */
enum class SettingsPage(val screen: DesktopScreen, val label: String, val group: String) {
    GENERAL(DesktopScreen.General, "Library & playback", "Library"),
    FOLDERS(DesktopScreen.Folders, "Folders", "Sources"),
    PCS(DesktopScreen.Pcs, "Play from another PC", "Sources"),
    NAMING_HELPER(DesktopScreen.NamingHelper, SettingsLabels.NAMING_HELPER, "Tools"),
    HELP(DesktopScreen.SetupGuide(), SettingsLabels.HELP_CENTER, "Tools");

    val icon: ImageVector
        get() = when (this) {
            GENERAL -> DesktopIcons.VideoLibrary
            FOLDERS -> DesktopIcons.Folder
            PCS -> DesktopIcons.DesktopWindows
            NAMING_HELPER -> DesktopIcons.Article
            HELP -> DesktopIcons.HelpOutline
        }
}

/** What the shell's side list does: open a page in place of the current one, or go back to the library. */
class SettingsShellActions(
    val open: (DesktopScreen) -> Unit,
    val back: () -> Unit,
    val account: AccountInfo?
)

/**
 * The settings (task P.6, FEAT-011): a 248 dp side list (back to the library, the pages by group, the account at the
 * bottom) and the page at most 1112 dp wide. The side list swaps pages ([DesktopNavigator.openSettingsPage]), so one
 * Esc returns to the library.
 */
@Composable
fun SettingsScaffold(page: SettingsPage, actions: SettingsShellActions, content: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxSize().background(DesktopColors.Background)) {
        Column(Modifier.width(248.dp).fillMaxHeight().background(DesktopColors.Surface).padding(horizontal = 12.dp, vertical = 20.dp)) {
            DesktopButton("Library", onClick = actions.back, kind = DcButtonKind.Tertiary, icon = DesktopIcons.ArrowBack)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SettingsPage.entries.groupBy { it.group }.forEach { (group, pages) ->
                    Text(
                        group,
                        style = DesktopType.supporting,
                        color = DesktopColors.TextTertiary,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 6.dp)
                    )
                    pages.forEach { entry ->
                        DesktopSideItem(
                            entry.label,
                            isSelected = entry == page,
                            onClick = { actions.open(entry.screen) },
                            icon = entry.icon
                        )
                    }
                }
            }
            actions.account?.let { account ->
                Row(
                    Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Avatar(account, 36.dp)
                    Column {
                        Text(account.name, style = DesktopType.label.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        DesktopStatusLine("Drive connected")
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            key(page) {
                val scroll = rememberScrollState()
                Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = 1192.dp).fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 36.dp, bottom = 48.dp),
                        content = content
                    )
                }
                VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
        }
    }
}

/** A page's headline and one-line description, with its actions top right. */
@Composable
fun PageHeader(title: String, description: String?, actions: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 24.dp),
        verticalAlignment = if (description == null) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = DesktopType.display.copy(fontSize = 30.sp, lineHeight = 38.sp),
                color = DesktopColors.TextPrimary,
                modifier = Modifier.semantics { heading() }
            )
            if (description != null) Text(
                description,
                style = DesktopType.lead,
                color = DesktopColors.TextSecondary,
                modifier = Modifier.widthIn(max = 680.dp).padding(top = 6.dp)
            )
        }
        if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = actions)
    }
}
