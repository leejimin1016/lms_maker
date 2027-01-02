package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.model.*
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

internal object JnuPages {
    val root = "https://sel.jnu.ac.kr/".toHttpUrl()
    private val localTime = Regex("""(\d{4})[./-]\s*(\d{1,2})[./-]\s*(\d{1,2})(?:\s*\([^)]+\))?\s+(\d{1,2}):(\d{2})""")

    fun allowed(url: HttpUrl) = url.isHttps && url.host == root.host && url.port == root.port &&
        url.username.isEmpty() && url.password.isEmpty()

    private fun Element.link(): HttpUrl? = root.resolve(absUrl("href"))?.takeIf(::allowed)
    private fun HttpUrl.number(key: String) = queryParameter(key)?.toLongOrNull()?.takeIf { it > 0 }
    private fun Element.label() = text().ifBlank { attr("title") }.trim()

    private fun date(value: String): Instant? {
        runCatching { Instant.parse(value) }.getOrNull()?.let { return it }
        val parts = localTime.findAll(value).lastOrNull()?.groupValues?.drop(1)?.map { it.toInt() } ?: return null
        return runCatching {
            LocalDateTime.of(parts[0], parts[1], parts[2], parts[3], parts[4])
                .atZone(ZoneId.of("Asia/Seoul")).toInstant()
        }.getOrNull()
    }

    fun courses(doc: Document): List<LmsCourse> {
        val courses = doc.select("a[href]").mapNotNull { a ->
            val url = a.link() ?: return@mapNotNull null
            if (url.encodedPath != "/course/view.php") return@mapNotNull null
            val id = url.number("id") ?: return@mapNotNull null
            val name = a.selectFirst(".course-title, .coursename, .coursefullname")?.text() ?: a.label()
            if (name.isBlank()) null else LmsCourse(id, name)
        }.distinctBy { it.id }
        check(courses.isNotEmpty() || doc.text().contains("수강 중인 강좌가 없습니다") ||
            doc.text().contains("등록된 강좌가 없습니다")) { "강좌 목록을 확인할 수 없습니다." }
        return courses
    }

    fun courseUrl(course: LmsCourse): HttpUrl {
        require(course.id > 0)
        return root.resolve("course/view.php?id=" + course.id)!!
    }

    fun checkCourse(doc: Document, course: LmsCourse) {
        val body = doc.body()
        check(body.hasClass("course-" + course.id) || body.id().startsWith("page-course-view-") ||
            doc.selectFirst("#region-main .course-content, .course-content .activity") != null) {
            "강의실을 확인할 수 없습니다."
        }
    }

    fun assignments(doc: Document, course: LmsCourse): List<LmsAssignment> =
        doc.select("a[href]").mapNotNull { a ->
            val url = a.link() ?: return@mapNotNull null
            if (url.encodedPath != "/mod/assign/view.php") return@mapNotNull null
            val id = url.number("id") ?: return@mapNotNull null
            val row = a.closest("tr, .activity, li, .activity-item") ?: a
            val time: Element? = row.selectFirst("[data-due], .duedate, .due-date, [data-type=due]")
            val due = time?.let { element ->
                val timestamp = element.attr("data-due").ifBlank { element.attr("datetime") }
                    .ifBlank { element.selectFirst("time[datetime]")?.attr("datetime").orEmpty() }
                date(timestamp.ifBlank { element.text() })
            } ?: row.text().let { text ->
                val end = Regex("마감|제출 기한|제출기한|~").find(text)
                if (end == null) null else date(text.substring(end.range.last + 1))
            }
            LmsAssignment(id, course.id, course.name, a.label().ifBlank { "과제 #$id" }, due,
                htmlUrl = root.resolve("mod/assign/view.php?id=$id").toString())
        }.sortedBy { it.dueAt == null }.distinctBy { it.id }

    fun noticeBoards(doc: Document): List<HttpUrl> = doc.select("a[href]").mapNotNull { a ->
        val url = a.link() ?: return@mapNotNull null
        if (url.encodedPath !in setOf("/mod/ubboard/view.php", "/mod/forum/view.php")) return@mapNotNull null
        if ("공지" !in a.label() && !a.label().contains("Announcements", true)) return@mapNotNull null
        val id = url.number("id") ?: return@mapNotNull null
        root.resolve(url.encodedPath + "?id=$id")
    }.distinct()

    fun notices(doc: Document, course: LmsCourse, board: HttpUrl? = null): List<LmsAnnouncement> =
        doc.select("a[href]").mapNotNull { a ->
            val url = a.link() ?: return@mapNotNull null
            if (board == null && a.closest(".notice, .announcements, .block_news_items, .course-notice") == null)
                return@mapNotNull null
            val path = url.encodedPath
            val id = when (path) {
                "/mod/ubboard/article.php" -> {
                    if (board != null && url.number("id") != board.number("id")) return@mapNotNull null
                    url.number("bwid")
                }
                "/mod/forum/discuss.php" -> url.number("d")
                else -> null
            } ?: return@mapNotNull null
            val row = a.closest("tr, li, article, .discussion") ?: a
            val title = a.label().ifBlank { return@mapNotNull null }
            val time = row.selectFirst("time[datetime]")?.attr("datetime") ?: row.selectFirst(".date, .created")?.text()
            val link = if (path.endsWith("article.php")) {
                val boardId = url.number("id") ?: return@mapNotNull null
                root.resolve("$path?id=$boardId&bwid=$id")
            } else root.resolve("$path?d=$id")
            LmsAnnouncement(id, course.id, course.name, title, row.selectFirst(".posting, .message")?.html().orEmpty(),
                time?.let(::date), link.toString())
        }.distinctBy { it.id }
}
