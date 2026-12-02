package com.oryvii.unscroll.data.learning

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What to concentrate on, so the learner gets a few things well instead of everything a little: a **day** is a
 * handful of new sentences ([PhraseSelector.DAILY_NEW]) plus reviews, a **week** is one group (scene) of the
 * language's track, and a **month** is about four such groups in a row, after which the next four follow.
 */
object FocusPlan {
    /** A Monday; weeks are counted from it, so every device gives the same group in the same week. */
    private val ANCHOR: LocalDate = LocalDate.of(2026, 1, 5)

    /** A scene needs this many sentences in a language's track to be a weekly conversation group (excludes short grammar drills). */
    const val MIN_GROUP_SIZE = 15
    const val DAILY_NEW_TARGET = PhraseSelector.DAILY_NEW
    const val MONTH_GROUPS_COUNT = 4

    /** The scenes (in the manifest's order) that can be a group of the week for a track: the ones with enough sentences in it. */
    fun groupsOf(categories: List<Category>, track: List<Phrase>): List<Category> {
        val counts = track.groupingBy { it.category.id }.eachCount()
        return categories.filter { (counts[it.id] ?: 0) >= MIN_GROUP_SIZE }
    }

    /** Number of whole weeks since [ANCHOR] (negative before it). */
    fun weekIndex(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
        val day = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return Math.floorDiv(ChronoUnit.DAYS.between(ANCHOR, day), 7L).toInt()
    }

    /** The group of this week among [groups] (in the manifest's order, main groups first); null when there are none. */
    fun groupOfTheWeek(groups: List<Category>, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Category? =
        if (groups.isEmpty()) null else groups[Math.floorMod(weekIndex(nowMillis, zone), groups.size)]

    /** The 1-based week in the 4-week monthly cycle (1..4). */
    fun weekInMonth(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Int =
        Math.floorMod(weekIndex(nowMillis, zone), MONTH_GROUPS_COUNT) + 1

    /** The 4 groups forming the cycle of the current month. */
    fun currentMonthGroups(groups: List<Category>, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): List<Category> {
        if (groups.isEmpty()) return emptyList()
        val currentWeek = weekIndex(nowMillis, zone)
        val cycleStart = Math.floorDiv(currentWeek, MONTH_GROUPS_COUNT) * MONTH_GROUPS_COUNT
        return (0 until MONTH_GROUPS_COUNT.coerceAtMost(groups.size)).map { offset ->
            groups[Math.floorMod(cycleStart + offset, groups.size)]
        }
    }
}
