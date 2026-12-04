package com.oryvii.unscroll

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.ui.block.ExerciseCard
import com.oryvii.unscroll.ui.block.ExerciseStep
import com.oryvii.unscroll.ui.block.ExerciseUi
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class SentencePracticeCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun selectingAWordFillsTheBlankAndCheckingRevealsTheSentence() {
        val sample = question(ExerciseMode.CLOZE)
        val masked = checkNotNull(sample.clozeSentence)
        val maskedReading = compose.onNodeWithText(checkNotNull(sample.clozeReading))
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        val wrong = (sample.step as ExerciseStep.Choosing).options.first { it != sample.target }
        val exercise = mutableStateOf(sample)
        compose.setContent {
            UnscrollTheme {
                ExerciseCard(
                    exercise.value,
                    onSelect = { index ->
                        val step = exercise.value.step as ExerciseStep.Choosing
                        exercise.value = exercise.value.copy(step = step.copy(selected = index))
                    },
                    onCheck = {
                        val step = exercise.value.step as ExerciseStep.Choosing
                        exercise.value = exercise.value.copy(
                            step = ExerciseStep.Result(false, options = step.options, selected = step.selected),
                            readingShown = true
                        )
                    },
                    onGiveUp = {},
                    onReadingToggle = { shown -> exercise.value = exercise.value.copy(readingShown = shown) }
                )
            }
        }
        val check = compose.onNodeWithText(compose.activity.getString(R.string.exercise_check))
        check.assertIsNotEnabled()
        compose.onNodeWithText(masked).assertExists()
        maskedReading.assertDoesNotExist()
        pin.assertIsEnabled().assertIsNotSelected().performClick()
        maskedReading.assertExists()
        val meaning = compose.onNodeWithText(sample.cue)
        assertTrue(compose.onNodeWithText(masked).fetchSemanticsNode().boundsInRoot.top < maskedReading.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(maskedReading.fetchSemanticsNode().boundsInRoot.top < meaning.fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithText(checkNotNull(sample.fullSentenceReading)).assertDoesNotExist()
        compose.onNodeWithText(wrong).performClick()
        compose.onNodeWithText(masked.replace("____", wrong)).assertExists()
        check.assertIsEnabled().performClick()
        compose.onNodeWithText(sample.fullSentence).assertExists()
        compose.onNodeWithText(checkNotNull(sample.fullSentenceReading)).assertExists()
    }

    @Test
    fun tilesCanBeRemovedAndCheckRequiresTheWholeSentence() = verifyArrangement(ExerciseMode.ARRANGE)

    @Test
    fun buildTheEntireSentenceFromItsMeaning() = verifyArrangement(ExerciseMode.ARRANGE_FROM_MEANING)

    @Test
    fun buildTheEntireSentenceFromItsPinyin() = verifyArrangement(ExerciseMode.ARRANGE_FROM_PINYIN)

    private fun verifyArrangement(mode: ExerciseMode) {
        val sample = question(mode)
        val exercise = mutableStateOf(sample)
        val played = mutableStateOf<String?>(null)
        compose.setContent {
            UnscrollTheme {
                ExerciseCard(
                    exercise.value,
                    onSelect = {},
                    onCheck = {
                        val step = exercise.value.step as ExerciseStep.Choosing
                        val correct = ExerciseEngine.matches(step.picked.map { step.options[it] }, exercise.value.arrangeAnswer)
                        exercise.value = exercise.value.copy(
                            step = ExerciseStep.Result(correct, options = step.options, picked = step.picked),
                            readingShown = true
                        )
                    },
                    onGiveUp = {},
                    onListenOption = { played.value = it },
                    onToggleTile = { index ->
                        val step = exercise.value.step as ExerciseStep.Choosing
                        val picked = if (index in step.picked) step.picked - index else step.picked + index
                        exercise.value = exercise.value.copy(step = step.copy(picked = picked))
                    }
                )
            }
        }
        val check = compose.onNodeWithText(compose.activity.getString(R.string.exercise_check))
        check.assertIsNotEnabled()
        if (mode.arrangesWholeSentence) {
            val instruction = compose.activity.getString(R.string.exercise_arrange_all_instruction)
            compose.onNodeWithText(instruction).assertExists()
            val pinyinPrompt = mode == ExerciseMode.ARRANGE_FROM_PINYIN
            val meaning = compose.onNodeWithText(sample.cue)
            val pinyin = compose.onNodeWithText(checkNotNull(sample.fullSentenceReading))
            if (pinyinPrompt) {
                pinyin.assertExists()
                meaning.assertDoesNotExist()
            } else {
                meaning.assertExists()
                pinyin.assertDoesNotExist()
            }
        }
        val lastTile = compose.onNodeWithText(sample.arrangeAnswer.last())
        lastTile.performClick()
        check.assertIsNotEnabled()
        lastTile.performClick()
        for (tile in sample.arrangeAnswer.dropLast(1)) compose.onNodeWithText(tile).performClick()
        check.assertIsNotEnabled()
        lastTile.performClick()
        check.assertIsEnabled().performClick()
        val correct = compose.activity.getString(R.string.exercise_correct)
        compose.onNodeWithText(sample.fullSentence).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, correct))
        compose.onNodeWithText(checkNotNull(sample.fullSentenceReading)).assertExists()
        compose.onNodeWithContentDescription(correct).assertDoesNotExist()
        val listen = compose.activity.getString(R.string.exercise_listen_option)
        compose.onNodeWithContentDescription(listen).performClick()
        compose.runOnIdle {
            assertEquals(true, (exercise.value.step as ExerciseStep.Result).correct)
            assertEquals(sample.fullSentence, played.value)
        }
    }

    @Test
    fun typingUsesTheRequiredMeaningWithoutOfferingAnAnswerHint() {
        val exercise = mutableStateOf(question(ExerciseMode.HAN).copy(meaningShown = false))
        compose.setContent {
            UnscrollTheme { ExerciseCard(exercise.value, onSelect = {}, onCheck = {}, onGiveUp = {}) }
        }
        val mean = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_meaning))
        val pin = compose.onNodeWithText(compose.activity.getString(R.string.exercise_toggle_reading))
        for (mode in listOf(ExerciseMode.HAN, ExerciseMode.HAN_CLOZE)) {
            val question = question(mode).copy(meaningShown = false, lockMeaningUntilAnswered = true)
            compose.runOnIdle { exercise.value = question }
            mean.assertDoesNotExist()
            pin.assertDoesNotExist()
            compose.onNodeWithText(question.cue).assertExists()
        }
    }

    private fun question(mode: ExerciseMode): ExerciseUi = runBlocking {
        val catalog = PhraseCatalog.loadBuiltIn(compose.activity)
        val language = checkNotNull(catalog.language("zh-Hant-TW"))
        val phrase = checkNotNull(catalog.phrase("person_001"))
        val sentence = phrase.text(language)
        val reference = checkNotNull(VocabularyReference.load(compose.activity))
        val chunks = ExerciseEngine.hanChunks(sentence, reference.wordTexts)
        val cloze = checkNotNull(ExerciseEngine.lessonCloze(phrase, language, reference.lessons.first().words, chunks, Random(7)))
        val arrange = checkNotNull(ExerciseEngine.arrange(
            phrase, language, Random(7), chunks.map { it.text }, wholeSentence = mode.arrangesWholeSentence
        ))
        val reading = checkNotNull(phrase.reading(language))
        ExerciseUi(
            mode = mode,
            cue = phrase.meaning,
            cueTag = phrase.meaningTag,
            grammarHint = "",
            languageName = language.name,
            optionTag = language.tag,
            target = if (mode == ExerciseMode.CLOZE) cloze.answer else sentence,
            fullSentence = sentence,
            fullSentenceReading = reading,
            readingName = language.readingSystem,
            readingShown = false,
            lockReadingUntilAnswered = true,
            clozeSentence = cloze.maskedSentence,
            clozeReading = ExerciseEngine.maskedClozeReading(sentence, cloze, reading),
            arrangeStart = arrange.start,
            arrangeAnswer = arrange.answer,
            step = ExerciseStep.Choosing(
                when {
                    mode == ExerciseMode.CLOZE -> cloze.options
                    mode.usesTiles -> arrange.tiles
                    else -> emptyList()
                },
                selected = null
            )
        )
    }
}
