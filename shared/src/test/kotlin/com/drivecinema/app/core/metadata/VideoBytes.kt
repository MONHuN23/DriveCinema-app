package com.drivecinema.app.core.metadata

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Headers of MKV and MP4 files as bytes, for the FEAT-026 tests. */
internal object VideoBytes {

    /** A file in memory that notes what is read of it. */
    class Reader(private val bytes: ByteArray, override val size: Long = bytes.size.toLong(), private val offset: Long = 0) : ByteRangeReader {
        val reads = mutableListOf<Pair<Long, Int>>()
        override fun read(offset: Long, length: Int): ByteArray {
            reads += offset to length
            // Outside [bytes] the file is zeros, so a big one needs no memory.
            return ByteArray(minOf(length.toLong(), size - offset).toInt()) { bytes.getOrElse((offset + it - this.offset).toInt()) { 0 } }
        }
    }

    fun join(vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()

    private fun id(id: Long): ByteArray = ByteBuffer.allocate(8).putLong(id).array().dropWhile { it == 0.toByte() }.toByteArray()

    /** Sizes always take 8 bytes, as muxers write them. */
    fun element(id: Long, data: ByteArray, size: Long = data.size.toLong()): ByteArray =
        join(id(id), ByteBuffer.allocate(8).putLong(size or (1L shl 56)).array(), data)

    fun uint(value: Long): ByteArray = id(value).ifEmpty { byteArrayOf(0) }
    private fun ByteArray.ifEmpty(other: () -> ByteArray) = if (isEmpty()) other() else this

    val ebml = element(0x1A45DFA3, element(0x4282, "matroska".toByteArray()))
    fun segment(vararg parts: ByteArray) = join(ebml, element(0x18538067, join(*parts)))

    fun info(title: String?, seconds: Double) = element(
        0x1549A966, join(
            element(0x2AD7B1, uint(1_000_000)),
            element(0x4489, ByteBuffer.allocate(8).putDouble(seconds * 1000).array()),
            title?.let { element(0x7BA9, it.toByteArray()) } ?: ByteArray(0)
        )
    )

    fun tag(level: Long, track: Long? = null, vararg values: Pair<String, String>) = element(
        0x7373, join(
            element(0x63C0, join(element(0x68CA, uint(level)), track?.let { element(0x63C5, uint(it)) } ?: ByteArray(0))),
            *values.map { (name, value) -> element(0x67C8, join(element(0x45A3, name.toByteArray()), element(0x4487, value.toByteArray()))) }.toTypedArray()
        )
    )

    fun tags(vararg tags: ByteArray) = element(0x1254C367, join(*tags))
    fun cluster(size: Int) = element(0x1F43B675, ByteArray(size))
    fun seekHead(id: Long, position: Long) =
        element(0x114D9B74, element(0x4DBB, join(element(0x53AB, id(id)), element(0x53AC, ByteBuffer.allocate(8).putLong(position).array()))))

    fun box(type: String, vararg data: ByteArray): ByteArray {
        val content = join(*data)
        return join(ByteBuffer.allocate(4).putInt(content.size + 8).array(), type.toByteArray(Charsets.ISO_8859_1), content)
    }

    fun mvhd(seconds: Int, wide: Boolean = false): ByteArray = box(
        "mvhd",
        if (wide) ByteBuffer.allocate(32).putInt(1 shl 24).putLong(0).putLong(0).putInt(1000).putLong(seconds * 1000L).array()
        else ByteBuffer.allocate(20).putInt(0).putInt(0).putInt(0).putInt(1000).putInt(seconds * 1000).array()
    )

    fun item(type: String, value: ByteArray) = box(type, box("data", ByteArray(8), value))
    fun number(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()
    fun metadata(vararg items: ByteArray) = box("udta", box("meta", ByteArray(4), box("hdlr", ByteArray(20)), box("ilst", *items)))
}
