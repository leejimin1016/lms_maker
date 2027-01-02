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
        assertEquals(listOf(2L), feed.tasks.today.map { it.id })
        assertEquals(listOf(5L), feed.tasks.upcoming.map { it.id })
        assertEquals(listOf(4L, 6L), (feed.tasks.overdue + feed.tasks.undated).map { it.id })
        assertEquals(listOf(3L), feed.unverified.ordered.map { it.id })
        assertEquals(setOf(2L, 4L, 5L, 6L), feed.tasks.ordered.map { it.id }.toSet())
        assertEquals((1L..6L).toList(), result.assignments.map { it.id })
    }

    @Test
    fun homeAndFullListShareDeadlineOrder() {
        val hours = listOf(null, 48L, -168L, 4L, 12L, 1L, 24L, 0L, 72L)
        for (state in listOf(SubmissionState.PENDING, SubmissionState.UNKNOWN)) {
            val source = hours.mapIndexed { index, offset -> task(index.toLong(), state, offset) }
            val feed = HomeFeed(LmsFetchResult(null, emptyList(), source, emptyList()), now)
            val groups = if (state == SubmissionState.UNKNOWN) feed.unverified else feed.tasks
            assertEquals(listOf(5L, 3L), groups.today.map { it.id })
            assertEquals(listOf(4L, 6L, 1L), groups.preview.map { it.id })
            assertEquals(listOf(7L, 2L), groups.overdue.map { it.id })
            assertEquals(listOf(0L), groups.undated.map { it.id })
            assertEquals(listOf(5L, 3L, 4L, 6L, 1L, 8L, 7L, 2L, 0L), groups.ordered.map { it.id })
        }
    }

    @Test
    fun lateSubmissionWindowsAndUnknownAvailabilityStaySeparate() {
        val base = task(1, SubmissionState.PENDING, -2)
        val later = now.plusHours(2).toInstant()
        val rows = listOf(
            base,
            base.copy(id = 2, canSubmit = true, closesAt = later),
            base.copy(id = 3, canSubmit = false, opensAt = later),
            base.copy(id = 4, canSubmit = true, closesAt = now.toInstant()),
            base.copy(id = 5, canSubmit = true, closesAt = now.plusHours(1).toInstant()),
        )
        val groups = DeadlineGroups(rows, now)
        assertEquals(listOf(5L, 2L), groups.available.map { it.id })
        assertEquals(listOf(3L), groups.reopening.map { it.id })
        assertEquals(listOf(5L, 2L, 3L, 4L, 1L), groups.ordered.map { it.id })
        assertEquals("없음", base.lateStatus(now.toInstant()).label)
    }

    @Test
    fun canvasLockOverridesPermission() {
        val dto = com.together.lmsalert.lms.api.CanvasAssignmentDto(
            id = 1, canSubmit = true, locked = true, lockAt = "2027-01-03T00:00:00Z",
        )
        val task = dto.toModel("과목")
        assertEquals(LateStatus.CLOSED, task.lateStatus(now.toInstant()))
        assertEquals(LateStatus.OPEN, dto.copy(locked = false).toModel("과목").lateStatus(now.toInstant()))
    }
}
