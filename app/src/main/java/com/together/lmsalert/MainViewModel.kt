package com.together.lmsalert

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.together.lmsalert.calendar.PersonalEvent
import com.together.lmsalert.sync.LmsRepository
import com.together.lmsalert.sync.SyncState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val syncInterval: String,
    val reminderTimes: Set<String>,
    val personalEvents: List<PersonalEvent>,
    val loggedIn: Boolean = false,
    val showLogin: Boolean = false,
    val sync: SyncState = SyncState(),
    val message: String? = null,
)

interface MainActions {
    fun initialState(): MainUiState
    fun restoreSession(): Boolean
    suspend fun logout()
    fun setInterval(label: String)
    suspend fun setReminders(labels: Set<String>)
    fun addEvent(event: PersonalEvent): List<PersonalEvent>
}

class MainViewModel(
    private val repository: LmsRepository,
    private val actions: MainActions,
) : ViewModel() {
    private val current = MutableStateFlow(actions.initialState())
    val state = current.asStateFlow()
    private var changingSession = false

    init {
        viewModelScope.launch {
            repository.state.collect { sync ->
                current.update { if (it.loggedIn) it.copy(sync = sync) else it }
            }
        }
        if (actions.restoreSession()) {
            current.update { it.copy(loggedIn = true, sync = repository.state.value) }
            refresh()
        }
    }

    fun refresh() {
        if (changingSession) return
        if (!state.value.loggedIn) openLogin()
        else viewModelScope.launch { repository.refresh() }
    }

    fun openLogin() {
        if (!changingSession) current.update { it.copy(showLogin = true) }
    }

    fun dismissLogin() {
        val restored = actions.restoreSession()
        current.update {
            if (restored) it.copy(showLogin = false)
            else it.copy(showLogin = false, loggedIn = false, sync = SyncState())
        }
    }

    fun loginSucceeded() {
        if (!state.value.showLogin || changingSession) return
        changeSession(true)
    }

    fun logout() {
        if (state.value.loggedIn && !changingSession) changeSession(false)
    }

    private fun changeSession(signingIn: Boolean) {
        changingSession = true
        current.update { it.copy(loggedIn = false, showLogin = false, sync = SyncState(), message = null) }
        viewModelScope.launch {
            try {
                // Logout clears the repository through LmsSessionManager's session callback.
                if (signingIn) repository.reset() else actions.logout()
                current.update { it.copy(loggedIn = signingIn) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.update { it.copy(message = "세션 변경 실패 · 다시 로그인해 주세요.") }
            } finally {
                changingSession = false
            }
            if (state.value.loggedIn) refresh()
        }
    }

    fun setInterval(label: String) {
        actions.setInterval(label)
        current.update { it.copy(syncInterval = label) }
    }

    fun setReminders(labels: Set<String>) {
        current.update { it.copy(reminderTimes = labels) }
        viewModelScope.launch {
            try {
                actions.setReminders(labels)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.update { it.copy(message = "알림 변경 실패 · 다시 동기화해 주세요.") }
            }
        }
    }

    fun addEvent(event: PersonalEvent) {
        val events = actions.addEvent(event)
        current.update { it.copy(personalEvents = events) }
    }

    fun messageShown() {
        current.update { it.copy(message = null) }
    }
}
