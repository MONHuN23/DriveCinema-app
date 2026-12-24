package com.drivecinema.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.desktop.DesktopScreen
import com.drivecinema.desktop.browse.BrowseKind
import com.drivecinema.desktop.library.LibraryState
import com.drivecinema.desktop.ui.design.DesktopPopups
import com.drivecinema.desktop.ui.design.DesktopStatusLine
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlin.io.path.name

/** The header's height; every control in it is [CONTROL_HEIGHT] high. */
internal val HEADER_HEIGHT = 76.dp
private val CONTROL_HEIGHT = 42.dp
private val MENU_WIDTH = 316.dp

/**
 * The top bar of Home, Films, Series and My Lists (Task L.1; desktop polish 2026-11): logo, section tabs, then search and the
 * account button, one height. It lies over the page's picture (FEAT-013) and is
 * solid once the page is scrolled ([isScrolled]), so nothing shows through it (BUG-033). The library folder is in the account menu; while it syncs, "Syncing…" sits left of
 * search.
 */
@Composable
internal fun TopBar(top: LibraryTopBar, isScrolled: Boolean) {
    val solid by animateFloatAsState(if (isScrolled) 1f else 0f, tween(120))
    val ready = top.library as? LibraryState.Ready
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().height(HEADER_HEIGHT)
            .background(Brush.verticalGradient(listOf(DesktopColors.Background.copy(alpha = 0.86f), DesktopColors.Background.copy(alpha = 0f))))
            .drawBehind { drawRect(DesktopColors.Background, alpha = solid) }
            .padding(horizontal = PAGE_MARGIN)
    ) {
        Text("DriveCinema", color = DesktopColors.Accent, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.width(8.dp))
        listOf(
            "Home" to DesktopScreen.Home,
            BrowseKind.FILMS.label to DesktopScreen.Browse(BrowseKind.FILMS),
            BrowseKind.SERIES.label to DesktopScreen.Browse(BrowseKind.SERIES),
            "My Lists" to DesktopScreen.MyLists
        ).forEachIndexed { i, (label, screen) -> SectionTab(label, "Ctrl+${i + 1}", selected = top.section == screen) { top.onSection(screen) } }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ready?.isSyncing == true) SyncingIndicator(ready.folderName)
            SearchButton(top.onSearch)
            if (top.account != null) {
                AccountButton(top.account, ready, top.menu)
            } else {
                HeaderPill(onClick = top.menu.onOpenGuide) {
                    Text(SettingsLabels.HELP_CENTER, color = DesktopColors.TextPrimary, fontSize = 14.sp)
                }
            }
        }
    }
}

/** Home / Films / Series / My Lists: bold with a red underline when selected. */
@Composable
private fun SectionTab(label: String, shortcut: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    WithTooltip(tooltipText(label, shortcut)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .hoverable(interaction)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Text(
                label,
                color = if (selected || hovered) DesktopColors.TextPrimary else DesktopColors.TextSecondary,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .width(24.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) DesktopColors.Accent else Color.Transparent)
            )
        }
    }
}

/** Shown only while the library syncs; the folder name is in the tooltip. */
@Composable
private fun SyncingIndicator(folderName: String) {
    WithTooltip("Syncing \"$folderName\"") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(CONTROL_HEIGHT).padding(horizontal = 4.dp)
        ) {
            CircularProgressIndicator(color = DesktopColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
            Text("Syncing…", color = DesktopColors.TextSecondary, fontSize = 13.sp)
        }
    }
}

/** A [CONTROL_HEIGHT] pill on Surface 1 that lifts on hover, with the keyboard focus ring. */
@Composable
private fun HeaderPill(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(CONTROL_HEIGHT)
            .desktopFocusRing(focused, CONTROL_HEIGHT / 2)
            .clip(CircleShape)
            .background(if (hovered) DesktopColors.SurfaceSelected else DesktopColors.SurfaceRaised.copy(alpha = 0.92f))
            .border(1.dp, Color(0x1AFFFFFF), CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        content = content
    )
}

@Composable
private fun SearchButton(onSearch: () -> Unit) {
    HeaderPill(onClick = onSearch, modifier = Modifier.width(280.dp)) {
        Icon(DesktopIcons.Search, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Search", color = DesktopColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(
            "Ctrl+F",
            color = DesktopColors.TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier
                .border(1.dp, DesktopColors.Outline, CircleShape)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/** The avatar alone; it opens the account menu, which starts with the account and the library folder. */
@Composable
private fun AccountButton(account: AccountInfo, library: LibraryState.Ready?, menu: AccountMenuActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        val focused by interaction.collectIsFocusedAsState()
        WithTooltip(account.name) {
            Avatar(
                account,
                CONTROL_HEIGHT,
                Modifier
                    .hoverRing(hovered || open)
                    .desktopFocusRing(focused, CONTROL_HEIGHT / 2)
                    .hoverable(interaction)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(interactionSource = interaction, indication = null, role = Role.Button) { open = true }
                    .semantics { contentDescription = "Account menu" }
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            offset = DpOffset(0.dp, 8.dp),
            shape = RoundedCornerShape(14.dp),
            containerColor = DesktopColors.Surface
        ) {
            DesktopPopups.Track()
            fun pick(action: () -> Unit) { open = false; action() }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).width(MENU_WIDTH)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 14.dp)
                ) {
                    Avatar(account, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            account.name,
                            style = DesktopType.label.copy(fontSize = 16.sp),
                            color = DesktopColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        DesktopStatusLine("Drive connected")
                    }
                }
                library?.let { LibraryCard(it, menu.titleCount, menu.onRefresh) }
                MenuEntry(DesktopIcons.Settings, SettingsLabels.SETTINGS, opens = true) { pick(menu.onSettings) }
                menu.onNamingHelper?.let { MenuEntry(DesktopIcons.Article, SettingsLabels.NAMING_HELPER, opens = true) { pick(it) } }
                menu.onFolders?.let { MenuEntry(DesktopIcons.Folder, "Folders", status = menu.importLeft) { pick(it) } }
                MenuEntry(DesktopIcons.HelpOutline, SettingsLabels.HELP_CENTER, opens = true) { pick(menu.onOpenGuide) }
                menu.onSignOut?.let {
                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(DesktopColors.Divider))
                    MenuEntry(DesktopIcons.Logout, SettingsLabels.SIGN_OUT) { pick(it) }
                }
            }
        }
    }
}

/** The library at the top of the account menu; refreshing it keeps the menu open. */
@Composable
private fun LibraryCard(library: LibraryState.Ready, titleCount: Int, onRefresh: (() -> Unit)?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .background(DesktopColors.SurfaceRaised, RoundedCornerShape(12.dp))
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Icon(DesktopIcons.Folder, contentDescription = null, tint = FolderYellow, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(library.folderName, style = DesktopType.label, color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (library.isSyncing) "Refreshing…" else libraryMenuLine(titleCount, library.updatedAt),
                style = DesktopType.supporting,
                color = DesktopColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onRefresh != null) {
            IconActionButton(DesktopIcons.Refresh, SettingsLabels.REFRESH_LIBRARY, onClick = onRefresh, size = 40.dp, iconSize = 20.dp, tint = DesktopColors.TextPrimary)
        } else {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DesktopColors.TextSecondary, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** An entry; [opens] puts a chevron at its end, [status] a dot and a few words. */
@Composable
private fun MenuEntry(icon: ImageVector, label: String, opens: Boolean = false, status: String? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .desktopFocusRing(focused, 10.dp)
            .background(if (hovered) DesktopColors.SurfaceRaised else Color.Transparent, RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(46.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(20.dp))
        Text(label, style = DesktopType.label.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextPrimary, modifier = Modifier.weight(1f))
        status?.let { DesktopStatusLine(it) }
        if (opens) Icon(DesktopIcons.ChevronRight, contentDescription = null, tint = DesktopColors.TextTertiary, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun Avatar(account: AccountInfo, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(DesktopColors.Focus),
        contentAlignment = Alignment.Center
    ) {
        Text(account.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.4f).sp)
        account.photoUrl?.let { RemoteImage(it, account.name, Modifier.fillMaxSize()) }
    }
}

/** A soft ring just outside a round control while it is hovered or its menu is open. */
private fun Modifier.hoverRing(show: Boolean): Modifier = drawWithContent {
    drawContent()
    if (show) {
        val ring = 2.dp.toPx()
        drawCircle(
            color = DesktopColors.TextPrimary.copy(alpha = 0.45f),
            radius = size.minDimension / 2 + 2.dp.toPx() + ring / 2,
            style = Stroke(ring)
        )
    }
}
