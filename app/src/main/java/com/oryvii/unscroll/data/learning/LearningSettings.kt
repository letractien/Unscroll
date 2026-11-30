package com.oryvii.unscroll.data.learning

import android.content.Context
import androidx.core.content.edit

/**
 * The learner's choices. [languages] holds BCP 47 tags of study languages and is never empty; with
 * more than one, the block screen alternates between them and shows the others as reference lines.
 */
data class LearningSettings(
    val enabled: Boolean,
    val languages: Set<String>,
    /** New sentences per day in each language; the same number of reviews is asked too. Small on purpose: little, every day. */
    val dailyNew: Int = DEFAULT_DAILY_NEW,
    val source: LearningSource = LearningSource.SAMPLES,
    /** Shows the reading (pinyin) of a sentence in a language that has one; off = characters only. */
    val showReading: Boolean = true
) {
    init {
        require(languages.isNotEmpty()) { "At least one study language is required" }
    }

    /** Turns a language on or off; the last remaining language cannot be turned off. */
    fun withLanguage(tag: String, selected: Boolean): LearningSettings {
        val updated = if (selected) languages + tag else languages - tag
        return if (updated.isEmpty()) this else copy(languages = updated)
    }

    companion object {
        /** The amounts offered per language per day; more than the last would swamp a learner who studies a little at each break. */
        val DAILY_CHOICES = listOf(3, 5, 8, 10)
        const val DEFAULT_DAILY_NEW = 5

        /** A learner who has not chosen yet: the first language of the registry, feature on. */
        fun default(available: List<StudyLanguage>) = LearningSettings(true, setOf(available.first().tag))

        /**
         * Reads stored tags defensively: tags that are no longer in the registry are dropped, and when
         * nothing valid remains the first registry language is used.
         */
        fun fromStored(
            enabled: Boolean,
            stored: Collection<String>?,
            available: List<StudyLanguage>,
            dailyNew: Int = DEFAULT_DAILY_NEW,
            source: String? = null,
            showReading: Boolean = true
        ): LearningSettings {
            val valid = available.map { it.tag }.filterTo(LinkedHashSet()) { it in stored.orEmpty() }
            return LearningSettings(
                enabled,
                valid.ifEmpty { setOf(available.first().tag) },
                dailyNew.takeIf { it in DAILY_CHOICES } ?: DEFAULT_DAILY_NEW,
                LearningSource.entries.firstOrNull { it.name == source } ?: LearningSource.SAMPLES,
                showReading
            )
        }
    }
}

class LearningSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    fun showReading(): Boolean = prefs.getBoolean(KEY_SHOW_READING, true)

    fun setShowReading(shown: Boolean) = prefs.edit {
        putBoolean(KEY_SHOW_READING, shown)
    }

    fun read(available: List<StudyLanguage>): LearningSettings =
        LearningSettings.fromStored(
            isEnabled(),
            prefs.getStringSet(KEY_LANGUAGES, null),
            available,
            prefs.getInt(KEY_DAILY_NEW, LearningSettings.DEFAULT_DAILY_NEW),
            prefs.getString(KEY_SOURCE, null),
            showReading()
        )

    fun write(settings: LearningSettings) = prefs.edit {
        putBoolean(KEY_ENABLED, settings.enabled)
        putStringSet(KEY_LANGUAGES, HashSet(settings.languages))
        putInt(KEY_DAILY_NEW, settings.dailyNew)
        putString(KEY_SOURCE, settings.source.name)
        putBoolean(KEY_SHOW_READING, settings.showReading)
    }

    private companion object {
        const val FILE = "learning"
        const val KEY_ENABLED = "enabled"
        const val KEY_LANGUAGES = "languages"
        const val KEY_DAILY_NEW = "dailyNew"
        const val KEY_SOURCE = "source"
        const val KEY_SHOW_READING = "showReading"
    }
}
