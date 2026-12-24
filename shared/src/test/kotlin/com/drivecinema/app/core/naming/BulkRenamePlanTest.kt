package com.drivecinema.app.core.naming

import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.FakeTmdb
import com.drivecinema.app.core.metadata.FolderCheck
import com.drivecinema.app.core.metadata.IdentificationDecision
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-024: what a batch of new names does, before anything is touched. */
class BulkRenamePlanTest {

    private fun place(path: String) = FilePlace(path.substringBeforeLast('/'), path.substringAfterLast('/'))

    /** [files]: "folder/old name" to "folder/new name"; [others] are there too. */
    private fun plan(files: List<Pair<String, String>>, vararg others: String): BulkRenamePlan {
        val decisions = files.map { (from, to) ->
            IdentificationDecision(
                CandidateFile(from, place(from).name, place(from).folder), listOf(TmdbEpisode(1, 1, "")), emptySet(),
                FolderCheck.Suggestion(TmdbEpisode(1, 1, ""), place(to).folder, place(to).name), autoChecked = true
            )
        }
        return BulkRenamePlan.of(decisions, (files.map { it.first } + others).map { StoredFile(it, place(it)) }, "b1") { it!! }
    }

    /** Carries [steps] out on names alone; fails when a step's name is taken, as on Windows. */
    private fun run(plan: BulkRenamePlan, vararg files: String): Set<String> {
        val disk = files.toMutableList()
        for (step in plan.steps) {
            val from = "${step.from.folder}/${step.from.name}"
            val to = "${step.to.folder}/${step.to.name}"
            assertTrue("$from is there", disk.remove(from))
            assertFalse("$to is taken", disk.any { it.equals(to, ignoreCase = true) })
            disk += to
        }
        return disk.toSet()
    }

    /** Case 30 of the research's names. */
    @Test
    fun subtitlesGoWithTheirVideo() {
        val plan = plan(
            listOf("S/Show.S01E04.mkv" to "Season 01/Show S01E04.mkv"),
            "S/Show.S01E04.hu.srt", "S/Show.S01E04.en.forced.srt", "S/show.s01e04.idx", "S/Show.S01E05.srt", "S/Show.S01E04.nfo"
        )
        assertEquals(
            setOf("Show S01E04.hu.srt", "Show S01E04.en.forced.srt", "Show S01E04.idx"),
            plan.ops.single().companions.map { it.to.name }.toSet()
        )
        assertTrue(plan.ops.single().companions.all { it.to.folder == "Season 01" })
        assertEquals(4, plan.steps.size)
    }

    @Test
    fun aSubtitleBelongsToTheLongestName() {
        val plan = plan(listOf("S/a.mkv" to "S/Show S01E01.mkv", "S/a.b.mkv" to "S/Show S01E02.mkv"), "S/a.b.hu.srt")
        assertEquals("Show S01E02.hu.srt", plan.ops.flatMap { it.companions }.single().to.name)
    }

    @Test
    fun swapsCyclesAndCapitalsGoThroughATemporaryName() {
        val swap = plan(listOf("S/1.mkv" to "S/2.mkv", "S/2.mkv" to "S/3.mkv", "S/3.mkv" to "S/1.mkv", "S/4.mkv" to "S/5.mkv"))
        assertEquals(5, swap.steps.size)
        assertEquals("S/1.mkv.dc-tmp-b1", swap.steps.first { "dc-tmp" in it.to.name }.let { "${it.to.folder}/${it.to.name}" })
        assertEquals(setOf("S/1.mkv", "S/2.mkv", "S/3.mkv", "S/5.mkv"), run(swap, "S/1.mkv", "S/2.mkv", "S/3.mkv", "S/4.mkv"))

        val capitals = plan(listOf("S/show s01e01.mkv" to "S/Show S01E01.mkv"))
        assertEquals(2, capitals.steps.size)
        assertEquals(setOf("S/Show S01E01.mkv"), run(capitals, "S/show s01e01.mkv"))

        val chain = plan(listOf("S/1.mkv" to "S/2.mkv", "S/2.mkv" to "S/3.mkv"))
        assertEquals("the second one makes room", listOf("3.mkv", "2.mkv"), chain.steps.map { it.to.name })
    }

    @Test
    fun aTakenNameStopsTheFileAndThoseBehindIt() {
        val taken = plan(listOf("S/1.mkv" to "S/Show S01E01.mkv", "S/2.mkv" to "S/1.mkv", "S/3.mkv" to "S/4.mkv"), "S/SHOW s01e01.MKV")
        assertEquals(setOf("S/1.mkv", "S/2.mkv"), taken.collisions.keys)
        assertEquals(listOf("S/3.mkv"), taken.ops.map { it.fileId })

        val both = plan(listOf("S/1.mkv" to "S/x.mkv", "S/2.mkv" to "S/X.mkv"))
        assertEquals(2, both.collisions.size)
        assertTrue(both.steps.isEmpty())

        val subtitle = plan(listOf("S/1.mkv" to "S/x.mkv"), "S/1.srt", "S/x.srt")
        assertEquals("a subtitle's name counts too", FilePlace("S", "x.srt"), subtitle.collisions["S/1.mkv"])
    }

    @Test
    fun aFileWithItsNameAlreadyRightIsLeftAlone() {
        val plan = plan(listOf("S/Show S01E01.mkv" to "S/Show S01E01.mkv"), "S/Show S01E01.hu.srt")
        assertTrue(plan.ops.isEmpty() && plan.steps.isEmpty() && plan.collisions.isEmpty())
    }

    @Test
    fun theModelKeepsTheUsersAnswers() = runBlocking {
        val tmdb = FakeTmdb.library()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            val model = BulkRenameModel(scope, tmdb.client)
            suspend fun ready(until: (BulkRenameState.Ready) -> Boolean) = withTimeout(10_000) {
                model.state.first { it is BulkRenameState.Ready && until(it) } as BulkRenameState.Ready
            }
            val files = listOf("Breaking Bad S01E01.mkv", "02.mkv").map { CandidateFile(it, it, "drop") }
            model.load(TmdbMetadata(1396, "Breaking Bad", null, null, null, 2008), files)

            val first = ready { true }
            assertEquals(setOf("Breaking Bad S01E01.mkv"), first.checked)
            assertEquals(1, first.needDecision)

            model.setChecked("Breaking Bad S01E01.mkv", false)
            assertTrue(ready { it.checked.isEmpty() }.checked.isEmpty())
            model.setSeason(2)
            assertEquals("the unticked file stays so", setOf("02.mkv"), ready { it.checked.isNotEmpty() }.checked)
            model.pick("02.mkv", listOf(FakeTmdb.breakingBad.seasons[1].episodes[2]))
            val picked = ready { state -> state.identification.decisions.any { it.target?.fileName == "Breaking Bad S01E03.mkv" } }
            assertEquals(listOf("Breaking Bad S01E03.mkv"), picked.plan(emptyList(), "b") { it!! }.ops.map { it.to.name })
        } finally {
            scope.cancel()
            tmdb.close()
        }
    }
}
