package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

class CustomPhrasesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val catalog = TestCatalog.catalog
    private val first = catalog.languages[0]
    private val second = catalog.languages[1]
    private val meaning = catalog.meaningLanguage

    private var now = 1_700_000_000_000L
    private fun store(file: File = File(folder.root, "custom.json")) = CustomPhraseStore(file, meaning) { now }

    private fun entry(language: StudyLanguage = first, text: String = "A sentence of my own.", mean: String = "Một câu của tôi.",
                      reading: String = "", grammar: String = "", note: String = "") =
        CustomPhrase("", language.tag, text, mean, reading, grammar, note)

    @Test
    fun aSavedSentenceComesBackWithEveryFieldAndAFreshId() {
        val store = store()
        val added = store.add(entry(second, "Text.", "Nghĩa.", reading = "Reading.", grammar = "S + V + O", note = "Ghi chú."))
        assertTrue(added.id.startsWith("${CustomPhrase.ID_PREFIX}_"))
        assertEquals(listOf(added), store.read())
    }

    @Test
    fun optionalFieldsMayBeEmptyAndAreNotWritten() {
        val store = store()
        store.add(entry())
        val read = store.read().single()
        assertEquals("", read.reading)
        assertEquals("", read.grammar)
        assertEquals("", read.note)
        val raw = File(folder.root, "custom.json").readText()
        assertFalse("reading" in raw)
        assertFalse("grammar" in raw)
        assertFalse("note" in raw)
    }

    @Test
    fun aRemovedIdIsNeverReusedEvenWhenTheClockGoesBack() {
        val store = store()
        val a = store.add(entry(text = "One."))
        val b = store.add(entry(text = "Two."))
        store.remove(b.id)
        now -= 10_000_000
        val c = store.add(entry(text = "Three."))
        assertNotEquals(a.id, c.id)
        assertNotEquals(b.id, c.id)
        assertEquals(listOf(a.id, c.id), store.read().map { it.id })
    }

    @Test
    fun aDamagedFileOrEntryNeverBreaksReading() {
        val file = File(folder.root, "custom.json")
        file.writeText("this is not json")
        assertEquals(emptyList<CustomPhrase>(), store(file).read())
        file.writeText("""[{"id":"my_1","text":{"${first.tag}":"Ok.","$meaning":"Tốt."}},{"id":"my_2","text":{"$meaning":"Missing."}}, 7]""")
        // The entry that is complete is read; the incomplete ones are skipped or end the list, never throw.
        assertTrue(store(file).read().size <= 1)
    }

    @Test
    fun problemsNameWhatIsMissing() {
        val languages = catalog.languages
        assertEquals(emptyList<CustomPhrase.Problem>(), entry().problems(languages))
        assertEquals(listOf(CustomPhrase.Problem.TEXT), entry(text = " ").problems(languages))
        assertEquals(listOf(CustomPhrase.Problem.MEANING), entry(mean = "").problems(languages))
        assertEquals(listOf(CustomPhrase.Problem.LANGUAGE), CustomPhrase("", "zz-ZZ", "A.", "B.").problems(languages))
        assertEquals(listOf(CustomPhrase.Problem.TOO_LONG), entry(note = "x".repeat(CustomPhrase.MAX_LENGTH + 1)).problems(languages))
    }

    private fun withCustom(vararg entries: CustomPhrase): Catalog {
        val store = store()
        entries.forEach { store.add(it) }
        return CustomPhrases.merge(catalog, store.read(), "My sentences")
    }

    @Test
    fun aCustomSentenceHasOnlyItsOwnLanguageAndNeedsNoOptionalPart() {
        val merged = withCustom(entry(second, "Second language text.", "Nghĩa của câu."))
        val mine = merged.phrases.single { it.isCustom }
        assertTrue(mine.supports(second))
        assertFalse(mine.supports(first))
        assertEquals("", mine.grammar(second))
        assertEquals("", mine.note)
        assertEquals(null, mine.reading(second))
        assertTrue(mine.inTrackOf(second))
        assertFalse(mine.inTrackOf(first))
        // Built-in sentences keep one text in every study language.
        assertTrue(catalog.phrases.all { p -> catalog.languages.all { p.supports(it) } })
    }

    @Test
    fun theSourceDecidesWhichSentencesAreStudiedAndALanguageWithNoneOfMineFallsBack() {
        val merged = withCustom(entry(second, "Second language text.", "Nghĩa của câu."))
        val samples = merged.studyTrack(second, LearningSource.SAMPLES)
        assertTrue(samples.none { it.isCustom })
        assertTrue(samples.isNotEmpty())
        // Mine: only my sentence for the language that has one...
        assertEquals(listOf(true), merged.studyTrack(second, LearningSource.MINE).map { it.isCustom })
        // ...and the built-in track for the language that has none.
        assertEquals(merged.studyTrack(first, LearningSource.SAMPLES), merged.studyTrack(first, LearningSource.MINE))
        assertTrue(merged.studyTrack(first, LearningSource.MINE).none { it.isCustom })
    }

    @Test
    fun myChineseSentencesUseOneAllowanceInsteadOfTheBuiltInWordAllowance() {
        val builtIn = TestCatalog.full
        val chinese = builtIn.languages.first { it.readingSystem == "pinyin" }
        val sample = builtIn.studyTrack(chinese, LearningSource.SAMPLES).first { it.isSentence }
        val own = entry(chinese, sample.text(chinese), sample.meaning, sample.reading(chinese).orEmpty()).copy(id = "own-quota")
        val merged = CustomPhrases.merge(builtIn, listOf(own), "Own practice")

        val samples = merged.phrases.studyTrack(chinese, LearningSource.SAMPLES)
        val mine = merged.phrases.studyTrack(chinese, LearningSource.MINE)
        assertTrue(SentenceUnlock.usesWordsFirst(samples))
        assertFalse(SentenceUnlock.usesWordsFirst(mine))
        assertEquals(listOf(own.id), mine.map { it.id })
        assertEquals(null, CourseLesson.active(mine, emptySet()))
        assertEquals(mine, merged.studyTrack(chinese, LearningSource.MINE))
    }

    @Test
    fun aQuestionAboutACustomSentenceStillGetsFourOptionsFromTheBuiltInOnes() {
        val merged = withCustom(entry(second, "Second language text.", "Nghĩa của câu."))
        val mine = merged.phrases.single { it.isCustom }
        val pool = merged.phrases.filter { it.supports(second) }
        val options = ExerciseEngine.options(mine, pool, second, hard = false, Random(1))
        assertEquals(ExerciseEngine.OPTION_COUNT, options.size)
        assertTrue(mine.text(second) in options)
    }

    @Test
    fun customSentencesDoNotTouchTheBuiltInContentOrItsIds() {
        val merged = withCustom(entry(), entry(second, "Another text.", "Nghĩa khác."))
        assertEquals(catalog.phrases.size + 2, merged.phrases.size)
        assertEquals(merged.phrases.size, merged.phrases.map { it.id }.toSet().size)
        assertTrue(merged.categories.any { it.id == CustomPhrase.CATEGORY_ID })
        assertTrue(catalog.categories.none { it.id == CustomPhrase.CATEGORY_ID })
        // An id such as my_123 can never be the id of a built-in category prefix.
        assertTrue(catalog.categories.none { it.idPrefix == CustomPhrase.ID_PREFIX })
    }

    @Test
    fun theMeaningLocksOneStageBeforeTheReading() {
        assertTrue(ExerciseEngine.meaningVisible(0))
        assertTrue(ExerciseEngine.meaningVisible(ExerciseEngine.MEANING_HIDDEN_FROM_STAGE - 1))
        assertFalse(ExerciseEngine.meaningVisible(ExerciseEngine.MEANING_HIDDEN_FROM_STAGE))
        assertTrue(ExerciseEngine.MEANING_HIDDEN_FROM_STAGE < ExerciseEngine.READING_HIDDEN_FROM_STAGE)
        // At the stages between the two cutoffs only the reading is left.
        for (stage in ExerciseEngine.MEANING_HIDDEN_FROM_STAGE until ExerciseEngine.READING_HIDDEN_FROM_STAGE) {
            assertTrue(ExerciseEngine.readingVisible(stage))
            assertFalse(ExerciseEngine.meaningVisible(stage))
        }
        assertFalse(ExerciseEngine.meaningVisible(ReviewSchedule.MASTERED_STAGE))
    }

    @Test
    fun theReadingStaysAvailableUntilTwoScheduledReviewsSucceed() {
        assertTrue(ExerciseEngine.readingVisible(0))
        assertFalse(ExerciseEngine.readingVisible(ExerciseEngine.READING_HIDDEN_FROM_STAGE))
        assertFalse(ExerciseEngine.readingVisible(ReviewSchedule.MASTERED_STAGE))
        val remembered = ReviewSchedule.rate(ReviewSchedule.firstSeen("x_001", second.tag, 0L), true, 1L)
        val firstReview = ReviewSchedule.rate(remembered, true, remembered.nextReviewAt)
        val secondReview = ReviewSchedule.rate(firstReview, true, firstReview.nextReviewAt)
        assertTrue(ExerciseEngine.readingVisible(remembered.reviewStage))
        assertTrue(ExerciseEngine.readingVisible(firstReview.reviewStage))
        assertFalse(ExerciseEngine.readingVisible(secondReview.reviewStage))
        val missed = ReviewSchedule.rate(secondReview, false, secondReview.nextReviewAt)
        assertTrue(ExerciseEngine.readingVisible(missed.reviewStage))
    }
}
