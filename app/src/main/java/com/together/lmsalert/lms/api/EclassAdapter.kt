package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.LmsProvider
import okhttp3.CookieJar
import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsCourse
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.lms.model.SubmissionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 자체 e-Class 계열(경희대, 건국대, 한국외대, 서강대, 서울과기대, 명지대, 서울여대, 동덕여대, 경상국립대)용
 * HTML 파싱 기반 백엔드 어댑터.
 *
 * WebView 쿠키 세션을 그대로 사용해 과목/과제 마감/공지 링크를 공통 모델로 변환하며,
 * 홈 · 캘린더 · 자동 동기화 · 마감 알림(`DeadlineScheduler`)과 기존 UX 수정 없이 연동된다.
 */
class EclassAdapter(
    cookieJar: CookieJar,
) : LmsApiAdapter {
    private val school = LmsConfig.currentSchool
    override val provider = LmsProvider.ECLASS

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(true)
        .build()

    override suspend fun isSessionValid(): Boolean = withContext(Dispatchers.IO) {
        val html = try {
            fetchHtml(school.baseUrl) ?: return@withContext false
        } catch (_: LmsAuthException) {
            return@withContext false
        }
        html.isNotBlank() && !html.contains("login.do", ignoreCase = true)
    }

    override suspend fun fetchCurrentUser(): CanvasUserDto =
        CanvasUserDto(id = 0L, name = school.name)

    override suspend fun fetchActiveCourses(): List<LmsCourse> = withContext(Dispatchers.IO) {
        val html = fetchHtml(school.baseUrl) ?: return@withContext emptyList()
        COURSE_LINK_REGEX.findAll(html)
            .mapNotNull { m ->
                val title = cleanText(m.groupValues[2])
                if (title.length < 2) return@mapNotNull null
                LmsCourse(id = title.hashCode().toLong(), name = title)
            }
            .distinctBy { it.name }
            .take(30)
            .toList()
    }

    override suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment> = emptyList()

    override suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement> =
        withContext(Dispatchers.IO) {
            val html = fetchHtml(school.baseUrl) ?: return@withContext emptyList()
            parseAnnouncements(html)
        }

    override suspend fun fetchAll(): LmsFetchResult = withContext(Dispatchers.IO) {
        val html = fetchHtml(school.baseUrl)
        check(!html.isNullOrBlank()) { "학교 LMS 응답 없음" }
        if (html.contains("login.do", ignoreCase = true)) {
            throw LmsAuthException("과제 페이지를 확인할 수 없습니다.")
        }
        val courses = parseCourses(html)
        val dashboard = org.jsoup.Jsoup.parse(html, school.baseUrl)
        val anchors = dashboard.select("a[href]").associateBy { it.absUrl("href") }
        val assignments = parseAssignments(html).map { original ->
            val row: org.jsoup.nodes.Element? = original.htmlUrl?.let { anchors[it]?.closest("tr, li, [data-assignment-id]") }
            val course = courses.singleOrNull { it.name == row?.selectFirst(".course-name, .coursename")?.text() }
            val task = original.copy(courseId = course?.id ?: original.courseId, courseName = course?.name ?: original.courseName,
                location = row?.selectFirst(".location")?.text())
            val listed = row?.let { task.statusFromPage(it.outerHtml()) }
            if (listed != null && listed.submissionState != SubmissionState.UNKNOWN) return@map listed
            val link = com.together.lmsalert.assignmentLink(school.baseUrl, task.htmlUrl)
            if (link == null || !Regex("assign|report|homework|task", RegexOption.IGNORE_CASE).containsMatchIn(link)) task
            else task.statusFromPage(fetchHtml(link))
        }
        val announcements = parseAnnouncements(html)
        val pageData = CoursePage(school.baseUrl)
        pageData.collect(html, courses)
        LmsFetchResult(
            meetings = pageData.meetings.distinct().ifEmpty { null },
            lectures = pageData.lectures.distinctBy { it.courseId to it.activityId }.ifEmpty { null },
            materials = pageData.materials.distinct().ifEmpty { null },
            grades = pageData.grades.distinct().ifEmpty { null },
            provider = provider,
            userName = school.name,
            courses = courses,
            assignments = assignments,
            completeCalendar = courses.isNotEmpty() && assignments.size < 30,
            announcements = announcements,
        )
    }

    private fun parseCourses(html: String): List<LmsCourse> =
        COURSE_LINK_REGEX.findAll(html)
            .mapNotNull { m ->
                val title = cleanText(m.groupValues[2])
                if (title.length < 2) return@mapNotNull null
                LmsCourse(id = title.hashCode().toLong(), name = title)
            }
            .distinctBy { it.name }
            .take(30)
            .toList()

    private fun parseAssignments(html: String): List<LmsAssignment> {
        val zone = ZoneId.systemDefault()
        return ANCHOR_REGEX.findAll(html)
            .mapNotNull { m ->
                val href = m.groupValues[1]
                val text = cleanText(m.groupValues[2])
                if (text.length < 2) return@mapNotNull null
                val isTask = com.together.lmsalert.lms.model.examKind(text) != null || ASSIGNMENT_KEYWORDS.any { text.contains(it) || href.contains(it, ignoreCase = true) }
                if (!isTask) return@mapNotNull null
                val dueInstant = parseDateNear(m.value, zone)
                LmsAssignment(
                    id = "$href:$text".hashCode().toLong(),
                    courseId = 0L,
                    courseName = school.name,
                    title = text,
                    dueAt = dueInstant,
                    submissionState = SubmissionState.UNKNOWN,
                    htmlUrl = absoluteUrl(href),
                )
            }
            .distinctBy { it.id }
            .sortedByDescending { it.dueAt }
            .take(30)
            .toList()
    }

    private fun parseAnnouncements(html: String): List<LmsAnnouncement> {
        val zone = ZoneId.systemDefault()
        return ANCHOR_REGEX.findAll(html)
            .mapNotNull { m ->
                val href = m.groupValues[1]
                val text = cleanText(m.groupValues[2])
                if (text.length < 2) return@mapNotNull null
                val isNotice = NOTICE_KEYWORDS.any { text.contains(it) || href.contains(it, ignoreCase = true) }
                if (!isNotice) return@mapNotNull null
                LmsAnnouncement(
                    id = "$href:$text".hashCode().toLong(),
                    courseId = 0L,
                    courseName = school.name,
                    title = text,
                    message = "",
                    postedAt = parseDateNear(m.value, zone),
                    htmlUrl = absoluteUrl(href),
                )
            }
            .distinctBy { it.id }
            .sortedByDescending { it.postedAt }
            .take(30)
            .toList()
    }

    private fun parseDateNear(snippet: String, zone: ZoneId): Instant? {
        val m = DATE_REGEX.find(snippet) ?: return null
        val y = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val d = m.groupValues[3].toIntOrNull() ?: return null
        return runCatching {
            LocalDate.of(y, mo, d).atTime(LocalTime.of(23, 59)).atZone(zone).toInstant()
        }.getOrNull()
    }

    private fun fetchHtml(url: String): String? {
        if (url.isBlank()) return null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            .get()
            .build()
        return optionalSection {
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.request.url.encodedPath.endsWith("/login.do", true)) {
                    throw LmsAuthException("로그인이 필요합니다.")
                }
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }
    }

    private fun absoluteUrl(href: String): String =
        if (href.startsWith("http://") || href.startsWith("https://")) href
        else "${school.baseUrl}${href.trimStart('/')}"

    private fun cleanText(raw: String): String =
        raw.replace(TAG_REGEX, " ")
            .replace("&nbsp;", " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    companion object {
        private val ANCHOR_REGEX = Regex("""<a[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val COURSE_LINK_REGEX = Regex("""<a[^>]*href=["']([^"']*(?:course|lecture|subject|room)[^"']*)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val DATE_REGEX = Regex("""(20\d{2})[-./](\d{1,2})[-./](\d{1,2})""")
        private val TAG_REGEX = Regex("""<[^>]+>""")
        private val WHITESPACE_REGEX = Regex("""\s+""")
        private val ASSIGNMENT_KEYWORDS = listOf("과제", "리포트", "제출", "마감", "report", "assign", "homework", "task")
        private val NOTICE_KEYWORDS = listOf("공지", "알림", "안내", "notice", "board", "bbs")
    }
}
