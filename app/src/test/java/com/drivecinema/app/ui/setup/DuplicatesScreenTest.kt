package com.drivecinema.app.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.drivecinema.app.core.local.DuplicateCandidate
import com.drivecinema.app.core.local.DuplicateReview
import com.drivecinema.app.theme.DriveCinemaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class DuplicatesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val harbour = DuplicateCandidate("h", "Night Harbour S02E04", "Night Harbour", "Season 2, episode 4", null)
    private val dune = DuplicateCandidate("d1", "Dune (1984)", "Dune", "1984 · Film", null)
    private val newDune = DuplicateCandidate("d2", "Dune (2021)", "Dune", "2021 · Film", null)
    private var reviews by mutableStateOf(
        listOf(
            DuplicateReview("one", "night harbour part 4.mkv", "USB drive › Series", listOf(harbour)),
            DuplicateReview("two", "dune.mkv", "", listOf(dune, newDune))
        )
    )
    private val answers = mutableListOf<String>()

    private fun answer(sourceKey: String, text: String) {
        answers += "$sourceKey $text"
        reviews = reviews.filter { it.sourceKey != sourceKey }
    }

    private fun show(isTv: Boolean) = rule.setContent {
        DriveCinemaTheme(isTv = isTv) {
            DuplicatesScreen(reviews, onSameTitle = { key, id -> answer(key, id) }, onKeepSeparate = { answer(it, "separate") }, onBackClick = { answers += "back" })
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun thePhoneAsksAboutEachFileAndEachPossibleTitle() {
        show(isTv = false)

        rule.onNodeWithContentDescription("Yes, same as Dune (2021)").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Keep separate").performClick()
        rule.waitForIdle()

        assertEquals(listOf("two d2", "one separate"), answers)
        rule.onNodeWithText("Nothing to review.").assertExists()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp")
    fun theTvAsksOneByOneWithTheFocusOnYes() {
        show(isTv = true)
        rule.waitForIdle()

        rule.onNodeWithText("1 of 2").assertExists()
        rule.onNodeWithText("dune.mkv").assertDoesNotExist()
        rule.onNodeWithText("Yes, same").assertIsFocused().performClick()
        rule.waitForIdle()

        rule.onNodeWithText("2 of 2").assertExists()
        rule.onNodeWithText("1984 · Film", substring = true).assertIsFocused()
        rule.onNodeWithText("2021 · Film", substring = true).performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Back").assertIsFocused().performClick()
        assertEquals(listOf("one h", "two d2", "back"), answers)
    }
}
