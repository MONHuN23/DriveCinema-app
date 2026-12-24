package com.drivecinema.app.core.metadata

import com.drivecinema.app.core.metadata.VideoBytes.box
import com.drivecinema.app.core.metadata.VideoBytes.cluster
import com.drivecinema.app.core.metadata.VideoBytes.info
import com.drivecinema.app.core.metadata.VideoBytes.item
import com.drivecinema.app.core.metadata.VideoBytes.join
import com.drivecinema.app.core.metadata.VideoBytes.metadata
import com.drivecinema.app.core.metadata.VideoBytes.mvhd
import com.drivecinema.app.core.metadata.VideoBytes.number
import com.drivecinema.app.core.metadata.VideoBytes.seekHead
import com.drivecinema.app.core.metadata.VideoBytes.segment
import com.drivecinema.app.core.metadata.VideoBytes.tag
import com.drivecinema.app.core.metadata.VideoBytes.tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-026: MKV and MP4 headers built by hand after RFC 9559 and ISO 14496-12, not files of real muxers. */
class ContainerHeaderReaderTest {

    private fun read(bytes: ByteArray) = ContainerHeaderReader.read(VideoBytes.Reader(bytes))

    @Test
    fun matroskaTitleAndLength() {
        val file = VideoBytes.Reader(segment(info("Gray Matter", 2820.5), cluster(300_000)))
        assertEquals(ContainerInfo(title = "Gray Matter", durationSeconds = 2820), ContainerHeaderReader.read(file))
        assertEquals("one small read", listOf(0L to 65536), file.reads)
        assertEquals(ContainerInfo(durationSeconds = 60), read(segment(info(null, 60.0))))
    }

    @Test
    fun matroskaTagsOfTheEpisodeItsSeasonAndItsShow() {
        val all = tags(
            tag(50, track = 7, "TITLE" to "Commentary", "PART_NUMBER" to "9"),
            tag(70, null, "TITLE" to "Totál Szívás"), tag(60, null, "PART_NUMBER" to "2"), tag(50, null, "TITLE" to "Törés", "PART_NUMBER" to "05/13")
        )
        val expected = ContainerInfo("Törés", "Totál Szívás", 2, 5, 60)
        assertEquals(expected, read(segment(info("release name", 60.0), all, cluster(10))))

        // After the video, where the seek head says.
        val video = cluster(400_000)
        val head = seekHead(0x1254C367, 0)
        val position = (head.size + info("x", 60.0).size + video.size).toLong()
        val file = VideoBytes.Reader(segment(seekHead(0x1254C367, position), info("x", 60.0), video, all))
        assertEquals(expected, ContainerHeaderReader.read(file))
        assertEquals(2, file.reads.size)
    }

    @Test
    fun mp4TagsWhereverTheMoovIs() {
        val moov = box("moov", mvhd(2820), box("trak", ByteArray(90_000)), metadata(
            item("©nam", "Törés".toByteArray()), item("tvsh", "Breaking Bad".toByteArray()), item("tvsn", number(2)), item("tves", number(5))
        ))
        val expected = ContainerInfo("Törés", "Breaking Bad", 2, 5, 2820)
        assertEquals(expected, read(join(box("ftyp", ByteArray(8)), moov, box("mdat", ByteArray(10)))))
        val late = VideoBytes.Reader(join(box("ftyp", ByteArray(8)), box("mdat", ByteArray(3_000_000)), moov))
        assertEquals(expected, ContainerHeaderReader.read(late))
        assertTrue("${late.reads}", late.reads.sumOf { it.second } < 250_000)
        assertEquals(ContainerInfo(durationSeconds = 100), read(join(box("ftyp", ByteArray(8)), box("moov", mvhd(100, wide = true)))))
    }

    /** A video over 4 GiB: its box gives the size in 64 bits. */
    @Test
    fun mp4WithALongVideoBox() {
        val moov = box("moov", mvhd(60))
        val head = join(box("ftyp", ByteArray(8)), byteArrayOf(0, 0, 0, 1), "mdat".toByteArray(), java.nio.ByteBuffer.allocate(8).putLong(5_000_000_000).array())
        val moovAt = 16 + 5_000_000_000
        val file = object : ByteRangeReader {
            override val size = moovAt + moov.size
            override fun read(offset: Long, length: Int) = when {
                offset == 0L -> head.copyOf(length)
                offset >= moovAt -> moov.copyOfRange((offset - moovAt).toInt(), moov.size)
                else -> error("the video itself was read at $offset")
            }
        }
        assertEquals(60, ContainerHeaderReader.read(file)?.durationSeconds)
    }

    @Test
    fun damagedAndOtherFiles() {
        assertNull(read(ByteArray(0)))
        assertNull(read(ByteArray(5000)))
        assertNull(read("RIFF....AVI LIST".toByteArray()))
        val whole = segment(info("Gray Matter", 60.0), tags(tag(50, null, "TITLE" to "Gray Matter")), cluster(50))
        val mp4 = join(box("ftyp", ByteArray(8)), box("moov", mvhd(60), metadata(item("©nam", "Pilot".toByteArray()))))
        for (file in listOf(whole, mp4)) {
            for (length in file.indices) read(file.copyOf(length))
            for (at in file.indices) for (value in listOf(0, 1, 0x7f, 0xff)) read(file.copyOf().also { it[at] = value.toByte() })
        }
    }
}
