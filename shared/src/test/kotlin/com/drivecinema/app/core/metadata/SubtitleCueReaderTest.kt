package com.drivecinema.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

class SubtitleCueReaderTest {

    @Test
    fun subRip() {
        val text = "1\r\n00:00:05,000 --> 00:00:07,000\r\n<i>A kék ég</i>\r\n\r\n2\r\n00:01:10,500 --> 00:01:12,000\r\n{\\an8}Two\r\nlines\r\n\r\n" +
            "3\r\n00:01:31,000 --> 00:01:33,000\r\nToo late\r\n"
        val expected = listOf("A kék ég", "Two", "lines", "Two lines")
        assertEquals(expected, SubtitleCueReader.texts(text.toByteArray()))
        assertEquals(expected, SubtitleCueReader.texts(("\uFEFF$text").toByteArray()))
        assertEquals("the old Hungarian code page", expected, SubtitleCueReader.texts(text.toByteArray(Charset.forName("windows-1250"))))
        assertEquals(expected, SubtitleCueReader.texts(text.toByteArray(Charsets.UTF_16)))
    }

    @Test
    fun aPartThatEndsInsideACharacter() {
        val bytes = "1\n00:00:05,000 --> 00:00:07,000\nTörés ő".toByteArray()
        assertEquals(listOf("Törés"), SubtitleCueReader.texts(bytes.copyOf(bytes.size - 1)))
    }

    @Test
    fun webVttAndSubStationAlpha() {
        assertEquals(listOf("Gray Matter"), SubtitleCueReader.texts("WEBVTT\n\n00:12.000 --> 00:14.000 align:start\nGray Matter\n".toByteArray()))
        val ass = "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
            "Dialogue: 0,0:00:12.00,0:00:14.00,Title,,0,0,0,,{\\fad(200,200)}Hidden Inventory,\\NPart 1\n" +
            "Dialogue: 0,0:02:12.00,0:02:14.00,Default,,0,0,0,,Late\n"
        assertEquals(listOf("Hidden Inventory,", "Part 1", "Hidden Inventory, Part 1"), SubtitleCueReader.texts(ass.toByteArray()))
        assertEquals(emptyList<String>(), SubtitleCueReader.texts(ByteArray(0)))
    }
}
