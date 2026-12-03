package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinAnswerTest {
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
