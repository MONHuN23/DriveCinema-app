package com.drivecinema.app.ui.tv

import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import com.drivecinema.app.core.browse.CardPreviews
import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.ui.player.Previews
import com.drivecinema.app.ui.player.startPreview
import com.drivecinema.app.ui.tv.home.TvOpenCardState
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A preview on screen: whose it is (an episode's ID, a card's key) and where it is. */
internal data class PlayingPreview(val key: String, val positionMs: Long, val durationMs: Long)

/** Where the preview with [key] draws its picture. */
internal data class PreviewSurface(val key: String, val isHdr: Boolean)

/**
 * The TV's previews (FEAT-008 an episode in the series page's panel, FEAT-022 a film in its card), one at a time. One
 * player for all screens: between previews it is only stopped, which doesn't block the main thread the way releasing it would.
 */
@Stable
internal class TvPreviewState(private val previews: Previews, private val scope: CoroutineScope) {
    var playing: PlayingPreview? by mutableStateOf(null)
        private set
    var surface: PreviewSurface? by mutableStateOf(null)
        private set
    var aspectRatio: Float by mutableFloatStateOf(16f / 9f)
        private set

    private var player: Player? = null
    private var key = ""
    /** Completed with true by the preview's first frame, with false by an error. */
    private var picture = CompletableDeferred<Boolean>()

    private val listener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            val video = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } ?: return
            surface = PreviewSurface(key, isHdr = ColorInfo.isTransferHdr(video.getTrackFormat(0).colorInfo))
        }

        override fun onRenderedFirstFrame() {
            picture.complete(true)
        }

        override fun onPlayerError(error: PlaybackException) {
            picture.complete(false)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.height > 0) aspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
        }
    }

    /**
     * Plays [itemId] for [key] once, for at most [CardPreviews.MAX_MILLIS]; cancelling stops it. [startMs] says where from,
     * given the resume point. Nothing plays while the setting is off.
     */
    suspend fun play(key: String, itemId: String, startMs: (resumeMs: Long) -> Long = { it }) {
        val mode = previews.mode()
        if (mode == PreviewMode.OFF) return
        try {
            val hasPicture = withTimeoutOrNull(PICTURE_TIMEOUT_MILLIS) {
                val copy = previews.resolve(itemId) ?: return@withTimeoutOrNull false
                picture = CompletableDeferred()
                this@TvPreviewState.key = key
                surface = null
                readyPlayer().startPreview(copy.source.uri, startMs(copy.resumePositionMs), withSound = mode == PreviewMode.SOUND)
                picture.await()
            }
            val player = player
            if (hasPicture != true || player == null) return
            withTimeoutOrNull(CardPreviews.MAX_MILLIS) {
                // Idle after an error, ended at the video's end.
                while (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING) {
                    playing = PlayingPreview(key, player.currentPosition, player.duration)
                    delay(POSITION_MILLIS)
                }
            }
        } finally {
            playing = null
            player?.stop()
            val stopped = surface
            // Taking the surface from a decoder that is still closing would hold up the main thread, so it goes a little later.
            if (stopped != null) scope.launch {
                delay(SURFACE_MILLIS)
                if (surface === stopped) surface = null
            }
        }
    }

    private fun readyPlayer(): Player = player ?: previews.newPlayer().also {
        it.addListener(listener)
        player = it
    }

    fun attach(view: View) {
        if (view is SurfaceView) player?.setVideoSurfaceView(view) else player?.setVideoTextureView(view as TextureView)
    }

    fun detach() {
        player?.clearVideoSurface()
    }

    fun release() {
        player?.release()
        player = null
    }

    companion object {
        const val REST_MILLIS = 900L
        const val PICTURE_TIMEOUT_MILLIS = 4_000L
        const val POSITION_MILLIS = 500L
        const val SURFACE_MILLIS = 500L
    }
}

/** The app's one [TvPreviewState]; null on the phone. */
internal val LocalTvPreview = staticCompositionLocalOf<TvPreviewState?> { null }

@Composable
internal fun rememberTvPreview(previews: Previews): TvPreviewState {
    val scope = rememberCoroutineScope()
    val state = remember(previews) { TvPreviewState(previews, scope) }
    DisposableEffect(state) { onDispose { state.release() } }
    return state
}

/** Runs [follow] while the screen is in front: a preview stops as soon as the full player opens, so the TV's video decoder is free for it. */
@Composable
internal fun WhileInFront(vararg keys: Any?, follow: suspend () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, *keys) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { follow() } }
}

/**
 * [picture], and while the card is the open one its film playing in its place, once the focus has rested (FEAT-022).
 * [video] is where in the card; [caption] goes with the video.
 */
@Composable
internal fun BoxScope.CardPreview(
    card: TitleCard,
    itemKey: String,
    isOpen: Boolean,
    video: Modifier,
    caption: @Composable BoxScope.() -> Unit = {},
    picture: @Composable BoxScope.() -> Unit
) {
    val state = LocalTvPreview.current
    val itemId = CardPreviews.itemId(card)
    if (state == null || itemId == null) return picture()
    if (isOpen) WhileInFront(state, itemId) {
        delay(TvPreviewState.REST_MILLIS - TvOpenCardState.REST_MILLIS)
        state.play(itemKey, itemId) { CardPreviews.startMs(card, it) }
    }
    val surface by remember(state, itemKey) { derivedStateOf { state.surface?.takeIf { it.key == itemKey } } }
    val isPlaying by remember(state, itemKey) { derivedStateOf { state.playing?.key == itemKey } }
    surface?.let { PreviewVideo(state, it, video) }
    // Over the video, and still there while that plays: it is back at once when the video ends.
    Box(Modifier.fillMaxSize().then(if (isPlaying) Modifier.alpha(0f) else Modifier), content = picture)
    if (isPlaying) caption()
}

/**
 * The preview's picture, filling its box like the still does (cropped, never stretched). The screen puts a SurfaceView's
 * frames on the picture by itself, so the app draws nothing while it plays. A TextureView is one more full redraw of the
 * window for every frame (60% late frames on the TV), but an HDR video in a SurfaceView would switch the whole TV to HDR.
 */
@Composable
internal fun PreviewVideo(state: TvPreviewState, surface: PreviewSurface, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { context -> (if (surface.isHdr) TextureView(context) else SurfaceView(context)).also(state::attach) },
        onRelease = { state.detach() },
        modifier = modifier.clipToBounds().layout { measurable, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val videoWidth = maxOf(width, (height * state.aspectRatio).roundToInt())
            val videoHeight = maxOf(height, (width / state.aspectRatio).roundToInt())
            val video = measurable.measure(Constraints.fixed(videoWidth, videoHeight))
            layout(width, height) { video.place((width - videoWidth) / 2, (height - videoHeight) / 2) }
        }
    )
}
