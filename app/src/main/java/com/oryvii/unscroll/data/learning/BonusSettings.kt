package com.oryvii.unscroll.data.learning

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.core.content.edit

/**
 * Settings of "Bonus time from learning". [capMinutes] caps daily credit unless [allowOverCap] is on.
 * [bonusSeconds] is the maximum bonus seconds earned per correct answer (counting down to 10% over 40 s).
 * The feature starts switched off, so no answer earns time until the learner chooses it.
 */
@Immutable
data class BonusSettings(
    val enabled: Boolean = false,
    val capMinutes: Int = DEFAULT_CAP,
    val bonusSeconds: Int = DEFAULT_BONUS_SECONDS,
    val allowOverCap: Boolean = false
) {
    val dailyCapMs: Long
        get() = capMinutes * 60_000L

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
        fun normalised(enabled: Boolean, capMinutes: Int, bonusSeconds: Int, allowOverCap: Boolean = false) = BonusSettings(
            enabled = enabled,
            capMinutes = ((capMinutes + CAP_STEP / 2) / CAP_STEP * CAP_STEP).coerceIn(MIN_CAP, MAX_CAP),
            bonusSeconds = if (bonusSeconds in BONUS_SECONDS_CHOICES) bonusSeconds else DEFAULT_BONUS_SECONDS,
            allowOverCap = allowOverCap
        )

        /** Migrates a legacy ratio (1..10) to the nearest seconds choice. */
        internal fun secondsFromLegacyRatio(ratio: Int): Int {
            if (ratio <= 0) return DEFAULT_BONUS_SECONDS
            val approx = ExerciseEngine.QUESTION_STUDY_SECONDS / ratio
            return BONUS_SECONDS_CHOICES.minBy { kotlin.math.abs(it - approx) }
        }
    }
}

/**
 * Bonus options are stored by study language alongside the other learning settings. A language without its own
 * setting keeps the corresponding legacy value when one exists.
 */
class BonusSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("learning", Context.MODE_PRIVATE)

    fun read(tag: String): BonusSettings {
        val ownSeconds = keyOf(KEY_BONUS_SECONDS, tag)
        val seconds = when {
            prefs.contains(ownSeconds) -> prefs.getInt(ownSeconds, BonusSettings.DEFAULT_BONUS_SECONDS)
            prefs.contains(KEY_BONUS_SECONDS) -> prefs.getInt(KEY_BONUS_SECONDS, BonusSettings.DEFAULT_BONUS_SECONDS)
            prefs.contains(KEY_LEGACY_RATIO) -> BonusSettings.secondsFromLegacyRatio(prefs.getInt(KEY_LEGACY_RATIO, 5))
            else -> BonusSettings.DEFAULT_BONUS_SECONDS
        }
        return BonusSettings.normalised(
            prefs.getBoolean(keyOf(KEY_ENABLED, tag), prefs.getBoolean(KEY_ENABLED, false)),
            prefs.getInt(keyOf(KEY_CAP, tag), prefs.getInt(KEY_CAP, BonusSettings.DEFAULT_CAP)),
            seconds,
            prefs.getBoolean(keyOf(KEY_ALLOW_OVER_CAP, tag), false)
        )
    }

    /** Whether any language earns bonus time: only then may the bank be spent. */
    fun anyEnabled(): Boolean {
        if (cachedPrefs === prefs) cachedAnyEnabled?.let { return it }
        val result = prefs.all.any { (key, value) ->
            (key == KEY_ENABLED || key.startsWith("${KEY_ENABLED}_")) && value == true
        }
        cachedPrefs = prefs
        cachedAnyEnabled = result
        return result
    }

    /** Saves the choices of [tag]; [allTags] are every study language, so the others keep what they had. */
    fun write(tag: String, settings: BonusSettings, allTags: Collection<String>) {
        val all = allTags.associateWith { if (it == tag) settings else read(it) }
        prefs.edit {
            all.forEach { (language, own) ->
                putBoolean(keyOf(KEY_ENABLED, language), own.enabled)
                putInt(keyOf(KEY_BONUS_SECONDS, language), own.bonusSeconds)
                putInt(keyOf(KEY_CAP, language), own.capMinutes)
                putBoolean(keyOf(KEY_ALLOW_OVER_CAP, language), own.allowOverCap)
            }
            // The shared switch of older builds would otherwise keep the bank open with every language off.
            remove(KEY_ENABLED)
        }
        cachedPrefs = prefs
        cachedAnyEnabled = all.values.any { it.enabled }
    }

    private fun keyOf(key: String, tag: String) = "${key}_$tag"

    private companion object {
        const val KEY_ENABLED = "bonus_enabled"
        const val KEY_CAP = "bonus_cap_minutes"
        const val KEY_ALLOW_OVER_CAP = "bonus_allow_over_cap"
        const val KEY_BONUS_SECONDS = "bonus_seconds_per_answer"
        const val KEY_LEGACY_RATIO = "bonus_ratio"

        @Volatile
        var cachedPrefs: SharedPreferences? = null

        @Volatile
        var cachedAnyEnabled: Boolean? = null
    }
}
