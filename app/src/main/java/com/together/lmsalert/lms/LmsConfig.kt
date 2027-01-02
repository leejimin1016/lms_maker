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
    val loginUrl: String = if (normalizeBaseUrl(baseUrl).equals("https://sel.jnu.ac.kr/", true))
        "https://sel.jnu.ac.kr/login.php" else "${normalizeBaseUrl(baseUrl)}login",
)

/**
 * 선택된 학교에 따라 동적으로 LMS URL을 제공하는 설정 객체.
 */
object LmsConfig {
    val defaultSchool = SchoolProfile(
        name = "한양대학교",
        baseUrl = "https://learning.hanyang.ac.kr/",
        loginUrl = "https://learning.hanyang.ac.kr/login",
    )

    val presets: List<SchoolProfile> = listOf(
        defaultSchool,
        SchoolProfile(name = "성균관대학교", baseUrl = "https://canvas.skku.edu/"),
        SchoolProfile(name = "경희대학교", baseUrl = "https://e-campus.khu.ac.kr/"),
        SchoolProfile(name = "중앙대학교", baseUrl = "https://eclass3.cau.ac.kr/"),
        SchoolProfile(name = "고려대학교", baseUrl = "https://kulms.korea.ac.kr/"),
        SchoolProfile(name = "연세대학교", baseUrl = "https://ys.learnus.org/"),
        SchoolProfile(name = "서울대학교", baseUrl = "https://myetl.snu.ac.kr/"),
        SchoolProfile(name = "건국대학교", baseUrl = "https://ecampus.konkuk.ac.kr/"),
        SchoolProfile(name = "동국대학교", baseUrl = "https://eclass.dongguk.edu/"),
        SchoolProfile(name = "인하대학교", baseUrl = "https://learn.inha.ac.kr/"),
        SchoolProfile(name = "아주대학교", baseUrl = "https://eclass2.ajou.ac.kr/"),
        SchoolProfile(name = "숭실대학교", baseUrl = "https://canvas.ssu.ac.kr/"),
        SchoolProfile(name = "국민대학교", baseUrl = "https://ecampus.kookmin.ac.kr/"),
        SchoolProfile(name = "세종대학교", baseUrl = "https://ecampus.sejong.ac.kr/"),
        SchoolProfile(name = "한국외국어대학교", baseUrl = "https://eclass.hufs.ac.kr/"),
        SchoolProfile(name = "홍익대학교", baseUrl = "https://cn2.hongik.ac.kr/"),
        SchoolProfile(name = "서울시립대학교", baseUrl = "https://uclass.uos.ac.kr/"),
        SchoolProfile(name = "이화여자대학교", baseUrl = "https://cyber.ewha.ac.kr/"),
        SchoolProfile(name = "숙명여자대학교", baseUrl = "https://snowboard.sookmyung.ac.kr/"),
        SchoolProfile(name = "단국대학교", baseUrl = "https://clms.dankook.ac.kr/"),
        SchoolProfile(name = "부산대학교", baseUrl = "https://plato.pusan.ac.kr/"),
        SchoolProfile(name = "경북대학교", baseUrl = "https://lms.knu.ac.kr/"),
        SchoolProfile(name = "전남대학교", baseUrl = "https://sel.jnu.ac.kr/"),
        SchoolProfile(name = "충남대학교", baseUrl = "https://dcs-lcms.cnu.ac.kr/"),
        // 추가: 서성한 · 국숭세단+과기 · 광명상가+여대 · 지거국 · 한서삼/인가경
        SchoolProfile(name = "서강대학교", baseUrl = "https://eclass.sogang.ac.kr/"),
        SchoolProfile(name = "서울과학기술대학교", baseUrl = "https://eclass.seoultech.ac.kr/"),
        SchoolProfile(name = "성신여자대학교", baseUrl = "https://slms.sungshin.ac.kr/"),
        SchoolProfile(name = "광운대학교", baseUrl = "https://canvas.kw.ac.kr/"),
        SchoolProfile(name = "명지대학교", baseUrl = "https://lms.mju.ac.kr/"),
        SchoolProfile(name = "상명대학교", baseUrl = "https://ecampus.smu.ac.kr/"),
        SchoolProfile(name = "가톨릭대학교", baseUrl = "https://e-cyber.catholic.ac.kr/"),
        SchoolProfile(name = "서울여자대학교", baseUrl = "https://cyber.swu.ac.kr/"),
        SchoolProfile(name = "동덕여자대학교", baseUrl = "https://eclass.dongduk.ac.kr/"),
        SchoolProfile(name = "덕성여자대학교", baseUrl = "https://lms.duksung.ac.kr/"),
        SchoolProfile(name = "전북대학교", baseUrl = "https://lms.jbnu.ac.kr/"),
        SchoolProfile(name = "충북대학교", baseUrl = "https://lms.chungbuk.ac.kr/"),
        SchoolProfile(name = "강원대학교", baseUrl = "https://eruri.kangwon.ac.kr/"),
        SchoolProfile(name = "경상국립대학교", baseUrl = "https://lms.gnu.ac.kr/"),
        SchoolProfile(name = "한성대학교", baseUrl = "https://learn.hansung.ac.kr/"),
        SchoolProfile(name = "서경대학교", baseUrl = "https://skuniv.koer.kr/"),
        SchoolProfile(name = "삼육대학교", baseUrl = "https://lms.suwings.syu.ac.kr/"),
        SchoolProfile(name = "인천대학교", baseUrl = "https://cyber.inu.ac.kr/"),
        SchoolProfile(name = "가천대학교", baseUrl = "https://cyber.gachon.ac.kr/"),
        SchoolProfile(name = "경기대학교", baseUrl = "https://lms.kyonggi.ac.kr/"),
        SchoolProfile(name = "제주대학교", baseUrl = "https://jnuclass.jejunu.ac.kr/"),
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
        if (normalized.length < 2) return null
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
