package com.oryvii.unscroll.data.learning

import android.content.Context
import androidx.core.content.edit

/**
 * The order a learner studies a language that has word cards: every word first (see the meaning, pick the word), then
 * the reading of every word (type it), and only then the sentences. Word turns are not limited by the daily amount of
 * new sentences.
 */
internal object WordPractice {
    const val WORDS = 0
    const val READINGS = 1
    const val SENTENCES = 2

    /** What to draw from now: [stage], the [track] and whether new cards come in the order they are written. */
    class Plan(val stage: Int, val track: List<Phrase>, val inOrder: Boolean)

    /**
     * A stage is done when each of its cards was answered right once. [reached] is the furthest stage already reached, so
     * one missed review later never sends the learner back.
     */
    fun plan(
        vocabulary: List<Phrase>,
        sentences: List<Phrase>,
        progress: Map<String, PhraseProgress>,
        reached: Int = WORDS
    ): Plan {
        val words = vocabulary.filter { it.category.kind == CategoryKind.WORD }
        val readings = vocabulary.filter { it.category.kind == CategoryKind.TYPING }
        fun done(cards: List<Phrase>) = cards.all { (progress[it.id]?.reviewStage ?: 0) >= 1 }
        var stage = reached.coerceIn(WORDS, SENTENCES)
        if (stage == WORDS && (words.isEmpty() || done(words))) stage = READINGS
        if (stage == READINGS && (readings.isEmpty() || done(readings))) stage = SENTENCES
        return when (stage) {
            WORDS -> Plan(stage, words, inOrder = true)
            READINGS -> Plan(stage, words + readings, inOrder = true)
            // Sentences, plus the word cards that fall due for review.
            else -> Plan(stage, sentences + vocabulary, inOrder = false)
        }
    }
}

/** Remembers the furthest stage of each language. */
interface WordStageStore {
    fun get(language: String): Int
    fun set(language: String, stage: Int)

    class InMemory : WordStageStore {
        private val stages = HashMap<String, Int>()
        override fun get(language: String) = stages[language] ?: 0
        override fun set(language: String, stage: Int) {
            stages[language] = stage
        }
    }
}

class PreferencesWordStageStore(context: Context) : WordStageStore {
    private val preferences = context.applicationContext.getSharedPreferences("word_stages", Context.MODE_PRIVATE)
    override fun get(language: String) = preferences.getInt(language, 0)
    override fun set(language: String, stage: Int) = preferences.edit { putInt(language, stage) }
}
