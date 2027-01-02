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
    val frequency: String = "매주",
    val until: String? = null,
    val kind: String = "개인",
    val place: String = "",
) {
    private val first get() = LocalDate.parse(startDate)
    private fun occurrence(index: Long): LocalDate = when (frequency) {
        "매일" -> first.plusDays(index)
        "매월" -> first.plusMonths(index)
        else -> first.plusWeeks(index)
    }

    // Always anchor to the original date so January 31 rolls back to March 31.
    private fun latest(date: LocalDate): Long {
        val days = date.toEpochDay() - first.toEpochDay()
        if (days < 0) return -1
        if (!repeat) return 0
        return when (frequency) {
            "매일" -> days
            "매월" -> {
                val n = java.time.temporal.ChronoUnit.MONTHS.between(first.withDayOfMonth(1), date.withDayOfMonth(1))
                if (occurrence(n) > date) n - 1 else n
            }
            else -> days / 7
        }
    }

    fun includesDate(date: LocalDate): Boolean = runCatching {
        val limit = until?.takeIf { repeat }?.let { LocalDate.parse(it) } ?: date
        val index = latest(minOf(date, limit))
        index >= 0 && date.toEpochDay() - occurrence(index).toEpochDay() <=
            LocalDate.parse(endDate).toEpochDay() - first.toEpochDay()
    }.getOrDefault(false)

    fun nextTrigger(now: java.time.Instant, minutes: Long, zone: java.time.ZoneId): java.time.Instant? {
        val threshold = now.plusSeconds(minutes * 60).atZone(zone).toLocalDate()
        var index = latest(threshold).coerceAtLeast(0)
        while (repeat || index == 0L) {
            val day = occurrence(index++)
            if (repeat && until != null && day > LocalDate.parse(until)) break
            val trigger = day.atTime(java.time.LocalTime.parse(time)).atZone(zone).toInstant().minusSeconds(minutes * 60)
            if (trigger > now) return trigger
        }
        return null
    }
}
