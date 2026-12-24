package com.drivecinema.app.ui.tv

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.tv.home.TvPosterCardDefaults
import kotlin.math.roundToInt

/**
 * IMP-004: the TV's image requests, each with the size it is drawn at, so a card and its prefetch share one bitmap in
 * memory. Null without a path. The cards' posters are opaque and small, so they decode to RGB 565, half the memory;
 * the backdrop keeps full colour, since its dark gradients would show bands on a large screen.
 */
object TvArtwork {
    /** The w1280 backdrop's own size: no resampling, and the same for every screen that shows it. */
    const val BACKDROP_WIDTH_PX = 1280
    const val BACKDROP_HEIGHT_PX = 720

    fun poster(context: Context, density: Density, path: String?, width: Dp): ImageRequest? {
        val url = TmdbImages.poster(path) ?: return null
        return with(density) { sized(context, url, width.toPx().roundToInt(), TvPosterCardDefaults.posterHeight(width).toPx().roundToInt()) }
            .bitmapConfig(Bitmap.Config.RGB_565)
            .build()
    }

    fun backdrop(context: Context, path: String?): ImageRequest? = TmdbImages.backdrop(path)?.let { url ->
        sized(context, url, BACKDROP_WIDTH_PX, BACKDROP_HEIGHT_PX).build()
    }

    private fun sized(context: Context, url: String, widthPx: Int, heightPx: Int) = ImageRequest.Builder(context)
        .data(url)
        .size(widthPx, heightPx)
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
}

/**
 * The items to prefetch when the one at [index] of [count] gets the focus: the next [PREFETCH_AHEAD] in a row
 * ([columns] = 1), or the two rows below it in a grid.
 */
internal fun tvPrefetchRange(index: Int, count: Int, columns: Int = 1): IntRange {
    val first = if (columns == 1) index + 1 else (index / columns + 1) * columns
    val size = if (columns == 1) PREFETCH_AHEAD else 2 * columns
    return first until minOf(first + size, count)
}

private const val PREFETCH_AHEAD = 3

/** Loads artwork into Coil's caches before its card is on screen (IMP-004), each request once per screen. */
class TvArtworkPrefetcher(private val enqueue: (ImageRequest) -> Unit) {
    private val requested = mutableSetOf<Any>()

    fun prefetch(request: ImageRequest?) {
        if (request != null && requested.add(request.data)) enqueue(request)
    }
}

@Composable
fun rememberTvArtworkPrefetcher(): TvArtworkPrefetcher {
    val context = LocalContext.current
    return remember(context) { TvArtworkPrefetcher { context.imageLoader.enqueue(it) } }
}
