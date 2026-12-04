package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LearningSettingsTest {
    private val languages = TestCatalog.catalog.languages
    private val first = languages[0]
    private val second = languages[1]

    @Test
    fun theRegistryOffersAtLeastTwoLanguagesForTheseTests() {
        assertTrue(languages.size >= 2)
    }

    @Test
    fun aNewLearnerGetsTheFirstRegistryLanguageAndTheFeatureOn() {
        val settings = LearningSettings.default(languages)
        assertEquals(true, settings.enabled)
        assertEquals(setOf(first.tag), settings.languages)
    }

    @Test
    fun cannotTurnOffTheLastLanguage() {
        val only = LearningSettings.default(languages)
        assertEquals(only, only.withLanguage(first.tag, selected = false))
        val both = only.withLanguage(second.tag, selected = true)
        assertEquals(setOf(first.tag, second.tag), both.languages)
        assertEquals(setOf(second.tag), both.withLanguage(first.tag, selected = false).languages)
    }

    @Test
    fun rejectsAnEmptyLanguageSet() {
        assertThrows(IllegalArgumentException::class.java) { LearningSettings(enabled = true, languages = emptySet()) }
    }

    @Test
    fun storedTagsAreReadDefensively() {
        assertEquals(setOf(second.tag), LearningSettings.fromStored(true, listOf(second.tag), languages).languages)
        assertEquals(
            setOf(first.tag, second.tag),
            LearningSettings.fromStored(false, listOf(second.tag, first.tag, "zz-ZZ"), languages).languages
        )
        // A tag that left the registry, or a value from an older build, falls back to the default.
        assertEquals(setOf(first.tag), LearningSettings.fromStored(true, listOf("zz-ZZ"), languages).languages)
        assertEquals(setOf(first.tag), LearningSettings.fromStored(true, null, languages).languages)
        assertEquals(false, LearningSettings.fromStored(false, null, languages).enabled)
    }

    @Test
    fun trackChooserLetsTheLanguageShownLongestAgoTakeTheNextTurn() {
        // Two languages take turns: the one seen longer ago goes next, whatever the counts of the day are.
        assertEquals(second, TrackChooser.choose(languages, mapOf(first.tag to 3_000L, second.tag to 1_000L), Random(1)))
        assertEquals(first, TrackChooser.choose(languages, mapOf(first.tag to 1_000L, second.tag to 2_000L), Random(1)))
        assertEquals(first, TrackChooser.choose(languages, mapOf(second.tag to 5L), Random(1)))
        assertEquals(second, TrackChooser.choose(listOf(second), mapOf(second.tag to 9L), Random(1)))
        val tied = (1..200).map { TrackChooser.choose(languages, emptyMap(), Random(it)) }.toSet()
        assertEquals(languages.toSet(), tied)
    }

    @Test
    fun dailyAmountAndSourceAreReadDefensively() {
        val read = LearningSettings.fromStored(true, listOf(first.tag), languages, dailyNew = { 8 }, source = { "MINE" })
        assertEquals(8, read.of(first.tag).dailyNew)
        assertEquals(LearningSource.MINE, read.of(first.tag).source)
        // A value that is not on offer, or an unknown source, falls back to the default.
        val odd = LearningSettings.fromStored(true, listOf(first.tag), languages, dailyNew = { 99 }, source = { "nonsense" })
        assertEquals(LearningSettings.DEFAULT_DAILY_NEW, odd.of(first.tag).dailyNew)
        assertEquals(LearningSource.SAMPLES, odd.of(first.tag).source)
        assertTrue(LearningSettings.DEFAULT_DAILY_NEW in LearningSettings.DAILY_CHOICES)
    }

    @Test
    fun changingOneLanguageLeavesTheOtherAsItWas() {
        val start = LearningSettings.fromStored(true, listOf(first.tag, second.tag), languages, dailyNew = { 8 })
        val changed = start.withSettings(first.tag) { it.copy(dailyNew = 30, source = LearningSource.MINE) }
        assertEquals(30, changed.of(first.tag).dailyNew)
        assertEquals(LearningSource.MINE, changed.of(first.tag).source)
        assertEquals(start.of(second.tag), changed.of(second.tag))
    }

    @Test
    fun readingSwitchIsOffByDefaultAndKept() {
        assertEquals(false, LearningSettings.fromStored(true, listOf(first.tag), languages).showReading)
        assertEquals(false, LearningSettings(enabled = true, languages = setOf(first.tag)).showReading)
        val on = LearningSettings.fromStored(true, listOf(first.tag), languages, showReading = true)
        assertTrue(on.showReading)
        assertTrue(on.withLanguage(second.tag, true).showReading)
    }
}
