package com.drivecinema.app.ui.player

import android.content.Context
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerRenderersTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun renderersOf(factory: DefaultRenderersFactory): List<Renderer> =
        factory.createRenderers(
            Handler(Looper.getMainLooper()),
            object : VideoRendererEventListener {},
            object : AudioRendererEventListener {},
            { _ -> },
            { _ -> }
        ).toList()

    @Test
    fun ffmpegAudioRendererIsAddedAfterTheDeviceDecoder() {
        val renderers = renderersOf(PlayerRenderers.create(context))

        val mediaCodec = renderers.indexOfFirst { it is MediaCodecAudioRenderer }
        val ffmpeg = renderers.indexOfFirst { it is FfmpegAudioRenderer }
        assertTrue("MediaCodecAudioRenderer must be present", mediaCodec >= 0)
        assertTrue("FfmpegAudioRenderer must be present", ffmpeg >= 0)
        // The device decoder (and HDMI passthrough) must come first; FFmpeg is only the fallback.
        assertTrue("FFmpeg must come after the device decoder", mediaCodec < ffmpeg)
    }

    /** BUG-044: also a format added while the player runs, and nothing else. */
    @Test
    fun theDeviceDoesNotGetTheFormatsLeftToFfmpeg() {
        fun addAudioDecoder(mimeType: String) = ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder().setName("c2.test.$mimeType").setIsEncoder(false).setCapabilities(
                MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                    .setMediaFormat(MediaFormat.createAudioFormat(mimeType, 48000, 2)).setIsEncoder(false).build()
            ).build()
        )
        addAudioDecoder(MimeTypes.AUDIO_AC3)
        addAudioDecoder(MimeTypes.AUDIO_AAC)
        val software = mutableSetOf<String>()
        val device = renderersOf(PlayerRenderers.create(context, software)).single { it is MediaCodecAudioRenderer }
        fun support(mimeType: String) = RendererCapabilities.getFormatSupport(
            device.capabilities.supportsFormat(Format.Builder().setSampleMimeType(mimeType).setChannelCount(2).setSampleRate(48000).build())
        )
        assertEquals(C.FORMAT_HANDLED, support(MimeTypes.AUDIO_AC3))

        software += MimeTypes.AUDIO_AC3

        assertEquals(C.FORMAT_UNSUPPORTED_SUBTYPE, support(MimeTypes.AUDIO_AC3))
        assertEquals(C.FORMAT_HANDLED, support(MimeTypes.AUDIO_AAC))
    }

    @Test
    fun onlyHonorPhonesUseFfmpegFromTheStart() {
        assertTrue(PlayerRenderers.usesSoftwareAudio("HONOR", isTv = false))
        assertFalse(PlayerRenderers.usesSoftwareAudio("Google", isTv = false))
        assertFalse(PlayerRenderers.usesSoftwareAudio("HONOR", isTv = true))
        assertFalse(PlayerRenderers.usesSoftwareAudio(null, isTv = false))
    }

    @Test
    fun withoutExtensionModeThereIsNoFfmpegRenderer() {
        val renderers = renderersOf(
            DefaultRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        )

        assertEquals(0, renderers.count { it is FfmpegAudioRenderer })
    }

    // BUG-041: Media3 caches decoder lists across tests; start and end each test with an empty cache.
    @Before
    @After
    fun clearDecoderCache() = MediaCodecUtil.clearDecoderInfoCache()

    private fun addVideoDecoder(name: String, mimeType: String) {
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder()
                .setName(name)
                .setIsEncoder(false)
                .setCapabilities(
                    MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                        .setMediaFormat(MediaFormat.createVideoFormat(mimeType, 3840, 2160))
                        .setIsEncoder(false)
                        .setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatYUV420Flexible))
                        .build()
                )
                .build()
        )
    }

    /** BUG-041: the Xiaomi 15 restarted while `c2.qti.dv.decoder` played a `dvhe.08.03` file. */
    private val dolbyVisionProfile8: Format = Format.Builder()
        .setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION)
        .setCodecs("dvhe.08.03")
        .build()

    @Test
    fun withoutDolbyVisionDecodersAProfile8FilePlaysThroughTheHevcDecoder() {
        addVideoDecoder("c2.test.dv.decoder", MimeTypes.VIDEO_DOLBY_VISION)
        addVideoDecoder("c2.test.hevc.decoder", MimeTypes.VIDEO_H265)

        val usual = MediaCodecUtil.getDecoderInfosSoftMatch(MediaCodecSelector.DEFAULT, dolbyVisionProfile8, false, false)
        val phone = MediaCodecUtil.getDecoderInfosSoftMatch(
            PlayerRenderers.withoutDolbyVisionDecoders, dolbyVisionProfile8, false, false
        )

        // Media3's own choice puts the Dolby Vision decoder first (the one that crashed the phone's display)...
        assertEquals(listOf("c2.test.dv.decoder", "c2.test.hevc.decoder"), usual.map { it.name })
        // ...the phone's selector leaves only the HEVC base-layer decoder.
        assertEquals(listOf("c2.test.hevc.decoder"), phone.map { it.name })
    }

    @Test
    fun onlyXiaomiPhonesAndTabletsSkipDolbyVision() {
        assertTrue(PlayerRenderers.skipsDolbyVision("Xiaomi", isTv = false))
        // Other phones keep it: a profile 5 file plays through nothing else.
        assertFalse(PlayerRenderers.skipsDolbyVision("samsung", isTv = false))
        assertFalse(PlayerRenderers.skipsDolbyVision(null, isTv = false))
        assertFalse(PlayerRenderers.skipsDolbyVision("Xiaomi", isTv = true))
    }

    @Test
    fun withoutDolbyVisionDecodersKeepsEveryOtherDecoder() {
        addVideoDecoder("c2.test.dv.decoder", MimeTypes.VIDEO_DOLBY_VISION)
        addVideoDecoder("c2.test.hevc.decoder", MimeTypes.VIDEO_H265)
        addVideoDecoder("c2.test.avc.decoder", MimeTypes.VIDEO_H264)

        val selector = PlayerRenderers.withoutDolbyVisionDecoders

        assertTrue(selector.getDecoderInfos(MimeTypes.VIDEO_DOLBY_VISION, false, false).isEmpty())
        assertEquals(listOf("c2.test.hevc.decoder"), selector.getDecoderInfos(MimeTypes.VIDEO_H265, false, false).map { it.name })
        assertEquals(listOf("c2.test.avc.decoder"), selector.getDecoderInfos(MimeTypes.VIDEO_H264, false, false).map { it.name })
    }
}
