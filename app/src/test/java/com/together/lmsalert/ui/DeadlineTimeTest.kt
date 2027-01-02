package com.together.lmsalert.ui

import com.together.lmsalert.lms.model.LmsAssignment
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DeadlineTimeTest {
    private val now = ZonedDateTime.parse("2027-01-02T23:59:00+09:00[Asia/Seoul]")
    private val task = LmsAssignment(1, 1, "과목", "과제", now.plusSeconds(30).toInstant())

    @Test
    fun sameInstantUsesDeviceCalendarDay() {
        val due = now.plusMinutes(2).toInstant()
        assertEquals(DeadlineTime("D-1", "2027-01-03 00:01 마감"), deadlineTime(due, now))
        val utc = now.withZoneSameInstant(ZoneId.of("UTC"))
        assertEquals(DeadlineTime("2분 남음", "오늘 15:01 마감"), deadlineTime(due, utc))
        assertEquals(DeadlineTime("1분 남음", "오늘 00:01 마감"), deadlineTime(due, now.plusMinutes(1)))
        assertEquals(500L, nextTickMillis(now.plusSeconds(59).plusNanos(500000000), emptyList()))
    }

    @Test
    fun secondPrecisionDeadlineExpiresOnTime() {
        assertEquals(30000L, nextTickMillis(now, listOf(task)))
        assertEquals(DeadlineTime("1분 미만 남음", "오늘 23:59:30 마감"), deadlineTime(task.dueAt, now))
        assertEquals("기한 경과", deadlineTime(task.dueAt, now.plusSeconds(30)).badge)
        assertEquals("기한 경과", deadlineTime(task.dueAt, now.plusSeconds(31)).badge)
    }

    @Test
    fun noCountdownWithoutDeadline() {
        assertEquals(DeadlineTime("마감 미정", null), deadlineTime(null, now))
    }

    @Test
    fun countdownRoundsUpAndOmitsZeroMinutes() {
        val noon = now.withHour(12).withMinute(0)
        assertEquals("3시간 남음", deadlineTime(noon.plusHours(3).toInstant(), noon).badge)
        assertEquals("1시간 1분 남음", deadlineTime(noon.plusSeconds(3601).toInstant(), noon).badge)
        assertEquals("D-3", deadlineTime(noon.plusDays(3).toInstant(), noon).badge)
    }

    @Test
    fun additionalSubmissionWindowsWakeBeforeNextMinute() {
        val late = task.copy(dueAt = now.minusHours(2).toInstant(),
            opensAt = now.plusSeconds(5).toInstant(), closesAt = now.plusSeconds(18).toInstant())
        assertEquals(5000L, nextTickMillis(now, listOf(late)))
        assertEquals(13000L, nextTickMillis(now.plusSeconds(5), listOf(late)))
    }
}
