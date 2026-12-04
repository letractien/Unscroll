package com.oryvii.unscroll

import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.ExerciseHintPhase
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.ListenAnswer
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.ui.block.ExerciseCard
import com.oryvii.unscroll.ui.block.ExerciseStep
import com.oryvii.unscroll.ui.block.ExerciseUi
import com.oryvii.unscroll.ui.block.withSavedHints
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LeadInReadingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun eachPhaseRemembersItsMeaningButPinyinOnlyLastsForTheCardUntilTheAnswer() {
        val settings = LearningSettingsStore(compose.activity)
        val tag = "zh-Hant-TW-x-hinttest"
        for (phase in ExerciseHintPhase.entries) settings.setExerciseMeaning(tag, phase, true)
        settings.setExerciseReading(tag, ExerciseHintPhase.RESULT, true)
        val question = question().copy(studyLanguageTag = tag)
        val next = question("react_001").copy(studyLanguageTag = tag)
        val options = (question.step as ExerciseStep.Choosing).options
        val exercise = mutableStateOf(question.afterAnswer().withSavedHints(settings))
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        // Before the answer the pinyin follows the learning switch, whatever the learner tapped on an earlier card.
        val pinBefore = settings.showReading()
        fun pinBeforeTheAnswer() = if (pinBefore) pin.assertIsSelected() else pin.assertIsNotSelected()
        showExercise(exercise, settings)

        mean.assertIsSelected().performClick()
        pin.assertIsSelected().performClick()
        compose.onNodeWithText(question.cue).assertDoesNotExist()
        compose.onNodeWithText(checkNotNull(question.previousTurnReading)).assertDoesNotExist()

        compose.runOnIdle { exercise.value = question.copy(step = ExerciseStep.Recall(options)).withSavedHints(settings) }
        mean.assertIsSelected()
        compose.runOnIdle { assertTrue(exercise.value.optionalMeaningShown) }
        mean.performClick()
        compose.runOnIdle { assertFalse(exercise.value.optionalMeaningShown) }
        pinBeforeTheAnswer()

        compose.runOnIdle { exercise.value = question.withSavedHints(settings) }
        mean.assertIsSelected()
        pinBeforeTheAnswer()
        pin.performClick()

        val reopened = LearningSettingsStore(compose.activity)
        compose.runOnIdle { exercise.value = next.afterAnswer().withSavedHints(reopened) }
        mean.assertIsNotSelected()
        pin.assertIsNotSelected()
        compose.onNodeWithText(next.cue).assertDoesNotExist()
        compose.onNodeWithText(checkNotNull(next.previousTurnReading)).assertDoesNotExist()
        compose.runOnIdle { exercise.value = next.withSavedHints(reopened) }
        mean.assertIsSelected()
        pinBeforeTheAnswer()
        compose.runOnIdle { exercise.value = next.copy(step = ExerciseStep.Recall(options)).withSavedHints(reopened) }
        mean.assertIsNotSelected()
        pinBeforeTheAnswer()
    }

    @Test
    fun listeningOffersPinyinWhileTheMeaningStaysLockedUntilTheResult() {
        val settings = LearningSettingsStore(compose.activity)
        val tag = "zh-Hant-TW-x-listen-result"
        settings.setExerciseReading(tag, ExerciseHintPhase.RESULT, false)
        settings.setExerciseMeaning(tag, ExerciseHintPhase.RESULT, false)
        val question = question().copy(
            studyLanguageTag = tag,
            mode = ExerciseMode.LISTEN,
            reviewing = true,
            previousTurnText = null,
            lockReadingUntilAnswered = true,
            readingShown = false,
            meaningShown = true
        )
        val options = (question.step as ExerciseStep.Choosing).options
        val exercise = mutableStateOf(question)
        val reading = compose.onNodeWithText(checkNotNull(question.fullSentenceReading))
        val meaning = compose.onNodeWithText(question.cue)
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        val skip = compose.onNodeWithText(compose.activity.getString(R.string.exercise_dont_know))
        val showChoices = compose.onNodeWithText(compose.activity.getString(R.string.exercise_listen_choices))
        var skips = 0
        showExercise(exercise, onGiveUp = { skips++ })

        for (answer in ListenAnswer.entries) {
            val listening = question.copy(listenAnswer = answer)
            val recall = listening.copy(step = ExerciseStep.Recall(options))
            compose.runOnIdle { exercise.value = recall }
            showChoices.assertIsNotEnabled()
            for (phase in listOf(recall, listening)) {
                compose.runOnIdle { exercise.value = phase }
                pin.assertIsEnabled().assertIsNotSelected()
                mean.assertIsNotEnabled().assertIsNotSelected()
                reading.assertDoesNotExist()
                meaning.assertDoesNotExist()
                assertFalse(phase.showsReadingBeforeAnswer)
                pin.performClick()
                reading.assertExists()
                meaning.assertDoesNotExist()
                compose.runOnIdle { assertTrue(exercise.value.showsReadingBeforeAnswer) }
                pin.performClick()
                reading.assertDoesNotExist()
                skip.assertIsEnabled().performClick()
            }

            compose.runOnIdle { exercise.value = listening.afterAnswer().withSavedHints(settings) }
            skip.assertDoesNotExist()
            pin.assertIsEnabled().assertIsSelected()
            mean.assertIsEnabled().assertIsSelected()
            meaning.assertExists()
            assertSentenceOrder(question)
            pin.performClick()
            mean.performClick()
            reading.assertDoesNotExist()
            meaning.assertDoesNotExist()
        }
        compose.runOnIdle { assertEquals(2 * ListenAnswer.entries.size, skips) }
    }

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
        val question = question().copy(meaningShown = false, grammarHint = "Subject + verb")
        val formula = compose.onNodeWithText(question.grammarHint)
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
            formula.assertExists()
            readings.forEach { it.assertExists() }
            meanings.forEach { it.assertExists() }
            assertSentenceOrder(question)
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

        for (mode in ExerciseMode.entries - setOf(ExerciseMode.CHOOSE, ExerciseMode.LISTEN, ExerciseMode.HAN)) {
            compose.runOnIdle { exercise.value = question.copy(mode = mode).afterAnswer() }
            reading.assertExists()
            meaning.assertExists()
            assertSentenceOrder(question)
            pin.assertIsEnabled().assertIsSelected().performClick()
            reading.assertDoesNotExist()
            mean.assertIsEnabled().assertIsSelected().performClick()
            meaning.assertDoesNotExist()
        }
        compose.runOnIdle { exercise.value = question.copy(mode = ExerciseMode.HAN).afterAnswer() }
        assertSentenceOrder(question)
    }

    private fun assertSentenceOrder(question: ExerciseUi) {
        fun top(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)
            .fetchSemanticsNodes().minOf { it.boundsInRoot.top }
        val chinese = top(question.fullSentence)
        val reading = top(checkNotNull(question.fullSentenceReading))
        val meaning = top(question.cue)
        assertTrue("Expected Chinese, pinyin, then meaning for ${question.mode}", chinese < reading && reading < meaning)
    }

    @Test
    fun sentenceChoicesKeepPinyinAvailableWhenTheMeaningLocks() {
        val question = question().copy(reviewing = true, meaningShown = false, meaningSwitchable = true)
        val exercise = mutableStateOf(question)
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        val reading = compose.onNodeWithText(checkNotNull(question.previousTurnReading))
        val meaning = compose.onNodeWithText(checkNotNull(question.previousTurnMeaning))
        showExercise(exercise)

        fun atStage(stage: Int) = question.copy(
            lockReadingUntilAnswered = !ExerciseEngine.readingVisible(stage),
            lockMeaningUntilAnswered = !ExerciseEngine.meaningVisible(stage)
        )
        // Stage 1: both hints are free to use.
        compose.runOnIdle { exercise.value = atStage(1) }
        pin.assertIsEnabled().performClick()
        mean.assertIsEnabled().performClick()
        reading.assertExists()
        meaning.assertExists()
        for (stage in 2..3) {
            compose.runOnIdle { exercise.value = atStage(stage) }
            pin.assertIsEnabled().assertIsNotSelected().performClick()
            mean.assertIsNotEnabled()
            reading.assertExists()
            meaning.assertDoesNotExist()
        }
        compose.runOnIdle { exercise.value = atStage(3).afterAnswer() }
        reading.assertExists()
        meaning.assertExists()
        pin.assertIsEnabled().performClick()
        mean.assertIsEnabled().performClick()
        reading.assertDoesNotExist()
        meaning.assertDoesNotExist()
    }

    private fun showExercise(
        exercise: MutableState<ExerciseUi>,
        settings: LearningSettingsStore? = null,
        onGiveUp: () -> Unit = {}
    ) {
        compose.setContent {
            UnscrollTheme {
                ExerciseCard(
                    exercise.value,
                    onSelect = {},
                    onCheck = {},
                    onGiveUp = onGiveUp,
                    onReadingToggle = { shown ->
                        val current = exercise.value
                        settings?.setExerciseReading(current.studyLanguageTag, current.hintPhase, shown)
                        exercise.value = current.copy(readingShown = shown)
                    },
                    onMeaningToggle = { shown ->
                        val current = exercise.value
                        settings?.setExerciseMeaning(current.studyLanguageTag, current.hintPhase, shown)
                        exercise.value = current.copy(meaningShown = shown)
                    }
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
        return copy(
            meaningShown = true,
            readingShown = readingName != null,
            step = ExerciseStep.Result(correct = correct, options = choice.options, selected = selected)
        )
    }
}
