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
        val starterIds = catalog.languages.flatMap { it.startWith }.toSet()
        val compactDrillIds = setOf("grammar_shi", "numbers", "measure_words")
        catalog.categories.forEach { category ->
            val count = catalog.phrases.count { it.category == category }
            val minimum = if (category.id in starterIds || category.id in compactDrillIds) 5 else 18
            assertTrue("${category.id} has only $count sentences (wanted $minimum)", count >= minimum)
        }
        // Two source chapters are a compact foundation, not a three-month phrase encyclopedia.
        assertTrue("only ${catalog.phrases.size} sentences", catalog.phrases.size >= 72)
        catalog.pools.forEach { pool -> assertTrue("pool ${pool.id} is empty", catalog.phrases.any { it.poolId == pool.id }) }
        assertEquals(100, catalog.pools.sumOf { it.weight })
    }

    @Test
    fun everyLanguageHasATrackWithEnoughSentencesAndScenesToRotateThrough() {
        catalog.languages.forEach { language ->
            val track = catalog.phrases.filter { language.allows(it.level(language)) }
            assertTrue("${language.tag} has only ${track.size} beginner sentences", track.size >= 72)
            // The sentences of a track are short enough to learn: no more than 14 words in a Latin language, 24 Han characters in Chinese.
            val tooLong = track.filter { p ->
                val text = p.text(language)
                if (language.hasReading) text.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } > 24
                else text.trim().split(" ").size > 14
            }
            assertTrue("${language.tag} track has long sentences: ${tooLong.map { it.id }}", tooLong.isEmpty())
            val groups = catalog.categories.count { category -> track.count { it.category == category } >= 8 }
            assertTrue("${language.tag} has only $groups lesson groups", groups >= 8)
        }
    }

    @Test
    fun theFirstLessonsOfALanguageAreCompleteAndInItsTrack() {
        catalog.languages.filter { it.startWith.isNotEmpty() }.forEach { language ->
            language.startWith.forEach { id ->
                val lesson = catalog.phrases.filter { it.category.id == id }
                assertTrue("lesson $id has only ${lesson.size} sentences", lesson.size >= 5)
                // Every sentence of a lesson must be studied in that language, or the lesson could never be finished.
                assertTrue("lesson $id has sentences outside the ${language.tag} track", lesson.all { it.inTrackOf(language) })
            }
            // The lessons come before everything else in the manifest, in the order they are taught.
            assertEquals(language.startWith, catalog.categories.map { it.id }.take(language.startWith.size))
        }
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
        val texts = catalog.languages.flatMap { listOfNotNull(p.text(it), p.reading(it), p.grammar(it)) } + p.meaning + p.note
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
    fun everyStudyLanguageHasItsOwnSentenceFormula() = report("grammar") { p ->
        catalog.languages.flatMap { language ->
            val formula = p.grammar(language)
            buildList {
                if (!formula.contains(" + ")) add("${language.tag}: formula has no ' + ' between its parts")
                if (formula.length > 120) add("${language.tag}: formula is longer than 120 characters")
                if (formula.contains("  ") || formula.contains("...") || formula.contains("…")) add("${language.tag}: formula has stray spacing or dots")
                val hasHan = formula.any { isHan(it) }
                if (code(language) == CHINESE && !hasHan) add("${language.tag}: formula has no fixed Chinese word")
                if (code(language) != CHINESE && formula.any { it.code > 127 }) add("${language.tag}: formula has non-ASCII characters")
                // A formula is not prose: no Vietnamese letters and no pinyin tone marks.
                if (Regex("""[ăâđêôơưáàảãạéèẻẽẹíìỉĩịóòỏõọúùủũụýỳỷỹỵāēīōūǎěǐǒǔ]""", RegexOption.IGNORE_CASE).containsMatchIn(formula)) {
                    add("${language.tag}: formula contains Vietnamese letters or pinyin")
                }
            }
        }
    }

    /** A formula must follow its sentence: every fixed word it keeps is in the sentence, in the same order. */
    @Test
    fun formulaFixedWordsAppearInTheirSentenceInOrder() = report("grammar") { p ->
        val slot = Regex("""(S|V|O|N|N-s|Adj|Adj-er|Adj-est|Adv|adv|Time|Place|Clause|Num\+M|Num|M|V-ing|V-ed|V-s)""")
        val auxiliaries = setOf("be", "will", "would", "have", "has", "had", "am", "are", "is", "was", "were", "been", "do", "does", "did", "can", "could")
        catalog.languages.flatMap { language ->
            val latin = code(language) == LATIN_RULES_LANGUAGE
            val sentence = if (latin) p.text(language).lowercase().replace('’', '\'') else p.text(language)
            var position = 0
            buildList {
                p.grammar(language).split(" + ").forEach { part ->
                    val words = part.trim().trimEnd(',', '.', '?', '!', '，', '。', '？', '！').split(Regex("\\s+"))
                    words.map { it.trimEnd(',', '.', '?', '!') }.filter { it.isNotEmpty() && !slot.matches(it) }.forEach { raw ->
                        val word = if (latin) raw.lowercase() else raw
                        // "be", "will"... stand for forms the sentence may contract (I'm, I'll), so they are not matched.
                        if (latin && (word in auxiliaries || word.contains('\'') || word.startsWith("n'"))) return@forEach
                        val at = sentence.indexOf(word, position)
                        if (at < 0) add("${language.tag}: '$word' of the formula is not in the sentence in this order")
                        else position = at + word.length
                    }
                }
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
        pinyinLanguages.flatMap { language -> pinyinProblems(p.text(language), p.reading(language).orEmpty()).map { "${language.tag}: $it" } }
    }

    @Test
    fun pinyinFollowsOneConventionForNegationAndOne() = report("sandhi") { p ->
        pinyinLanguages.flatMap { language -> sandhiProblems(p.text(language), p.reading(language).orEmpty()) }
    }

    @Test
    fun leadInPinyinMatchesEveryCharacter() = report("lead-in pinyin") { p ->
        pinyinLanguages.flatMap { language ->
            val text = p.leadIn(language) ?: return@flatMap emptyList<String>()
            val reading = p.leadInReading(language).orEmpty()
            pinyinProblems(text, reading) + sandhiProblems(text, reading)
        }
    }

    /** Chinese options are complete course utterances. English can use authored near misses. */
    @Test
    fun distractorsFollowTheRulesOfSentences() = report("distractors") { p ->
        catalog.languages.flatMap { language ->
            val target = p.text(language)
            val wrong = p.distractors(language)
            val units = wrong.map { ExerciseEngine.units(it) }
            val targetUnits = ExerciseEngine.units(target)
            buildList {
                // Near misses are optional. Without them the engine builds choices and cloze prompts from the lesson bank.
                if (wrong.isNotEmpty() && wrong.size != PhraseCatalog.DISTRACTOR_COUNT) {
                    add("${language.tag}: has ${wrong.size} distractors")
                }
                if (units.toSet().size != units.size) add("${language.tag}: two distractors are the same")
                wrong.forEachIndexed { i, text ->
                    val label = "${language.tag}: distractor ${i + 1} ($text)"
                    if (units[i] == targetUnits) add("$label does not differ from the sentence in its words")
                    if (!language.hasReading) {
                        val edits = editDistance(targetUnits, units[i])
                        if (edits > MAX_WORD_EDITS) add("$label is $edits edits away, more than $MAX_WORD_EDITS")
                    }
                    if (text.trim() != text || text.contains("  ")) add("$label has stray spaces")
                    if (code(language) == LATIN_RULES_LANGUAGE) {
                        if (text.last() != target.last()) add("$label does not end with the mark of the sentence")
                        if (!text.first().isUpperCase()) add("$label does not start with a capital letter")
                        if (Regex("""…|\.\.\.|[+/()\[\]_<>]|\s[,.?!]""").containsMatchIn(text)) add("$label contains a placeholder or pattern symbol")
                    } else {
                        if (text.last() !in "。？！" || text.endsWith('？') != target.endsWith('？')) {
                            add("$label has incorrect punctuation for the question or statement")
                        }
                        if (text.any { !isHan(it) && it !in rules.chinesePunctuation }) add("$label contains a character that is neither Han nor allowed punctuation")
                        if (text.any { it in rules.simplifiedOnly }) add("$label contains simplified characters")
                        if (text.count(::isHan) < 4) add("$label has fewer than 4 Han characters")
                    }
                }
                if (language.hasReading) {
                    val readings = p.distractorReadings(language)
                    if (readings.size != wrong.size) add("${language.tag}: ${readings.size} readings for ${wrong.size} distractors")
                    wrong.zip(readings).forEach { (text, reading) ->
                        pinyinProblems(text, reading).forEach { add("${language.tag}: pinyin of '$text': $it") }
                        sandhiProblems(text, reading).forEach { add("pinyin of '$text': $it") }
                    }
                }
            }
        }
    }

    // --- helpers -----------------------------------------------------------

    private fun pinyinProblems(sentence: String, reading: String): List<String> {
        val tokens = pinyinTokens(reading)
        val hanChars = rules.withoutErhuaSuffix(sentence).filter(::isHan)
        val han = hanChars.length
        return buildList {
            if (tokens.size != han) add("${tokens.size} syllables for $han characters")
            var expectCapital = true
            tokens.forEachIndexed { index, token ->
                if (token.tone == null) add("'${token.text}' has more than one tone mark")
                if (!Regex("^[a-z]+$").matches(token.base.lowercase())) add("'${token.text}' is not a pinyin syllable")
                if (token.tone == NEUTRAL && tokens.size == han && !mayBeNeutral(hanChars, index)) {
                    add("'${token.text}' (${hanChars[index]}) is missing a tone mark")
                }
                if (expectCapital && !token.text.first().isUpperCase()) add("'${token.text}' must start with a capital")
                expectCapital = token.endsSentence
            }
        }
    }

    private fun sandhiProblems(sentence: String, reading: String): List<String> {
        val tokens = pinyinTokens(reading)
        val aligned = rules.withoutErhuaSuffix(sentence)
        if (tokens.size != aligned.count(::isHan)) return emptyList() // reported by pinyinProblems
        return buildList {
            var han = -1
            aligned.forEachIndexed { i, ch ->
                if (!isHan(ch)) return@forEachIndexed
                han++
                val next = aligned.getOrNull(i + 1)?.takeIf(::isHan)
                val nextTone = next?.let { tokens[han + 1].tone }
                val prev = aligned.getOrNull(i - 1)
                val written = tokens[han].text.lowercase()
                when (ch) {
                    rules.negation.character -> {
                        val expected = if (nextTone == 4) rules.negation.beforeFourthTone else rules.negation.elsewhere
                        if (written != expected) add("negation at $i should be '$expected', found '$written'")
                    }
                    rules.one.character -> {
                        // Ordinals, weekdays and repetitions (V one V) keep their own tone.
                        if (next != null && prev == next && written == rules.one.betweenRepeatedVerb) return@forEachIndexed
                        if (prev != null && prev in rules.one.keepsOriginalToneAfter) {
                            if (written != rules.one.wordFinal) add("one after $prev at $i should be '${rules.one.wordFinal}', found '$written'")
                            return@forEachIndexed
                        }
                        // Digits read one by one (a year, a phone number): the one keeps its own tone.
                        if (next != null && next in rules.one.keepsOriginalToneBefore) {
                            if (written != rules.one.wordFinal) add("one before the digit $next at $i should be '${rules.one.wordFinal}', found '$written'")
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

    /** Levenshtein distance between two lists of units (words, or Han characters). */
    private fun editDistance(a: List<String>, b: List<String>): Int {
        var previous = IntArray(b.size + 1) { it }
        for (i in 1..a.size) {
            val current = IntArray(b.size + 1)
            current[0] = i
            for (j in 1..b.size) {
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            previous = current
        }
        return previous[b.size]
    }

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

        /** An authored English distractor stays near the original sentence. */
        const val MAX_WORD_EDITS = 3
        const val TONE_MARKS = "̄́̌̀" // tone 1, 2, 3, 4
    }

    /**
     * No connector may carry the bank: each of so / but / because / if / when (English) and the four matching Chinese connectors
     * is a fixed word in at most 7% of the formulas, so the learner meets many different structures, not one repeated.
     */
    @Test
    fun noConnectorStructureIsRepeatedTooOften() {
        val connectors = mapOf(
            LATIN_RULES_LANGUAGE to listOf("so", "but", "because", "if", "when"),
            CHINESE to rules.connectors.getValue(CHINESE)
        )
        val limit = catalog.phrases.size * 7 / 100
        catalog.languages.forEach { language ->
            val words = connectors[code(language)] ?: return@forEach
            val counts = words.associateWith { word ->
                catalog.phrases.count { p ->
                    p.grammar(language).split(" + ").any { it.trim().trim(',', '.', '?', '!', '，', '。', '？', '！').lowercase() == word }
                }
            }
            counts.forEach { (word, count) -> assertTrue("${language.tag}: '$word' is in $count formulas (more than $limit)", count <= limit) }
        }
    }
}
