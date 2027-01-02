package com.together.lmsalert.ui

import com.together.lmsalert.lms.model.LmsAssignment
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val minuteFormat = DateTimeFormatter.ofPattern("HH:mm")
private val secondFormat = DateTimeFormatter.ofPattern("HH:mm:ss")

internal data class DeadlineTime(val badge: String, val caption: String?)

internal fun deadlineTime(due: Instant?, now: ZonedDateTime): DeadlineTime {
    if (due == null) return DeadlineTime("마감 미정", null)
    val local = due.atZone(now.zone)
    val days = ChronoUnit.DAYS.between(now.toLocalDate(), local.toLocalDate())
    val time = local.format(if (local.second == 0) minuteFormat else secondFormat)
    val caption = if (days == 0L) "오늘 $time 마감" else "${local.toLocalDate()} $time 마감"
    val left = Duration.between(now.toInstant(), due)
    val badge = when {
        left.isNegative || left.isZero -> "기한 경과"
        days > 0 -> "D-$days"
        left < Duration.ofMinutes(1) -> "1분 미만 남음"
        else -> {
            val minutes = left.minusNanos(1).toMinutes() + 1
            when {
                minutes < 60 -> "${minutes}분 남음"
                minutes % 60 == 0L -> "${minutes / 60}시간 남음"
                else -> "${minutes / 60}시간 ${minutes % 60}분 남음"
            }
        }
    }
    return DeadlineTime(badge, caption)
}

// Wake on the next minute or an earlier deadline / submission window boundary.
internal fun nextTickMillis(now: ZonedDateTime, tasks: List<LmsAssignment>): Long {
    val instant = now.toInstant()
    var next = now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1).toInstant()
    fun consider(at: Instant?) {
        if (at != null && at > instant && at < next) next = at
    }
    for (task in tasks) {
        consider(task.opensAt)
        consider(task.closesAt)
        val due = task.dueAt ?: continue
        consider(due)
        if (due > instant && due.atZone(now.zone).toLocalDate() == now.toLocalDate()) {
            val left = Duration.between(instant, due)
            val minutes = left.toMinutes()
            if (minutes > 0) {
                val change = due.minus(minutes, ChronoUnit.MINUTES)
                consider(if (minutes == 1L) change.plusMillis(1) else change)
            }
        }
    }
    return Duration.between(instant, next).minusNanos(1).toMillis() + 1
}
