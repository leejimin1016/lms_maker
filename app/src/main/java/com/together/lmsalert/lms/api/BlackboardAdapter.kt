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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant

/**
 * Blackboard Learn 계열 LMS용 백엔드 어댑터 (`/learn/api/public/v1/...`).
 * 기존 UI/UX는 [LmsApiAdapter] 인터페이스만 사용하므로 화면 변경이 필요 없다.
 */
class BlackboardAdapter(
    cookieJar: CookieJar,
) : LmsApiAdapter {
    override val provider = LmsProvider.BLACKBOARD

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .build()

    override suspend fun isSessionValid(): Boolean = withContext(Dispatchers.IO) {
        val base = LmsConfig.baseUrl
        if (base.isBlank()) return@withContext false
        val request = Request.Builder()
            .url("${base}learn/api/public/v1/users/me")
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { response -> response.isSuccessful }
        }.getOrDefault(false)
    }

    override suspend fun fetchCurrentUser(): CanvasUserDto = withContext(Dispatchers.IO) {
        val obj = getJsonObject("learn/api/public/v1/users/me") ?: error("사용자 조회 실패")
        val name = obj.get("name")?.jsonObject?.let { n ->
            val given = n["given"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val family = n["family"]?.jsonPrimitive?.contentOrNull.orEmpty()
            "$family$given".ifBlank { null }
        } ?: LmsConfig.currentSchool.name
        CanvasUserDto(id = 0L, name = name)
    }

    override suspend fun fetchActiveCourses(): List<LmsCourse> = withContext(Dispatchers.IO) {
        val obj = getJsonObject("learn/api/public/v1/users/me/courses?limit=50") ?: error("LMS 응답을 확인할 수 없습니다.")
        val results = obj["results"]?.jsonArray ?: error("LMS 응답을 확인할 수 없습니다.")
        results.mapNotNull { elem ->
            val courseIdStr = elem.jsonObject["courseId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val detail = getJsonObject("learn/api/public/v1/courses/$courseIdStr")
            val name = detail?.get("name")?.jsonPrimitive?.contentOrNull ?: courseIdStr
            val code = detail?.get("courseId")?.jsonPrimitive?.contentOrNull
            LmsCourse(id = courseIdStr.hashCode().toLong(), name = name, code = code)
        }
    }

    override suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment> = emptyList()

    override suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement> =
        withContext(Dispatchers.IO) {
            val obj = getJsonObject("learn/api/public/v1/announcements?limit=30") ?: error("LMS 응답을 확인할 수 없습니다.")
            val results = obj["results"]?.jsonArray ?: error("LMS 응답을 확인할 수 없습니다.")
            results.mapNotNull { elem ->
                val item = elem.jsonObject
                val idStr = item["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val title = item["title"]?.jsonPrimitive?.contentOrNull ?: "공지"
                val body = item["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val created = item["created"]?.jsonPrimitive?.contentOrNull
                LmsAnnouncement(
                    id = idStr.hashCode().toLong(),
                    courseId = 0L,
                    courseName = LmsConfig.currentSchool.name,
                    title = title,
                    message = body,
                    postedAt = created?.let { runCatching { Instant.parse(it) }.getOrNull() },
                )
            }.sortedByDescending { it.postedAt }
        }

    override suspend fun fetchAll(): LmsFetchResult = withContext(Dispatchers.IO) {
        val user = fetchCurrentUser()
        val courses = fetchActiveCourses()
        val announcements = optionalSection { fetchAnnouncements(courses) }
        LmsFetchResult(
            provider = provider,
            userName = user.name ?: LmsConfig.currentSchool.name,
            courses = courses,
            assignments = emptyList(),
            announcements = announcements.orEmpty(),
            announcementsFailed = announcements == null,
        )
    }

    private fun getJsonObject(path: String): JsonObject? {
        val base = LmsConfig.baseUrl
        if (base.isBlank()) return null
        val request = Request.Builder().url("$base$path").get().build()
        return optionalSection {
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 302) throw LmsAuthException("로그인이 필요합니다.")
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string().orEmpty()
                json.parseToJsonElement(raw).jsonObject
            }
        }
    }
}
