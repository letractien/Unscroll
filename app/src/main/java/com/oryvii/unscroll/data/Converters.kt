package com.oryvii.unscroll.data

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import com.google.gson.reflect.TypeToken

class Converters {
    @TypeConverter
    fun fromSessionList(value: List<Session>): String {
        return gson.toJson(value)
    }

    // A row that cannot be decoded must not make the whole table unreadable: one bad row would otherwise stop
    // every limit from being enforced. Garbage reads as an empty list and null elements are dropped.
    @TypeConverter
    fun toSessionList(value: String): List<Session> {
        // A session with equal ends (or out of range) would read as "all day" and block the app round the clock.
        return decode<Session?>(value, SESSION_LIST_TYPE).filterNotNull().filter { it.isValid() }
    }

    @TypeConverter
    fun fromIntList(value: List<Int>): String {
        return gson.toJson(value)
    }

    @TypeConverter
    fun toIntList(value: String): List<Int> {
        return decode<Int?>(value, INT_LIST_TYPE).filterNotNull()
    }

    @TypeConverter
    fun fromTimePeriodLimitList(value: List<TimePeriodLimit>): String {
        return gson.toJson(value)
    }

    @TypeConverter
    fun toTimePeriodLimitList(value: String): List<TimePeriodLimit> {
        // An unknown period name (written by another version) decodes to a null period.
        @Suppress("USELESS_CAST")
        return decode<TimePeriodLimit?>(value, TIME_PERIOD_LIMIT_LIST_TYPE).filterNotNull()
            .filter { (it.period as TimePeriod?) != null }
            .distinctBy { it.period } // a duplicated period would make the whole row fail validation on every save
    }

    private fun <T> decode(value: String, listType: java.lang.reflect.Type): List<T> =
        try {
            gson.fromJson<List<T>?>(value, listType) ?: emptyList()
        } catch (error: com.google.gson.JsonParseException) {
            warn(error)
            emptyList()
        } catch (error: IllegalStateException) {
            warn(error)
            emptyList()
        }

    // An unknown mode name (a row from another version) must not make every query on the table throw.
    @TypeConverter
    fun fromDistributionMode(value: LimitDistributionMode): String = value.name

    @TypeConverter
    fun toDistributionMode(value: String): LimitDistributionMode =
        LimitDistributionMode.entries.firstOrNull { it.name == value } ?: LimitDistributionMode.SESSIONS

    // Plain JVM unit tests have no Android logger; the diagnostics must not be able to fail the decoding.
    private fun warn(error: Exception) {
        try {
            android.util.Log.w(TAG, "Unreadable stored list, using an empty one", error)
        } catch (_: Throwable) {
            // The Android logger may be unavailable in JVM tests.
        }
    }

    private companion object {
        const val TAG = "Converters"

        // Gson bypasses Kotlin constructors, so fields missing from older JSON would get
        // JVM defaults (false/0) instead of the declared ones. Seed instances through the
        // constructor so missing fields keep their Kotlin default values.
        val gson: Gson = GsonBuilder()
            .registerTypeAdapter(
                TimePeriodLimit::class.java,
                InstanceCreator { TimePeriodLimit(period = TimePeriod.MORNING) }
            )
            .create()

        val SESSION_LIST_TYPE: java.lang.reflect.Type = object : TypeToken<List<Session?>>() {}.type
        val INT_LIST_TYPE: java.lang.reflect.Type = object : TypeToken<List<Int?>>() {}.type
        val TIME_PERIOD_LIMIT_LIST_TYPE: java.lang.reflect.Type = object : TypeToken<List<TimePeriodLimit?>>() {}.type
    }
}
