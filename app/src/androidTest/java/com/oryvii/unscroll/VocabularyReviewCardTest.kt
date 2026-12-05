package com.oryvii.unscroll

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.data.learning.VocabularyWord
import com.oryvii.unscroll.ui.block.ExerciseCard
import com.oryvii.unscroll.ui.block.ExerciseStep
import com.oryvii.unscroll.ui.block.ExerciseUi
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VocabularyReviewCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun wrongChoiceRevealsTheWordAndCanFlipBackToTheCheckedQuestion() {
        val (word, distractor) = words()
        val initialQuestion = question(word, ExerciseMode.CHOOSE, listOf(distractor.text, word.text))
        val exercise = mutableStateOf(initialQuestion)
        val lastPlayed = mutableStateOf<String?>(null)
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
                            step = ExerciseStep.Result(false, options = step.options, selected = step.selected)
                        )
                    },
                    onGiveUp = {},
                    onListenOption = { lastPlayed.value = it },
                    onNextQuestion = { exercise.value = question(distractor, ExerciseMode.CHOOSE, listOf(distractor.text, word.text)) }
                )
            }
        }

        val seeQuestion = label(R.string.vocabulary_see_question)
        val reviewWord = label(R.string.vocabulary_review_word)
        val next = label(R.string.exercise_next)
        val lastCharacter = word.characters.last()
        val lastMnemonic = compose.onNodeWithText(lastCharacter.mnemonic)
        lastMnemonic.assertDoesNotExist()
        reviewWord.assertDoesNotExist()
        seeQuestion.assertDoesNotExist()
        compose.onNodeWithText(distractor.text).performClick()
        label(R.string.exercise_check).performClick()

        label(R.string.exercise_incorrect).assertIsDisplayed()
        compose.onNodeWithText(word.text).assertIsDisplayed()
        compose.onNodeWithText(word.pinyin).assertIsDisplayed()
        compose.onNodeWithText(word.meaning).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.vocabulary_han_viet, word.hanViet)).assertIsDisplayed()
        val listen = compose.activity.getString(R.string.exercise_listen_option)
        compose.onNodeWithContentDescription(listen).performClick()
        compose.runOnIdle { assertEquals(word.text, lastPlayed.value) }

        lastMnemonic.performScrollTo().assertIsDisplayed()
        val radical = compose.activity.getString(R.string.vocabulary_radical, lastCharacter.radical, lastCharacter.radicalName)
        compose.onNodeWithText(radical).assertExists()
        compose.onNodeWithText(lastCharacter.structure.last()).assertExists()
        next.assertIsDisplayed()
        seeQuestion.performClick()
        lastMnemonic.assertDoesNotExist()
        compose.onNodeWithText(distractor.text).assertIsNotEnabled()
        reviewWord.performClick()
        compose.onNodeWithText(word.text).assertIsDisplayed()
        next.performClick()
        seeQuestion.assertDoesNotExist()
        lastMnemonic.assertDoesNotExist()
    }

    @Test
    fun checkingPinyinShowsTheSameReviewFace() {
        val word = words().first()
        val exercise = mutableStateOf(question(word, ExerciseMode.PINYIN))
        compose.setContent {
            UnscrollTheme {
                ExerciseCard(
                    exercise.value,
                    onSelect = {},
                    onCheck = {
                        val step = exercise.value.step as ExerciseStep.Choosing
                        exercise.value = exercise.value.copy(step = ExerciseStep.Result(true, typed = step.typed))
                    },
                    onGiveUp = {},
                    onType = { typed ->
                        val step = exercise.value.step as ExerciseStep.Choosing
                        exercise.value = exercise.value.copy(step = step.copy(typed = typed))
                    }
                )
            }
        }
        val pinyin = compose.onNodeWithText(word.pinyin)
        pinyin.assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput(word.pinyin)
        label(R.string.exercise_check).performClick()
        label(R.string.exercise_correct).assertIsDisplayed()
        pinyin.assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        label(R.string.vocabulary_see_question).assertIsDisplayed()
    }

    private fun label(id: Int) = compose.onNodeWithText(compose.activity.getString(id))

    private fun words() = runBlocking { checkNotNull(VocabularyReference.load(compose.activity)).lessons.first().words }

    private fun question(word: VocabularyWord, mode: ExerciseMode, options: List<String> = emptyList()) = ExerciseUi(
        mode = mode,
        cue = word.meaning,
        cueTag = "vi",
        grammarHint = "",
        languageName = "Chinese",
        optionTag = "zh-Hant-TW",
        target = if (mode == ExerciseMode.PINYIN) word.pinyin else word.text,
        fullSentence = word.text,
        fullSentenceReading = word.pinyin,
        step = ExerciseStep.Choosing(options, selected = null),
        readingName = "pinyin",
        readingShown = false,
        vocabulary = word,
        wordCard = true
    )
}
