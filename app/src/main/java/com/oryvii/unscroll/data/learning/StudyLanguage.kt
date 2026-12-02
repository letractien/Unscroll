package com.oryvii.unscroll.data.learning

import androidx.compose.runtime.Immutable
import java.util.Locale

/**
 * A language the learner can study, read from `learning/manifest.json`. No code names a particular
 * language: [tag] (a canonical BCP 47 tag) is the key used in the content files, the database and
 * the settings, so a language is added or removed by editing data only.
 *
 * @property name the language's own name for itself, shown on the language chips.
 * @property speechLocale the locale handed to text-to-speech (it may be less specific than [tag]).
 * @property levels the track of this language: the CEFR levels whose sentences it studies, simplest first. Each
 *   language has its own (for example one starts with the simplest sentences, another studies longer, complex
 *   ones). Empty means every level.
 * @property simplestFirst whether new sentences come shortest first, so the track climbs from the simplest
 *   structures to the most complex ones (for a learner who is just beginning in that language).
 * @property startWith category ids (scenes) this language starts with, in this order: each is learned in full, in the order
 *   its sentences are written, before the next one opens and before any other scene gives a new sentence. For a beginner's
 *   first lessons (for example the simplest sentence pattern, then the numbers, then the measure words). Empty = no lessons.
 * @property readingSystem the transcription shown under the sentence (for example a romanisation),
 *   or null when the writing system needs none. Every phrase must then carry a reading.
 */
@Immutable
data class StudyLanguage(
    val tag: String,
    val name: String,
    val speechLocale: Locale,
    val readingSystem: String? = null,
    val levels: List<Level> = emptyList(),
    /** Teach from the simplest sentence to the most complex: new sentences come from the shortest ones first. */
    val simplestFirst: Boolean = false,
    val startWith: List<String> = emptyList()
) {
    val hasReading: Boolean get() = readingSystem != null

    /** Whether a sentence of [level] belongs to this language's track. */
    fun allows(level: Level): Boolean = levels.isEmpty() || level in levels
}
