package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.model.*
import com.together.lmsalert.notification.mergeDeadlines
import com.together.lmsalert.sync.SyncPhase
import com.together.lmsalert.sync.SyncState
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.Instant

class CanvasPaginationTest {
    private val base = "https://school.example.edu/"
    private val course = LmsCourse(1, "수학")
    private val first = (1..50).joinToString(",", "[", "]") { """{"id":$it}""" }
    private val last = """[{"id":50},{"id":51}]"""
    private val calls = mutableListOf<HttpUrl>()

    private data class Page(val json: String, val next: String? = null, val code: Int = 200)

    private fun api(answer: (HttpUrl) -> Page): LmsApiClient {
        val client = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
            val url = chain.request().url
            calls.add(url)
            val page = answer(url)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(page.code).message("test").body(page.json.toResponseBody())
                .apply {
                    addHeader("Link", "<$url>; rel=\"current\"")
                    page.next?.let { addHeader("link", "<$it>; rel=\"next\"") }
                }.build()
        }.build()
        return LmsApiClient(client, base)
    }

    @Test fun allThreeListsFollowOpaqueCursorsAndRemoveOverlaps() = runBlocking {
        val client = api { url ->
            if (url.queryParameter("cursor") != null) Page(last)
            else Page(first, "$url&cursor=a%2Bb%3D")
        }
        val ids = (1L..51L).toList()
        assertEquals(ids, client.fetchActiveCourses().map { it.id })
        assertEquals(ids, client.fetchAssignments(course).map { it.id })
        assertEquals(ids, client.fetchAnnouncements(listOf(course)).map { it.id })
        assertEquals(6, calls.size)
        assertEquals("a+b=", calls[1].queryParameter("cursor"))
    }

    @Test fun shortFirstPageAndMultipleRelations() {
        val url = "${base}api/v1/courses?page=1".toHttpUrl()
        val link = """<$url>; rel="first", <?page=two,three>; rel="next", <$url>; rel="last" """
        assertEquals("two,three", nextCanvasPage(url, listOf(link))?.queryParameter("page"))
        assertNull(nextCanvasPage(url, emptyList()))
    }

    @Test fun invalidOrForeignLinksAbortBeforeRequest() {
        for (next in listOf("https://other.example/api/v1/courses", "http://school.example.edu/api/v1/courses",
            "https://school.example.edu:8443/api/v1/courses", "/api/v1/users")) {
            calls.clear()
            assertThrows(IOException::class.java) {
                runBlocking { api { Page(first, next) }.fetchActiveCourses() }
            }
            assertEquals(1, calls.size)
        }
    }

    @Test fun cycleAbortsWithoutPublishingTruncatedList() {
        assertThrows(IOException::class.java) {
            runBlocking { api { Page(first, it.toString()) }.fetchActiveCourses() }
        }
        assertEquals(1, calls.size)
    }

    private fun snapshotClient(code: Int) = api { url ->
        when (url.encodedPath) {
            "/api/v1/users/self/profile" -> Page("""{"id":42}""")
            "/api/v1/courses" -> Page("""[{"id":1},{"id":2}]""")
            "/api/v1/courses/1/assignments" -> if (url.queryParameter("page") == null)
                Page(first, "$url&page=2") else Page(last, code = code)
            "/api/v1/courses/2/assignments" -> Page("[]")
            "/api/v1/announcements" -> Page("[]")
            else -> error("Unexpected URL $url")
        }
    }

    @Test fun secondPageFailureKeepsPreviousCourseAndReminders() = runBlocking {
        val result = snapshotClient(503).fetchAll()
        assertEquals(setOf(1L), result.failedCourseIds)
        assertEquals(setOf(2L), result.completeCourseIds)
        assertTrue(result.assignments.isEmpty())
        val now = Instant.parse("2027-01-02T00:00:00Z")
        val old = LmsAssignment(70, 1, "수학", "기존", now.plusSeconds(7200))
        val previous = listOf(old, old.copy(courseId = 2))
        assertEquals(listOf(old), mergeDeadlines(previous, result, now))
        val state = SyncState(data = result.copy(assignments = previous)).accept(result, now)
        assertEquals(SyncPhase.PARTIAL, state.phase)
        assertEquals(listOf(old), state.data?.assignments)
    }

    @Test fun completeLargeCourseCanRemoveDeletedAssignments() = runBlocking {
        val result = snapshotClient(200).fetchAll()
        assertEquals(51, result.assignments.size)
        assertEquals(setOf(1L, 2L), result.completeCourseIds)
        assertTrue(result.failedCourseIds.isEmpty())
    }

    @Test fun malformedLinksAndPartialHttpResponsesAreNotComplete() {
        val url = "${base}api/v1/courses".toHttpUrl()
        assertThrows(IOException::class.java) { nextCanvasPage(url, listOf("<?page=2>; rel=")) }
        val result = runBlocking { snapshotClient(206).fetchAll() }
        assertEquals(setOf(1L), result.failedCourseIds)
        assertFalse(1L in result.completeCourseIds)
    }

    @Test fun authenticationFailureOnNextPageRequiresLogin() {
        assertThrows(LmsAuthException::class.java) { runBlocking { snapshotClient(401).fetchAll() } }
    }
}
