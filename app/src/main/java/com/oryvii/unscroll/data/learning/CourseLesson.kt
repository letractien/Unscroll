package com.oryvii.unscroll.data.learning

internal data class CourseLesson(val number: Int, val seen: Int, val total: Int) {
    companion object {
        /**
         * Vocabulary and its readings must be introduced before the next lesson opens. In a course with word cards, sentences
         * do not count: they open as their words do, and one that needs a later lesson's words must not hold the lesson back.
         */
        fun active(track: List<Phrase>, seenIds: Set<String>): CourseLesson? {
            val counted = if (SentenceUnlock.usesWordsFirst(track)) track.filter { !it.isSentence } else track
            val number = counted.asSequence()
                .filter { it.id !in seenIds }
                .mapNotNull { it.category.lesson }
                .minOrNull() ?: return null
            val items = counted.filter { it.category.lesson == number && it.introducesStudyItem }
            return CourseLesson(number, items.count { it.id in seenIds }, items.size)
        }
    }
}
