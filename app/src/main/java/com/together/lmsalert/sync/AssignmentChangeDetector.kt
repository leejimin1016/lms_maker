package com.together.lmsalert.sync

import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.lms.model.LmsProvider
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class ChangeKind(val label: String) {
    NEW("새 과제"), DEADLINE("마감 변경"), DELETED("과제 삭제")
}

data class AssignmentChange(
    val kind: ChangeKind,
    val before: LmsAssignment?,
    val after: LmsAssignment?,
) {
    fun describe(zone: ZoneId = ZoneId.systemDefault()): String {
        val task = requireNotNull(after ?: before)
        val format = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm").withZone(zone)
        fun deadline(row: LmsAssignment?) = when {
            row == null -> "없음"
            row.dueAt == null -> "마감 미정"
            else -> format.format(row.dueAt)
        }
        return "[${kind.label}] ${task.courseName} · ${task.title}\n${deadline(before)} → ${deadline(after)}"
    }
}

@kotlinx.serialization.Serializable
data class AssignmentHistory(
    val unconfirmedAssignments: List<LmsAssignment> = emptyList(),
    val awaitingFirstCourses: Set<Long> = emptySet(),
    val awaitingFirstCalendar: Boolean = false,
)

internal object AssignmentChangeDetector {
    data class Comparison(val history: AssignmentHistory, val changes: List<AssignmentChange>)

    fun compare(previous: SyncState, fresh: LmsFetchResult, merged: LmsFetchResult): Comparison {
        val old = previous.data?.takeIf { it.accountId == fresh.accountId && it.provider == fresh.provider }
        val history = if (old == null) AssignmentHistory() else previous.history
        // eClass derives its numeric ID from link text, which can include the deadline.
        fun key(task: LmsAssignment): Pair<Long, String> {
            val url = task.htmlUrl
            val id = if (fresh.provider == LmsProvider.ECLASS && !url.isNullOrBlank()) url else task.id.toString()
            return task.courseId to id
        }
        val before = (history.unconfirmedAssignments + old?.assignments.orEmpty()).associateBy(::key)
        val observed = fresh.assignments.filterNot {
            fresh.calendarFailed || it.courseId in fresh.failedCourseIds
        }.associateBy(::key)
        val changes = mutableListOf<AssignmentChange>()
        val retained = mutableListOf<LmsAssignment>()
        if (old != null && !history.awaitingFirstCalendar) {
            for ((id, task) in observed) {
                val prior = before[id]
                if (task.courseId in history.awaitingFirstCourses) continue
                if (prior == null) changes += AssignmentChange(ChangeKind.NEW, null, task)
                else if (prior.dueAt != task.dueAt) changes += AssignmentChange(ChangeKind.DEADLINE, prior, task)
            }
        }
        val visible = merged.assignments.mapTo(mutableSetOf(), ::key)
        for ((id, task) in before) {
            if (id in observed) continue
            val complete = !fresh.calendarFailed && task.courseId !in fresh.failedCourseIds &&
                (fresh.completeCalendar || task.courseId in fresh.completeCourseIds)
            if (complete) changes += AssignmentChange(ChangeKind.DELETED, task, null)
            else if (id !in visible) retained += task
        }
        val waiting = fresh.failedCourseIds.filterTo(mutableSetOf()) { course ->
            old == null || course in history.awaitingFirstCourses ||
                (old.courses.none { it.id == course } && course !in old.completeCourseIds &&
                    before.keys.none { it.first == course })
        }
        return Comparison(AssignmentHistory(
            unconfirmedAssignments = retained,
            awaitingFirstCourses = waiting,
            awaitingFirstCalendar = fresh.calendarFailed && (old == null || history.awaitingFirstCalendar),
        ), changes)
    }
}
