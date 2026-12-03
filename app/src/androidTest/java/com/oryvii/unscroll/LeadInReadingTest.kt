package com.oryvii.unscroll

import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.ExerciseMode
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
    fun hidingMeaningKeepsTheTeacherContextAndTheSameReviewedChoices() {
        val question = question("react_001").copy(meaningShown = true)
        val exercise = mutableStateOf(question)
        val translation = compose.onNodeWithText(question.cue)
        val leadIn = compose.onNodeWithText(checkNotNull(question.previousTurnText))
        val localizedOptions = (question.step as ExerciseStep.Choosing).options.map { compose.onNodeWithText(it) }
        showExercise(exercise)

        translation.assertExists()
        compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning)).assertIsEnabled().performClick()
        translation.assertDoesNotExist()
        leadIn.assertExists()
        localizedOptions.forEach { it.assertExists() }
    }

    @Test
    fun aWordChoiceKeepsItsOnlyPromptWhenTheSavedMeaningPreferenceIsOff() {
        val question = question("vocaba_050").copy(meaningShown = false, reviewing = true)
        val exercise = mutableStateOf(question)
        val translation = compose.onNodeWithText(question.cue)
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        showExercise(exercise)

        translation.assertExists()
        mean.assertIsSelected().assertIsNotEnabled()
        compose.runOnIdle { exercise.value = question.afterAnswer() }
        mean.assertIsEnabled().performClick()
        translation.assertDoesNotExist()
    }

    @Test
    fun freshChoiceResultRevealsEveryReadingAndLetsBothHintsBeToggled() {
        val question = question().copy(meaningShown = false)
        val exercise = mutableStateOf(question)
        val readings = (question.optionReadings.values + checkNotNull(question.previousTurnReading)).map {
            compose.onNodeWithText(it)
        }
        val meanings = listOf(question.cue, checkNotNull(question.previousTurnMeaning)).map { compose.onNodeWithText(it) }
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        showExercise(exercise)

        readings.forEach { it.assertDoesNotExist() }
        meanings.forEach { it.assertDoesNotExist() }
        // Correct, incorrect and skipped choices must reveal the same content.
        for ((correct, selected) in listOf(true to 0, false to 1, false to null)) {
            compose.runOnIdle { exercise.value = question.afterAnswer(correct, selected) }
            readings.forEach { it.assertExists() }
            meanings.forEach { it.assertExists() }
            pin.assertIsEnabled().assertIsSelected().performClick()
            readings.forEach { it.assertDoesNotExist() }
            meanings.forEach { it.assertExists() }
            mean.assertIsEnabled().assertIsSelected().performClick()
            meanings.forEach { it.assertDoesNotExist() }
            pin.performClick()
            readings.forEach { it.assertExists() }
            mean.performClick()
            meanings.forEach { it.assertExists() }
        }
    }

    @Test
    fun allOtherModesShowAndToggleTheAnswerMeaningAndPinyin() {
        val question = question().copy(
            previousTurnText = null,
            previousTurnReading = null,
            previousTurnMeaning = null,
            optionReadings = emptyMap(),
            wordCard = true,
            meaningShown = false,
            step = ExerciseStep.Choosing(emptyList(), selected = null)
        )
        val exercise = mutableStateOf(question)
        val reading = compose.onNodeWithText(checkNotNull(question.fullSentenceReading))
        val meaning = compose.onNodeWithText(question.cue)
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        showExercise(exercise)

        for (mode in ExerciseMode.entries.filter { it != ExerciseMode.CHOOSE }) {
            compose.runOnIdle { exercise.value = question.copy(mode = mode).afterAnswer() }
            reading.assertExists()
            meaning.assertExists()
            pin.assertIsEnabled().assertIsSelected().performClick()
            reading.assertDoesNotExist()
            mean.assertIsEnabled().assertIsSelected().performClick()
            meaning.assertDoesNotExist()
        }
    }

    @Test
    fun bothHintsStayEnabledThroughEarlyReviewsAndUnlockAfterChecking() {
        val question = question().copy(reviewing = true, meaningShown = false, meaningSwitchable = true)
        val exercise = mutableStateOf(question)
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        val reading = compose.onNodeWithText(checkNotNull(question.previousTurnReading))
        val meaning = compose.onNodeWithText(checkNotNull(question.previousTurnMeaning))
        showExercise(exercise)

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
        reading.assertExists()
        meaning.assertExists()
        pin.assertIsEnabled().performClick()
        mean.assertIsEnabled().performClick()
        reading.assertDoesNotExist()
        meaning.assertDoesNotExist()
    }

    private fun showExercise(exercise: MutableState<ExerciseUi>) {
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
    }

    private fun question(id: String = "react_005"): ExerciseUi = runBlocking {
        val catalog = PhraseCatalog.loadBuiltIn(compose.activity)
        val language = checkNotNull(catalog.language("zh-Hant-TW"))
        val phrase = checkNotNull(catalog.phrase(id))
        val answer = phrase.text(language)
        val distractors = phrase.distractors(language)
        val answerReading = checkNotNull(phrase.reading(language))
        ExerciseUi(
            cue = phrase.meaning,
            cueTag = phrase.meaningTag,
            grammarHint = "",
            languageName = language.name,
            optionTag = language.tag,
            target = answer,
            fullSentenceReading = answerReading,
            step = ExerciseStep.Choosing(listOf(answer) + distractors, selected = 1),
            optionReadings = (distractors.zip(phrase.distractorReadings(language)) + (answer to answerReading)).toMap(),
            readingShown = false,
            readingName = language.readingSystem,
            previousTurnText = phrase.leadIn(language),
            previousTurnReading = phrase.leadInReading(language),
            previousTurnMeaning = phrase.leadInMeaning,
            meaningSwitchable = phrase.isSentence,
            wordCard = !phrase.isSentence
        )
    }

    private fun ExerciseUi.afterAnswer(correct: Boolean = false, selected: Int? = null): ExerciseUi {
        val choice = step as ExerciseStep.Choosing
        return withResult(ExerciseStep.Result(correct = correct, options = choice.options, selected = selected))
    }
}
