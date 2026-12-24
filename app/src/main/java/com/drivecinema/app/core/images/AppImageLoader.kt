package com.drivecinema.app.core.images

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.drivecinema.app.core.logging.DebugPerf
import java.util.concurrent.atomic.AtomicBoolean

/**
 * IMP-004: the app's one Coil loader, the same in debug and release builds (a debug build also logs each request).
 * Release builds ran on Coil's defaults before: a smaller memory cache and a disk cache sized by the free space.
 */
object AppImageLoader {
    /** Share of the app's heap: a few screens of cards and the last backdrops. */
    const val MEMORY_CACHE_PERCENT = 0.25
    const val DISK_CACHE_BYTES = 150L * 1024 * 1024

    private val installed = AtomicBoolean(false)

    /**
     * Once per process: a second loader would drop the memory cache when the activity is recreated, and open the
     * same disk cache twice.
     */
    fun install(context: Context) {
        if (installed.compareAndSet(false, true)) Coil.setImageLoader(create(context.applicationContext))
    }

    internal fun create(context: Context): ImageLoader = ImageLoader.Builder(context)
        .okHttpClient { DebugPerf.httpClient("images") }
        .memoryCache { MemoryCache.Builder(context).maxSizePercent(MEMORY_CACHE_PERCENT).build() }
        .diskCache {
            DiskCache.Builder()
                // Coil's default folder, so images cached by earlier versions are still used.
                .directory(context.cacheDir.resolve("image_cache"))
                .maxSizeBytes(DISK_CACHE_BYTES)
                .build()
        }
        .apply { DebugPerf.imageEventListeners()?.let { eventListenerFactory(it) } }
        .build()
}
