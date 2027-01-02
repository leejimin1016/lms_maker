package com.together.lmsalert.calendar

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
        val updated = loadAll().filterNot { it.id == event.id } + event
        saveAll(updated)
        return updated
    }

    fun remove(id: String) = loadAll().filterNot { it.id == id }.also(::saveAll)

    companion object {
        private const val PREFS_NAME = "lms_personal_events"
        private const val KEY_EVENTS = "events_json"
    }
}
