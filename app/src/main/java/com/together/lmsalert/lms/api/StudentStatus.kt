package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.model.*
import org.jsoup.Jsoup
import java.time.Instant

internal fun LmsAssignment.studentStatus(raw: String?): LmsAssignment {
    val label = raw?.trim()?.lowercase()?.replace(Regex("\\s+"), " ").orEmpty()
    val status = when (label) {
        "submitted", "submitted for grading", "제출 완료", "제출완료", "제출됨", "채점 대기", "채점 완료", "최종 제출", "재제출 완료" -> SubmissionState.SUBMITTED
        "missing", "미제출 (기한 경과)", "제출 누락" -> SubmissionState.MISSING
        "draft", "draft (not submitted)", "임시 저장", "임시저장", "미제출", "제출하지 않음", "제출한 것이 없습니다", "no submission", "not submitted", "new" ->
            if (dueAt?.isBefore(Instant.now()) == true) SubmissionState.MISSING else SubmissionState.PENDING
        else -> SubmissionState.UNKNOWN
    }
    return copy(submissionState = status, submissionDetail = when {
        status == SubmissionState.UNKNOWN -> "제출 상태 미제공"
        label.contains("draft") || label.contains("임시") -> "임시 저장"
        else -> label
    })
}

internal fun LmsAssignment.statusFromPage(html: String?): LmsAssignment {
    if (html == null) return copy(submissionDetail = "제출 상태 조회 실패")
    val doc = Jsoup.parse(html)
    if (doc.selectFirst("input[type=password]") != null) throw LmsAuthException("로그인이 필요합니다.")
    val cell = doc.selectFirst("[data-submission-status], .submissionstatussubmitted, .submissionstatusdraft, .submissionstatusnew, .submission-status")
    val explicit = cell?.attr("data-submission-status")?.ifBlank { cell.text() }
    val row = doc.select("tr").firstOrNull {
        it.children().firstOrNull()?.text()?.trim()?.lowercase() in setOf("제출 상태", "제출상태", "제출 여부", "submission status")
    }
    return studentStatus(explicit ?: row?.children()?.getOrNull(1)?.text())
}

internal fun LmsAssignment.attempts(statuses: List<String>): LmsAssignment {
    val sent = statuses.count { it in setOf("NeedsGrading", "Completed", "NeedsGradingAgain", "InProgressAgain") }
    return when {
        sent > 0 -> copy(submissionState = SubmissionState.SUBMITTED, submissionDetail = when {
            "InProgressAgain" in statuses || "InProgress" in statuses -> "제출 완료 · 재제출 작성 중"
            sent > 1 || "NeedsGradingAgain" in statuses -> "재제출 완료"
            "NeedsGrading" in statuses -> "채점 대기"
            else -> "제출 완료"
        })
        "InProgress" in statuses -> studentStatus("임시 저장")
        statuses.isEmpty() || statuses.all { it == "NotAttempted" } -> studentStatus("미제출")
        else -> studentStatus(null)
    }
}
