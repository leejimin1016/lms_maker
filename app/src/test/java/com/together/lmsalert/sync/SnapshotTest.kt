package com.together.lmsalert.sync

import com.together.lmsalert.lms.model.*
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
    private val notices = mutableListOf<AssignmentChange>()
    private val alerts = mutableListOf<NoticeAlert>()
    private var enabled = true
    private fun CoroutineScope.repo(fetch: suspend () -> LmsFetchResult = { error("offline") }) =
        LmsRepository(this, { school }, fetch, { _, _ -> }, {}, dao, { session }, { notices.addAll(it) },
            noticeAlertsEnabled = { enabled }, notifyNotice = { alerts.add(it) })

    @Test fun failedFirstReadThenConcurrentRefreshAndRestartNotifyOnlyOnce() = runBlocking {
        repo { data.copy(announcementsFailed = true, announcements = emptyList()) }.refresh()
        repo { data }.refresh()
        assertTrue(alerts.isEmpty())
        val newRow = data.announcements.single().copy(courseId = 2, courseName = "B")
        val next = data.copy(announcements = data.announcements + newRow + newRow)
        val shared = repo { next }
        val manual = async { shared.refresh() }
        val worker = async { shared.refresh() }
        awaitAll(manual, worker)
        repo { data }.refresh()
        repo { next }.refresh()
        assertEquals(newRow, alerts.single().notice)
        val token = alerts.single().token
        assertEquals(token, noticeToken(school, session, next, newRow))
        assertNotEquals(token, noticeToken(school, "other", next, newRow))
        assertNotEquals(token, noticeToken(school, session, next.copy(accountId = 22), newRow))
        assertNotEquals(token, noticeToken(school, session, next, data.announcements.single()))
    }

    @Test fun mutingAdvancesHistoryAndAccountSwitchStartsSilent() = runBlocking {
        val empty = data.copy(announcements = emptyList())
        repo { empty }.refresh()
        enabled = false
        repo { data }.refresh()
        enabled = true
        repo { data }.refresh()
        repo { empty.copy(announcementsFailed = true) }.refresh()
        repo { data }.refresh()
        repo { data.copy(accountId = 22, announcements = listOf(data.announcements.single().copy(id = 8))) }.refresh()
        assertTrue(alerts.isEmpty())
        repo { data.copy(accountId = 22) }.refresh()
        assertEquals(data.announcements, alerts.map { it.notice })
    }

    @Test fun emptyBaselineAndTitleEditDoNotMaskOrRepeatAnAlert() = runBlocking {
        repo { data.copy(announcements = emptyList()) }.refresh()
        repo { data }.refresh()
        repo { data.copy(announcements = listOf(data.announcements.single().copy(title = "edited"))) }.refresh()
        assertEquals(data.announcements, alerts.map { it.notice })
    }

    @Test fun preUpgradeSnapshotIsUsedAsBaseline() = runBlocking {
        val old = LmsSnapshot(school, session, "CANVAS:11", Json.encodeToString(data), Instant.EPOCH.toString())
        dao.save(old)
        assertEquals(Instant.EPOCH, old.restore().lastSuccess)
        repo { data.copy(assignments = listOf(other), completeCalendar = true) }.refresh()
        assertEquals(ChangeKind.DELETED, notices.single().kind)
        assertEquals(task, notices.single().before)
    }

    @Test fun changesSurviveRestartWithoutRepeatingOrCrossingAccounts() = runBlocking {
        val first = data.copy(completeCourseIds = setOf(1L, 2L))
        repo { first }.refresh()
        repo { first }.refresh()
        assertTrue(notices.isEmpty())
        val moved = task.copy(dueAt = Instant.EPOCH.plusSeconds(3600))
        val added = task.copy(id = 7, dueAt = null)
        val next = first.copy(assignments = listOf(moved, added))
        repo { next }.refresh()
        repo { next }.refresh()
        repo { first.copy(accountId = 12) }.refresh()
        assertEquals(listOf(ChangeKind.DEADLINE, ChangeKind.NEW, ChangeKind.DELETED), notices.map { it.kind })
        assertEquals(task, notices.first().before)
        assertEquals(moved, notices.first().after)
        assertEquals(other, notices.last().before)
        assertTrue(notices.first().describe(java.time.ZoneOffset.UTC).contains("A · report\n1970.01.01 00:00 → 1970.01.01 01:00"))
        assertTrue(notices[1].describe().contains("없음 → 마감 미정"))
    }

    @Test fun incompleteListsNeverImplyDeletionOrDuplicateNewAssignments() = runBlocking {
        repo { data }.refresh()
        repo { data.copy(assignments = listOf(task), failedCourseIds = setOf(2L)) }.refresh()
        repo { data.copy(assignments = emptyList(), calendarFailed = true) }.refresh()
        repo { data.copy(assignments = emptyList()) }.refresh()
        repo { data }.refresh()
        assertTrue(notices.isEmpty())
        repo { data.copy(assignments = emptyList(), completeCourseIds = setOf(1L),
            failedCourseIds = setOf(2L)) }.refresh()
        assertEquals(listOf(task), notices.map { it.before })
    }

    @Test fun firstSuccessfulReadOfFailedSectionIsSilent() = runBlocking {
        repo { data.copy(assignments = listOf(task), failedCourseIds = setOf(2L)) }.refresh()
        repo { data }.refresh()
        session = "new"
        repo { data.copy(assignments = emptyList(), calendarFailed = true) }.refresh()
        repo { data }.refresh()
        assertTrue(notices.isEmpty())
    }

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
