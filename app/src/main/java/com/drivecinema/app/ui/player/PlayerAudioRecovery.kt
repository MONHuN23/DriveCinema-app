package com.drivecinema.app.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks

/**
 * The only listener that changes audio playback: it picks a supported track, hands a format the device fails at to
 * FFmpeg ([softwareAudio], shared with [PlayerRenderers.create]), and turns audio off when nothing can play it. [bannerMessage] is what the player view shows meanwhile. Main looper only, like [player].
 */
class PlayerAudioRecovery(private val player: Player, private val softwareAudio: MutableSet<String>) : Player.Listener {

    var bannerMessage by mutableStateOf<String?>(null)
        private set

    private var decoderFailed = false

    /** A new video starts over. */
    fun reset() {
        decoderFailed = false
        bannerMessage = null
    }

    fun dismissBanner() {
        bannerMessage = null
    }

    override fun onTracksChanged(tracks: Tracks) {
        // After a decoder failure every track still looks supported; selecting one would turn the failing audio back on.
        // A track picked in the audio menu enables audio again, and then the normal rules apply.
        if (decoderFailed && C.TRACK_TYPE_AUDIO in player.trackSelectionParameters.disabledTrackTypes) return
        decoderFailed = false

        when (val result = AudioTrackHelper.resolveAudioTracks(player, tracks)) {
            is AudioSelectionResult.SupportedTrackSelected -> {
                android.util.Log.i(TAG, "Supported audio track selected: ${result.track.label}")
                bannerMessage = null
            }
            is AudioSelectionResult.NoSupportedTrack -> {
                val codecName = result.allTracks.firstOrNull()?.codecDisplay ?: "AC-3"
                android.util.Log.w(TAG, "No supported audio track ($codecName); audio is off")
                bannerMessage = "It can't play $codecName. The video keeps playing."
            }
            is AudioSelectionResult.NoAudioTracks -> bannerMessage = null
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        if (VideoTrackHelper.classifyDecoderFailure(error) != DecoderFailure.AUDIO) return
        val mimeType = VideoTrackHelper.failedMimeType(error)
        if (mimeType in PlayerRenderers.FFMPEG_AUDIO && softwareAudio.add(mimeType!!)) {
            android.util.Log.w(TAG, "The device failed at $mimeType; FFmpeg takes over", error)
            player.prepare()
            player.play()
            return
        }
        android.util.Log.w(TAG, "Audio decoder failed; falling back to video-only playback", error)
        decoderFailed = true
        bannerMessage = "It can't play this audio track. The video keeps playing."
        AudioTrackHelper.disableAudio(player)
        player.prepare()
        player.play()
    }

    private companion object {
        const val TAG = "PlayerAudioRecovery"
    }
}
