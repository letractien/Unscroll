package com.oryvii.unscroll.data.learning

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VocabularyReferenceTest {
    private val reference = File("src/main/assets/learning", VocabularyReference.FILE)
        .reader().use(VocabularyReference::parse)

    @Test
    fun listsEveryWordInEveryLessonWithCompleteCharacterDetails() {
        val specifications = File("../tools/lessons").listFiles { file -> file.name.matches(Regex("bai_\\d+\\.json")) }
            .orEmpty().sortedBy { it.name }
        assertEquals(listOf(58, 64, 81, 119, 143), reference.lessons.map { it.words.size })
        assertEquals(specifications.size, reference.lessons.size)
        reference.lessons.zip(specifications).forEachIndexed { index, (lesson, file) ->
            assertEquals(index + 1, lesson.number)
            val specification = file.reader().use { JsonParser.parseReader(it).asJsonObject }
            val words = (specification.getAsJsonArray("vocabulary").toList() +
                specification.getAsJsonArray("supplementalVocabulary")?.toList().orEmpty()).map { it.asJsonArray[0].asString }
            assertEquals(file.name, words, lesson.words.map { it.text })
            lesson.words.forEach { word ->
                assertTrue(word.text, word.text.none { it in TestRules.rules.simplifiedOnly })
                assertEquals(word.text, word.characters.joinToString("") { it.text })
                assertEquals(word.hanViet, word.characters.joinToString(" ") { it.hanViet })
                word.characters.forEach { part ->
                    assertTrue(part.text, part.radical.isNotBlank() && part.radicalName.isNotBlank())
                    assertTrue(part.text, part.structure.isNotEmpty() && part.structure.none { it.isBlank() })
                    assertTrue(part.text, part.mnemonic.isNotBlank())
                }
            }
        }
    }

    @Test
    fun allStudyCardsUseTheSameReferenceAndTaiwanMandarinPinyin() {
        val catalog = TestCatalog.full
        val language = checkNotNull(catalog.language(reference.language))
        val cards = catalog.phrases.filter { !it.isSentence && it.supports(language) }
        assertEquals(
            reference.lessons.flatMap { it.words }.map { it.text }.toSet(),
            cards.map { it.text(language) }.toSet()
        )
        cards.forEach { card ->
            val word = checkNotNull(reference.word(card.text(language)))
            assertEquals(card.id, word.pinyin, card.reading(language))
            assertEquals(card.id, word.meaning, card.meaning)
        }
    }

    @Test
    fun wordCardsDisplayDictionaryTonesAndAcceptSpokenVariants() {
        val catalog = TestCatalog.full
        val language = checkNotNull(catalog.language(reference.language))
        val cards = catalog.phrases.filter { it.category.kind == CategoryKind.TYPING }
            .associateBy { it.text(language) }
        TestRules.rules.wordCardReadings.forEach { (word, readings) ->
            val card = cards.getValue(word)
            assertEquals(word, readings.first(), card.reading(language))
            assertEquals(word, readings.drop(1), card.alternativeReadings(language))
        }
    }

    @Test
    fun zeroShowsItsOwnRadicalAndBothComponents() {
        val zero = reference.lessons[1].words.first()
        assertEquals("linh", zero.hanViet)
        assertEquals("líng", zero.pinyin)
        val character = zero.characters.single()
        assertEquals(0x96E8, character.radical.codePointAt(0))
        assertEquals("vũ", character.radicalName)
        assertEquals(listOf(0x96E8, 0x4EE4), character.structure.map { it.codePointBefore(it.length) })
    }

    @Test
    fun polyphonicReadingsCanBeChosenPerWord() {
        val sleep = reference.lessons.flatMap { it.words }.first { it.pinyin == "shuì jiào" }
        assertEquals("thụy giáo", sleep.hanViet)
        assertEquals("giáo", sleep.characters.last().hanViet)
        val question = reference.lessons.flatMap { it.words }.first { it.pinyin == "wèi shén me" }
        assertEquals("vị thậm ma", question.hanViet)
        assertEquals("thậm", question.characters[1].hanViet)
    }
}
