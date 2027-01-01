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
        SchoolProfile(name = "성균관대학교", baseUrl = "https://canvas.skku.edu/"),
        SchoolProfile(name = "경희대학교", baseUrl = "https://e-campus.khu.ac.kr/"),
        SchoolProfile(name = "중앙대학교", baseUrl = "https://eclass3.cau.ac.kr/"),
        SchoolProfile(name = "고려대학교", baseUrl = "https://lms.korea.ac.kr/"),
        SchoolProfile(name = "연세대학교", baseUrl = "https://ys.learnus.org/"),
        SchoolProfile(name = "서울대학교", baseUrl = "https://myetl.snu.ac.kr/"),
        SchoolProfile(name = "건국대학교", baseUrl = "https://ecampus.konkuk.ac.kr/"),
        SchoolProfile(name = "동국대학교", baseUrl = "https://eclass.dongguk.edu/"),
        SchoolProfile(name = "인하대학교", baseUrl = "https://learn.inha.ac.kr/"),
        SchoolProfile(name = "아주대학교", baseUrl = "https://eclass2.ajou.ac.kr/"),
        SchoolProfile(name = "숭실대학교", baseUrl = "https://lms.ssu.ac.kr/"),
        SchoolProfile(name = "국민대학교", baseUrl = "https://ecampus.kookmin.ac.kr/"),
        SchoolProfile(name = "세종대학교", baseUrl = "https://ecampus.sejong.ac.kr/"),
        SchoolProfile(name = "한국외국어대학교", baseUrl = "https://eclass.hufs.ac.kr/"),
        SchoolProfile(name = "홍익대학교", baseUrl = "https://cn.hongik.ac.kr/"),
        SchoolProfile(name = "서울시립대학교", baseUrl = "https://uclass.uos.ac.kr/"),
        SchoolProfile(name = "이화여자대학교", baseUrl = "https://cyber.ewha.ac.kr/"),
        SchoolProfile(name = "숙명여자대학교", baseUrl = "https://snowboard.sookmyung.ac.kr/"),
        SchoolProfile(name = "단국대학교", baseUrl = "https://lms.dankook.ac.kr/"),
        SchoolProfile(name = "부산대학교", baseUrl = "https://plato.pusan.ac.kr/"),
        SchoolProfile(name = "경북대학교", baseUrl = "https://lms.knu.ac.kr/"),
        SchoolProfile(name = "전남대학교", baseUrl = "https://sel.jnu.ac.kr/"),
        SchoolProfile(name = "충남대학교", baseUrl = "https://cyber.cnu.ac.kr/"),
    )

    private val keywordAliases: List<Pair<List<String>, SchoolProfile>> = presets.map { profile ->
        val shortName = profile.name
            .replace("대학교", "")
            .replace("여자", "")
            .replace("ERICA", "")
            .trim()
        val keys = buildList {
            add(profile.name.lowercase().replace(" ", ""))
            add(shortName.lowercase().replace(" ", ""))
            add("${shortName}대".lowercase().replace(" ", ""))
            if (profile == defaultSchool) {
                add("에리카")
                add("erica")
                add("한양대")
                add("한양")
            }
        }
        keys to profile
    }

    @Volatile
    var currentSchool: SchoolProfile = defaultSchool
        private set

    val baseUrl: String
        get() = currentSchool.baseUrl

    val loginUrl: String
        get() = currentSchool.loginUrl

    /**
     * 학교 이름(또는 도메인)으로 [SchoolProfile]을 자동 탐색한다.
     */
    fun findSchoolByInput(input: String): SchoolProfile? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.contains(".")) {
            val url = normalizeBaseUrl(trimmed)
            return SchoolProfile(name = trimmed, baseUrl = url)
        }
        val normalized = trimmed.lowercase().replace(" ", "")
        return keywordAliases.firstOrNull { (keys, _) ->
            keys.any { key -> normalized == key || normalized.contains(key) || key.contains(normalized) }
        }?.second
    }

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
