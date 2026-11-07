package com.oryvii.unscroll.data.learning

/** The CEFR scale is a closed, published standard, so it is the one vocabulary the code may name. */
enum class Level { A1, A2, B1, B2, C1 }

/**
 * A group of categories sharing one selection weight. [weight] is the desired percentage of *new*
 * sentences drawn from the pool, not a share of study time.
 */
data class ContentPool(val id: String, val weight: Int)

/** A category from the manifest. Titles are keyed by UI language code (for example "en"). */
data class Category(
    val id: String,
    val idPrefix: String,
    val poolId: String,
    private val titles: Map<String, String>
) {
    /** The title in [uiLanguage] (a language code), or the English one when it has no translation. */
    fun title(uiLanguage: String): String = titles[uiLanguage] ?: titles.getValue(FALLBACK_UI_LANGUAGE)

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
data class Phrase(
    val id: String,
    val category: Category,
    val level: Level,
    val frequency: Int,
    val poolId: String,
    private val texts: Map<String, String>,
    private val readings: Map<String, String>,
    private val notes: Map<String, String>,
    val meaningTag: String
) {
    fun text(language: StudyLanguage): String = texts.getValue(language.tag)

    /** The transcription under the sentence, or null for languages without a reading system. */
    fun reading(language: StudyLanguage): String? = readings[language.tag]

    /** The sentence translated into the learner's own language. */
    val meaning: String get() = texts.getValue(meaningTag)

    /** When to use the sentence, in the learner's own language. */
    val note: String get() = notes.getValue(meaningTag)
}
