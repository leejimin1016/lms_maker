package com.together.lmsalert.calendar

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import com.together.lmsalert.lms.model.*
import java.time.ZoneId

class GoogleExport(private val context: Context) {
    private val prefs = context.getSharedPreferences("google_export", Context.MODE_PRIVATE)
    private val personal = PersonalEventStore(context)
    private val resolver = context.contentResolver
    val selected get() = prefs.getLong("calendar", -1)
    val types get() = prefs.getStringSet("types", setOf("과제", "시험")).orEmpty()
    val allowed get() = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun calendars(): Map<Long, String> = buildMap {
        if (!allowed) return@buildMap
        resolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME),
            "account_type=? AND calendar_access_level>=? AND sync_events=1",
            arrayOf("com.google", Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null)?.use {
            while (it.moveToNext()) put(it.getLong(0), "${it.getString(1)} · ${it.getString(2)}")
        }
    }

    @Synchronized fun configure(calendar: Long, categories: Set<String>, scope: String, result: LmsFetchResult?) {
        check(allowed)
        if (calendar >= 0) require(calendar in calendars() && categories.isNotEmpty())
        if (selected >= 0 && (selected != calendar || prefs.getString("owner", null) != scope)) removeAll()
        prefs.edit().putLong("calendar", calendar).putStringSet("types", categories)
            .putString("owner", scope).commit()
        if (calendar >= 0 && result != null) sync(scope, result)
    }

    @Synchronized fun disconnect() {
        if (selected < 0) return
        if (allowed) removeAll()
        prefs.edit().remove("calendar").remove("owner").apply()
    }

    // Both the provider row ID and the app marker must match. Never match by title or date.
    private fun owned(key: String): android.net.Uri? {
        val id = prefs.getLong(key, -1)
        if (id < 0) return null
        val uri = ContentUris.withAppendedId(Events.CONTENT_URI, id)
        val valid = resolver.query(uri, arrayOf(Events.CALENDAR_ID, Events.CUSTOM_APP_PACKAGE, Events.CUSTOM_APP_URI),
            null, null, null)?.use {
            it.moveToFirst() && it.getLong(0) == selected && it.getString(1) == context.packageName &&
                it.getString(2) == "lmsalert://$key"
        } == true
        return if (valid) uri else null
    }

    private fun keys() = prefs.all.keys.filter { it.startsWith("row/") }
    private fun remove(key: String) {
        owned(key)?.let { resolver.delete(it, null, null) }
        prefs.edit().remove(key).commit()
    }
    private fun removeAll() = keys().forEach(::remove)

    private fun write(key: String, values: ContentValues) {
        values.put(Events.CALENDAR_ID, selected)
        values.put(Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        values.put(Events.CUSTOM_APP_PACKAGE, context.packageName)
        values.put(Events.CUSTOM_APP_URI, "lmsalert://$key")
        val uri = owned(key)
        if (uri == null) {
            val inserted = checkNotNull(resolver.insert(Events.CONTENT_URI, values))
            prefs.edit().putLong(key, ContentUris.parseId(inserted)).commit()
        } else resolver.update(uri, values, null, null)
    }

    @Synchronized fun syncManual() {
        if (selected < 0 || !allowed) return
        val wanted = mutableSetOf<String>()
        if ("시험" in types) for (item in personal.loadAll().filter { it.kind != "개인" }) {
            val start = java.time.LocalDate.parse(item.startDate).atTime(java.time.LocalTime.parse(item.time))
                .atZone(ZoneId.systemDefault())
            val key = "row/manual/${item.id}"
            wanted += key
            write(key, ContentValues().apply {
                put(Events.TITLE, "[${item.kind}] ${item.title}")
                put(Events.EVENT_LOCATION, item.place)
                put(Events.DTSTART, start.toInstant().toEpochMilli())
                if (item.repeat) {
                    val freq = when (item.frequency) { "매일" -> "DAILY"; "매월" -> "MONTHLY"; else -> "WEEKLY" }
                    val until = item.until?.let {
                        java.time.LocalDate.parse(it).atTime(23, 59, 59).atZone(start.zone)
                            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(java.time.ZoneOffset.UTC))
                    }
                    put(Events.RRULE, "FREQ=$freq" + (until?.let { ";UNTIL=$it" } ?: ""))
                    put(Events.DURATION, "PT1H")
                    putNull(Events.DTEND)
                } else {
                    putNull(Events.RRULE)
                    putNull(Events.DURATION)
                    put(Events.DTEND, start.plusHours(1).toInstant().toEpochMilli())
                }
            })
        }
        keys().filter { it.startsWith("row/manual/") && it !in wanted }.forEach(::remove)
    }

    @Synchronized fun sync(scope: String, data: LmsFetchResult) {
        if (selected < 0 || !allowed || prefs.getString("owner", null) != scope) return
        val wanted = mutableSetOf<String>()
        syncManual()
        for (item in data.calendarRows()) {
            val exam = item.examType ?: examKind(item.title)
            val category = if (exam == null) "과제" else "시험"
            val key = "row/${item.courseId}/${item.id}"
            if (category !in types || item.dueAt == null) {
                if (prefs.contains(key)) remove(key)
                continue
            }
            wanted.add(key)
            val start = item.dueAt.toEpochMilli()
            val values = ContentValues().apply {
                put(Events.CALENDAR_ID, selected)
                put(Events.TITLE, "[${exam ?: category}] ${item.courseName} · ${item.title}")
                put(Events.EVENT_LOCATION, item.location.orEmpty())
                put(Events.DTSTART, start)
                put(Events.DTEND, start + if (exam == null) 600000L else 3600000L)
            }
            write(key, values)
        }
        for (key in keys() - wanted) {
            if (key.startsWith("row/manual/")) continue
            val course = key.split('/')[1].toLong()
            val extra = key.substringAfterLast('/').toLong() < 0 && data.provider == LmsProvider.CANVAS
            val complete = if (extra) data.meetings != null && data.unavailable.none { it.endsWith("시간표·시험") }
                else !data.calendarFailed && (data.completeCalendar || course in data.completeCourseIds)
            if (complete && course !in data.failedCourseIds) remove(key)
        }
    }
}
