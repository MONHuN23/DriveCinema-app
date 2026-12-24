package com.drivecinema.app.ui.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerAudioRecoveryTest {

    private var parameters = TrackSelectionParameters.Builder().build()
    private val calls = mutableListOf<String>()

    /** Just the parts of [Player] the recovery uses. */
    private val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "getTrackSelectionParameters" -> parameters
            "setTrackSelectionParameters" -> { parameters = args[0] as TrackSelectionParameters; null }
            "prepare", "play" -> { calls += method.name; null }
            else -> error("Unexpected call: ${method.name}")
        }
    } as Player

    private val softwareAudio = mutableSetOf<String>()
    private val recovery = PlayerAudioRecovery(player, softwareAudio)

    private val audioOff get() = C.TRACK_TYPE_AUDIO in parameters.disabledTrackTypes

    private fun tracks(supported: Boolean, selected: Boolean): Tracks {
        val format = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).setChannelCount(6).build()
        val support = if (supported) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_TYPE
        return Tracks(listOf(Tracks.Group(TrackGroup("audio", format), false, intArrayOf(support), booleanArrayOf(selected))))
    }

    private fun decoderError(mimeType: String, code: Int = PlaybackException.ERROR_CODE_DECODER_INIT_FAILED) = androidx.media3.exoplayer.ExoPlaybackException.createForRenderer(
        RuntimeException("decoder"), "audio", 1, Format.Builder().setSampleMimeType(mimeType).build(),
        C.FORMAT_HANDLED, null, false, code
    )

    @Test
    fun noSupportedTrackTurnsAudioOffAndShowsTheBanner() {
        recovery.onTracksChanged(tracks(supported = false, selected = false))

        assertTrue(audioOff)
        assertTrue(recovery.bannerMessage!!.contains("AC-3"))
    }

    /** BUG-044: the phone's own Dolby decoder failed and the film went on without sound. */
    @Test
    fun ffmpegTakesOverWhenTheDeviceFailsAtAFormat() {
        for (code in listOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
        )) {
            softwareAudio.clear()
            calls.clear()

            recovery.onPlayerError(decoderError(MimeTypes.AUDIO_E_AC3, code))

            assertEquals(setOf(MimeTypes.AUDIO_E_AC3), softwareAudio)
            assertEquals(listOf("prepare", "play"), calls)
            assertFalse(audioOff)
            assertNull(recovery.bannerMessage)
        }
    }

    @Test
    fun audioIsTurnedOffWhenFfmpegFailsToo() {
        recovery.onPlayerError(decoderError(MimeTypes.AUDIO_AC3))
        recovery.onPlayerError(decoderError(MimeTypes.AUDIO_AC3))

        assertTrue(audioOff)
        assertNotNull(recovery.bannerMessage)
    }

    @Test
    fun aDecoderFailureStaysMutedWhenTheTracksChangeAfterIt() {
        recovery.onPlayerError(decoderError(MimeTypes.AUDIO_AAC))
        assertEquals(listOf("prepare", "play"), calls)

        recovery.onTracksChanged(tracks(supported = true, selected = false))

        assertTrue("The failing track must not be selected again", audioOff)
        assertNotNull(recovery.bannerMessage)
    }

    @Test
    fun turningAudioOnAgainClearsTheBanner() {
        recovery.onPlayerError(decoderError(MimeTypes.AUDIO_AAC))
        parameters = parameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).build()

        recovery.onTracksChanged(tracks(supported = true, selected = true))

        assertFalse(audioOff)
        assertNull(recovery.bannerMessage)
    }

    @Test
    fun aNewVideoStartsWithoutTheBanner() {
        recovery.onPlayerError(decoderError(MimeTypes.AUDIO_AAC))

        recovery.reset()

        assertNull(recovery.bannerMessage)
    }

    @Test
    fun aVideoDecoderFailureIsLeftAlone() {
        recovery.onPlayerError(decoderError(MimeTypes.VIDEO_H265))

        assertTrue(calls.isEmpty())
        assertFalse(audioOff)
    }
}
