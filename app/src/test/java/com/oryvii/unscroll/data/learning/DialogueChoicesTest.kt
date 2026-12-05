package com.oryvii.unscroll.data.learning

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class DialogueChoicesTest {
    private val catalog = TestCatalog.full
    private val language = catalog.languages.single { it.readingSystem == "pinyin" }
    private val sentences = catalog.studyTrack(language, LearningSource.SAMPLES).filter { it.isSentence }

    @Test
    fun everyDialogueShipsItsReviewedChoicesWithTheirReadings() {
        val reviewed = File("../tools/dialogue_choices.json").reader().use { JsonParser.parseReader(it).asJsonObject }
        assertEquals(sentences.mapTo(HashSet()) { it.id }, reviewed.keySet())
        val engine = ExerciseEngine
        for (answer in sentences) {
            val alternatives = reviewed.getAsJsonArray(answer.id).map { reference ->
                val id = reference.asString
                val source = checkNotNull(catalog.phrase(id.removeSuffix(":lead")))
                assertEquals(answer.id, answer.category.lesson, source.category.lesson)
                if (id.endsWith(":lead")) {
                    Triple(checkNotNull(source.leadIn(language)), checkNotNull(source.leadInReading(language)),
                        checkNotNull(source.leadInMeaning))
                } else {
                    Triple(source.text(language), checkNotNull(source.reading(language)), source.meaning)
                }
            }
            val choices = engine.options(answer, sentences, language, hard = false, Random(1))
            assertEquals(answer.id, alternatives.map { it.first }, answer.distractors(language))
            assertEquals(answer.id, alternatives.map { it.second }, answer.distractorReadings(language))
            assertEquals(answer.id, 4, choices.toSet().size)
            assertTrue(answer.id, answer.text(language) in choices)
            assertFalse(answer.id, answer.leadIn(language) in choices)
            val meanings = engine.meaningOptions(answer, sentences, Random(1))
            assertEquals(answer.id, (alternatives.map { it.third } + answer.meaning).toSet(), meanings.toSet())
            assertEquals(answer.id, 4, meanings.toSet().size)
        }
    }

    @Test
    fun conflictingRepliesAreNeverOptionsForTheSameContext() {
        val conflictingPairs = listOf(
            "react_001" to "react_002",
            "country_002" to "country_004",
            "ask_008" to "ask_002",
            "num_002" to "num_004",
            "num_003" to "num_005",
            "adjq_001" to "adjq_003",
            "b03e_007" to "adjq_001",
            "room_002" to "room_003",
            "verbq_006" to "verbq_010",
            "time_001" to "time_007",
            "cost_006" to "b05e_007"
        )
        val byId = sentences.associateBy { it.id }
        for ((first, second) in conflictingPairs) {
            val a = byId.getValue(first)
            val b = byId.getValue(second)
            assertFalse("$first admits $second", b.text(language) in a.distractors(language))
            assertFalse("$second admits $first", a.text(language) in b.distractors(language))
            assertFalse("$first admits the meaning of $second", b.meaning in a.meaningDistractors)
            assertFalse("$second admits the meaning of $first", a.meaning in b.meaningDistractors)
        }
    }
}
