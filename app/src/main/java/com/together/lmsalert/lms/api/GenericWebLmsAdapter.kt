package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.LmsProvider
import okhttp3.CookieJar
import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsCourse
import com.together.lmsalert.lms.model.LmsFetchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 비-Canvas 계열(자체 eCampus, Moodle, Blackboard 등) 학교용 기본 어댑터.
 * WebView 쿠키 세션 유효성을 확인하며, 각 학교별 과제/공지 파서를 확장하는 진입점이다.
 */
class GenericWebLmsAdapter(
    cookieJar: CookieJar,
) : LmsApiAdapter {
    override val provider = LmsProvider.WEB

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .build()

    override suspend fun isSessionValid(): Boolean = withContext(Dispatchers.IO) {
        val base = LmsConfig.baseUrl
        if (base.isBlank()) return@withContext false
        val request = Request.Builder().url(base).get().build()
        runCatching {
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        }.getOrDefault(false)
    }

    override suspend fun fetchCurrentUser(): CanvasUserDto =
        CanvasUserDto(id = 0L, name = LmsConfig.currentSchool.name)

    override suspend fun fetchActiveCourses(): List<LmsCourse> = emptyList()

    override suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment> = emptyList()

    override suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement> = emptyList()

    override suspend fun fetchAll(): LmsFetchResult = LmsFetchResult(
        provider = provider,
        userName = LmsConfig.currentSchool.name,
        courses = emptyList(),
        assignments = emptyList(),
        announcements = emptyList(),
    )
}
