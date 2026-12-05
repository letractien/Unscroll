package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Uses the shipped catalog and targeted answer fixtures. */
class ExerciseEngineTest {
    private val catalog = TestCatalog.catalog
    private val han = catalog.languages.first { language -> catalog.phrases.any { p -> p.text(language).any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } } }
    private val latin = catalog.languages.first { it != han }

    @Test
    fun rungFollowsTheReviewStage() {
        assertEquals(Rung.ARRANGE_FIRST, ExerciseEngine.rungFor(0, firstSession = true))
        assertEquals(Rung.CHOOSE, ExerciseEngine.rungFor(0, firstSession = false))
        assertEquals(Rung.CHOOSE, ExerciseEngine.rungFor(1, firstSession = false))
        assertEquals(Rung.ARRANGE_MEANING, ExerciseEngine.rungFor(2, firstSession = false))
        assertEquals(Rung.LISTEN, ExerciseEngine.rungFor(3, firstSession = false))
        assertEquals(Rung.ARRANGE_EXTRAS, ExerciseEngine.rungFor(4, firstSession = false))
        assertEquals(Rung.MAINTENANCE, ExerciseEngine.rungFor(5, firstSession = false))
    }

    @Test
    fun aLongHanSentenceIsNeverArranged() {
        val longHan = catalog.phrases.map { it.text(han) }.first { ExerciseEngine.units(it).size > ExerciseEngine.MAX_ARRANGE_HAN }
        val shortHan = catalog.phrases.map { it.text(han) }.first { ExerciseEngine.units(it).size <= ExerciseEngine.MAX_ARRANGE_HAN }
        assertEquals(Rung.CHOOSE, ExerciseEngine.effectiveRung(Rung.ARRANGE_FIRST, longHan))
        assertEquals(Rung.CHOOSE, ExerciseEngine.effectiveRung(Rung.ARRANGE_MEANING, longHan))
        assertEquals(Rung.MAINTENANCE, ExerciseEngine.effectiveRung(Rung.ARRANGE_EXTRAS, longHan))
        assertEquals(Rung.ARRANGE_FIRST, ExerciseEngine.effectiveRung(Rung.ARRANGE_FIRST, shortHan))
        // The 10 character limit is for Han sentences only: a Latin sentence is always arranged.
        val longLatin = catalog.phrases.map { it.text(latin) }.maxBy { ExerciseEngine.units(it).size }
        assertEquals(Rung.ARRANGE_FIRST, ExerciseEngine.effectiveRung(Rung.ARRANGE_FIRST, longLatin))
    }

    @Test
    fun unitsAreLowerCaseWithoutPunctuationOrHanCharacters() {
        catalog.phrases.forEach { p ->
            val words = ExerciseEngine.units(p.text(latin))
            assertTrue(p.id, words.isNotEmpty() && words.all { w -> w == w.lowercase() && w.none { it in ".,!?" } })
            val chars = ExerciseEngine.units(p.text(han))
            assertTrue(p.id, chars.isNotEmpty() && chars.all { it.length == 1 })
        }
    }

    @Test
    fun comparisonUsesStringsSoIdenticalTilesAreInterchangeable() {
        val repeated = catalog.phrases.map { ExerciseEngine.units(it.text(han)) }.first { u -> u.size != u.toSet().size }
        val swapped = repeated.toMutableList()
        val firstRepeat = swapped.indexOfFirst { c -> swapped.count { it == c } > 1 }
        val other = swapped.indexOfLast { it == swapped[firstRepeat] }
        // Exchanging two identical tiles gives the same answer, so it must still be correct.
        swapped[firstRepeat] = repeated[other]; swapped[other] = repeated[firstRepeat]
        assertTrue(ExerciseEngine.matches(swapped, repeated))
        assertFalse(ExerciseEngine.matches(repeated.reversed(), repeated).takeIf { repeated != repeated.reversed() } ?: false)
    }

    @Test
    fun everyChoiceHasFourDistinctOptionsWithTheTargetOnce() {
        val random = Random(7)
        listOf(latin, han).forEach { language ->
            catalog.phrases.forEach { p ->
                listOf(false, true).forEach { hard ->
                    // Both ways of building the options: the sentence's own distractors, and other sentences of its track.
                    val fromPool = ExerciseEngine.options(p.withoutDistractors(), catalog.phrases, language, hard, random)
                    assertEquals("${p.id} $hard pool", ExerciseEngine.OPTION_COUNT, fromPool.size)
                    assertEquals("${p.id} $hard pool", fromPool.size, fromPool.map { ExerciseEngine.units(it) }.toSet().size)
                    val options = ExerciseEngine.options(p, catalog.phrases, language, hard, random)
                    assertEquals("${p.id} $hard", ExerciseEngine.OPTION_COUNT, options.size)
                    assertEquals("${p.id} $hard", 1, options.count { it == p.text(language) })
                    assertEquals("${p.id} $hard", options.size, options.map { ExerciseEngine.units(it) }.toSet().size)
                }
            }
        }
    }

    @Test
    fun theEasyFormTakesTwoSentencesFromTheSameSceneWhenItCan() {
        val random = Random(3)
        val p = catalog.phrases.first().withoutDistractors()
        val options = ExerciseEngine.options(p, catalog.phrases, latin, hard = false, random)
        val byText = catalog.phrases.associateBy { it.text(latin) }
        val sameScene = options.mapNotNull { byText[it] }.count { it.category.id == p.category.id && it.id != p.id }
        assertTrue("same-scene distractors: $sameScene", sameScene >= 1)
    }

    @Test
    fun theRatioTurnsStudyIntoBonusTime() {
        // 25 minutes of study at 5:1 is 5 minutes; 100 minutes is 20; 10:1 halves it.
        assertEquals(5 * 60_000L, ExerciseEngine.bonusMs(25 * 60.0, 5))
        assertEquals(20 * 60_000L, ExerciseEngine.bonusMs(100 * 60.0, 5))
        assertEquals(5 * 60_000L, ExerciseEngine.bonusMs(50 * 60.0, 10))
        assertEquals(9_000L, ExerciseEngine.bonusMs(45.0, 5))
    }

    @Test
    fun thinkFirstTimeHasAtLeastOneSecondBeforeChoices() {
        // The recall seconds come before the choices, so the learner still gets a brief pause before revealing options.
        assertTrue(ExerciseEngine.RECALL_SECONDS >= 1)
    }

    @Test
    fun theShareOfTheBonusNeverGrowsWithTimeAndNeverReachesZero() {
        assertEquals(1.0, ExerciseEngine.speedShare(0), 0.0)
        assertEquals(1.0, ExerciseEngine.speedShare(ExerciseEngine.FULL_BONUS_MS), 0.0)
        assertEquals(ExerciseEngine.SLOWEST_BONUS_SHARE, ExerciseEngine.speedShare(ExerciseEngine.SLOWEST_BONUS_MS), 0.0)
        assertEquals(ExerciseEngine.SLOWEST_BONUS_SHARE, ExerciseEngine.speedShare(10 * 60_000L), 0.0)
        var before = 1.0
        for (ms in 0L..60_000L step 500L) {
            val share = ExerciseEngine.speedShare(ms)
            assertTrue("share grew at $ms ms", share <= before)
            assertTrue(share >= ExerciseEngine.SLOWEST_BONUS_SHARE)
            before = share
        }
    }

    @Test
    fun aSentenceWithItsOwnDistractorsAsksTheRightOneAmongThem() {
        val latin = catalog.languages.first { !it.hasReading }
        val plain = catalog.phrases.first { it.supports(latin) }
        // The built-in sentences bring their own distractors once the content has them; before that the pool is used.
        val options = ExerciseEngine.options(plain, catalog.phrases, latin, hard = false, Random(5))
        assertEquals(ExerciseEngine.OPTION_COUNT, options.size)
        assertTrue(plain.text(latin) in options)
        if (plain.distractors(latin).isNotEmpty()) {
            assertEquals((plain.distractors(latin) + plain.text(latin)).toSet(), options.toSet())
        }
    }

    private fun Phrase.withoutDistractors() = copy(distractors = emptyMap(), distractorReadings = emptyMap())

    @Test
    fun everyBuiltInSentenceAsksTheRightOneAmongItsOwnNearMisses() {
        catalog.languages.forEach { language ->
            catalog.phrases.filter { it.supports(language) }.forEach { p ->
                val options = ExerciseEngine.options(p, catalog.phrases, language, hard = false, Random(11))
                val own = p.distractors(language)
                if (own.isNotEmpty()) {
                    assertEquals("${p.id} ${language.tag}", (own + p.text(language)).toSet(), options.toSet())
                } else {
                    assertEquals("${p.id} ${language.tag}", ExerciseEngine.OPTION_COUNT, options.size)
                    assertEquals("${p.id} ${language.tag}", 1, options.count { it == p.text(language) })
                }
            }
        }
    }

    @Test
    fun theHarderFormsOpenOnlyAfterSpacedConfirmationOfTheSentence() {
        val chooseOnly = listOf(ExerciseMode.CHOOSE)
        assertEquals(chooseOnly, ExerciseEngine.modesFor(0, 5, chinese = true))
        assertEquals(chooseOnly, ExerciseEngine.modesFor(1, 50, chinese = true))
        assertEquals(ExerciseMode.HAN_CLOZE, ExerciseEngine.modesFor(2, 0, chinese = true).first())
        assertEquals(ExerciseMode.HAN, ExerciseEngine.modesFor(2, 1, chinese = true).first())
        val advanced = (0..7).map { ExerciseEngine.modesFor(3, it, chinese = true).first() }
        assertEquals(8, advanced.toSet().size)
        assertTrue(ExerciseMode.ARRANGE_FROM_MEANING in advanced)
        assertTrue(ExerciseMode.ARRANGE_FROM_PINYIN in advanced)
        assertEquals(ExerciseMode.CHOOSE, ExerciseEngine.modesFor(3, 2, chinese = true).last())
    }

    @Test
    fun chineseLessonSentencesUnlockReviewFormatsAcrossFirstDayRepeats() {
        fun modes(stage: Int, seenCount: Int, today: Boolean = true) =
            ExerciseEngine.modesFor(stage, seenCount, chinese = true, lessonPractice = true, introducedToday = today)

        assertEquals(listOf(ExerciseMode.CHOOSE), modes(0, 1))
        assertEquals(listOf(ExerciseMode.CHOOSE), modes(0, 5))
        assertEquals(listOf(ExerciseMode.CLOZE, ExerciseMode.CHOOSE), modes(1, 2))
        assertEquals(
            listOf(
                ExerciseMode.CLOZE, ExerciseMode.ARRANGE, ExerciseMode.MEANING,
                ExerciseMode.PINYIN, ExerciseMode.HAN_CLOZE, ExerciseMode.HAN, ExerciseMode.CHOOSE
            ),
            (2..8).map { modes(1, it).first() }
        )
        assertEquals(ExerciseMode.CLOZE, modes(1, 9).first())
        val earlyReview = modes(1, 3, today = false)
        assertTrue(earlyReview.containsAll(listOf(ExerciseMode.CLOZE, ExerciseMode.ARRANGE, ExerciseMode.MEANING)))
        assertFalse(ExerciseMode.HAN in earlyReview)
        val confirmedReview = modes(2, 3, today = false)
        assertTrue(confirmedReview.containsAll(listOf(ExerciseMode.CLOZE, ExerciseMode.ARRANGE, ExerciseMode.HAN_CLOZE)))
    }

    @Test
    fun listeningJoinsOnlyTheAdvancedReviewRotationInEveryLanguage() {
        for (chinese in listOf(false, true)) {
            for (seenCount in 0..10) {
                for (stage in 0..2) {
                    assertFalse(ExerciseMode.LISTEN in ExerciseEngine.modesFor(stage, seenCount, chinese, lessonPractice = chinese))
                }
                assertTrue(ExerciseMode.LISTEN in ExerciseEngine.modesFor(3, seenCount, chinese, lessonPractice = chinese))
            }
            assertTrue((0..10).any { ExerciseEngine.modesFor(3, it, chinese, lessonPractice = chinese).first() == ExerciseMode.LISTEN })
        }
    }

    @Test
    fun firstDayVarietyIsOnlyForChinese() {
        for (seen in 2..12) {
            assertEquals(listOf(ExerciseMode.CHOOSE), ExerciseEngine.modesFor(1, seen, chinese = false, introducedToday = true))
        }
        assertTrue(ExerciseMode.CLOZE in ExerciseEngine.modesFor(1, 2, chinese = true, introducedToday = true))
    }

    @Test
    fun everyChineseLessonSuppliesRealVocabularyBlanksAndShuffledWordTiles() {
        val full = TestCatalog.full
        val language = checkNotNull(full.language("zh-Hant-TW"))
        val reference = File("src/main/assets/learning/vocabulary.json").reader().use(VocabularyReference::parse)
        for (lesson in reference.lessons) {
            val lessonWords = lesson.words.mapTo(HashSet()) { it.text }
            val sentences = full.phrases.filter { it.isSentence && it.category.lesson == lesson.number && it.supports(language) }
            var blanks = 0
            var arrangements = 0
            for (phrase in sentences) {
                val text = phrase.text(language)
                val chunks = ExerciseEngine.hanChunks(text, reference.wordTexts)
                val tiles = chunks.map { it.text }
                assertEquals(phrase.id, ExerciseEngine.units(text).joinToString(""), tiles.joinToString(""))
                val cloze = ExerciseEngine.lessonCloze(phrase, language, lesson.words, chunks, Random(7))
                if (cloze != null) {
                    blanks++
                    assertTrue(phrase.id, cloze.options.all { it in lessonWords })
                    assertEquals(phrase.id, ExerciseEngine.OPTION_COUNT, cloze.options.distinct().size)
                    assertEquals(phrase.id, 1, cloze.options.count { it == cloze.answer })
                    assertEquals(phrase.id, text, cloze.maskedSentence.replace("____", cloze.answer))
                }
                ExerciseEngine.arrange(phrase, language, Random(7), tiles)?.let { arrange ->
                    arrangements++
                    assertEquals(phrase.id, tiles, listOf(arrange.start) + arrange.answer)
                    assertEquals(phrase.id, arrange.answer.sorted(), arrange.tiles.sorted())
                    assertFalse(phrase.id, ExerciseEngine.matches(arrange.tiles, arrange.answer))
                }
            }
            assertTrue("Lesson ${lesson.number} needs vocabulary blanks", blanks > sentences.size / 2)
            assertTrue("Lesson ${lesson.number} needs arrangements", arrangements > sentences.size / 2)
        }

        val phrase = checkNotNull(full.phrase("person_001"))
        val text = phrase.text(language)
        val chunks = ExerciseEngine.hanChunks(text, reference.wordTexts)
        val expected = listOf("vocaba_050", "vocaba_011", "vocaba_002").map { checkNotNull(full.phrase(it)).text(language) }
        assertEquals(expected, chunks.map { it.text })
        val cloze = checkNotNull(ExerciseEngine.lessonCloze(phrase, language, reference.lessons.first().words, chunks, Random(7)))
        assertEquals(text.replace(expected.last(), "____"), cloze.maskedSentence)
        assertEquals(expected.last(), cloze.answer)
    }

    @Test
    fun wholeSentenceArrangementsShuffleEveryTileWithoutGivingTheFirstAway() {
        val catalog = TestCatalog.full
        val language = checkNotNull(catalog.language("zh-Hant-TW"))
        val phrase = checkNotNull(catalog.phrase("person_001"))
        val chunks = ExerciseEngine.tileUnits(phrase.text(language))
        for (seed in 0..10) {
            val question = checkNotNull(ExerciseEngine.arrange(phrase, language, Random(seed), chunks, wholeSentence = true))
            assertEquals(null, question.start)
            assertEquals(chunks, question.answer)
            assertEquals(chunks.sorted(), question.tiles.sorted())
            assertFalse(ExerciseEngine.matches(question.tiles, question.answer))
        }
        val english = ExerciseEngine.modesFor(2, 0, chinese = false)
        assertTrue(ExerciseMode.ARRANGE_FROM_MEANING in english)
        assertFalse(ExerciseMode.ARRANGE_FROM_PINYIN in english)
    }

    @Test
    fun clozePinyinMasksOnlyTheMissingCharacters() {
        val catalog = TestCatalog.full
        val language = checkNotNull(catalog.language("zh-Hant-TW"))
        val phrase = checkNotNull(catalog.phrase("react_005"))
        val sentence = phrase.text(language)
        val reading = checkNotNull(phrase.reading(language))
        val blank = checkNotNull(ExerciseEngine.cloze(phrase, language, Random(7)))
        val expected = reading.substringBefore(',') + ", ____" + reading.last()
        assertEquals(expected, ExerciseEngine.maskedClozeReading(sentence, blank, reading))
        assertEquals(null, ExerciseEngine.maskedClozeReading(sentence, blank, reading.replace(" ", "")))
    }

    @Test
    fun meaningsRequireFourDistinctChoicesEvenWhenSeveralPhrasesShareATranslation() {
        val catalog = TestCatalog.full
        val target = catalog.phrases.first { it.isSentence }.copy(meaningDistractors = emptyList())
        val repeatedMeanings = (1..4).map { target.copy(id = "same-meaning-$it") }
        assertTrue(ExerciseEngine.meaningOptions(target, repeatedMeanings, Random(7)).isEmpty())

        val repeatedAuthoring = target.copy(meaningDistractors = listOf(target.meaning, target.meaning))
        val choices = ExerciseEngine.meaningOptions(repeatedAuthoring, catalog.phrases, Random(7))
        assertEquals(ExerciseEngine.OPTION_COUNT, choices.toSet().size)
        assertEquals(1, choices.count { it == target.meaning })
    }

    @Test
    fun noVocabularyBlankOffersTwoWordsThatFillTheSameSlot() {
        val full = TestCatalog.full
        val language = checkNotNull(full.language("zh-Hant-TW"))
        val reference = File("src/main/assets/learning/vocabulary.json").reader().use(VocabularyReference::parse)
        val index = ExerciseEngine.HanIndex(reference.wordTexts)
        var checked = 0
        for (lesson in reference.lessons) {
            for (phrase in full.phrases.filter { it.isSentence && it.category.lesson == lesson.number && it.supports(language) }) {
                val chunks = ExerciseEngine.hanChunks(phrase.text(language), index)
                for (seed in 1..5) {
                    val cloze = ExerciseEngine.lessonCloze(phrase, language, lesson.words, chunks, Random(seed), reference.slotGroups) ?: continue
                    checked++
                    val rivals = cloze.options.filter { it != cloze.answer && ExerciseEngine.sameSlot(cloze.answer, it, reference.slotGroups) }
                    assertTrue("${phrase.id}: ${cloze.answer} vs $rivals", rivals.isEmpty())
                }
            }
        }
        assertTrue(reference.slotGroups.isNotEmpty())
        assertTrue(checked > 100)
    }

    @Test
    fun theVietnamNationalityBlankDoesNotOfferOtherCountries() {
        val catalog = TestCatalog.full
        val language = checkNotNull(catalog.language("zh-Hant-TW"))
        val phrase = checkNotNull(catalog.phrase("country_001"))
        val american = checkNotNull(catalog.phrase("country_004"))
        val reference = File("src/main/assets/learning/vocabulary.json").reader().use(VocabularyReference::parse)
        val vietnam = phrase.cloze(language).single().dropLast(1)
        val unitedStates = american.cloze(language).single().drop(1).dropLast(1)
        val countries = reference.slotGroups.single { vietnam in it }
        assertTrue(unitedStates in countries)
        val chunks = ExerciseEngine.hanChunks(phrase.text(language), reference.wordTexts)
        repeat(64) { seed ->
            val question = checkNotNull(ExerciseEngine.lessonCloze(
                phrase, language, reference.lessons.first().words, chunks, Random(seed), reference.slotGroups
            ))
            assertEquals(phrase.text(language).replace(vietnam, "____"), question.maskedSentence)
            assertEquals(vietnam, question.answer)
            assertEquals(listOf(vietnam), question.options.filter { it in countries })
        }
    }

    @Test
    fun everyBuiltInSentenceHasABlankTilesAndMeaningChoices() {
        catalog.languages.forEach { language ->
            val track = catalog.phrases.filter { it.inTrackOf(language) }
            track.forEach { p ->
                val cloze = ExerciseEngine.cloze(p, language, Random(7))
                if (language == han) assertNotNull("${p.id} needs a typed blank", cloze)
                if (cloze != null) {
                    assertTrue(p.id, "____" in cloze.maskedSentence)
                    assertEquals(p.id, if (language == han) 1 else ExerciseEngine.OPTION_COUNT, cloze.options.toSet().size)
                    assertTrue(p.id, cloze.answer in cloze.options)
                }

                ExerciseEngine.arrange(p, language, Random(7))?.let { arrange ->
                    assertEquals(p.id, ExerciseEngine.tileUnits(p.text(language)), listOf(arrange.start) + arrange.answer)
                    val left = arrange.tiles.toMutableList()
                    assertTrue(p.id, arrange.answer.all { left.remove(it) })
                }

                val meanings = ExerciseEngine.meaningOptions(p, track, Random(7))
                assertEquals(p.id, ExerciseEngine.OPTION_COUNT, meanings.map { it.lowercase() }.toSet().size)
                assertEquals(p.id, 1, meanings.count { it == p.meaning })
            }
        }
    }

    @Test
    fun everyBuiltInSentenceHasItsOwnLeadInAndWrongOptions() {
        catalog.languages.forEach { language ->
            catalog.phrases.forEach { p ->
                assertTrue("${p.id} ${language.tag} lead-in", !p.leadIn(language).isNullOrBlank())
                if (language == han) assertEquals(p.id, PhraseCatalog.DISTRACTOR_COUNT, p.distractors(language).size)
            }
        }
    }

    /** A shared lead-in is answered by every sentence that has it, which gives a question several right answers. */
    @Test
    fun leadInsVaryAndHiddenTranslationQuestionsDoNotSharePossibleReplies() {
        catalog.languages.forEach { language ->
            val shared = catalog.phrases.groupBy { it.leadIn(language) }.values.filter { it.size > 1 }
            // Two sentences may follow the same line only when neither offers the other as a wrong option.
            if (language != han) shared.forEach { group ->
                val texts = group.map { it.text(language) }.toSet()
                group.forEach { p -> assertTrue("${p.id} ${language.tag}", p.distractors(language).none { it in texts }) }
            }
            catalog.categories.forEach { category ->
                val lesson = catalog.phrases.filter { it.category == category }
                assertTrue("${category.id} ${language.tag} has one lead-in for the lesson", lesson.map { it.leadIn(language) }.toSet().size > 1)
            }
        }
    }

    @Test
    fun markedCatalogReadingsCanBeTypedWithoutSpacesOrPunctuation() {
        catalog.phrases.forEach { p ->
            val reading = p.reading(han)!!
            val compact = reading.filter { it.isLetter() }
            assertTrue(p.id, PinyinAnswer.matches(compact.uppercase(), listOf(reading)))
        }
    }

    @Test
    fun pinyinRequiresCorrectTonesAndKeepsUmlautDistinct() {
        assertTrue(PinyinAnswer.matches("ni3 hao3 ma0", listOf("Nǐ hǎo ma?")))
        assertTrue(PinyinAnswer.matches("nǐ-hǎo ma", listOf("Nǐ hǎo ma?")))
        assertFalse(PinyinAnswer.matches("ni hao ma", listOf("Nǐ hǎo ma?")))
        assertFalse(PinyinAnswer.matches("ni3hao4ma5", listOf("Nǐ hǎo ma?")))
        assertTrue(PinyinAnswer.matches("nu:3", listOf("nǚ")))
        assertTrue(PinyinAnswer.matches("nv3", listOf("nǚ")))
        assertFalse(PinyinAnswer.matches("nu3", listOf("nǚ")))
    }

    @Test
    fun hanTypingIgnoresPunctuationAndWhitespace() {
        val answer = checkNotNull(catalog.phrase("thing_001")).text(han)
        val characters = ExerciseEngine.units(answer)
        assertTrue(ExerciseEngine.matchesHan(characters.joinToString(" "), answer))
        assertFalse(ExerciseEngine.matchesHan(characters.drop(1).joinToString(""), answer))
        assertFalse(ExerciseEngine.matchesHan(characters.reversed().joinToString(""), answer))
    }
}
