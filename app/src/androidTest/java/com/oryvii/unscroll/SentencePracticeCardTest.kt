package com.oryvii.unscroll

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
                    onGiveUp = {}
                )
            }
        }
        val check = compose.onNodeWithText(compose.activity.getString(R.string.exercise_check))
        check.assertIsNotEnabled()
        compose.onNodeWithText(masked).assertExists()
        compose.onNodeWithText(wrong).performClick()
        compose.onNodeWithText(masked.replace("____", wrong)).assertExists()
        check.assertIsEnabled().performClick()
        compose.onNodeWithText(sample.fullSentence).assertExists()
        compose.onNodeWithText(checkNotNull(sample.fullSentenceReading)).assertExists()
    }

    @Test
    fun tilesCanBeRemovedAndCheckRequiresTheWholeSentence() {
        val sample = question(ExerciseMode.ARRANGE)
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
        val student = compose.onNodeWithText(sample.arrangeAnswer.last())
        student.performClick()
        check.assertIsNotEnabled()
        student.performClick()
        compose.onNodeWithText(sample.arrangeAnswer.first()).performClick()
        student.performClick()
        check.assertIsEnabled().performClick()
        compose.onNodeWithText(sample.fullSentence).assertExists()
        compose.onNodeWithText(checkNotNull(sample.fullSentenceReading)).assertExists()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.exercise_correct)).assertExists()
        val listen = compose.activity.getString(R.string.exercise_listen_option)
        compose.onNodeWithContentDescription(listen).performClick()
        compose.runOnIdle {
            assertEquals(true, (exercise.value.step as ExerciseStep.Result).correct)
            assertEquals(sample.fullSentence, played.value)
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
        val arrange = checkNotNull(ExerciseEngine.arrange(phrase, language, Random(7), chunks.map { it.text }))
        ExerciseUi(
            mode = mode,
            cue = phrase.meaning,
            cueTag = phrase.meaningTag,
            grammarHint = "",
            languageName = language.name,
            optionTag = language.tag,
            target = if (mode == ExerciseMode.CLOZE) cloze.answer else sentence,
            fullSentence = sentence,
            fullSentenceReading = phrase.reading(language),
            readingName = language.readingSystem,
            readingShown = false,
            clozeSentence = cloze.maskedSentence,
            arrangeStart = arrange.start,
            arrangeAnswer = arrange.answer,
            step = ExerciseStep.Choosing(if (mode == ExerciseMode.CLOZE) cloze.options else arrange.tiles, selected = null)
        )
    }
}
