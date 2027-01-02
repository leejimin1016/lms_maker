package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

class GenericWebLmsAdapter internal constructor(
    private val client: OkHttpClient,
    private val school: String,
    private val base: String,
) : LmsApiAdapter {
    constructor(cookieJar: CookieJar) : this(
        OkHttpClient.Builder().cookieJar(cookieJar).followRedirects(false).build(),
        LmsConfig.currentSchool.name, LmsConfig.baseUrl,
    )

    override val provider = if (base.toHttpUrlOrNull() == JnuPages.root)
        LmsProvider.JNU else LmsProvider.WEB

    private suspend fun page(start: HttpUrl): Document = withContext(Dispatchers.IO) {
        check(provider == LmsProvider.JNU)
        var url = start
        repeat(5) {
            ensureActive()
            check(JnuPages.allowed(url))
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.isRedirect) {
                    val next = response.header("Location")?.let { url.resolve(it) }
                    if (next == null || !JnuPages.allowed(next) || next.encodedPath.contains("/login")) {
                        throw LmsAuthException("학교 로그인이 필요합니다.")
                    }
                    url = next
                    return@repeat
                }
                if (response.code == 401) throw LmsAuthException("로그인이 만료되었습니다.")
                if (response.code != 200) throw LmsHttpException(response.code, "학교 페이지 조회 실패")
                val doc = Jsoup.parse(checkNotNull(response.body).string(), url.toString())
                if (doc.selectFirst("form input[type=password], body#page-login-index") != null)
                    throw LmsAuthException("학교 로그인이 필요합니다.")
                check(doc.selectFirst(".errorbox, .alert-danger") == null)
                return@withContext doc
            }
        }
        error("학교 페이지 이동 횟수 초과")
    }

    override suspend fun isSessionValid(): Boolean = try {
        provider == LmsProvider.JNU && optionalSection { fetchActiveCourses() } != null
    } catch (_: LmsAuthException) {
        false
    }

    override suspend fun fetchCurrentUser() = CanvasUserDto(id = 0L, name = school)

    override suspend fun fetchActiveCourses(): List<LmsCourse> =
        if (provider == LmsProvider.JNU) JnuPages.courses(page(JnuPages.root)) else emptyList()

    private suspend fun classroom(course: LmsCourse) =
        page(JnuPages.courseUrl(course)).also { JnuPages.checkCourse(it, course) }

    override suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment> =
        if (provider == LmsProvider.JNU) JnuPages.assignments(classroom(course), course) else emptyList()

    private suspend fun news(course: LmsCourse, doc: Document): List<LmsAnnouncement> {
        val direct = JnuPages.notices(doc, course)
        val boards = JnuPages.noticeBoards(doc).flatMap { board ->
            val list = page(board)
            val rows = JnuPages.notices(list, course, board)
            check(rows.isNotEmpty() || list.selectFirst("table, .no-posts, .no-overflow") != null ||
                list.text().contains("게시글이 없습니다")) { "공지 게시판을 확인할 수 없습니다." }
            rows
        }
        return (direct + boards).distinctBy { it.id }
    }

    override suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement> =
        if (provider == LmsProvider.JNU) courses.flatMap { news(it, classroom(it)) } else emptyList()

    override suspend fun fetchAll(): LmsFetchResult = withContext(Dispatchers.IO) {
        val courses = fetchActiveCourses()
        val tasks = mutableListOf<LmsAssignment>()
        val notices = mutableListOf<LmsAnnouncement>()
        val failed = mutableSetOf<Long>()
        var newsFailed = false
        for (course in courses) {
            currentCoroutineContext().ensureActive()
            val doc = optionalSection { classroom(course) }
            if (doc == null) {
                failed.add(course.id)
                newsFailed = true
                continue
            }
            tasks.addAll(JnuPages.assignments(doc, course))
            val rows = optionalSection { news(course, doc) }
            if (rows == null) newsFailed = true else notices.addAll(rows)
        }
        // HTML can omit collapsed sections. Absence alone cannot prove deletion.
        LmsFetchResult(
            provider = provider,
            userName = school,
            courses = courses,
            assignments = tasks,
            announcements = notices,
            failedCourseIds = failed,
            announcementsFailed = newsFailed,
        )
    }
}
