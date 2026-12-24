package com.drivecinema.desktop.player

import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import com.drivecinema.app.core.browse.CardPreviews
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.desktop.ui.PlaybackRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * FEAT-022: plays [card]'s film for its card, from the copy [resolve] finds, for at most [CardPreviews.MAX_MILLIS] or until
 * cancelled. Nothing listens to the player's events, so no watch progress and no facts about the copy are saved. Without
 * VLC, or when the title can't just play, nothing happens.
 */
suspend fun playPreview(
    card: TitleCard,
    withSound: Boolean,
    resolve: suspend (itemId: String) -> ResolvedRequest,
    onPicture: (State<ImageBitmap?>) -> Unit
) {
    val request = CardPreviews.itemId(card)?.let { resolve(it) }?.request as? PlaybackRequest.Ready ?: return
    playClip(request.url, CardPreviews.startMs(card, request.startMs), withSound, CardPreviews.MAX_MILLIS, onPicture)
}

/**
 * Plays [millis] of [url] from [startMs], or until cancelled; saves nothing, like [playPreview]. Also for a file that isn't
 * in the library (FEAT-026). Ends at once when VLC can't play it.
 */
suspend fun playClip(url: String, startMs: Long, withSound: Boolean, millis: Long, onPicture: (State<ImageBitmap?>) -> Unit) {
    var player: VlcPlayer? = null
    try {
        // Starting libVLC takes a moment: not on the UI thread.
        withContext(Dispatchers.IO) {
            player = VlcPlayer(maxFrameSize = { FRAME_WIDTH to FRAME_HEIGHT }).also {
                it.open(url, startMs, *previewOptions(withSound))
            }
        }
        val frame = player!!.frame
        val error = player!!.error
        // VLC calls some files it can't read finished, not wrong.
        val hasEnded = player!!.hasEnded
        snapshotFlow { frame.value != null || error.value != null || hasEnded.value }.first { it }
        if (frame.value == null) return
        onPicture(frame)
        delay(millis)
    } finally {
        // Stopping libVLC can block for a moment, like in the player screen.
        player?.let { Thread({ it.close() }, "vlc-release").apply { isDaemon = true }.start() }
    }
}

/** Without sound the file's audio isn't even decoded. A small buffer: the picture should be there soon, for a short time. */
private fun previewOptions(withSound: Boolean): Array<String> =
    listOfNotNull(":network-caching=1500", ":no-spu", if (withSound) null else ":no-audio").toTypedArray()

/** Enough for a card on a screen scaled to 200 %. */
private const val FRAME_WIDTH = 960
private const val FRAME_HEIGHT = 540
