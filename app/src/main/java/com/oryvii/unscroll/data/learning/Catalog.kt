package com.oryvii.unscroll.data.learning

import java.util.concurrent.ConcurrentHashMap

/** Everything the learning feature knows, loaded from the manifest and the phrase files. */
class Catalog(
    /** BCP 47 tag of the learner's own language: meanings and notes are in it. */
    val meaningLanguage: String,
    val languages: List<StudyLanguage>,
    val pools: List<ContentPool>,
    val categories: List<Category>,
    val phrases: List<Phrase>
) {
    val poolWeights: Map<String, Int> = pools.associate { it.id to it.weight }

    private val phrasesById: Map<String, Phrase> = phrases.associateBy { it.id }

    fun phrase(id: String): Phrase? = phrasesById[id]

    /** The same catalog without the word cards; the sentence rules (and their tests) are about these. */
    fun sentencesOnly(): Catalog =
        Catalog(meaningLanguage, languages, pools, categories.filter { it.kind == CategoryKind.SENTENCE }, phrases.filter { it.isSentence })

    fun language(tag: String): StudyLanguage? = languages.firstOrNull { it.tag == tag }

    /** This catalog with the learner's own sentences (and the category that holds them) added. */
    fun withCustom(extraCategory: Category, extra: List<Phrase>): Catalog =
        if (extra.isEmpty()) this else Catalog(meaningLanguage, languages, pools, categories + extraCategory, phrases + extra)

    /**
     * The sentences a learner studies in [language] on break: the built-in ones of its track, or, when the source is
     * [LearningSource.MINE] and the learner has added sentences in that language, those. Never empty while the catalog has
     * a sentence in the language, so the break screen always has something to ask.
     */
    fun studyTrack(language: StudyLanguage, source: LearningSource): List<Phrase> =
        tracks.computeIfAbsent(language to source) { phrases.studyTrack(language, source) }

    internal fun studyLexicon(language: StudyLanguage, source: LearningSource): SentenceUnlock.Lexicon =
        lexicons.computeIfAbsent(language to source) { SentenceUnlock.lexicon(studyTrack(language, source), language) }

    private val tracks = ConcurrentHashMap<Pair<StudyLanguage, LearningSource>, List<Phrase>>()
    private val lexicons = ConcurrentHashMap<Pair<StudyLanguage, LearningSource>, SentenceUnlock.Lexicon>()
}

internal fun List<Phrase>.studyTrack(language: StudyLanguage, source: LearningSource): List<Phrase> {
    if (source == LearningSource.MINE) {
        val own = filter { it.isCustom && it.supports(language) }
        if (own.isNotEmpty()) return own
    }
    val builtIn = filter { !it.isCustom && it.inTrackOf(language) }
    return builtIn.ifEmpty { filter { it.supports(language) } }
}
