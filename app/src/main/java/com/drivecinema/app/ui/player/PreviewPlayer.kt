package com.drivecinema.app.ui.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.app.core.player.PlaybackDataSourceFactory
import com.drivecinema.app.core.player.TokenProvider

/** The "Previews" choice (TV Settings), off by default until it is measured on the TV. Per device. */
class PreviewSetting(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("drivecinema_settings", Context.MODE_PRIVATE)

    fun mode(): PreviewMode = PreviewMode.of(prefs.getString(KEY_MODE, null))
        // Before FEAT-022: a switch, for episodes only.
        ?: if (prefs.getBoolean(KEY_EPISODES_ENABLED, false)) PreviewMode.MUTED else PreviewMode.OFF

    fun setMode(mode: PreviewMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
    }

    private companion object {
        const val KEY_MODE = "preview_mode"
        const val KEY_EPISODES_ENABLED = "episode_previews_enabled"
    }
}

/** What the TV's previews need: the setting, a player, and the copy it plays. */
class Previews(
    /** Asked before each preview, so a change counts from the next one. */
    val mode: () -> PreviewMode,
    val newPlayer: () -> Player,
    /** The copy and its resume point; null when it can't just play (nothing available, a slow connection to the PC). */
    val resolve: suspend (itemId: String) -> ResolvedPlayback.Playable?
)

/**
 * A player for [Previews]: the full player's sources without its subtitles or progress tracking (a preview never writes
 * `playback_progress`), and a small buffer, since at most 20 s are shown.
 */
fun newPreviewPlayer(context: Context, tokenProvider: TokenProvider): Player =
    ExoPlayer.Builder(context)
        .setRenderersFactory(PlayerRenderers.create(context))
        .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(PlaybackDataSourceFactory.create(context, tokenProvider)))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(5_000, 10_000, 500, 2_000).build())
        .build()

fun Player.startPreview(uri: Uri, startMs: Long, withSound: Boolean) {
    // Off rather than at volume 0: no audio decoder, and no other app's sound is interrupted.
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !withSound)
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        .build()
    setMediaItem(MediaItem.fromUri(uri), startMs)
    prepare()
    play()
}
