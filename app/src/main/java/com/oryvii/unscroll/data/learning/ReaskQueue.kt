package com.oryvii.unscroll.data.learning

/**
 * Missed sentences waiting to be asked once more after a few questions about other sentences. An item is identified
 * by its [key]; it is queued once, dropped when the same sentence comes up as a normal question, and handed out
 * exactly once. At most [capacity] items wait (the oldest goes first).
 */
class ReaskQueue<T>(
    private val after: Int = ExerciseEngine.REASK_AFTER_QUESTIONS,
    private val capacity: Int = ExerciseEngine.MAX_PENDING_REASKS
) {
    private class Entry<T>(val key: String, val item: T, var questionsLeft: Int)

    private val entries = ArrayDeque<Entry<T>>()

    val size: Int get() = entries.size

    fun add(key: String, item: T) {
        entries.removeAll { it.key == key }
        entries.addLast(Entry(key, item, after))
        while (entries.size > capacity) entries.removeFirst()
    }

    fun remove(key: String) {
        entries.removeAll { it.key == key }
    }

    /** A question about [finishedKey] was finished: every other waiting item gets one question closer; returns one that is now due. */
    fun questionFinished(finishedKey: String?): T? {
        entries.forEach { if (it.key != finishedKey) it.questionsLeft-- }
        val due = entries.firstOrNull { it.questionsLeft <= 0 } ?: return null
        entries.remove(due)
        return due.item
    }
}
