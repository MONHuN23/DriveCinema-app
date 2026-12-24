package com.drivecinema.app.core.skipintro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The decision table of `docs/design/o0-skip-intro.md` §5; the cases named after shows use the O.0 spike's numbers. */
class SkipIntroRulesTest {

    private fun skip(start: Long, end: Long, match: SkipDbMatch, confidence: Double? = 0.9, offset: Long = 0) =
        SkipDbAnswer.Found(IntroTimes(start, end), match, offset, confidence)

    private fun intro(start: Long, end: Long, outroEnd: Long?, count: Int = 1) =
        IntroDbAnswer.Found(IntroTimes(start, end), count, outroEnd)

    @Test
    fun westworldExactSkipDbWins() {
        val outcome = SkipIntroRules.decide(skip(0, 101_400, SkipDbMatch.EXACT), null, 3_515_469)
        assertEquals(SkipIntroOutcome.Found(IntroTimes(0, 101_400), IntroSource.SKIPDB), outcome)
        assertFalse(SkipIntroRules.needsIntroDb(skip(0, 101_400, SkipDbMatch.EXACT), 3_515_469))
    }

    @Test
    fun familyGuyOutOfRangeFallsBackToIntroDbWithTheSameCut() {
        val skipDb = skip(0, 31_000, SkipDbMatch.OUT_OF_RANGE, 0.6, -48_100)
        assertTrue(SkipIntroRules.needsIntroDb(skipDb, 1_298_003))
        val outcome = SkipIntroRules.decide(skipDb, intro(0, 40_000, outroEnd = 1_298_000), 1_298_003)
        assertEquals(SkipIntroOutcome.Found(IntroTimes(0, 40_000), IntroSource.INTRODB), outcome)
    }

    @Test
    fun introDbWithoutAnOutroIsNotTrustedAlone() {
        val outcome = SkipIntroRules.decide(SkipDbAnswer.Unknown, intro(0, 30_000, outroEnd = null), 1_298_016)
        assertEquals(SkipIntroOutcome.Unknown, outcome)
    }

    @Test
    fun anIntroAtTheStartIsUsedWhenBothServicesAgree() {
        // Family Guy S21E1: both were timed on another cut, or on an unknown one. The earlier end is used.
        val length = 1_298_016L
        fun decide(introDbEnd: Long, skipDbEnd: Long = 31_000, confidence: Double = 0.6, count: Int = 1) = SkipIntroRules.decide(
            skip(0, skipDbEnd, SkipDbMatch.OUT_OF_RANGE, confidence, -58_100), intro(0, introDbEnd, outroEnd = null, count = count), length
        )
        assertEquals(SkipIntroOutcome.Found(IntroTimes(0, 30_000), IntroSource.INTRODB), decide(30_000))
        assertEquals(SkipIntroOutcome.Found(IntroTimes(0, 31_000), IntroSource.SKIPDB), decide(34_000))
        assertEquals("3 s is the limit", SkipIntroOutcome.Unknown, decide(34_001))
        assertEquals(SkipIntroOutcome.Unknown, decide(30_000, confidence = 0.49))
        assertEquals(SkipIntroOutcome.Unknown, decide(30_000, count = 0))
    }

    @Test
    fun aLaterIntroFromAnotherCutNeedsAFileThatIsNotShorter() {
        // Reacher S1E3: our file is 60 s longer than the one both were timed on.
        assertEquals(
            SkipIntroOutcome.Found(IntroTimes(142_800, 156_100), IntroSource.SKIPDB),
            SkipIntroRules.decide(skip(142_800, 156_100, SkipDbMatch.OUT_OF_RANGE, 0.6, 59_500), intro(144_000, 157_000, 2_789_000), 2_849_000)
        )
        // Succession S2E3: both agree, but the shorter file lacks a minute before the intro.
        assertEquals(
            SkipIntroOutcome.Unknown,
            SkipIntroRules.decide(skip(195_000, 290_000, SkipDbMatch.OUT_OF_RANGE, 0.6, -98_000), intro(195_700, 290_700, 3_640_000), 3_576_000)
        )
        // Jujutsu Kaisen S1E9: SkipDB doesn't know its file's length, IntroDB's credits end before ours.
        val agnostic = skip(277_100, 367_000, SkipDbMatch.AGNOSTIC, 0.75)
        assertEquals(
            SkipIntroOutcome.Found(IntroTimes(276_000, 365_900), IntroSource.INTRODB),
            SkipIntroRules.decide(agnostic, intro(276_000, 365_900, 1_397_000), 1_437_000)
        )
        assertEquals("no length known", SkipIntroOutcome.Unknown, SkipIntroRules.decide(agnostic, intro(276_000, 365_900, null), 1_437_000))
    }

    @Test
    fun introDbFromAnotherCutIsNotTrusted() {
        val outcome = SkipIntroRules.decide(SkipDbAnswer.Unknown, intro(0, 27_000, outroEnd = 2_366_000), 2_361_942)
        assertEquals(SkipIntroOutcome.Unknown, outcome)
    }

    @Test
    fun tedUnknownInSkipDbUsesIntroDb() {
        val outcome = SkipIntroRules.decide(SkipDbAnswer.Unknown, intro(0, 27_000, outroEnd = 2_362_000), 2_361_942)
        assertEquals(SkipIntroOutcome.Found(IntroTimes(0, 27_000), IntroSource.INTRODB), outcome)
    }

    @Test
    fun invincibleConfirmedNoneInIntroDb() {
        val outcome = SkipIntroRules.decide(
            skip(0, 10_400, SkipDbMatch.OUT_OF_RANGE, 0.6, 192_200), IntroDbAnswer.ConfirmedNone, 3_042_791
        )
        assertEquals(SkipIntroOutcome.ConfirmedNone, outcome)
    }

    @Test
    fun skipDbConfirmedNoneStopsWithoutIntroDb() {
        assertFalse(SkipIntroRules.needsIntroDb(SkipDbAnswer.ConfirmedNone, 1_298_088))
        assertEquals(SkipIntroOutcome.ConfirmedNone, SkipIntroRules.decide(SkipDbAnswer.ConfirmedNone, null, 1_298_088))
    }

    @Test
    fun skipDbFailureAsksIntroDb() {
        assertTrue(SkipIntroRules.needsIntroDb(null, 2_361_942))
        assertEquals(SkipIntroOutcome.Unknown, SkipIntroRules.decide(null, null, 2_361_942))
    }

    @Test
    fun shiftedNeedsMoreConfidenceAndASmallOffset() {
        val length = 2_820_000L
        assertEquals(IntroTimes(61_000, 91_000),
            SkipIntroRules.usableSkipDb(skip(61_000, 91_000, SkipDbMatch.SHIFTED, 0.7, -14_000), length))
        assertNull(SkipIntroRules.usableSkipDb(skip(61_000, 91_000, SkipDbMatch.SHIFTED, 0.69, -1_000), length))
        assertNull(SkipIntroRules.usableSkipDb(skip(61_000, 91_000, SkipDbMatch.SHIFTED, 0.9, 15_001), length))
    }

    @Test
    fun exactNeedsHalfConfidenceAndAgnosticIsNeverUsed() {
        val length = 2_820_000L
        assertEquals(IntroTimes(61_000, 91_000), SkipIntroRules.usableSkipDb(skip(61_000, 91_000, SkipDbMatch.EXACT, 0.5), length))
        assertNull(SkipIntroRules.usableSkipDb(skip(61_000, 91_000, SkipDbMatch.EXACT, 0.49), length))
        assertNull(SkipIntroRules.usableSkipDb(skip(61_000, 91_000, SkipDbMatch.EXACT, null), length))
        assertNull(SkipIntroRules.usableSkipDb(skip(61_000, 91_000, SkipDbMatch.AGNOSTIC, 1.0), length))
        assertNull(SkipIntroRules.usableSkipDb(skip(61_000, 91_000, SkipDbMatch.UNKNOWN, 1.0), length))
    }

    @Test
    fun validationRejectsImplausibleTimes() {
        val length = 1_300_000L
        assertTrue(SkipIntroRules.isPlausible(IntroTimes(0, 5_000), length))
        assertTrue(SkipIntroRules.isPlausible(IntroTimes(0, 300_000), length))
        assertFalse("inverted", SkipIntroRules.isPlausible(IntroTimes(90_000, 60_000), length))
        assertFalse("too short", SkipIntroRules.isPlausible(IntroTimes(0, 4_999), length))
        assertFalse("too long", SkipIntroRules.isPlausible(IntroTimes(0, 300_001), length))
        assertFalse("negative start", SkipIntroRules.isPlausible(IntroTimes(-1_000, 30_000), length))
        assertFalse("past the end", SkipIntroRules.isPlausible(IntroTimes(1_290_000, 1_310_000), length))
        assertFalse("second half", SkipIntroRules.isPlausible(IntroTimes(600_000, 660_000), length))
        assertFalse("no length", SkipIntroRules.isPlausible(IntroTimes(0, 30_000), 0))
    }

    @Test
    fun invalidSkipDbTimesFallBackToIntroDb() {
        val skipDb = skip(90_000, 60_000, SkipDbMatch.EXACT)
        assertTrue(SkipIntroRules.needsIntroDb(skipDb, 2_361_942))
    }

    @Test
    fun windowShowsFromTheStartUntilOneSecondBeforeTheEnd() {
        val intro = IntroTimes(129_400, 192_900)
        assertFalse(SkipIntroWindow.isVisible(intro, 129_399))
        assertTrue(SkipIntroWindow.isVisible(intro, 129_400))
        assertTrue(SkipIntroWindow.isVisible(intro, 191_899))
        assertFalse(SkipIntroWindow.isVisible(intro, 191_900))
        assertFalse("hidden with Back", SkipIntroWindow.isVisible(intro, 150_000, dismissed = true))
        assertEquals(192_900, SkipIntroWindow.seekTarget(intro))
    }

    private fun outro(start: Long, end: Long, match: SkipDbMatch = SkipDbMatch.EXACT, preview: IntroTimes? = null) =
        SkipDbSegments(SkipDbAnswer.Unknown, skip(start, end, match), preview)

    @Test
    fun creditsUpToTheEndAreUsed() {
        val length = 3_515_469L
        // Westworld S1E2 as SkipDB answers it: the end is 131 ms past our file's.
        assertEquals(IntroTimes(3_445_600, 3_515_600), SkipIntroRules.usableSkipDbOutro(outro(3_445_600, 3_515_600), length))
        assertNull("another cut", SkipIntroRules.usableSkipDbOutro(outro(3_445_600, 3_515_600, SkipDbMatch.OUT_OF_RANGE), length))
        assertFalse("past the end", SkipIntroRules.isPlausibleOutro(IntroTimes(3_445_600, 3_517_470), length))
        assertFalse("too early", SkipIntroRules.isPlausibleOutro(IntroTimes(2_000_000, length), length))
        assertFalse("too short", SkipIntroRules.isPlausibleOutro(IntroTimes(length - 4_999, length), length))
        assertFalse("too long", SkipIntroRules.isPlausibleOutro(IntroTimes(2_600_000, length), length))
        assertFalse("a clip", SkipIntroRules.isPlausibleOutro(IntroTimes(250_000, 299_999), 299_999))
    }

    @Test
    fun aSceneAfterTheCreditsKeepsTheButtonAwayButAPreviewDoesNot() {
        val length = 1_440_000L
        assertTrue(SkipIntroRules.isPlausibleOutro(IntroTimes(1_300_000, length - 15_000), length))
        assertFalse(SkipIntroRules.isPlausibleOutro(IntroTimes(1_300_000, length - 15_001), length))
        val credits = IntroTimes(1_300_000, 1_390_000)
        assertNull(SkipIntroRules.usableSkipDbOutro(outro(credits.startMs, credits.endMs), length))
        assertEquals(credits, SkipIntroRules.usableSkipDbOutro(outro(credits.startMs, credits.endMs, preview = IntroTimes(1_395_000, 1_430_000)), length))
        assertNull("a scene between them",
            SkipIntroRules.usableSkipDbOutro(outro(credits.startMs, credits.endMs, preview = IntroTimes(1_395_001, 1_430_000)), length))
    }

    @Test
    fun introDbCreditsNeedACountAndOurEnd() {
        val length = 2_361_942L
        val credits = IntroTimes(2_291_000, 2_362_000)
        assertEquals(credits, SkipIntroRules.usableIntroDbOutro(intro(credits.startMs, credits.endMs, credits.endMs), length))
        assertNull(SkipIntroRules.usableIntroDbOutro(intro(credits.startMs, credits.endMs, credits.endMs, count = 0), length))
        assertNull(SkipIntroRules.usableIntroDbOutro(intro(credits.startMs, length - 5_001, null), length))
    }

    @Test
    fun creditsFromALongerCutAreUsedUpToOurEnd() {
        // Family Guy S21E7: only SkipDB has the credits, from a file 60 s longer.
        val length = 1_298_003L
        val skipDb = SkipDbSegments(SkipDbAnswer.Unknown, skip(1_261_000, 1_358_100, SkipDbMatch.OUT_OF_RANGE, 0.6, -60_100))
        val found = SkipIntroOutcome.Found(IntroTimes(1_261_000, length), IntroSource.SKIPDB)
        assertEquals(found, SkipIntroRules.decideOutro(skipDb, null, length))
        assertTrue("the same cut in IntroDB is still better", SkipIntroRules.needsIntroDbOutro(skipDb, length))

        fun introDb(start: Long, end: Long) = IntroDbSegments(IntroDbAnswer.Unknown, intro(start, end, end))
        assertEquals("the same cut", SkipIntroOutcome.Found(IntroTimes(1_259_000, 1_298_110), IntroSource.INTRODB),
            SkipIntroRules.decideOutro(skipDb, introDb(1_259_000, 1_298_110), length))
        assertEquals("the later start", SkipIntroOutcome.Found(IntroTimes(1_264_000, length), IntroSource.INTRODB),
            SkipIntroRules.decideOutro(skipDb, introDb(1_264_000, 1_330_000), length))
        assertEquals("S21E1: IntroDB's end before ours", found, SkipIntroRules.decideOutro(skipDb, introDb(1_209_716, 1_244_864), length))
        assertEquals("they start after our end", SkipIntroOutcome.Unknown, SkipIntroRules.decideOutro(skipDb, null, 1_220_000))
    }

    @Test
    fun creditsFromAnotherCutThatEndBeforeOursAreNotUsed() {
        // Jujutsu Kaisen S1E9: both agree, but a scene follows the credits.
        val skipDb = SkipDbSegments(SkipDbAnswer.Unknown, skip(1_306_100, 1_396_100, SkipDbMatch.AGNOSTIC, 0.75))
        val introDb = IntroDbSegments(IntroDbAnswer.Unknown, intro(1_306_000, 1_397_000, 1_397_000))
        assertEquals(SkipIntroOutcome.Unknown, SkipIntroRules.decideOutro(skipDb, introDb, 1_437_000))
    }

    @Test
    fun introAndCreditsAreDecidedOnTheirOwn() {
        val length = 2_361_942L
        val skipDb = SkipDbSegments(skip(1_000, 28_000, SkipDbMatch.EXACT))
        val introDb = IntroDbSegments(IntroDbAnswer.Unknown, intro(2_291_000, 2_362_000, 2_362_000))
        assertFalse(SkipIntroRules.needsIntroDb(skipDb.intro, length))
        assertTrue(SkipIntroRules.needsIntroDbOutro(skipDb, length))
        assertEquals(SkipIntroOutcome.Found(IntroTimes(2_291_000, 2_362_000), IntroSource.INTRODB), SkipIntroRules.decideOutro(skipDb, introDb, length))
        assertFalse(SkipIntroRules.needsIntroDbOutro(SkipDbSegments(SkipDbAnswer.Unknown, SkipDbAnswer.ConfirmedNone), length))
    }

    @Test
    fun theNextEpisodeIsOfferedFromTheCreditsOn() {
        val credits = IntroTimes(1_300_000, 1_430_000)
        assertFalse(NextEpisodeWindow.isVisible(credits, 1_299_999, 1_440_000))
        assertTrue(NextEpisodeWindow.isVisible(credits, 1_300_000, 1_440_000))
        assertTrue("until the end", NextEpisodeWindow.isVisible(credits, 1_439_999, 1_440_000))
        assertFalse(NextEpisodeWindow.isVisible(credits, 1_440_000, 1_440_000))
        assertFalse("hidden with Back", NextEpisodeWindow.isVisible(credits, 1_400_000, 1_440_000, dismissed = true))
        val short = IntroTimes(1_261_000, 1_298_000)
        assertFalse("known credits win over the last 45 seconds", NextEpisodeWindow.isVisible(short, 1_260_999, 1_298_000))
        assertTrue(NextEpisodeWindow.isVisible(short, 1_261_000, 1_298_000))
    }

    @Test
    fun withoutCreditsTimesItIsOfferedInTheLast45Seconds() {
        fun visible(positionMs: Long, durationMs: Long) = NextEpisodeWindow.isVisible(null, positionMs, durationMs)
        assertFalse("90 % of an hour is still the story", visible(54 * 60_000L, 60 * 60_000L))
        assertFalse(visible(60 * 60_000L - 45_001, 60 * 60_000L))
        assertTrue(visible(60 * 60_000L - 45_000, 60 * 60_000L))
        assertFalse("a short episode needs its 90 %", visible(200_000, 240_000))
        assertTrue(visible(216_000, 240_000))
        assertFalse("a clip", visible(115_000, 119_000))
        assertFalse("length not known yet", visible(0, 0))
        assertFalse(visible(5_000, Long.MIN_VALUE + 1))
    }
}
