package com.drivecinema.app.core.skipintro

import com.drivecinema.app.core.player.PlaybackProgressRules
import kotlin.math.abs

/** What the lookup concluded for the intro, or the end credits, of one episode copy. */
sealed interface SkipIntroOutcome {
    data class Found(val times: IntroTimes, val source: IntroSource) : SkipIntroOutcome
    data object ConfirmedNone : SkipIntroOutcome
    data object Unknown : SkipIntroOutcome
}

/**
 * The merge and validation rules of `docs/design/o0-skip-intro.md` §5, as pure functions. SkipDB is asked first;
 * IntroDB only when SkipDB has no usable answer (D5, user 2026-10-26). Each service returns at most one intro per
 * episode, and the first one timed on a file of our length wins. Without one, times from another cut can still do
 * (FEAT-023): see [introFromAnotherCut] and [outroFromAnotherCut].
 */
object SkipIntroRules {
    const val MIN_INTRO_MS = 5_000L
    const val MAX_INTRO_MS = 300_000L
    const val EXACT_MIN_CONFIDENCE = 0.5
    const val SHIFTED_MIN_CONFIDENCE = 0.7
    const val SHIFTED_MAX_OFFSET_MS = 15_000L

    /** IntroDB has no length matching: its times are used only when its end credits end where our file ends. */
    const val SAME_CUT_TOLERANCE_MS = 2_000L

    const val MIN_OUTRO_MS = 5_000L
    const val MAX_OUTRO_MS = 900_000L
    const val MIN_OUTRO_FILE_MS = 5 * 60_000L
    /** The credits start in the last 40 % of the file. */
    const val OUTRO_FLOOR_RATIO = 0.60
    /** How far past the end of the file the credits may be said to end. */
    const val OUTRO_END_SLACK_MS = 2_000L
    /** More than this after the credits is a scene, which the next episode must not cut off. */
    const val MAX_AFTER_OUTRO_MS = 15_000L
    /** A preview that starts this soon after the credits belongs to them. */
    const val PREVIEW_GAP_MS = 5_000L
    /** IntroDB's credits must end this close to our end: the same cut, and no scene after them. */
    const val INTRODB_OUTRO_TOLERANCE_MS = 5_000L

    /** Two services' intro ends this close are the same intro: most differ by about 1 s (FEAT-023). */
    const val AGREEMENT_TOLERANCE_MS = 3_000L
    /** An intro that starts this early has nothing before it that another cut could lack. */
    const val STARTS_AT_ZERO_MS = 2_000L

    /** 0 ≤ start < end ≤ file length, 5–300 s long, ending in the first half of the file. */
    fun isPlausible(times: IntroTimes, fileLengthMs: Long): Boolean {
        val length = times.endMs - times.startMs
        return fileLengthMs > 0 &&
            times.startMs >= 0 &&
            times.endMs <= fileLengthMs &&
            length in MIN_INTRO_MS..MAX_INTRO_MS &&
            times.endMs <= fileLengthMs / 2
    }

    /** Long enough, late enough, and nothing but a [preview] or a few seconds after it: no scene would be cut off. */
    fun isPlausibleOutro(times: IntroTimes, fileLengthMs: Long, preview: IntroTimes? = null): Boolean {
        val end = minOf(times.endMs, fileLengthMs)
        val effectiveEnd = if (preview != null && preview.startMs in times.startMs..end + PREVIEW_GAP_MS) maxOf(end, preview.endMs) else end
        return fileLengthMs >= MIN_OUTRO_FILE_MS &&
            times.startMs >= (fileLengthMs * OUTRO_FLOOR_RATIO).toLong() &&
            times.endMs <= fileLengthMs + OUTRO_END_SLACK_MS &&
            end - times.startMs in MIN_OUTRO_MS..MAX_OUTRO_MS &&
            fileLengthMs - effectiveEnd <= MAX_AFTER_OUTRO_MS
    }

    /** SkipDB's times when they are for this file (`exact`, or a small `shifted`) and confident enough. */
    fun usableSkipDb(answer: SkipDbAnswer?, fileLengthMs: Long): IntroTimes? =
        matchingSkipDb(answer)?.takeIf { isPlausible(it, fileLengthMs) }

    /** The same for the end credits. */
    fun usableSkipDbOutro(answer: SkipDbSegments?, fileLengthMs: Long): IntroTimes? =
        matchingSkipDb(answer?.outro)?.takeIf { isPlausibleOutro(it, fileLengthMs, answer?.preview) }

    private fun matchingSkipDb(answer: SkipDbAnswer?): IntroTimes? {
        val found = answer as? SkipDbAnswer.Found ?: return null
        val confidence = found.confidence ?: return null
        val matches = when (found.match) {
            SkipDbMatch.EXACT -> confidence >= EXACT_MIN_CONFIDENCE
            SkipDbMatch.SHIFTED ->
                confidence >= SHIFTED_MIN_CONFIDENCE && abs(found.offsetMs) <= SHIFTED_MAX_OFFSET_MS
            // A different cut (out-of-range) or no comparison at all: the button could be in the wrong place.
            SkipDbMatch.AGNOSTIC, SkipDbMatch.OUT_OF_RANGE, SkipDbMatch.UNKNOWN -> false
        }
        return found.times.takeIf { matches }
    }

    /** IntroDB's times when at least one person timed them on a file of our length (its outro ends at our end). */
    fun usableIntroDb(answer: IntroDbAnswer?, fileLengthMs: Long): IntroTimes? {
        val found = answer as? IntroDbAnswer.Found ?: return null
        val outroEnd = found.outroEndMs ?: return null
        val sameCut = abs(outroEnd - fileLengthMs) <= SAME_CUT_TOLERANCE_MS
        return found.times.takeIf { found.submissionCount >= 1 && sameCut && isPlausible(it, fileLengthMs) }
    }

    /** IntroDB's end credits when somebody timed them and they end where our file ends. */
    fun usableIntroDbOutro(answer: IntroDbAnswer?, fileLengthMs: Long): IntroTimes? {
        val found = answer as? IntroDbAnswer.Found ?: return null
        return found.times.takeIf {
            found.submissionCount >= 1 && abs(it.endMs - fileLengthMs) <= INTRODB_OUTRO_TOLERANCE_MS &&
                isPlausibleOutro(it.copy(endMs = minOf(it.endMs, fileLengthMs)), fileLengthMs)
        }
    }

    /** SkipDB's times as they were sent in: for another length, or for an unknown one. `shifted` times were moved, so they don't count. */
    private fun otherCutSkipDb(answer: SkipDbAnswer?): SkipDbAnswer.Found? = (answer as? SkipDbAnswer.Found)?.takeIf {
        (it.match == SkipDbMatch.OUT_OF_RANGE || it.match == SkipDbMatch.AGNOSTIC) && (it.confidence ?: 0.0) >= EXACT_MIN_CONFIDENCE
    }

    /**
     * An intro timed on another cut, when both services agree on where it ends. Both can be from the same cut, so
     * agreeing is not enough: when our file is the shorter one, a recap may be missing before the intro, and the skip would
     * land in the story. Then only an intro at the very start is used. The earlier end wins: too early skips no story.
     */
    private fun introFromAnotherCut(skipDb: SkipDbAnswer?, introDb: IntroDbAnswer?, fileLengthMs: Long): SkipIntroOutcome.Found? {
        val first = otherCutSkipDb(skipDb)?.takeIf { isPlausible(it.times, fileLengthMs) } ?: return null
        val second = (introDb as? IntroDbAnswer.Found)
            ?.takeIf { it.submissionCount >= 1 && isPlausible(it.times, fileLengthMs) } ?: return null
        if (abs(first.times.endMs - second.times.endMs) > AGREEMENT_TOLERANCE_MS) return null
        val cutLengths = listOfNotNull(
            second.outroEndMs,
            (fileLengthMs - first.offsetMs).takeIf { first.match == SkipDbMatch.OUT_OF_RANGE }
        )
        val oursIsNotShorter = cutLengths.isNotEmpty() && cutLengths.all { it <= fileLengthMs + SAME_CUT_TOLERANCE_MS }
        val startsAtZero = maxOf(first.times.startMs, second.times.startMs) <= STARTS_AT_ZERO_MS
        if (!oursIsNotShorter && !startsAtZero) return null
        return if (first.times.endMs < second.times.endMs) SkipIntroOutcome.Found(first.times, IntroSource.SKIPDB)
        else SkipIntroOutcome.Found(second.times, IntroSource.INTRODB)
    }

    /**
     * Credits timed on another cut that reach our end or go past it. One service is enough: what our shorter file lacks
     * can only make the real credits start earlier, so the button comes on time or late, never in the story. The later start wins.
     * Credits that end before our end are not used: what follows them may be a scene.
     */
    private fun outroFromAnotherCut(skipDb: SkipDbAnswer?, introDb: IntroDbAnswer?, fileLengthMs: Long): SkipIntroOutcome.Found? =
        listOfNotNull(
            otherCutSkipDb(skipDb)?.let { SkipIntroOutcome.Found(it.times, IntroSource.SKIPDB) },
            (introDb as? IntroDbAnswer.Found)?.takeIf { it.submissionCount >= 1 }
                ?.let { SkipIntroOutcome.Found(it.times, IntroSource.INTRODB) }
        )
            .filter { it.times.endMs >= fileLengthMs - INTRODB_OUTRO_TOLERANCE_MS }
            .map { it.copy(times = it.times.copy(endMs = minOf(it.times.endMs, fileLengthMs))) }
            .filter { isPlausibleOutro(it.times, fileLengthMs) }
            .maxByOrNull { it.times.startMs }

    /** Whether IntroDB should be asked for the intro after SkipDB's answer ([skipDb] null = SkipDB failed). */
    fun needsIntroDb(skipDb: SkipDbAnswer?, fileLengthMs: Long): Boolean =
        skipDb !is SkipDbAnswer.ConfirmedNone && usableSkipDb(skipDb, fileLengthMs) == null

    /** The same for the end credits. */
    fun needsIntroDbOutro(skipDb: SkipDbSegments?, fileLengthMs: Long): Boolean =
        skipDb?.outro !is SkipDbAnswer.ConfirmedNone && usableSkipDbOutro(skipDb, fileLengthMs) == null

    /**
     * The outcome from both answers; null for a service means it failed or was not asked. Unknown also covers
     * "data exists, but not usable for this file".
     */
    fun decide(skipDb: SkipDbAnswer?, introDb: IntroDbAnswer?, fileLengthMs: Long): SkipIntroOutcome =
        merge(skipDb, usableSkipDb(skipDb, fileLengthMs), introDb, usableIntroDb(introDb, fileLengthMs)) {
            introFromAnotherCut(skipDb, introDb, fileLengthMs)
        }

    /** The same for the end credits, on their own: an episode can have SkipDB's intro and IntroDB's credits. */
    fun decideOutro(skipDb: SkipDbSegments?, introDb: IntroDbSegments?, fileLengthMs: Long): SkipIntroOutcome =
        merge(skipDb?.outro, usableSkipDbOutro(skipDb, fileLengthMs), introDb?.outro, usableIntroDbOutro(introDb?.outro, fileLengthMs)) {
            outroFromAnotherCut(skipDb?.outro, introDb?.outro, fileLengthMs)
        }

    private fun merge(
        skipDb: SkipDbAnswer?,
        skipDbTimes: IntroTimes?,
        introDb: IntroDbAnswer?,
        introDbTimes: IntroTimes?,
        fromAnotherCut: () -> SkipIntroOutcome.Found?
    ): SkipIntroOutcome = when {
        skipDbTimes != null -> SkipIntroOutcome.Found(skipDbTimes, IntroSource.SKIPDB)
        skipDb is SkipDbAnswer.ConfirmedNone -> SkipIntroOutcome.ConfirmedNone
        introDbTimes != null -> SkipIntroOutcome.Found(introDbTimes, IntroSource.INTRODB)
        introDb is IntroDbAnswer.ConfirmedNone -> SkipIntroOutcome.ConfirmedNone
        else -> fromAnotherCut() ?: SkipIntroOutcome.Unknown
    }
}

/** When the "Skip intro" button shows and where it seeks (O.2 and O.3 draw it). */
object SkipIntroWindow {
    /** The button goes away this long before the intro ends: a skip of under a second isn't worth a press. */
    const val END_MARGIN_MS = 1_000L

    fun isVisible(intro: IntroTimes, positionMs: Long, dismissed: Boolean = false): Boolean =
        !dismissed && positionMs >= intro.startMs && positionMs < intro.endMs - END_MARGIN_MS

    fun seekTarget(intro: IntroTimes): Long = intro.endMs
}

/** FEAT-018: when the player offers the next episode over the running credits. It never moves on by itself. */
object NextEpisodeWindow {
    /** Without known credits, only this close to the end: the watched rule's 90 % is minutes too early on a long episode. */
    const val FALLBACK_REMAINING_MS = 45_000L
    const val FALLBACK_MIN_DURATION_MS = 2 * 60_000L

    fun isVisible(outro: IntroTimes?, positionMs: Long, durationMs: Long, dismissed: Boolean = false): Boolean =
        !dismissed && positionMs < durationMs &&
            (if (outro != null) positionMs >= outro.startMs else isFallbackVisible(positionMs, durationMs))

    private fun isFallbackVisible(positionMs: Long, durationMs: Long): Boolean =
        durationMs >= FALLBACK_MIN_DURATION_MS &&
            positionMs.toFloat() / durationMs >= PlaybackProgressRules.COMPLETION_THRESHOLD_RATIO &&
            durationMs - positionMs <= FALLBACK_REMAINING_MS
}
