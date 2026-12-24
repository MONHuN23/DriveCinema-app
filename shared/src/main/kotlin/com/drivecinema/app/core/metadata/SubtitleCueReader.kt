package com.drivecinema.app.core.metadata

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** Reads what a subtitle file shows in a video's first minutes, where an episode's title usually is (FEAT-026). */
object SubtitleCueReader {
    val EXTENSIONS = setOf("srt", "ass", "ssa", "vtt")

    /** More than enough for the first [UNTIL_SECONDS], also after the styles of an .ass file. */
    const val MAX_BYTES = 64 * 1024
    private const val UNTIL_SECONDS = 90

    private const val TIME = """(?:(\d+):)?(\d{1,2}):(\d{2})[.,]\d{1,3}"""
    private val TIMING = Regex("""^\s*$TIME\s*-->""")
    private val DIALOGUE = Regex("""^Dialogue:[^,]*,\s*$TIME,(.*)$""", RegexOption.IGNORE_CASE)
    private val MARKUP = Regex("""<[^>]*>|\{[^}]*\}""")
    /** Layer and start are read already: end, style, name, three margins and effect stand before the text. */
    private const val FIELDS_BEFORE_TEXT = 7

    /** Each cue's lines, and a cue of several lines as a whole too; [bytes]: the start of the file. */
    fun texts(bytes: ByteArray): List<String> {
        val cues = mutableListOf<MutableList<String>>()
        var isOpen = false
        for (line in decode(bytes).lineSequence()) {
            val timing = TIMING.find(line)
            val dialogue = if (timing == null) DIALOGUE.find(line) else null
            when {
                timing != null -> {
                    isOpen = isEarly(timing)
                    if (isOpen) cues += mutableListOf<String>()
                }
                dialogue != null -> if (isEarly(dialogue)) {
                    val text = dialogue.groupValues[4].split(",", limit = FIELDS_BEFORE_TEXT + 1).getOrNull(FIELDS_BEFORE_TEXT)
                    if (text != null) cues += text.split("\\N", "\\n").toMutableList()
                }
                line.isBlank() -> isOpen = false
                isOpen -> cues.last() += line
            }
        }
        return cues.flatMap { cue ->
            val lines = cue.map { MARKUP.replace(it, "").trim() }.filter { it.isNotEmpty() }
            if (lines.size > 1) lines + lines.joinToString(" ") else lines
        }.distinct()
    }

    private fun isEarly(time: MatchResult): Boolean {
        val (hours, minutes, seconds) = time.destructured
        return (hours.toLongOrNull() ?: 0) * 3600 + minutes.toInt() * 60 + seconds.toInt() < UNTIL_SECONDS
    }

    /** UTF-8 or UTF-16 by its mark, else UTF-8 if it is valid, else the old Central European code page. */
    private fun decode(bytes: ByteArray): String {
        fun startsWith(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
        if (startsWith(0xFF, 0xFE) || startsWith(0xFE, 0xFF)) return String(bytes, Charsets.UTF_16)
        // The part read may end inside a character.
        for (cut in 0..minOf(3, bytes.size)) try {
            return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, bytes.size - cut)).toString().removePrefix("\uFEFF")
        } catch (e: CharacterCodingException) {
            continue
        }
        return String(bytes, runCatching { Charset.forName("windows-1250") }.getOrDefault(Charsets.ISO_8859_1))
    }
}
