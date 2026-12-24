package com.drivecinema.desktop.player

import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.app.core.metadata.ContainerInfo
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.media.Media
import uk.co.caprica.vlcj.media.MediaEventAdapter
import uk.co.caprica.vlcj.media.MediaParsedStatus
import uk.co.caprica.vlcj.media.Meta
import uk.co.caprica.vlcj.media.ParseFlag
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.name

/** The title and length of a local file in a container that `ContainerHeaderReader` doesn't know, if VLC is installed (FEAT-026). */
object VlcMetadata {
    val EXTENSIONS = setOf("avi", "ts", "wmv")
    private const val TIMEOUT_MS = 5_000

    /** Blocking. VLC is told to ask nothing on the network. */
    fun read(path: Path): ContainerInfo? {
        if (!VlcAvailability.isAvailable) return null
        return try {
            val factory = MediaPlayerFactory("--quiet", "--no-metadata-network-access")
            try {
                val media = factory.media().newMedia(path.toUri().toString()) ?: return null
                try {
                    val parsed = CountDownLatch(1)
                    media.events().addMediaEventListener(object : MediaEventAdapter() {
                        override fun mediaParsedChanged(media: Media, newStatus: MediaParsedStatus) = parsed.countDown()
                    })
                    if (!media.parsing().parse(TIMEOUT_MS, ParseFlag.FETCH_LOCAL)) return null
                    if (!parsed.await(TIMEOUT_MS + 1_000L, TimeUnit.MILLISECONDS)) return null
                    info(path.name, media.info().duration()) { media.meta().get(it) }
                } finally {
                    media.release()
                }
            } finally {
                factory.release()
            }
        } catch (e: Throwable) {
            // Also a libVLC that can't be loaded.
            AppLog.w("VlcMetadata", "VLC couldn't read a file's header: ${e.message}")
            null
        }
    }

    internal fun info(fileName: String, durationMs: Long, meta: (Meta) -> String?): ContainerInfo {
        fun text(of: Meta) = meta(of)?.trim()?.ifEmpty { null }
        return ContainerInfo(
            // Without a title VLC gives the file's name.
            title = text(Meta.TITLE)?.takeIf { it != fileName },
            show = text(Meta.SHOW_NAME),
            season = text(Meta.SEASON)?.toIntOrNull(),
            episode = text(Meta.EPISODE)?.toIntOrNull(),
            durationSeconds = (durationMs / 1000).toInt().takeIf { it > 0 }
        )
    }
}
