package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.auth.WebViewCookieJar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 현재 [LmsConfig.baseUrl]을 기준으로 Canvas/LearningX API를 호출하는 클라이언트.
 */
class LmsApiClient(
    cookieJar: WebViewCookieJar,
) {
    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .build()

    /**
     * 현재 쿠키 세션이 유효한지 `/api/v1/users/self/profile`로 확인한다.
     */
    suspend fun isSessionValid(): Boolean = withContext(Dispatchers.IO) {
        val base = LmsConfig.baseUrl
        if (base.isBlank()) return@withContext false
        val request = Request.Builder()
            .url("${base}api/v1/users/self/profile")
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        }.getOrDefault(false)
    }

    /**
     * 현재 로그인한 사용자의 활성 과목 JSON 원문을 조회한다.
     */
    suspend fun fetchActiveCoursesRaw(): Result<String> = withContext(Dispatchers.IO) {
        val base = LmsConfig.baseUrl
        val request = Request.Builder()
            .url("${base}api/v1/courses?enrollment_state=active&per_page=50")
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}")
                }
                response.body?.string().orEmpty()
            }
        }
    }
}
