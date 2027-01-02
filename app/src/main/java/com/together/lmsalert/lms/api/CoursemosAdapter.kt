package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.LmsProvider
import okhttp3.CookieJar
import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.NoticeFile
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsCourse
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.lms.model.SubmissionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant

/**
 * 코스모스(Coursemos / Moodle 계열) LMS용 백엔드 어댑터.
 * `MoodleSession` 쿠키로 세션을 확인하며, Moodle AJAX 엔드포인트(`/lib/ajax/service.php`)에서
 * 과목·마감 일정을 조회해 공통 모델로 변환한다.
 *
 * 기존 UI/UX는 [LmsApiAdapter] 인터페이스만 바라보므로 화면 변경이 필요 없다.
 */
class CoursemosAdapter(
    cookieJar: CookieJar,
) : LmsApiAdapter {
    private val school = LmsConfig.currentSchool
    override val provider = LmsProvider.COURSEMOS

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .build()

    override suspend fun isSessionValid(): Boolean = withContext(Dispatchers.IO) {
        val base = school.baseUrl
        if (base.isBlank()) return@withContext false
        val request = Request.Builder()
            .url("${base}my/")
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        }.getOrDefault(false)
    }

    override suspend fun fetchCurrentUser(): CanvasUserDto =
        CanvasUserDto(id = 0L, name = school.name)

    override suspend fun fetchActiveCourses(): List<LmsCourse> = withContext(Dispatchers.IO) {
        val sesskey = fetchSesskey() ?: error("LMS 응답을 확인할 수 없습니다.")
        val payload = """[{"index":0,"methodname":"core_course_get_enrolled_courses_by_timeline_classification","args":{"offset":0,"limit":50,"classification":"all"}}]"""
        val data = callAjax(sesskey, payload) ?: error("LMS 응답을 확인할 수 없습니다.")
        val courses = data["courses"] as? JsonArray ?: error("LMS 응답을 확인할 수 없습니다.")
        courses.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val name = obj["fullname"]?.jsonPrimitive?.contentOrNull
                ?: obj["shortname"]?.jsonPrimitive?.contentOrNull
                ?: "과목 #$id"
            val code = obj["shortname"]?.jsonPrimitive?.contentOrNull
            LmsCourse(id = id, name = name, code = code)
        }
    }

    override suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment> = emptyList()

    override suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement> =
        withContext(Dispatchers.IO) {
            if (courses.isEmpty()) return@withContext emptyList()
            val sesskey = fetchSesskey() ?: error("LMS 응답을 확인할 수 없습니다.")
            val results = mutableListOf<LmsAnnouncement>()
            courses.take(15).forEach { course ->
                val payload = """[{"index":0,"methodname":"mod_forum_get_forums_by_courses","args":{"courseids":[${course.id}]}}]"""
                val forums = callAjaxArray(sesskey, payload) ?: error("공지 게시판 조회 실패")
                val noticeForum = forums.mapNotNull { it as? JsonObject }.firstOrNull { obj ->
                    val type = obj["type"]?.jsonPrimitive?.contentOrNull
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    type == "news" || name.contains("공지")
                } ?: return@forEach
                val forumId = noticeForum["id"]?.jsonPrimitive?.longOrNull ?: return@forEach
                val discPayload = """[{"index":0,"methodname":"mod_forum_get_forum_discussions","args":{"forumid":$forumId,"perpage":10}}]"""
                val discData = callAjax(sesskey, discPayload) ?: error("공지 조회 실패")
                val discussions = discData["discussions"] as? JsonArray ?: error("공지 목록 누락")
                discussions.forEach { elem ->
                    val obj = elem as? JsonObject ?: return@forEach
                    val id = obj["id"]?.jsonPrimitive?.longOrNull ?: return@forEach
                    val title = obj["name"]?.jsonPrimitive?.contentOrNull ?: "공지 #$id"
                    val message = obj["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val created = obj["created"]?.jsonPrimitive?.longOrNull
                        ?: obj["timemodified"]?.jsonPrimitive?.longOrNull
                    results.add(
                        LmsAnnouncement(
                            id = id,
                            courseId = course.id,
                            courseName = course.name,
                            title = title,
                            message = message,
                            attachments = (obj["attachments"] as? JsonArray).orEmpty().mapNotNull { entry ->
                                val file = entry as? JsonObject ?: return@mapNotNull null
                                val url = file["fileurl"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                                NoticeFile(file["filename"]?.jsonPrimitive?.contentOrNull ?: "첨부파일", url)
                            },
                            postedAt = created?.let { Instant.ofEpochSecond(it) },
                            htmlUrl = "${school.baseUrl}mod/forum/discuss.php?d=$id",
                        ),
                    )
                }
            }
            results.sortedByDescending { it.postedAt }
        }

    override suspend fun fetchAll(): LmsFetchResult = withContext(Dispatchers.IO) {
        val courses = fetchActiveCourses()
        val calendar = optionalSection { fetchCalendarEvents(courses) }
        val assignments = calendar.orEmpty().map { task ->
            val target = com.together.lmsalert.assignmentLink(school.baseUrl, task.htmlUrl)
            if (target == null || !target.contains("/mod/assign/view.php?") ||
                task.courseId !in courses.map { it.id }) return@map task
            val page = optionalSection {
                client.newCall(Request.Builder().url(target).build()).execute().use { response ->
                    if (response.code == 401) throw LmsAuthException("세션 만료")
                    if (response.isSuccessful) response.body?.string() else null
                }
            }
            task.statusFromPage(page)
        }
        val announcements = optionalSection { fetchAnnouncements(courses) }
        val pageData = CoursePage(school.baseUrl)
        val unavailable = mutableSetOf<String>()
        for (course in courses) {
            val html = optionalSection {
                val req = Request.Builder().url("${school.baseUrl}course/view.php?id=${course.id}").build()
                client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
            }
            if (html == null) unavailable += "${course.name} · 강의 진도"
            else pageData.collect(html, courses, course)
        }
        LmsFetchResult(
            meetings = pageData.meetings.distinct().ifEmpty { null },
            lectures = pageData.lectures.distinctBy { it.courseId to it.activityId }.ifEmpty { null },
            materials = pageData.materials.distinct().ifEmpty { null },
            grades = pageData.grades.distinct().ifEmpty { null },
            unavailable = unavailable,
            provider = provider,
            userName = school.name,
            courses = courses,
            assignments = assignments,
            calendarFailed = calendar == null,
            completeCalendar = calendar != null && calendar.size < 50,
            announcements = announcements.orEmpty(),
            announcementsFailed = announcements == null,
        )
    }

    /**
     * Moodle 캘린더의 다가오는 마감 이벤트를 공통 [LmsAssignment] 목록으로 변환한다.
     */
    private fun fetchCalendarEvents(courses: List<LmsCourse>): List<LmsAssignment>? {
        val sesskey = fetchSesskey() ?: return null
        val payload = """[{"index":0,"methodname":"core_calendar_get_action_events_by_timesort","args":{"limitnum":50,"timesortfrom":${Instant.now().epochSecond}}}]"""
        val data = callAjax(sesskey, payload) ?: return null
        val events = data["events"] as? JsonArray ?: return null
        val courseNameMap = courses.associate { it.id to it.name }
        return events.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val title = obj["name"]?.jsonPrimitive?.contentOrNull ?: "과제 #$id"
            val courseObj = obj["course"] as? JsonObject
            val courseId = courseObj?.get("id")?.jsonPrimitive?.longOrNull ?: 0L
            val courseName = courseObj?.get("fullname")?.jsonPrimitive?.contentOrNull
                ?: courseNameMap[courseId]
                ?: school.name
            val dueEpoch = obj["timesort"]?.jsonPrimitive?.longOrNull
            val url = obj["url"]?.jsonPrimitive?.contentOrNull
            LmsAssignment(
                id = id,
                courseId = courseId,
                courseName = courseName,
                title = title,
                dueAt = dueEpoch?.let { Instant.ofEpochSecond(it) },
                submissionState = SubmissionState.UNKNOWN,
                htmlUrl = url,
                location = obj["location"]?.jsonPrimitive?.contentOrNull,
                examType = com.together.lmsalert.lms.model.examKind(title) ?: if (url?.contains("/mod/quiz/") == true) "퀴즈" else null,
            )
        }.takeIf { it.size == events.size }
    }

    /**
     * `/my/` HTML 페이지에서 Moodle AJAX 호출에 필요한 `sesskey` 값을 추출한다.
     */
    private fun fetchSesskey(): String? {
        val base = school.baseUrl
        if (base.isBlank()) return null
        val request = Request.Builder().url("${base}my/").get().build()
        return optionalSection {
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 302) throw LmsAuthException("로그인이 필요합니다.")
                if (!response.isSuccessful) return@use null
                val html = response.body?.string().orEmpty()
                SESSKEY_REGEX.find(html)?.groupValues?.getOrNull(1)
            }
        }
    }

    private fun callAjax(sesskey: String, payload: String): JsonObject? {
        val base = school.baseUrl
        val request = Request.Builder()
            .url("${base}lib/ajax/service.php?sesskey=$sesskey")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return optionalSection {
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 302) throw LmsAuthException("로그인이 필요합니다.")
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string().orEmpty()
                val arr = json.parseToJsonElement(raw).jsonArray
                val first = arr.firstOrNull()?.jsonObject ?: return@use null
                val error = first["error"]?.jsonPrimitive?.contentOrNull
                if (error == "true") return@use null
                first["data"]?.jsonObject
            }
        }
    }

    private fun callAjaxArray(sesskey: String, payload: String): JsonArray? {
        val base = school.baseUrl
        val request = Request.Builder()
            .url("${base}lib/ajax/service.php?sesskey=$sesskey")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return optionalSection {
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 302) throw LmsAuthException("로그인이 필요합니다.")
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string().orEmpty()
                val arr = json.parseToJsonElement(raw).jsonArray
                val first = arr.firstOrNull()?.jsonObject ?: return@use null
                val error = first["error"]?.jsonPrimitive?.contentOrNull
                if (error == "true") return@use null
                first["data"]?.jsonArray
            }
        }
    }

    companion object {
        private val SESSKEY_REGEX = Regex(""""sesskey"\s*:\s*"([^"]+)"""")
    }
}
