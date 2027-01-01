package com.together.lmsalert.lms

/**
 * 학교별 LMS 연동 정보.
 *
 * @property name 화면에 표시할 학교 이름
 * @property baseUrl Canvas/LearningX LMS 기본 URL (끝에 `/` 포함)
 * @property loginUrl 로그인 페이지 URL
 */
data class SchoolProfile(
    val name: String,
    val baseUrl: String,
    val loginUrl: String = "${normalizeBaseUrl(baseUrl)}login",
)

/**
 * 선택된 학교에 따라 동적으로 LMS URL을 제공하는 설정 객체.
 */
object LmsConfig {
    val defaultSchool = SchoolProfile(
        name = "한양대학교 ERICA",
        baseUrl = "https://learning.hanyang.ac.kr/",
        loginUrl = "https://learning.hanyang.ac.kr/login",
    )

    val presets: List<SchoolProfile> = listOf(
        defaultSchool,
        SchoolProfile(name = "직접 입력", baseUrl = ""),
    )

    @Volatile
    var currentSchool: SchoolProfile = defaultSchool
        private set

    val baseUrl: String
        get() = currentSchool.baseUrl

    val loginUrl: String
        get() = currentSchool.loginUrl

    /**
     * 현재 활성화된 학교 프로필을 갱신한다.
     */
    fun updateSchool(school: SchoolProfile) {
        val normalized = normalizeBaseUrl(school.baseUrl)
        currentSchool = school.copy(
            name = school.name.trim().ifEmpty { defaultSchool.name },
            baseUrl = normalized,
            loginUrl = school.loginUrl.trim().ifEmpty { "${normalized}login" },
        )
    }
}

/**
 * 입력받은 URL을 `https://.../` 형태로 정규화한다.
 */
fun normalizeBaseUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        trimmed
    } else {
        "https://$trimmed"
    }
    return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
}
