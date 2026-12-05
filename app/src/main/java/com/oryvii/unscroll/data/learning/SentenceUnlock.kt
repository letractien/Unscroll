package com.oryvii.unscroll.data.learning

import java.util.concurrent.ConcurrentHashMap

/**
 * In a course with word cards, the daily allowance counts words, and a sentence only opens once every course word it contains has
 * been introduced. Characters that are not course words (names, a plural suffix, a particle) never block a sentence.
 */
internal object SentenceUnlock {
    /** A course with word cards teaches words first; other courses keep one allowance for everything they introduce. */
    fun usesWordsFirst(course: List<Phrase>): Boolean = course.any { it.category.kind == CategoryKind.WORD }

    /** Word text to its card id, with the cutting index built once so every sentence reuses it. */
    class Lexicon(private val ids: Map<String, String>) : Map<String, String> by ids {
        internal val index by lazy { ExerciseEngine.HanIndex(ids.keys) }
        internal val requiredByText = ConcurrentHashMap<String, Set<String>>()
    }

    private val englishWord = Regex("[A-Za-z]+")

    /** Word text to its card id, for the word cards of [language]. */
    fun lexicon(words: List<Phrase>, language: StudyLanguage): Lexicon =
        Lexicon(words.filter { it.category.kind == CategoryKind.WORD }.associate {
            val text = it.text(language)
            (if (language.speechLocale.language == "en") text.lowercase() else text) to it.id
        })

    /** Ids of the word cards the sentence contains, cut with the longest known word first. */
    fun requiredWordIds(sentence: Phrase, language: StudyLanguage, lexicon: Lexicon): Set<String> {
        val text = sentence.text(language)
        return lexicon.requiredByText.computeIfAbsent(text) {
            if (language.speechLocale.language == "en") {
                englishWord.findAll(text).mapNotNullTo(LinkedHashSet()) { lexicon[it.value.lowercase()] }
            } else {
                ExerciseEngine.hanChunks(text, lexicon.index).mapNotNullTo(LinkedHashSet()) { lexicon[it.text] }
            }
        }

    }

    /**
     * Whether an unseen sentence may open: all of its course words are introduced. A sentence with no course word at all
     * falls back to lesson order, so it is never locked for good.
     */
    fun isUnlocked(
        sentence: Phrase,
        language: StudyLanguage,
        lexicon: Lexicon,
        introduced: Set<String>,
        activeLesson: Int?
    ): Boolean {
        val required = requiredWordIds(sentence, language, lexicon)
        if (required.isEmpty()) {
            val lesson = sentence.category.lesson ?: return true
            return activeLesson == null || lesson <= activeLesson
        }
        return introduced.containsAll(required)
    }

    /**
     * Anchor sentences: among the sentences that may open, the ones that contain a word introduced since [dayStart] come first,
     * so a word learned today meets its context today. When none contains such a word, every sentence stays available.
     */
    fun preferAnchored(
        openable: List<Phrase>,
        language: StudyLanguage,
        lexicon: Lexicon,
        progress: Map<String, PhraseProgress>,
        dayStart: Long
    ): List<Phrase> {
        val anchored = openable.filter { sentence ->
            requiredWordIds(sentence, language, lexicon).any { id -> progress[id]?.let { it.firstSeenAt >= dayStart } == true }
        }
        return anchored.ifEmpty { openable }
    }
}
