package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaskQueueTest {
    @Test
    fun aMissedSentenceComesBackAfterThreeOtherQuestions() {
        val queue = ReaskQueue<String>()
        queue.add("a", "A")
        // The immediate retry of the same sentence does not count.
        assertNull(queue.questionFinished("a"))
        assertNull(queue.questionFinished("b"))
        assertNull(queue.questionFinished("c"))
        assertEquals("A", queue.questionFinished("d"))
        // Handed out once only.
        assertNull(queue.questionFinished("e"))
        assertEquals(0, queue.size)
    }

    @Test
    fun aSentenceAskedNormallyMeanwhileIsNotAskedAgain() {
        val queue = ReaskQueue<String>()
        queue.add("a", "A")
        queue.questionFinished("b")
        queue.remove("a")
        repeat(5) { assertNull(queue.questionFinished("x$it")) }
    }

    @Test
    fun missingTheSameSentenceAgainRestartsItsWaitInsteadOfDuplicating() {
        val queue = ReaskQueue<String>()
        queue.add("a", "A")
        queue.questionFinished("b")
        queue.add("a", "A2")
        assertEquals(1, queue.size)
        assertNull(queue.questionFinished("c"))
        assertNull(queue.questionFinished("d"))
        assertEquals("A2", queue.questionFinished("e"))
    }

    @Test
    fun onlyTheNewestFewMissesWaitAndEachComesBackOnce() {
        val queue = ReaskQueue<String>(after = 2, capacity = 2)
        queue.add("a", "A")
        queue.add("b", "B")
        queue.add("c", "C")
        assertEquals(2, queue.size)
        assertNull(queue.questionFinished("x"))
        assertEquals("B", queue.questionFinished("y"))
        assertEquals("C", queue.questionFinished("z").also { })
        assertNull(queue.questionFinished("w"))
    }
}
