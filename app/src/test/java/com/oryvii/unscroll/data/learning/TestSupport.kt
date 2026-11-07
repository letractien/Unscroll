package com.oryvii.unscroll.data.learning

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File

/** The real content, read straight from the assets folder. */
internal object TestCatalog {
    val catalog: Catalog by lazy {
        PhraseCatalog.parse { path -> File("src/main/assets/learning/$path").inputStream() }
    }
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
    val negation: Sandhi,
    val one: OneSandhi
) {
    class Sandhi(val character: Char, val beforeFourthTone: String, val elsewhere: String)

    class OneSandhi(
        val character: Char,
        val beforeFourthOrNeutralTone: String,
        val beforeOtherTones: String,
        val wordFinal: String,
        val keepsOriginalToneAfter: Set<Char>,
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
                one.string("betweenRepeatedVerb")
            )
        )
    }

    private fun JsonObject.string(name: String): String = get(name).asString
}
