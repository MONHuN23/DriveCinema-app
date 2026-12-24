package com.drivecinema.app.ui.player

import android.content.Context
import android.os.Build
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.drivecinema.app.core.device.TvDeviceDetector
import java.util.concurrent.ConcurrentHashMap

/**
 * Renderers for the player (Milestone G).
 *
 * Extension renderer mode ON adds the FFmpeg audio renderer (AC-3, E-AC-3, DTS, TrueHD) **after** the device's
 * own `MediaCodecAudioRenderer`. Media3 maps a track to the first renderer with the best support, so the
 * device's decoders and HDMI passthrough still win; FFmpeg only takes tracks nothing else can play.
 * Don't use `EXTENSION_RENDERER_MODE_PREFER`: it would force software decoding even where passthrough works.
 *
 * The device never gets the formats in [create]'s `softwareAudio` set, so FFmpeg plays them (BUG-044).
 *
 * On Xiaomi phones and tablets the device's Dolby Vision decoders are skipped ([withoutDolbyVisionDecoders]).
 */
object PlayerRenderers {

    /** The formats FFmpeg takes over when the device fails at them. */
    val FFMPEG_AUDIO: Set<String> = setOf(
        MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC,
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_TRUEHD
    )

    /** What FFmpeg plays from the start on this device; [PlayerAudioRecovery] adds to it. Read on the playback thread. */
    fun softwareAudio(context: Context): MutableSet<String> =
        ConcurrentHashMap.newKeySet<String>().apply {
            if (usesSoftwareAudio(Build.MANUFACTURER, TvDeviceDetector.isTv(context))) addAll(FFMPEG_AUDIO)
        }

    /** BUG-044: no sound on a Honor 400 Lite, cause not confirmed. A decoder that is silent without an error can't be noticed. */
    internal fun usesSoftwareAudio(manufacturer: String?, isTv: Boolean): Boolean =
        !isTv && manufacturer.equals("HONOR", ignoreCase = true)

    fun create(context: Context, softwareAudio: Set<String> = softwareAudio(context)): DefaultRenderersFactory =
        RenderersFactory(context, softwareAudio)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .apply { if (skipsDolbyVision(Build.MANUFACTURER, TvDeviceDetector.isTv(context))) setMediaCodecSelector(withoutDolbyVisionDecoders) }

    private class RenderersFactory(context: Context, private val softwareAudio: Set<String>) : DefaultRenderersFactory(context) {
        override fun buildAudioRenderers(
            context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean,
            audioSink: AudioSink, eventHandler: Handler, eventListener: AudioRendererEventListener, out: ArrayList<Renderer>
        ) {
            super.buildAudioRenderers(
                context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out
            )
            // Refused in the renderer, not in the selector: the renderer also offers passthrough, which needs no decoder.
            out[out.indexOfFirst { it is MediaCodecAudioRenderer }] = object : MediaCodecAudioRenderer(
                context, codecAdapterFactory, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, audioSink
            ) {
                override fun supportsFormat(mediaCodecSelector: MediaCodecSelector, format: Format): Int =
                    if (format.sampleMimeType in softwareAudio) {
                        RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
                    } else {
                        super.supportsFormat(mediaCodecSelector, format)
                    }
            }
        }
    }

    /** BUG-041: seen on a Xiaomi 15 only. Redmi and POCO phones report Xiaomi as their manufacturer too. */
    internal fun skipsDolbyVision(manufacturer: String?, isTv: Boolean): Boolean =
        !isTv && manufacturer.equals("Xiaomi", ignoreCase = true)

    /**
     * Never offers a `video/dolby-vision` decoder, so Media3 plays a Dolby Vision file with a compatible base layer
     * (profile 8 → HEVC, profile 9 → AVC) through the plain decoder as HDR10 / SDR. Profile 5 has no such layer and
     * then can't play, which is why only the phones that need this get it.
     *
     * BUG-041: on the Xiaomi 15 (HyperOS 3) a `dvhe.08.03` file in `c2.qti.dv.decoder` crashes the display composer in
     * its Dolby Vision metadata parser (`libdolbyclstc.so`), which restarts the whole phone.
     */
    internal val withoutDolbyVisionDecoders = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        if (mimeType == MimeTypes.VIDEO_DOLBY_VISION) {
            emptyList()
        } else {
            MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        }
    }
}
