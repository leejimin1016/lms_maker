package com.together.lmsalert.ui

import com.together.lmsalert.lms.model.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZonedDateTime

class HomeFeedTest {
    private val now = ZonedDateTime.parse("2027-01-02T12:00:00+09:00")

    private fun task(id: Long, state: SubmissionState, hours: Long?) =
        LmsAssignment(id, 1L, "과목", "과제 $id", hours?.let { now.plusHours(it).toInstant() }, state)

    @Test
    fun separatesUnknownAndPreservesCalendarData() {
        val source = listOf(
            task(1, SubmissionState.SUBMITTED, 1),
            task(2, SubmissionState.PENDING, 2),
            task(3, SubmissionState.UNKNOWN, 3),
            task(4, SubmissionState.MISSING, -1),
            task(5, SubmissionState.PENDING, 12),
            task(6, SubmissionState.PENDING, null),
        )
        val result = LmsFetchResult(null, emptyList(), source, emptyList())
        val feed = HomeFeed(result, now)
        assertEquals(4, feed.tasks.size)
        assertEquals(listOf(2L), feed.today.map { it.id })
        assertEquals(listOf(5L), feed.upcoming.map { it.id })
        assertEquals(listOf(4L, 6L), feed.other.map { it.id })
        assertEquals(listOf(3L), feed.unverified.map { it.id })
        assertEquals(feed.tasks.toSet(), (feed.today + feed.upcoming + feed.other).toSet())
        assertEquals((1L..6L).toList(), result.assignments.map { it.id })
    }
}
