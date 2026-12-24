package com.drivecinema.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.desktop.browse.BrowseKind
import com.drivecinema.desktop.library.DesktopSettings
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-022: a film plays in its card under a resting pointer. */
@OptIn(ExperimentalComposeUiApi::class)
class CardPreviewTest : SceneTest() {
    private val f = BrowseFixtures
    private val log = mutableListOf<String>()

    private fun actions(preview: PlayPreview?) = TitleActions({ log += "open ${it.key}" }, { log += "play ${it.key}" }, preview = preview)

    private fun showFilms(preview: PlayPreview?) {
        show(1920, 1056) { BrowseScreen(BrowseKind.FILMS, f.started.films, CatalogFilter(), {}, f.top, LazyGridState(), actions(preview)) }
    }

    private fun point(x: Float, y: Float) = scene!!.sendPointerEvent(PointerEventType.Move, Offset(x, y))

    private fun waitFor(what: String, done: () -> Boolean) {
        repeat(300) { settle(); if (done()) return; Thread.sleep(10) }
        throw AssertionError("$what: $log, ${texts()}")
    }

    /** Plays until cancelled, like the real one does for its 20 seconds. */
    private val endless: PlayPreview = { card, onPicture ->
        log += "start ${card.key}"
        try {
            onPicture(mutableStateOf(ImageBitmap(16, 9)))
            awaitCancellation()
        } finally {
            log += "stop"
        }
    }

    @Test
    fun aRestingPointerPlaysTheFilmAndLeavingStopsIt() {
        showFilms(endless)
        point(150f, 350f)
        waitFor("starts") { log.isNotEmpty() }
        val film = log.single().removePrefix("start ")
        settle()
        assertEquals("the picture took the panel's place, not its buttons'", 1, texts().count { it == "Details" })
        assertFalse(texts().any { it.startsWith("The keeper of a light") })
        click("Details")
        assertEquals("open $film", log.last())

        point(150f, 5f)
        waitFor("stops") { log.last() == "stop" }
        assertEquals(1, log.count { it.startsWith("start") })
    }

    @Test
    fun aPassingPointerStartsNothingAndNoneStartsWhenTurnedOff() {
        showFilms(endless)
        point(150f, 350f)
        waitFor("opens") { "Details" in texts() }
        point(150f, 5f)
        repeat(12) { settle(); Thread.sleep(100) }
        assertEquals(emptyList<String>(), log)
        scene!!.close()

        showFilms(preview = null)
        point(150f, 350f)
        waitFor("opens") { "Details" in texts() }
        repeat(12) { settle(); Thread.sleep(100) }
        assertTrue(texts().any { it.startsWith("The keeper of a light") })
    }

    @Test
    fun theChoiceIsKept() {
        val file = File(Files.createTempDirectory("previews").toFile(), "settings.json")
        assertEquals(PreviewMode.MUTED, DesktopSettings(file).previewMode())
        var mode by mutableStateOf(PreviewMode.MUTED)
        show { Column { GeneralScreen(GeneralState(library = null, previews = mode), GeneralActions(setPreviews = { mode = it; DesktopSettings(file).setPreviewMode(it) })) } }
        click("With sound")
        assertEquals(PreviewMode.SOUND, DesktopSettings(file).previewMode())
        click("Off")
        assertEquals(PreviewMode.OFF, mode)
        assertEquals(PreviewMode.OFF, DesktopSettings(file).previewMode())
        file.parentFile.deleteRecursively()
    }
}
