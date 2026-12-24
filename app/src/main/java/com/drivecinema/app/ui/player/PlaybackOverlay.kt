package com.drivecinema.app.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.player.PlayerTitle
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.icons.AppIcons

/** A control over the picture at rest. */
private val ControlIdle = Color(0xCC16181D)
/** The button whose menu is open. */
private val ControlOpenTv = Color(0xFF4A4F5C)
internal val PlayerTextDim = Color(0xFFD3D6DB)
/** The scrim's colour: the canvas. */
internal fun scrim(alpha: Float) = DcColors.Canvas.copy(alpha = alpha)

/** FEAT-009: the player has one arrangement for each of these. */
internal enum class PlayerLayout { TV, LANDSCAPE, PORTRAIT }

@Composable
@ReadOnlyComposable
internal fun playerLayout(): PlayerLayout {
    val screen = LocalConfiguration.current
    return when {
        DcTheme.formFactor.isTv -> PlayerLayout.TV
        screen.screenWidthDp >= screen.screenHeightDp -> PlayerLayout.LANDSCAPE
        else -> PlayerLayout.PORTRAIT
    }
}

/** Half the height of a 16:9 picture as wide as the screen: where the portrait player's text and buttons go. */
@Composable
@ReadOnlyComposable
internal fun portraitHalfPicture(): Dp = (LocalConfiguration.current.screenWidthDp * 9 / 32).dp

/** Skip intro's distance from the bottom: above the timeline while the controls show, near the edge without them. */
@Composable
@ReadOnlyComposable
internal fun skipIntroBottom(controlsVisible: Boolean): Dp = when (playerLayout()) {
    PlayerLayout.TV -> if (controlsVisible) 184.dp else 44.dp
    PlayerLayout.LANDSCAPE -> if (controlsVisible) 124.dp else 28.dp
    PlayerLayout.PORTRAIT -> (LocalConfiguration.current.screenHeightDp / 2).dp - portraitHalfPicture() + 10.dp
}

/**
 * FEAT-009: the controls over the video. TV: title and timeline at the bottom, all playback buttons in one row under
 * them, Subtitles and Audio on its right, Details at the top right. Phone: Play in the middle, the menus at the top
 * right, Previous and Next under the timeline; upright, the text and timeline sit below the picture.
 */
@Composable
fun PlaybackOverlay(
    title: PlayerTitle,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long = 0L,
    audioTracks: List<AudioTrackInfo>,
    playPauseFocusRequester: FocusRequester? = null,
    onPlayPauseClick: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onMenuClick: (PlayerMenuKind) -> Unit,
    /** Task K.1: subtitle tracks inside the file; the button shows only when there are any. */
    subtitleTracks: List<SubtitleTrackInfo> = emptyList(),
    hasNextEpisode: Boolean = false,
    onNextEpisodeClick: () -> Unit = {},
    hasPreviousEpisode: Boolean = false,
    onPreviousEpisodeClick: () -> Unit = {},
    /** Details shows only when the catalog item is known. */
    hasDetails: Boolean = false,
    openMenu: PlayerMenuKind? = null,
    menuAnchors: Map<PlayerMenuKind, PlayerMenuAnchor> = rememberPlayerMenuAnchors(),
    /** The Skip intro button lives outside the overlay; the TV focus order steps to it between Details and the timeline. */
    skipIntroVisible: Boolean = false,
    skipIntroFocusRequester: FocusRequester? = null,
    timelineFocusRequester: FocusRequester? = null,
    /** The "no sound" note's Close button, left of Details, while it shows (TV). */
    noticeFocusRequester: FocusRequester? = null,
    onBackPressed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ownPlayFocus = remember { FocusRequester() }
    val playFocus = playPauseFocusRequester ?: ownPlayFocus
    val ownTimelineFocus = remember { FocusRequester() }
    val timelineFocus = timelineFocusRequester ?: ownTimelineFocus
    val hasSubtitles = subtitleTracks.isNotEmpty()
    val hasAudioMenu = AudioTrackHelper.shouldShowSelector(audioTracks)
    // A button that disappears while focused hands the focus on (the F-32 lesson).
    val previousHandOver = rememberFocusHandOver(hasPreviousEpisode, playFocus)
    val nextHandOver = rememberFocusHandOver(hasNextEpisode, playFocus)
    val subtitlesHandOver = rememberFocusHandOver(hasSubtitles, playFocus)
    val audioHandOver = rememberFocusHandOver(hasAudioMenu, playFocus)

    val layout = playerLayout()
    val isTv = layout == PlayerLayout.TV
    val detailsFocus = menuAnchors.getValue(PlayerMenuKind.DETAILS).focus
    // TV: Up and Down step through Details, Skip intro, the timeline and the buttons. A target is used only while it is
    // on screen, or focus would reach nothing (F-32).
    val skipIntroFocus = skipIntroFocusRequester.takeIf { skipIntroVisible }
    val buttonFocus = Modifier.focusProperties {
        up = timelineFocus
        down = FocusRequester.Cancel
    }
    val detailsFocusOrder = Modifier.focusProperties {
        if (isTv) {
            down = skipIntroFocus ?: timelineFocus
            left = noticeFocusRequester ?: FocusRequester.Cancel
        }
    }

    val menuButtons: @Composable (MenuButtonLook, kinds: Set<PlayerMenuKind>) -> Unit = { look, kinds ->
        val open = { kind: PlayerMenuKind -> { onMenuClick(kind) } }
        if (hasSubtitles && PlayerMenuKind.SUBTITLES in kinds) {
            MenuButton(
                AppIcons.Subtitles, "Subtitles", look, openMenu == PlayerMenuKind.SUBTITLES,
                menuAnchors.getValue(PlayerMenuKind.SUBTITLES), open(PlayerMenuKind.SUBTITLES),
                (if (isTv) buttonFocus else Modifier).then(subtitlesHandOver).testTag("player_subtitle_button")
            )
        }
        if (hasAudioMenu && PlayerMenuKind.AUDIO in kinds) {
            MenuButton(
                AppIcons.Audiotrack, "Audio", look, openMenu == PlayerMenuKind.AUDIO,
                menuAnchors.getValue(PlayerMenuKind.AUDIO), open(PlayerMenuKind.AUDIO),
                (if (isTv) buttonFocus else Modifier).then(audioHandOver).testTag("player_audio_button")
            )
        }
        if (hasDetails && PlayerMenuKind.DETAILS in kinds) {
            MenuButton(
                AppIcons.Info, "Details", look, openMenu == PlayerMenuKind.DETAILS,
                menuAnchors.getValue(PlayerMenuKind.DETAILS), open(PlayerMenuKind.DETAILS),
                detailsFocusOrder.testTag("player_details_button")
            )
        }
    }
    val playbackButtons: @Composable (side: Dp, sideIcon: Dp, play: Dp, playIcon: Dp, names: Boolean) -> Unit = { side, sideIcon, play, playIcon, names ->
        PlayerControl(
            onClick = { onSeekRelative(-10000L) },
            name = if (names) "Back 10 seconds" else null,
            modifier = (if (isTv) buttonFocus else Modifier).size(side).testTag("player_rewind_button")
        ) { SeekIcon(forward = false, size = sideIcon) }
        PlayerControl(
            onClick = onPlayPauseClick,
            primary = true,
            focusRequester = playFocus,
            modifier = (if (isTv) buttonFocus else Modifier).size(play).testTag("player_play_pause_button")
        ) {
            Icon(
                if (isPlaying) AppIcons.Pause else AppIcons.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = Color.White,
                modifier = Modifier.size(playIcon)
            )
        }
        PlayerControl(
            onClick = { onSeekRelative(10000L) },
            name = if (names) "Forward 10 seconds" else null,
            modifier = (if (isTv) buttonFocus else Modifier).size(side).testTag("player_forward_button")
        ) { SeekIcon(forward = true, size = sideIcon) }
    }
    val timeline: @Composable (TextStyle, Dp, Modifier) -> Unit = { style, touchHeight, rowModifier ->
        Row(
            modifier = rowModifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                PlaybackTimeUtils.formatTime(currentPositionMs),
                style = style,
                color = DcColors.Text1,
                modifier = Modifier.widthIn(min = if (isTv) 46.dp else 0.dp).testTag("player_time_current")
            )
            CinemaTimelineScrubber(
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                bufferedPositionMs = bufferedPositionMs,
                onSeekTo = onSeekTo,
                onSeekRelative = onSeekRelative,
                modifier = Modifier
                    .weight(1f)
                    .height(touchHeight)
                    .focusRequester(timelineFocus)
                    .focusProperties {
                        if (isTv) {
                            up = skipIntroFocus ?: if (hasDetails) detailsFocus else FocusRequester.Cancel
                            down = playFocus
                        }
                    }
                    .testTag("player_timeline_scrubber")
            )
            Text(
                "${PlaybackTimeUtils.formatTime(durationMs - currentPositionMs)} left",
                style = style,
                color = PlayerTextDim,
                modifier = Modifier.testTag("player_time_left")
            )
        }
    }
    // Phone: Previous and Next as plain text buttons under the timeline, their labels in line with its ends.
    val episodeButtons: @Composable () -> Unit = {
        if (hasPreviousEpisode || hasNextEpisode) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                if (hasPreviousEpisode) {
                    PlayerPill(
                        AppIcons.SkipPrevious, "Previous", onPreviousEpisodeClick, DcTheme.type.label, idle = Color.Transparent,
                        modifier = previousHandOver.offset(x = (-17).dp).testTag("player_previous_episode_button")
                    )
                } else {
                    Spacer(Modifier)
                }
                if (hasNextEpisode) {
                    PlayerPill(
                        AppIcons.SkipNext, "Next episode", onNextEpisodeClick, DcTheme.type.label, idle = Color.Transparent,
                        modifier = nextHandOver.offset(x = 21.dp).testTag("player_next_episode_button")
                    )
                }
            }
        }
    }
    val backArrow: @Composable () -> Unit = { PlayerBackButton(onBackPressed) }

    Box(modifier = modifier.fillMaxSize().testTag("playback_overlay_container")) {
        when (layout) {
            PlayerLayout.TV -> {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(330.dp).background(
                        Brush.verticalGradient(0f to scrim(0f), .38f to scrim(.55f), .72f to scrim(.88f), 1f to scrim(.96f))
                    )
                )
                if (hasDetails) CornerShade(Modifier.align(Alignment.TopEnd).size(460.dp, 200.dp), top = true)
                TitleLines(
                    title, eyebrow = DcTheme.type.body.copy(lineHeight = 22.sp, fontWeight = FontWeight.Medium), titleStyle = DcTheme.type.headline,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 48.dp, end = 300.dp, bottom = 172.dp)
                )
                timeline(
                    DcTheme.type.body.copy(fontWeight = FontWeight.Medium), 36.dp,
                    Modifier.align(Alignment.BottomCenter).padding(start = 48.dp, end = 48.dp, bottom = 120.dp)
                )
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 40.dp).height(60.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasPreviousEpisode) {
                        PlayerControl(
                            onClick = onPreviousEpisodeClick,
                            name = "Previous episode",
                            modifier = buttonFocus.then(previousHandOver).size(48.dp).testTag("player_previous_episode_button")
                        ) { Icon(AppIcons.SkipPrevious, "Previous episode", tint = Color.White, modifier = Modifier.size(28.dp)) }
                    }
                    playbackButtons(48.dp, 28.dp, 60.dp, 34.dp, true)
                    if (hasNextEpisode) {
                        PlayerControl(
                            onClick = onNextEpisodeClick,
                            name = "Next episode",
                            modifier = buttonFocus.then(nextHandOver).size(48.dp).testTag("player_next_episode_button")
                        ) { Icon(AppIcons.SkipNext, "Next episode", tint = Color.White, modifier = Modifier.size(28.dp)) }
                    }
                    Spacer(Modifier.weight(1f))
                    menuButtons(MenuButtonLook.TV, setOf(PlayerMenuKind.SUBTITLES, PlayerMenuKind.AUDIO))
                }
                Box(Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 48.dp)) {
                    menuButtons(MenuButtonLook.TV, setOf(PlayerMenuKind.DETAILS))
                }
            }

            PlayerLayout.LANDSCAPE -> {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0f to scrim(.8f), .36f to scrim(.12f), .52f to scrim(.12f), 1f to scrim(.92f))
                    )
                )
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 36.dp, end = 36.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    backArrow()
                    TitleLines(title, eyebrow = DcTheme.type.caption, titleStyle = DcTheme.type.title.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                    menuButtons(MenuButtonLook.PILL, PlayerMenuKind.entries.toSet())
                }
                Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) {
                    playbackButtons(60.dp, 32.dp, 78.dp, 44.dp, false)
                }
                Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 46.dp, end = 46.dp, bottom = 10.dp)) {
                    timeline(TimeStyle, 40.dp, Modifier)
                    episodeButtons()
                }
            }

            PlayerLayout.PORTRAIT -> {
                val halfPicture = portraitHalfPicture()
                Box(Modifier.align(Alignment.Center).fillMaxWidth().height(halfPicture * 2).background(scrim(.28f)))
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = 12.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    backArrow()
                    Spacer(Modifier.weight(1f))
                    menuButtons(MenuButtonLook.ICON_OVER_LABEL, PlayerMenuKind.entries.toSet())
                }
                Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(30.dp), Alignment.CenterVertically) {
                    playbackButtons(52.dp, 32.dp, 72.dp, 44.dp, false)
                }
                Column(
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = (LocalConfiguration.current.screenHeightDp / 2).dp + halfPicture + 20.dp, start = 20.dp, end = 20.dp)
                ) {
                    TitleLines(title, eyebrow = DcTheme.type.body, titleStyle = DcTheme.type.headline, modifier = Modifier)
                    timeline(TimeStyle, 40.dp, Modifier.padding(top = 10.dp))
                    episodeButtons()
                }
            }
        }
    }
}

private val TimeStyle = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)

/** "Series · S1 E2" over the title. */
@Composable
private fun TitleLines(title: PlayerTitle, eyebrow: TextStyle, titleStyle: TextStyle, modifier: Modifier) {
    Column(modifier) {
        title.eyebrow?.let {
            Text(it, style = eyebrow, color = PlayerTextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("player_eyebrow"))
        }
        Text(title.title, style = titleStyle, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("player_title"))
    }
}

/** A soft dark corner behind a button that sits on the bare picture. */
@Composable
internal fun BoxScope.CornerShade(modifier: Modifier, top: Boolean) {
    Canvas(modifier) {
        val corner = Offset(size.width, if (top) 0f else size.height)
        drawRect(Brush.radialGradient(listOf(scrim(.62f), scrim(0f)), center = corner, radius = size.height))
    }
}

@Composable
internal fun PlayerBackButton(onClick: () -> Unit) {
    PlayerControl(onClick = onClick, idle = Color.Transparent, modifier = Modifier.size(48.dp).testTag("player_back_button")) {
        Icon(AppIcons.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

/**
 * Hands the focus to [target] when the control this goes on is no longer [shown] but had it. Compose reports the
 * control as unfocused while removing it, before the effect runs, so that last report is ignored.
 */
@Composable
private fun rememberFocusHandOver(shown: Boolean, target: FocusRequester): Modifier {
    val stillShown by rememberUpdatedState(shown)
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        if (!shown && focused) {
            focused = false
            kotlinx.coroutines.yield()
            runCatching { target.requestFocus() }
        }
    }
    return Modifier.onFocusChanged { if (stillShown) focused = it.isFocused }
}

/**
 * Milestone O: "Skip intro" at the bottom right, shown during the intro. On the TV it takes the remote's focus when it
 * appears ([takeFocusOnShow]), so OK skips straight away, as on Netflix. When it disappears while focused, focus moves
 * to [focusAfterHiding] (play/pause) if the controls are showing, so OK never reaches nothing (the F-32 lesson).
 */
@Composable
fun SkipIntroButton(
    visible: Boolean,
    controlsVisible: Boolean,
    focusAfterHiding: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    takeFocusOnShow: Boolean = false
) = PictureButton("Skip intro", "player_skip_intro_button", visible, controlsVisible, focusAfterHiding, onClick, modifier, focusRequester, takeFocusOnShow)

/** FEAT-018: "Next episode" in the same place and with the same focus rules, over the credits while the controls are hidden. */
@Composable
fun NextEpisodePromptButton(
    visible: Boolean,
    controlsVisible: Boolean,
    focusAfterHiding: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    takeFocusOnShow: Boolean = false
) = PictureButton(
    "Next episode", "player_next_episode_prompt", visible, controlsVisible, focusAfterHiding, onClick, modifier,
    remember { FocusRequester() }, takeFocusOnShow
)

@Composable
private fun PictureButton(
    text: String,
    testTag: String,
    visible: Boolean,
    controlsVisible: Boolean,
    focusAfterHiding: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier,
    focusRequester: FocusRequester,
    takeFocusOnShow: Boolean
) {
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible && takeFocusOnShow) {
            kotlinx.coroutines.yield()
            try {
                focusRequester.requestFocus()
            } catch (_: IllegalStateException) {}
        } else if (!visible && focused) {
            focused = false
            if (controlsVisible) {
                kotlinx.coroutines.yield()
                try {
                    focusAfterHiding.requestFocus()
                } catch (_: IllegalStateException) {}
            }
        }
    }
    if (!visible) return
    PlayerPill(
        icon = AppIcons.SkipNext,
        text = text,
        onClick = onClick,
        style = if (DcTheme.formFactor.isTv) DcTheme.type.rowTitle.copy(fontWeight = FontWeight.SemiBold) else DcTheme.type.label,
        focusRequester = focusRequester,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .testTag(testTag)
    )
}

/** The timeline; thicker with a white-ringed thumb and the time above it while focused (TV) or dragged. Left/right seek 10 s. */
@Composable
fun CinemaTimelineScrubber(
    currentPositionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long,
    onSeekTo: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val currentProgress = PlaybackTimeUtils.calculateProgress(currentPositionMs, durationMs)
    val bufferedProgress = PlaybackTimeUtils.calculateProgress(bufferedPositionMs, durationMs)
    val displayProgress = if (isDragging) dragFraction else currentProgress

    val active = isFocused || isDragging
    val trackHeight by animateDpAsState(if (active) 8.dp else if (DcTheme.formFactor.isTv) 5.dp else 4.dp, label = "trackHeight")
    val thumbSize = if (active) 20.dp else 14.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .focusable(interactionSource = interactionSource)
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.DirectionLeft -> {
                            onSeekRelative(-10000L)
                            true
                        }
                        Key.DirectionRight -> {
                            onSeekRelative(10000L)
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    val fraction = if (size.width > 0) (offset.x / size.width).coerceIn(0f, 1f) else 0f
                    val targetMs = PlaybackTimeUtils.calculateSeekFromProgress(fraction, durationMs)
                    onSeekTo(targetMs)
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = if (size.width > 0) (offset.x / size.width).coerceIn(0f, 1f) else 0f
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = if (size.width > 0) (change.position.x / size.width).coerceIn(0f, 1f) else 0f
                    },
                    onDragEnd = {
                        isDragging = false
                        val targetMs = PlaybackTimeUtils.calculateSeekFromProgress(dragFraction, durationMs)
                        onSeekTo(targetMs)
                    },
                    onDragCancel = {
                        isDragging = false
                    }
                )
            }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = displayProgress,
                    range = 0f..1f
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val totalWidthPx = constraints.maxWidth.toFloat()

        // Inactive, buffered and played parts of the track.
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
        ) {
            val width = size.width
            val height = size.height
            val cornerRadius = CornerRadius(height / 2f, height / 2f)
            drawRoundRect(color = Color.White.copy(alpha = .30f), size = Size(width, height), cornerRadius = cornerRadius)
            if (bufferedProgress > 0f) {
                val bufferedWidth = (bufferedProgress * width).coerceIn(0f, width)
                drawRoundRect(color = Color.White.copy(alpha = .34f), size = Size(bufferedWidth, height), cornerRadius = cornerRadius)
            }
            val activeWidth = (displayProgress * width).coerceIn(0f, width)
            drawRoundRect(color = DcColors.Brand, size = Size(activeWidth, height), cornerRadius = cornerRadius)
        }

        val thumbCentre = with(LocalDensity.current) { (displayProgress.coerceIn(0f, 1f) * totalWidthPx).toDp() }
        Box(
            modifier = Modifier
                .offset(x = thumbCentre - thumbSize / 2)
                .size(thumbSize)
                .clip(CircleShape)
                .background(DcColors.Brand)
                .border(width = if (active) 3.dp else 0.dp, color = if (active) Color.White else Color.Transparent, shape = CircleShape)
        )
        if (active) {
            Text(
                PlaybackTimeUtils.formatTime(if (isDragging) PlaybackTimeUtils.calculateSeekFromProgress(dragFraction, durationMs) else currentPositionMs),
                style = if (DcTheme.formFactor.isTv) DcTheme.type.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold) else DcTheme.type.label,
                color = DcColors.Ink,
                modifier = Modifier
                    .size(0.dp)
                    .offset(x = thumbCentre, y = (-32).dp)
                    .wrapContentSize(unbounded = true)
                    .background(DcColors.Text1, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clearAndSetSemantics { }
            )
        }
    }
}

internal enum class MenuButtonLook { TV, PILL, ICON_OVER_LABEL }

/** Subtitles, Audio or Details: opens its menu, which points at it ([anchor]). */
@Composable
private fun MenuButton(
    icon: ImageVector,
    text: String,
    look: MenuButtonLook,
    isOpen: Boolean,
    anchor: PlayerMenuAnchor,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val anchored = modifier.then(anchor.positionModifier())
    val idle = when {
        isOpen -> if (look == MenuButtonLook.TV) ControlOpenTv else DcColors.Text1
        look == MenuButtonLook.ICON_OVER_LABEL -> Color.Transparent
        else -> ControlIdle
    }
    val content = if (isOpen && look != MenuButtonLook.TV) DcColors.Ink else Color.White
    if (look == MenuButtonLook.ICON_OVER_LABEL) {
        PlayerControl(onClick, anchored.size(64.dp, 56.dp), idle = idle, content = content, cornerRadius = DcTokens.Radius.CARD.dp, focusRequester = anchor.focus) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
                Text(text, style = DcTheme.type.caption.copy(fontWeight = FontWeight.Medium), color = content, maxLines = 1)
            }
        }
    } else {
        PlayerPill(icon, text, onClick, DcTheme.type.label, idle = idle, content = content, focusRequester = anchor.focus, modifier = anchored)
    }
}

/**
 * One player control over the picture: [idle] at rest; focused by the remote it turns slate with a white edge, or
 * brighter red when [primary]. OK clicks it on key down (checked on the TV in E.5). [name] shows under it while focused.
 */
@Composable
internal fun PlayerControl(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    idle: Color = ControlIdle,
    content: Color = Color.White,
    primary: Boolean = false,
    cornerRadius: Dp = DcTokens.Radius.PILL.dp,
    focusRequester: FocusRequester? = null,
    name: String? = null,
    body: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = if (primary) DcControlColors(DcColors.Brand, Color.White, DcColors.Brand, Color.White) else DcControlColors(idle, content, idle, content)
    Box(
        modifier = modifier
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(colors, cornerRadius, focusedScale = 1.05f, style = if (primary) DcFocusStyle.BrandPrimary else DcFocusStyle.ElevatedControl)
            )
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        body()
        if (name != null) FocusedName(name, interactionSource)
    }
}

/** The focused button's name under it (TV); the button's own icon already says it to screen readers. */
@Composable
private fun BoxScope.FocusedName(name: String, interactionSource: MutableInteractionSource) {
    val focused by interactionSource.collectIsFocusedAsState()
    if (!focused) return
    Text(
        name,
        style = DcTheme.type.caption.copy(fontWeight = FontWeight.Medium),
        color = DcColors.Text1,
        maxLines = 1,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .size(0.dp)
            .offset(y = 20.dp)
            .wrapContentSize(unbounded = true)
            .clearAndSetSemantics { }
    )
}

/** Rounded control with an icon and a short label. */
@Composable
internal fun PlayerPill(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    style: TextStyle,
    modifier: Modifier = Modifier,
    idle: Color = ControlIdle,
    content: Color = Color.White,
    focusRequester: FocusRequester? = null
) {
    PlayerControl(onClick = onClick, idle = idle, content = content, focusRequester = focusRequester, modifier = modifier.height(48.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 17.dp, end = 21.dp)
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(if (DcTheme.formFactor.isTv) 24.dp else 22.dp))
            Text(text, style = style, color = content, maxLines = 1)
        }
    }
}

/** The Material replay arrow (mirrored for forward) with "10" inside. */
@Composable
private fun SeekIcon(forward: Boolean, size: Dp) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Icon(
            AppIcons.Replay,
            contentDescription = if (forward) "Forward 10 seconds" else "Back 10 seconds",
            tint = Color.White,
            modifier = Modifier
                .size(size)
                .graphicsLayer { if (forward) scaleX = -1f }
        )
        // The arrow's circle is centred a little below the middle of the 24×24 icon (y = 13).
        Text(
            text = "10",
            color = Color.White,
            fontSize = (size.value * 0.28f).sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.offset(y = size / 24)
        )
    }
}
