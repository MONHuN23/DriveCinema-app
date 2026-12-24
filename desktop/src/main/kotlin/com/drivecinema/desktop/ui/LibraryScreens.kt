package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.desktop.DesktopScreen
import com.drivecinema.desktop.library.LibraryState

// ---------------------------------------------------------------- Home

/** Account shown in the Home top bar. */
data class AccountInfo(val name: String, val email: String, val photoUrl: String?)

/** Task L.1: the top bar shared by Home, Films, Series and My Lists; [section] is one of these. */
data class LibraryTopBar(
    val library: LibraryState,
    val account: AccountInfo?,
    val section: DesktopScreen,
    val onSection: (DesktopScreen) -> Unit,
    val onSearch: () -> Unit,
    val menu: AccountMenuActions
)

/** What the account menu offers (FEAT-011): short, everything else is on the settings pages. */
data class AccountMenuActions(
    /** Null while the library is read. */
    val onRefresh: (() -> Unit)?,
    val onSettings: () -> Unit,
    val onNamingHelper: (() -> Unit)? = null,
    /** Task I.1; only once a Drive library is chosen. */
    val onFolders: (() -> Unit)? = null,
    /** "2 left" while uploads run or wait. */
    val importLeft: String? = null,
    val onOpenGuide: () -> Unit,
    val onSignOut: (() -> Unit)?,
    /** Films and series in the library, for the line under its name. */
    val titleCount: Int = 0
)

@Composable
internal fun Banner(message: String) {
    Text(
        message,
        color = DesktopColors.TextPrimary,
        fontSize = 13.sp,
        modifier = Modifier
            .padding(horizontal = PAGE_MARGIN)
            .fillMaxWidth()
            .background(Color(0xFF35220E), RoundedCornerShape(8.dp))
            .border(1.dp, Color(0xFFD97706), RoundedCornerShape(8.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
internal fun EmptyLibrary(ready: LibraryState.Ready?) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(480.dp)) {
            if (ready?.isSyncing == true) {
                CircularProgressIndicator(color = DesktopColors.Accent)
                Spacer(Modifier.height(16.dp))
                Text("Indexing your library…", color = DesktopColors.TextPrimary, fontSize = 18.sp)
                Text("Films and series appear as soon as the folder has been read.", color = DesktopColors.TextSecondary, fontSize = 13.sp)
            } else {
                Text("No films or series yet", color = DesktopColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Put films in a \"Films\" folder and series in \"Series/<Show>/Season 1\" inside " +
                        (ready?.folderName?.let { "\"$it\"" } ?: "your library folder") + ", then press Refresh.",
                    color = DesktopColors.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** A plain poster to pick from, as in the naming helper. */
@Composable
internal fun PosterCard(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .border(if (hovered) 3.dp else 0.dp, if (hovered) DesktopColors.Focus else Color.Transparent, RoundedCornerShape(8.dp))
                .background(DesktopColors.Surface)
        ) {
            RemoteImage(posterUrl, title, Modifier.fillMaxSize())
            if (posterUrl == null) {
                Text(
                    title,
                    color = DesktopColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, color = DesktopColors.TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        subtitle?.let { Text(it, color = DesktopColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

// ---------------------------------------------------------------- Library folder

@Composable
fun DiscoveringScreen() {
    Box(Modifier.fillMaxSize().background(DesktopColors.Background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = DesktopColors.Accent)
            Spacer(Modifier.height(16.dp))
            Text("Looking for your \"Streaming\" folder…", color = DesktopColors.TextPrimary, fontSize = 16.sp)
        }
    }
}
