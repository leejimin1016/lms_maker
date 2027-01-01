package com.together.lmsalert.lms.auth

import android.content.Context
import android.webkit.CookieManager

/**
 * 학교 도메인별 WebView 쿠키 문자열을 영속 저장/복원한다.
 */
class PersistentCookieStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 현재 WebView의 쿠키를 지정한 [url] 키로 저장한다.
     */
    fun saveFromWebView(url: String) {
        val cookie = CookieManager.getInstance().getCookie(url) ?: return
        prefs.edit().putString(keyFor(url), cookie).apply()
    }

    /**
     * 저장된 쿠키를 WebView에 복원한다.
     */
    fun restoreToWebView(url: String) {
        val saved = prefs.getString(keyFor(url), null) ?: return
        val manager = CookieManager.getInstance()
        saved.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            manager.setCookie(url, part)
        }
        manager.flush()
    }

    /**
     * 특정 학교 URL의 저장된 쿠키를 반환한다.
     */
    fun getCookieHeader(url: String): String? {
        return CookieManager.getInstance().getCookie(url)
            ?: prefs.getString(keyFor(url), null)
    }

    /**
     * 모든 저장 쿠키를 삭제한다.
     */
    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun keyFor(url: String): String = "cookie_${url.trimEnd('/')}"

    companion object {
        private const val PREFS_NAME = "lms_cookie_store"
    }
}
