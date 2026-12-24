package com.drivecinema.desktop.player

/**
 * BUG-043: the colour description in an HEVC sequence parameter set (H.265 §7.3.2.2, VUI §E.2.1), read from the
 * `hvcC` configuration that MKV (`CodecPrivate`) and MP4 (`hvcC` box) store. Many releases carry their HDR
 * signalling only here, not in the container. Everything before the VUI is parsed only to skip it.
 */
object HevcVui {
    private const val SPS_NAL_TYPE = 33

    /** The colour description of the first SPS in an `hvcC` record, or null when it has none or can't be read. */
    fun fromHvcC(hvcC: ByteArray): VideoColor? = runCatching {
        // HEVCDecoderConfigurationRecord: 22 bytes of profile and layout fields, then numOfArrays.
        if (hvcC.size < 23) return null
        var pos = 22
        val arrays = hvcC[pos++].toInt() and 0xFF
        repeat(arrays) {
            val nalType = hvcC[pos].toInt() and 0x3F
            val count = u16(hvcC, pos + 1)
            pos += 3
            repeat(count) {
                val length = u16(hvcC, pos)
                pos += 2
                if (nalType == SPS_NAL_TYPE) return fromSps(hvcC.copyOfRange(pos, pos + length))
                pos += length
            }
        }
        null
    }.getOrNull()

    /** [sps] is one SPS NAL unit, starting with its 2-byte NAL header. */
    fun fromSps(sps: ByteArray): VideoColor? = runCatching {
        val r = BitReader(removeEmulationPrevention(sps))
        r.skip(16) // NAL unit header
        r.skip(4) // sps_video_parameter_set_id
        val maxSubLayersMinus1 = r.bits(3)
        r.skip(1) // sps_temporal_id_nesting_flag
        skipProfileTierLevel(r, maxSubLayersMinus1)
        r.ue() // sps_seq_parameter_set_id
        if (r.ue() == 3) r.skip(1) // chroma_format_idc 4:4:4 → separate_colour_plane_flag
        r.ue(); r.ue() // pic_width/height_in_luma_samples
        if (r.flag()) repeat(4) { r.ue() } // conformance window
        r.ue(); r.ue() // bit_depth_luma/chroma_minus8
        val log2MaxPocLsb = r.ue() + 4
        val orderingForAll = r.flag()
        repeat(if (orderingForAll) maxSubLayersMinus1 + 1 else 1) { r.ue(); r.ue(); r.ue() }
        repeat(6) { r.ue() } // coding/transform block sizes and hierarchy depths
        if (r.flag() && r.flag()) skipScalingListData(r) // scaling_list_enabled → sps_scaling_list_data_present
        r.skip(2) // amp_enabled_flag, sample_adaptive_offset_enabled_flag
        if (r.flag()) { r.skip(8); r.ue(); r.ue(); r.skip(1) } // pcm
        skipShortTermRefPicSets(r, r.ue())
        if (r.flag()) repeat(r.ue()) { r.skip(log2MaxPocLsb + 1) } // long-term ref pics
        r.skip(2) // sps_temporal_mvp_enabled_flag, strong_intra_smoothing_enabled_flag
        if (!r.flag()) return null // no VUI
        if (r.flag() && r.bits(8) == 255) r.skip(32) // aspect_ratio_info (255 = explicit SAR)
        if (r.flag()) r.skip(1) // overscan
        if (!r.flag()) return null // no video_signal_type
        r.skip(3) // video_format
        val fullRange = r.flag()
        if (!r.flag()) return VideoColor(fullRange = fullRange) // no colour_description
        VideoColor(primaries = r.bits(8), transfer = r.bits(8), matrix = r.bits(8), fullRange = fullRange)
    }.getOrNull()

    private fun skipProfileTierLevel(r: BitReader, maxSubLayersMinus1: Int) {
        r.skip(96) // general profile, tier, flags and level
        val profilePresent = BooleanArray(maxSubLayersMinus1)
        val levelPresent = BooleanArray(maxSubLayersMinus1)
        for (i in 0 until maxSubLayersMinus1) {
            profilePresent[i] = r.flag()
            levelPresent[i] = r.flag()
        }
        if (maxSubLayersMinus1 > 0) r.skip(2 * (8 - maxSubLayersMinus1))
        for (i in 0 until maxSubLayersMinus1) {
            if (profilePresent[i]) r.skip(88)
            if (levelPresent[i]) r.skip(8)
        }
    }

    private fun skipScalingListData(r: BitReader) {
        for (sizeId in 0 until 4) {
            var matrixId = 0
            while (matrixId < 6) {
                if (!r.flag()) {
                    r.ue() // scaling_list_pred_matrix_id_delta
                } else {
                    val coefficients = minOf(64, 1 shl (4 + (sizeId shl 1)))
                    if (sizeId > 1) r.se() // scaling_list_dc_coef_minus8
                    repeat(coefficients) { r.se() }
                }
                matrixId += if (sizeId == 3) 3 else 1
            }
        }
    }

    /** st_ref_pic_set (§7.3.7); a set predicted from the previous one needs that set's picture count. */
    private fun skipShortTermRefPicSets(r: BitReader, count: Int) {
        val deltaPocs = IntArray(count)
        for (index in 0 until count) {
            if (index != 0 && r.flag()) { // inter_ref_pic_set_prediction_flag (delta_idx is only in slice headers)
                r.skip(1) // delta_rps_sign
                r.ue() // abs_delta_rps_minus1
                var used = 0
                repeat(deltaPocs[index - 1] + 1) {
                    if (r.flag() || r.flag()) used++ // used_by_curr_pic_flag, else use_delta_flag
                }
                deltaPocs[index] = used
            } else {
                val negative = r.ue()
                val positive = r.ue()
                repeat(negative + positive) { r.ue(); r.skip(1) }
                deltaPocs[index] = negative + positive
            }
        }
    }

    /** NAL payloads escape 00 00 0x as 00 00 03 0x; the bit syntax is defined on the unescaped bytes. */
    internal fun removeEmulationPrevention(nal: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(nal.size)
        var zeros = 0
        for (byte in nal) {
            val b = byte.toInt() and 0xFF
            if (zeros >= 2 && b == 3) {
                zeros = 0
                continue
            }
            out.write(b)
            zeros = if (b == 0) zeros + 1 else 0
        }
        return out.toByteArray()
    }

    private fun u16(data: ByteArray, pos: Int) = ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)

    private class BitReader(private val data: ByteArray) {
        private var bit = 0

        fun bits(n: Int): Int {
            var value = 0
            repeat(n) {
                val byte = data[bit ushr 3].toInt() // throws past the end: the caller's runCatching gives null
                value = (value shl 1) or ((byte ushr (7 - (bit and 7))) and 1)
                bit++
            }
            return value
        }

        fun flag() = bits(1) == 1

        fun skip(n: Int) {
            bit += n
            if (bit > data.size * 8) throw IndexOutOfBoundsException("SPS ended early")
        }

        fun ue(): Int {
            var zeros = 0
            while (!flag()) if (++zeros > 31) throw IllegalStateException("bad Exp-Golomb code")
            return ((1 shl zeros) - 1) + bits(zeros)
        }

        fun se(): Int {
            val k = ue()
            return if (k and 1 == 1) (k + 1) / 2 else -(k / 2)
        }
    }
}
