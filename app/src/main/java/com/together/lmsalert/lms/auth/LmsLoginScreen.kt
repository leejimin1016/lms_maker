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
import androidx.compose.material3.MaterialTheme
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
import kotlinx.coroutines.launch

/**
 * WebView 로그인 화면 위에 '학교 이름을 입력하세요' 한 줄 입력 칸만 배치한 화면.
 * 학교 이름만 입력해도 등록된 LMS URL로 자동 연결된다.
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
    var errorMessage by remember { mutableStateOf<String?>(null) }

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
                onValueChange = {
                    schoolName = it
                    errorMessage = null
                },
                placeholder = { Text("학교 이름을 입력하세요") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val matched = LmsConfig.findSchoolByInput(schoolName)
                    if (matched == null) {
                        errorMessage = "등록되지 않은 학교입니다. LMS 주소를 직접 입력해 주세요."
                        return@Button
                    }
                    scope.launch {
                        val changed = matched.baseUrl != LmsConfig.baseUrl
                        val updated = preferences.saveSchoolProfile(matched.name, matched.baseUrl)
                        if (changed) {
                            sessionManager.logout()
                        }
                        schoolName = updated.name
                        activeLoginUrl = updated.loginUrl
                    }
                },
            ) {
                Text("적용")
            }
        }

        errorMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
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
