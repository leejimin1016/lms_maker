package com.together.lmsalert

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.api.LmsApiClient
import com.together.lmsalert.lms.auth.LmsLoginScreen
import com.together.lmsalert.lms.auth.LmsSessionManager
import com.together.lmsalert.lms.auth.PersistentCookieStore
import com.together.lmsalert.lms.auth.WebViewCookieJar
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val preferences = AppPreferences(applicationContext)
        LmsConfig.updateSchool(preferences.loadSchoolProfile())

        val cookieStore = PersistentCookieStore(applicationContext)
        val cookieJar = WebViewCookieJar(cookieStore)
        val apiClient = LmsApiClient(cookieJar)
        val sessionManager = LmsSessionManager(cookieStore, apiClient)

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val scope = rememberCoroutineScope()
                    var loggedIn by remember { mutableStateOf(false) }
                    var checked by remember { mutableStateOf(false) }

                    LaunchedEffect(Unit) {
                        loggedIn = sessionManager.isLoggedIn()
                        checked = true
                    }

                    if (!checked) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("세션 확인 중...")
                        }
                    } else if (!loggedIn) {
                        LmsLoginScreen(
                            preferences = preferences,
                            sessionManager = sessionManager,
                            onLoginSuccess = { loggedIn = true },
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "${LmsConfig.currentSchool.name} 연동됨",
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            Text(
                                text = LmsConfig.baseUrl,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Button(
                                onClick = {
                                    scope.launch {
                                        sessionManager.logout()
                                        loggedIn = false
                                    }
                                },
                            ) {
                                Text("학교 변경 / 로그아웃")
                            }
                        }
                    }
                }
            }
        }
    }
}
