package com.together.lmsalert

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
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
import com.together.lmsalert.lms.auth.LmsLoginScreen
import com.together.lmsalert.lms.model.LmsFetchResult
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    HOME("과제"),
    NOTICES("공지"),
    SETTINGS("설정"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = (application as LmsAlertApp).container

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val scope = rememberCoroutineScope()
                    var loggedIn by remember { mutableStateOf(false) }
                    var checked by remember { mutableStateOf(false) }
                    var activeTab by remember { mutableStateOf(AppTab.HOME) }
                    var fetchResult by remember { mutableStateOf<LmsFetchResult?>(null) }
                    var loading by remember { mutableStateOf(false) }

                    LaunchedEffect(Unit) {
                        loggedIn = container.sessionManager.isLoggedIn()
                        checked = true
                    }

                    LaunchedEffect(loggedIn) {
                        if (loggedIn) {
                            loading = true
                            fetchResult = runCatching { container.apiClient.fetchAll() }.getOrNull()
                            loading = false
                        }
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
                            preferences = container.preferences,
                            sessionManager = container.sessionManager,
                            onLoginSuccess = { loggedIn = true },
                        )
                    } else {
                        Scaffold(
                            bottomBar = {
                                NavigationBar {
                                    AppTab.entries.forEach { tab ->
                                        NavigationBarItem(
                                            selected = activeTab == tab,
                                            onClick = { activeTab = tab },
                                            icon = { Text(tab.label.take(1)) },
                                            label = { Text(tab.label) },
                                        )
                                    }
                                }
                            },
                        ) { padding ->
                            when (activeTab) {
                                AppTab.HOME -> {
                                    val assignments = fetchResult?.assignments.orEmpty()
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(padding)
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        item {
                                            Text(
                                                text = "${LmsConfig.currentSchool.name} 과제",
                                                style = MaterialTheme.typography.titleLarge,
                                            )
                                        }
                                        if (loading) {
                                            item { Text("과제를 불러오는 중...") }
                                        } else if (assignments.isEmpty()) {
                                            item { Text("표시할 과제가 없습니다.") }
                                        } else {
                                            items(assignments, key = { it.id }) { item ->
                                                Card(modifier = Modifier.fillMaxWidth()) {
                                                    Column(modifier = Modifier.padding(12.dp)) {
                                                        Text(item.courseName, style = MaterialTheme.typography.labelMedium)
                                                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                                                        item.dueAt?.let {
                                                            Text("마감: $it", style = MaterialTheme.typography.bodySmall)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                AppTab.NOTICES -> {
                                    val announcements = fetchResult?.announcements.orEmpty()
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(padding)
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        item {
                                            Text(
                                                text = "${LmsConfig.currentSchool.name} 공지",
                                                style = MaterialTheme.typography.titleLarge,
                                            )
                                        }
                                        if (announcements.isEmpty()) {
                                            item { Text("표시할 공지가 없습니다.") }
                                        } else {
                                            items(announcements, key = { it.id }) { notice ->
                                                Card(modifier = Modifier.fillMaxWidth()) {
                                                    Column(modifier = Modifier.padding(12.dp)) {
                                                        Text(notice.courseName, style = MaterialTheme.typography.labelMedium)
                                                        Text(notice.title, style = MaterialTheme.typography.titleMedium)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                AppTab.SETTINGS -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(padding)
                                            .padding(24.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = LmsConfig.currentSchool.name,
                                            style = MaterialTheme.typography.headlineSmall,
                                        )
                                        Text(
                                            text = LmsConfig.baseUrl,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        fetchResult?.userName?.let {
                                            Text("사용자: $it")
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    loading = true
                                                    fetchResult = runCatching { container.apiClient.fetchAll() }.getOrNull()
                                                    loading = false
                                                }
                                            },
                                        ) {
                                            Text("새로고침")
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    container.sessionManager.logout()
                                                    fetchResult = null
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
        }
    }
}
