package com.drivecinema.app.ui.design

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DriveCinemaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The controls' focus look, checked on the drawn pixels. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class DcFocusIndicationTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(content: @Composable () -> Unit) {
        lateinit var inputMode: InputModeManager
        rule.setContent {
            inputMode = LocalInputModeManager.current
            DriveCinemaTheme(isTv = true) {
                Column(Modifier.background(DcColors.Canvas).padding(20.dp).width(300.dp)) { content() }
            }
        }
        // In touch mode a clickable takes no focus.
        rule.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        rule.waitForIdle()
    }

    /** The control as drawn. (`captureToImage` waits for a hardware frame, which Robolectric doesn't draw.) */
    private fun image(tag: String): Bitmap {
        val bounds = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
        val window = rule.runOnUiThread {
            val view = rule.activity.window.decorView
            createBitmap(view.width, view.height).also { view.draw(Canvas(it)) }
        }
        return Bitmap.createBitmap(window, bounds.left.toInt(), bounds.top.toInt(), bounds.width.toInt(), bounds.height.toInt())
    }

    /** The colour just inside the control's left edge, where there is no text. */
    private fun fill(tag: String): Color = image(tag).let { Color(it.getPixel(6, it.height / 2)) }

    /** BUG-008: selecting the focused row changes its colours, which used to reset its focus look until it was refocused. */
    @Test
    fun aFocusedChoiceRowStaysFocusedWhenItIsSelected() {
        var selected by mutableStateOf(false)
        show {
            DcChoiceRow("Off", false, onClick = {}) // has the focus at first
            DcChoiceRow("English", selected, onClick = { selected = !selected }, modifier = Modifier.testTag("row"))
        }
        assertEquals("at rest", DcColors.Canvas, fill("row"))
        rule.onNodeWithTag("row").requestFocus()
        rule.waitForIdle()
        rule.onNodeWithTag("row").assertIsFocused()
        assertEquals("focused", DcColors.Focus, fill("row"))

        rule.onNodeWithTag("row").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()

        assertTrue(selected)
        rule.onNodeWithTag("row").assertIsFocused()
        assertEquals("focused and selected", DcColors.Focus, fill("row"))
    }

    @Test
    fun aRowSelectedWhileFocusedStillLosesItsFocusLookWhenFocusLeaves() {
        var selected by mutableStateOf(false)
        show {
            DcChoiceRow("English", selected, onClick = {}, modifier = Modifier.testTag("row"))
            DcChoiceRow("French", false, onClick = {}, modifier = Modifier.testTag("other"))
        }
        rule.onNodeWithTag("row").requestFocus()
        rule.waitForIdle()
        selected = true
        rule.waitForIdle()

        rule.onNodeWithTag("other").requestFocus()
        rule.waitForIdle()

        assertEquals("selected, not focused", DcColors.Surface3, fill("row"))
        assertEquals("focused", DcColors.Focus, fill("other"))
    }

    /** IMP-004 / IMP-005: a button's label takes its focused colour by itself (zero offscreen layer) on the #F4F6F9 capsule fill. */
    @Test
    fun aFocusedButtonDrawsItsLabelInTheFocusedColour() {
        show {
            DcButton("First", onClick = {}) // has the focus at first
            DcButton("MMMM", onClick = {}, kind = DcButtonKind.Secondary, modifier = Modifier.testTag("button"))
        }
        val restingTextPixels = count("button", DcColors.Text1)
        assertTrue("light label at rest", restingTextPixels > 0)
        assertEquals(0, count("button", DcColors.Ink))
        rule.onNodeWithTag("button").requestFocus()
        rule.waitForIdle()
        assertEquals("luminous capsule fill while focused", Color(0xFFF4F6F9), fill("button"))
        assertTrue("dark label while focused", count("button", DcColors.Ink) > 0)
        // Anti-aliased glyph edges between #F4F6F9 and #0C0D10 can touch #F0F2F5 (Text1), so check it's near zero.
        assertTrue("label no longer drawn in resting Text1", count("button", DcColors.Text1) < restingTextPixels / 4)
    }

    /** IMP-005: Primary CTAs lift to #F61A25, and TV DcListRows use calm OLED ElevatedRow / destructive dark-red tint. */
    @Test
    fun brandPrimaryAndElevatedRowUseApprovedFocusFills() {
        show {
            DcButton("Play", onClick = {}, kind = DcButtonKind.Primary, modifier = Modifier.testTag("play"))
            DcListRow("Refresh library", onClick = {}, modifier = Modifier.testTag("row"))
            DcListRow("Sign out", destructive = true, onClick = {}, modifier = Modifier.testTag("signout"))
        }
        rule.onNodeWithTag("play").requestFocus()
        rule.waitForIdle()
        // Sample inside the flush 2 dp white border.
        assertEquals("brand red lift", Color(0xFFF61A25), innerFill("play"))

        rule.onNodeWithTag("row").requestFocus()
        rule.waitForIdle()
        val elevated = innerFill("row")
        assertTrue("calm dark slate, not blinding white ($elevated)", elevated.red < 0.25f && elevated.blue > elevated.red)

        rule.onNodeWithTag("signout").requestFocus()
        rule.waitForIdle()
        val destructive = innerFill("signout")
        assertTrue("dark red tint for destructive row ($destructive)", destructive.red > destructive.blue && destructive.red < 0.35f)
    }

    /** Colour well inside the control's left edge (past borders and the 3.5 dp left accent bar). */
    private fun innerFill(tag: String): Color = image(tag).let { Color(it.getPixel(12, it.height / 2)) }

    /** Pixels of [color] inside the control, without its rounded corners (the screen behind them is as dark as Ink). */
    private fun count(tag: String, color: Color): Int {
        val bitmap = image(tag)
        return (10 until bitmap.width - 10).sumOf { x -> (10 until bitmap.height - 10).count { y -> Color(bitmap.getPixel(x, y)) == color } }
    }
}
