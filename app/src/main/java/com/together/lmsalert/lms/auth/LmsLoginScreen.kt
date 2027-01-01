package com.together.lmsalert.lms.auth

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.together.lmsalert.AppPreferences
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.normalizeBaseUrl
import kotlinx.coroutines.launch

/**
 * 학교 이름/LMS 주소 입력 칸을 기존 번호(아이디) 입력 칸 위에 배치한 로그인 화면.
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
    var schoolUrl by remember { mutableStateOf(preferences.schoolBaseUrl) }
    var studentId by remember { mutableStateOf(preferences.loginId) }
    var activeLoginUrl by remember { mutableStateOf(LmsConfig.loginUrl) }
    var statusMessage by remember { mutableStateOf("학교 이름과 주소를 확인한 뒤 로그인하세요.") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "LMS 학교 연동 로그인",
            style = MaterialTheme.typography.titleLarge,
        )

        // 기존 번호 입력칸 위에 배치된 학교 이름 / LMS 주소 입력 영역
        OutlinedTextField(
            value = schoolName,
            onValueChange = { schoolName = it },
            label = { Text("학교 이름") },
            placeholder = { Text("예: 한양대학교 ERICA") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = schoolUrl,
            onValueChange = { schoolUrl = it },
            label = { Text("LMS 주소 (URL)") },
            placeholder = { Text("예: https://learning.hanyang.ac.kr/") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // 기존 학번/번호 입력 칸
        OutlinedTextField(
            value = studentId,
            onValueChange = {
                studentId = it
                preferences.loginId = it
            },
            label = { Text("학번 / 번호 (아이디)") },
            placeholder = { Text("로그인에 사용할 번호 입력") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    val normalized = normalizeBaseUrl(schoolUrl)
                    if (normalized.isBlank()) {
                        statusMessage = "LMS 주소를 입력해 주세요."
                        return@Button
                    }
                    scope.launch {
                        val changed = normalized != LmsConfig.baseUrl
                        val updated = preferences.saveSchoolProfile(schoolName, normalized)
                        if (changed) {
                            sessionManager.logout()
                        }
                        activeLoginUrl = updated.loginUrl
                        statusMessage = "${updated.name} 로그인 페이지를 불러옵니다."
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("학교 적용 · 열기")
            }

            OutlinedButton(
                onClick = {
                    schoolName = LmsConfig.defaultSchool.name
                    schoolUrl = LmsConfig.defaultSchool.baseUrl
                    scope.launch {
                        sessionManager.logout()
                        val updated = preferences.saveSchoolProfile(schoolName, schoolUrl)
                        activeLoginUrl = updated.loginUrl
                        statusMessage = "한양대학교 ERICA 기본 설정으로 되돌렸습니다."
                    }
                },
            ) {
                Text("기본값")
            }
        }

        Text(
            text = statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(4.dp))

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
                                statusMessage = "${LmsConfig.currentSchool.name} 로그인 완료"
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
