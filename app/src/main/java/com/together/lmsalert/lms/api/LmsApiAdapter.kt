package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsCourse
import com.together.lmsalert.lms.model.LmsFetchResult

/**
 * 학교별 LMS 백엔드 연동을 통일하는 어댑터 인터페이스.
 * UX 계층은 이 인터페이스와 공통 도메인 모델만 사용하므로 학교가 추가되어도 화면 변경이 필요 없다.
 */
interface LmsApiAdapter {
    val provider: com.together.lmsalert.lms.model.LmsProvider
    suspend fun isSessionValid(): Boolean
    suspend fun fetchCurrentUser(): CanvasUserDto
    suspend fun fetchActiveCourses(): List<LmsCourse>
    suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment>
    suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement>
    suspend fun fetchAll(): LmsFetchResult
}
