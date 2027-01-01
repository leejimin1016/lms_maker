package com.together.lmsalert.calendar

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Serializable
data class PersonalEvent(
    val id: String = System.currentTimeMillis().toString(),
    val title: String,
    val startDate: String,
    val endDate: String = startDate,
    val time: String = "09:00",
    val reminder: String = "10분 전",
    val repeat: Boolean = false,
) {
    fun includesDate(date: LocalDate): Boolean {
        val start = runCatching { LocalDate.parse(startDate) }.getOrNull() ?: return false
        val end = runCatching { LocalDate.parse(endDate) }.getOrNull() ?: start
        return !date.isBefore(start) && !date.isAfter(end)
    }
}

/**
 * 캘린더 개인 일정을 SharedPreferences(JSON)에 영속 저장하는 저장소.
 */
class PersonalEventStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun loadAll(): List<PersonalEvent> {
        val raw = prefs.getString(KEY_EVENTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<PersonalEvent>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveAll(events: List<PersonalEvent>) {
        prefs.edit().putString(KEY_EVENTS, json.encodeToString(events)).apply()
    }

    fun add(event: PersonalEvent): List<PersonalEvent> {
        val updated = loadAll() + event
        saveAll(updated)
        return updated
    }

    companion object {
        private const val PREFS_NAME = "lms_personal_events"
        private const val KEY_EVENTS = "events_json"
    }
}
