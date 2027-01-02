package com.together.lmsalert.sync

import com.together.lmsalert.lms.api.LmsAuthException
import com.together.lmsalert.lms.api.optionalSection
import com.together.lmsalert.lms.model.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class SyncStateTest {
    private val before = Instant.parse("2027-01-02T03:00:00Z")
    private val after = before.plusSeconds(60)
    private val first = LmsAssignment(7, 1, "수학", "첫 과제")
    private val second = first.copy(courseId = 2, courseName = "영어")
    private val data = LmsFetchResult("학생", listOf(LmsCourse(1, "수학"), LmsCourse(2, "영어")),
        listOf(first, second), listOf(LmsAnnouncement(4, 1, "수학", "시험", "내용")), accountId = 11)
    private val previous = SyncState().accept(data, before)

    @Test fun retainOnlyFailedCoursesAndPreserveSuccessTime() {
        val changed = first.copy(title = "새 과제")
        val state = previous.accept(data.copy(assignments = listOf(changed),
            failedCourseIds = setOf(2L), announcements = emptyList()), after)
        assertEquals(SyncPhase.PARTIAL, state.phase)
        assertEquals(listOf(changed, second), state.data?.assignments)
        assertTrue(state.message!!.contains("영어"))
        assertEquals(emptyList<LmsAnnouncement>(), state.data?.announcements)
        assertEquals(before, state.lastSuccess)
    }

    @Test fun preserveFailedSectionsButClearOnSuccessfulEmptyResponse() {
        val empty = data.copy(assignments = emptyList(), announcements = emptyList())
        val partial = previous.accept(empty.copy(calendarFailed = true, announcementsFailed = true), after)
        assertEquals(data.assignments, partial.data?.assignments)
        assertEquals(data.announcements, partial.data?.announcements)
        val recovered = partial.accept(empty, after)
        assertEquals(SyncPhase.SUCCESS, recovered.phase)
        assertEquals(empty, recovered.data)
        assertEquals(after, recovered.lastSuccess)
    }

    @Test fun firstPartialResponseFromAnotherAccountCannotReuseData() {
        val other = data.copy(accountId = 12, assignments = emptyList(), calendarFailed = true)
        val next = previous.accept(other, after)
        assertTrue(next.data!!.assignments.isEmpty())
        assertNull(next.lastSuccess)
    }

    @Test fun networkFailureAndAuthExpirationAreDifferent() = runBlocking {
        val sync = SyncCoordinator()
        sync.refresh { data }
        val last = sync.state.value.lastSuccess
        assertEquals(SyncPhase.FAILED, sync.refresh { throw java.io.IOException() })
        assertEquals(SyncPhase.EXPIRED, sync.refresh {
            optionalSection<Unit> { throw LmsAuthException("expired") }
            data
        })
        assertEquals(last, sync.state.value.lastSuccess)
        assertEquals(data, sync.state.value.data)
        assertEquals(SyncPhase.SUCCESS, sync.refresh { data })
    }

    @Test fun preventDuplicateRequestsAndIgnoreLateResultsOnLogout() = runBlocking {
        val sync = SyncCoordinator()
        val pending = CompletableDeferred<LmsFetchResult>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { sync.refresh { pending.await() } }
        assertEquals(SyncPhase.RUNNING, sync.refresh { error("duplicate") })
        sync.reset()
        pending.complete(data)
        job.join()
        assertEquals(SyncState(), sync.state.value)
    }

    @Test fun cancellationRestoresPreviousState() = runBlocking {
        val sync = SyncCoordinator()
        sync.refresh { data }
        val last = sync.state.value
        val job = launch(start = CoroutineStart.UNDISPATCHED) { sync.refresh { awaitCancellation() } }
        job.cancelAndJoin()
        assertEquals(last, sync.state.value)
    }
}
