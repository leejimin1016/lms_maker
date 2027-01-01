package com.together.lmsalert.lms.auth

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.together.lmsalert.AppPreferences
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.normalizeBaseUrl
import kotlinx.coroutines.launch

/**
 * WebView 로그인 화면 위에 '학교 이름을 입력하세요' 한 줄 입력 칸만 배치한 화면.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LmsLoginScreen(
    preferences: AppPreferences,
    sessionManager: LmsSessionManager,
    onLoginSuccess: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var schoolName by remember { mutableStateOf(preferences.schoolName) }
    var activeLoginUrl by remember { mutableStateOf(LmsConfig.loginUrl) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = schoolName,
                onValueChange = { schoolName = it },
                placeholder = { Text("학교 이름을 입력하세요") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val input = schoolName.trim()
                    if (input.isEmpty()) return@Button
                    val targetUrl = resolveSchoolBaseUrl(input)
                    scope.launch {
                        val changed = targetUrl != LmsConfig.baseUrl
                        val updated = preferences.saveSchoolProfile(input, targetUrl)
                        if (changed) {
                            sessionManager.logout()
                        }
                        activeLoginUrl = updated.loginUrl
                    }
                },
            ) {
                Text("적용")
            }
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            sessionManager.saveCurrentSession()
                            if (url != null && url.startsWith(LmsConfig.baseUrl) && !url.contains("/login")) {
                                onLoginSuccess()
                            }
                        }
                    }
                    loadUrl(activeLoginUrl)
                }
            },
            update = { webView ->
                if (webView.url != activeLoginUrl && activeLoginUrl.isNotBlank()) {
                    webView.loadUrl(activeLoginUrl)
                }
            },
        )
    }
}

private fun resolveSchoolBaseUrl(input: String): String {
    val trimmed = input.trim()
    return when {
        trimmed.contains(".") -> normalizeBaseUrl(trimmed)
        trimmed.contains("한양") -> LmsConfig.defaultSchool.baseUrl
        else -> LmsConfig.baseUrl
    }
}
