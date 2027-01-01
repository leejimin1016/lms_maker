package com.together.lmsalert.lms.auth

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * OkHttp 요청 시 WebView에 저장된 쿠키를 동적으로 주입하는 [CookieJar].
 */
class WebViewCookieJar(
    private val cookieStore: PersistentCookieStore,
) : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        // WebView CookieManager를 단일 소스로 사용
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val header = cookieStore.getCookieHeader(url.toString()) ?: return emptyList()
        return header.split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { Cookie.parse(url, it) }
    }
}
