package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinAnswerTest {
    @Test
    fun sentencePracticeAcceptsDictionaryTonesAndSpokenToneChanges() {
        val catalog = TestCatalog.full
        val chinese = catalog.languages.single { it.readingSystem == "pinyin" }
        fun readings(id: String): List<String> {
            val card = catalog.phrases.single { it.id == id }
            return listOf(checkNotNull(card.reading(chinese))) + card.alternativeReadings(chinese)
        }

        val negation = readings("person_003")
        assertTrue(PinyinAnswer.matches("ta1 bu2 shi4 yi1 sheng1", negation))
        assertTrue(PinyinAnswer.matches("ta1 bu4 shi4 yi1 sheng1", negation))
        assertFalse(PinyinAnswer.matches("ta1 bu1 shi4 yi1 sheng1", negation))

        val numeral = readings("count_001")
        assertTrue(PinyinAnswer.matches("wo3 you3 yi4 ben3 shu1", numeral))
        assertTrue(PinyinAnswer.matches("wo3 you3 yi1 ben3 shu1", numeral))
        assertFalse(PinyinAnswer.matches("wo3 you3 yi2 ben3 shu1", numeral))
    }

    private val reading = listOf("lǎo shī")

    @Test
    fun marksOrNumbersForEveryToneAreAccepted() {
        assertTrue(PinyinAnswer.matches("lǎo shī", reading))
        assertTrue(PinyinAnswer.matches("lao3 shi1", reading))
        assertTrue(PinyinAnswer.matches("lao3shi1", reading))
        assertTrue(PinyinAnswer.matches("LAO3 SHI1", reading))
    }

    @Test
    fun aMissingOrWrongToneIsWrong() {
        // This is why the prompt says that tones are needed: "lao shi" has the right letters and is still wrong.
        assertFalse(PinyinAnswer.matches("lao shi", reading))
        assertFalse(PinyinAnswer.matches("lao2 shi1", reading))
        assertFalse(PinyinAnswer.matches("lǎo shí", reading))
    }

    @Test
    fun wrongLettersOrSyllableCountAreWrong() {
        assertFalse(PinyinAnswer.matches("lao3", reading))
        assertFalse(PinyinAnswer.matches("lao3 shi1 ma5", reading))
        assertFalse(PinyinAnswer.matches("", reading))
    }

    @Test
    fun aNeutralToneNeedsNoMark() {
        assertTrue(PinyinAnswer.matches("de", listOf("de")))
        assertTrue(PinyinAnswer.matches("de5", listOf("de")))
        assertFalse(PinyinAnswer.matches("de1", listOf("de")))
    }
}
