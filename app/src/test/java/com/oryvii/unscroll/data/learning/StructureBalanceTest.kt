package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Guardrails for the compact, production-first beginner curriculum. */
class StructureBalanceTest {
    private val catalog = TestCatalog.catalog

    @Test
    fun theSourceChaptersStayCompactAndLessonSized() {
        assertTrue("lessons were removed", catalog.categories.size >= 13)
        catalog.categories.forEach { category ->
            val size = catalog.phrases.count { it.category == category }
            assertTrue("${category.id} has $size items", size in 8..10)
        }
    }

    @Test
    fun everyItemIsBeginnerLengthAndCarriesATransferPrompt() {
        catalog.languages.forEach { language ->
            catalog.phrases.forEach { phrase ->
                assertEquals("${phrase.id} ${language.tag}", Level.A1, phrase.level(language))
                assertTrue("${phrase.id} ${language.tag} is too long", ExerciseEngine.units(phrase.text(language)).size <= 18)
                assertTrue("${phrase.id} needs a real application prompt", phrase.note.length >= 24)
            }
        }
    }

    @Test
    fun traditionalChineseWalksThroughEveryLessonInManifestOrder() {
        val language = catalog.languages.first {
            val locale = Locale.forLanguageTag(it.tag)
            locale.language == "zh" && locale.script == "Hant"
        }
        assertEquals(catalog.categories.map { it.id }, language.startWith)
    }
}
