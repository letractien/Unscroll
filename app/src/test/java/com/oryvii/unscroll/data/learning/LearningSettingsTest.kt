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
    fun trackChooserBalancesLanguagesWithinTheDay() {
        assertEquals(second, TrackChooser.choose(languages, mapOf(first.tag to 3, second.tag to 1), Random(1)))
        assertEquals(first, TrackChooser.choose(languages, mapOf(first.tag to 0, second.tag to 2), Random(1)))
        assertEquals(second, TrackChooser.choose(listOf(second), mapOf(second.tag to 9), Random(1)))
        val tied = (1..200).map { TrackChooser.choose(languages, emptyMap(), Random(it)) }.toSet()
        assertEquals(languages.toSet(), tied)
    }
}
