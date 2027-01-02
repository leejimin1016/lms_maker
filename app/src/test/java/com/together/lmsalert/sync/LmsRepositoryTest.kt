package com.together.lmsalert.sync

import com.together.lmsalert.lms.api.LmsAuthException
import com.together.lmsalert.lms.api.optionalSection
import com.together.lmsalert.lms.model.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class LmsRepositoryTest {
    private val task = LmsAssignment(2, 1, "수학", "과제")
    private val data = LmsFetchResult("학생", listOf(LmsCourse(1, "수학")), listOf(task), emptyList(), accountId = 11)
    private var school = "first"
    private var requests = 0
    private var clears = 0
    private val notifications = mutableListOf<Pair<String, LmsFetchResult>>()
    private var response: suspend () -> LmsFetchResult = { data }

    private fun repository(scope: CoroutineScope) = LmsRepository(
        scope, { school }, { requests++; response() },
        { base, fresh -> notifications.add(base to fresh) },
        { clears++; notifications.clear() },
    )

    @Test fun simultaneousCallsShareFetchAndNotificationUpdate() = runBlocking {
        val repo = repository(this)
        val pending = CompletableDeferred<LmsFetchResult>()
        response = { pending.await() }
        val callers = List(10) { async(start = CoroutineStart.UNDISPATCHED) { repo.refresh() } }
        assertEquals(SyncPhase.RUNNING, repo.state.value.phase)
        pending.complete(data)
        assertEquals(List(10) { SyncPhase.SUCCESS }, callers.awaitAll())
        assertEquals(1, requests)
        assertEquals(listOf(school to data), notifications)
    }

    @Test fun cancelledScreenDoesNotCancelTheWorker() = runBlocking {
        val repo = repository(this)
        val pending = CompletableDeferred<LmsFetchResult>()
        response = { pending.await() }
        val screen = launch(start = CoroutineStart.UNDISPATCHED) { repo.refresh() }
        val worker = async(start = CoroutineStart.UNDISPATCHED) { repo.refresh() }
        screen.cancelAndJoin()
        pending.complete(data)
        assertEquals(SyncPhase.SUCCESS, worker.await())
        assertEquals(1, requests)
        assertEquals(1, notifications.size)
    }

    @Test fun lateResponseCannotReachNewSchoolOrItsNotifications() = runBlocking {
        val repo = repository(this)
        val started = CompletableDeferred<Unit>()
        val pending = CompletableDeferred<LmsFetchResult>()
        response = { withContext(NonCancellable) { started.complete(Unit); pending.await() } }
        val old = async { repo.refresh() }
        started.await()
        school = "second"
        val replacement = data.copy(userName = "다른 학교")
        response = { replacement }
        assertEquals(SyncPhase.SUCCESS, repo.refresh())
        pending.complete(data)
        assertEquals(SyncPhase.IDLE, old.await())
        assertEquals(replacement, repo.state.value.data)
        assertEquals(listOf("second" to replacement), notifications)
        assertEquals(1, clears)
    }

    @Test fun logoutInvalidatesInFlightResponseEvenAtSameSchool() = runBlocking {
        val repo = repository(this)
        val started = CompletableDeferred<Unit>()
        response = { started.complete(Unit); awaitCancellation() }
        val old = async { repo.refresh() }
        started.await()
        repo.reset()
        assertEquals(SyncPhase.IDLE, old.await())
        assertEquals(SyncState(), repo.state.value)
        assertTrue(notifications.isEmpty())
        response = { data.copy(accountId = 22) }
        assertEquals(SyncPhase.SUCCESS, repo.refresh())
        assertEquals(22L, notifications.single().second.accountId)
    }

    @Test fun onlyFreshRowsAreSentToSchedulerOnPartialSuccess() = runBlocking {
        val repo = repository(this)
        repo.refresh()
        val last = repo.state.value.lastSuccess
        val partial = data.copy(failedCourseIds = setOf(1L), assignments = emptyList())
        response = { partial }
        assertEquals(SyncPhase.PARTIAL, repo.refresh())
        assertEquals(listOf(task), repo.state.value.data?.assignments)
        assertEquals(last, repo.state.value.lastSuccess)
        assertEquals(partial, notifications.last().second)
    }

    @Test fun networkFailureAndAuthExpirationAreDifferent() = runBlocking {
        val repo = repository(this)
        repo.refresh()
        val last = repo.state.value.lastSuccess
        response = { throw java.io.IOException() }
        assertEquals(SyncPhase.FAILED, repo.refresh())
        response = { optionalSection<Unit> { throw LmsAuthException("expired") }; data }
        assertEquals(SyncPhase.EXPIRED, repo.refresh())
        assertEquals(last, repo.state.value.lastSuccess)
        assertEquals(data, repo.state.value.data)
        assertEquals(1, notifications.size)
        response = { data }
        assertEquals(SyncPhase.SUCCESS, repo.refresh())
    }

    @Test fun cancelledFetchRestoresPreviousSnapshot() = runBlocking {
        val repo = repository(this)
        repo.refresh()
        val last = repo.state.value
        response = { throw CancellationException("cancel") }
        assertEquals(SyncPhase.IDLE, repo.refresh())
        assertEquals(last, repo.state.value)
    }
}
