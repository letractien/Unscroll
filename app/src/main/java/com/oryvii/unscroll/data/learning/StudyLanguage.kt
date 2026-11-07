package com.oryvii.unscroll.data.learning

import java.util.Locale

/**
 * A language the learner can study, read from `learning/manifest.json`. No code names a particular
 * language: [tag] (a canonical BCP 47 tag) is the key used in the content files, the database and
 * the settings, so a language is added or removed by editing data only.
 *
 * @property name the language's own name for itself, shown on the language chips.
 * @property speechLocale the locale handed to text-to-speech (it may be less specific than [tag]).
 * @property readingSystem the transcription shown under the sentence (for example a romanisation),
 *   or null when the writing system needs none. Every phrase must then carry a reading.
 */
data class StudyLanguage(
    val tag: String,
    val name: String,
    val speechLocale: Locale,
    val readingSystem: String? = null
) {
    val hasReading: Boolean get() = readingSystem != null
}
