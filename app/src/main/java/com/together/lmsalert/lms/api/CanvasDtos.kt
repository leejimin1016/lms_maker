package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.NoticeFile
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsCourse
import com.together.lmsalert.lms.model.SubmissionState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class CanvasUserDto(
    val id: Long,
    val name: String? = null,
    @SerialName("login_id") val loginId: String? = null,
    @SerialName("primary_email") val primaryEmail: String? = null,
)

@Serializable
data class CanvasCourseDto(
    val id: Long,
    val name: String? = null,
    @SerialName("course_code") val courseCode: String? = null,
) {
    fun toModel(): LmsCourse = LmsCourse(
        id = id,
        name = name?.takeIf { it.isNotBlank() } ?: "과목 #$id",
        code = courseCode,
    )
}

@Serializable
data class CanvasSubmissionDto(
    @SerialName("workflow_state") val workflowState: String? = null,
    @SerialName("submitted_at") val submittedAt: String? = null,
    val missing: Boolean? = null,
    val score: Double? = null,
) {
    fun toState(): SubmissionState = when {
        submittedAt != null || workflowState in setOf("submitted", "graded", "pending_review") -> SubmissionState.SUBMITTED
        missing == true -> SubmissionState.MISSING
        workflowState == "unsubmitted" -> SubmissionState.PENDING
        else -> SubmissionState.UNKNOWN
    }
}

@Serializable
data class CanvasAssignmentDto(
    val id: Long,
    @SerialName("course_id") val courseId: Long = 0L,
    val name: String? = null,
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val submission: CanvasSubmissionDto? = null,
    @SerialName("points_possible") val maximum: Double? = null,
    @SerialName("assignment_group_id") val groupId: Long? = null,
    @SerialName("quiz_id") val quizId: Long? = null,
    @SerialName("can_submit") val canSubmit: Boolean? = null,
    @SerialName("locked_for_user") val locked: Boolean? = null,
    @SerialName("unlock_at") val unlockAt: String? = null,
    @SerialName("lock_at") val lockAt: String? = null,
) {
    fun toModel(courseName: String): LmsAssignment = LmsAssignment(
        id = id,
        courseId = courseId,
        courseName = courseName,
        title = name?.takeIf { it.isNotBlank() } ?: "과제 #$id",
        dueAt = dueAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        submissionState = submission?.toState() ?: SubmissionState.UNKNOWN,
        examType = com.together.lmsalert.lms.model.examKind(name.orEmpty()) ?: quizId?.let { "퀴즈" },
        canSubmit = if (locked == true) false else canSubmit,
        opensAt = unlockAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        closesAt = lockAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        htmlUrl = htmlUrl,
    )
}

@Serializable
data class CanvasNoticeFileDto(
    val url: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val filename: String? = null,
)

@Serializable
data class CanvasAnnouncementDto(
    val id: Long,
    val title: String? = null,
    val message: String? = null,
    @SerialName("posted_at") val postedAt: String? = null,
    @SerialName("context_code") val contextCode: String? = null,
    val attachments: List<CanvasNoticeFileDto>? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
) {
    fun toModel(courseNameMap: Map<Long, String>): LmsAnnouncement {
        val courseId = contextCode?.removePrefix("course_")?.toLongOrNull() ?: 0L
        return LmsAnnouncement(
            id = id,
            courseId = courseId,
            courseName = courseNameMap[courseId] ?: "공지",
            title = title?.takeIf { it.isNotBlank() } ?: "공지 #$id",
            message = message.orEmpty(),
            attachments = attachments.orEmpty().mapNotNull { file ->
                file.url?.takeIf { it.isNotBlank() }?.let {
                    NoticeFile(file.displayName ?: file.filename ?: "첨부파일", it)
                }
            },
            postedAt = postedAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
            htmlUrl = htmlUrl,
        )
    }
}
