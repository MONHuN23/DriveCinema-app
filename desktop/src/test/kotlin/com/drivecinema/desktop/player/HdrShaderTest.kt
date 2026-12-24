package com.drivecinema.desktop.player

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.roundToInt

/** BUG-043: the tone-mapping shader, rendered on the CPU from known 10-bit HDR10 samples. */
class HdrShaderTest {

    private fun pq(nits: Double): Double {
        val y = (nits / 10_000).pow(0.1593017578125)
        return ((0.8359375 + 18.8515625 * y) / (1 + 18.6875 * y)).pow(78.84375)
    }

    /** One BT.2020 linear colour in nits → limited-range 10-bit Y, Cb, Cr codes (as a decoder outputs them). */
    private fun codes(r: Double, g: Double, b: Double): Triple<Int, Int, Int> {
        val (er, eg, eb) = Triple(pq(r), pq(g), pq(b))
        val y = 0.2627 * er + 0.6780 * eg + 0.0593 * eb
        val cb = (eb - y) / 1.8814
        val cr = (er - y) / 1.4746
        return Triple((64 + 876 * y).roundToInt(), (512 + 896 * cb).roundToInt(), (512 + 896 * cr).roundToInt())
    }

    private fun plane(size: Int, value: Int): Bitmap {
        val bytes = ByteArray(size * size * 2)
        for (i in 0 until size * size) {
            bytes[2 * i] = (value and 0xFF).toByte()
            bytes[2 * i + 1] = (value shr 8).toByte()
        }
        return Bitmap().apply { installPixels(ImageInfo(size, size, HdrShader.planeColorType!!, ColorAlphaType.PREMUL), bytes, size * 2) }
    }

    /** Renders a 2×2 frame of one colour; returns its sRGB (r, g, b) 0–255. */
    private fun render(codes: Triple<Int, Int, Int>, color: VideoColor = VideoColor(9, 16, 9, false)): Triple<Int, Int, Int> {
        val frame = HdrFrame(plane(2, codes.first), plane(1, codes.second), plane(1, codes.third), 2, 2, color)
        val surface = Surface.makeRaster(ImageInfo(2, 2, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
        val paint = Paint().apply { shader = HdrShader.make(frame, Matrix33.IDENTITY) }
        surface.canvas.drawRect(Rect.makeWH(2f, 2f), paint)
        val pixels = Bitmap().apply { allocPixels(ImageInfo(2, 2, ColorType.RGBA_8888, ColorAlphaType.PREMUL)) }
        surface.readPixels(pixels, 0, 0)
        val bytes = pixels.readPixels()!!
        return Triple(bytes[0].toInt() and 0xFF, bytes[1].toInt() and 0xFF, bytes[2].toInt() and 0xFF)
    }

    @Test
    fun theShaderCompilesAndA16BitPlaneTypeIsFound() {
        assertTrue(HdrShader.isAvailable)
        // Skiko 0.144: its R16G16_UNORM is Skia's A16_unorm (see planeColorType); a fixed Skiko would give A16_UNORM.
        assertTrue(HdrShader.planeColorType in setOf(ColorType.A16_UNORM, ColorType.R16G16_UNORM))
    }

    @Test
    fun blackStaysBlack() {
        assertEquals(Triple(0, 0, 0), render(Triple(64, 512, 512)))
    }

    @Test
    fun a100NitGreyIsAMidGreyNotWashedOut() {
        val (r, g, b) = render(codes(100.0, 100.0, 100.0))
        assertTrue("neutral: $r $g $b", maxOf(r, g, b) - minOf(r, g, b) <= 3)
        // ~100 nits against 203-nit SDR white: about half the light, so roughly 70 % in sRGB
        assertTrue("level: $r", r in 160..200)
    }

    @Test
    fun aPureRedStaysRedInsteadOfTurningOrange() {
        // BT.709 red (1, 0, 0) at 100 nits, as an HDR10 file stores it (BT.2020 primaries): the Netflix logo case.
        val (r, g, b) = render(codes(62.74, 6.91, 1.63))
        assertTrue("red: $r $g $b", r > 150 && g < 30 && b < 30)
    }

    @Test
    fun highlightsAboveSdrWhiteAreCompressedNotClipped() {
        val (at400) = render(codes(400.0, 400.0, 400.0))
        val (at1000) = render(codes(1000.0, 1000.0, 1000.0))
        assertTrue("400 nits $at400 < 1000 nits $at1000", at400 < at1000)
        assertTrue(at1000 >= 250)
    }

    @Test
    fun aFrameWhoseBitmapsWereClosedIsNotDrawn() {
        // "Watch again": VLC sets up new bitmaps while the screen still holds the last frame (this crashed the app).
        val planes = HdrPlanes(2, 2)
        val buffers = Array(3) { java.nio.ByteBuffer.allocate(8) }
        val frame = planes.frame(buffers, VideoColor(9, 16, 9, false))!!
        assertNotNull(HdrShader.make(frame, Matrix33.IDENTITY))
        planes.close()
        assertNull(HdrShader.make(frame, Matrix33.IDENTITY))
    }

    @Test
    fun theFilesPeakIsUsedWhenSensible() {
        assertEquals(4000f, HdrShader.peakNits(VideoColor(transfer = 16, peakNits = 4000)))
        assertEquals(HdrShader.DEFAULT_PEAK_NITS, HdrShader.peakNits(VideoColor(transfer = 16)))
        assertEquals(HdrShader.DEFAULT_PEAK_NITS, HdrShader.peakNits(VideoColor(transfer = 16, peakNits = 50)))
    }
}
