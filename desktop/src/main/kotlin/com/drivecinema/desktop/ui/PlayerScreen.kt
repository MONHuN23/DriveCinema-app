package com.drivecinema.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.player.PlayerItemInfo
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.app.core.skipintro.EpisodeSegments
import com.drivecinema.app.core.skipintro.NextEpisodeWindow
import com.drivecinema.app.core.skipintro.SkipIntroWindow
import com.drivecinema.app.ui.player.PlaybackTimeUtils
import com.drivecinema.desktop.player.HdrFrame
import com.drivecinema.desktop.player.HdrShader
import com.drivecinema.desktop.player.PlayedTech
import com.drivecinema.desktop.player.PlayerEvent
import com.drivecinema.desktop.player.ProgressRecorder
import com.drivecinema.desktop.player.VlcPlayer
import kotlinx.coroutines.delay
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage

/** What the player screen needs: the stream URL and where to start, or why it can't play. */
sealed interface PlaybackRequest {
    data object Loading : PlaybackRequest
    data class Ready(val url: String, val startMs: Long) : PlaybackRequest
    data class Unavailable(val message: String) : PlaybackRequest
    /** libVLC isn't installed: offer to install it (audit F-17). */
    data object VlcMissing : PlaybackRequest
    /** BUG-042: Fedora's VLC can't decode HEVC, E-AC-3 or DTS: offer RPM Fusion's full codecs. */
    data object CodecsMissing : PlaybackRequest
    /** Task I.2: the connection to the PC is too slow for this film; the user chooses. */
    data class SlowConnection(val message: String, val hasFallback: Boolean) : PlaybackRequest
}

private const val CONTROLS_HIDE_DELAY_MS = 3_000L

private val HiddenCursor: PointerIcon by lazy {
    PointerIcon(
        Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "hidden")
    )
}

/** The episodes around the one that plays: their labels, null when there is none, and what the end screen says about the next. */
data class PlayerNeighbours(val previous: String? = null, val next: String? = null, val nextInfo: PlayerItemInfo? = null)

/**
 * Full-window player. [onProgress] is called every few seconds while playing and on pause/finish/close so the
 * caller can save watch progress; [onFinished] when the end is reached. [menu] is held by the caller, because the
 * window handles Esc before this screen does.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(
    title: String,
    request: PlaybackRequest,
    menu: PlayerMenu?,
    onMenu: (PlayerMenu?) -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onFinished: (durationMs: Long) -> Unit,
    onBack: () -> Unit,
    /** The names, description and copy of what plays, once read; [title] stands in until then. */
    info: PlayerItemInfo? = null,
    neighbours: PlayerNeighbours = PlayerNeighbours(),
    onPreviousEpisode: () -> Unit = {},
    onNextEpisode: () -> Unit = {},
    /** Opens the film's or series' page; null when there is none. */
    onOpenPage: (() -> Unit)? = null,
    onRetry: () -> Unit = {},
    /** Task I.2: answer to [PlaybackRequest.SlowConnection]: true = play from the PC anyway, false = the other copy. */
    onSlowChoice: (playFromPc: Boolean) -> Unit = {},
    /** Task L.3: codecs and resolution of the playing copy, once VLC knows them. */
    onTechInfo: (PlayedTech) -> Unit = {},
    /**
     * Milestone O, FEAT-018: finds the intro and credits for this copy once VLC knows its length; null when the setting is off (then
     * nothing is asked). Playback never waits for it.
     */
    findSegments: (suspend (lengthMs: Long) -> EpisodeSegments?)? = null
) {
    val names = info?.titles ?: PlayerTitle.of(title)
    val idle = PlayerControlsState(names, info, menu = menu)
    val idleActions = PlayerControlsActions(back = onBack, openMenu = onMenu, openPage = onOpenPage)
    when (request) {
        PlaybackRequest.Loading -> {
            PlayerStage(info, idle, idleActions) { PlayerLoading(names) }
            return
        }
        is PlaybackRequest.Unavailable -> {
            PlayerStage(info, idle, idleActions) { CannotPlayCard(request.message, onBack, onDetails = { onMenu(PlayerMenu.DETAILS) }) }
            return
        }
        PlaybackRequest.VlcMissing -> {
            PlayerStage(info, idle, idleActions) { VlcMissingCard(onRetry, onBack) }
            return
        }
        PlaybackRequest.CodecsMissing -> {
            PlayerStage(info, idle, idleActions) { CodecsMissingCard(onRetry, onBack) }
            return
        }
        is PlaybackRequest.SlowConnection -> {
            PlayerStage(info, idle, idleActions) { SlowConnectionCard(request, onSlowChoice, onBack) }
            return
        }
        is PlaybackRequest.Ready -> Unit
    }

    val player = remember { VlcPlayer(toneMapHdr = true) }
    val focus = remember { FocusRequester() }
    var lastActivity by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var draggingTo by remember { mutableStateOf<Float?>(null) }

    val isPlaying by player.isPlaying
    val position by player.positionMs
    val duration by player.durationMs
    val ended by player.hasEnded
    val error by player.error
    val buffering by player.isBuffering
    // Only whether there is a picture: reading the frame itself here would redo this whole screen for every frame.
    val hasPicture by remember { derivedStateOf { player.frame.value != null || player.hdrFrame.value != null } }

    DisposableEffect(player) {
        player.onEvent = { event ->
            when (event) {
                PlayerEvent.PAUSED -> onProgress(player.positionMs.longValue, player.durationMs.longValue)
                PlayerEvent.FINISHED -> onFinished(player.durationMs.longValue)
            }
        }
        player.onTechInfo = onTechInfo
        player.open(request.url, request.startMs)
        onDispose {
            if (!player.hasEnded.value) onProgress(player.positionMs.longValue, player.durationMs.longValue)
            // Stopping libVLC can block for a moment; never on the UI thread.
            Thread({ player.close() }, "vlc-release").apply { isDaemon = true }.start()
        }
    }

    // A resume point past the end of this copy starts over (same rule as Android).
    LaunchedEffect(duration > 0) {
        if (duration > 0 && request.startMs > 0 && PlaybackTimeUtils.shouldRestartFromBeginning(request.startMs, duration)) {
            player.seekTo(0)
        }
    }

    var segments by remember { mutableStateOf<EpisodeSegments?>(null) }
    LaunchedEffect(duration > 0) {
        if (duration > 0 && findSegments != null) segments = runCatching { findSegments(duration) }.getOrNull()
    }
    val intro = segments?.intro
    val skipIntroVisible = intro?.let { SkipIntroWindow.isVisible(it, position) } == true && !ended && error == null && menu == null
    val skipIntro = { intro?.let { player.seekTo(SkipIntroWindow.seekTarget(it)) } }
    val nextPromptVisible = neighbours.next != null && NextEpisodeWindow.isVisible(segments?.outro, position, duration) &&
        !ended && error == null && menu == null

    // Save progress regularly while playing.
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            delay(ProgressRecorder.SAVE_INTERVAL_MS)
            onProgress(player.positionMs.longValue, player.durationMs.longValue)
        }
    }

    // Clock for hiding the controls and the mouse pointer.
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            now = System.currentTimeMillis()
        }
    }

    // The menus belong to the controls, and there are none over the end screen.
    LaunchedEffect(ended) { if (ended) onMenu(null) }

    val controlsVisible = !isPlaying || error != null || draggingTo != null || menu != null ||
        now - lastActivity < CONTROLS_HIDE_DELAY_MS
    val poke = { lastActivity = System.currentTimeMillis(); now = lastActivity }
    // A button that had the focus is gone with the controls, and the shortcuts would go with it.
    LaunchedEffect(controlsVisible) { if (!controlsVisible) focus.requestFocus() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val state = PlayerControlsState(
        title = names,
        info = info,
        isPlaying = isPlaying,
        positionMs = draggingTo?.let { PlaybackTimeUtils.calculateSeekFromProgress(it, duration) } ?: position,
        durationMs = duration,
        volume = player.volume.intValue,
        isMuted = player.isMuted.value,
        subtitles = player.subtitleTracks.value,
        selectedSubtitle = player.selectedSubtitle.intValue,
        audioTracks = player.audioTracks.value,
        selectedAudio = player.selectedAudioTrack.intValue,
        previousEpisode = neighbours.previous,
        nextEpisode = neighbours.next,
        isFullscreen = isFullscreen,
        menu = menu
    )
    val actions = PlayerControlsActions(
        back = onBack,
        togglePause = player::togglePause,
        seekBy = player::seekBy,
        seekDrag = { draggingTo = it; poke() },
        seekEnd = {
            draggingTo?.let { player.seekTo(PlaybackTimeUtils.calculateSeekFromProgress(it, player.durationMs.longValue)) }
            draggingTo = null
        },
        previousEpisode = onPreviousEpisode,
        nextEpisode = onNextEpisode,
        setVolume = player::setVolume,
        toggleMute = player::toggleMute,
        selectSubtitle = player::selectSubtitle,
        selectAudio = player::selectAudioTrack,
        toggleFullscreen = onToggleFullscreen,
        openMenu = { poke(); onMenu(it) },
        openPage = onOpenPage
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onPointerEvent(PointerEventType.Move) { poke() }
            .pointerHoverIcon(if (controlsVisible || ended) PointerIcon.Default else HiddenCursor)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                poke()
                when (event.key) {
                    Key.Spacebar, Key.K -> { player.togglePause(); true }
                    Key.DirectionLeft, Key.J -> { player.seekBy(-SEEK_STEP_MS); true }
                    Key.DirectionRight, Key.L -> { player.seekBy(SEEK_STEP_MS); true }
                    Key.DirectionUp -> { player.setVolume(player.volume.intValue + 5); true }
                    Key.DirectionDown -> { player.setVolume(player.volume.intValue - 5); true }
                    Key.M -> { player.toggleMute(); true }
                    Key.F -> { onToggleFullscreen(); true }
                    Key.N -> if (neighbours.next != null) { onNextEpisode(); true } else false
                    Key.S -> if (skipIntroVisible) { skipIntro(); true } else false
                    else -> false
                }
            }
    ) {
        VideoFrame(player.frame, player.hdrFrame, names.title, onClick = { poke(); player.togglePause() })

        if (ended) {
            PlayerEndScreen(
                title = names,
                next = neighbours.next?.let { neighbours.nextInfo?.titles ?: PlayerTitle.of(it) },
                nextInfo = neighbours.nextInfo,
                onNextEpisode = onNextEpisode,
                onWatchAgain = { player.open(request.url, 0) },
                onOpenPage = onOpenPage,
                onBack = onBack
            )
            return@Box
        }
        error?.let { message ->
            PlayerStage(info, state, actions) { CannotPlayCard(message, onBack, onDetails = { onMenu(PlayerMenu.DETAILS) }) }
            return@Box
        }

        if (!hasPicture) {
            PlayerBackdrop(info)
            PlayerLoading(names)
        } else if (buffering) {
            CircularProgressIndicator(color = DesktopColors.Accent, modifier = Modifier.align(Alignment.Center).size(56.dp))
        }

        // Paused (not before the first frame): a big play button in the middle, like the TV.
        AnimatedVisibility(
            !isPlaying && !buffering && duration > 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            IconActionButton(
                DesktopIcons.PlayArrow,
                tooltipText("Play", "Space"),
                onClick = { poke(); player.togglePause() },
                size = 92.dp,
                iconSize = 54.dp,
                background = DesktopColors.Surface.copy(alpha = .8f),
                hoverBackground = DesktopColors.Accent
            )
        }

        AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            PlayerTopBar(state, actions)
        }
        AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            PlayerBottomBar(state, actions)
        }

        // Milestone O: shown during the intro whether the controls are showing or not (above them when they are).
        if (skipIntroVisible) {
            SkipIntroButton(
                onClick = { poke(); skipIntro() },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = if (controlsVisible) 128.dp else 40.dp)
            )
        }
        // FEAT-018: it stays while the controls show, because moving the mouse to it is what brings them up.
        if (nextPromptVisible) {
            NextEpisodePromptButton(
                next = neighbours.next.orEmpty(),
                onClick = onNextEpisode,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = if (controlsVisible) 128.dp else 40.dp)
            )
        }
    }
}

/** The picture; on its own, so a new frame redraws this and nothing else. */
@Composable
private fun VideoFrame(frame: State<ImageBitmap?>, hdrFrame: State<HdrFrame?>, title: String, onClick: () -> Unit) {
    val modifier = Modifier
        .fillMaxSize()
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    val hdr = hdrFrame.value
    if (hdr != null) {
        Canvas(modifier, contentDescription = title) { drawHdrFrame(hdr) }
        return
    }
    Image(bitmap = frame.value ?: return, contentDescription = title, contentScale = ContentScale.Fit, modifier = modifier)
}

/** BUG-043: an HDR frame, fitted like [ContentScale.Fit] and tone-mapped by [HdrShader]. */
internal fun DrawScope.drawHdrFrame(frame: HdrFrame) {
    val scale = minOf(size.width / frame.width, size.height / frame.height)
    val width = frame.width * scale
    val height = frame.height * scale
    val left = (size.width - width) / 2
    val top = (size.height - height) / 2
    val shader = HdrShader.make(frame, Matrix33.makeTranslate(left, top).makeConcat(Matrix33.makeScale(scale))) ?: return
    val paint = Paint().apply { this.shader = shader }
    try {
        drawIntoCanvas { it.skiaCanvas.drawRect(Rect.makeXYWH(left, top, width, height), paint) }
    } finally {
        paint.close()
        shader.close()
    }
}
