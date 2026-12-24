package com.drivecinema.app.core.metadata

import com.drivecinema.app.core.metadata.MatchEvidence.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * FEAT-024: the 30 made-up names of docs/research/episode-identification.md §3 (their numbers are in the comments) and
 * Boss's real "Jujutsu Kaisen/Season 02" folder.
 */
class EpisodeIdentifierTest {

    private fun season(number: Int, start: String, vararg titles: String) = FakeTmdb.Season(number, "Season $number", titles.mapIndexed { i, title ->
        TmdbEpisode(number, i + 1, title, runtimeSeconds = 47 * 60, airDate = LocalDate.parse(start).plusWeeks(i.toLong()).toString())
    })

    private fun titled(size: Int, prefix: String, vararg known: Pair<Int, String>) =
        Array(size) { i -> known.toMap()[i + 1] ?: "$prefix ${WORDS[i]}" }

    private val breakingBad = FakeTmdb.Show(
        1, "Breaking Bad", "2008-01-20", animated = false,
        seasons = listOf(
            season(0, "2009-02-17", "Good Cop Bad Cop", "Wedding Day"),
            season(1, "2008-01-20", *titled(7, "First", 1 to "Pilot", 5 to "Gray Matter")),
            season(2, "2009-03-08", *titled(13, "Second", 5 to "Breakage", 7 to "Negro y Azul")),
            season(3, "2010-03-21", *titled(13, "Third", 10 to "Fly")),
            season(5, "2012-07-15", *titled(16, "Fifth", 14 to "Ozymandias", 16 to "Felina"))
        ),
        hungarianName = "Totál Szívás",
        hungarian = mapOf((2 to 5) to "Törés", (3 to 2) to "A kék ég")
    )

    private val dailyShow = FakeTmdb.Show(
        2, "The Daily Show", "1996-07-22", animated = false,
        seasons = listOf(season(28, "2023-01-17", *titled(5, "Early")), season(29, "2024-02-29", *titled(5, "Late")))
    )

    private val tmdb = FakeTmdb.library().apply {
        shows.removeAll { it.name == "Breaking Bad" }
        shows += listOf(breakingBad, dailyShow)
    }

    @After
    fun tearDown() = tmdb.close()

    private fun file(path: String, minutes: Int? = null) = CandidateFile(
        id = path, name = path.substringAfterLast('/'), folder = path.substringBeforeLast('/', ""),
        seasonFolderName = path.substringBeforeLast('/', "").ifEmpty { null }, durationSeconds = minutes?.times(60)
    )

    private suspend fun identify(show: FakeTmdb.Show, files: List<CandidateFile>, options: IdentifyBatchOptions = IdentifyBatchOptions()) =
        EpisodeIdentifier(CachedTmdbEpisodeSource(tmdb.client)).identify(
            TmdbMetadata(show.id, show.name, null, null, null, null), files,
            options.copy(otherTitles = listOfNotNull(show.hungarianName))
        ).getOrThrow()

    private suspend fun one(path: String, show: FakeTmdb.Show = breakingBad, minutes: Int? = null, season: Int? = null) =
        identify(show, listOf(file(path, minutes)), IdentifyBatchOptions(season = season)).decisions.single()

    private fun assertAuto(decision: IdentificationDecision, target: String, vararg evidence: MatchEvidence) {
        val about = "${decision.file.id}: ${decision.evidence}"
        assertEquals(about, target, decision.target?.let { "${it.seasonFolder}/${it.fileName}" })
        assertTrue(about, decision.evidence.containsAll(evidence.toList()))
        assertTrue(about, decision.autoChecked)
    }

    private fun assertReview(decision: IdentificationDecision, target: String?, vararg evidence: MatchEvidence) {
        val about = "${decision.file.id}: ${decision.evidence}"
        assertEquals(about, target, decision.target?.let { "${it.seasonFolder}/${it.fileName}" })
        assertTrue(about, decision.evidence.containsAll(evidence.toList()))
        assertFalse(about, decision.autoChecked)
    }

    @Test
    fun numbersOfTheNameAndTheFolder() = runBlocking {
        // 1, 2, 3
        assertAuto(one("Breaking.Bad.S02E07.Negro.y.Azul.1080p.BluRay.x264-ROVERS.mkv"), "Season 02/Breaking Bad S02E07.mkv", PARSED_SEASON_EPISODE, EXACT_TITLE_EN)
        assertAuto(one("Season 02/07.mkv"), "Season 02/Breaking Bad S02E07.mkv", FOLDER_SEASON, FOLDER_CONSENSUS)
        val hundreds = identify(breakingBad, listOf("Season 01/101.mkv", "Season 01/102.mkv", "Season 01/103.mkv").map { file(it) }).decisions
        hundreds.forEachIndexed { i, it -> assertAuto(it, "Season 01/Breaking Bad S01E0${i + 1}.mkv", FOLDER_CONSENSUS) }
        // 4, 5, 6
        assertAuto(one("S02E04.mkv"), "Season 02/Breaking Bad S02E04.mkv", PARSED_SEASON_EPISODE)
        assertAuto(one("Totál Szívás - 2. évad 5. rész [HUN][1080p].mkv"), "Season 02/Breaking Bad S02E05.mkv", PARSED_SEASON_EPISODE)
        assertAuto(one("2. évad/05 - Törés.mkv"), "Season 02/Breaking Bad S02E05.mkv", FOLDER_SEASON, EXACT_TITLE_HU)
    }

    @Test
    fun titlesAlone() = runBlocking {
        // 7, 8, 9: firm only when the length agrees too
        assertAuto(one("A kék ég.mkv", minutes = 47), "Season 03/Breaking Bad S03E02.mkv", EXACT_TITLE_HU, RUNTIME_CORROBORATED)
        assertReview(one("A kék ég.mkv"), "Season 03/Breaking Bad S03E02.mkv", EXACT_TITLE_HU)
        assertAuto(one("Ozymandias.mkv", minutes = 48), "Season 05/Breaking Bad S05E14.mkv", EXACT_TITLE_EN)
        assertAuto(one("Ozymandias (HUNSUB 720p).mp4", minutes = 46), "Season 05/Breaking Bad S05E14.mp4", EXACT_TITLE_EN)
        assertAuto(one("Season 05/Ozymandias.mkv"), "Season 05/Breaking Bad S05E14.mkv", FOLDER_SEASON, EXACT_TITLE_EN)
        // 10, 11, 12
        assertReview(one("felina_v2_final.mkv", minutes = 47), "Season 05/Breaking Bad S05E16.mkv", FUZZY_TITLE)
        for (name in listOf("Törés - 720p HUN.mkv", "Tores.mkv")) assertAuto(one(name, minutes = 47), "Season 02/Breaking Bad S02E05.mkv", EXACT_TITLE_HU)
        assertReview(one("Flyy.mkv", minutes = 47), "Season 03/Breaking Bad S03E10.mkv", FUZZY_TITLE)
        assertReview(one("Fly.mkv", minutes = 47), "Season 03/Breaking Bad S03E10.mkv", EXACT_TITLE_EN)
        assertReview(one("Season 01/Ozymandias.mkv"), "Season 05/Breaking Bad S05E14.mkv", SEASON_CONFLICT)
        assertReview(one("Breaking Bad S01E03 Ozymandias.mkv"), "Season 01/Breaking Bad S01E03.mkv", TITLE_CONFLICT)
        assertReview(one("Breaking Bad S02E03 Negro y Azul.mkv"), "Season 02/Breaking Bad S02E03.mkv", TITLE_CONFLICT)
        assertReview(one("Breaking Bad S02E77 Negro y Azul.mkv"), "Season 02/Breaking Bad S02E07.mkv", TITLE_CONFLICT)
    }

    private suspend fun withClues(path: String, minutes: Int? = null, change: CandidateFile.() -> CandidateFile) =
        identify(breakingBad, listOf(file(path, minutes).change())).decisions.single()

    @Test
    fun aMeaninglessNameWithATitleInTheHeader() = runBlocking {
        // 27
        fun title(title: String) = ContainerInfo(title = title)
        assertAuto(withClues("VID_0001.mkv", 47) { copy(container = title("Gray Matter")) }, "Season 01/Breaking Bad S01E05.mkv", CONTAINER_TAG, EXACT_TITLE_EN, RUNTIME_CORROBORATED)
        assertReview(withClues("VID_0001.mkv") { copy(container = title("Gray Matter")) }, "Season 01/Breaking Bad S01E05.mkv", CONTAINER_TAG)
        assertReview(withClues("a7f9c2d1.mp4", 90) { copy(container = title("Törés")) }, "Season 02/Breaking Bad S02E05.mp4", CONTAINER_TAG, RUNTIME_CONFLICT)
        // The folder's season is known and the title is in it; "0001" isn't episode 1.
        assertAuto(withClues("Season 01/VID_0001.mkv") { copy(container = title("Gray Matter")) }, "Season 01/Breaking Bad S01E05.mkv", FOLDER_SEASON)
        assertReview(withClues("Season 02/VID_0001.mkv") { copy(container = title("Gray Matter")) }, "Season 01/Breaking Bad S01E05.mkv", SEASON_CONFLICT)
        // Numbers, in their own fields or in a release's name: only a suggestion.
        assertReview(withClues("a7f9c2d1.mp4", 47) { copy(container = ContainerInfo(show = "Totál Szívás", season = 2, episode = 5)) }, "Season 02/Breaking Bad S02E05.mp4", CONTAINER_TAG)
        assertReview(withClues("a7f9c2d1.mkv", 47) { copy(container = title("Breaking.Bad.S02E05.1080p.WEB")) }, "Season 02/Breaking Bad S02E05.mkv", CONTAINER_TAG)
        // Another show's, or an encoder's advertisement.
        assertReview(withClues("a7f9c2d1.mkv", 47) { copy(container = ContainerInfo("Pilot", show = "Lost", season = 1, episode = 1)) }, null)
        assertReview(withClues("a7f9c2d1.mkv", 47) { copy(container = title("Dexter.S02E05.1080p")) }, null)
        assertReview(withClues("a7f9c2d1.mkv", 47) { copy(container = title("Encoded by somebody")) }, null)
    }

    /** "a7f9c2d1" was episode 1 of its season folder, ready to rename. */
    @Test
    fun randomCharactersAreNoEpisodeNumber() = runBlocking {
        for (name in listOf("a7f9c2d1", "550e8400-e29b-41d4-a716-446655440001")) {
            assertFalse(name, one("Season 01/$name.mkv").autoChecked)
            assertAuto(withClues("Season 01/$name.mkv") { copy(container = ContainerInfo("Gray Matter")) }, "Season 01/Breaking Bad S01E05.mkv", CONTAINER_TAG)
        }
        assertAuto(one("Season 01/e05.mkv"), "Season 01/Breaking Bad S01E05.mkv")
    }

    @Test
    fun aHeaderThatAgreesOrDoesNotWithTheName() = runBlocking {
        val name = "Breaking Bad S01E05.mkv"
        assertAuto(withClues(name) { copy(container = ContainerInfo("Gray Matter")) }, "Season 01/$name", PARSED_SEASON_EPISODE, CONTAINER_TAG)
        assertReview(withClues(name) { copy(container = ContainerInfo("Negro y Azul")) }, "Season 01/$name", CLUE_CONFLICT)
        assertAuto(withClues(name) { copy(container = ContainerInfo("Fly")) }, "Season 01/$name") // too short to prove anything
        assertAuto(withClues(name) { copy(container = ContainerInfo(name)) }, "Season 01/$name", CONTAINER_TAG)
        // The number fits the title's: that is the missing season.
        assertAuto(withClues("07.mkv", 47) { copy(container = ContainerInfo("Negro y Azul")) }, "Season 02/Breaking Bad S02E07.mkv", CONTAINER_TAG)
        assertReview(withClues("08.mkv", 47) { copy(container = ContainerInfo("Negro y Azul")) }, "Season 02/Breaking Bad S02E07.mkv", CLUE_CONFLICT)
    }

    @Test
    fun aHashIsOnlyASuggestionAndOnlyForThisShow() = runBlocking {
        // 28
        val name = "a7f9c2d1.mp4"
        val target = "Season 02/Breaking Bad S02E05.mp4"
        assertReview(withClues(name, 47) { copy(hashMatches = listOf(HashMatch(1, "Breaking Bad", 2, 5))) }, target, OPENSUBTITLES_HASH, RUNTIME_CORROBORATED)
        assertReview(withClues(name, 47) { copy(hashMatches = listOf(HashMatch(99, "Breaking Bad", 2, 5))) }, null)
        // Without TMDB's ID the show's name counts, if the length fits too.
        assertReview(withClues(name, 47) { copy(hashMatches = listOf(HashMatch(null, "Breaking Bad", 2, 5))) }, target, OPENSUBTITLES_HASH)
        assertReview(withClues(name) { copy(hashMatches = listOf(HashMatch(null, "Breaking Bad", 2, 5))) }, null)
        assertReview(withClues(name, 90) { copy(hashMatches = listOf(HashMatch(null, "Breaking Bad", 2, 5))) }, null)
        assertReview(withClues(name, 47) { copy(hashMatches = listOf(HashMatch(1, null, 2, 5), HashMatch(1, null, 2, 6))) }, null)
        // With the title in the header it is no longer alone.
        assertAuto(withClues(name, 47) { copy(container = ContainerInfo("Törés"), hashMatches = listOf(HashMatch(1, null, 2, 5))) }, target, OPENSUBTITLES_HASH)
        assertReview(withClues(name, 47) { copy(container = ContainerInfo("Törés"), hashMatches = listOf(HashMatch(1, null, 2, 6))) }, target, CLUE_CONFLICT)
    }

    @Test
    fun aTitleInTheSubtitlesIsOnlyASuggestion() = runBlocking {
        val texts = listOf("Previously on", "Fly", "TÖRÉS")
        assertReview(withClues("Disc1_t03.mkv", 47) { copy(subtitleTexts = texts) }, "Season 02/Breaking Bad S02E05.mkv", SUBTITLE_TEXT_CUE)
        assertReview(withClues("Disc1_t03.mkv", 47) { copy(subtitleTexts = texts + "Ozymandias") }, null)
        val named = withClues("Breaking Bad S01E03.mkv") { copy(subtitleTexts = texts) }
        assertAuto(named, "Season 01/Breaking Bad S01E03.mkv")
        assertFalse(SUBTITLE_TEXT_CUE in named.evidence)
    }

    @Test
    fun spelledNumbersNeedASeason() = runBlocking {
        // 13, 14
        assertReview(one("Breaking Bad - Episode Five.mkv"), null, AMBIGUOUS_SEASON)
        assertAuto(one("Breaking Bad - Episode Five.mkv", season = 2), "Season 02/Breaking Bad S02E05.mkv", FOLDER_SEASON)
        assertReview(one("Breaking Bad - Part II.mkv"), null, AMBIGUOUS_SEASON)
        assertReview(one("Season 02/Breaking Bad - Part II.mkv"), "Season 02/Breaking Bad S02E02.mkv", FOLDER_SEASON)
    }

    /** What the PC offers with the question. */
    @Test
    fun theOtherReadingsOfAnUnclearFileAreKept() = runBlocking {
        val harbour = FakeTmdb.Show(4, "Night Harbour", "2021-01-01", animated = false, seasons = listOf(
            season(1, "2021-01-01", *titled(6, "First", 4 to "Undertow")), season(2, "2022-01-01", *titled(6, "Second", 5 to "Slack Tide"))
        ))
        tmdb.shows += harbour
        suspend fun others(path: String) = one(path, harbour).let { decision -> decision.alternatives.map { it.key } to decision.episodes.map { it.key } }
        assertEquals("each season's", listOf(1 to 4, 2 to 4) to emptyList<Pair<Int, Int>>(), others("Night Harbour - 04.mkv"))
        assertEquals("the folder's", listOf(2 to 6) to listOf(1 to 6), others("Season 02/Night Harbour S01E06.mkv"))
        assertEquals("the title's", listOf(2 to 5) to listOf(1 to 3), others("Night Harbour S01E03 Slack Tide.mkv"))
        assertEquals("nothing to choose", emptyList<Pair<Int, Int>>(), others("Night Harbour S01E03.mkv").first)
    }

    @Test
    fun aRunningNumberMayAlsoBeSeasonAndEpisode() = runBlocking {
        val long = FakeTmdb.Show(3, "Friends", "1994-09-22", animated = false, seasons = (1..6).map { s ->
            FakeTmdb.Season(s, "Season $s", (1..24).map { TmdbEpisode(s, it, "F$s $it", airDate = "${1993 + s}-09-22") })
        })
        tmdb.shows += long
        assertReview(one("Friends - 101.mkv", long), null, AMBIGUOUS_SEASON)
        assertAuto(one("Friends - 30.mkv", long), "Season 02/Friends S02E06.mkv", RUNNING_NUMBER_MAPPED)
    }

    @Test
    fun anUnknownShowNameAsksOnlyItsOwnSeason() = runBlocking {
        assertAuto(one("BrBa.S02E04.1080p.mkv"), "Season 02/Breaking Bad S02E04.mkv", PARSED_SEASON_EPISODE)
        assertTrue(tmdb.paths.none { it.endsWith("/season/5") })
    }

    @Test
    fun severalEpisodesInOneFile() = runBlocking {
        // 15, 16
        val double = one("Breaking.Bad.S01E01-E02.1080p.WEB-DL.mkv", minutes = 94)
        assertReview(double, "Season 01/Breaking Bad S01E01-E02.mkv", MULTI_EPISODE, RUNTIME_CORROBORATED)
        assertEquals(listOf(1 to 1, 1 to 2), double.episodes.map { it.key })
        assertReview(one("Breaking.Bad.1x01x02.Pilot.avi"), "Season 01/Breaking Bad S01E01-E02.avi", MULTI_EPISODE)
        val batch = identify(breakingBad, listOf(file("Breaking Bad S01E01-E02.mkv"), file("Breaking Bad S01E03.mkv")))
        assertEquals("the second one isn't missing", listOf(4, 5, 6, 7), batch.missing.map { it.episodeNumber })
        val overlap = identify(breakingBad, listOf(file("Breaking Bad S01E01-E02.mkv"), file("Breaking Bad S01E02.mkv")))
        assertTrue(overlap.decisions.all { DUPLICATE_TARGET in it.evidence })
    }

    @Test
    fun specials() = runBlocking {
        // 17, 18
        assertAuto(one("Specials/Breaking.Bad.S00E01.Making.Of.mkv"), "Season 00/Breaking Bad S00E01.mkv", PARSED_SEASON_EPISODE)
        assertReview(one("Specials/01.mkv"), "Season 00/Breaking Bad S00E01.mkv", SPECIALS_INFERRED)
        assertReview(one("Breaking Bad SP02.mkv"), "Season 00/Breaking Bad S00E02.mkv", SPECIALS_INFERRED)
        assertReview(one("Sample/Breaking.Bad.S01E01.mkv"), "Season 01/Breaking Bad S01E01.mkv", EXTRA_VIDEO)
    }

    @Test
    fun animeNumbers() = runBlocking {
        // 19, 20, 21
        assertAuto(one("[SubsPlease] One Piece - 1171 (1080p) [A1B2C3D4].mkv", FakeTmdb.onePiece), "Season 23/One Piece S23E1171.mkv", RUNNING_NUMBER_MAPPED)
        assertAuto(one("[Erai-raws] Jujutsu Kaisen - 24v2 [1080p][Multiple Subtitle].mkv", FakeTmdb.jujutsuKaisen), "Season 01/Jujutsu Kaisen S01E24.mkv", RUNNING_NUMBER_MAPPED)
        assertReview(one("Bleach.TYBW.Cour2.E03.mkv", FakeTmdb.bleach), null, AMBIGUOUS_SEASON)
    }

    @Test
    fun airDates() = runBlocking {
        // 22: 2024-03-14 is the third week of season 29
        assertAuto(one("The.Daily.Show.2024-03-14.1080p.mkv", dailyShow), "Season 29/The Daily Show S29E03.mkv", AIR_DATE_MATCH)
        assertReview(one("The.Daily.Show.2024-03-15.1080p.mkv", dailyShow), null)
    }

    @Test
    fun conflictsAreAsked() = runBlocking {
        // 23, 24, 25, 26
        assertReview(one("Season 01/Breaking.Bad.S02E03.mkv"), "Season 02/Breaking Bad S02E03.mkv", SEASON_CONFLICT)
        val same = identify(breakingBad, listOf(file("Breaking.Bad.S01E05.1080p.mkv"), file("Breaking.Bad.S01E05.720p.mkv"))).decisions
        same.forEach { assertReview(it, "Season 01/Breaking Bad S01E05.mkv", DUPLICATE_TARGET) }
        val loose = listOf("01.mkv", "02.mkv", "03.mkv").map { file(it) }
        identify(breakingBad, loose).decisions.forEach { assertReview(it, null, AMBIGUOUS_SEASON) }
        identify(breakingBad, loose, IdentifyBatchOptions(season = 3)).decisions
            .forEachIndexed { i, it -> assertAuto(it, "Season 03/Breaking Bad S03E0${i + 1}.mkv", FOLDER_SEASON) }
        assertReview(one("Breaking.Bad.S01E01.mkv", minutes = 94), "Season 01/Breaking Bad S01E01.mkv", RUNTIME_CONFLICT)
    }

    @Test
    fun meaninglessNamesStayUnidentified() = runBlocking {
        // 27, 28, 29 (bundle M6-C reads more than the name)
        for (name in listOf("VID_0001.mkv", "a7f9c2d1.mp4", "Disc1_t03.mkv")) assertReview(one(name), null)
        val inFolder = listOf("a7f9c2d1.mp4", "b3d0e5aa.mp4", "Disc1_t03.mkv", "Disc1_t04.mkv", "VID_0001.mkv", "VID_0002.mkv")
        for (decision in identify(breakingBad, inFolder.map { file("Season 01/$it") }).decisions) {
            assertFalse("${decision.file.name}: ${decision.evidence}", decision.autoChecked)
        }
        // 30: its subtitles are in BulkRenamePlanTest
        assertAuto(one("Breaking.Bad.S01E04.mkv"), "Season 01/Breaking Bad S01E04.mkv", PARSED_SEASON_EPISODE)
    }

    /** BUG-025: Boss's folder, as on Drive on 2026-12-24. */
    @Test
    fun jujutsuKaisenSeasonTwoKeepsItsNumbers() = runBlocking {
        val names = (7..20).filter { it != 19 }.map { "Jujutsu Kaisen 2 - ${"%02d".format(it)} (BD 1280x720 x264 AAC).mkv" } +
            "Jujutsu Kaisen - S02E19 (BD 1280x720 x264 AAC).mkv"
        val found = identify(FakeTmdb.jujutsuKaisen, names.map { file("Season 02/$it", minutes = 24) })
        for ((decision, number) in found.decisions.zip((7..20).filter { it != 19 } + 19)) {
            assertAuto(decision, "Season 02/Jujutsu Kaisen S02E${"%02d".format(number)}.mkv", FOLDER_SEASON, RUNTIME_CORROBORATED)
            assertEquals("TMDB's own number", 1 to 24 + number, decision.episodes.single().key)
        }
        assertEquals("only season 2's", (25..30) + (45..47), found.missing.map { it.episodeNumber })

        val loose = one("Jujutsu Kaisen 2 - 07 (BD 1280x720 x264 AAC).mkv", FakeTmdb.jujutsuKaisen)
        assertAuto(loose, "Season 02/Jujutsu Kaisen S02E07.mkv", PARSED_SEASON_EPISODE)
        assertReview(one("07.mkv", FakeTmdb.jujutsuKaisen), null, AMBIGUOUS_SEASON)
    }

    @Test
    fun theUsersAnswerCounts() = runBlocking {
        val pilot = breakingBad.seasons[1].episodes.first()
        val files = listOf(file("VID_0001.mkv"), file("Breaking Bad S01E02.mkv"))
        val picked = identify(breakingBad, files, IdentifyBatchOptions(picks = mapOf("VID_0001.mkv" to listOf(pilot))))
        assertAuto(picked.decisions.first(), "Season 01/Breaking Bad S01E01.mkv", USER_PICKED)
        val taken = identify(breakingBad, files, IdentifyBatchOptions(picks = mapOf("VID_0001.mkv" to listOf(breakingBad.seasons[1].episodes[1]))))
        assertTrue(taken.decisions.none { it.autoChecked })
    }

    @Test
    fun hungarianTitlesAreGivenAndOfflineIsAFailure() = runBlocking {
        assertEquals("Törés", identify(breakingBad, listOf(file("S02E04.mkv"))).hungarianTitles[2 to 5])
        val offline = EpisodeIdentifier(TmdbClient(apiKey = "k", baseUrl = "http://localhost:1/3"))
            .identify(TmdbMetadata(1, "Breaking Bad", null, null, null, null), listOf(file("S02E04.mkv")))
        assertTrue(offline.isFailure)
        assertNull(offline.getOrNull())
    }

    private companion object {
        val WORDS = listOf(
            "Apple", "Bridge", "Candle", "Dragon", "Engine", "Forest", "Garden", "Harbour", "Island", "Jacket", "Kettle",
            "Lantern", "Mountain", "Needle", "Orchard", "Pepper"
        )
    }
}
