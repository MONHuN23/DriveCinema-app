package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import org.junit.After
import org.junit.Assert.assertTrue

/** Shows a screen off-window and reads or clicks it through its semantics (the desktop has no Compose UI-test library). */
@OptIn(ExperimentalComposeUiApi::class)
abstract class SceneTest {
    protected var scene: ImageComposeScene? = null
    private var time = 0L

    @After
    fun tearDown() { scene?.close(); scene = null }

    protected fun show(width: Int = 1440, height: Int = 810, content: @Composable () -> Unit): ImageComposeScene =
        ImageComposeScene(width, height, Density(1f)) {
            DriveCinemaDesktopTheme { Box(Modifier.fillMaxSize().background(Color(0xFF335577))) { content() } }
        }.also { scene = it; settle() }

    protected fun settle() = repeat(8) { scene!!.render(time); time += 100_000_000L }

    /** BUG-033: the page scrolls under the top bar, and the bar looks the same wherever it is. */
    protected fun checkTheBarHidesTheScrolledPage(name: String, page: @Composable () -> Unit) {
        show(1000, 420, page)
        fun scrolled(): Pair<List<Int>, List<Int>> {
            scene!!.sendPointerEvent(PointerEventType.Scroll, Offset(300f, 300f), scrollDelta = Offset(0f, 4f))
            settle()
            return pixels(420) to pixels(HEADER_HEIGHT.value.toInt())
        }
        val start = pixels(420)
        val (page1, bar1) = scrolled()
        val (page2, bar2) = scrolled()
        assertTrue("$name didn't scroll", start != page1 && page1 != page2)
        assertTrue("$name shows through the bar", bar1 == bar2)
    }

    /** What is drawn now, row by row down to [rows]. */
    private fun pixels(rows: Int): List<Int> =
        scene!!.render(time).toComposeImageBitmap().let { image -> IntArray(image.width * rows).also { image.readPixels(it, height = rows) }.asList() }

    protected fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return scene!!.semanticsOwners.flatMap { all(it.rootSemanticsNode) }
    }

    protected fun texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    protected fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

    /** [last]: the one of a dialog, when its page has the same button. */
    protected fun click(text: String, last: Boolean = false) {
        val node = nodes().let { if (last) it.asReversed() else it }.first { n -> n.config.getOrNull(SemanticsActions.OnClick) != null && (text in n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } || text in n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()) }
        node.config[SemanticsActions.OnClick].action!!.invoke()
        settle()
    }

    /** Fills the text field described as [field]. */
    protected fun type(field: String, text: String) {
        val node = nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null && field in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        node.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text))
        settle()
    }
}
