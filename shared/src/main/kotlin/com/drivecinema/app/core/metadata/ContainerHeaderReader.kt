package com.drivecinema.app.core.metadata

import java.io.IOException

/** A file of which single parts can be read, on this computer or on Drive (FEAT-026). */
interface ByteRangeReader {
    val size: Long

    /** Up to [length] bytes from [offset]; fewer only at the end of the file. Throws an [IOException]. */
    fun read(offset: Long, length: Int): ByteArray
}

/** What a video says about itself; often nothing but its length. */
data class ContainerInfo(
    val title: String? = null,
    val show: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val durationSeconds: Int? = null
)

/**
 * Reads the title, the numbers and the length in the header of an MKV/WebM (RFC 9559) or MP4/MOV file (ISO 14496-12)
 * from a few small parts of it: never the video itself. Damaged or unknown files give null or what was found so far.
 */
object ContainerHeaderReader {
    val EXTENSIONS = setOf("mkv", "webm", "mp4", "m4v", "mov")

    private const val BLOCK = 64 * 1024
    /** Reads per file: a header is in the first one or two, tags at the end of the file take another. */
    private const val MAX_READS = 12
    /** Elements looked at per level: a damaged file must not keep the reader busy. */
    private const val MAX_ELEMENTS = 200
    /** A longer text is a description or damage, never a title. */
    private const val MAX_TEXT = 1024

    fun read(file: ByteRangeReader): ContainerInfo? {
        val window = Window(file)
        val start = window.at(0, 12) ?: return null
        return when {
            start.uint(0, 4) == Ebml.HEADER -> Matroska(window).read()
            start.text(4, 4) in Mp4.FIRST_BOXES -> Mp4(window).read()
            else -> null
        }
    }

    /** The last block read is kept, so that neighbouring elements cost one request. */
    private class Window(private val file: ByteRangeReader) {
        val size = file.size
        private var start = 0L
        private var block = ByteArray(0)
        private var reads = 0

        /** Null at the end of the file, or when the file has taken too many reads. */
        fun at(offset: Long, length: Int): ByteArray? {
            if (offset < 0 || length < 0 || length > BLOCK || offset > size - length) return null
            if (offset < start || offset + length > start + block.size) {
                if (++reads > MAX_READS) return null
                block = file.read(offset, minOf(BLOCK.toLong(), size - offset).toInt())
                start = offset
                if (block.size < length) return null
            }
            val from = (offset - start).toInt()
            return block.copyOfRange(from, from + length)
        }
    }

    private fun ByteArray.uint(from: Int, length: Int): Long {
        var value = 0L
        for (i in from until from + length) value = value shl 8 or (this[i].toLong() and 0xff)
        return value
    }

    private fun ByteArray.text(from: Int, length: Int) = String(this, from, length, Charsets.ISO_8859_1)

    private fun ByteArray.utf8(): String? = String(this, Charsets.UTF_8).trimEnd('\u0000').trim().ifEmpty { null }

    /** "2", "02", "2/13". */
    private fun number(text: String?): Int? = text?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it in 0..9999 }

    private fun seconds(value: Double): Int? = value.takeIf { it >= 1 && it < 1_000_000 }?.toInt()

    private object Ebml {
        const val HEADER = 0x1A45DFA3L
        const val SEGMENT = 0x18538067L
        const val SEEK_HEAD = 0x114D9B74L
        const val SEEK = 0x4DBBL
        const val SEEK_ID = 0x53ABL
        const val SEEK_POSITION = 0x53ACL
        const val CLUSTER = 0x1F43B675L
        const val INFO = 0x1549A966L
        const val TIMESTAMP_SCALE = 0x2AD7B1L
        const val DURATION = 0x4489L
        const val TITLE = 0x7BA9L
        const val TAGS = 0x1254C367L
        const val TAG = 0x7373L
        const val TARGETS = 0x63C0L
        const val TARGET_TYPE_VALUE = 0x68CAL
        /** Track, edition, chapter and attachment: the tag is about a part of the file. */
        val PART_UIDS = setOf(0x63C5L, 0x63C9L, 0x63C4L, 0x63C6L)
        const val SIMPLE_TAG = 0x67C8L
        const val TAG_NAME = 0x45A3L
        const val TAG_STRING = 0x4487L

        const val COLLECTION = 70
        const val SEASON = 60
        const val EPISODE = 50
    }

    /** [size]: null when the file doesn't say it (a live recording). */
    private class Element(val id: Long, val data: Long, val size: Long?) {
        val end: Long? get() = size?.let { data + it }
    }

    private class Matroska(private val window: Window) {
        private var title: String? = null
        private var duration: Int? = null
        /** By the level (show, season, episode) and the name. */
        private val tags = mutableMapOf<Pair<Int, String>, String>()

        fun read(): ContainerInfo? {
            val header = element(0) ?: return null
            val segment = element(header.end ?: return null)?.takeIf { it.id == Ebml.SEGMENT } ?: return null
            val done = mutableSetOf<Long>()
            val elsewhere = mutableMapOf<Long, Long>()
            var at = segment.data
            for (i in 0 until MAX_ELEMENTS) {
                val element = element(at) ?: break
                if (element.id == Ebml.CLUSTER) break // the video starts
                when (element.id) {
                    Ebml.SEEK_HEAD -> children(element).filter { it.id == Ebml.SEEK }.forEach { seek ->
                        val parts = children(seek).associateBy { it.id }
                        val id = parts[Ebml.SEEK_ID]?.let { uint(it) }
                        val position = parts[Ebml.SEEK_POSITION]?.let { uint(it) }
                        if (id != null && position != null) elsewhere[id] = segment.data + position
                    }
                    Ebml.INFO, Ebml.TAGS -> if (done.add(element.id)) take(element)
                }
                at = element.end ?: break
            }
            for (id in listOf(Ebml.INFO, Ebml.TAGS)) {
                if (id !in done) elsewhere[id]?.let { element(it) }?.takeIf { it.id == id }?.let { take(it) }
            }
            fun tag(level: Int, vararg names: String) = names.firstNotNullOfOrNull { tags[level to it] }
            return ContainerInfo(
                title = tag(Ebml.EPISODE, "TITLE") ?: title,
                show = tag(Ebml.COLLECTION, "TITLE") ?: tag(Ebml.EPISODE, "SHOW"),
                season = number(tag(Ebml.SEASON, "PART_NUMBER") ?: tag(Ebml.EPISODE, "SEASON_NUMBER", "SEASON")),
                episode = number(tag(Ebml.EPISODE, "PART_NUMBER", "EPISODE_SORT", "EPISODE_NUMBER", "EPISODE")),
                durationSeconds = duration
            )
        }

        private fun take(element: Element) = if (element.id == Ebml.INFO) info(element) else children(element).filter { it.id == Ebml.TAG }.forEach(::tag)

        private fun info(info: Element) {
            var scale = 1_000_000L
            var length: Double? = null
            for (child in children(info)) when (child.id) {
                Ebml.TIMESTAMP_SCALE -> scale = uint(child) ?: scale
                Ebml.DURATION -> length = when (child.size) {
                    4L -> uint(child)?.let { Float.fromBits(it.toInt()).toDouble() }
                    8L -> uint(child)?.let { Double.fromBits(it) }
                    else -> null
                }
                Ebml.TITLE -> title = text(child)
            }
            duration = length?.let { seconds(it * scale / 1e9) }
        }

        private fun tag(tag: Element) {
            val children = children(tag)
            var level = Ebml.EPISODE
            children.firstOrNull { it.id == Ebml.TARGETS }?.let { targets ->
                for (target in children(targets)) {
                    if (target.id in Ebml.PART_UIDS && uint(target) != 0L) return
                    if (target.id == Ebml.TARGET_TYPE_VALUE) level = uint(target)?.toInt() ?: level
                }
            }
            for (simple in children.filter { it.id == Ebml.SIMPLE_TAG }) {
                val parts = children(simple).associateBy { it.id }
                val name = parts[Ebml.TAG_NAME]?.let { text(it) }?.uppercase() ?: continue
                parts[Ebml.TAG_STRING]?.let { text(it) }?.let { tags.putIfAbsent(level to name, it) }
            }
        }

        private fun children(parent: Element): List<Element> = buildList {
            val end = parent.end ?: return@buildList
            var at = parent.data
            while (at < end && size < MAX_ELEMENTS) {
                val child = element(at) ?: break
                val next = child.end ?: break
                if (next > end) break
                add(child)
                at = next
            }
        }

        private fun uint(element: Element): Long? {
            val size = element.size?.takeIf { it in 1..8 }?.toInt() ?: return null
            return window.at(element.data, size)?.uint(0, size)
        }

        private fun text(element: Element): String? =
            element.size?.takeIf { it in 1..MAX_TEXT }?.let { window.at(element.data, it.toInt()) }?.utf8()

        /** An ID keeps its length marker, a size loses it; a size of ones only is unknown. */
        private fun element(at: Long): Element? {
            val bytes = window.at(at, minOf(12L, window.size - at).toInt().coerceAtLeast(0))?.takeIf { it.size >= 2 } ?: return null
            val idLength = Integer.numberOfLeadingZeros(bytes[0].toInt() and 0xff) - 23
            if (idLength > 4 || idLength >= bytes.size) return null
            val sizeLength = Integer.numberOfLeadingZeros(bytes[idLength].toInt() and 0xff) - 23
            if (sizeLength > 8 || idLength + sizeLength > bytes.size) return null
            val mask = (1L shl 7 * sizeLength) - 1
            val size = bytes.uint(idLength, sizeLength) and mask
            return Element(bytes.uint(0, idLength), at + idLength + sizeLength, size.takeIf { it != mask })
        }
    }

    private class Box(val type: String, val data: Long, val end: Long)

    private class Mp4(private val window: Window) {
        fun read(): ContainerInfo? {
            // After the video in a file that wasn't prepared for streaming: its box is stepped over, not read.
            val moov = boxes(0, window.size).firstOrNull { it.type == "moov" } ?: return null
            val parts = boxes(moov.data, moov.end).toList()
            val items = parts.firstOrNull { it.type == "udta" }?.let { child(it, "meta") }?.let { meta ->
                // QuickTime's "meta" has no version in front of its boxes.
                val versioned = window.at(meta.data, 8)?.text(4, 4) != "hdlr"
                boxes(meta.data + if (versioned) 4 else 0, meta.end).firstOrNull { it.type == "ilst" }
            }?.let { list -> boxes(list.data, list.end).associateBy { it.type } }.orEmpty()
            return ContainerInfo(
                title = items["©nam"]?.let(::text),
                show = items["tvsh"]?.let(::text),
                season = items["tvsn"]?.let(::number),
                episode = items["tves"]?.let(::number),
                durationSeconds = parts.firstOrNull { it.type == "mvhd" }?.let(::duration)
            )
        }

        private fun child(box: Box, type: String) = boxes(box.data, box.end).firstOrNull { it.type == type }

        private fun boxes(from: Long, end: Long): Sequence<Box> = sequence {
            var at = from
            while (at + 8 <= end) {
                val header = window.at(at, 8) ?: break
                val short = header.uint(0, 4)
                val long = if (short == 1L) window.at(at + 8, 8)?.uint(0, 8) ?: break else null
                val size = long ?: if (short == 0L) end - at else short
                val head = if (long == null) 8 else 16
                if (size < head || size > end - at) break
                yield(Box(header.text(4, 4), at + head, at + size))
                at += size
            }
        }.take(MAX_ELEMENTS)

        private fun duration(box: Box): Int? {
            val version = window.at(box.data, 1)?.get(0)?.toInt() ?: return null
            val wide = version == 1
            val bytes = window.at(box.data + if (wide) 20 else 12, if (wide) 12 else 8) ?: return null
            val scale = bytes.uint(0, 4).takeIf { it > 0 } ?: return null
            return seconds(bytes.uint(4, bytes.size - 4).toDouble() / scale)
        }

        /** The value in an item's "data" box, after its type and its locale. */
        private fun value(item: Box): ByteArray? {
            val data = child(item, "data") ?: return null
            val length = data.end - data.data - 8
            return if (length in 1..MAX_TEXT) window.at(data.data + 8, length.toInt()) else null
        }

        private fun text(item: Box): String? = value(item)?.utf8()

        private fun number(item: Box): Int? = value(item)?.takeIf { it.size <= 4 }?.let { it.uint(0, it.size).toInt() }

        companion object {
            val FIRST_BOXES = setOf("ftyp", "moov", "mdat", "free", "skip", "wide")
        }
    }
}
