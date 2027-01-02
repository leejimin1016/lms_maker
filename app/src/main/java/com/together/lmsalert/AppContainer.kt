package com.together.lmsalert

import android.content.Context
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.api.LmsAdapterFactory
import com.together.lmsalert.lms.api.LmsApiAdapter
import com.together.lmsalert.lms.auth.LmsSessionManager
import com.together.lmsalert.lms.auth.PersistentCookieStore
import com.together.lmsalert.calendar.PersonalEventStore
import com.together.lmsalert.lms.auth.WebViewCookieJar
import com.together.lmsalert.notification.DeadlineScheduler
import com.together.lmsalert.notification.NotificationChannels
import com.together.lmsalert.sync.SyncScheduler

/**
 * 원본 `LMSAlert.apk` 구조에 맞춘 앱 전역 의존성 컨테이너.
 */
class AppContainer(context: Context) {
    val preferences = AppPreferences(context)
    val cookieStore = PersistentCookieStore(context)
    val cookieJar = WebViewCookieJar(cookieStore)
    val apiClient: LmsApiAdapter
        get() = LmsAdapterFactory.create(cookieJar)
    val deadlineScheduler = DeadlineScheduler(context)
    val sync = com.together.lmsalert.sync.SyncCoordinator()

    suspend fun refresh() = sync.refresh {
        deadlineScheduler.sync { apiClient.fetchAll() }
    }

    val sessionManager = LmsSessionManager(cookieStore, {
        sync.reset()
        preferences.clearSessionCourses()
        deadlineScheduler.clear()
    }) { apiClient }
    val syncScheduler = SyncScheduler(context)
    val personalEventStore = PersonalEventStore(context)

    init {
        NotificationChannels.ensureCreated(context)
        LmsConfig.updateSchool(preferences.loadSchoolProfile())
        syncScheduler.schedule(preferences.syncInterval)
    }
}
