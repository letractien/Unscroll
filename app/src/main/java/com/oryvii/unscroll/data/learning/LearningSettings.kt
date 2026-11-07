package com.oryvii.unscroll.data.learning

import android.content.Context
import androidx.core.content.edit

/**
 * The learner's choices. [languages] holds BCP 47 tags of study languages and is never empty; with
 * more than one, the block screen alternates between them and shows the others as reference lines.
 */
data class LearningSettings(
    val enabled: Boolean,
    val languages: Set<String>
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
        /** A learner who has not chosen yet: the first language of the registry, feature on. */
        fun default(available: List<StudyLanguage>) = LearningSettings(true, setOf(available.first().tag))

        /**
         * Reads stored tags defensively: tags that are no longer in the registry are dropped, and when
         * nothing valid remains the first registry language is used.
         */
        fun fromStored(enabled: Boolean, stored: Collection<String>?, available: List<StudyLanguage>): LearningSettings {
            val valid = available.map { it.tag }.filterTo(LinkedHashSet()) { it in stored.orEmpty() }
            return LearningSettings(enabled, valid.ifEmpty { setOf(available.first().tag) })
        }
    }
}

class LearningSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun read(available: List<StudyLanguage>): LearningSettings =
        LearningSettings.fromStored(prefs.getBoolean(KEY_ENABLED, true), prefs.getStringSet(KEY_LANGUAGES, null), available)

    fun write(settings: LearningSettings) = prefs.edit {
        putBoolean(KEY_ENABLED, settings.enabled)
        putStringSet(KEY_LANGUAGES, HashSet(settings.languages))
    }

    private companion object {
        const val FILE = "learning"
        const val KEY_ENABLED = "enabled"
        const val KEY_LANGUAGES = "languages"
    }
}
