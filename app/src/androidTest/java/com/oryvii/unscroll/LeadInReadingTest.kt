package com.oryvii.unscroll

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.ui.block.ExerciseCard
import com.oryvii.unscroll.ui.block.ExerciseStep
import com.oryvii.unscroll.ui.block.ExerciseUi
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LeadInReadingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun resultRevealsLeadInReadingEvenWhenReadingWasOff() {
        val question = question()
        val exercise = mutableStateOf(question)
        val leadInReading = compose.onNodeWithText(checkNotNull(question.previousTurnReading))
        val leadInMeaning = compose.onNodeWithText(checkNotNull(question.previousTurnMeaning))
        compose.setContent {
            UnscrollTheme {
                ExerciseCard(exercise.value, onSelect = {}, onCheck = {}, onGiveUp = {})
            }
        }

        leadInReading.assertDoesNotExist()
        compose.runOnIdle { exercise.value = question.afterAnswer() }
        leadInReading.assertExists()
        leadInMeaning.assertExists()
    }

    @Test
    fun leadInReadingOnAReviewResultFollowsPin() {
        val result = question().afterAnswer().copy(reviewing = true, readingShown = true)
        val exercise = mutableStateOf(result)
        val leadInReading = compose.onNodeWithText(checkNotNull(result.previousTurnReading))
        compose.setContent {
            UnscrollTheme {
                ExerciseCard(
                    exercise.value,
                    onSelect = {},
                    onCheck = {},
                    onGiveUp = {},
                    onReadingToggle = { exercise.value = exercise.value.copy(readingShown = it) }
                )
            }
        }

        leadInReading.assertExists()
        compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading)).assertIsEnabled().performClick()
        leadInReading.assertDoesNotExist()
    }

    @Test
    fun bothHintsStayEnabledThroughEarlyReviewsAndUnlockAfterChecking() {
        val question = question().copy(reviewing = true, meaningShown = false, meaningSwitchable = true)
        val exercise = mutableStateOf(question)
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        val reading = compose.onNodeWithText(checkNotNull(question.previousTurnReading))
        val meaning = compose.onNodeWithText(checkNotNull(question.previousTurnMeaning))
        compose.setContent {
            UnscrollTheme {
                ExerciseCard(
                    exercise.value,
                    onSelect = {},
                    onCheck = {},
                    onGiveUp = {},
                    onReadingToggle = { exercise.value = exercise.value.copy(readingShown = it) },
                    onMeaningToggle = { exercise.value = exercise.value.copy(meaningShown = it) }
                )
            }
        }

        for (stage in 1..2) {
            compose.runOnIdle { exercise.value = question.copy(lockHintsUntilAnswered = !ExerciseEngine.readingVisible(stage)) }
            pin.assertIsEnabled().performClick()
            mean.assertIsEnabled().performClick()
            reading.assertExists()
            meaning.assertExists()
        }
        val established = question.copy(lockHintsUntilAnswered = !ExerciseEngine.readingVisible(3))
        compose.runOnIdle { exercise.value = established }
        pin.assertIsNotEnabled()
        mean.assertIsNotEnabled()
        reading.assertDoesNotExist()
        meaning.assertDoesNotExist()
        compose.runOnIdle { exercise.value = established.afterAnswer() }
        pin.assertIsEnabled().performClick()
        mean.assertIsEnabled().performClick()
        reading.assertExists()
        meaning.assertExists()
    }

    private fun question(): ExerciseUi = runBlocking {
        val catalog = PhraseCatalog.loadBuiltIn(compose.activity)
        val language = checkNotNull(catalog.language("zh-Hant-TW"))
        val phrase = checkNotNull(catalog.phrase("react_005"))
        val answer = phrase.text(language)
        ExerciseUi(
            cue = phrase.meaning,
            cueTag = phrase.meaningTag,
            grammarHint = "",
            languageName = language.name,
            optionTag = language.tag,
            target = answer,
            fullSentenceReading = phrase.reading(language),
            step = ExerciseStep.Choosing(listOf(answer) + phrase.distractors(language), selected = 1),
            readingShown = false,
            readingName = language.readingSystem,
            previousTurnText = phrase.leadIn(language),
            previousTurnReading = phrase.leadInReading(language),
            previousTurnMeaning = phrase.leadInMeaning
        )
    }

    private fun ExerciseUi.afterAnswer(): ExerciseUi {
        val choice = step as ExerciseStep.Choosing
        return copy(step = ExerciseStep.Result(correct = false, options = choice.options, selected = choice.selected))
    }
}
