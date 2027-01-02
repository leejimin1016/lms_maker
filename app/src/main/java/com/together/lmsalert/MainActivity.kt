package com.together.lmsalert

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.together.lmsalert.lms.auth.LmsLoginScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.together.lmsalert.ui.AppScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = (application as LmsAlertApp).container

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val scope = rememberCoroutineScope()
                    var loggedIn by remember { mutableStateOf(false) }
                    var showLogin by remember { mutableStateOf(false) }
                    val syncState by container.repository.state.collectAsStateWithLifecycle()
                    var syncInterval by remember { mutableStateOf(container.preferences.syncInterval) }
                    var reminderTimes by remember { mutableStateOf(container.preferences.reminderTimes) }
                    var personalEvents by remember { mutableStateOf(container.personalEventStore.loadAll()) }

                    val syncNow: () -> Unit = { scope.launch { container.repository.refresh() } }

                    val permissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission(),
                    ) { /* 사용자가 허용/거부한 결과를 시스템이 기억함 */ }

                    LaunchedEffect(Unit) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        loggedIn = container.sessionManager.restoreSession()
                        if (loggedIn) {
                            syncNow()
                        }
                    }

                    if (showLogin) {
                        BackHandler { showLogin = false }
                        LmsLoginScreen(
                            preferences = container.preferences,
                            sessionManager = container.sessionManager,
                            onLoginSuccess = {
                                if (showLogin) {
                                    showLogin = false
                                    scope.launch {
                                        container.repository.reset()
                                        loggedIn = true
                                        container.repository.refresh()
                                    }
                                }
                            },
                        )
                    } else {
                        AppScreen(
                            loggedIn = loggedIn,
                            syncState = syncState,
                            syncInterval = syncInterval,
                            onSyncIntervalChange = { selected ->
                                syncInterval = selected
                                container.preferences.syncInterval = selected
                                container.syncScheduler.schedule(selected)
                            },
                            reminderTimes = reminderTimes,
                            onReminderTimesChange = { selected ->
                                reminderTimes = selected
                                container.preferences.reminderTimes = selected
                                scope.launch {
                                    runCatching { container.deadlineScheduler.settingsChanged() }
                                        .onFailure {
                                            android.widget.Toast.makeText(this@MainActivity, "알림 변경 실패 · 다시 동기화해 주세요.", android.widget.Toast.LENGTH_LONG).show()
                                        }
                                }
                            },
                            personalEvents = personalEvents,
                            onAddPersonalEvent = { event ->
                                personalEvents = container.personalEventStore.add(event)
                                container.deadlineScheduler.schedulePersonalEvent(event)
                            },
                            onRefresh = { if (loggedIn) syncNow() else showLogin = true },
                            onOpenLogin = { showLogin = true },
                            onLogout = {
                                scope.launch {
                                    container.sessionManager.logout()
                                    loggedIn = false
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
