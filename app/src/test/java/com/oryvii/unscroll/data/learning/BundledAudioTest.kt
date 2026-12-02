package com.oryvii.unscroll.data.learning

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

class BundledAudioTest {
    @Test
    fun theAudioPackCoversTheShippedTextAndItsCurrentReadings() {
        val catalog = TestCatalog.full
        val chinese = catalog.languages.single { it.readingSystem == "pinyin" }
        val audio = File("src/main/assets/learning/speech", chinese.speechLocale.toLanguageTag())
        val index = JsonParser.parseString(File(audio, "index.json").readText()).asJsonObject
        val expected = buildMap {
            catalog.phrases.filter { it.supports(chinese) }.forEach { phrase ->
                put(phrase.text(chinese), checkNotNull(phrase.reading(chinese)).lowercase())
                phrase.leadIn(chinese)?.let { put(it, checkNotNull(phrase.leadInReading(chinese)).lowercase()) }
                phrase.distractors(chinese).zip(phrase.distractorReadings(chinese)).forEach { (text, reading) ->
                    put(text, reading.lowercase())
                }
            }
        }
        assertEquals(expected.keys, index.keySet())
        RandomAccessFile(File(audio, "course.mp3"), "r").use { file ->
            var next = 0L
            index.entrySet().sortedBy { it.value.asJsonArray[0].asLong }.forEach { (text, value) ->
                val clip = value.asJsonArray
                val offset = clip[0].asLong
                val length = clip[1].asLong
                assertEquals(text, next, offset)
                assertTrue(text, length > 3)
                assertEquals(text, expected[text], clip[2].asString)
                file.seek(offset)
                assertEquals(text, "ID3", CharArray(3) { file.readUnsignedByte().toChar() }.concatToString())
                next += length
            }
            assertEquals(file.length(), next)
        }
    }

    @Test
    fun theConjunctionAcceptsBothTaiwanMandarinReadingsWithTheirTones() {
        val catalog = TestCatalog.full
        val chinese = catalog.languages.single { it.readingSystem == "pinyin" }
        val card = catalog.phrases.first { !it.isSentence && "hé" in it.alternativeReadings(chinese) }
        val allowed = listOf(checkNotNull(card.reading(chinese))) + card.alternativeReadings(chinese)
        assertTrue(PinyinAnswer.matches("han4", allowed))
        assertTrue(PinyinAnswer.matches("he2", allowed))
    }
}
