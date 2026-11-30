package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FocusPlanTest {
    private val zone = ZoneId.of("UTC")
    private fun at(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
    private val groups = TestCatalog.catalog.categories

    @Test
    fun theGroupChangesEveryMondayAndKeepsAllWeek() {
        val monday = LocalDate.of(2026, 3, 2)
        val first = FocusPlan.groupOfTheWeek(groups, at(monday), zone)
        (0..6).forEach { assertEquals(first, FocusPlan.groupOfTheWeek(groups, at(monday.plusDays(it.toLong())), zone)) }
        assertEquals(1, FocusPlan.weekIndex(at(monday.plusWeeks(1)), zone) - FocusPlan.weekIndex(at(monday), zone))
        assertEquals(groups[(groups.indexOf(first) + 1) % groups.size], FocusPlan.groupOfTheWeek(groups, at(monday.plusWeeks(1)), zone))
    }

    @Test
    fun aMonthIsFourGroupsInARowAndTheCycleComesRoundAgain() {
        val start = LocalDate.of(2026, 1, 5)
        val month = (0..3).map { FocusPlan.groupOfTheWeek(groups, at(start.plusWeeks(it.toLong())), zone) }
        assertEquals(groups.take(4), month)
        assertEquals(groups.first(), FocusPlan.groupOfTheWeek(groups, at(start.plusWeeks(groups.size.toLong())), zone))
        assertEquals(groups.last(), FocusPlan.groupOfTheWeek(groups, at(start.minusWeeks(1)), zone))
        assertEquals(1, FocusPlan.weekInMonth(at(start), zone))
        assertEquals(4, FocusPlan.currentMonthGroups(groups, at(start), zone).size)
    }

    @Test
    fun noGroupsGivesNoFocus() {
        assertNull(FocusPlan.groupOfTheWeek(emptyList(), at(LocalDate.of(2026, 5, 4)), zone))
        assertEquals(emptyList<Category>(), FocusPlan.currentMonthGroups(emptyList(), at(LocalDate.of(2026, 5, 4)), zone))
    }

    @Test
    fun theWeekInTheMonthCountsOneToFourAndTheMonthShowsItsFourGroups() {
        val start = LocalDate.of(2026, 1, 5)
        assertEquals(listOf(1, 2, 3, 4, 1), (0..4).map { FocusPlan.weekInMonth(at(start.plusWeeks(it.toLong())), zone) })
        assertEquals(groups.take(4), FocusPlan.currentMonthGroups(groups, at(start.plusWeeks(2)), zone))
        assertEquals(groups.subList(4, 8), FocusPlan.currentMonthGroups(groups, at(start.plusWeeks(5)), zone))
        assertEquals(emptyList<Category>(), FocusPlan.currentMonthGroups(emptyList(), at(start), zone))
    }

    @Test
    fun onlyScenesWithEnoughSentencesInATrackAreGroups() {
        val catalog = TestCatalog.catalog
        catalog.languages.forEach { language ->
            val track = catalog.phrases.filter { language.allows(it.level(language)) }
            FocusPlan.groupsOf(catalog.categories, track).forEach { group ->
                assert(track.count { it.category == group } >= FocusPlan.MIN_GROUP_SIZE)
            }
        }
    }
}
