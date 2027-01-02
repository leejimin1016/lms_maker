package com.together.lmsalert

import android.content.Context
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.SchoolProfile
import com.together.lmsalert.lms.normalizeBaseUrl

/**
 * 선택된 학교 정보 및 마지막 로그인 아이디 등 앱 설정을 저장한다.
 */
class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var schoolName: String
        get() = prefs.getString(KEY_SCHOOL_NAME, LmsConfig.defaultSchool.name)
            ?: LmsConfig.defaultSchool.name
        set(value) = prefs.edit().putString(KEY_SCHOOL_NAME, value.trim()).apply()

    var schoolBaseUrl: String
        get() = prefs.getString(KEY_SCHOOL_BASE_URL, LmsConfig.defaultSchool.baseUrl)
            ?: LmsConfig.defaultSchool.baseUrl
        set(value) = prefs.edit().putString(KEY_SCHOOL_BASE_URL, normalizeBaseUrl(value)).apply()

    var loginId: String
        get() = prefs.getString(KEY_LOGIN_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LOGIN_ID, value.trim()).apply()

    fun hiddenCourses(key: String): Set<Long> =
        prefs.getStringSet(key, null).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    fun saveHiddenCourses(key: String, ids: Set<Long>) {
        prefs.edit().putStringSet(key, ids.map { it.toString() }.toSet()).apply()
    }

    fun clearSessionCourses() {
        prefs.edit().remove(com.together.lmsalert.ui.SESSION_COURSES).apply()
    }

    var syncInterval: String
        get() = prefs.getString(KEY_SYNC_INTERVAL, "1시간") ?: "1시간"
        set(value) = prefs.edit().putString(KEY_SYNC_INTERVAL, value).apply()

    var noticeAlertsEnabled: Boolean
        get() = prefs.getBoolean("notice_alerts", true)
        set(value) = prefs.edit().putBoolean("notice_alerts", value).apply()

    var reminderTimes: Set<String>
        get() = prefs.getStringSet(KEY_REMINDER_TIMES, setOf("1일 전"))?.toSet() ?: setOf("1일 전")
        set(value) = prefs.edit().putStringSet(KEY_REMINDER_TIMES, value).apply()

    /**
     * 저장된 학교 프로필을 불러와 반환한다.
     */
    fun loadSchoolProfile(): SchoolProfile {
        val url = normalizeBaseUrl(schoolBaseUrl).ifEmpty { LmsConfig.defaultSchool.baseUrl }
        return SchoolProfile(
            name = schoolName.ifEmpty { LmsConfig.defaultSchool.name },
            baseUrl = url,
        )
    }

    /**
     * 학교 이름과 기본 URL을 함께 저장하고 [LmsConfig]에 반영한다.
     */
    fun saveSchoolProfile(name: String, baseUrl: String): SchoolProfile {
        val normalized = normalizeBaseUrl(baseUrl)
        val profile = SchoolProfile(
            name = name.trim().ifEmpty { LmsConfig.defaultSchool.name },
            baseUrl = normalized.ifEmpty { LmsConfig.defaultSchool.baseUrl },
        )
        schoolName = profile.name
        schoolBaseUrl = profile.baseUrl
        LmsConfig.updateSchool(profile)
        return profile
    }

    companion object {
        private const val PREFS_NAME = "lms_alert_prefs"
        private const val KEY_SCHOOL_NAME = "school_name"
        private const val KEY_SCHOOL_BASE_URL = "school_base_url"
        private const val KEY_LOGIN_ID = "login_id"
        private const val KEY_SYNC_INTERVAL = "sync_interval"
        private const val KEY_REMINDER_TIMES = "reminder_times"
    }
}
