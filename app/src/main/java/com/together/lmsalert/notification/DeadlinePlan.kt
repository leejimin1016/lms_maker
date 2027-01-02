package com.together.lmsalert.notification

import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.lms.model.SubmissionState
import java.time.Duration
import java.time.Instant
import java.util.UUID

internal fun deadlineScope(school: String, account: String): String =
    UUID.nameUUIDFromBytes("$school\u0000$account".toByteArray()).toString()

internal fun mergeDeadlines(
    previous: List<LmsAssignment>,
    result: LmsFetchResult?,
    now: Instant,
): List<LmsAssignment> {
    val retained = previous.filterNot {
        result?.completeCalendar == true || result?.completeCourseIds?.contains(it.courseId) == true
    }
    // Apply tombstones (submitted or no longer dated) before filtering.
    return (retained + result?.assignments.orEmpty())
        .associateBy { it.courseId to it.id }.values
        .filter { it.submissionState != SubmissionState.SUBMITTED && it.dueAt?.isAfter(now) == true }
}

internal fun assignmentKey(scope: String, task: LmsAssignment): String =
    "$scope/${task.courseId}/${task.id}"

internal fun LmsFetchResult.withCompletions(scope: String, completed: Set<String>): LmsFetchResult =
    copy(assignments = assignments.map { task ->
        val done = assignmentKey(scope, task) in completed
        if (done == task.appCompleted) task else task.copy(appCompleted = done)
    })

internal fun resolveAssignment(scope: String, tasks: List<LmsAssignment>, key: String): String? =
    tasks.firstOrNull { assignmentKey(scope, it) == key }?.htmlUrl

internal data class DeadlinePlan(
    val assignmentKey: String,
    val name: String,
    val trigger: Instant,
    val due: Instant,
    val title: String,
    val content: String,
) {
    val token = "plan-v2:" + UUID.nameUUIDFromBytes(
        "$name\u0000$trigger\u0000$title\u0000$content".toByteArray()
    )
}

internal fun plansFor(
    scope: String,
    tasks: List<LmsAssignment>,
    labels: Set<String>,
    completed: Set<String> = emptySet(),
): List<DeadlinePlan> {
    val timings = labels.mapNotNull { ReminderTiming.fromLabel(it) }
    return tasks.flatMap { task ->
        if (assignmentKey(scope, task) in completed || task.submissionState == SubmissionState.SUBMITTED)
            return@flatMap emptyList()
        val due = task.dueAt ?: return@flatMap emptyList()
        timings.map { timing ->
            DeadlinePlan(
                assignmentKey(scope, task),
                "deadline_${scope}_${task.courseId}_${task.id}_${timing.name}",
                due.minus(Duration.ofMinutes(timing.minutesBefore)),
                due,
                "${task.courseName} · ${timing.label}",
                task.title,
            )
        }
    }
}

internal data class DeadlineChanges(val cancel: List<UUID>, val enqueue: List<DeadlinePlan>)

internal fun reconcile(
    active: Map<UUID, String?>,
    desired: List<DeadlinePlan>,
    now: Instant,
): DeadlineChanges {
    val wanted = desired.associateBy { it.token }
    val kept = mutableSetOf<String>()
    val cancel = active.filterValues { it == null || it !in wanted || !kept.add(it) }.keys.toList()
    // Keep a valid delayed job even if Android deferred it past its trigger.
    return DeadlineChanges(cancel, desired.filter { it.trigger > now && it.token !in kept })
}

/**
 * 마감 알림 시점 라벨과 분 단위 오프셋 매핑.
 */
enum class ReminderTiming(val label: String, val minutesBefore: Long) {
    D1("1일 전", 1440L),
    H12("12시간 전", 720L),
    H6("6시간 전", 360L),
    H3("3시간 전", 180L),
    H1("1시간 전", 60L),
    M30("30분 전", 30L),
    M10("10분 전", 10L);

    companion object {
        fun fromLabel(label: String): ReminderTiming? =
            entries.firstOrNull { it.label == label }
    }
}
