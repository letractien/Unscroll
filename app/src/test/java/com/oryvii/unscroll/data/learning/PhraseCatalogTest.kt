package com.oryvii.unscroll.data.learning

import com.google.gson.stream.MalformedJsonException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Parser tests on small fixtures. The fixtures use placeholder tags and texts on purpose: the real
 * vocabulary lives only in the asset files.
 */
class PhraseCatalogTest {
    private fun manifest(
        languages: String = LANGUAGES,
        pools: String = POOLS,
        levelPools: String = """{"C1": "rare"}""",
        categories: String = CATEGORIES,
        meaning: String = "cc",
        format: Int = 1,
        extra: String = ""
    ) = """{"formatVersion": $format, "meaningLanguage": "$meaning", "languages": $languages, "pools": $pools, """ +
        """"levelPools": $levelPools, "categories": $categories$extra}"""

    private fun phrase(
        id: String = "alpha_001",
        level: String = "A2",
        frequency: String = "3",
        text: String = """{"aa-AA": "first", "bb-BB": "second", "cc": "third"}""",
        reading: String = """{"bb-BB": "reading"}""",
        note: String = """{"cc": "note"}""",
        grammar: String = """{"aa-AA": "hint one", "bb-BB": "hint two"}""",
        extra: String = ""
    ) = """{"id": "$id", "level": "$level", "frequency": $frequency, "text": $text, "reading": $reading, "note": $note, "grammar": $grammar$extra}"""

    private fun parse(
        manifest: String = manifest(),
        alpha: String = "[${phrase()}]",
        beta: String = "[${phrase("beta_001")}]"
    ): Catalog = PhraseCatalog.parse { path ->
        when (path) {
            "manifest.json" -> manifest
            "phrases/alpha.json" -> alpha
            "phrases/beta.json" -> beta
            else -> error("unexpected file $path")
        }.byteInputStream()
    }

    private fun assertRejected(fragment: String, block: () -> Unit) {
        val error = assertThrows(IllegalArgumentException::class.java) { block() }
        assertTrue("'${error.message}' should mention '$fragment'", error.message.orEmpty().contains(fragment))
    }

    @Test
    fun readsAValidCatalog() {
        val catalog = parse()
        assertEquals("cc", catalog.meaningLanguage)
        assertEquals(listOf("aa-AA", "bb-BB"), catalog.languages.map { it.tag })
        assertEquals(listOf("alpha", "beta"), catalog.categories.map { it.id })
        assertEquals(mapOf("common" to 70, "rare" to 30), catalog.poolWeights)
        assertEquals(listOf("alpha_001", "beta_001"), catalog.phrases.map { it.id })
        assertEquals(catalog.categories[1], catalog.phrase("beta_001")!!.category)
        assertNull(catalog.phrase("missing_001"))
        assertEquals(catalog.languages[1], catalog.language("bb-BB"))
        assertNull(catalog.language("zz-ZZ"))
    }

    @Test
    fun textsAreLookedUpByLanguageTag() {
        val catalog = parse()
        val (first, second) = catalog.languages
        val phrase = catalog.phrases.first()
        assertEquals("first", phrase.text(first))
        assertEquals("second", phrase.text(second))
        assertEquals("third", phrase.meaning)
        assertEquals("note", phrase.note)
        assertEquals("hint one", phrase.grammar(first))
        assertEquals("hint two", phrase.grammar(second))
        assertNull(phrase.reading(first))
        assertEquals("reading", phrase.reading(second))
        assertEquals(false, first.hasReading)
        assertEquals(true, second.hasReading)
        assertEquals(Locale.forLanguageTag("bb"), second.speechLocale)
    }

    @Test
    fun aLevelCanMoveAPhraseToAnotherPool() {
        val catalog = parse(alpha = "[${phrase(level = "C1")}, ${phrase("alpha_002")}]")
        assertEquals("rare", catalog.phrases[0].poolId)
        assertEquals("common", catalog.phrases[1].poolId)
    }

    @Test
    fun categoryTitleFallsBackToEnglish() {
        val catalog = parse()
        assertEquals("Alpha xx", catalog.categories[0].title("xx"))
        assertEquals("Alpha", catalog.categories[0].title("yy"))
        assertEquals("Beta", catalog.categories[1].title("xx"))
    }

    @Test
    fun rejectsUnknownFieldsAnywhere() {
        assertRejected("structure") { parse(alpha = "[${phrase(extra = """, "structure": "S + V"""")}]") }
        assertRejected("surprise") { parse(manifest = manifest(extra = """, "surprise": 1""")) }
        assertRejected("colour") { parse(manifest = manifest(languages = """[{"tag": "aa-AA", "name": "First", "speech": "aa", "colour": "red"}]""")) }
    }

    @Test
    fun everyLanguageNeedsExactlyOneText() {
        assertRejected("alpha_001") { parse(alpha = "[${phrase(text = """{"aa-AA": "first", "cc": "third"}""")}]") }
        assertRejected("alpha_001") { parse(alpha = "[${phrase(text = """{"aa-AA": "first", "bb-BB": "second", "cc": "third", "dd": "extra"}""")}]") }
        assertRejected("alpha_001") { parse(alpha = "[${phrase(text = """{"aa-AA": "first", "bb-BB": "second"}""")}]") }
    }

    @Test
    fun readingsExistExactlyForLanguagesWithAReadingSystem() {
        assertRejected("readings") { parse(alpha = "[${phrase(reading = "{}")}]") }
        assertRejected("readings") { parse(alpha = "[${phrase(reading = """{"bb-BB": "r", "aa-AA": "extra"}""")}]") }
    }

    @Test
    fun theNoteIsInTheMeaningLanguageOnly() {
        assertRejected("note") { parse(alpha = "[${phrase(note = """{"aa-AA": "wrong language"}""")}]") }
        assertRejected("note") { parse(alpha = "[${phrase(note = "{}")}]") }
        assertRejected("grammar") { parse(alpha = "[${phrase(grammar = "{}")}]") }
        assertRejected("grammar") { parse(alpha = "[${phrase(grammar = """{"aa-AA": "only one"}""")}]") }
        assertRejected("grammar") { parse(alpha = "[${phrase(grammar = """{"aa-AA": "a", "bb-BB": "b", "cc": "meaning language"}""")}]") }
    }

    @Test
    fun tagsMustBeCanonicalBcp47() {
        assertRejected("not a canonical BCP 47 tag") { parse(manifest = manifest(meaning = "CC")) }
        assertRejected("not a canonical BCP 47 tag") {
            parse(manifest = manifest(languages = """[{"tag": "AA-aa", "name": "First", "speech": "aa-AA"}]"""))
        }
        assertRejected("not a canonical BCP 47 tag") {
            parse(manifest = manifest(languages = """[{"tag": "aa-AA", "name": "First", "speech": "AA_aa"}]"""))
        }
    }

    @Test
    fun theManifestMustBeConsistent() {
        assertRejected("meaning language") { parse(manifest = manifest(meaning = "aa-AA")) }
        assertRejected("duplicate language tag") {
            parse(manifest = manifest(languages = """[{"tag": "aa-AA", "name": "A", "speech": "aa"}, {"tag": "aa-AA", "name": "B", "speech": "aa"}]"""))
        }
        assertRejected("unknown pool") {
            parse(manifest = manifest(categories = """[{"id": "alpha", "idPrefix": "alpha", "pool": "nope", "title": {"en": "A"}}]"""))
        }
        assertRejected("unknown level") { parse(manifest = manifest(levelPools = """{"Z9": "rare"}""")) }
        assertRejected("unknown pool") { parse(manifest = manifest(levelPools = """{"C1": "nope"}""")) }
        assertRejected("duplicate pool id") {
            parse(manifest = manifest(pools = """[{"id": "common", "weight": 1}, {"id": "common", "weight": 2}]"""))
        }
        assertRejected("weight") { parse(manifest = manifest(pools = """[{"id": "common", "weight": 0}, {"id": "rare", "weight": 5}]""")) }
        assertRejected("title") {
            parse(manifest = manifest(categories = """[{"id": "alpha", "idPrefix": "alpha", "pool": "common", "title": {"xx": "A"}}, {"id": "beta", "idPrefix": "beta", "pool": "common", "title": {"en": "B"}}]"""))
        }
        assertRejected("idPrefix") {
            parse(manifest = manifest(categories = """[{"id": "alpha", "idPrefix": "same", "pool": "common", "title": {"en": "A"}}, {"id": "beta", "idPrefix": "same", "pool": "common", "title": {"en": "B"}}]"""))
        }
    }

    @Test
    fun rejectsBadLevelFrequencyAndBlankText() {
        assertRejected("level") { parse(alpha = "[${phrase(level = "Z9")}]") }
        assertRejected("frequency") { parse(alpha = "[${phrase(frequency = "9")}]") }
        assertRejected("frequency") { parse(alpha = "[${phrase(frequency = "0")}]") }
        assertRejected("blank") { parse(alpha = "[${phrase(text = """{"aa-AA": "  ", "bb-BB": "second", "cc": "third"}""")}]") }
    }

    @Test
    fun rejectsDuplicateIdsAndEmptyCategories() {
        assertRejected("Duplicate phrase ids") { parse(beta = "[${phrase("alpha_001")}]") }
        assertRejected("duplicate key") { parse(alpha = "[${phrase(text = """{"aa-AA": "x", "aa-AA": "y", "bb-BB": "second", "cc": "third"}""")}]") }
        assertRejected("no phrases") { parse(beta = "[]") }
    }

    @Test
    fun rejectsAnUnsupportedFormatAndMalformedJson() {
        assertRejected("formatVersion") { parse(manifest = manifest(format = 2)) }
        assertThrows(Exception::class.java) { parse(alpha = "[{") }
        assertThrows(Exception::class.java) { parse(manifest = "[]") }
    }

    @Test
    fun rejectsDuplicateFieldNamesEverywhere() {
        assertRejected("duplicate field 'formatVersion'") { parse(manifest = manifest(extra = """, "formatVersion": 1""")) }
        assertRejected("duplicate field 'level'") { parse(alpha = "[${phrase(extra = """, "level": "B1"""")}]") }
        assertRejected("duplicate field 'name'") {
            parse(manifest = manifest(languages = """[{"tag": "aa-AA", "name": "First", "name": "Again", "speech": "aa-AA"}]"""))
        }
        assertRejected("duplicate field 'weight'") {
            parse(manifest = manifest(pools = """[{"id": "common", "weight": 70, "weight": 1}, {"id": "rare", "weight": 30}]"""))
        }
        assertRejected("duplicate field 'pool'") {
            parse(manifest = manifest(categories = """[{"id": "alpha", "idPrefix": "alpha", "pool": "common", "pool": "rare", "title": {"en": "A"}}]"""))
        }
        assertRejected("duplicate key 'en'") {
            parse(manifest = manifest(categories = """[{"id": "alpha", "idPrefix": "alpha", "pool": "common", "title": {"en": "A", "en": "B"}}]"""))
        }
    }

    /**
     * Gson's JsonReader (default Strictness.LEGACY_STRICT) refuses a second top-level value itself: peek() after
     * the document throws MalformedJsonException, an IOException, before requireEnd's check() is reached.
     */
    @Test
    fun rejectsDataAfterTheEndOfADocument() {
        assertThrows(MalformedJsonException::class.java) { parse(manifest = manifest() + " {}") }
        assertThrows(MalformedJsonException::class.java) { parse(alpha = "[${phrase()}] []") }
        assertThrows(MalformedJsonException::class.java) { parse(beta = "[${phrase("beta_001")}]x") }
        assertEquals(2, parse(alpha = "[${phrase()}]\n  \n").phrases.size) // trailing whitespace is fine
    }

    @Test
    fun aSentenceCanHaveItsOwnLevelInOneLanguage() {
        val catalog = parse(alpha = "[${phrase(extra = """, "levels": {"bb-BB": "B2"}""")}]")
        val (first, second) = catalog.languages
        val phrase = catalog.phrases.first()
        assertEquals(Level.A2, phrase.level)
        assertEquals(Level.A2, phrase.level(first))
        assertEquals(Level.B2, phrase.level(second))
        assertRejected("not a study language") { parse(alpha = "[${phrase(extra = """, "levels": {"cc": "B2"}""")}]") }
        assertRejected("unknown level") { parse(alpha = "[${phrase(extra = """, "levels": {"bb-BB": "Z9"}""")}]") }
    }

    private companion object {
        const val LANGUAGES =
            """[{"tag": "aa-AA", "name": "First", "speech": "aa-AA"}, """ +
                """{"tag": "bb-BB", "name": "Second", "speech": "bb", "readingSystem": "transcription"}]"""
        const val POOLS = """[{"id": "common", "weight": 70}, {"id": "rare", "weight": 30}]"""
        const val CATEGORIES =
            """[{"id": "alpha", "idPrefix": "alpha", "pool": "common", "title": {"en": "Alpha", "xx": "Alpha xx"}}, """ +
                """{"id": "beta", "idPrefix": "beta", "pool": "common", "title": {"en": "Beta"}}]"""
    }

    @Test
    fun aLanguageTrackIsReadFromItsLevels() {
        val tracked = LANGUAGES.replace(
            """"speech": "aa-AA"}""", """"speech": "aa-AA", "levels": ["B1", "B2"]}"""
        )
        val catalog = parse(manifest = manifest(languages = tracked))
        val (first, second) = catalog.languages
        assertEquals(listOf(Level.B1, Level.B2), first.levels)
        assertTrue(first.allows(Level.B1))
        assertTrue(!first.allows(Level.A1))
        assertTrue(second.levels.isEmpty() && second.allows(Level.A1))
        assertTrue(!first.simplestFirst && !second.simplestFirst)
        val ordered = parse(manifest = manifest(languages = tracked.replace(""""levels": ["B1", "B2"]""", """"levels": ["A1"], "simplestFirst": true""")))
        assertTrue(ordered.languages[0].simplestFirst)
        assertRejected("level") { parse(manifest = manifest(languages = tracked.replace("B2", "Z9"))) }
        assertRejected("twice") { parse(manifest = manifest(languages = tracked.replace("B2", "B1"))) }
        assertRejected("empty") { parse(manifest = manifest(languages = tracked.replace(""""B1", "B2"""", ""))) }
    }

    @Test
    fun theFirstLessonsOfALanguageAreReadFromTheManifestAndMustNameRealCategories() {
        val withLessons = LANGUAGES.replace(""""speech": "aa-AA"}""", """"speech": "aa-AA", "startWith": ["beta", "alpha"]}""")
        val catalog = parse(manifest = manifest(languages = withLessons))
        assertEquals(listOf("beta", "alpha"), catalog.languages[0].startWith)
        assertTrue(catalog.languages[1].startWith.isEmpty())
        assertRejected("unknown category") { parse(manifest = manifest(languages = withLessons.replace("\"alpha\"]", "\"nope\"]"))) }
        assertRejected("repeated") { parse(manifest = manifest(languages = withLessons.replace("\"alpha\"]", "\"beta\"]"))) }
    }

    @Test
    fun distractorsAreReadAndCheckedPerLanguage() {
        val good = """, "distractors": {"aa-AA": ["a one", "a two", "a three"], "bb-BB": ["b one", "b two", "b three"]}, """ +
            """"distractorReadings": {"bb-BB": ["r one", "r two", "r three"]}"""
        val phrase = parse(alpha = "[${phrase(extra = good)}]").phrase("alpha_001")!!
        val (first, second) = parse().languages
        assertEquals(listOf("a one", "a two", "a three"), phrase.distractors(first))
        assertEquals(listOf("r one", "r two", "r three"), phrase.distractorReadings(second))
        // A sentence without them (every custom sentence) has none.
        assertTrue(parse().phrase("alpha_001")!!.distractors(first).isEmpty())
        fun rejected(fragment: String, extra: String) = assertRejected(fragment) { parse(alpha = "[${phrase(extra = extra)}]") }
        rejected("exactly 3", """, "distractors": {"aa-AA": ["a", "b"]}""")
        rejected("repeated or correct", """, "distractors": {"aa-AA": ["a", "a", "b"]}""")
        rejected("repeated or correct", """, "distractors": {"aa-AA": ["first", "b", "c"]}""")
        rejected("not a study language", """, "distractors": {"zz-ZZ": ["a", "b", "c"]}""")
        // A language with a reading system needs the readings of its distractors, and only that language.
        rejected("distractorReadings", """, "distractors": {"bb-BB": ["a", "b", "c"]}""")
        rejected("distractorReadings", """, "distractors": {"aa-AA": ["a", "b", "c"]}, "distractorReadings": {"bb-BB": ["x", "y", "z"]}""")
    }
}
