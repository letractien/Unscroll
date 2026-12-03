package com.oryvii.unscroll.data.learning

/** Vocabulary and sentences take turns. Each word's reading follows its recognition card. */
internal object WordPractice {
    fun cards(
        vocabulary: List<Phrase>,
        language: StudyLanguage,
        progress: Map<String, PhraseProgress>
    ): List<Phrase> {
        val words = vocabulary.filter { it.category.kind == CategoryKind.WORD }
        val readings = vocabulary.filter { it.category.kind == CategoryKind.TYPING }
            .associateBy { it.text(language) }
        return words.flatMap { word ->
            val reading = readings[word.text(language)]
            if (reading != null && (reading.id in progress || (progress[word.id]?.reviewStage ?: 0) > 0)) {
                listOf(word, reading)
            } else {
                listOf(word)
            }
        }
    }

    fun wordTurn(
        words: List<Phrase>,
        sentences: List<Phrase>,
        progress: Map<String, PhraseProgress>
    ): Boolean {
        fun lastSeen(cards: List<Phrase>) = cards.mapNotNull { progress[it.id]?.lastSeenAt }.maxOrNull()
        val lastWord = lastSeen(words) ?: return true
        val lastSentence = lastSeen(sentences) ?: return false
        if (lastWord != lastSentence) return lastWord < lastSentence
        fun exposures(cards: List<Phrase>) = cards.sumOf { progress[it.id]?.seenCount ?: 0 }
        return exposures(words) <= exposures(sentences)
    }
}
