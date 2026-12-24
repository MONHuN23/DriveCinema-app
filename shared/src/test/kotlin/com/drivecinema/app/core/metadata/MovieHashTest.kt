package com.drivecinema.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MovieHashTest {

    private class Ends(override val size: Long, private val first: ByteArray, private val last: ByteArray) : ByteRangeReader {
        override fun read(offset: Long, length: Int): ByteArray {
            assertEquals(65536, length)
            return if (offset == 0L) first else last.also { assertEquals(size - 65536, offset) }
        }
    }

    private fun words(vararg words: Long) = ByteBuffer.allocate(65536).order(ByteOrder.LITTLE_ENDIAN).apply { words.forEach { putLong(it) } }.array()

    /**
     * The two hashes published on opensubtitles.github.io/oshash, breakdance.avi's (12,909,756 bytes) and large.bin's
     * (5,000,000,000), differ by their sizes alone. The videos aren't in the project, so blocks with the same sum stand
     * in for theirs: this checks the sizes, the byte order and the overflow, not the real files.
     */
    @Test
    fun thePublishedHashes() {
        val sum = 0x8e245d9679d31e12uL.toLong() - 12_909_756
        val first = words(Long.MAX_VALUE, 3)
        val last = words(sum - Long.MAX_VALUE - 10, 7)
        assertEquals("8e245d9679d31e12", MovieHash.compute(Ends(12_909_756, first, last)))
        assertEquals("8e245d97a3141356", MovieHash.compute(Ends(5_000_000_000, first, last)))
    }

    /** Checked against OpenSubtitles' own algorithm, run in Python on the same bytes. */
    @Test
    fun aGeneratedFile() {
        val bytes = ByteArray(200_001) { (it * 31 + it / 251).toByte() }
        assertEquals(GENERATED, MovieHash.compute(VideoBytes.Reader(bytes)))
    }

    @Test
    fun filesThatHaveNoHash() {
        assertNull("too small", MovieHash.compute(VideoBytes.Reader(ByteArray(131_071) { it.toByte() })))
        assertNull("starts and ends with zeros", MovieHash.compute(VideoBytes.Reader(ByteArray(200_000))))
    }

    private companion object {
        const val GENERATED = "07c7874402c46a80"
    }
}
