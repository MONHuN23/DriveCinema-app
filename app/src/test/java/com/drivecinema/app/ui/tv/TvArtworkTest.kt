package com.drivecinema.app.ui.tv

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import coil.size.Size
import com.drivecinema.app.core.images.AppImageLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** IMP-004: the TV's image requests carry the size they are drawn at, and the next cards load ahead of the focus. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(coil.annotation.ExperimentalCoilApi::class)
class TvArtworkTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val tv = Density(2f) // a 1080p TV

    private fun ImageRequest.pixels(): Size = runBlocking { sizeResolver.size() }

    @Test
    fun aPosterIsDecodedAtItsCardSize() {
        val request = TvArtwork.poster(context, tv, "/ted.jpg", 120.dp)!!
        assertEquals("https://image.tmdb.org/t/p/w500/ted.jpg", request.data)
        assertEquals(Size(240, 360), request.pixels())
        assertEquals(Precision.INEXACT, request.precision)
        assertEquals(Scale.FILL, request.scale)
        assertEquals(Bitmap.Config.RGB_565, request.bitmapConfig)
    }

    @Test
    fun theBackdropKeepsItsOwnSizeAndFullColour() {
        val request = TvArtwork.backdrop(context, "/ted.jpg")!!
        assertEquals("https://image.tmdb.org/t/p/w1280/ted.jpg", request.data)
        assertEquals(Size(1280, 720), request.pixels())
        assertTrue(request.bitmapConfig != Bitmap.Config.RGB_565)
    }

    @Test
    fun withoutAPathThereIsNoRequest() {
        assertNull(TvArtwork.poster(context, tv, null, 120.dp))
        assertNull(TvArtwork.poster(context, tv, " ", 120.dp))
        assertNull(TvArtwork.backdrop(context, null))
    }

    @Test
    fun aRowPrefetchesTheNextThreeCards() {
        assertEquals(1..3, tvPrefetchRange(index = 0, count = 10))
        assertEquals(listOf(9), tvPrefetchRange(index = 8, count = 10).toList())
        assertTrue(tvPrefetchRange(index = 9, count = 10).isEmpty())
    }

    @Test
    fun aGridPrefetchesTheNextTwoRows() {
        assertEquals(6..17, tvPrefetchRange(index = 4, count = 40, columns = 6))
        assertEquals(12..13, tvPrefetchRange(index = 6, count = 14, columns = 6))
        assertTrue(tvPrefetchRange(index = 13, count = 14, columns = 6).isEmpty())
    }

    @Test
    fun anImageIsPrefetchedOnce() {
        val enqueued = mutableListOf<Any>()
        val prefetcher = TvArtworkPrefetcher { enqueued += it.data }
        repeat(2) { prefetcher.prefetch(TvArtwork.poster(context, tv, "/a.jpg", 120.dp)) }
        prefetcher.prefetch(TvArtwork.poster(context, tv, "/b.jpg", 120.dp))
        prefetcher.prefetch(null)
        assertEquals(listOf<Any>("https://image.tmdb.org/t/p/w500/a.jpg", "https://image.tmdb.org/t/p/w500/b.jpg"), enqueued)
    }

    @Test
    fun theLoadersCachesAreBounded() {
        val loader = AppImageLoader.create(context)
        assertEquals(AppImageLoader.DISK_CACHE_BYTES, loader.diskCache!!.maxSize)
        assertTrue(loader.memoryCache!!.maxSize > 0)
        loader.shutdown()
    }
}
