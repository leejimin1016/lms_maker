package com.together.lmsalert.lms.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant

/**
 * [java.time.Instant]를 ISO-8601 문자열로 직렬화/역직렬화하는 Serializer.
 */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("java.time.Instant", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Instant) {
        encoder.encodeString(value.toString())
    }

    override fun deserialize(decoder: Decoder): Instant {
        return Instant.parse(decoder.decodeString())
    }
}

/**
 * 과제 제출 상태.
 */
@Serializable
enum class SubmissionState {
    SUBMITTED,
    PENDING,
    MISSING,
    UNKNOWN,
}

/**
 * 과목 정보 도메인 모델.
 */
@Serializable
data class LmsCourse(
    val id: Long,
    val name: String,
    val code: String? = null,
    val remoteId: String? = null,
)

/**
 * 과제 정보 도메인 모델.
 */
@Serializable
data class LmsAssignment(
    val id: Long,
    val courseId: Long,
    val courseName: String,
    val title: String,
    @Serializable(with = InstantSerializer::class)
    val dueAt: Instant? = null,
    val submissionState: SubmissionState = SubmissionState.UNKNOWN,
    val htmlUrl: String? = null,
    val canSubmit: Boolean? = null,
    @Serializable(with = InstantSerializer::class)
    val opensAt: Instant? = null,
    @Serializable(with = InstantSerializer::class)
    val closesAt: Instant? = null,
    val gradeColumnId: String? = null,
    @kotlinx.serialization.Transient val appCompleted: Boolean = false,
    val submissionDetail: String? = null,
    val examType: String? = null,
    val location: String? = null,
)

/**
 * 공지사항 도메인 모델.
 */
@Serializable
data class LmsAnnouncement(
    val id: Long,
    val courseId: Long,
    val courseName: String,
    val title: String,
    val message: String,
    @Serializable(with = InstantSerializer::class)
    val postedAt: Instant? = null,
    val htmlUrl: String? = null,
    val attachments: List<NoticeFile> = emptyList(),
)

@Serializable
data class NoticeFile(
    val name: String,
    val url: String,
)

/**
 * LMS 동기화 1회 조회 결과.
 */
@Serializable
data class LmsFetchResult(
    val userName: String?,
    val courses: List<LmsCourse>,
    val assignments: List<LmsAssignment>,
    val announcements: List<LmsAnnouncement>,
    val provider: LmsProvider = LmsProvider.CANVAS,
    // null means the LMS does not supply progress. An empty list means no lectures.
    val lectures: List<HomeLecture>? = null,
    val accountId: Long? = null,
    // Only these course lists are complete enough to infer deletion by absence.
    val completeCourseIds: Set<Long> = emptySet(),
    val completeCalendar: Boolean = false,
    val failedCourseIds: Set<Long> = emptySet(),
    val calendarFailed: Boolean = false,
    val announcementsFailed: Boolean = false,
    val meetings: List<ClassMeeting>? = null,
    val materials: List<StudyFile>? = null,
    val grades: List<GradeItem>? = null,
    val exams: List<LmsAssignment> = emptyList(),
    val unavailable: Set<String> = emptySet(),
)

@Serializable
data class HomeLecture(
    val courseName: String,
    val week: String,
    val percent: Int?,
    val completed: Boolean,
    val url: String?,
    val courseId: Long = 0L,
    val attendance: String? = null,
    @Serializable(with = InstantSerializer::class) val deadline: Instant? = null,
    val activityId: String = "",
)

@Serializable
data class ClassMeeting(val courseId: Long, val day: Int, val start: String, val end: String,
    val room: String = "", val date: String? = null)

@Serializable
data class StudyFile(val courseId: Long, val course: String, val name: String, val url: String, val source: String)

@Serializable
data class GradeItem(val courseId: Long, val name: String, val score: Double?, val maximum: Double?,
    val group: String, val weight: Double?, val groupId: String = group)

fun examKind(title: String): String? = when {
    Regex("중간(고사|시험|평가)|midterm", RegexOption.IGNORE_CASE).containsMatchIn(title) -> "중간고사"
    Regex("기말(고사|시험|평가)|final exam", RegexOption.IGNORE_CASE).containsMatchIn(title) -> "기말고사"
    Regex("퀴즈|quiz", RegexOption.IGNORE_CASE).containsMatchIn(title) -> "퀴즈"
    title.contains("시험") -> "시험"
    else -> null
}

fun LmsFetchResult.calendarRows(): List<LmsAssignment> {
    val remaining = exams.toMutableList()
    val rows = assignments.map { task ->
        val exam = remaining.firstOrNull {
            task.courseId == it.courseId && (task.id == it.id ||
                (it.htmlUrl != null && task.htmlUrl == it.htmlUrl) ||
                (task.title.trim() == it.title.trim() &&
                    (task.dueAt == it.dueAt || (examKind(task.title) != null &&
                        assignments.count { other -> other.courseId == task.courseId && other.title == task.title } == 1))))
        }
        if (exam == null) task else {
            remaining.remove(exam)
            task.copy(examType = exam.examType, location = exam.location ?: task.location,
                dueAt = exam.dueAt ?: task.dueAt, htmlUrl = task.htmlUrl ?: exam.htmlUrl)
        }
    }
    return rows + remaining
}
