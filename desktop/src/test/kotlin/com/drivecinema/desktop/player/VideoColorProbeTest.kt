package com.drivecinema.desktop.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * BUG-043: HDR detection before VLC asks for a frame format. The fixtures are 64×64, two-frame x265 encodes made with
 * ffmpeg. In the MKVs ffmpeg wrote only the matrix and range into `Colour`; the transfer is only in the HEVC VUI,
 * as in many real releases (some have no `Colour` at all).
 */
class VideoColorProbeTest {

    private fun fixture(name: String): ByteArray =
        requireNotNull(javaClass.getResourceAsStream("/hdr/$name")) { "missing fixture $name" }.use { it.readBytes() }

    /** Serves [bytes] like a file; [firstReadLimit] caps the first read, as if the file were much bigger. */
    private fun reader(bytes: ByteArray, firstReadLimit: Int = Int.MAX_VALUE, reads: MutableList<Long>? = null): (Long, Int) -> ByteArray? =
        { offset, length ->
            reads?.add(offset)
            val cap = if (offset == 0L && reads?.size == 1) firstReadLimit else Int.MAX_VALUE
            val end = minOf(bytes.size.toLong(), offset + minOf(length, cap)).toInt()
            if (offset >= bytes.size) ByteArray(0) else bytes.copyOfRange(offset.toInt(), end)
        }

    private fun probe(name: String) = VideoColorProbe.probe(reader(fixture(name)))

    @Test
    fun hdr10MkvGetsItsTransferFromTheHevcVui() {
        val color = probe("hdr10.mkv")!!
        assertEquals(HdrTransfer.PQ, color.hdr)
        assertEquals(VideoColor(primaries = 9, transfer = 16, matrix = 9, fullRange = false), color)
    }

    @Test
    fun hlgMkvIsHdr() {
        assertEquals(HdrTransfer.HLG, probe("hlg.mkv")!!.hdr)
    }

    @Test
    fun sdrFilesStaySdr() {
        val mkv = probe("sdr.mkv")!!
        assertNull(mkv.hdr)
        assertEquals(1, mkv.transfer)
        val mp4 = probe("sdr-faststart.mp4")!!
        assertNull(mp4.hdr)
        assertEquals(1, mp4.transfer)
    }

    @Test
    fun hdr10Mp4WithMoovAfterMdatIsFoundWithSmallReads() {
        val reads = mutableListOf<Long>()
        val color = VideoColorProbe.probe(reader(fixture("hdr10.mp4"), firstReadLimit = 64, reads = reads))!!
        assertEquals(HdrTransfer.PQ, color.hdr)
        assertEquals(9, color.primaries)
        // ftyp + free fit in the first 64 bytes; mdat's header is read there too, then moov is read at its offset.
        assertEquals(3440L, reads.last())
    }

    @Test
    fun unknownOrBrokenDataIsNotHdr() {
        assertNull(VideoColorProbe.probe { _, _ -> null })
        assertNull(VideoColorProbe.probe(reader("not a video file at all".toByteArray())))
        // A cut-off MKV: the EBML header and part of the segment, no Tracks.
        assertNull(VideoColorProbe.probe(reader(fixture("hdr10.mkv").copyOf(200))))
        assertNull(HevcVui.fromHvcC(ByteArray(30)))
    }

    @Test
    fun containerFieldsWinAndUnspecifiedOnesAreFilledIn() {
        val container = VideoColor(primaries = 9, transfer = VideoColor.UNSPECIFIED, matrix = null)
        val vui = VideoColor(primaries = 1, transfer = 16, matrix = 9, fullRange = false)
        assertEquals(VideoColor(primaries = 9, transfer = 16, matrix = 9, fullRange = false), container.orElse(vui))
    }

    @Test
    fun emulationPreventionBytesAreRemoved() {
        val escaped = byteArrayOf(0x40, 0x01, 0x00, 0x00, 0x03, 0x01, 0x00, 0x00, 0x03, 0x00)
        assertEquals(listOf(0x40, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00), HevcVui.removeEmulationPrevention(escaped).map { it.toInt() })
    }

    @Test
    fun onlyFilesAndTheAppsOwnProxiesAreProbed() {
        assertEquals(true, VideoColorProbe.readerFor("file:/home/me/Films/Dune.mkv") != null)
        assertEquals(true, VideoColorProbe.readerFor("http://127.0.0.1:41234/secret/drive/abc") != null)
        assertNull(VideoColorProbe.readerFor("https://example.com/film.mkv"))
    }
}
