package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.auth.WebViewCookieJar
import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsCourse
import com.together.lmsalert.lms.model.LmsFetchResult

/**
 * 학교별 LMS 백엔드 연동을 통일하는 어댑터 인터페이스.
 * UX 계층은 이 인터페이스와 공통 도메인 모델만 사용하므로 학교가 추가되어도 화면 변경이 필요 없다.
 */
interface LmsApiAdapter {
    suspend fun isSessionValid(): Boolean
    suspend fun fetchCurrentUser(): CanvasUserDto
    suspend fun fetchActiveCourses(): List<LmsCourse>
    suspend fun fetchAssignments(course: LmsCourse): List<LmsAssignment>
    suspend fun fetchAnnouncements(courses: List<LmsCourse>): List<LmsAnnouncement>
    suspend fun fetchAll(): LmsFetchResult
}

/**
 * 현재 선택된 학교(`LmsConfig.currentSchool`)에 맞는 [LmsApiAdapter]를 반환하는 팩토리.
 * 비-Canvas 학교 지원 시 이 곳에만 해당 어댑터를 등록한다.
 */
object LmsAdapterFactory {
    private val coursemosHosts = setOf(
        "ys.learnus.org",
        "eclass.dongguk.edu",
        "learn.inha.ac.kr",
        "ecampus.kookmin.ac.kr",
        "ecampus.sejong.ac.kr",
        "uclass.uos.ac.kr",
        "cyber.ewha.ac.kr",
        "snowboard.sookmyung.ac.kr",
        "plato.pusan.ac.kr",
        "ecampus.smu.ac.kr",
        "lms.duksung.ac.kr",
        "lms.jbnu.ac.kr",
        "eruri.kangwon.ac.kr",
        "learn.hansung.ac.kr",
        "cyber.inu.ac.kr",
        "cyber.gachon.ac.kr",
        "lms.kyonggi.ac.kr",
        "slms.sungshin.ac.kr",
        "cn2.hongik.ac.kr",
        "lms.chungbuk.ac.kr",
        "coursemos.kr",
    )

    private val blackboardHosts = setOf(
        "kulms.korea.ac.kr",
        "lms.korea.ac.kr",
    )

    private val genericWebHosts = setOf(
        "e-campus.khu.ac.kr",
        "ecampus.konkuk.ac.kr",
        "eclass.hufs.ac.kr",
        "eclass.sogang.ac.kr",
        "eclass.seoultech.ac.kr",
        "lms.mju.ac.kr",
        "cyber.swu.ac.kr",
        "eclass.dongduk.ac.kr",
        "lms.gnu.ac.kr",
        "clms.dankook.ac.kr",
        "apps.jnu.ac.kr",
        "dcs-lcms.cnu.ac.kr",
        "e-cyber.catholic.ac.kr",
        "skuniv.koer.kr",
        "lms.suwings.syu.ac.kr",
        "jnuclass.jejunu.ac.kr",
    )

    fun create(cookieJar: WebViewCookieJar): LmsApiAdapter {
        val baseUrl = LmsConfig.currentSchool.baseUrl
        return when {
            coursemosHosts.any { baseUrl.contains(it, ignoreCase = true) } -> CoursemosAdapter(cookieJar)
            blackboardHosts.any { baseUrl.contains(it, ignoreCase = true) } -> BlackboardAdapter(cookieJar)
            genericWebHosts.any { baseUrl.contains(it, ignoreCase = true) } -> EclassAdapter(cookieJar)
            else -> LmsApiClient(cookieJar)
        }
    }
}
