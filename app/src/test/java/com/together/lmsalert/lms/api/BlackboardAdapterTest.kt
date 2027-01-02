package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.model.*
import com.together.lmsalert.notification.mergeDeadlines
import com.together.lmsalert.sync.SyncPhase
import com.together.lmsalert.sync.SyncState
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class BlackboardAdapterTest {
    private val base = "https://learn.example.edu/"
    private val root = "/learn/api/public"
    private val columns = "$root/v2/courses/_17_1/gradebook/columns"
    private val contents = "$root/v1/courses/_17_1/contents"
    private val assignment = """{"id":"_3_1","contentId":"_9_1","grading":{"type":"Attempts","due":"2030-01-02T23:59:00+09:00"}}"""
    private val empty = Reply("""{"results":[]}""")
    private data class Reply(val body: String, val status: Int = 200)

    private fun api(answer: (HttpUrl) -> Reply): BlackboardAdapter {
        val client = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
            val url = chain.request().url
            assertEquals("learn.example.edu", url.host)
            val reply = when (url.encodedPath) {
                "$root/v1/users/me" -> Reply("""{"id":"_1_1","name":{"given":"학생"}}""")
                "$root/v1/users/me/courses" -> Reply("""{"results":[
                    {"courseId":"_17_1","course":{"name":"수학","courseId":"M101"}},
                    {"courseId":"_18_1","course":{"name":"영어"}}]}""")
                "$root/v2/courses/_18_1/gradebook/columns", "$root/v1/announcements" -> empty
                else -> answer(url)
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(reply.status).message("fixture").body(reply.body.toResponseBody()).build()
        }.build()
        return BlackboardAdapter(client, base)
    }

    @Test fun mergesPagesAndKeepsOnlyOriginalAndUltraAssignments() = runBlocking {
        val result = api { url ->
            when (url.encodedPath) {
                columns -> if (url.queryParameter("offset") == null) Reply("""{"results":[$assignment,
                    {"contentId":"_10_1"},{"contentId":"manual","grading":{"type":"Manual"}}],
                    "paging":{"nextPage":"$columns?offset=2"}}""")
                else Reply("""{"results":[$assignment,{"id":"_4_1","contentId":"_11_1","displayName":"실습"}]}""")
                "$contents/_9_1" -> Reply("""{"title":"보고서","contentHandler":{"id":"resource/x-bb-assignment"},
                    "links":[{"rel":"alternate","href":"/ultra/assignment/9"}]}""")
                "$contents/_10_1" -> Reply("""{"contentHandler":{"id":"resource/x-bb-asmt-test-link"},"subtype":"test"}""")
                "$contents/_11_1" -> Reply("""{"subtype":"assignment","links":[{"rel":"alternate","href":"https://other.example/file"}]}""")
                else -> error("Unexpected path")
            }
        }.fetchAll()
        assertEquals(LmsProvider.BLACKBOARD, result.provider)
        assertEquals(listOf("보고서", "실습"), result.assignments.map { it.title })
        val task = result.assignments.first()
        assertEquals("수학", task.courseName)
        assertEquals(result.courses.first().id, task.courseId)
        assertEquals("_17_1", result.courses.first().remoteId)
        assertEquals("_3_1", task.gradeColumnId)
        assertEquals(Instant.parse("2030-01-02T14:59:00Z"), task.dueAt)
        assertEquals(base + "ultra/assignment/9", task.htmlUrl)
        assertEquals(SubmissionState.UNKNOWN, task.submissionState)
        assertNull(result.assignments.last().htmlUrl)
        assertNull(result.assignments.last().dueAt)
        assertEquals(2, result.completeCourseIds.size)
    }

    @Test fun emptyIsSuccessful() = runBlocking {
        val result = api { empty }.fetchAll()
        assertTrue(result.assignments.isEmpty())
        assertTrue(result.failedCourseIds.isEmpty())
        assertEquals(2, result.completeCourseIds.size)
    }

    @Test fun accessDeniedPreservesPreviousDeadlineAndOtherCourses() = runBlocking {
        val result = api { Reply("{}", 403) }.fetchAll()
        val id = result.courses.first().id
        assertEquals(setOf(id), result.failedCourseIds)
        assertEquals(setOf(result.courses.last().id), result.completeCourseIds)
        val now = Instant.parse("2027-01-01T00:00:00Z")
        val old = LmsAssignment(5, id, "수학", "과제", now.plusSeconds(3600))
        val state = SyncState(data = result.copy(assignments = listOf(old))).accept(result, now)
        assertEquals(SyncPhase.PARTIAL, state.phase)
        assertEquals(listOf(old), state.data?.assignments)
        assertEquals(listOf(old), mergeDeadlines(listOf(old), result, now))
    }

    @Test fun incompletePagesCannotRemoveAssignments() = runBlocking {
        for (link in listOf("$columns?offset=2", "$columns?limit=50", "https://other.example$columns")) {
            val result = api { url ->
                if (url.queryParameter("offset") != null) Reply("{}", 503)
                else Reply("""{"results":[$assignment],"paging":{"nextPage":"$link"}}""")
            }.fetchAll()
            assertEquals(setOf(result.courses.first().id), result.failedCourseIds)
            assertTrue(result.assignments.isEmpty())
        }
    }

    @Test fun expiredSessionPropagates() {
        assertThrows(LmsAuthException::class.java) {
            runBlocking { api { Reply("{}", 401) }.fetchAll() }
        }
    }
}
