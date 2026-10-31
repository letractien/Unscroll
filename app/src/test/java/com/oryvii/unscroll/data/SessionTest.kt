package com.oryvii.unscroll.data

import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    @Test fun overnightIncludesBothSidesOfMidnight() {
        val session = Session(22 * 60, 6 * 60)
        assertTrue(session.isValid())
        assertTrue(session.containsSecond(23 * 3600))
        assertTrue(session.containsSecond(2 * 3600))
        assertFalse(session.containsSecond(6 * 3600))
        assertFalse(session.containsSecond(12 * 3600))
    }
    @Test fun endOfDayIncludesLastSecond() {
        assertTrue(Session(1439, 1440).containsSecond(86399))
        assertFalse(Session(1439, 1440).containsSecond(0))
    }
    @Test fun overnightOverlapAndAdjacency() {
        val night = Session(1320, 360)
        assertTrue(night.overlaps(Session(300, 420)))
        assertTrue(night.overlaps(Session(1380, 1440)))
        assertFalse(night.overlaps(Session(360, 1320)))
        assertFalse(Session(600, 600).isValid())
    }
}
