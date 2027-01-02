package com.together.lmsalert.ui

import com.together.lmsalert.lms.model.LmsFeature
import com.together.lmsalert.lms.model.LmsProvider
import com.together.lmsalert.sync.SyncPhase
import com.together.lmsalert.sync.SyncState

internal enum class FeatureStatus(val label: String?) {
    UNSUPPORTED("미지원"), FAILED("조회 실패"), WAITING("—"), EXPIRED("로그인 필요"),
    UNKNOWN("확인 필요"), AVAILABLE(null);

    fun count(value: Int): String = label ?: "${value}개"
}

internal fun SyncState.featureStatus(
    provider: LmsProvider,
    feature: LmsFeature,
    unknownSubmissions: Boolean = false,
): FeatureStatus {
    val result = data
    val hasSubmissions = feature == LmsFeature.SUBMISSIONS && result?.assignments.orEmpty().any {
        it.submissionState != com.together.lmsalert.lms.model.SubmissionState.UNKNOWN || it.submissionDetail != null
    }
    if (!hasSubmissions && feature !in provider.features && !(feature == LmsFeature.PROGRESS && result?.lectures != null)) {
        return FeatureStatus.UNSUPPORTED
    }
    if (phase == SyncPhase.EXPIRED) return FeatureStatus.EXPIRED
    if (phase == SyncPhase.FAILED) return FeatureStatus.FAILED
    if (result == null) return FeatureStatus.WAITING
    val failed = when (feature) {
        LmsFeature.ASSIGNMENTS, LmsFeature.SUBMISSIONS -> result.calendarFailed || result.failedCourseIds.isNotEmpty()
        LmsFeature.NEWS -> result.announcementsFailed
        else -> false
    }
    if (feature == LmsFeature.SUBMISSIONS && result.assignments.any { it.submissionDetail == "제출 상태 조회 실패" })
        return FeatureStatus.FAILED
    if (failed) return FeatureStatus.FAILED
    if (feature == LmsFeature.SUBMISSIONS && unknownSubmissions) return FeatureStatus.UNKNOWN
    return FeatureStatus.AVAILABLE
}
