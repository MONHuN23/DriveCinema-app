package com.drivecinema.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.drivecinema.app.core.player.PlayerItemInfo
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.icons.AppIcons

class PlayerMessageAction(val label: String, val onClick: () -> Unit, val icon: ImageVector? = null, val tag: String = "")

/** The one card for everything the player has to say; the first action is the red one and has the remote's focus. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerMessageCard(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    text: String,
    actions: List<PlayerMessageAction>,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    val firstFocus = rememberFocusOnShow()
    Column(
        modifier = modifier
            .padding(16.dp)
            .widthIn(max = if (DcTheme.formFactor.isTv) 520.dp else 430.dp)
            .fillMaxWidth()
            .background(DcColors.Surface1.copy(alpha = .96f), shape)
            .border(1.dp, Color.White.copy(alpha = .10f), shape)
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag("player_message_card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(26.dp))
            Text(title, style = DcTheme.type.title.copy(fontWeight = FontWeight.Bold), color = DcColors.Text1)
        }
        Text(text, style = DcTheme.type.body, color = PlayerTextDim, modifier = Modifier.padding(top = 10.dp))
        FlowRow(
            modifier = Modifier.padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            actions.forEachIndexed { index, action ->
                DcButton(
                    action.label,
                    onClick = action.onClick,
                    icon = action.icon,
                    kind = if (index == 0) DcButtonKind.Primary else DcButtonKind.Secondary,
                    modifier = Modifier.then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier).testTag(action.tag)
                )
            }
        }
    }
}

/** The copies to pick from when the connection to the PC looks too slow, and how to start one. */
class SlowConnectionChoice(val resolved: ResolvedPlayback.SlowConnection, val play: (ResolvedPlayback.Playable) -> Unit)

@Composable
fun SlowConnectionDialog(choice: SlowConnectionChoice, onDismiss: () -> Unit) {
    val resolved = choice.resolved
    fun play(copy: ResolvedPlayback.Playable): () -> Unit = {
        onDismiss()
        choice.play(copy)
    }
    Dialog(onDismissRequest = onDismiss) {
        PlayerMessageCard(
            icon = AppIcons.Wifi,
            iconColor = DcColors.Warning,
            title = "Slow connection to the PC",
            text = resolved.verdict.message(hasDriveCopy = resolved.fallback != null),
            actions = listOfNotNull(
                resolved.fallback?.let {
                    PlayerMessageAction(if (it.source is PlaybackSource.Drive) "Play from Drive" else "Play the other copy", play(it), tag = "slow_play_fallback")
                },
                PlayerMessageAction("Play from the PC anyway", play(resolved.pc), tag = "slow_play_pc"),
                PlayerMessageAction("Cancel", onDismiss)
            )
        )
    }
}

/** TV: gives the focus to the control this is put on as soon as it is there; a phone gets no focus. */
@Composable
private fun rememberFocusOnShow(): FocusRequester {
    val requester = remember { FocusRequester() }
    if (DcTheme.formFactor.isTv) {
        LaunchedEffect(Unit) {
            for (attempt in 1..5) {
                withFrameNanos { }
                if (runCatching { requester.requestFocus() }.getOrDefault(false)) break
            }
        }
    }
    return requester
}

/** Until the first picture: what is starting. */
@Composable
internal fun PlayerLoading(title: PlayerTitle) {
    Column(
        Modifier.fillMaxSize().padding(24.dp).testTag("player_loading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        CircularProgressIndicator(color = DcColors.Brand, modifier = Modifier.size(52.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title.title, style = DcTheme.type.title.copy(fontWeight = FontWeight.Bold), color = DcColors.Text1, textAlign = TextAlign.Center)
            title.eyebrow?.let { Text(it, style = DcTheme.type.body, color = PlayerTextDim, textAlign = TextAlign.Center) }
        }
    }
}

/** "No sound on this device": a note that leaves the film in view; [message] says what can't play. */
@Composable
internal fun NoSoundNotice(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier, closeFocusRequester: FocusRequester? = null) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .widthIn(max = 480.dp)
            .background(DcColors.Surface1.copy(alpha = .96f), shape)
            .border(1.dp, Color.White.copy(alpha = .10f), shape)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
            .testTag("player_no_sound_notice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(AppIcons.VolumeOff, contentDescription = null, tint = DcColors.Warning, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text("No sound on this device", style = DcTheme.type.label, color = DcColors.Text1)
            Text(message, style = DcTheme.type.body, color = PlayerTextDim)
        }
        PlayerControl(
            onClick = onDismiss,
            idle = Color.Transparent,
            focusRequester = closeFocusRequester,
            modifier = Modifier.size(48.dp).testTag("player_no_sound_dismiss")
        ) { Icon(AppIcons.Close, contentDescription = "Dismiss", tint = Color.White, modifier = Modifier.size(20.dp)) }
    }
}

/**
 * The end of the video: a manual choice, with no countdown and no autoplay. With a next episode it fills the screen
 * and Next episode has the focus; otherwise a small "Finished" card. [onOpenPage] = the film's or series' page.
 */
@Composable
fun PlayerEndScreen(
    title: PlayerTitle,
    next: PlayerTitle?,
    nextInfo: PlayerItemInfo?,
    onNextEpisode: () -> Unit,
    onWatchAgain: () -> Unit,
    onOpenPage: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (next == null) {
        Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = .65f)), contentAlignment = Alignment.Center) {
            PlayerMessageCard(
                icon = AppIcons.CheckCircle,
                iconColor = DcColors.Success,
                title = "Finished",
                text = "${title.title} is marked as watched.",
                actions = listOf(
                    PlayerMessageAction(
                        if (onOpenPage == null) "Back" else if (title.code != null) "Back to the series" else "Back to the film",
                        onOpenPage ?: onBack,
                        tag = "player_end_back_button"
                    ),
                    PlayerMessageAction("Watch again", onWatchAgain, AppIcons.Replay, tag = "player_watch_again_button")
                )
            )
        }
        return
    }

    val layout = playerLayout()
    val isTv = layout == PlayerLayout.TV
    val firstFocus = rememberFocusOnShow()
    val nextButton: @Composable (Modifier) -> Unit = { nextModifier ->
        DcButton(
            "Next episode", onNextEpisode, icon = AppIcons.PlayArrow,
            modifier = nextModifier.focusRequester(firstFocus).testTag("player_next_episode_button")
        )
    }
    val otherButtons: @Composable (Modifier) -> Unit = { otherModifier ->
        DcButton("Watch again", onWatchAgain, otherModifier.testTag("player_watch_again_button"), DcButtonKind.Secondary, AppIcons.Replay)
        if (onOpenPage != null) {
            DcButton("Series page", onOpenPage, otherModifier.testTag("player_end_back_button"), DcButtonKind.Secondary, AppIcons.VideoLibrary)
        }
    }
    val text: @Composable (Modifier, overviewLines: Int) -> Unit = { textModifier, overviewLines ->
        Column(textModifier) {
            Text(
                listOfNotNull("Next up", next.code).joinToString(" · "),
                style = (if (isTv) DcTheme.type.rowTitle else DcTheme.type.body).copy(fontWeight = FontWeight.SemiBold), color = PlayerTextDim
            )
            Text(next.title, style = DcTheme.type.display, color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            nextInfo?.lengthLine?.let { Text(it, style = if (isTv) DcTheme.type.body else DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.padding(top = 2.dp)) }
            nextInfo?.overview?.let {
                Text(it, style = DcTheme.type.body, color = PlayerTextDim, maxLines = overviewLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
    val picture: @Composable (Modifier) -> Unit = { pictureModifier ->
        val shape = RoundedCornerShape(14.dp)
        TmdbImages.panelStill(nextInfo?.picturePath)?.let { url ->
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = pictureModifier.clip(shape).background(DcColors.Surface2).border(1.dp, Color.White.copy(alpha = .16f), shape)
            )
        }
    }

    Box(modifier.fillMaxSize().testTag("player_end_screen")) {
        when (layout) {
            PlayerLayout.PORTRAIT -> Column(
                Modifier.fillMaxSize().background(DcColors.Canvas).statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
            ) {
                PlayerBackButton(onBack)
                picture(Modifier.padding(top = 20.dp).fillMaxWidth().aspectRatio(16f / 9f))
                text(Modifier.padding(top = 22.dp), 6)
                Column(Modifier.padding(top = 26.dp), Arrangement.spacedBy(12.dp)) {
                    nextButton(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { otherButtons(Modifier.weight(1f)) }
                }
            }

            else -> {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f)).background(
                        Brush.horizontalGradient(0f to scrim(.96f), .45f to scrim(.86f), 1f to scrim(.5f))
                    )
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = if (isTv) 140.dp else 84.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isTv) 48.dp else 36.dp)
                ) {
                    text(Modifier.weight(1f), if (isTv) 4 else 3)
                    picture(Modifier.width(if (isTv) 368.dp else 320.dp).aspectRatio(16f / 9f))
                }
                if (!isTv) Box(Modifier.statusBarsPadding().padding(start = 36.dp)) { PlayerBackButton(onBack) }
                Row(
                    Modifier.align(Alignment.BottomStart).then(if (isTv) Modifier else Modifier.navigationBarsPadding())
                        .padding(start = 48.dp, bottom = if (isTv) 48.dp else 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 12.dp)
                ) {
                    nextButton(Modifier)
                    otherButtons(Modifier)
                }
            }
        }
    }
}
