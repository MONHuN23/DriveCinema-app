package com.drivecinema.app.ui.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.core.graphics.createBitmap
import com.drivecinema.app.theme.DriveCinemaTheme
import com.drivecinema.app.ui.mobile.home.AccountUiState
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** BUG-013: the TV Settings' labels stay light on dark, checked on the drawn pixels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
class TvSettingsLookTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val actions = SettingsActions(
        refreshLibrary = {}, switchLibraryFolder = {}, reviewDuplicates = {}, openLocalFolders = {}, addLocalFolder = {},
        removeLocalFolder = {}, openPcs = {}, pairTv = {}, setSkipIntro = {}, openHelp = {}, openAbout = {}, onOpen = {},
        signOut = {}, back = {}
    )

    private fun image(tag: String): Bitmap {
        val bounds = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
        val window = rule.runOnUiThread {
            val view = rule.activity.window.decorView
            createBitmap(view.width, view.height).also { view.draw(Canvas(it)) }
        }
        return Bitmap.createBitmap(window, bounds.left.toInt(), bounds.top.toInt(), bounds.width.toInt(), bounds.height.toInt())
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    /** The best contrast any label pixel has with the row's own fill (right end of the row, no text there). */
    private fun labelContrast(tag: String): Float {
        val row = image(tag)
        val fill = Color(row.getPixel(row.width - 14, row.height / 2))
        // From past the icon, and inside the row's border.
        return (60 until row.width - 14).maxOf { x -> (10 until row.height - 10).maxOf { y -> contrast(Color(row.getPixel(x, y)), fill) } }
    }

    @Test
    fun everyCategoryLabelIsReadableAtRestAndFocused() {
        lateinit var inputMode: InputModeManager
        rule.setContent {
            inputMode = LocalInputModeManager.current
            DriveCinemaTheme(isTv = true) {
                TvSettingsScreen(SettingsScreenState(account = AccountUiState(displayName = "Jani", isConnected = true)), actions)
            }
        }
        rule.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) } // in touch mode a clickable takes no focus
        rule.waitForIdle()

        val tags = SettingsCategory.entries.map { "tv_settings_category_${it.name}" }
        // Down the list and back up: a row is selected as it gets the focus, which changes its colours while it animates.
        for (tag in tags + tags.reversed()) {
            rule.onNodeWithTag(tag).requestFocus()
            rule.waitForIdle()
            rule.onNodeWithTag(tag).assertIsFocused()
            val fill = image(tag).let { Color(it.getPixel(it.width - 14, it.height / 2)) }
            assertTrue("$tag keeps a dark fill while focused: $fill", fill.luminance() < 0.05f)
            for (any in tags) assertTrue("$any while $tag is focused: ${labelContrast(any)}", labelContrast(any) >= 4.5f)
        }
    }

    @Test
    fun theRefreshRowSaysWhenTheLibraryWasRead() {
        val zone = ZoneId.of("Europe/Budapest")
        val now = Instant.parse("2026-12-23T20:30:00Z").toEpochMilli() // 21:30 in Budapest
        fun at(time: String) = refreshedAtText(Instant.parse(time).toEpochMilli(), now, zone)
        assertEquals("Today 21:04", at("2026-12-23T20:04:00Z"))
        assertEquals("Today 00:10", at("2026-12-22T23:10:00Z"))
        assertEquals("Yesterday 23:50", at("2026-12-22T22:50:00Z"))
        assertEquals("Dec 3, 21:04", at("2026-12-03T20:04:00Z"))
    }
}
