package com.drivecinema.desktop.player

import com.drivecinema.app.core.logging.AppLog
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader

/**
 * BUG-043: one HDR frame as VLC hands it over in `I0AL` (10-bit 4:2:0, little endian, values in the low bits of
 * 16-bit samples): the Y, U and V planes as 16-bit alpha bitmaps. [HdrShader] turns them into SDR on the GPU.
 */
class HdrFrame(
    val y: Bitmap,
    val u: Bitmap,
    val v: Bitmap,
    val width: Int,
    val height: Int,
    val color: VideoColor,
    /** Held while the bitmaps are read, filled or closed: VLC's thread does the last two, the UI thread draws. */
    val lock: Any = Any()
)

/** Two sets of plane bitmaps used in turn, like the RGB frames, so Compose rarely waits for one VLC is writing. */
internal class HdrPlanes(val width: Int, val height: Int) : AutoCloseable {
    val chromaWidth = width / 2
    val chromaHeight = height / 2
    private val planeType = requireNotNull(HdrShader.planeColorType) { "no 16-bit plane type" }
    private val lumaInfo = ImageInfo(width, height, planeType, ColorAlphaType.PREMUL)
    private val chromaInfo = ImageInfo(chromaWidth, chromaHeight, planeType, ColorAlphaType.PREMUL)
    private val sets = Array(2) { arrayOf(Bitmap(), Bitmap(), Bitmap()) }
    private val bytes = arrayOf(ByteArray(width * height * 2), ByteArray(chromaWidth * chromaHeight * 2), ByteArray(chromaWidth * chromaHeight * 2))
    private var next = 0

    /** VLC's buffer layout for this size: plane pitches in bytes and plane heights. */
    val pitches = intArrayOf(width * 2, chromaWidth * 2, chromaWidth * 2)
    val lines = intArrayOf(height, chromaHeight, chromaHeight)

    fun frame(planes: Array<out java.nio.ByteBuffer>, color: VideoColor): HdrFrame? = synchronized(this) {
        if (planes.size < 3) return null
        val set = sets[next]
        next = 1 - next
        for (i in 0 until 3) {
            val buffer = planes[i]
            buffer.rewind()
            buffer.get(bytes[i], 0, minOf(bytes[i].size, buffer.remaining()))
            set[i].installPixels(if (i == 0) lumaInfo else chromaInfo, bytes[i], pitches[i])
        }
        HdrFrame(set[0], set[1], set[2], width, height, color, lock = this)
    }

    override fun close() = synchronized(this) {
        sets.forEach { set -> set.forEach { runCatching { it.close() } } }
    }
}

/**
 * HDR10 / HLG → SDR in one pass per pixel, after libplacebo's defaults (which mpv uses):
 * BT.2020 limited-range YUV → R'G'B' → PQ or HLG to linear light (nits) → BT.2020 to BT.709 primaries, pulling
 * colours outside BT.709 towards grey of the same luminance → BT.2390 EETF on the brightest channel, from the
 * content's peak (MaxCLL / mastering, else 1000 nits) down to SDR white (203 nits, ITU-R BT.2408) → sRGB.
 * Doing the primaries before the tone curve keeps every channel at or under SDR white.
 */
object HdrShader {
    const val SDR_WHITE_NITS = 203f
    const val DEFAULT_PEAK_NITS = 1000f

    internal val SKSL = """
        uniform shader yPlane;
        uniform shader uPlane;
        uniform shader vPlane;
        uniform float transferMode; // 1 = PQ, 2 = HLG
        uniform float fullRange;    // 1 = full range
        uniform float sourcePeak;   // nits

        const float SDR_WHITE = ${SDR_WHITE_NITS};
        const float M1 = 0.1593017578125;
        const float M2 = 78.84375;
        const float C1 = 0.8359375;
        const float C2 = 18.8515625;
        const float C3 = 18.6875;

        float pqToNits(float e) {
            float p = pow(clamp(e, 0.0, 1.0), 1.0 / M2);
            return 10000.0 * pow(max(p - C1, 0.0) / (C2 - C3 * p), 1.0 / M1);
        }

        float nitsToPq(float nits) {
            float y = pow(clamp(nits / 10000.0, 0.0, 1.0), M1);
            return pow((C1 + C2 * y) / (1.0 + C3 * y), M2);
        }

        float hlgToScene(float e) {
            return e <= 0.5 ? e * e / 3.0 : (exp((e - 0.55991073) / 0.17883277) + 0.28466892) / 12.0;
        }

        // ITU-R BT.2390 EETF in the PQ domain: [0, sourcePeak] -> [0, SDR_WHITE], linear below the knee.
        float eetf(float nits) {
            float peakPq = nitsToPq(sourcePeak);
            float e1 = clamp(nitsToPq(nits) / peakPq, 0.0, 1.0);
            float maxLum = nitsToPq(SDR_WHITE) / peakPq;
            float ks = 1.5 * maxLum - 0.5;
            float e2 = e1;
            if (e1 > ks) {
                float t = (e1 - ks) / (1.0 - ks);
                float t2 = t * t;
                float t3 = t2 * t;
                e2 = (2.0 * t3 - 3.0 * t2 + 1.0) * ks + (t3 - 2.0 * t2 + t) * (1.0 - ks) + (-2.0 * t3 + 3.0 * t2) * maxLum;
            }
            return pqToNits(e2 * peakPq);
        }

        half4 main(float2 p) {
            float k = 65535.0 / 1023.0; // 10-bit values in 16-bit samples
            float y = yPlane.eval(p).a * k;
            float cb = uPlane.eval(p * 0.5).a * k - 512.0 / 1023.0;
            float cr = vPlane.eval(p * 0.5).a * k - 512.0 / 1023.0;
            if (fullRange < 0.5) {
                y = (y - 64.0 / 1023.0) * (1023.0 / 876.0);
                cb *= 1023.0 / 896.0;
                cr *= 1023.0 / 896.0;
            }
            // BT.2020 non-constant luminance (Kr 0.2627, Kb 0.0593)
            float3 e = clamp(float3(y + 1.4746 * cr, y - 0.16455 * cb - 0.57135 * cr, y + 1.8814 * cb), 0.0, 1.0);

            float3 nits;
            if (transferMode > 1.5) {
                // HLG on a 1000-nit display: scene light, then the system gamma 1.2 OOTF
                float3 s = float3(hlgToScene(e.r), hlgToScene(e.g), hlgToScene(e.b));
                float ys = dot(s, float3(0.2627, 0.6780, 0.0593));
                nits = 1000.0 * pow(max(ys, 0.000001), 0.2) * s;
            } else {
                nits = float3(pqToNits(e.r), pqToNits(e.g), pqToNits(e.b));
            }

            // BT.2020 -> BT.709 primaries, linear light
            float3 rgb = float3(
                dot(nits, float3(1.6605, -0.5876, -0.0728)),
                dot(nits, float3(-0.1246, 1.1329, -0.0083)),
                dot(nits, float3(-0.0182, -0.1006, 1.1187)));
            float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
            float lowest = min(min(rgb.r, rgb.g), rgb.b);
            if (lowest < 0.0) {
                rgb = luma > 0.0 ? luma + (rgb - luma) * (luma / (luma - lowest)) : float3(0.0);
            }

            float brightest = max(max(rgb.r, rgb.g), rgb.b);
            float3 sdr = brightest > 0.0 ? rgb * (eetf(brightest) / brightest) / SDR_WHITE : float3(0.0);
            sdr = clamp(sdr, 0.0, 1.0);
            float3 encoded = mix(sdr * 12.92, 1.055 * pow(sdr, float3(1.0 / 2.4)) - 0.055, step(float3(0.0031308), sdr));
            return half4(half3(encoded), 1.0);
        }
    """.trimIndent()

    private val effect: RuntimeEffect? by lazy {
        runCatching { RuntimeEffect.makeForShader(SKSL) }
            .onFailure { AppLog.w("HdrShader", "HDR shader unavailable, HDR plays as before: ${it.message}") }
            .getOrNull()
    }

    /** False when this Skia can't build the shader; HDR files then play the old way (no tone mapping). */
    val isAvailable: Boolean get() = effect != null && planeColorType != null

    /**
     * The Skiko colour type that really holds one 16-bit sample per pixel (Skia's `A16_unorm`). Skiko 0.144 maps its
     * enum to Skia's by position but lacks `kRGB_F16F16F16x`, so from `RGBA_F32` on each name means the next native
     * type: its `A16_UNORM` is Skia's `R16G16_float` and its `R16G16_UNORM` is Skia's `A16_unorm`. Checked once by
     * storing and drawing one known sample, so a corrected Skiko keeps working.
     */
    internal val planeColorType: ColorType? by lazy {
        listOf(ColorType.A16_UNORM, ColorType.R16G16_UNORM).firstOrNull(::holdsOne16BitAlpha)
            .also { if (it == null) AppLog.w("HdrShader", "no 16-bit plane type in this Skia; HDR plays as before") }
    }

    private fun holdsOne16BitAlpha(type: ColorType): Boolean = runCatching {
        val bitmap = Bitmap()
        // 0x8040 little endian; a type with more than 2 bytes per pixel refuses a 2-byte row
        if (!bitmap.installPixels(ImageInfo(1, 1, type, ColorAlphaType.PREMUL), byteArrayOf(0x40, 0x80.toByte()), 2)) return false
        val probe = RuntimeEffect.makeForShader("uniform shader s; half4 main(float2 p) { return half4(half3(s.eval(p).a), 1.0); }")
        val builder = RuntimeShaderBuilder(probe)
        builder.child("s", bitmap.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.DEFAULT, Matrix33.IDENTITY))
        val surface = org.jetbrains.skia.Surface.makeRaster(ImageInfo(1, 1, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
        surface.canvas.drawRect(org.jetbrains.skia.Rect.makeWH(1f, 1f), org.jetbrains.skia.Paint().apply { shader = builder.makeShader(Matrix33.IDENTITY) })
        val out = Bitmap().apply { allocPixels(ImageInfo(1, 1, ColorType.RGBA_8888, ColorAlphaType.PREMUL)) }
        surface.readPixels(out, 0, 0)
        (out.readPixels()!![0].toInt() and 0xFF) in 126..130 // 0x8040 / 65535 ≈ 128 / 255
    }.getOrDefault(false)

    /**
     * [toScreen] maps the frame's pixel coordinates to where it is drawn. Null when the frame's bitmaps are closed: the
     * screen still holds the last frame when VLC sets up new ones ("Watch again"). The shader has its own copy of the
     * pixels (Skia copies a mutable bitmap), so it stays valid after the lock.
     */
    fun make(frame: HdrFrame, toScreen: Matrix33): Shader? = synchronized(frame.lock) {
        val effect = effect ?: return null
        if (frame.y.isClosed || frame.u.isClosed || frame.v.isClosed) return null
        val planes = listOf("yPlane" to frame.y, "uPlane" to frame.u, "vPlane" to frame.v).map { (name, bitmap) ->
            name to bitmap.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, Matrix33.IDENTITY)
        }
        val builder = RuntimeShaderBuilder(effect)
        try {
            planes.forEach { (name, shader) -> builder.child(name, shader) }
            builder.uniform("transferMode", if (frame.color.hdr == HdrTransfer.HLG) 2f else 1f)
            builder.uniform("fullRange", if (frame.color.fullRange == true) 1f else 0f)
            builder.uniform("sourcePeak", peakNits(frame.color))
            return builder.makeShader(toScreen)
        } finally {
            // Skia keeps its own references; release ours now instead of waiting for the GC (one set per frame).
            builder.close()
            planes.forEach { it.second.close() }
        }
    }

    /** The content's peak when the file states a sensible one, else 1000 nits (the usual mastering peak). */
    internal fun peakNits(color: VideoColor): Float =
        color.peakNits?.toFloat()?.takeIf { it in 400f..10_000f } ?: DEFAULT_PEAK_NITS
}
