package com.oryvii.unscroll.data.learning

internal data class CourseLesson(val number: Int, val seen: Int, val total: Int) {
    companion object {
        /** Vocabulary, readings and sentences must all be introduced before the next lesson opens. */
        fun active(track: List<Phrase>, seenIds: Set<String>): CourseLesson? {
            val number = track.asSequence()
                .filter { it.id !in seenIds }
                .mapNotNull { it.category.lesson }
                .minOrNull() ?: return null
            val items = track.filter { it.category.lesson == number && it.introducesStudyItem }
            return CourseLesson(number, items.count { it.id in seenIds }, items.size)
        }
    }
}
