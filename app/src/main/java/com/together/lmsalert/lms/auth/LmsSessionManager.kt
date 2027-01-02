package com.together.lmsalert.lms.auth

import android.webkit.CookieManager
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.api.LmsApiAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 학교별 쿠키 세션 복원, 로그인 상태 확인, 로그아웃을 담당한다.
 */
class LmsSessionManager(
    private val cookieStore: PersistentCookieStore,
    private val clearSessionData: suspend () -> Unit,
    private val apiClientProvider: () -> LmsApiAdapter,
) {
    /**
     * 저장된 쿠키를 복원하고 현재 학교 LMS 세션이 유효한지 반환한다.
     */
    fun restoreSession(): Boolean {
        val base = LmsConfig.baseUrl
        if (base.isBlank() || cookieStore.getCookieHeader(base).isNullOrBlank()) return false
        cookieStore.restoreToWebView(base)
        return true
    }

    suspend fun isLoggedIn(): Boolean {
        val baseUrl = LmsConfig.baseUrl
        if (baseUrl.isBlank()) return false
        cookieStore.restoreToWebView(baseUrl)
        return apiClientProvider().isSessionValid()
    }

    /**
     * WebView 로그인 완료 후 쿠키를 영속 저장한다.
     */
    fun saveCurrentSession(newLogin: Boolean = false) {
        val baseUrl = LmsConfig.baseUrl
        if (baseUrl.isNotBlank()) {
            cookieStore.saveFromWebView(baseUrl, newLogin)
        }
    }

    /**
     * 학교 변경 시 기존 쿠키와 WebView 세션을 모두 초기화한다.
     */
    suspend fun logout() = withContext(Dispatchers.Main) {
        cookieStore.clear()
        val manager = CookieManager.getInstance()
        manager.removeAllCookies(null)
        manager.flush()
        clearSessionData()
    }
}
