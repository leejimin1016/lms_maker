package com.together.lmsalert.ui

import com.together.lmsalert.lms.model.*
import com.together.lmsalert.notification.plansFor
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CourseFilterTest {
    private val result = LmsFetchResult(
        userName = "학생",
        courses = listOf(LmsCourse(1, "수학"), LmsCourse(2, "영어")),
        assignments = listOf(1L, 2L).map {
            LmsAssignment(1, it, "과목", "과제", Instant.parse("2030-01-01T00:00:00Z"))
        },
        announcements = listOf(LmsAnnouncement(1, 1, "수학", "공지", "내용")),
        lectures = listOf(HomeLecture("영어", "1주차", 20, false, null)),
    )
    private val catalog = CourseCatalog(result)

    @Test fun storageIsScopedBySchoolAndAccount() {
        val key = hiddenCourseKey("school-a", 1)
        assertNotEquals(key, hiddenCourseKey("school-b", 1))
        assertNotEquals(key, hiddenCourseKey("school-a", 2))
        assertNotEquals(key, hiddenCourseKey("school-a", null))
        assertEquals(SESSION_COURSES, hiddenCourseKey("school-a", 0))
    }

    @Test fun sameSelectionAppliesAcrossLists() {
        val filtered = catalog.visible(result, CourseFilter(selected = 2))
        assertEquals(2L, filtered.assignments.single().courseId)
        assertTrue(filtered.announcements.isEmpty())
        assertEquals("영어", filtered.lectures?.single()?.courseName)
    }

    @Test fun hidingSelectionResetsItAndRestoringShowsAll() {
        val hidden = CourseFilter(selected = 1).toggleHidden(1)
        assertNull(hidden.selected)
        assertEquals(2L, catalog.visible(result, hidden).assignments.single().courseId)
        assertSame(result, catalog.visible(result, hidden.toggleHidden(1)))
    }

    @Test fun hidingAllDoesNotChangeReminderInputsOrCatalog() {
        val before = plansFor("account", result.assignments, setOf("1시간 전"))
        val filtered = catalog.visible(result, CourseFilter(hidden = setOf(1L, 2L)))
        assertTrue(filtered.assignments.isEmpty())
        assertEquals(2, catalog.options.size)
        assertEquals(2, before.size)
        assertEquals(before, plansFor("account", result.assignments, setOf("1시간 전")))
        assertSame(result, catalog.visible(result, CourseFilter()))
    }

    @Test fun duplicateNamesAndUnclassifiedItemsStaySeparate() {
        val data = result.copy(courses = listOf(LmsCourse(1, "영어"), LmsCourse(2, "영어")))
        val courses = CourseCatalog(data)
        assertNotEquals(courses.options[1L], courses.options[2L])
        assertEquals("과목 미분류", courses.options[0L])
        assertEquals(1, courses.visible(data, CourseFilter(selected = 0)).lectures?.size)
        assertTrue(courses.visible(data, CourseFilter(selected = 1)).lectures.orEmpty().isEmpty())
    }
}
