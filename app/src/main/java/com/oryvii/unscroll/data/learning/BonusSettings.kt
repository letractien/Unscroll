package com.oryvii.unscroll.data.learning

import android.content.Context
import androidx.core.content.edit

/**
 * Settings of "Bonus time from learning". [capMinutes] is the most bonus a day, in steps of [CAP_STEP];
 * [bonusSeconds] is the maximum bonus seconds earned per correct answer (counting down to 10% over 40 s).
 * The feature starts switched off, so no answer earns time until the learner chooses it.
 */
data class BonusSettings(
    val enabled: Boolean = false,
    val capMinutes: Int = DEFAULT_CAP,
    val bonusSeconds: Int = DEFAULT_BONUS_SECONDS
) {
    init {
        require(capMinutes in MIN_CAP..MAX_CAP && capMinutes % CAP_STEP == 0) { "Cap must be $MIN_CAP..$MAX_CAP in steps of $CAP_STEP" }
        require(bonusSeconds in BONUS_SECONDS_CHOICES) { "Bonus seconds must be one of $BONUS_SECONDS_CHOICES" }
    }

    companion object {
        const val MIN_CAP = 10
        const val MAX_CAP = 30
        const val CAP_STEP = 5
        const val DEFAULT_CAP = 30
        const val DEFAULT_BONUS_SECONDS = 4

        /** Maximum bonus seconds per right answer on offer, 2 s through 20 s (equivalent to 10:1 through 1:1). */
        val BONUS_SECONDS_CHOICES = listOf(2, 4, 6, 8, 10, 12, 14, 16, 18, 20)

        /** Brings stored values to a valid setting: the cap is snapped to its step and range, the bonus seconds to a known choice. */
        fun normalised(enabled: Boolean, capMinutes: Int, bonusSeconds: Int) = BonusSettings(
            enabled = enabled,
            capMinutes = ((capMinutes + CAP_STEP / 2) / CAP_STEP * CAP_STEP).coerceIn(MIN_CAP, MAX_CAP),
            bonusSeconds = if (bonusSeconds in BONUS_SECONDS_CHOICES) bonusSeconds else DEFAULT_BONUS_SECONDS
        )

        /** Migrates a legacy ratio (1..10) to the nearest seconds choice. */
        internal fun secondsFromLegacyRatio(ratio: Int): Int {
            if (ratio <= 0) return DEFAULT_BONUS_SECONDS
            val approx = ExerciseEngine.QUESTION_STUDY_SECONDS / ratio
            return BONUS_SECONDS_CHOICES.minBy { kotlin.math.abs(it - approx) }
        }
    }
}

/** Stored next to the other learning settings, in the same preferences file. */
class BonusSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("learning", Context.MODE_PRIVATE)

    fun read(): BonusSettings {
        val seconds = if (prefs.contains(KEY_BONUS_SECONDS)) {
            prefs.getInt(KEY_BONUS_SECONDS, BonusSettings.DEFAULT_BONUS_SECONDS)
        } else if (prefs.contains(KEY_LEGACY_RATIO)) {
            BonusSettings.secondsFromLegacyRatio(prefs.getInt(KEY_LEGACY_RATIO, 5))
        } else {
            BonusSettings.DEFAULT_BONUS_SECONDS
        }
        return BonusSettings.normalised(
            prefs.getBoolean(KEY_ENABLED, false),
            prefs.getInt(KEY_CAP, BonusSettings.DEFAULT_CAP),
            seconds
        )
    }

    fun write(settings: BonusSettings) = prefs.edit {
        putBoolean(KEY_ENABLED, settings.enabled)
        putInt(KEY_CAP, settings.capMinutes)
        putInt(KEY_BONUS_SECONDS, settings.bonusSeconds)
    }

    private companion object {
        const val KEY_ENABLED = "bonus_enabled"
        const val KEY_CAP = "bonus_cap_minutes"
        const val KEY_BONUS_SECONDS = "bonus_seconds_per_answer"
        const val KEY_LEGACY_RATIO = "bonus_ratio"
    }
}
