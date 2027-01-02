package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.auth.WebViewCookieJar
import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsCourse
import com.together.lmsalert.lms.model.LmsFetchResult
import java.time.Instant
import com.together.lmsalert.lms.model.SubmissionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

class LmsHttpException(val code: Int, message: String) : Exception(message)

/**
 * 현재 [LmsConfig.baseUrl]을 기준으로 Canvas/LearningX API를 호출하는 클라이언트.
 */
class LmsApiClient(
    cookieJar: WebViewCookieJar,
) : LmsApiAdapter {
    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .build()

    /**
     * 현재 쿠키 세션이 유효한지 `/api/v1/users/self/profile`로 확인한다.
     */
    override suspend fun isSessionValid(): Boolean = withContext(Dispatchers.IO) {
        runCatching { fetchCurrentUser() }.isSuccess
    }

    /**
     * 현재 로그인한 사용자 정보를 조회한다.
     */
    override suspend fun fetchCurrentUser(): CanvasUserDto = withContext(Dispatchers.IO) {
        val body = get("api/v1/users/self/profile")
        json.decodeFromString<CanvasUserDto>(body)
    }

    /**
     * 활성 과목 목록을 조회한다.
     */
    override suspend fun fetchActiveCourses(): List<LmsCourse> = withContext(Dispatchers.IO) {
        val body = get("api/v1/courses?enrollment_state=active&per_page=50")
        json.decodeFromString<List<CanvasCourseDto>>(body).map { it.toModel() }
    }

    /**
     * 특정 과목의 과제 목록을 조회한다.
     */
    override suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment> = withContext(Dispatchers.IO) {
        val body = get("api/v1/courses/${course.id}/assignments?include[]=submission&per_page=50")
        val now = Instant.now()
        json.decodeFromString<List<CanvasAssignmentDto>>(body).map { dto ->
            val task = dto.toModel(course.name)
            // Canvas exposes can_submit on the single-assignment endpoint.
            if (task.dueAt == null || task.dueAt > now || task.canSubmit != null ||
                task.submissionState == SubmissionState.SUBMITTED ||
                task.closesAt?.isAfter(now) == false || task.opensAt?.isAfter(now) == true
            ) return@map task
            ensureActive()
            val detail = optionalSection {
                val path = "api/v1/courses/${course.id}/assignments/${task.id}?include[]=can_submit"
                json.decodeFromString<CanvasAssignmentDto>(get(path))
            } ?: return@map task
            dto.copy(
                canSubmit = detail.canSubmit,
                locked = detail.locked ?: dto.locked,
                submission = detail.submission ?: dto.submission,
                lockAt = detail.lockAt ?: dto.lockAt,
                unlockAt = detail.unlockAt ?: dto.unlockAt,
            ).toModel(course.name)
        }
    }

    /**
     * 활성 과목 전체의 공지사항을 조회한다.
     */
    override suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement> = withContext(Dispatchers.IO) {
        if (courses.isEmpty()) return@withContext emptyList()
        val query = courses.joinToString("&") { "context_codes[]=course_${it.id}" }
        val body = get("api/v1/announcements?$query&per_page=50")
        val nameMap = courses.associate { it.id to it.name }
        json.decodeFromString<List<CanvasAnnouncementDto>>(body).map { it.toModel(nameMap) }
    }

    /**
     * 사용자, 과목, 과제, 공지를 한 번에 조회한다.
     */
    override suspend fun fetchAll(): LmsFetchResult = withContext(Dispatchers.IO) {
        val user = fetchCurrentUser()
        val courses = fetchActiveCourses()
        val complete = mutableSetOf<Long>()
        val failed = mutableSetOf<Long>()
        val assignments = courses.flatMap { course ->
            val rows = optionalSection { fetchAssignments(course) }
            if (rows == null) failed.add(course.id)
            else if (rows.size < 50) complete.add(course.id)
            rows.orEmpty()
        }
        val announcements = optionalSection { fetchAnnouncements(courses) }
        LmsFetchResult(
            userName = user.name,
            accountId = user.id,
            completeCourseIds = complete,
            courses = courses,
            assignments = assignments,
            announcements = announcements.orEmpty(),
            failedCourseIds = failed,
            announcementsFailed = announcements == null,
        )
    }

    private fun get(path: String): String {
        val base = LmsConfig.baseUrl
        if (base.isBlank()) throw LmsAuthException("학교 LMS 주소가 설정되지 않았습니다.")
        val request = Request.Builder()
            .url("$base$path")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 302) {
                throw LmsAuthException("로그인이 필요합니다 (HTTP ${response.code})")
            }
            if (!response.isSuccessful) {
                throw LmsHttpException(response.code, "LMS API 오류 (HTTP ${response.code})")
            }
            if (response.body?.contentType()?.subtype == "html") {
                throw LmsAuthException("학교 로그인 페이지로 이동했습니다.")
            }
            return response.body?.string().orEmpty()
        }
    }
}
