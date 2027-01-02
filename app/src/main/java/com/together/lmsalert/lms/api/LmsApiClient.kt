package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.LmsProvider
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.currentCoroutineContext
import java.io.IOException
import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsCourse
import com.together.lmsalert.lms.model.LmsFetchResult
import java.time.Instant
import com.together.lmsalert.lms.model.SubmissionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import com.together.lmsalert.lms.model.*
import okhttp3.OkHttpClient
import okhttp3.Request

class LmsHttpException(val code: Int, message: String) : Exception(message)

/**
 * 현재 [LmsConfig.baseUrl]을 기준으로 Canvas/LearningX API를 호출하는 클라이언트.
 */
class LmsApiClient internal constructor(
    private val client: OkHttpClient,
    private val base: String,
) : LmsApiAdapter {
    override val provider = LmsProvider.CANVAS

    constructor(cookieJar: CookieJar) : this(
        OkHttpClient.Builder().cookieJar(cookieJar).followRedirects(false).build(),
        LmsConfig.baseUrl,
    )

    private val json = Json { ignoreUnknownKeys = true }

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
        pages<CanvasCourseDto>("api/v1/courses?enrollment_state=active&per_page=50")
            .distinctBy { it.id }.map { it.toModel() }
    }

    /**
     * 특정 과목의 과제 목록을 조회한다.
     */
    private val assessmentRows = mutableMapOf<Long, List<CanvasAssignmentDto>>()

    override suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment> = withContext(Dispatchers.IO) {
        val rows = pages<CanvasAssignmentDto>("api/v1/courses/${course.id}/assignments?include[]=submission&per_page=50")
        assessmentRows[course.id] = rows.distinctBy { it.id }
        val now = Instant.now()
        rows.distinctBy { it.id }.map { dto ->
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
        val nameMap = courses.associate { it.id to it.name }
        pages<CanvasAnnouncementDto>("api/v1/announcements?$query&per_page=50")
            .distinctBy { it.contextCode to it.id }.map { it.toModel(nameMap) }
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
            else complete.add(course.id)
            rows.orEmpty()
        }
        val announcements = optionalSection { fetchAnnouncements(courses) }
        val extras = CanvasExtras { path -> pages<JsonObject>(path) }
        for (course in courses) {
            ensureActive()
            extras.load(course, assessmentRows[course.id])
        }
        LmsFetchResult(
            meetings = extras.meetings, exams = extras.exams, materials = extras.files,
            grades = extras.grades, lectures = extras.lectures.takeIf { extras.lectureData },
            unavailable = extras.unavailable,
            provider = provider,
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

    private suspend inline fun <reified T> pages(path: String): List<T> {
        val rows = mutableListOf<T>()
        val visited = mutableSetOf<HttpUrl>()
        var url = "$base$path".toHttpUrl()
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!visited.add(url) || visited.size > 1000) throw IOException("Canvas 페이지 순환 또는 한도 초과")
            val (body, links) = requestPage(url)
            rows.addAll(json.decodeFromString<List<T>>(body))
            url = nextCanvasPage(url, links) ?: return rows
        }
    }

    private fun get(path: String): String = requestPage("$base$path".toHttpUrl()).first

    private fun requestPage(url: HttpUrl): Pair<String, List<String>> {
        val request = Request.Builder()
            .url(url)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 302) {
                throw LmsAuthException("로그인이 필요합니다 (HTTP ${response.code})")
            }
            if (response.code == 206) throw IOException("Canvas 응답이 일부만 수신되었습니다.")
            if (!response.isSuccessful) {
                throw LmsHttpException(response.code, "LMS API 오류 (HTTP ${response.code})")
            }
            if (response.body?.contentType()?.subtype == "html") {
                throw LmsAuthException("학교 로그인 페이지로 이동했습니다.")
            }
            return response.body?.string().orEmpty() to response.headers("Link")
        }
    }
}
