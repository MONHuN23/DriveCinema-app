package com.drivecinema.desktop.player

import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URI

/**
 * BUG-043: colour signalling of a video track, with ITU-T H.273 code points (the same numbers in HEVC VUI, MKV
 * `Colour` and MP4 `colr`). Null means "not stated". [peakNits] is the content's light level when the file says.
 */
data class VideoColor(
    val primaries: Int? = null,
    val transfer: Int? = null,
    val matrix: Int? = null,
    val fullRange: Boolean? = null,
    val peakNits: Int? = null
) {
    /** PQ (HDR10, Dolby Vision profile 8.1) or HLG; anything else is drawn as before (SDR). */
    val hdr: HdrTransfer?
        get() = when (transfer) {
            TRANSFER_PQ -> HdrTransfer.PQ
            TRANSFER_HLG -> HdrTransfer.HLG
            else -> null
        }

    /** Fields this one leaves unstated (null, or H.273 "unspecified" = 2) come from [other]. */
    fun orElse(other: VideoColor?): VideoColor {
        if (other == null) return this
        fun pick(mine: Int?, theirs: Int?) = mine?.takeIf { it != UNSPECIFIED } ?: theirs
        return VideoColor(
            primaries = pick(primaries, other.primaries),
            transfer = pick(transfer, other.transfer),
            matrix = pick(matrix, other.matrix),
            fullRange = fullRange ?: other.fullRange,
            peakNits = peakNits ?: other.peakNits
        )
    }

    companion object {
        const val UNSPECIFIED = 2
        const val TRANSFER_PQ = 16
        const val TRANSFER_HLG = 18
    }
}

enum class HdrTransfer { PQ, HLG }

/**
 * Reads the colour signalling of the first video track from the start of an MKV or MP4 file, through [read]
 * (offset, length) → bytes (fewer at the end of the file; null on an error). VLC 3 doesn't report it, so the app
 * looks itself before VLC asks for a frame format. The container's own fields win; HEVC's VUI fills the gaps.
 */
object VideoColorProbe {
    private const val MKV_FIRST_READ = 256 * 1024
    private const val MKV_MAX_READ = 2 * 1024 * 1024
    private const val MP4_MAX_MOOV = 4 * 1024 * 1024
    private const val MP4_MAX_TOP_LEVEL_BOXES = 64

    fun probe(read: (offset: Long, length: Int) -> ByteArray?): VideoColor? = runCatching {
        val head = read(0, MKV_FIRST_READ) ?: return null
        when {
            head.size >= 4 && u32(head, 0) == 0x1A45DFA3L -> mkv(head) ?: read(0, MKV_MAX_READ)?.let(::mkv)
            head.size >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> mp4(head, read)
            else -> null
        }
    }.getOrNull()

    // ---- Matroska ----

    private const val MKV_SEGMENT = 0x18538067L
    private const val MKV_TRACKS = 0x1654AE6BL
    private const val MKV_CLUSTER = 0x1F43B675L
    private const val MKV_TRACK_ENTRY = 0xAEL
    private const val MKV_TRACK_TYPE = 0x83L
    private const val MKV_CODEC_ID = 0x86L
    private const val MKV_CODEC_PRIVATE = 0x63A2L
    private const val MKV_VIDEO = 0xE0L
    private const val MKV_COLOUR = 0x55B0L
    private const val MKV_MATRIX = 0x55B1L
    private const val MKV_RANGE = 0x55B9L
    private const val MKV_TRANSFER = 0x55BAL
    private const val MKV_PRIMARIES = 0x55BBL
    private const val MKV_MAX_CLL = 0x55BCL
    private const val MKV_MASTERING = 0x55D0L
    private const val MKV_LUMINANCE_MAX = 0x55D9L

    private class Element(val id: Long, val start: Int, val end: Int, val unknownSize: Boolean)

    /** null when the Tracks element isn't (completely) in [data]. */
    private fun mkv(data: ByteArray): VideoColor? {
        var pos = 0
        while (pos < data.size) {
            val element = element(data, pos, data.size) ?: return null
            if (element.id == MKV_SEGMENT) return mkvSegment(data, element.start, element.end)
            pos = element.end
        }
        return null
    }

    private fun mkvSegment(data: ByteArray, start: Int, end: Int): VideoColor? {
        var pos = start
        while (pos < end) {
            val element = element(data, pos, end) ?: return null
            when (element.id) {
                MKV_CLUSTER -> return null // Tracks always come before the first cluster
                MKV_TRACKS -> return if (element.end > data.size || element.unknownSize) null else mkvTracks(data, element)
            }
            pos = element.end
        }
        return null
    }

    private fun mkvTracks(data: ByteArray, tracks: Element): VideoColor? {
        for (entry in children(data, tracks)) {
            if (entry.id != MKV_TRACK_ENTRY) continue
            var isVideo = false
            var codecId = ""
            var codecPrivate: ByteArray? = null
            var container = VideoColor()
            for (field in children(data, entry)) when (field.id) {
                MKV_TRACK_TYPE -> isVideo = uint(data, field) == 1L
                MKV_CODEC_ID -> codecId = String(data, field.start, field.end - field.start, Charsets.ISO_8859_1)
                MKV_CODEC_PRIVATE -> codecPrivate = data.copyOfRange(field.start, field.end)
                MKV_VIDEO -> children(data, field).firstOrNull { it.id == MKV_COLOUR }?.let { container = mkvColour(data, it) }
            }
            if (!isVideo) continue
            val vui = codecPrivate?.takeIf { codecId == "V_MPEGH/ISO/HEVC" }?.let(HevcVui::fromHvcC)
            return container.orElse(vui)
        }
        return VideoColor() // no video track: nothing to tone-map
    }

    private fun mkvColour(data: ByteArray, colour: Element): VideoColor {
        var color = VideoColor()
        var luminanceMax: Int? = null
        for (field in children(data, colour)) when (field.id) {
            MKV_MATRIX -> color = color.copy(matrix = uint(data, field).toInt())
            MKV_TRANSFER -> color = color.copy(transfer = uint(data, field).toInt())
            MKV_PRIMARIES -> color = color.copy(primaries = uint(data, field).toInt())
            MKV_RANGE -> uint(data, field).toInt().takeIf { it == 1 || it == 2 }?.let { color = color.copy(fullRange = it == 2) }
            MKV_MAX_CLL -> uint(data, field).toInt().takeIf { it > 0 }?.let { color = color.copy(peakNits = it) }
            MKV_MASTERING -> luminanceMax = children(data, field).firstOrNull { it.id == MKV_LUMINANCE_MAX }
                ?.let { float(data, it) }?.toInt()?.takeIf { it > 0 }
        }
        return if (color.peakNits == null && luminanceMax != null) color.copy(peakNits = luminanceMax) else color
    }

    private fun children(data: ByteArray, parent: Element): List<Element> {
        val list = mutableListOf<Element>()
        var pos = parent.start
        val end = minOf(parent.end, data.size)
        while (pos < end) {
            val child = element(data, pos, end) ?: break
            list += child
            pos = child.end
        }
        return list
    }

    /** One EBML element header at [pos]: ID (marker kept) and size (marker removed; all ones = unknown size). */
    private fun element(data: ByteArray, pos: Int, limit: Int): Element? {
        if (pos >= limit || pos >= data.size) return null
        val (id, idLength) = vint(data, pos, keepMarker = true) ?: return null
        val (size, sizeLength) = vint(data, pos + idLength, keepMarker = false) ?: return null
        val start = pos + idLength + sizeLength
        val unknown = size == (1L shl (7 * sizeLength)) - 1
        val end = if (unknown) limit else (start + size).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return Element(id, start, end, unknown)
    }

    private fun vint(data: ByteArray, pos: Int, keepMarker: Boolean): Pair<Long, Int>? {
        if (pos >= data.size) return null
        val first = data[pos].toInt() and 0xFF
        if (first == 0) return null
        val length = Integer.numberOfLeadingZeros(first) - 23
        if (pos + length > data.size) return null
        var value = (if (keepMarker) first else first and (0xFF ushr length)).toLong()
        for (i in 1 until length) value = (value shl 8) or (data[pos + i].toLong() and 0xFF)
        return value to length
    }

    private fun uint(data: ByteArray, e: Element): Long {
        var value = 0L
        for (i in e.start until minOf(e.end, data.size)) value = (value shl 8) or (data[i].toLong() and 0xFF)
        return value
    }

    private fun float(data: ByteArray, e: Element): Double? = when (e.end - e.start) {
        4 -> java.lang.Float.intBitsToFloat(uint(data, e).toInt()).toDouble()
        8 -> java.lang.Double.longBitsToDouble(uint(data, e))
        else -> null
    }

    // ---- MP4 / ISO BMFF ----

    private val MP4_CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl")
    private val MP4_HEVC_ENTRIES = setOf("hvc1", "hev1", "dvh1", "dvhe")
    private val MP4_VIDEO_ENTRIES = MP4_HEVC_ENTRIES + setOf("avc1", "avc3", "av01", "vp09")

    /** Finds `moov` among the top-level boxes (it is often after `mdat`, at the end of the file). */
    private fun mp4(head: ByteArray, read: (Long, Int) -> ByteArray?): VideoColor? {
        var offset = 0L
        repeat(MP4_MAX_TOP_LEVEL_BOXES) {
            val header = if (offset + 16 <= head.size) head.copyOfRange(offset.toInt(), offset.toInt() + 16) else read(offset, 16)
            if (header == null || header.size < 8) return null
            var size = u32(header, 0)
            val type = String(header, 4, 4, Charsets.ISO_8859_1)
            var headerSize = 8
            if (size == 1L) {
                if (header.size < 16) return null
                size = u64(header, 8)
                headerSize = 16
            }
            if (type == "moov") {
                val length = (if (size == 0L) MP4_MAX_MOOV.toLong() else size).coerceAtMost(MP4_MAX_MOOV.toLong()).toInt()
                val moov = if (offset + length <= head.size) head.copyOfRange(offset.toInt(), offset.toInt() + length) else read(offset, length)
                return moov?.let { mp4Boxes(it, headerSize, it.size) }
            }
            if (size < headerSize) return null // size 0 ("to the end") before moov: no moov
            offset += size
        }
        return null
    }

    private fun mp4Boxes(data: ByteArray, start: Int, end: Int): VideoColor? {
        var pos = start
        while (pos + 8 <= end) {
            val size = u32(data, pos).toInt().let { if (it == 0) end - pos else it }
            if (size < 8 || pos + size > end) return null
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            when {
                type in MP4_CONTAINERS -> mp4Boxes(data, pos + 8, pos + size)?.let { return it }
                // stsd: version/flags and entry count, then the sample entries
                type == "stsd" -> mp4Boxes(data, pos + 16, pos + size)?.let { return it }
                type in MP4_VIDEO_ENTRIES -> return mp4VideoEntry(data, pos + 8 + 78, pos + size, hevc = type in MP4_HEVC_ENTRIES)
            }
            pos += size
        }
        return null
    }

    /** Child boxes of a VisualSampleEntry (after its 78 bytes of fields): `colr` (nclx) and `hvcC`. */
    private fun mp4VideoEntry(data: ByteArray, start: Int, end: Int, hevc: Boolean): VideoColor {
        var container = VideoColor()
        var vui: VideoColor? = null
        var pos = start
        while (pos + 8 <= end) {
            val size = u32(data, pos).toInt()
            if (size < 8 || pos + size > end) break
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            if (type == "colr" && size >= 18 && String(data, pos + 8, 4, Charsets.ISO_8859_1) == "nclx") {
                container = VideoColor(
                    primaries = u16(data, pos + 12),
                    transfer = u16(data, pos + 14),
                    matrix = u16(data, pos + 16),
                    fullRange = if (size >= 19) (data[pos + 18].toInt() and 0x80) != 0 else null
                )
            }
            if (type == "hvcC" && hevc) vui = HevcVui.fromHvcC(data.copyOfRange(pos + 8, pos + size))
            pos += size
        }
        return container.orElse(vui)
    }

    private fun u16(d: ByteArray, p: Int) = ((d[p].toInt() and 0xFF) shl 8) or (d[p + 1].toInt() and 0xFF)
    private fun u32(d: ByteArray, p: Int) =
        ((d[p].toLong() and 0xFF) shl 24) or ((d[p + 1].toLong() and 0xFF) shl 16) or ((d[p + 2].toLong() and 0xFF) shl 8) or (d[p + 3].toLong() and 0xFF)
    private fun u64(d: ByteArray, p: Int) = (u32(d, p) shl 32) or u32(d, p + 4)

    // ---- Readers for the URLs the player opens ----

    /** `file:` URIs (local folders) and the app's own loopback proxies (`http://127.0.0.1:…`, which take Range). */
    fun readerFor(url: String): ((Long, Int) -> ByteArray?)? = when {
        url.startsWith("file:") -> { offset, length -> readFile(url, offset, length) }
        url.startsWith("http://127.0.0.1:") || url.startsWith("http://localhost:") -> { offset, length -> readHttp(url, offset, length) }
        else -> null
    }

    private fun readFile(url: String, offset: Long, length: Int): ByteArray? = runCatching {
        RandomAccessFile(java.io.File(URI(url)), "r").use { file ->
            if (offset >= file.length()) return@use ByteArray(0)
            val bytes = ByteArray(minOf(length.toLong(), file.length() - offset).toInt())
            file.seek(offset)
            file.readFully(bytes)
            bytes
        }
    }.getOrNull()

    private fun readHttp(url: String, offset: Long, length: Int): ByteArray? = runCatching {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("Range", "bytes=$offset-${offset + length - 1}")
            if (connection.responseCode != 206 && !(connection.responseCode == 200 && offset == 0L)) return@runCatching null
            connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream(minOf(length, 1 shl 20))
                val buffer = ByteArray(64 * 1024)
                while (out.size() < length) {
                    val n = input.read(buffer, 0, minOf(buffer.size, length - out.size()))
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
