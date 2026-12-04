package com.oryvii.unscroll.data.learning

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit

/** The choices of one study language. */
@Immutable
data class LanguageSettings(
    /** How many new words and sentences can be introduced per day in this language. */
    val dailyNew: Int = LearningSettings.DEFAULT_DAILY_NEW,
    val source: LearningSource = LearningSource.SAMPLES
)

/**
 * The learner's choices. [languages] holds BCP 47 tags of study languages and is never empty; with
 * more than one, the block screen alternates between them. [enabled] and [languages] are about the whole
 * feature; how a language is studied is its own entry of [perLanguage].
 */
@Immutable
data class LearningSettings(
    val enabled: Boolean,
    val languages: Set<String>,
    val perLanguage: Map<String, LanguageSettings> = emptyMap(),
    /** Shows the reading (pinyin) of a sentence in a language that has one; off (the default) = characters first, pinyin only on a tap. */
    val showReading: Boolean = DEFAULT_SHOW_READING
) {
    init {
        require(languages.isNotEmpty()) { "At least one study language is required" }
    }

    /** The choices of the language [tag]; the defaults when it has none yet. */
    fun of(tag: String): LanguageSettings = perLanguage[tag] ?: LanguageSettings()

    /** Changes the choices of the language [tag] only. */
    fun withSettings(tag: String, change: (LanguageSettings) -> LanguageSettings): LearningSettings =
        copy(perLanguage = perLanguage + (tag to change(of(tag))))

    /** Turns a language on or off; the last remaining language cannot be turned off. */
    fun withLanguage(tag: String, selected: Boolean): LearningSettings {
        val updated = if (selected) languages + tag else languages - tag
        return if (updated.isEmpty()) this else copy(languages = updated)
    }

    companion object {
        /** The amounts offered per language per day. */
        val DAILY_CHOICES = listOf(3, 5, 8, 10, 15, 20, 25, 30)
        const val DEFAULT_DAILY_NEW = 5

        /** Characters first: the reading appears only when the learner turns it on or taps it. */
        const val DEFAULT_SHOW_READING = false

        /** A learner who has not chosen yet: the first language of the registry, feature on. */
        fun default(available: List<StudyLanguage>) = LearningSettings(true, setOf(available.first().tag))

        /**
         * Reads stored values defensively: tags that are no longer in the registry are dropped, and when
         * nothing valid remains the first registry language is used. [dailyNew] and [source] give the stored
         * value of one language.
         */
        fun fromStored(
            enabled: Boolean,
            stored: Collection<String>?,
            available: List<StudyLanguage>,
            dailyNew: (tag: String) -> Int = { DEFAULT_DAILY_NEW },
            source: (tag: String) -> String? = { null },
            showReading: Boolean = DEFAULT_SHOW_READING
        ): LearningSettings {
            val valid = available.map { it.tag }.filterTo(LinkedHashSet()) { it in stored.orEmpty() }
            val perLanguage = available.associate { language ->
                val amount = dailyNew(language.tag)
                val chosen = source(language.tag)
                language.tag to LanguageSettings(
                    amount.takeIf { it in DAILY_CHOICES } ?: DEFAULT_DAILY_NEW,
                    LearningSource.entries.firstOrNull { it.name == chosen } ?: LearningSource.SAMPLES
                )
            }
            return LearningSettings(enabled, valid.ifEmpty { setOf(available.first().tag) }, perLanguage, showReading)
        }
    }
}

internal enum class ExerciseHintPhase { RECALL, CHOOSING, RESULT }

class LearningSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    fun showReading(): Boolean = prefs.getBoolean(KEY_SHOW_READING, LearningSettings.DEFAULT_SHOW_READING)

    internal fun showExerciseReading(tag: String, phase: ExerciseHintPhase, default: Boolean): Boolean =
        prefs.getBoolean(hintKey(KEY_SHOW_READING, tag, phase), default)

    internal fun showExerciseMeaning(tag: String, phase: ExerciseHintPhase, default: Boolean): Boolean =
        prefs.getBoolean(hintKey(KEY_SHOW_MEANING, tag, phase), default)

    internal fun setExerciseReading(tag: String, phase: ExerciseHintPhase, shown: Boolean) = prefs.edit {
        putBoolean(hintKey(KEY_SHOW_READING, tag, phase), shown)
    }

    internal fun setExerciseMeaning(tag: String, phase: ExerciseHintPhase, shown: Boolean) = prefs.edit {
        putBoolean(hintKey(KEY_SHOW_MEANING, tag, phase), shown)
    }

    internal fun questionMeaningDefault(tag: String): Boolean = prefs.getBoolean(keyOf(KEY_SHOW_MEANING, tag), true)

    fun read(available: List<StudyLanguage>): LearningSettings =
        LearningSettings.fromStored(
            isEnabled(),
            prefs.getStringSet(KEY_LANGUAGES, null),
            available,
            // A language without its own value yet keeps the one older builds stored for all languages.
            dailyNew = { tag ->
                prefs.getInt(keyOf(KEY_DAILY_NEW, tag), prefs.getInt(KEY_DAILY_NEW, LearningSettings.DEFAULT_DAILY_NEW))
            },
            source = { tag -> prefs.getString(keyOf(KEY_SOURCE, tag), null) ?: prefs.getString(KEY_SOURCE, null) },
            showReading = showReading()
        )

    fun write(settings: LearningSettings) = prefs.edit {
        putBoolean(KEY_ENABLED, settings.enabled)
        putStringSet(KEY_LANGUAGES, HashSet(settings.languages))
        settings.perLanguage.forEach { (tag, own) ->
            putInt(keyOf(KEY_DAILY_NEW, tag), own.dailyNew)
            putString(keyOf(KEY_SOURCE, tag), own.source.name)
        }
        putBoolean(KEY_SHOW_READING, settings.showReading)
    }

    private fun keyOf(key: String, tag: String) = "${key}_$tag"

    private fun hintKey(key: String, tag: String, phase: ExerciseHintPhase) =
        keyOf("${key}_${phase.name.lowercase()}", tag)

    private companion object {
        const val FILE = "learning"
        const val KEY_ENABLED = "enabled"
        const val KEY_LANGUAGES = "languages"
        const val KEY_DAILY_NEW = "dailyNew"
        const val KEY_SOURCE = "source"
        const val KEY_SHOW_READING = "showReading"
        const val KEY_SHOW_MEANING = "showMeaning"
    }
}
