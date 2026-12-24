package com.drivecinema.app.ui.tv

import android.view.SurfaceView
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import java.lang.reflect.Proxy

/** A player that only records the [calls]: "start <ms>", "stop" and "release". */
class FakePreviewPlayer {
    val calls = mutableListOf<String>()
    /** Where the picture is drawn: "surface", "texture", or null. */
    var output: String? = null
        private set
    lateinit var listener: Player.Listener
        private set
    private var playbackState = Player.STATE_IDLE
    private var positionMs = 0L

    val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "addListener" -> { listener = args[0] as Player.Listener; null }
            "setMediaItem" -> { positionMs = args[1] as Long; calls += "start $positionMs"; null }
            "prepare" -> { playbackState = Player.STATE_BUFFERING; null }
            "stop" -> { playbackState = Player.STATE_IDLE; calls += "stop"; null }
            "release" -> { calls += "release"; null }
            "getPlaybackState" -> playbackState
            "getCurrentPosition" -> positionMs
            "getDuration" -> 1_380_000L
            "getTrackSelectionParameters" -> TrackSelectionParameters.DEFAULT
            "setVideoSurfaceView" -> { output = (args[0] as SurfaceView?)?.let { "surface" }; null }
            "setVideoTextureView" -> { output = (args[0] as TextureView?)?.let { "texture" }; null }
            "clearVideoSurface" -> { output = null; null }
            else -> null
        }
    } as Player

    /** The file's video track is known. */
    fun tracks(isHdr: Boolean = false) {
        val format = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265)
            .setColorInfo(ColorInfo.Builder().setColorTransfer(if (isHdr) C.COLOR_TRANSFER_ST2084 else C.COLOR_TRANSFER_SDR).build()).build()
        listener.onTracksChanged(Tracks(listOf(Tracks.Group(TrackGroup(format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true)))))
    }

    fun firstFrame() {
        playbackState = Player.STATE_READY
        listener.onRenderedFirstFrame()
    }
}
