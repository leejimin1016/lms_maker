package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class GenericWebLmsAdapterTest {
    private val root = "https://sel.jnu.ac.kr/"
    private val dashboard = """<a href="/course/view.php?id=7">자료구조</a>
        <a href="/course/view.php?id=7">중복</a>
        <a href="https://outside.example/course/view.php?id=9">외부</a>"""
    private val course = """<body class="course-7">
        <li class="activity"><a href="/mod/assign/view.php?id=11">트리 실습</a>
            제출기간 2027-01-02 00:00 ~ 2027-01-04 23:59</li>
        <a href="/mod/assign/view.php?id=12">기한 미정</a>
        <a href="/mod/quiz/view.php?id=44">시험</a>
        <a href="/mod/ubboard/view.php?id=35">공지사항</a></body>"""
    private val news = """<table><tr><td><a href="/mod/ubboard/article.php?bwid=111&amp;id=35">휴강</a></td>
        <td class="date">2027.01.02 09:30</td></tr></table>"""
    private val calls = mutableListOf<String>()

    private fun adapter(base: String = root, answer: (String) -> String): GenericWebLmsAdapter {
        val client = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
            val url = chain.request().url
            assertEquals("sel.jnu.ac.kr", url.host)
            assertEquals("GET", chain.request().method)
            calls.add(url.encodedPath)
            val html = answer(url.encodedPath)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("fixture").body(html.toResponseBody()).build()
        }.build()
        return GenericWebLmsAdapter(client, "전남대학교", base)
    }

    @Test fun readsOnlyCourseActivitiesAndNoticeBoard() = runBlocking {
        val result = adapter {
            when (it) {
                "/" -> dashboard
                "/course/view.php" -> course
                "/mod/ubboard/view.php" -> news
                else -> error(it)
            }
        }.fetchAll()
        assertEquals(root + "login.php", LmsConfig.findSchoolByInput("전남대학교")?.loginUrl)
        assertEquals(LmsProvider.JNU, result.provider)
        assertEquals("자료구조", result.courses.single().name)
        assertEquals(3, calls.size)
        assertEquals(2, result.assignments.size)
        val task = result.assignments.first()
        assertEquals(11L, task.id)
        assertEquals(7L, task.courseId)
        assertEquals(Instant.parse("2027-01-04T14:59:00Z"), task.dueAt)
        assertEquals(SubmissionState.UNKNOWN, task.submissionState)
        assertNull(result.assignments.last().dueAt)
        val notice = result.announcements.single()
        assertEquals("휴강", notice.title)
        assertEquals(Instant.parse("2027-01-02T00:30:00Z"), notice.postedAt)
        assertEquals(root + "mod/ubboard/article.php?id=35&bwid=111", notice.htmlUrl)
        assertTrue(result.completeCourseIds.isEmpty())
    }

    @Test fun openingTimeAloneIsNotADeadline() {
        val html = """<li><a href="/mod/assign/view.php?id=11">실습</a>
            시작 <time datetime="2027-01-01T00:00:00Z">1월 1일</time>
            <span class="duedate"><time datetime="2027-01-05T00:00:00Z">마감</time></span></li>
            <li><a href="/mod/assign/view.php?id=12">발표</a>
            시작 <time datetime="2027-01-02T00:00:00Z">1월 2일</time></li>"""
        val tasks = JnuPages.assignments(org.jsoup.Jsoup.parse(html, root), LmsCourse(7, "수학"))
        assertEquals(Instant.parse("2027-01-05T00:00:00Z"), tasks.first().dueAt)
        assertNull(tasks.last().dueAt)
    }

    @Test fun unknownSchoolDoesNotRequestOrClaimSupport() = runBlocking {
        val result = adapter("https://other.example/") { error(it) }.fetchAll()
        assertTrue(calls.isEmpty())
        assertEquals(LmsProvider.WEB, result.provider)
        assertTrue(result.provider.features.isEmpty())
    }

    @Test fun loginPageIsNotAnEmptyDashboard() {
        assertThrows(LmsAuthException::class.java) {
            runBlocking { adapter { "<form><input type=password></form>" }.fetchAll() }
        }
    }

    @Test fun missingCourseMarkupIsNotAnEmptyCourse() = runBlocking {
        val result = adapter { if (it == "/") dashboard else "접근 제한" }.fetchAll()
        assertEquals(setOf(7L), result.failedCourseIds)
        assertTrue(result.announcementsFailed)
    }

    @Test fun noticeFailureDoesNotHideAssignments() = runBlocking {
        val result = adapter {
            when (it) {
                "/" -> dashboard
                "/course/view.php" -> course
                else -> "조회 오류"
            }
        }.fetchAll()
        assertTrue(result.announcementsFailed)
        assertEquals(2, result.assignments.size)
        assertTrue(result.failedCourseIds.isEmpty())
    }
}
