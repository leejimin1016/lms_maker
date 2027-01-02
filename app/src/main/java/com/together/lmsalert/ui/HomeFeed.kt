package com.together.lmsalert.ui

import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.lms.model.SubmissionState
import java.time.ZonedDateTime

internal enum class LateStatus(val label: String) {
    OPEN("지금 제출 가능"), FUTURE("제출 예정"), CLOSED("제출 불가"), UNKNOWN("없음")
}

internal fun LmsAssignment.lateStatus(now: java.time.Instant): LateStatus = when {
    closesAt != null && closesAt <= now -> LateStatus.CLOSED
    opensAt != null && opensAt > now && (closesAt == null || opensAt < closesAt) -> LateStatus.FUTURE
    canSubmit == true -> LateStatus.OPEN
    canSubmit == false -> LateStatus.CLOSED
    else -> LateStatus.UNKNOWN
}

internal class DeadlineGroups(tasks: List<LmsAssignment>, now: ZonedDateTime) {
    private val instant = now.toInstant()
    private val tomorrow = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant()
    private val scheduled = tasks.filter { it.dueAt != null }.sortedBy { it.dueAt }
    val today = scheduled.filter { it.dueAt!! > instant && it.dueAt < tomorrow }
    val upcoming = scheduled.filter { it.dueAt!! >= tomorrow }
    val overdue = scheduled.filter { it.dueAt!! <= instant }.sortedByDescending { it.dueAt }
    val undated = tasks.filter { it.dueAt == null }
    private val late = overdue.groupBy { it.lateStatus(instant) }
    val available = late[LateStatus.OPEN].orEmpty().sortedBy { it.closesAt ?: java.time.Instant.MAX }
    val reopening = late[LateStatus.FUTURE].orEmpty().sortedBy { it.opensAt }
    val secondary = listOf(
        "기한 경과 · 지금 제출 가능" to available,
        "기한 경과 · 제출 예정" to reopening,
        "기한 경과 · 제출 불가" to late[LateStatus.CLOSED].orEmpty(),
        "기한 경과 · 제출 정보 없음" to late[LateStatus.UNKNOWN].orEmpty(),
        "마감 미정" to undated,
    )
    val groups = listOf("오늘 마감" to today, "다가오는 과제" to upcoming) + secondary
    val ordered = groups.flatMap { it.second }
    val size = ordered.size
    val preview = upcoming.take(3)
}

internal class HomeFeed(result: LmsFetchResult?, now: ZonedDateTime) {
    private val all = result?.assignments.orEmpty()
    val completed = all.filter { it.appCompleted }
    private val source = all.filterNot { it.appCompleted }
    val tasks = DeadlineGroups(source.filter {
        it.submissionState == SubmissionState.PENDING || it.submissionState == SubmissionState.MISSING
    }, now)
    val unverified = DeadlineGroups(source.filter { it.submissionState == SubmissionState.UNKNOWN }, now)
    val news = result?.announcements.orEmpty().sortedByDescending { it.postedAt }
    val lectures = result?.lectures?.filterNot { it.completed }?.sortedBy { it.deadline ?: java.time.Instant.MAX }
}
