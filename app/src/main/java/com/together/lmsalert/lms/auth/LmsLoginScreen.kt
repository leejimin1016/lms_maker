package com.together.lmsalert.lms.auth

import android.annotation.SuppressLint
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.together.lmsalert.lms.SchoolProfile
import com.together.lmsalert.lms.api.LmsAdapterFactory
import kotlinx.coroutines.launch

/**
 * 2단계 '적용' 흐름을 지원하는 로그인 화면.
 * 1) 학교 이름 약칭 입력 후 '적용' → 정식 학교 이름으로 자동 완성
 * 2) 같은 정식 이름으로 한 번 더 '적용' → 해당 학교 WebView 로그인 화면을 Column 영역 안에 맞춰 표시
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LmsLoginScreen(
    preferences: AppPreferences,
    sessionManager: LmsSessionManager,
    onLoginSuccess: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var schoolName by remember { mutableStateOf("") }
    var matchedSchool by remember { mutableStateOf<SchoolProfile?>(null) }
    var activeLoginUrl by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf("학교 이름을 입력한 뒤 '적용'을 눌러주세요.") }
    var isError by remember { mutableStateOf(false) }

    val loginUrl = activeLoginUrl
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp),
        verticalArrangement = if (loginUrl.isNullOrBlank()) Arrangement.Center else Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = schoolName,
                onValueChange = {
                    schoolName = it
                    if (matchedSchool?.name != it.trim()) {
                        matchedSchool = null
                    }
                    isError = false
                },
                placeholder = { Text("학교 이름을 입력하세요") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val currentInput = schoolName.trim()
                    if (!currentInput.contains(".") && currentInput.replace(" ", "").length < 2) {
                        matchedSchool = null
                        isError = true
                        statusMessage = "학교 이름은 2글자 이상 입력해 주세요. (예: 한양, 인하, 인천)"
                        return@Button
                    }
                    val found = LmsConfig.findSchoolByInput(currentInput)
                    if (found == null) {
                        matchedSchool = null
                        isError = true
                        statusMessage = "등록되지 않은 학교입니다. LMS 도메인을 직접 입력해 주세요."
                        return@Button
                    }

                    // 1단계: 약칭/부분 입력 → 정식 학교 이름으로 자동 완성
                    if (matchedSchool?.name != found.name || currentInput != found.name) {
                        schoolName = found.name
                        matchedSchool = found
                        isError = false
                        statusMessage = "'${found.name}' 확인됨. 한 번 더 '적용'을 누르면 로그인 화면이 열립니다."
                        return@Button
                    }

                    // 2단계: 확인된 학교로 세션 초기화 후 WebView 로그인 열기
                    scope.launch {
                        val changed = found.baseUrl != LmsConfig.baseUrl
                        if (changed) {
                            sessionManager.logout()
                        }
                        val updated = preferences.saveSchoolProfile(found.name, found.baseUrl)
                        isError = false
                        statusMessage = "${updated.name} 로그인 화면"
                        activeLoginUrl = updated.loginUrl
                    }
                },
            ) {
                Text("적용")
            }
        }

        Text(
            text = statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )

        matchedSchool?.takeIf { loginUrl.isNullOrBlank() }?.let { school ->
            val provider = LmsAdapterFactory.providerFor(school.baseUrl)
            val available = provider.features.joinToString(", ") { it.label }.ifEmpty { "없음" }
            val unavailable = provider.webOnly.joinToString(", ") { it.label }
            Text(
                text = "${provider.label} 연동 항목 · $available\n앱 미지원 · $unavailable\n미지원 항목은 학교 LMS에서 확인해 주세요.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        if (loginUrl.isNullOrBlank()) {
            Text(
                text = "학교를 선택하고 '적용'을 두 번 누르면\n해당 학교 로그인 화면이 여기에 표시됩니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        } else {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                val signedIn = url != null && url.startsWith(LmsConfig.baseUrl) && !url.contains("/login")
                                sessionManager.saveCurrentSession(newLogin = signedIn)
                                if (signedIn) {
                                    onLoginSuccess()
                                }
                            }
                        }
                        loadUrl(loginUrl)
                    }
                },
                update = { webView ->
                    if (webView.url != loginUrl) {
                        webView.loadUrl(loginUrl)
                    }
                },
            )
        }
    }
}
