package com.together.lmsalert.sync

import com.together.lmsalert.lms.model.LmsFetchResult
import java.time.Instant

enum class SyncPhase { IDLE, OFFLINE, RUNNING, SUCCESS, PARTIAL, FAILED, EXPIRED }

data class SyncState(
    val phase: SyncPhase = SyncPhase.IDLE,
    val data: LmsFetchResult? = null,
    val lastSuccess: Instant? = null,
    val seenNotices: Set<String>? = null,
    val history: AssignmentHistory = AssignmentHistory(),
) {
    val message: String? get() = when (phase) {
        SyncPhase.IDLE -> null
        SyncPhase.OFFLINE -> if (data == null) "오프라인 · 저장된 조회 결과가 없어요. 연결되면 자동으로 조회해요."
            else "오프라인 · 저장된 내용을 표시하고 있어요. 연결되면 자동으로 갱신해요."
        SyncPhase.RUNNING -> "동기화 중…"
        SyncPhase.SUCCESS -> "동기화 완료"
        SyncPhase.EXPIRED -> "로그인이 만료됐어요. 다시 로그인해 주세요."
        SyncPhase.FAILED -> "동기화 실패 · 연결 상태를 확인하고 다시 시도해 주세요."
        SyncPhase.PARTIAL -> {
            val result = checkNotNull(data)
            val missing = buildList {
                if (result.calendarFailed) add("과제 전체")
                addAll(result.courses.filter { it.id in result.failedCourseIds }.map { it.name + " 과제" })
                if (result.announcementsFailed) add("공지")
            }
            "일부 조회 실패 · " + missing.joinToString(", ") + "\n이전에 받은 자료가 있으면 그대로 표시해요."
        }
    }

    fun accept(fresh: LmsFetchResult, at: Instant): SyncState {
        val partial = fresh.failedCourseIds.isNotEmpty() || fresh.calendarFailed || fresh.announcementsFailed
        if (!partial) return SyncState(SyncPhase.SUCCESS, fresh, at)
        val old = data?.takeIf { it.provider == fresh.provider && it.accountId == fresh.accountId }
        val merged = fresh.copy(
            assignments = if (fresh.calendarFailed) old?.assignments.orEmpty()
                else fresh.assignments + old?.assignments.orEmpty().filter { it.courseId in fresh.failedCourseIds },
            announcements = if (fresh.announcementsFailed) old?.announcements.orEmpty() else fresh.announcements,
        )
        return SyncState(SyncPhase.PARTIAL, merged, if (old != null) lastSuccess else null)
    }
}
