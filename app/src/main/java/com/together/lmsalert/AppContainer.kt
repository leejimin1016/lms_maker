package com.together.lmsalert

import android.content.Context
import androidx.room.Room
import com.together.lmsalert.sync.LmsDatabase
import com.together.lmsalert.calendar.PersonalEvent
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.api.LmsAdapterFactory
import com.together.lmsalert.lms.api.LmsApiAdapter
import com.together.lmsalert.lms.auth.LmsSessionManager
import com.together.lmsalert.lms.auth.PersistentCookieStore
import com.together.lmsalert.calendar.PersonalEventStore
import com.together.lmsalert.lms.auth.WebViewCookieJar
import com.together.lmsalert.notification.DeadlineScheduler
import com.together.lmsalert.notification.NotificationChannels
import com.together.lmsalert.notification.LmsNotifier
import com.together.lmsalert.sync.SyncScheduler
import com.together.lmsalert.sync.LmsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 원본 `LMSAlert.apk` 구조에 맞춘 앱 전역 의존성 컨테이너.
 */
class AppContainer(context: Context) : MainActions {
    override val connectivity = observeConnectivity(context.applicationContext)
    val preferences = AppPreferences(context)
    val cookieStore = PersistentCookieStore(context)
    val cookieJar = WebViewCookieJar(cookieStore)
    private val apiClient: LmsApiAdapter
        get() = LmsAdapterFactory.create(cookieJar)
    val deadlineScheduler = DeadlineScheduler(context)
    private val database = Room.databaseBuilder(
        context.applicationContext, LmsDatabase::class.java,
        context.noBackupFilesDir.resolve("lms-cache.db").absolutePath,
    ).build()
    val repository = LmsRepository(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        school = { LmsConfig.baseUrl },
        snapshots = database.snapshots(),
        sessionId = cookieStore::sessionId,
        fetch = { apiClient.fetchAll() },
        noticeAlertsEnabled = { preferences.noticeAlertsEnabled },
        notifyNotice = { LmsNotifier.notifyNotice(context, it) },
        notifyChanges = { LmsNotifier.notifyChanges(context, it) },
        updateDeadlines = deadlineScheduler::applySnapshot,
        clearDeadlines = deadlineScheduler::clear,
    )

    val sessionManager = LmsSessionManager(cookieStore, {
        repository.reset()
        preferences.clearSessionCourses()
    }) { apiClient }
    val syncScheduler = SyncScheduler(context)
    val personalEventStore = PersonalEventStore(context)

    override fun decorate(result: LmsFetchResult) = deadlineScheduler.decorate(result)

    override suspend fun setCompleted(result: LmsFetchResult, task: LmsAssignment) =
        deadlineScheduler.setCompleted(result, task)

    override fun initialState() = MainUiState(
        preferences.syncInterval,
        preferences.reminderTimes,
        personalEventStore.loadAll(),
    )

    override fun restoreSession() = sessionManager.restoreSession()

    override suspend fun logout() {
        sessionManager.logout()
    }

    override fun setInterval(label: String) {
        preferences.syncInterval = label
        syncScheduler.schedule(label)
    }

    override suspend fun setReminders(labels: Set<String>) {
        preferences.reminderTimes = labels
        deadlineScheduler.settingsChanged()
    }

    override fun addEvent(event: PersonalEvent): List<PersonalEvent> {
        val events = personalEventStore.add(event)
        deadlineScheduler.schedulePersonalEvent(event)
        return events
    }

    init {
        NotificationChannels.ensureCreated(context)
        LmsConfig.updateSchool(preferences.loadSchoolProfile())
        syncScheduler.schedule(preferences.syncInterval)
    }
}
