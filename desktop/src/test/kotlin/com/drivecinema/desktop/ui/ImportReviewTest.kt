package com.drivecinema.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.desktop.importer.AnsweredQuestion
import com.drivecinema.desktop.importer.ImportAnswer
import com.drivecinema.desktop.importer.ImportQuestion
import com.drivecinema.desktop.importer.ShowChoice
import com.drivecinema.desktop.importer.reviewItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-029: the questions on the Folders page. */
class ImportReviewTest : SceneTest() {
    private val echo = ShowChoice(4, "Echo", 2024, "Echo (2024)")
    private val opposites = ShowChoice(2, "Solar Opposites", 2020, "Solar Opposites (2020)")
    private fun film(note: String, name: String) = ImportAnswer("Alpha", "Films", name, note = note)
    private val asked = linkedMapOf(
        "a" to ImportQuestion("Which Alpha is this?", listOf(film("2018 · 96 min", "Alpha (2018).mkv"), film("2018 · 90 min", "Alpha (2018).mkv"))),
        "b" to ImportQuestion("Which Echo is this?", listOf(ImportAnswer("Echo", show = echo, note = "2024")), showKey = "echo"),
        "c" to ImportQuestion("Which Echo is this?", listOf(ImportAnswer("Echo", show = echo, note = "2024")), showKey = "echo"),
        "d" to ImportQuestion("Which episode of Solar Opposites is this?", note = "Season 3 ends at episode 11.", showKey = "solar", show = opposites, episode = 12, lastEpisode = 11),
        "e" to ImportQuestion("Is this really Dune?", listOf(ImportAnswer("Yes, it's Dune", "Films", "Dune (2021).mkv", note = "2021")), fileSeconds = 2880, filmSeconds = 9300),
        "f" to ImportQuestion("This download looks unfinished", canUploadAnyway = true, note = "A part of the file is empty.", emptyPercent = 70)
    )
    private var entries by mutableStateOf(asked.keys.mapIndexed { i, key -> entry(key, ImportState.NEEDS_REVIEW, i.toLong()) } + entry("q", ImportState.QUEUED, 9).copy(fileName = "Dune (2021).mkv"))
    private var questions by mutableStateOf<Map<String, ImportQuestion>>(asked)
    private var answered by mutableStateOf(emptyList<AnsweredQuestion>())
    private val done = mutableListOf<String>()

    private fun entry(key: String, state: ImportState, at: Long) =
        ImportQueueEntity(key, "D:\\in\\$key.1080p.mkv", "$key.1080p.mkv", 5, 1, null, "root", state, createdAt = at, updatedAt = at)

    private fun settle(vararg keys: String, text: String, state: ImportState = ImportState.QUEUED) {
        done += text
        answered = answered + AnsweredQuestion(keys.associateWith { asked.getValue(it) }, text)
        questions = questions - keys.toSet()
        entries = entries.map { if (it.importKey in keys) it.copy(state = state) else it }
    }

    private fun isFocused(text: String) = nodes().any { it.config.getOrNull(SemanticsProperties.Focused) == true && text in it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }

    /** With the time the next question needs to come. */
    private fun press(text: String) { click(text); settle() }

    private fun showPage() = show(1100, 900) {
        Column {
            ImportReviewCard(
                reviewItems(entries, questions, answered), answered.lastOrNull(),
                ReviewActions(
                    onAnswer = { key, answer -> if (key == "b") settle("b", "c", text = "show") else settle(key, text = "${answer.label} ${answer.note}") },
                    onUploadAnyway = { settle(it, text = "anyway") },
                    onDontUpload = { settle(it, text = "no", state = ImportState.CANCELLED) },
                    onUndo = { undone ->
                        answered = answered - undone
                        questions = questions + undone.asked
                        entries = entries.map { if (it.importKey in undone.asked) it.copy(state = ImportState.NEEDS_REVIEW) else it }
                    },
                    search = { _, _ -> listOf(ImportAnswer("S03E10", "x", "x", note = "Ten"), ImportAnswer("Special 1", "x", "y", note = "Christmas")) }
                )
            )
        }
    }

    @Test
    fun oneQuestionAtATimeUntilAllAreAnswered() {
        showPage()
        assertTrue("5 to answer" in texts())
        assertFalse("Which Echo is this?" in texts())
        press("2018 · 90 min")
        assertEquals(listOf("Alpha 2018 · 90 min"), done)
        assertTrue("b.1080p.mkv and 1 more" in texts())
        assertTrue("One answer counts for all 2 files." in texts())
        assertTrue("the keyboard goes on from the new question", isFocused("Which Echo is this?"))
        press("Echo")
        assertTrue("3 to answer" in texts())

        press("Choose…")
        assertTrue(nodes().any { it.config.getOrNull(SemanticsProperties.Focused) == true && "Search for an episode" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
        assertTrue("S03E10" in texts())
        type("Search for an episode", "christ")
        assertFalse("S03E10" in texts())
        press("Special 1")
        assertTrue(texts().containsAll(listOf("This file", "48 min", "2 h 35 min")))
        press("Don't upload")
        press("Upload anyway")
        assertEquals(listOf("show", "Special 1 Christmas", "no", "anyway"), done.drop(1))
        assertTrue("All answered" in texts())
    }

    @Test
    fun undoAndASmallPosterBringAnAnsweredQuestionBack() {
        showPage()
        press("2018 · 96 min")
        press("Undo")
        assertTrue("Which Alpha is this?" in texts())
        assertFalse("Undo" in texts())
        press("2018 · 96 min")
        press("Echo")
        assertTrue("Undo" in texts())
        press("Which Alpha is this? a.1080p.mkv, answered")
        assertFalse("the line is about the answer just given", "Undo" in texts())
        assertTrue("4 to answer" in texts() && "Which Alpha is this?" in texts())
    }

    /** Its show is answered, then its episode is asked: two questions about one file. */
    @Test
    fun aSecondQuestionAboutTheSameFileIsANewOne() {
        val episode = ImportQuestion("Which episode of Echo is this?", showKey = "echo", show = echo)
        questions = mapOf("b" to asked.getValue("b"))
        entries = entries.filter { it.importKey == "b" }
        show(1100, 900) {
            Column {
                ImportReviewCard(reviewItems(entries, questions, answered), answered.lastOrNull(), ReviewActions(onAnswer = { key, _ ->
                    answered = listOf(AnsweredQuestion(mapOf(key to asked.getValue(key)), "show"))
                    questions = mapOf(key to episode)
                }))
            }
        }
        press("Echo")
        assertTrue(texts().containsAll(listOf("Which episode of Echo is this?", "1 to answer")))
        assertTrue("Which Echo is this? b.1080p.mkv, answered" in descriptions())
    }

    @Test
    fun withoutQuestionsThereIsNoCard() {
        questions = emptyMap()
        entries = entries.takeLast(1)
        showPage()
        assertFalse("All answered" in texts())
    }
}
