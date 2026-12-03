package com.oryvii.unscroll.data.learning

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File

/** The real content, read straight from the assets folder. */
internal object TestCatalog {
    /** Everything shipped, word cards included. */
    val full: Catalog by lazy {
        PhraseCatalog.parse { path -> File("src/main/assets/learning/$path").inputStream() }
    }

    /** The sentences only: most content rules are about sentences, and every sentence exists in every study language. */
    val catalog: Catalog by lazy { full.sentencesOnly() }
}

/**
 * Validation data for the content tests, loaded from `src/test/resources/learning/rules.json`.
 * It is a file because no vocabulary, character list or syllable list may live in Kotlin code.
 */
internal class ContentRules(
    val simplifiedOnly: Set<Char>,
    /** Characters whose syllable may be written without a tone mark (particles, suffixes). */
    /** The only non-Han characters a Chinese sentence may contain. */
    val chinesePunctuation: Set<Char>,
    val neutralCharacters: Set<Char>,
    /** Words whose later syllables are neutral. */
    val neutralWords: List<String>,
    val erhuaWords: List<String>,
    /** Connectors that must not carry the bank, by language code (Chinese ones; the Latin ones are in the test). */
    val connectors: Map<String, List<String>>,
    /** Structure label -> words one of which the sentence must contain, by language tag (cross-checks the labels). */
    val structureMarkers: Map<String, Map<String, List<String>>>,
    val negation: Sandhi,
    val one: OneSandhi,
    val wordCardReadings: Map<String, List<String>>
) {
    fun withoutErhuaSuffix(text: String): String =
        erhuaWords.fold(text) { result, word -> result.replace(word, word.dropLast(1)) }

    class Sandhi(val character: Char, val beforeFourthTone: String, val elsewhere: String)

    class OneSandhi(
        val character: Char,
        val beforeFourthOrNeutralTone: String,
        val beforeOtherTones: String,
        val wordFinal: String,
        val keepsOriginalToneAfter: Set<Char>,
        /** Digits read one by one (years, phone numbers): a one followed by another digit keeps its own tone. */
        val keepsOriginalToneBefore: Set<Char>,
        /** Written form of the one in V one V (as in the repeated-verb idiom). */
        val betweenRepeatedVerb: String
    )
}

internal object TestRules {
    val rules: ContentRules by lazy {
        val stream = checkNotNull(javaClass.classLoader.getResourceAsStream("learning/rules.json")) { "rules.json is missing" }
        val root = stream.reader(Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject }
        val sandhi = root.getAsJsonObject("pinyinSandhi")
        val negation = sandhi.getAsJsonObject("negation")
        val one = sandhi.getAsJsonObject("one")
        ContentRules(
            simplifiedOnly = root.string("simplifiedOnlyCharacters").toSet(),
            chinesePunctuation = root.string("chinesePunctuation").toSet(),
            neutralCharacters = root.string("neutralToneCharacters").toSet(),
            neutralWords = root.getAsJsonArray("neutralToneWords").map { it.asString },
            erhuaWords = sandhi.getAsJsonArray("erhuaWords").map { it.asString },
            structureMarkers = root.getAsJsonObject("structureMarkers").entrySet().associate { (tag, labels) ->
                tag to labels.asJsonObject.entrySet().associate { (label, words) -> label to words.asJsonArray.map { it.asString } }
            },
            connectors = root.getAsJsonObject("connectorWords").entrySet().associate { (k, v) -> k to v.asJsonArray.map { it.asString } },
            negation = ContentRules.Sandhi(
                negation.string("character").single(),
                negation.string("beforeFourthTone"),
                negation.string("elsewhere")
            ),
            one = ContentRules.OneSandhi(
                one.string("character").single(),
                one.string("beforeFourthOrNeutralTone"),
                one.string("beforeOtherTones"),
                one.string("wordFinal"),
                one.string("keepsOriginalToneAfter").toSet(),
                one.string("keepsOriginalToneBefore").toSet(),
                one.string("betweenRepeatedVerb")
            ),
            wordCardReadings = root.getAsJsonObject("wordCardReadings").entrySet().associate { (word, readings) ->
                word to readings.asJsonArray.map { it.asString }
            }
        )
    }

    private fun JsonObject.string(name: String): String = get(name).asString
}
