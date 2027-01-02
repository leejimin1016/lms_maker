package com.together.lmsalert.sync

import com.together.lmsalert.lms.model.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class SnapshotTest {
    private val rows = mutableMapOf<Pair<String, String>, LmsSnapshot>()
    private val dao = object : SnapshotDao {
        override suspend fun read(school: String, session: String) = rows[school to session]
        override suspend fun save(snapshot: LmsSnapshot) {
            rows[snapshot.school to snapshot.session] = snapshot
        }
        override suspend fun clear() = rows.clear()
    }
    private var school = "a"
    private var session = "one"
    private val task = LmsAssignment(1, 1, "A", "report", Instant.EPOCH, SubmissionState.SUBMITTED)
    private val other = task.copy(courseId = 2, courseName = "B")
    private val data = LmsFetchResult(
        "student", listOf(LmsCourse(1, "A"), LmsCourse(2, "B")), listOf(task, other),
        listOf(LmsAnnouncement(3, 1, "A", "test", "body", Instant.EPOCH)), accountId = 11,
    )
    private fun CoroutineScope.repo(fetch: suspend () -> LmsFetchResult = { error("offline") }) =
        LmsRepository(this, { school }, fetch, { _, _ -> }, {}, dao, { session })

    @Test fun workerSnapshotVisibleBeforeNetworkAndAfterFailure() = runBlocking {
        val worker = repo { data }
        worker.refresh()
        val gate = CompletableDeferred<Unit>()
        val ui = repo { gate.await(); error("offline") }
        val request = async(start = CoroutineStart.UNDISPATCHED) { ui.refresh() }
        yield()
        assertEquals(SyncPhase.RUNNING, ui.state.value.phase)
        assertEquals(data, ui.state.value.data)
        gate.complete(Unit)
        assertEquals(SyncPhase.FAILED, request.await())
        assertEquals(data, ui.state.value.data)
        assertEquals(worker.state.value.lastSuccess, ui.state.value.lastSuccess)
    }

    @Test fun partialMergeIsDurableAndEmptySuccessDeletesRows() = runBlocking {
        val first = repo { data }
        first.refresh()
        val changed = task.copy(submissionState = SubmissionState.PENDING)
        repo { data.copy(assignments = listOf(changed), failedCourseIds = setOf(2L),
            announcements = emptyList(), announcementsFailed = true) }.refresh()
        val reader = repo()
        reader.refresh()
        assertEquals(listOf(changed, other), reader.state.value.data?.assignments)
        assertEquals(data.announcements, reader.state.value.data?.announcements)
        assertEquals(first.state.value.lastSuccess, reader.state.value.lastSuccess)
        repo { data.copy(assignments = emptyList(), announcements = emptyList()) }.refresh()
        val empty = rows.values.single().restore().data!!
        assertTrue(empty.assignments.isEmpty() && empty.announcements.isEmpty())
    }

    @Test fun schoolSessionAndLogoutIsolateAccountsWithoutIds() = runBlocking {
        repo { data.copy(accountId = null) }.refresh()
        school = "b"
        assertNull(repo().apply { refresh() }.state.value.data)
        school = "a"
        session = "two"
        assertNull(repo().apply { refresh() }.state.value.data)
        session = "one"
        val restored = repo()
        restored.refresh()
        assertNotNull(restored.state.value.data)
        restored.reset()
        assertTrue(rows.isEmpty())
        assertNull(repo().apply { refresh() }.state.value.data)
    }

    @Test fun changedAccountNeverInheritsFailedSections() = runBlocking {
        repo { data }.refresh()
        repo { data.copy(accountId = 12, assignments = emptyList(), calendarFailed = true,
            announcements = emptyList(), announcementsFailed = true) }.refresh()
        val saved = rows.values.single().restore()
        assertNull(saved.lastSuccess)
        assertEquals(12L, saved.data!!.accountId)
        assertTrue(saved.data.assignments.isEmpty() && saved.data.announcements.isEmpty())
    }
}
