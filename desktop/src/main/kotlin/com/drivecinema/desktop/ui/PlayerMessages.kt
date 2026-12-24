package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.player.PlayerItemInfo
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.desktop.auth.BrowserLauncher
import com.drivecinema.desktop.player.FedoraCodecs
import com.drivecinema.desktop.player.VlcAvailability
import com.drivecinema.desktop.player.VlcInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PlayerMessageAction(val label: String, val icon: ImageVector? = null, val onClick: () -> Unit)

/** The one card for everything the player has to say; the first action is the red one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerMessageCard(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    text: String,
    actions: List<PlayerMessageAction>,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .padding(16.dp)
            .width(430.dp)
            .background(DesktopColors.Surface.copy(alpha = .96f), shape)
            .border(1.dp, Color.White.copy(alpha = .10f), shape)
            .padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(26.dp))
            Text(title, color = DesktopColors.TextPrimary, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
        }
        Text(text, color = PlayerTextDim, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 10.dp))
        FlowRow(
            Modifier.padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            actions.forEachIndexed { index, action -> MessagePill(action, primary = index == 0) }
        }
    }
}

@Composable
private fun MessagePill(action: PlayerMessageAction, primary: Boolean, large: Boolean = false) {
    PlayerPill(
        action.label, action.onClick, icon = action.icon, height = if (large) 48.dp else 44.dp,
        container = if (primary) DesktopColors.Accent else DesktopColors.SurfaceSelected,
        hoverContainer = if (primary) PlayerRedHover else DesktopColors.Outline
    )
}

/** The title's own picture, dark, behind a message or while the video loads. */
@Composable
internal fun PlayerBackdrop(info: PlayerItemInfo?) {
    val url = TmdbImages.backdrop(info?.picturePath) ?: return
    RemoteImage(url, contentDescription = null, modifier = Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .68f)))
}

/** A message in place of the video: the picture, the top bar (Back, Details), and [content] in the middle. */
@Composable
internal fun PlayerStage(info: PlayerItemInfo?, state: PlayerControlsState, actions: PlayerControlsActions, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        PlayerBackdrop(info)
        PlayerTopBar(state, actions, Modifier.align(Alignment.TopCenter))
        content()
    }
}

/** Until the first picture: what is starting. */
@Composable
internal fun PlayerLoading(title: PlayerTitle) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        CircularProgressIndicator(color = DesktopColors.Accent, modifier = Modifier.size(52.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title.title, color = DesktopColors.TextPrimary, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            title.eyebrow?.let { Text(it, color = PlayerTextDim, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
internal fun CannotPlayCard(message: String, onBack: () -> Unit, onDetails: () -> Unit) {
    PlayerMessageCard(
        DesktopIcons.Warning, DesktopColors.Danger, "This video can't play here", message,
        listOf(PlayerMessageAction("Back", onClick = onBack), PlayerMessageAction("Details", DesktopIcons.Info, onDetails))
    )
}

/** Task I.2: the connection to the PC is too slow for this film; the other copy is offered first when there is one. */
@Composable
internal fun SlowConnectionCard(request: PlaybackRequest.SlowConnection, onChoice: (playFromPc: Boolean) -> Unit, onCancel: () -> Unit) {
    PlayerMessageCard(
        DesktopIcons.Wifi, DesktopColors.Warning, "Slow connection to the PC", request.message,
        listOfNotNull(
            PlayerMessageAction("Play from Drive") { onChoice(false) }.takeIf { request.hasFallback },
            PlayerMessageAction("Play from the PC anyway") { onChoice(true) },
            PlayerMessageAction("Cancel", onClick = onCancel)
        )
    )
}

/** VLC missing: install it in place (apt/dnf after the password dialog, winget after the Windows prompt) or open the download page. */
@Composable
internal fun VlcMissingCard(onRetry: () -> Unit, onBack: () -> Unit) {
    val plan = remember { VlcInstaller.plan() }
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    val install = { plan: VlcInstaller.Plan.Install ->
        installing = true
        status = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { VlcInstaller.install(plan.command) }
            val found = result == VlcInstaller.Result.Installed && withContext(Dispatchers.IO) { VlcAvailability.recheck() }
            installing = false
            status = when (result) {
                VlcInstaller.Result.Installed -> if (found) null else "VLC is installed. Restart DriveCinema to start playing."
                VlcInstaller.Result.Cancelled -> "Installation cancelled. Nothing was changed."
                is VlcInstaller.Result.Failed -> "Installing VLC failed:\n${result.detail}\n\n${plan.manualHint}"
            }
            if (found) onRetry()
        }
        Unit
    }
    val note = when {
        installing -> "Installing VLC… This can take a few minutes."
        status != null -> status
        plan is VlcInstaller.Plan.Install -> plan.confirmNote
        else -> "Download VLC (64-bit) from videolan.org, install it, then restart DriveCinema."
    }
    val back = PlayerMessageAction("Back", onClick = onBack)
    PlayerMessageCard(
        DesktopIcons.Movie, PlayerTextDim, "VLC is needed to play videos",
        "DriveCinema plays videos with VLC, and it is not installed on this PC yet.\n\n$note",
        when {
            installing -> listOf(back)
            plan is VlcInstaller.Plan.Install -> listOf(PlayerMessageAction("Install VLC") { install(plan) }, back)
            plan is VlcInstaller.Plan.OpenDownloadPage -> listOf(
                PlayerMessageAction("Open download page") {
                    if (!BrowserLauncher.open(plan.url)) status = "Open ${plan.url} in your browser."
                },
                back
            )
            else -> listOf(back)
        }
    )
}

/** BUG-042: Fedora with `ffmpeg-free`: install RPM Fusion's full codecs after the password dialog, or play anyway. */
@Composable
internal fun CodecsMissingCard(onRetry: () -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    val install = {
        installing = true
        status = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { VlcInstaller.install(FedoraCodecs.COMMAND) }
            val stillMissing = withContext(Dispatchers.IO) { FedoraCodecs.recheck() }
            installing = false
            installed = result == VlcInstaller.Result.Installed && !stillMissing
            status = when {
                // VLC has loaded the old libavcodec already; a new process picks up the full one.
                installed -> "The codecs are installed. Restart DriveCinema to start playing."
                result == VlcInstaller.Result.Cancelled -> "Installation cancelled. Nothing was changed."
                result is VlcInstaller.Result.Failed -> "Installing the codecs failed:\n${result.detail}\n\n${FedoraCodecs.MANUAL_HINT}"
                else -> "The codecs still look missing.\n\n${FedoraCodecs.MANUAL_HINT}"
            }
        }
        Unit
    }
    val note = if (installing) "Installing the codecs… This can take a few minutes." else status ?: VlcInstaller.PASSWORD_NOTE
    val back = PlayerMessageAction("Back", onClick = onBack)
    PlayerMessageCard(
        DesktopIcons.Movie, PlayerTextDim, "VLC needs more codecs",
        "Fedora's own VLC can't play HEVC (H.265) video or Dolby Digital Plus (E-AC-3) and DTS sound, which most films and " +
            "series use. The full codecs come from RPM Fusion.\n\n$note",
        if (installing || installed) listOf(back) else listOf(
            PlayerMessageAction("Install codecs", onClick = install),
            PlayerMessageAction("Play anyway") {
                FedoraCodecs.skipForThisSession()
                onRetry()
            },
            back
        )
    )
}

/**
 * The end of the video: a manual choice, with no countdown and no autoplay. With a next episode it fills the window;
 * otherwise a small "Finished" card. [onOpenPage] = the film's or series' page.
 */
@Composable
internal fun PlayerEndScreen(
    title: PlayerTitle,
    next: PlayerTitle?,
    nextInfo: PlayerItemInfo?,
    onNextEpisode: () -> Unit,
    onWatchAgain: () -> Unit,
    onOpenPage: (() -> Unit)?,
    onBack: () -> Unit
) {
    val watchAgain = PlayerMessageAction("Watch again", DesktopIcons.Replay, onWatchAgain)
    if (next == null) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .65f)), contentAlignment = Alignment.Center) {
            PlayerMessageCard(
                DesktopIcons.CheckCircle, DesktopColors.Success, "Finished", "${title.title} is marked as watched.",
                listOf(
                    PlayerMessageAction(
                        if (onOpenPage == null) "Back" else if (title.code != null) "Back to the series" else "Back to the film",
                        onClick = onOpenPage ?: onBack
                    ),
                    watchAgain
                )
            )
        }
        return
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f)).background(
            Brush.horizontalGradient(0f to playerScrim(.96f), .45f to playerScrim(.86f), 1f to playerScrim(.5f))
        )
    ) {
        val hasRoomForPicture = maxWidth >= 1000.dp
        Row(
            Modifier.align(Alignment.Center).padding(horizontal = if (hasRoomForPicture) 96.dp else 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(72.dp)
        ) {
            NextUp(next, nextInfo, onNextEpisode, watchAgain, onOpenPage, Modifier.weight(1f))
            TmdbImages.backdrop(nextInfo?.picturePath)?.takeIf { hasRoomForPicture }?.let { url ->
                val shape = RoundedCornerShape(14.dp)
                RemoteImage(
                    url, contentDescription = null,
                    modifier = Modifier.weight(.86f).widthIn(max = 576.dp).aspectRatio(16f / 9f).clip(shape).border(1.dp, Color.White.copy(alpha = .16f), shape)
                )
            }
        }
        Box(Modifier.padding(start = 24.dp, top = 20.dp)) { PlayerBackButton(onBack) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextUp(
    next: PlayerTitle, info: PlayerItemInfo?, onNextEpisode: () -> Unit, watchAgain: PlayerMessageAction, onOpenPage: (() -> Unit)?, modifier: Modifier
) {
    Column(modifier) {
        Text(
            listOfNotNull("Next up", next.code).joinToString(" · "),
            color = PlayerTextDim, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold
        )
        Text(
            next.title, color = DesktopColors.TextPrimary, fontSize = 44.sp, lineHeight = 54.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
        )
        info?.lengthLine?.let { Text(it, color = DesktopColors.TextSecondary, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 6.dp)) }
        info?.overview?.let {
            Text(
                it, color = PlayerTextDim, fontSize = 16.sp, lineHeight = 25.sp, maxLines = 5, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp).widthIn(max = 520.dp)
            )
        }
        FlowRow(
            Modifier.padding(top = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MessagePill(PlayerMessageAction("Next episode", DesktopIcons.PlayArrow, onNextEpisode), primary = true, large = true)
            MessagePill(watchAgain, primary = false, large = true)
            if (onOpenPage != null) MessagePill(PlayerMessageAction("Series page", DesktopIcons.VideoLibrary, onOpenPage), primary = false, large = true)
        }
    }
}
