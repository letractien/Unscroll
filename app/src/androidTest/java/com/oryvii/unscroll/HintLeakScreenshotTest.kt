package com.oryvii.unscroll

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.data.learning.ListenAnswer
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.ui.block.ExerciseCard
import com.oryvii.unscroll.ui.block.ExerciseStep
import com.oryvii.unscroll.ui.block.ExerciseUi
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

/** Renders every question form with both hints switched on, before and after the answer, and checks nothing leaks. */
@RunWith(AndroidJUnit4::class)
class HintLeakScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var started = false
    private val current = androidx.compose.runtime.mutableStateOf<ExerciseUi?>(null)

    private val dir by lazy { File(compose.activity.getExternalFilesDir(null), "shots").apply { mkdirs() } }

    @Test
    fun noHintGivesTheAnswerAwayInAnyForm() {
        val base = base()
        val pin = compose.activity.getString(R.string.exercise_toggle_reading)
        val mean = compose.activity.getString(R.string.exercise_toggle_meaning)
        val failures = mutableListOf<String>()
        val cases = mutableListOf<Triple<String, ExerciseUi, Set<String>>>()
        // Name, card, what must NOT be on screen before the answer ("meaning", "reading").
        for (mode in ExerciseMode.entries) {
            val forbids = when (mode) {
                ExerciseMode.MEANING, ExerciseMode.LISTEN, ExerciseMode.ARRANGE_FROM_PINYIN -> setOf("meaning")
                ExerciseMode.PINYIN, ExerciseMode.CLOZE, ExerciseMode.HAN_CLOZE, ExerciseMode.HAN,
                ExerciseMode.ARRANGE, ExerciseMode.ARRANGE_FROM_MEANING -> setOf("reading")
                else -> emptySet()
            }
            cases += Triple(mode.name, withRealOptions(base, mode), forbids)
        }
        for (answer in listOf(ListenAnswer.HAN, ListenAnswer.PINYIN)) {
            cases += Triple("LISTEN_${answer.name}", withRealOptions(base, ExerciseMode.LISTEN, answer), setOf("meaning"))
        }
        for ((name, card, forbids) in cases) for (reviewing in listOf(true, false)) for (stage in listOf("recall", "choosing")) {
            val options = (card.step as ExerciseStep.Choosing).options
            val step = if (stage == "recall") ExerciseStep.Recall(options) else ExerciseStep.Choosing(options, selected = null)
            val ui = card.copy(step = step, reviewing = reviewing)
            val tag = "${name}_${if (reviewing) "review" else "new"}_$stage"
            show(ui, tag)
            val skip = compose.activity.getString(R.string.exercise_dont_know)
            val hasSkip = compose.onAllNodesWithText(skip).fetchSemanticsNodes().isNotEmpty()
            if (hasSkip != (ui.mode == ExerciseMode.LISTEN)) failures += "$tag: Skip visible=$hasSkip"
            if (ui.mode == ExerciseMode.LISTEN) {
                compose.onNodeWithText(mean).assertIsNotEnabled().assertIsNotSelected()
                compose.onNodeWithText(pin).assertIsEnabled().assertIsSelected()
            }
            if ("meaning" in forbids) {
                // The translation may be a selectable answer, so the chip checks prompt leakage in that case.
                if (ui.mode == ExerciseMode.ARRANGE_FROM_PINYIN && compose.onAllNodesWithText(ui.cue).fetchSemanticsNodes().isNotEmpty()) {
                    failures += "$tag: meaning visible"
                }
                if (ui.mode != ExerciseMode.LISTEN && compose.onAllNodesWithText(mean).fetchSemanticsNodes().isNotEmpty()) {
                    failures += "$tag: Mean chip visible"
                }
            }
            if ("reading" in forbids) {
                if (compose.onAllNodesWithText(checkNotNull(ui.fullSentenceReading)).fetchSemanticsNodes().isNotEmpty()) failures += "$tag: reading visible"
                if (ui.mode !in listOf(ExerciseMode.CLOZE, ExerciseMode.ARRANGE) &&
                    compose.onAllNodesWithText(pin).fetchSemanticsNodes().isNotEmpty()
                ) failures += "$tag: Pin chip visible"
            }
        }
        // The result reveals the hints, including after a listening question.
        for ((name, card, _) in cases) {
            val options = (card.step as ExerciseStep.Choosing).options
            show(card.copy(step = ExerciseStep.Result(correct = true, options = options, selected = options.indexOf(card.target).takeIf { it >= 0 }), reviewing = true), "${name}_result")
            if (card.mode == ExerciseMode.LISTEN) {
                compose.onNodeWithText(mean).assertIsEnabled().assertIsSelected()
                compose.onNodeWithText(pin).assertIsEnabled().assertIsSelected()
            }
        }
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    /** Cloze and arrange cards get the choices and tiles the real engine makes, not stand-ins. */
    private fun withRealOptions(
        base: ExerciseUi,
        mode: ExerciseMode,
        listenAnswer: ListenAnswer = ListenAnswer.MEANING
    ): ExerciseUi = runBlocking {
        val catalog = PhraseCatalog.loadBuiltIn(compose.activity)
        val language = checkNotNull(catalog.language("zh-Hant-TW"))
        val phrase = checkNotNull(catalog.phrase("react_005"))
        val course = catalog.phrases.filter { it.isSentence && it.supports(language) }
        val random = Random(7)
        when (mode) {
            ExerciseMode.MEANING, ExerciseMode.LISTEN -> {
                val byEar = ExerciseEngine.listenByEar(phrase, course, language, listenAnswer, random)
                base.copy(
                    mode = mode,
                    optionTag = when (listenAnswer) {
                        ListenAnswer.MEANING -> phrase.meaningTag
                        ListenAnswer.HAN -> language.tag
                        ListenAnswer.PINYIN -> "en"
                    },
                    studyLanguageTag = language.tag,
                    target = byEar?.target ?: phrase.meaning,
                    fullSentence = phrase.text(language),
                    listenAnswer = listenAnswer,
                    optionReadings = byEar?.readings.orEmpty(),
                    step = ExerciseStep.Choosing(byEar?.options ?: ExerciseEngine.meaningOptions(phrase, course, random), null)
                )
            }
            ExerciseMode.CLOZE, ExerciseMode.HAN_CLOZE -> {
                val p = checkNotNull(catalog.phrase("person_001"))
                val reference = checkNotNull(VocabularyReference.load(compose.activity))
                val q = if (mode == ExerciseMode.CLOZE) {
                    val chunks = ExerciseEngine.hanChunks(p.text(language), reference.wordTexts)
                    checkNotNull(ExerciseEngine.lessonCloze(p, language, reference.lessons.first().words, chunks, random, reference.slotGroups))
                } else checkNotNull(ExerciseEngine.cloze(p, language, random))
                val reading = checkNotNull(p.reading(language))
                val options = q.options.takeIf { mode == ExerciseMode.CLOZE }.orEmpty()
                base.copy(
                    mode = mode, cue = p.meaning, clozeSentence = q.maskedSentence, target = q.answer,
                    fullSentence = p.text(language), fullSentenceReading = reading,
                    clozeReading = if (mode == ExerciseMode.CLOZE) ExerciseEngine.maskedClozeReading(p.text(language), q, reading) else null,
                    optionReadings = options.mapNotNull { text -> reference.word(text)?.let { text to it.pinyin } }.toMap(),
                    step = ExerciseStep.Choosing(options, selected = null)
                )
            }
            ExerciseMode.ARRANGE, ExerciseMode.ARRANGE_FROM_MEANING, ExerciseMode.ARRANGE_FROM_PINYIN -> {
                val q = checkNotNull(ExerciseEngine.arrange(phrase, language, random, wholeSentence = mode.arrangesWholeSentence))
                base.copy(
                    mode = mode, arrangeStart = q.start, arrangeAnswer = q.answer,
                    previousTurnText = phrase.leadIn(language).takeUnless { mode.arrangesWholeSentence },
                    previousTurnMeaning = phrase.leadInMeaning,
                    previousTurnReading = phrase.leadInReading(language),
                    step = ExerciseStep.Choosing(q.tiles, selected = null)
                )
            }
            ExerciseMode.PINYIN, ExerciseMode.HAN -> base.copy(mode = mode, step = ExerciseStep.Choosing(emptyList(), null))
            ExerciseMode.CHOOSE -> base.copy(
                previousTurnText = phrase.leadIn(language),
                previousTurnMeaning = phrase.leadInMeaning,
                previousTurnReading = phrase.leadInReading(language)
            )
        }
    }

    private fun show(ui: ExerciseUi, tag: String) {
        if (!started) {
            started = true
            current.value = ui
            compose.setContent { UnscrollTheme { ExerciseCard(current.value!!, onSelect = {}, onCheck = {}, onGiveUp = {}) } }
        }
        compose.runOnIdle { current.value = ui }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$tag.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun base(): ExerciseUi = runBlocking {
        val catalog = PhraseCatalog.loadBuiltIn(compose.activity)
        val language = checkNotNull(catalog.language("zh-Hant-TW"))
        val phrase = checkNotNull(catalog.phrase("react_005"))
        val answer = phrase.text(language)
        val distractors = phrase.distractors(language)
        val reading = checkNotNull(phrase.reading(language))
        ExerciseUi(
            cue = phrase.meaning,
            cueTag = phrase.meaningTag,
            grammarHint = "",
            languageName = language.name,
            optionTag = language.tag,
            target = answer,
            fullSentenceReading = reading,
            clozeSentence = answer.dropLast(2) + "＿＿",
            arrangeStart = answer.take(1),
            arrangeAnswer = answer.drop(1).map { it.toString() },
            step = ExerciseStep.Choosing(listOf(answer) + distractors, selected = 0),
            optionReadings = (distractors.zip(phrase.distractorReadings(language)) + (answer to reading)).toMap(),
            readingShown = true,
            meaningShown = true,
            readingName = language.readingSystem,
            meaningSwitchable = phrase.isSentence,
            wordCard = !phrase.isSentence
        )
    }
}
