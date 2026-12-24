package com.drivecinema.app.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.ui.PlayerView
import com.drivecinema.app.core.player.PlayerItemInfo
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.app.core.skipintro.IntroTimes
import com.drivecinema.app.core.skipintro.NextEpisodeWindow
import com.drivecinema.app.core.skipintro.SkipIntroWindow
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcFormFactor
import com.drivecinema.app.theme.LocalDcFormFactor
import com.drivecinema.app.ui.icons.AppIcons
import kotlinx.coroutines.delay

@Composable
fun MinimalPlayerView(
    player: Player,
    title: String,
    onBackPressed: () -> Unit,
    nextEpisodeTitle: String? = null,
    onNextEpisodeClick: () -> Unit = {},
    /** The Previous episode button shows when this is set. */
    previousEpisodeTitle: String? = null,
    onPreviousEpisodeClick: () -> Unit = {},
    /** Opens the film's or the series' page (from the Details menu and the end screen); null hides both ways. */
    onOpenPage: (() -> Unit)? = null,
    /** What Details and the end screen show about this title and the next one, once read. */
    info: PlayerItemInfo? = null,
    nextInfo: PlayerItemInfo? = null,
    onWatchAgain: () -> Unit = {},
    /** Until this copy is ready to play. */
    isLoading: Boolean = false,
    /** False while the loading screen, a message or the end screen stands in for the controls. */
    onControlsAvailableChange: (Boolean) -> Unit = {},
    controlsVisible: Boolean? = null,
    onControlsVisibilityChange: ((Boolean) -> Unit)? = null,
    lastInteractionTimeMs: Long = 0L,
    onUserInteraction: (() -> Unit)? = null,
    /** Task K.1: larger subtitle style on TV. */
    isTv: Boolean = false,
    /** Milestone O: the playing copy's intro, when known; the button shows inside it unless hidden with Back. */
    skipIntro: IntroTimes? = null,
    skipIntroDismissed: Boolean = false,
    onSkipIntro: () -> Unit = {},
    onHideSkipIntro: () -> Unit = {},
    /** FEAT-018: the copy's end credits, when known. "Next episode" shows from there, or near the end, while the controls are hidden. */
    outro: IntroTimes? = null,
    nextPromptDismissed: Boolean = false,
    onHideNextPrompt: () -> Unit = {},
    /** The open menu; `PlayerActivity` holds it, so the remote's Back can close it. */
    openMenu: MutableState<PlayerMenuKind?> = remember { mutableStateOf(null) },
    /** The "playing without audio" banner, from [PlayerAudioRecovery]; the view itself never changes the audio. */
    unsupportedAudioMessage: String? = null,
    onDismissAudioBanner: () -> Unit = {},
    modifier: Modifier = Modifier
) = CompositionLocalProvider(LocalDcFormFactor provides if (isTv) DcFormFactor.Tv else DcFormFactor.Phone) {
    val titles = info?.titles ?: PlayerTitle.of(title)
    var internalControlsVisible by remember { mutableStateOf(true) }
    val effectiveControlsVisible = controlsVisible ?: internalControlsVisible
    val updateControlsVisible: (Boolean) -> Unit = { newVisible ->
        if (onControlsVisibilityChange != null) {
            onControlsVisibilityChange(newVisible)
        } else {
            internalControlsVisible = newVisible
        }
    }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var isBuffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var isEnded by remember { mutableStateOf(player.playbackState == Player.STATE_ENDED) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var currentPositionMs by remember { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var bufferedPositionMs by remember { mutableLongStateOf(player.bufferedPosition.coerceAtLeast(0L)) }
    var durationMs by remember { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }
    var audioTracks by remember { mutableStateOf(AudioTrackHelper.extractAudioTracks(player.currentTracks)) }
    var subtitleTracks by remember { mutableStateOf(SubtitleTrackHelper.extractSubtitleTracks(player.currentTracks)) }
    var subtitlesOff by remember { mutableStateOf(SubtitleTrackHelper.isOff(player, subtitleTracks)) }
    val menu = openMenu.value
    // The menu whose button gets the focus back when it closes.
    var menuOpenedFrom by remember { mutableStateOf<PlayerMenuKind?>(null) }

    // Listen to player state changes
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                durationMs = player.duration.coerceAtLeast(0L)
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L)
                isEnded = (playbackState == Player.STATE_ENDED)
                isBuffering = (playbackState == Player.STATE_BUFFERING)
                if (isEnded) {
                    openMenu.value = null
                    updateControlsVisible(true)
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isBuffering = false
                openMenu.value = null
                val decoderFailure = VideoTrackHelper.classifyDecoderFailure(error)
                if (decoderFailure == DecoderFailure.VIDEO) {
                    errorMessage = VideoTrackHelper.videoDecoderErrorMessage(error)
                    return
                }
                if (decoderFailure == DecoderFailure.AUDIO) {
                    errorMessage = null // PlayerAudioRecovery carries on without audio
                    return
                }
                errorMessage = error.localizedMessage ?: "Playback error (${error.errorCodeName})"
            }

            override fun onTracksChanged(tracks: Tracks) {
                VideoTrackHelper.unsupportedVideoMessage(tracks)?.let {
                    // Only the sound would play, and count as watching.
                    errorMessage = it
                    player.pause()
                }
                audioTracks = AudioTrackHelper.extractAudioTracks(tracks)
                subtitleTracks = SubtitleTrackHelper.extractSubtitleTracks(tracks)
                subtitlesOff = SubtitleTrackHelper.isOff(player, subtitleTracks)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
        }
    }

    // Progress updater coroutine
    LaunchedEffect(player, isPlaying) {
        while (true) {
            currentPositionMs = player.currentPosition.coerceAtLeast(0L)
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            delay(500)
        }
    }

    // Auto-hide controls timer (4 seconds of inactivity while playing); it waits while a menu is open.
    LaunchedEffect(effectiveControlsVisible, isPlaying, isEnded, lastInteractionTimeMs, menu) {
        if (effectiveControlsVisible && isPlaying && !isEnded && menu == null) {
            delay(4000)
            updateControlsVisible(false)
        }
    }

    val controlsAvailable = !isLoading && !isEnded && errorMessage == null
    SideEffect { onControlsAvailableChange(controlsAvailable) }
    val overlayVisible = effectiveControlsVisible && controlsAvailable

    // Intercept Back button: if controls are visible, hide them first before exiting
    androidx.activity.compose.BackHandler(enabled = overlayVisible) {
        updateControlsVisible(false)
    }

    val skipIntroVisible = skipIntro != null && controlsAvailable && menu == null &&
        SkipIntroWindow.isVisible(skipIntro, currentPositionMs, skipIntroDismissed)

    // The controls have their own Next episode button, so this one never shows, or takes the focus, over them.
    val nextPromptVisible = !effectiveControlsVisible && controlsAvailable && menu == null && !nextEpisodeTitle.isNullOrEmpty() &&
        NextEpisodeWindow.isVisible(outro, currentPositionMs, durationMs, nextPromptDismissed)

    // With the controls hidden, Back hides the button over the picture first (the TV's Back key is handled in PlayerActivity).
    androidx.activity.compose.BackHandler(enabled = !effectiveControlsVisible && skipIntroVisible) {
        onHideSkipIntro()
    }
    androidx.activity.compose.BackHandler(enabled = nextPromptVisible) {
        onHideNextPrompt()
    }

    val playPauseFocusRequester = remember { FocusRequester() }
    val skipIntroFocusRequester = remember { FocusRequester() }
    val timelineFocusRequester = remember { FocusRequester() }
    val noticeFocusRequester = remember { FocusRequester() }
    val menuAnchors = rememberPlayerMenuAnchors()

    val closeMenu: () -> Unit = {
        onUserInteraction?.invoke()
        openMenu.value = null
    }

    // Back (the phone's gesture; the TV's key in PlayerActivity) closes an open menu first.
    androidx.activity.compose.BackHandler(enabled = menu != null, onBack = closeMenu)

    // TV: once a menu has closed, its button takes the focus again.
    LaunchedEffect(menu) {
        val from = menuOpenedFrom
        if (menu != null || from == null) return@LaunchedEffect
        menuOpenedFrom = null
        if (!isTv) return@LaunchedEffect
        repeat(5) {
            withFrameNanos { }
            if (runCatching { menuAnchors.getValue(from).focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }

    // TV: the controls start on Play; Skip intro keeps the focus while it shows, so OK still skips once they appear.
    if (isTv) {
        LaunchedEffect(overlayVisible) {
            if (!overlayVisible) return@LaunchedEffect
            repeat(5) {
                withFrameNanos { }
                val target = if (skipIntroVisible) skipIntroFocusRequester else playPauseFocusRequester
                if (runCatching { target.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            }
        }
    }

    val density = LocalDensity.current
    // Above the title on the TV and above the timeline on a phone; an upright phone's controls are below the picture.
    val subtitleBottom = if (!overlayVisible) 0.dp else when (playerLayout()) {
        PlayerLayout.TV -> 250.dp
        PlayerLayout.LANDSCAPE -> 116.dp
        PlayerLayout.PORTRAIT -> 0.dp
    }
    val subtitleInsets = with(density) { subtitleBottom.roundToPx() to menuInset(menu).roundToPx() }
    // Read again when the picture's size changes; a plain holder, so that nothing recomposes for it.
    val latestInsets = remember { arrayOf(subtitleInsets) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                updateControlsVisible(!effectiveControlsVisible)
                onUserInteraction?.invoke()
            }
    ) {
        // Video Surface (Disabled focus so it never steals remote keys from Compose)
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    this.player = player
                    this.useController = false
                    this.isFocusable = false
                    this.isFocusableInTouchMode = false
                    (this as? android.view.ViewGroup)?.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    subtitleView?.let { SubtitleTrackHelper.applyStyle(it, isTv) }
                    val place = Runnable { latestInsets[0].let { (bottom, end) -> SubtitleTrackHelper.place(this, bottom, end) } }
                    (subtitleView?.parent as? android.view.View)?.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                        if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) post(place)
                    }
                }
            },
            update = { view ->
                latestInsets[0] = subtitleInsets
                SubtitleTrackHelper.place(view, subtitleInsets.first, subtitleInsets.second)
            },
            modifier = Modifier.fillMaxSize()
        )

        // Overlay Controls
        AnimatedVisibility(
            visible = overlayVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            PlaybackOverlay(
                title = titles,
                isPlaying = isPlaying,
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                bufferedPositionMs = bufferedPositionMs,
                audioTracks = audioTracks,
                playPauseFocusRequester = playPauseFocusRequester,
                onPlayPauseClick = {
                    onUserInteraction?.invoke()
                    if (player.isPlaying) player.pause() else player.play()
                },
                onSeekRelative = { deltaMs ->
                    onUserInteraction?.invoke()
                    val newPos = (player.currentPosition + deltaMs).coerceIn(0L, durationMs)
                    player.seekTo(newPos)
                },
                onSeekTo = { targetMs ->
                    onUserInteraction?.invoke()
                    player.seekTo(targetMs.coerceIn(0L, durationMs))
                },
                onMenuClick = { kind ->
                    onUserInteraction?.invoke()
                    menuOpenedFrom = kind
                    openMenu.value = kind
                },
                subtitleTracks = subtitleTracks,
                hasNextEpisode = !nextEpisodeTitle.isNullOrEmpty(),
                onNextEpisodeClick = {
                    onUserInteraction?.invoke()
                    onNextEpisodeClick()
                },
                hasPreviousEpisode = !previousEpisodeTitle.isNullOrEmpty(),
                onPreviousEpisodeClick = {
                    onUserInteraction?.invoke()
                    onPreviousEpisodeClick()
                },
                hasDetails = onOpenPage != null,
                openMenu = menu,
                menuAnchors = menuAnchors,
                skipIntroVisible = skipIntroVisible,
                skipIntroFocusRequester = skipIntroFocusRequester,
                timelineFocusRequester = timelineFocusRequester,
                noticeFocusRequester = noticeFocusRequester.takeIf { unsupportedAudioMessage != null },
                onBackPressed = onBackPressed
            )
        }

        // Buffering in the middle of the film; before the first picture, what is starting.
        if (errorMessage == null) {
            if (isLoading) {
                PlayerLoading(titles)
            } else if (isBuffering) {
                CircularProgressIndicator(color = DcColors.Brand, modifier = Modifier.align(Alignment.Center).size(96.dp))
            }
        }

        if ((skipIntroVisible && !overlayVisible) || nextPromptVisible) {
            CornerShade(Modifier.align(Alignment.BottomEnd).size(420.dp, 220.dp), top = false)
        }
        SkipIntroButton(
            visible = skipIntroVisible,
            controlsVisible = overlayVisible,
            focusAfterHiding = playPauseFocusRequester,
            onClick = {
                onUserInteraction?.invoke()
                onSkipIntro()
                skipIntro?.let { currentPositionMs = SkipIntroWindow.seekTarget(it) }
            },
            focusRequester = skipIntroFocusRequester,
            takeFocusOnShow = isTv,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = if (playerLayout() == PlayerLayout.PORTRAIT) 12.dp else 48.dp, bottom = skipIntroBottom(overlayVisible))
                // TV focus order: Up to Details, Down to the timeline, while the controls show them.
                .focusProperties {
                    if (isTv && overlayVisible) {
                        up = if (onOpenPage != null) menuAnchors.getValue(PlayerMenuKind.DETAILS).focus else FocusRequester.Cancel
                        down = timelineFocusRequester
                    }
                }
        )

        NextEpisodePromptButton(
            visible = nextPromptVisible,
            controlsVisible = overlayVisible,
            focusAfterHiding = playPauseFocusRequester,
            onClick = {
                onUserInteraction?.invoke()
                onNextEpisodeClick()
            },
            takeFocusOnShow = isTv,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = if (playerLayout() == PlayerLayout.PORTRAIT) 12.dp else 48.dp, bottom = skipIntroBottom(false))
        )

        if (unsupportedAudioMessage != null && controlsAvailable) {
            // Under the phone's top bar while that shows; on the TV beside Details.
            val top = if (isTv) 28.dp else if (overlayVisible) 72.dp else 12.dp
            NoSoundNotice(
                message = unsupportedAudioMessage,
                onDismiss = {
                    onDismissAudioBanner()
                    if (isTv) runCatching { playPauseFocusRequester.requestFocus() }
                },
                closeFocusRequester = noticeFocusRequester,
                modifier = Modifier
                    .align(if (isTv) Alignment.TopStart else Alignment.TopCenter)
                    .then(if (isTv) Modifier else Modifier.statusBarsPadding())
                    .padding(start = if (isTv) 48.dp else 20.dp, end = 20.dp, top = top)
                    .focusProperties {
                        if (isTv && overlayVisible) {
                            down = timelineFocusRequester
                            if (onOpenPage != null) right = menuAnchors.getValue(PlayerMenuKind.DETAILS).focus
                        }
                    }
            )
        }

        if (isEnded && errorMessage == null) {
            PlayerEndScreen(
                title = titles,
                next = nextInfo?.titles ?: nextEpisodeTitle?.takeIf { it.isNotEmpty() }?.let(PlayerTitle::of),
                nextInfo = nextInfo,
                onNextEpisode = onNextEpisodeClick,
                onWatchAgain = onWatchAgain,
                onOpenPage = onOpenPage,
                onBack = onBackPressed
            )
        }

        errorMessage?.let { message ->
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .65f)), contentAlignment = Alignment.Center) {
                PlayerMessageCard(
                    icon = AppIcons.Warning,
                    iconColor = DcColors.Danger,
                    title = "This video can't play here",
                    text = message,
                    actions = listOfNotNull(
                        PlayerMessageAction("Back", onBackPressed, tag = "player_error_back_button"),
                        onOpenPage?.let { PlayerMessageAction("Details", it, AppIcons.Info) }
                    )
                )
            }
        }

        if (overlayVisible) when (menu) {
            PlayerMenuKind.SUBTITLES -> SubtitleMenu(
                tracks = subtitleTracks,
                isOff = subtitlesOff,
                onTrackSelected = { track ->
                    SubtitleTrackHelper.select(player, track)
                    subtitlesOff = false
                },
                onOff = {
                    SubtitleTrackHelper.turnOff(player)
                    subtitlesOff = true
                },
                onClose = closeMenu,
                anchor = menuAnchors.getValue(PlayerMenuKind.SUBTITLES)
            )
            PlayerMenuKind.AUDIO -> AudioMenu(
                tracks = audioTracks,
                onTrackSelected = { track ->
                    AudioTrackHelper.selectAudioTrack(player, track)
                    onDismissAudioBanner()
                },
                onClose = closeMenu,
                anchor = menuAnchors.getValue(PlayerMenuKind.AUDIO)
            )
            PlayerMenuKind.DETAILS -> DetailsMenu(
                title = titles,
                info = info,
                onOpenPage = { onOpenPage?.invoke() },
                onClose = closeMenu,
                anchor = menuAnchors.getValue(PlayerMenuKind.DETAILS)
            )
            null -> Unit
        }
    }
}
