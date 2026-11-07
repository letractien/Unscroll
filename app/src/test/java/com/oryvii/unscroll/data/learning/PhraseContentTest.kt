package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer
import java.util.Locale

/**
 * Checks the real content in `assets/learning/`. Only the *form* can be checked here: whether a tone
 * mark is the right one, or a sentence idiomatic, still needs a native speaker (see docs/LEARNING_CONTENT.md).
 * Every list and character used by the rules lives in `src/test/resources/learning/rules.json`.
 */
class PhraseContentTest {
    private val catalog = TestCatalog.catalog
    private val rules = TestRules.rules

    private fun code(language: StudyLanguage) = Locale.forLanguageTag(language.tag).language
    private fun script(language: StudyLanguage) = Locale.forLanguageTag(language.tag).script

    private val latinLanguages get() = catalog.languages.filter { code(it) == LATIN_RULES_LANGUAGE }
    private val traditionalChinese get() = catalog.languages.filter { code(it) == CHINESE && script(it) == TRADITIONAL_SCRIPT }
    private val pinyinLanguages get() = catalog.languages.filter { it.readingSystem == PINYIN }

    @Test
    fun everyCategoryHasEnoughSentences() {
        catalog.categories.forEach { category ->
            val count = catalog.phrases.count { it.category == category }
            assertTrue("${category.id} has only $count sentences", count >= 18)
        }
        assertTrue("only ${catalog.phrases.size} sentences", catalog.phrases.size >= 150)
        catalog.pools.forEach { pool -> assertTrue("pool ${pool.id} is empty", catalog.phrases.any { it.poolId == pool.id }) }
        assertEquals(100, catalog.pools.sumOf { it.weight })
    }

    @Test
    fun everyStudyLanguageIsCoveredByAContentRuleSet() {
        val covered = latinLanguages + traditionalChinese
        traditionalChinese.forEach { assertEquals("${it.tag} must have pinyin readings", PINYIN, it.readingSystem) }
        val uncovered = catalog.languages - covered.toSet()
        assertTrue("No content rules for ${uncovered.map { it.tag }}: extend PhraseContentTest before adding content", uncovered.isEmpty())
    }

    @Test
    fun idsFollowTheirCategoryAndSentencesAreUnique() {
        report("id") { p ->
            if (!Regex("^${Regex.escape(p.category.idPrefix)}_\\d{3,}$").matches(p.id)) listOf("id does not match its category prefix") else emptyList()
        }
        catalog.languages.forEach { language ->
            val texts = catalog.phrases.map { it.text(language).lowercase() }
            assertEquals("duplicate ${language.tag} sentences", texts.size, texts.toSet().size)
        }
        val meanings = catalog.phrases.map { it.meaning }
        assertEquals("duplicate meanings", meanings.size, meanings.toSet().size)
    }

    @Test
    fun everyTextIsTrimmedAndUnicodeNormalised() = report("text") { p ->
        val texts = catalog.languages.flatMap { listOfNotNull(p.text(it), p.reading(it)) } + p.meaning + p.note
        texts.flatMap { text ->
            buildList {
                if (text != text.trim()) add("has leading or trailing spaces")
                if (text.contains("  ")) add("has double spaces")
                if (!Normalizer.isNormalized(text, Normalizer.Form.NFC)) add("is not in Unicode NFC")
                if (text.any { it.isISOControl() }) add("has control characters")
                if (text.any { Character.getType(it) == Character.FORMAT.toInt() }) add("has invisible format characters")
            }
        }
    }

    @Test
    fun meaningsAndNotesAreCleanProse() = report("meaning/note") { p ->
        buildList {
            if (!Regex("""[.?!]$""").containsMatchIn(p.meaning)) add("meaning does not end with . ? or !")
            if (!p.note.endsWith(".")) add("note does not end with a period")
            listOf(p.meaning, p.note).forEach { text ->
                if (Regex("""…|\.\.\.|\+""").containsMatchIn(text)) add("contains a pattern symbol")
            }
        }
    }

    @Test
    fun latinSentencesAreCompleteAndContainNoGrammarPatterns() = report("sentence") { p ->
        latinLanguages.flatMap { language ->
            val s = p.text(language)
            buildList {
                if (!s.first().isUpperCase()) add("${language.tag}: does not start with a capital letter")
                if (!Regex("""[.?!]$""").containsMatchIn(s)) add("${language.tag}: does not end with . ? or !")
                if (s.split(Regex("\\s+")).size < 4) add("${language.tag}: has fewer than 4 words")
                if (Regex("""…|\.\.\.|[+/()\[\]_<>]|\s[,.?!]""").containsMatchIn(s)) add("${language.tag}: contains a placeholder or pattern symbol")
                if (Regex("""[.?!](\s|$)""").findAll(s).count() > 2) add("${language.tag}: has more than two sentences")
            }
        }
    }

    @Test
    fun traditionalChineseSentencesAreWellFormed() = report("sentence") { p ->
        traditionalChinese.flatMap { language ->
            val s = p.text(language)
            buildList {
                if (!Regex("[。？！][」』]?$").containsMatchIn(s)) add("${language.tag}: does not end with full-width . ? or !")
                if (Regex("[A-Za-z0-9]").containsMatchIn(s)) add("${language.tag}: contains Latin letters or digits")
                if (Regex("[,.?!;:()\\[\\]]").containsMatchIn(s)) add("${language.tag}: contains ASCII punctuation")
                if (s.any { it.isWhitespace() }) add("${language.tag}: contains spaces")
                // A whitelist, not a blacklist: full-width letters, digits, ellipses, plus signs, tildes and
                // invisible characters are all caught by this one rule.
                if (s.any { !isHan(it) && it !in rules.chinesePunctuation }) {
                    add("${language.tag}: contains a character that is neither Han nor allowed punctuation")
                }
                if (s.count(::isHan) < 4) add("${language.tag}: has fewer than 4 Han characters")
                val simplified = s.filter { it in rules.simplifiedOnly }
                if (simplified.isNotEmpty()) add("${language.tag}: contains simplified characters: $simplified")
            }
        }
    }

    @Test
    fun pinyinMatchesEveryCharacter() = report("pinyin") { p ->
        pinyinLanguages.flatMap { language ->
            val tokens = pinyinTokens(p.reading(language).orEmpty())
            val hanChars = p.text(language).filter(::isHan)
            val han = hanChars.length
            buildList {
                if (tokens.size != han) add("${language.tag}: ${tokens.size} syllables for $han characters")
                var expectCapital = true
                tokens.forEachIndexed { index, token ->
                    if (token.tone == null) add("'${token.text}' has more than one tone mark")
                    if (!Regex("^[a-z]+$").matches(token.base.lowercase())) add("'${token.text}' is not a pinyin syllable")
                    if (token.tone == NEUTRAL && tokens.size == han && !mayBeNeutral(hanChars, index)) {
                        add("'${token.text}' (${hanChars[index]}) is missing a tone mark")
                    }
                    if (token.text.first().isUpperCase() != expectCapital) add("'${token.text}' has wrong capitalization")
                    expectCapital = token.endsSentence
                }
            }
        }
    }

    @Test
    fun pinyinFollowsOneConventionForNegationAndOne() = report("sandhi") { p ->
        pinyinLanguages.flatMap { language ->
            val sentence = p.text(language)
            val tokens = pinyinTokens(p.reading(language).orEmpty())
            if (tokens.size != sentence.count(::isHan)) return@flatMap emptyList() // reported by pinyinMatchesEveryCharacter
            buildList {
                var han = -1
                sentence.forEachIndexed { i, ch ->
                    if (!isHan(ch)) return@forEachIndexed
                    han++
                    val next = sentence.getOrNull(i + 1)?.takeIf(::isHan)
                    val nextTone = next?.let { tokens[han + 1].tone }
                    val prev = sentence.getOrNull(i - 1)
                    val written = tokens[han].text.lowercase()
                    when (ch) {
                        rules.negation.character -> {
                            val expected = if (nextTone == 4) rules.negation.beforeFourthTone else rules.negation.elsewhere
                            if (written != expected) add("negation at $i should be '$expected', found '$written'")
                        }
                        rules.one.character -> {
                            // Ordinals, weekdays and repetitions (V one V) keep their own tone.
                            // V one V (as in the repeated-verb idiom): toneless, whatever the verb is.
                            if (next != null && prev == next && written == rules.one.betweenRepeatedVerb) return@forEachIndexed
                            if (prev != null && prev in rules.one.keepsOriginalToneAfter) {
                                if (written != rules.one.wordFinal) add("one after $prev at $i should be '${rules.one.wordFinal}', found '$written'")
                                return@forEachIndexed
                            }
                            if (next == null) {
                                if (written != rules.one.wordFinal) add("final one at $i should be '${rules.one.wordFinal}', found '$written'")
                                return@forEachIndexed
                            }
                            val expected = if (nextTone == 4 || nextTone == NEUTRAL) rules.one.beforeFourthOrNeutralTone else rules.one.beforeOtherTones
                            if (written != expected) add("one at $i should be '$expected', found '$written'")
                        }
                    }
                }
            }
        }
    }

    // --- helpers -----------------------------------------------------------

    /**
     * A syllable may lose its tone mark only for a listed particle character, the second syllable of a
     * listed word, a repeated character (reduplication) or the second verb of V one V. The rule is about
     * the character, not the bare syllable: the same letters can be a full tone in another word.
     */
    private fun mayBeNeutral(chars: String, index: Int): Boolean {
        val ch = chars[index]
        if (ch in rules.neutralCharacters) return true
        if (index >= 1 && chars[index - 1] == ch) return true
        if (index >= 2 && chars[index - 1] == rules.one.character && chars[index - 2] == ch) return true
        if (ch == rules.one.character && index >= 1 && index + 1 < chars.length && chars[index - 1] == chars[index + 1]) return true
        return rules.neutralWords.any { word ->
            (1 until word.length).any { offset ->
                val start = index - offset
                start >= 0 && chars.startsWith(word, start)
            }
        }
    }

    private fun report(field: String, check: (Phrase) -> List<String>) {
        val problems = catalog.phrases.flatMap { p -> check(p).map { "${p.id} [$field]: $it" } }
        assertTrue("Found ${problems.size} problem(s):\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private fun isHan(ch: Char) = Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN

    private data class Token(val text: String, val base: String, val tone: Int?, val endsSentence: Boolean)

    private fun pinyinTokens(pinyin: String): List<Token> =
        pinyin.trim().split(Regex("\\s+")).map { raw ->
            val text = raw.trim(',', '.', '?', '!', ';', ':')
            val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
            val marks = decomposed.filter { it in TONE_MARKS }
            val tone = when (marks.length) {
                0 -> NEUTRAL
                1 -> TONE_MARKS.indexOf(marks[0]) + 1
                else -> null
            }
            val base = decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            Token(text, base, tone, raw.last() in ".?!")
        }

    private companion object {
        // Names of standards, not vocabulary: ISO language code and script, and the registry's reading system.
        const val LATIN_RULES_LANGUAGE = "en"
        const val CHINESE = "zh"
        const val TRADITIONAL_SCRIPT = "Hant"
        const val PINYIN = "pinyin"

        const val NEUTRAL = 5
        const val TONE_MARKS = "̄́̌̀" // tone 1, 2, 3, 4
    }
}
