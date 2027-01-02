package com.together.lmsalert.ui

import com.together.lmsalert.lms.model.LmsFetchResult

internal const val SESSION_COURSES = "hidden_courses_session"

internal fun hiddenCourseKey(school: String, accountId: Long?): String =
    if (accountId == null || accountId == 0L) SESSION_COURSES else "hidden_courses|$school|$accountId"

internal data class CourseFilter(
    val selected: Long? = null,
    val hidden: Set<Long> = emptySet(),
) {
    fun toggleHidden(id: Long) = if (id in hidden) copy(hidden = hidden - id)
        else copy(selected = selected?.takeUnless { it == id }, hidden = hidden + id)

    fun includes(id: Long) = id !in hidden && (selected == null || selected == id)
}

internal class CourseCatalog(result: LmsFetchResult?) {
    private val byName = result?.courses.orEmpty().groupBy { it.name }
    private fun courseId(id: Long, name: String) =
        if (id != 0L) id else byName[name]?.singleOrNull()?.id ?: 0L

    val options = buildMap<Long, String> {
        fun add(id: Long, name: String) {
            val key = courseId(id, name)
            putIfAbsent(key, if (key == 0L) "과목 미분류" else name)
        }
        result?.courses?.forEach {
            val duplicate = byName[it.name].orEmpty().size > 1
            put(it.id, if (duplicate) "${it.name} · ${it.code ?: it.id}" else it.name)
        }
        result?.assignments?.forEach { add(it.courseId, it.courseName) }
        result?.announcements?.forEach { add(it.courseId, it.courseName) }
        result?.lectures?.forEach { add(it.courseId, it.courseName) }
    }

    fun visible(result: LmsFetchResult, filter: CourseFilter): LmsFetchResult {
        if (filter.selected == null && filter.hidden.isEmpty()) return result
        return result.copy(
            assignments = result.assignments.filter { filter.includes(courseId(it.courseId, it.courseName)) },
            announcements = result.announcements.filter { filter.includes(courseId(it.courseId, it.courseName)) },
            lectures = result.lectures?.filter { filter.includes(courseId(it.courseId, it.courseName)) },
        )
    }
}
