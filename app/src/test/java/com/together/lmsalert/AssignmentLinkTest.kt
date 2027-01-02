package com.together.lmsalert

import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.notification.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class AssignmentLinkTest {
    private val school = "https://lms.example.edu/campus/"
    private val scope = deadlineScope(school, "user1")
    private val url = school + "course/1/task/7?view=full#submit"
    private val task = LmsAssignment(7, 1, "과목", "과제", Instant.parse("2030-01-01T00:00:00Z"), htmlUrl = url)

    @Test fun resolvesSchoolLinksWithoutLosingParameters() {
        assertEquals(url, assignmentLink(school, url))
        assertEquals(url, assignmentLink(school, "course/1/task/7?view=full#submit"))
        assertEquals(url, assignmentLink(school, "/campus/course/1/task/7?view=full#submit"))
    }

    @Test fun missingMalformedAndOffCampusLinksDoNotOpen() {
        for (link in listOf(null, "", " ", "#", "bad url", "javascript:void(0)",
            "http://lms.example.edu/7", "//other.example/7", "https://lms.example.edu.other.example/",
            "https://other.example@lms.example.edu/7", "https://lms.example.edu:8443/7")) {
            assertNull(link, assignmentLink(school, link))
        }
    }

    @Test fun notificationUsesLatestMatchingLinkAndCannotCrossAccounts() {
        val key = plansFor(scope, listOf(task), setOf("10분 전")).single().assignmentKey
        val other = task.copy(courseId = 2, htmlUrl = school + "other")
        val updated = task.copy(htmlUrl = school + "updated")
        val rows = listOf(other, updated)
        assertEquals(updated.htmlUrl, resolveAssignment(scope, rows, key))
        assertNull(resolveAssignment(scope, emptyList(), key))
        assertNull(resolveAssignment(deadlineScope(school, "user2"), rows, key))
        assertNull(resolveAssignment(deadlineScope("other", "user1"), rows, key))
        assertNull(resolveAssignment(scope, listOf(other), key))
    }
}
