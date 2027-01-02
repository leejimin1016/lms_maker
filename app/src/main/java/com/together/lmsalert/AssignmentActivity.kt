package com.together.lmsalert

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.together.lmsalert.lms.LmsConfig

class AssignmentActivity : ComponentActivity() {
    companion object {
        private const val URL = "assignment_url"

        internal fun intentFor(context: Context, url: String?) =
            Intent(context, AssignmentActivity::class.java).putExtra(URL, url)

        internal fun notificationIntent(context: Context, key: String) =
            Intent(context, AssignmentActivity::class.java).apply {
                // Intent identity includes data, unlike extras. Never take a URL from notification data.
                data = Uri.Builder().scheme("lms-task").authority("deadline").appendPath(key).build()
            }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as LmsAlertApp).container
        val school = LmsConfig.baseUrl
        val raw = if (intent.data != null) {
            intent.data?.lastPathSegment?.let { container.deadlineScheduler.assignmentUrl(it) }
        } else intent.getStringExtra(URL)
        val target = assignmentLink(school, raw)
        setContent {
            MaterialTheme {
                var page by remember { mutableStateOf<String?>(null) }
                var message by remember { mutableStateOf<String?>(null) }
                var request by remember { mutableIntStateOf(0) }
                var browser by remember { mutableStateOf<WebView?>(null) }
                val login = {
                    message = null
                    page = LmsConfig.loginUrl
                }
                LaunchedEffect(request) {
                    if (target == null) {
                        message = "과제 링크가 없거나 더 이상 유효하지 않아요. 학교 LMS에서 확인해 주세요."
                    } else {
                        val valid = runCatching { container.sessionManager.isLoggedIn() }.getOrDefault(false)
                        if (page != null) return@LaunchedEffect
                        if (valid) page = target
                        else message = "로그인 상태를 확인할 수 없어요. 연결을 확인하거나 다시 로그인해 주세요."
                    }
                }
                BackHandler {
                    val view = browser
                    if (view != null && view.canGoBack()) view.goBack() else finish()
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { finish() }) { Text("닫기") }
                            if (target != null) {
                                TextButton(onClick = {
                                    container.sessionManager.saveCurrentSession()
                                    message = null
                                    page = null
                                    request++
                                }) { Text("과제 다시 열기") }
                            }
                            TextButton(onClick = login) { Text("재로그인") }
                        }
                        val url = page
                        val notice = message
                        when {
                            notice != null -> Column(Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text(notice)
                                Button(onClick = { message = null; page = school }) { Text("학교 LMS 열기") }
                            }
                            url == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                            else -> key(url) {
                                if (url == LmsConfig.loginUrl && target != null) {
                                    Text("로그인 후 위의 ‘과제 다시 열기’를 눌러 주세요.", Modifier.padding(12.dp))
                                }
                                AndroidView(
                                    modifier = Modifier.fillMaxSize(),
                                    factory = { context ->
                                        WebView(context).apply {
                                            browser = this
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            settings.allowFileAccess = false
                                            settings.allowContentAccess = false
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldOverrideUrlLoading(
                                                    view: WebView, request: WebResourceRequest,
                                                ): Boolean = request.url.scheme != "https"

                                                override fun onReceivedHttpError(
                                                    view: WebView, request: WebResourceRequest,
                                                    response: android.webkit.WebResourceResponse,
                                                ) {
                                                    if (request.isForMainFrame && view === browser) {
                                                        message = when (response.statusCode) {
                                                            401, 403 -> "과제를 볼 권한이 없어요. 학교 계정으로 다시 로그인해 주세요."
                                                            404 -> "과제 원문을 찾을 수 없어요."
                                                            else -> "학교 LMS에서 페이지를 열 수 없어요."
                                                        }
                                                    }
                                                }

                                                override fun onReceivedError(
                                                    view: WebView, request: WebResourceRequest, error: WebResourceError,
                                                ) {
                                                    if (request.isForMainFrame && view === browser) {
                                                        message = "페이지를 열 수 없어요. 연결을 확인하고 다시 시도해 주세요."
                                                    }
                                                }
                                            }
                                            loadUrl(url)
                                        }
                                    },
                                    onReset = null,
                                    onRelease = { view ->
                                        if (browser === view) browser = null
                                        view.destroy()
                                    },
                                    update = {},
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
