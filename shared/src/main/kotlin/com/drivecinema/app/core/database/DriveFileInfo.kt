package com.drivecinema.app.core.database

/**
 * Task L.3: size and, for videos Drive has processed, resolution and length, from the same listing request
 * (`size`, `videoMediaMetadata`); no extra Drive calls. Null = Drive didn't say.
 */
data class DriveFileInfo(
    val sizeBytes: Long? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val durationMs: Long? = null,
    val container: String? = null
)
