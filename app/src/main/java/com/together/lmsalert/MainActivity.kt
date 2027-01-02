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
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.ui.AppScreen
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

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
                    var fetchResult by remember { mutableStateOf<LmsFetchResult?>(null) }
                    var syncStatus by remember { mutableStateOf<String?>(null) }
                    var lastSyncedText by remember { mutableStateOf("아직 없음") }
                    var syncInterval by remember { mutableStateOf(container.preferences.syncInterval) }
                    var reminderTimes by remember { mutableStateOf(container.preferences.reminderTimes) }
                    var personalEvents by remember { mutableStateOf(container.personalEventStore.loadAll()) }

                    val syncNow: () -> Unit = {
                        scope.launch {
                            if (syncStatus == "동기화 중…") return@launch
                            syncStatus = "동기화 중…"
                            val result = runCatching { container.apiClient.fetchAll() }.getOrNull()
                            syncStatus = if (result == null) "동기화 실패 · 연결을 확인하고 다시 시도해 주세요." else null
                            if (result != null) {
                                fetchResult = result
                                container.deadlineScheduler.scheduleAll(result.assignments, reminderTimes)
                                lastSyncedText = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                            }
                        }
                    }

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
                        loggedIn = container.sessionManager.isLoggedIn()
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
                                loggedIn = true
                                showLogin = false
                                syncNow()
                            },
                        )
                    } else {
                        AppScreen(
                            loggedIn = loggedIn,
                            fetchResult = fetchResult,
                            lastSyncedText = lastSyncedText,
                            syncStatus = syncStatus,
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
                                fetchResult?.assignments?.let { list ->
                                    container.deadlineScheduler.scheduleAll(list, selected)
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
                                    container.deadlineScheduler.scheduleAll(emptyList(), emptySet())
                                    loggedIn = false
                                    fetchResult = null
                                    lastSyncedText = "아직 없음"
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
