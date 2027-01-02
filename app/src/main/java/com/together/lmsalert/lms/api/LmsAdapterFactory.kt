package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.together.lmsalert.lms.model.LmsProvider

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
        "dcs-lcms.cnu.ac.kr",
        "e-cyber.catholic.ac.kr",
        "skuniv.koer.kr",
        "lms.suwings.syu.ac.kr",
        "jnuclass.jejunu.ac.kr",
    )

    fun providerFor(baseUrl: String): LmsProvider {
        val url = baseUrl.toHttpUrlOrNull() ?: return LmsProvider.WEB
        val host = url.host
        fun matches(hosts: Set<String>) = hosts.any { host == it || host.endsWith(".$it") }
        return when {
            host == JnuPages.root.host -> if (url == JnuPages.root) LmsProvider.JNU else LmsProvider.WEB
            matches(coursemosHosts) -> LmsProvider.COURSEMOS
            matches(blackboardHosts) -> LmsProvider.BLACKBOARD
            matches(genericWebHosts) -> LmsProvider.ECLASS
            // Preserve support for manually entered Canvas-compatible schools.
            else -> LmsProvider.CANVAS
        }
    }

    fun create(cookieJar: CookieJar): LmsApiAdapter = when (providerFor(LmsConfig.baseUrl)) {
        LmsProvider.COURSEMOS -> CoursemosAdapter(cookieJar)
        LmsProvider.BLACKBOARD -> BlackboardAdapter(cookieJar)
        LmsProvider.ECLASS -> EclassAdapter(cookieJar)
        LmsProvider.JNU, LmsProvider.WEB -> GenericWebLmsAdapter(cookieJar)
        LmsProvider.CANVAS -> LmsApiClient(cookieJar)
    }
}
