package com.oryvii.unscroll.data.learning

import androidx.compose.runtime.Immutable

/** The CEFR scale is a closed, published standard, so it is the one vocabulary the code may name. */
enum class Level { A1, A2, B1, B2, C1 }

/**
 * A group of categories sharing one selection weight. [weight] is the desired percentage of *new*
 * sentences drawn from the pool, not a share of study time.
 */
@Immutable
data class ContentPool(val id: String, val weight: Int)

/**
 * What a category holds. Recognition ([WORD]) introduces each word before its reading ([TYPING]).
 * Both are practised alongside dialogue ([SENTENCE]).
 */
enum class CategoryKind { SENTENCE, WORD, TYPING }

/** A category from the manifest. Titles are keyed by UI language code (for example "en"). */
@Immutable
data class Category(
    val id: String,
    val idPrefix: String,
    val poolId: String,
    private val titles: Map<String, String>,
    val kind: CategoryKind = CategoryKind.SENTENCE,
    /** The study languages (tags) that have this category; null = all of them. */
    val languages: Set<String>? = null,
    /** The lesson (course file) of the category, 1 first; new sentences are studied lesson by lesson. Null = after all lessons. */
    val lesson: Int? = null,
    private val shortTitles: Map<String, String> = emptyMap(),
    /** Conversation practice introduced after the lesson's foundation sentences. */
    val advanced: Boolean = false
) {
    /** Whether the category has phrases in the study language [tag]. */
    fun covers(tag: String): Boolean = languages?.contains(tag) ?: true

    /** The title in [uiLanguage] (a language code), or the English one when it has no translation. */
    fun title(uiLanguage: String): String = titles[uiLanguage] ?: titles.getValue(FALLBACK_UI_LANGUAGE)

    /** The compact title used in the exercise header. */
    fun shortTitle(uiLanguage: String): String =
        shortTitles[uiLanguage] ?: titles[uiLanguage] ?: shortTitles[FALLBACK_UI_LANGUAGE] ?: title(uiLanguage)

    companion object {
        /** The language of the default resources; every category must have a title in it. */
        const val FALLBACK_UI_LANGUAGE = "en"
    }
}

/**
 * One complete sentence with its translations. Texts are keyed by BCP 47 tag, so the class knows no
 * language. [id] is saved with the learner's progress and must never change or be reused.
 * [frequency] runs from 1 (rare) to 5 (said every day): common sentences are shown more often.
 */
@Immutable
data class Phrase(
    val id: String,
    val category: Category,
    val level: Level,
    val frequency: Int,
    val poolId: String,
    private val texts: Map<String, String>,
    private val readings: Map<String, String>,
    private val notes: Map<String, String>,
    private val grammars: Map<String, String>,
    val meaningTag: String,
    /** Levels that differ from [level] for one study language, by tag: a sentence can be easy in one language and hard in another. */
    private val levelOverrides: Map<String, Level> = emptyMap(),
    /** Wrong options for this question, by language tag. */
    private val distractors: Map<String, List<String>> = emptyMap(),
    /** The reading of each distractor, in the same order, for a language with a reading system. */
    private val distractorReadings: Map<String, List<String>> = emptyMap(),
    /** Optional partner sentence spoken before this sentence to lead naturally into the question and answer. */
    private val leadIns: Map<String, String> = emptyMap(),
    /** Optional reading (e.g. pinyin) of [leadIns] for languages with a reading system. */
    private val leadInReadings: Map<String, String> = emptyMap(),
    /** The fill-in-the-blank question by language tag: the word to blank out first, then the wrong words. */
    private val clozes: Map<String, List<String>> = emptyMap(),
    /** True for a sentence the learner added: it has the one study language it was written in, and its notes and hints are optional. */
    val isCustom: Boolean = false,
    private val readingAlternatives: Map<String, List<String>> = emptyMap(),
    internal val meaningDistractors: List<String> = emptyList()
) {
    /** A sentence, as opposed to a single word card. */
    val isSentence: Boolean get() = category.kind == CategoryKind.SENTENCE

    /** A typing card practises a word already introduced by its recognition card. */
    internal val introducesStudyItem: Boolean get() = category.kind != CategoryKind.TYPING

    internal fun introducedSince(progress: PhraseProgress, since: Long): Boolean =
        introducesStudyItem && progress.firstSeenAt >= since

    fun text(language: StudyLanguage): String = texts.getValue(language.tag)

    fun alternativeReadings(language: StudyLanguage): List<String> = readingAlternatives[language.tag].orEmpty()

    /** The word to blank out and then its wrong choices; empty when the sentence has no such question. */
    fun cloze(language: StudyLanguage): List<String> = clozes[language.tag].orEmpty()

    /** The partner sentence spoken right before this sentence in [language], or null when none. */
    fun leadIn(language: StudyLanguage): String? = leadIns[language.tag]

    /** The transcription of [leadIn] in [language], or null for languages without a reading system. */
    fun leadInReading(language: StudyLanguage): String? = leadInReadings[language.tag]

    /** The partner's lead-in sentence translated into the learner's own language. */
    val leadInMeaning: String? get() = leadIns[meaningTag]

    /** Whether the sentence has a text in [language]; the built-in ones have one in every study language, a custom one in a single language. */
    fun supports(language: StudyLanguage): Boolean = texts.containsKey(language.tag)

    /** Whether the sentence is studied in [language]: it has a text there and, for a built-in one, its level is in the language's track. */
    fun inTrackOf(language: StudyLanguage): Boolean = supports(language) && (isCustom || language.allows(level(language)))

    /** The difficulty of the sentence in [language]: its own level when it has one, else [level]. */
    fun level(language: StudyLanguage): Level = levelOverrides[language.tag] ?: level

    /** The wrong options written for this sentence in [language] (empty for a custom sentence: the options then come from other sentences). */
    fun distractors(language: StudyLanguage): List<String> = distractors[language.tag].orEmpty()

    /** The readings of [distractors], one per distractor; empty when the language has no reading system. */
    fun distractorReadings(language: StudyLanguage): List<String> = distractorReadings[language.tag].orEmpty()

    /** The transcription under the sentence, or null for languages without a reading system. */
    fun reading(language: StudyLanguage): String? = readings[language.tag]

    /** The sentence translated into the learner's own language. */
    val meaning: String get() = texts.getValue(meaningTag)

    /**
     * The formula of the sentence of [language] (for example `Could you + V + O + because + S + have to + V?`): its fixed
     * words and the slots between them. Each study language has its own, because each has its own word order. Empty
     * for a custom sentence that has none.
     */
    fun grammar(language: StudyLanguage): String = grammars[language.tag].orEmpty()

    /** When to use the sentence, in the learner's own language; empty when a custom sentence has none. */
    val note: String get() = notes[meaningTag].orEmpty()
}
