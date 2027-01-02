package com.together.lmsalert.lms.api

import com.together.lmsalert.assignmentLink
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.util.UUID

private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.obj(key: String) = this[key] as? JsonObject

// Blackboard primary keys are strings such as "_123_1". Keep the exact key for API requests.
private fun localId(key: String) = UUID.nameUUIDFromBytes(key.toByteArray()).mostSignificantBits

class BlackboardAdapter internal constructor(
    private val client: OkHttpClient,
    private val base: String,
) : LmsApiAdapter {
    constructor(cookieJar: CookieJar) : this(
        OkHttpClient.Builder().cookieJar(cookieJar).followRedirects(false).build(),
        LmsConfig.baseUrl,
    )

    private var studentId: String? = null
    private val schoolName = LmsConfig.currentSchool.name
    override val provider = LmsProvider.BLACKBOARD
    private val api = "${base}learn/api/public/"
    private fun endpoint(path: String) = "$api$path".toHttpUrl()

    private fun read(url: HttpUrl): JsonObject {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code == 401 || response.code == 302 ||
                (response.isSuccessful && response.body?.contentType()?.subtype == "html")
            ) {
                throw LmsAuthException("로그인이 필요합니다.")
            }
            if (response.code != 200) throw LmsHttpException(response.code, "Blackboard 조회 실패")
            return Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
        }
    }

    private suspend fun pages(path: String): List<JsonObject> {
        val rows = mutableListOf<JsonObject>()
        val visited = mutableSetOf<HttpUrl>()
        var url = endpoint(path)
        while (true) {
            currentCoroutineContext().ensureActive()
            check(visited.add(url) && visited.size <= 1000) { "Blackboard 페이지 순환" }
            val response = read(url)
            val results = response["results"] as? JsonArray ?: error("목록 응답 누락")
            results.forEach { rows.add(it.jsonObject) }
            val paging = response["paging"]?.takeUnless { it is JsonNull }?.jsonObject
            val next = paging?.text("nextPage") ?: return rows
            val target = url.resolve(next) ?: error("다음 페이지 주소 오류")
            check(target.scheme == url.scheme && target.host == url.host && target.port == url.port &&
                target.encodedPath == url.encodedPath && target.username.isEmpty() &&
                target.password.isEmpty() && target.fragment == null)
            url = target
        }
    }

    override suspend fun isSessionValid(): Boolean = try {
        fetchCurrentUser()
        true
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    override suspend fun fetchCurrentUser(): CanvasUserDto = withContext(Dispatchers.IO) {
        val user = read(endpoint("v1/users/me"))
        val name = user.obj("name")?.let {
            it.text("family").orEmpty() + it.text("given").orEmpty()
        }
        studentId = user.text("id")
        CanvasUserDto(localId(checkNotNull(user.text("id"))), name?.ifBlank { null })
    }

    override suspend fun fetchActiveCourses(): List<LmsCourse> = withContext(Dispatchers.IO) {
        pages("v1/users/me/courses?expand=course&limit=50").mapNotNull { membership ->
            val id = checkNotNull(membership.text("courseId"))
            val course = membership.obj("course") ?: optionalSection {
                read(endpoint("v3/courses").newBuilder().addPathSegment(id).build())
            }
            if (course?.text("organization") == "true" ||
                membership.obj("availability")?.text("available") == "No" ||
                course?.obj("availability")?.text("available") == "No"
            ) return@mapNotNull null
            LmsCourse(id.hashCode().toLong(), course?.text("name") ?: id, course?.text("courseId"), remoteId = id)
        }.distinctBy { it.remoteId }
    }

    override suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment> = withContext(Dispatchers.IO) {
        val courseKey = checkNotNull(course.remoteId)
        require(courseKey.matches(Regex("[A-Za-z0-9_-]+")))
        val columns = pages("v2/courses/$courseKey/gradebook/columns?limit=50")
        val tasks = linkedMapOf<String, LmsAssignment>()
        for (column in columns) {
            currentCoroutineContext().ensureActive()
            val contentId = column.text("contentId") ?: continue
            if (contentId in tasks || column.obj("availability")?.text("available") == "No") continue
            val grading = column.obj("grading")
            if (grading?.text("type") in setOf("Manual", "Calculated")) continue
            val url = endpoint("v1/courses/$courseKey/contents").newBuilder().addPathSegment(contentId).build()
            val content = read(url)
            val handler = content.obj("contentHandler")?.text("id")
            val subtype = content.text("subtype")
            check(handler != null || subtype != null) { "콘텐츠 유형 누락" }
            if (handler != "resource/x-bb-assignment" && !subtype.equals("assignment", true)) continue
            val link = (content["links"] as? JsonArray).orEmpty().firstNotNullOfOrNull { entry ->
                val item = entry.jsonObject
                if (item.text("rel") == "alternate") assignmentLink(base, item.text("href")) else null
            }
            tasks[contentId] = LmsAssignment(
                id = localId(contentId),
                courseId = course.id,
                courseName = course.name,
                title = content.text("title") ?: column.text("displayName") ?: column.text("name") ?: "과제",
                dueAt = grading?.text("due")?.let(Instant::parse),
                submissionState = SubmissionState.UNKNOWN,
                htmlUrl = link,
                gradeColumnId = column.text("id"),
            )
        }
        val student = studentId?.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) }
        tasks.values.map { task ->
            val col = task.gradeColumnId?.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) }
            if (student == null || col == null) return@map task
            optionalSection {
                val rows = pages("v2/courses/$courseKey/gradebook/columns/$col/attempts?userId=$student&limit=100")
                check(rows.all { it.text("userId") == student })
                task.attempts(rows.map { it.text("status").orEmpty() })
            } ?: task.copy(submissionDetail = "제출 상태 조회 실패")
        }
    }

    override suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement> =
        withContext(Dispatchers.IO) {
            pages("v1/announcements?limit=30").map { item ->
                LmsAnnouncement(
                    id = checkNotNull(item.text("id")).hashCode().toLong(),
                    courseId = 0L,
                    courseName = schoolName,
                    title = item.text("title") ?: "공지",
                    message = item.text("body").orEmpty(),
                    postedAt = item.text("created")?.let { runCatching { Instant.parse(it) }.getOrNull() },
                )
            }.sortedByDescending { it.postedAt }
        }

    override suspend fun fetchAll(): LmsFetchResult {
        val user = fetchCurrentUser()
        val courses = fetchActiveCourses()
        val failed = mutableSetOf<Long>()
        val assignments = courses.flatMap { course ->
            val tasks = optionalSection { fetchAssignments(course) }
            if (tasks == null) failed.add(course.id)
            tasks.orEmpty()
        }
        val news = optionalSection { fetchAnnouncements(courses) }
        return LmsFetchResult(
            provider = provider,
            accountId = user.id,
            userName = user.name ?: schoolName,
            courses = courses,
            assignments = assignments,
            completeCourseIds = courses.map { it.id }.toSet() - failed,
            failedCourseIds = failed,
            announcements = news.orEmpty(),
            announcementsFailed = news == null,
        )
    }
}
