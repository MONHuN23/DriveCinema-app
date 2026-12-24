package com.drivecinema.app.core.skipintro

import org.json.JSONObject

/** An episode's intro or end credits, in milliseconds from the start of the file. */
data class IntroTimes(val startMs: Long, val endMs: Long)

/** What the player offers for one copy: Skip intro inside [intro], the next episode from the start of [outro]. */
data class EpisodeSegments(val intro: IntroTimes? = null, val outro: IntroTimes? = null)

enum class IntroSource { SKIPDB, INTRODB }

/** How SkipDB's stored file length compares with ours (`match` in its answer). */
enum class SkipDbMatch { EXACT, SHIFTED, AGNOSTIC, OUT_OF_RANGE, UNKNOWN }

/** SkipDB's answer for one segment of an episode (`segments.intro`, `segments.outro`). */
sealed interface SkipDbAnswer {
    data class Found(
        val times: IntroTimes,
        val match: SkipDbMatch,
        val offsetMs: Long,
        val confidence: Double?
    ) : SkipDbAnswer

    /** `0/0`: the community confirmed the episode has no such segment. */
    data object ConfirmedNone : SkipDbAnswer

    /** `null`: no approved data yet. */
    data object Unknown : SkipDbAnswer
}

/** Everything used from one SkipDB answer; [preview] is the "next time" part that can follow the credits. */
data class SkipDbSegments(
    val intro: SkipDbAnswer,
    val outro: SkipDbAnswer = SkipDbAnswer.Unknown,
    val preview: IntroTimes? = null
)

/** IntroDB's answer for one segment. [outroEndMs] is used to tell whether the times are for the same cut. */
sealed interface IntroDbAnswer {
    data class Found(val times: IntroTimes, val submissionCount: Int, val outroEndMs: Long?) : IntroDbAnswer

    /** `no_intro: true` or `no_outro: true`. */
    data object ConfirmedNone : IntroDbAnswer

    data object Unknown : IntroDbAnswer
}

data class IntroDbSegments(val intro: IntroDbAnswer, val outro: IntroDbAnswer = IntroDbAnswer.Unknown)

/**
 * Parses the two services' JSON (docs: skipdb.tv/docs, introdb.app/docs/api, checked 2026-10-26). Null means the
 * body is not a valid answer, which the lookup treats like a network error: no button, nothing cached. Range checks
 * are left to [SkipIntroRules], so an inverted range parses and is then rejected there. A malformed outro only counts as
 * unknown: it never costs the intro.
 */
object SkipIntroParsers {

    fun parseSkipDb(body: String): SkipDbSegments? {
        val segments = parseObject(body)?.optJSONObject("segments") ?: return null
        if (!segments.has("intro")) return null
        return SkipDbSegments(
            intro = skipDbSegment(segments.optJSONObject("intro")) ?: return null,
            outro = skipDbSegment(segments.optJSONObject("outro")) ?: SkipDbAnswer.Unknown,
            preview = (skipDbSegment(segments.optJSONObject("preview")) as? SkipDbAnswer.Found)?.times
        )
    }

    /** Null when [segment] is malformed. */
    private fun skipDbSegment(segment: JSONObject?): SkipDbAnswer? {
        if (segment == null) return SkipDbAnswer.Unknown
        val start = segment.millis("start_ms") ?: return null
        val end = segment.millis("end_ms") ?: return null
        if (start == 0L && end == 0L) return SkipDbAnswer.ConfirmedNone
        val match = when (segment.optString("match", "")) {
            "exact" -> SkipDbMatch.EXACT
            "shifted" -> SkipDbMatch.SHIFTED
            "agnostic" -> SkipDbMatch.AGNOSTIC
            "out-of-range" -> SkipDbMatch.OUT_OF_RANGE
            else -> SkipDbMatch.UNKNOWN
        }
        return SkipDbAnswer.Found(
            times = IntroTimes(start, end),
            match = match,
            offsetMs = segment.millis("offset_ms") ?: 0L,
            confidence = segment.number("confidence")
        )
    }

    fun parseIntroDb(body: String): IntroDbSegments? {
        val root = parseObject(body) ?: return null
        if (!root.has("intro") && !root.optBoolean("no_intro", false)) return null
        val outroEnd = root.optJSONObject("outro")?.millisOrSeconds("end")
        // A scene after the credits: the start of the credits is no place to offer the next episode.
        val hasPostCredits = root.optJSONObject("post_credits") != null
        return IntroDbSegments(
            intro = introDbSegment(root, "intro", outroEnd) ?: return null,
            outro = introDbSegment(root, "outro", outroEnd).takeUnless { hasPostCredits } ?: IntroDbAnswer.Unknown
        )
    }

    /** Null when the segment is malformed. */
    private fun introDbSegment(root: JSONObject, name: String, outroEndMs: Long?): IntroDbAnswer? {
        if (root.optBoolean("no_$name", false)) return IntroDbAnswer.ConfirmedNone
        val segment = root.optJSONObject(name) ?: return IntroDbAnswer.Unknown
        val start = segment.millisOrSeconds("start") ?: return null
        val end = segment.millisOrSeconds("end") ?: return null
        return IntroDbAnswer.Found(IntroTimes(start, end), segment.number("submission_count")?.toInt() ?: 0, outroEndMs)
    }

    private fun parseObject(body: String): JSONObject? =
        try {
            JSONObject(body)
        } catch (e: Exception) {
            null
        }

    /** A finite number, also when sent as a string ("61000"); anything else is null. */
    private fun JSONObject.number(key: String): Double? {
        val value = opt(key)
        val number = when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }
        return number?.takeIf { it.isFinite() }
    }

    private fun JSONObject.millis(key: String): Long? = number(key)?.let { Math.round(it) }

    /** IntroDB gives both `<name>_ms` and `<name>_sec`; milliseconds win. */
    private fun JSONObject.millisOrSeconds(name: String): Long? =
        millis("${name}_ms") ?: number("${name}_sec")?.let { Math.round(it * 1000) }
}
