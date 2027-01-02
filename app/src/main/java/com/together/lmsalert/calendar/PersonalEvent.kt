package com.together.lmsalert.calendar

import kotlinx.serialization.Serializable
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
