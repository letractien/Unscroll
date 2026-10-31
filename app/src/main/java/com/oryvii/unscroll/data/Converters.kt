package com.oryvii.unscroll.data

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import com.google.gson.reflect.TypeToken

class Converters {
    // Gson bypasses Kotlin constructors, so fields missing from older JSON would get
    // JVM defaults (false/0) instead of the declared ones. Seed instances through the
    // constructor so missing fields keep their Kotlin default values.
    private val gson: Gson = GsonBuilder()
        .registerTypeAdapter(
            TimePeriodLimit::class.java,
            InstanceCreator { TimePeriodLimit(period = TimePeriod.MORNING) }
        )
        .create()

    @TypeConverter
    fun fromSessionList(value: List<Session>): String {
        return gson.toJson(value)
    }

    @TypeConverter
    fun toSessionList(value: String): List<Session> {
        val listType = object : TypeToken<List<Session>>() {}.type
        return gson.fromJson(value, listType) ?: emptyList()
    }

    @TypeConverter
    fun fromIntList(value: List<Int>): String {
        return gson.toJson(value)
    }

    @TypeConverter
    fun toIntList(value: String): List<Int> {
        val listType = object : TypeToken<List<Int>>() {}.type
        return gson.fromJson(value, listType) ?: emptyList()
    }

    @TypeConverter
    fun fromTimePeriodLimitList(value: List<TimePeriodLimit>): String {
        return gson.toJson(value)
    }

    @TypeConverter
    fun toTimePeriodLimitList(value: String): List<TimePeriodLimit> {
        val listType = object : TypeToken<List<TimePeriodLimit>>() {}.type
        return gson.fromJson(value, listType) ?: emptyList()
    }
}
