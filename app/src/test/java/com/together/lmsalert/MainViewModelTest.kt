package com.together.lmsalert

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.together.lmsalert.calendar.PersonalEvent
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.sync.LmsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    private val store = ViewModelStore()
    private var calls = 0
    private var restores = 0
    private val logoutGate = CompletableDeferred<Unit>()
    private val data = LmsFetchResult("학생", emptyList(), emptyList(), emptyList(), accountId = 11)

    @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun cleanup() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun obtain(scope: CoroutineScope, signedIn: Boolean = true): MainViewModel {
        val repository = LmsRepository(scope, { "school" }, { calls++; data }, { _, _ -> }, {})
        val actions = object : MainActions {
            override fun initialState() = MainUiState("1h", emptySet(), emptyList())
            override fun restoreSession(): Boolean {
                restores++
                return signedIn
            }
            override suspend fun logout() {
                logoutGate.await()
                repository.reset()
            }
            override fun setInterval(label: String) {}
            override suspend fun setReminders(labels: Set<String>) {}
            override fun addEvent(event: PersonalEvent) = listOf(event)
        }
        val factory = viewModelFactory { initializer { MainViewModel(repository, actions) } }
        return ViewModelProvider.create(store, factory)[MainViewModel::class]
    }

    @Test fun recreationKeepsStateWithoutFetchingAgain() = runTest {
        val model = obtain(backgroundScope)
        runCurrent()
        val event = PersonalEvent(title = "test", startDate = "2027-01-02")
        model.addEvent(event)
        model.setInterval("2h")
        model.setReminders(setOf("10분 전"))
        val retained = obtain(backgroundScope)
        runCurrent()
        assertSame(model, retained)
        assertEquals(1, restores)
        assertEquals(1, calls)
        assertEquals(data, retained.state.value.sync.data)
        assertEquals(listOf(event), retained.state.value.personalEvents)
        assertEquals("2h", retained.state.value.syncInterval)
        assertEquals(setOf("10분 전"), retained.state.value.reminderTimes)
        retained.refresh()
        runCurrent()
        assertEquals(2, calls)
    }

    @Test fun logoutHidesDataBeforeCleanupCompletes() = runTest {
        val model = obtain(backgroundScope)
        runCurrent()
        assertEquals(data, model.state.value.sync.data)
        model.logout()
        assertNull(model.state.value.sync.data)
        assertFalse(model.state.value.loggedIn)
        model.refresh()
        assertFalse(model.state.value.showLogin)
        logoutGate.complete(Unit)
        runCurrent()
        model.refresh()
        runCurrent()
        assertTrue(model.state.value.showLogin)
        assertNull(model.state.value.sync.data)
        assertEquals(1, calls)
    }

    @Test fun onlyActiveLoginCanTriggerRefreshOnce() = runTest {
        val model = obtain(backgroundScope, false)
        model.refresh()
        model.dismissLogin()
        model.loginSucceeded()
        runCurrent()
        assertEquals(0, calls)
        model.openLogin()
        model.loginSucceeded()
        model.loginSucceeded()
        runCurrent()
        assertEquals(1, calls)
        assertTrue(model.state.value.loggedIn)
    }
}
