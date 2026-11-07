package com.oryvii.unscroll.data.learning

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

    fun language(tag: String): StudyLanguage? = languages.firstOrNull { it.tag == tag }
}
