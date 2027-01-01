package com.together.lmsalert.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.together.lmsalert.calendar.PersonalEvent
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.ui.theme.AppBackground
import com.together.lmsalert.ui.theme.CardSurface
import com.together.lmsalert.ui.theme.NavIndicator
import com.together.lmsalert.ui.theme.PrimaryBlue
import com.together.lmsalert.ui.theme.PrimaryBlueLight
import com.together.lmsalert.ui.theme.SuccessGreen
import com.together.lmsalert.ui.theme.TextPrimary
import com.together.lmsalert.ui.theme.TextSecondary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

enum class AppTab(val label: String, val icon: ImageVector) {
    HOME("홈", Icons.Filled.Home),
    CALENDAR("캘린더", Icons.Filled.CalendarMonth),
    SETTINGS("설정", Icons.Filled.Settings),
}

@Composable
fun AppScreen(
    loggedIn: Boolean,
    fetchResult: LmsFetchResult?,
    lastSyncedText: String,
    syncInterval: String,
    onSyncIntervalChange: (String) -> Unit,
    reminderTimes: Set<String>,
    onReminderTimesChange: (Set<String>) -> Unit,
    personalEvents: List<PersonalEvent>,
    onAddPersonalEvent: (PersonalEvent) -> Unit,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    var activeTab by remember { mutableStateOf(AppTab.HOME) }

    Scaffold(
        containerColor = AppBackground,
        bottomBar = {
            NavigationBar(containerColor = CardSurface) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = {
                            Text(
                                text = tab.label,
                                fontWeight = if (activeTab == tab) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TextPrimary,
                            selectedTextColor = PrimaryBlue,
                            indicatorColor = NavIndicator,
                            unselectedIconColor = Color(0xFF4B5563),
                            unselectedTextColor = Color(0xFF4B5563),
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (activeTab) {
                AppTab.HOME -> HomeScreen(
                    loggedIn = loggedIn,
                    fetchResult = fetchResult,
                    lastSyncedText = lastSyncedText,
                    onRefresh = onRefresh,
                    onOpenLogin = onOpenLogin,
                )
                AppTab.CALENDAR -> CalendarScreen(
                    personalEvents = personalEvents,
                    assignments = fetchResult?.assignments.orEmpty(),
                    onAddEvent = onAddPersonalEvent,
                )
                AppTab.SETTINGS -> SettingsScreen(
                    loggedIn = loggedIn,
                    schoolName = LmsConfig.currentSchool.name,
                    syncInterval = syncInterval,
                    onSyncIntervalChange = onSyncIntervalChange,
                    reminderTimes = reminderTimes,
                    onReminderTimesChange = onReminderTimesChange,
                    onOpenLogin = onOpenLogin,
                    onLogout = onLogout,
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(
    loggedIn: Boolean,
    fetchResult: LmsFetchResult?,
    lastSyncedText: String,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val assignments = remember(fetchResult) {
        fetchResult?.assignments.orEmpty().sortedByDescending { it.dueAt }
    }
    val announcements = remember(fetchResult) {
        fetchResult?.announcements.orEmpty().sortedByDescending { it.postedAt }
    }
    var showAllAssignmentsSheet by remember { mutableStateOf(false) }
    var showAllAnnouncementsSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
    ) {
        Text("안녕하세요", fontSize = 14.sp, color = TextSecondary)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "오늘의 과제",
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextPrimary,
        )

        Spacer(Modifier.height(16.dp))

        // 파란색 그라데이션 요약 카드
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(listOf(PrimaryBlue, PrimaryBlueLight)),
                )
                .padding(20.dp),
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "마감이 다가오는 과제",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${assignments.size}개",
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "동기화",
                            tint = Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.28f))
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "마지막 동기화 $lastSyncedText",
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // 미제출 과제 섹션
        SectionHeader(title = "미제출 과제", actionText = "더보기", onAction = { showAllAssignmentsSheet = true })
        Spacer(Modifier.height(10.dp))

        if (assignments.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = SuccessGreen,
                        modifier = Modifier.size(36.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "등록된 과제가 없어요",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (loggedIn) {
                            "${LmsConfig.currentSchool.name} 과제를 불러왔습니다."
                        } else {
                            "LMS에 로그인하면 과제가 여기에 표시됩니다."
                        },
                        fontSize = 14.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    if (!loggedIn) {
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onOpenLogin) {
                            Text(
                                text = "LMS 로그인",
                                color = PrimaryBlue,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                assignments.forEach { assignment ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardSurface),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(assignment.courseName, fontSize = 12.sp, color = TextSecondary)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                assignment.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                            )
                            assignment.dueAt?.let {
                                Spacer(Modifier.height(4.dp))
                                Text("마감: $it", fontSize = 12.sp, color = PrimaryBlue)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // 과목 공지 섹션
        SectionHeader(title = "과목 공지", actionText = "더보기", onAction = { showAllAnnouncementsSheet = true })
        Spacer(Modifier.height(10.dp))

        if (announcements.isEmpty()) {
            Text(
                text = "등록된 공지가 없어요. 아래로 당겨 최신 정보를 가져오세요.",
                fontSize = 14.sp,
                color = TextSecondary,
                lineHeight = 20.sp,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                announcements.forEach { notice ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardSurface),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(notice.courseName, fontSize = 12.sp, color = TextSecondary)
                            Spacer(Modifier.height(4.dp))
                            Text(notice.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        }
                    }
                }
            }
        }
    }
    if (showAllAssignmentsSheet) {
        AllAssignmentsSheet(
            assignments = assignments,
            onDismiss = { showAllAssignmentsSheet = false },
        )
    }

    if (showAllAnnouncementsSheet) {
        AllAnnouncementsSheet(
            announcements = announcements,
            onDismiss = { showAllAnnouncementsSheet = false },
        )
    }
}

@Composable
private fun SectionHeader(title: String, actionText: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextPrimary,
        )
        Text(
            text = actionText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = PrimaryBlue,
            modifier = Modifier.clickable { onAction() },
        )
    }
}

@Composable
private fun CalendarScreen(
    personalEvents: List<PersonalEvent>,
    assignments: List<LmsAssignment>,
    onAddEvent: (PersonalEvent) -> Unit,
) {
    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var showAddDialog by remember { mutableStateOf(false) }

    val zoneId = remember { ZoneId.systemDefault() }
    val selectedEvents = personalEvents.filter { it.includesDate(selectedDate) }
    val selectedAssignments = assignments.filter { a ->
        a.dueAt?.atZone(zoneId)?.toLocalDate() == selectedDate
    }
    val totalCount = selectedEvents.size + selectedAssignments.size
    val dayOfWeekLabel = selectedDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
        ) {
            Text(
                text = "캘린더",
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary,
            )

            Spacer(Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { currentMonth = currentMonth.minusMonths(1) }) {
                                Icon(Icons.Filled.ChevronLeft, contentDescription = "이전 달")
                            }
                            Text(
                                text = "${currentMonth.year}년 ${currentMonth.monthValue}월",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                            )
                        }
                        IconButton(onClick = { currentMonth = currentMonth.plusMonths(1) }) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "다음 달")
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val weekdays = listOf("일", "월", "화", "수", "목", "금", "토")
                    Row(modifier = Modifier.fillMaxWidth()) {
                        weekdays.forEach { day ->
                            Text(
                                text = day,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 13.sp,
                                color = TextSecondary,
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    val firstDay = currentMonth.atDay(1)
                    val offset = if (firstDay.dayOfWeek == DayOfWeek.SUNDAY) 0 else firstDay.dayOfWeek.value
                    val totalDays = currentMonth.lengthOfMonth()
                    val cells = List(offset) { null } + (1..totalDays).map { it }
                    val rows = cells.chunked(7)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows.forEach { week ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                for (i in 0 until 7) {
                                    val day = week.getOrNull(i)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (day != null) {
                                            val date = currentMonth.atDay(day)
                                            val isSelected = date == selectedDate
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isSelected) PrimaryBlue else Color.Transparent)
                                                    .clickable { selectedDate = date },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = day.toString(),
                                                    fontSize = 15.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSelected) Color.White else TextPrimary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${selectedDate.monthValue}월 ${selectedDate.dayOfMonth}일 ($dayOfWeekLabel)",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                )
                Text(
                    text = "${totalCount}개",
                    fontSize = 14.sp,
                    color = TextSecondary,
                )
            }

            Spacer(Modifier.height(12.dp))

            if (totalCount == 0) {
                Text(
                    text = "이 날짜에는 일정이 없습니다.",
                    fontSize = 14.sp,
                    color = TextSecondary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    selectedAssignments.forEach { assignment ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(assignment.courseName, fontSize = 12.sp, color = PrimaryBlue)
                                Text(assignment.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            }
                        }
                    }
                    selectedEvents.forEach { ev ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("${ev.time} · 알림 ${ev.reminder}", fontSize = 12.sp, color = TextSecondary)
                                Text(ev.title, fontSize = 15.sp, color = TextPrimary)
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = PrimaryBlue,
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = "일정 추가")
        }
    }

    if (showAddDialog) {
        PersonalEventSheet(
            selectedDate = selectedDate,
            onSave = onAddEvent,
            onDismiss = { showAddDialog = false },
        )
    }
}

@Composable
private fun SettingsScreen(
    loggedIn: Boolean,
    schoolName: String,
    syncInterval: String,
    onSyncIntervalChange: (String) -> Unit,
    reminderTimes: Set<String>,
    onReminderTimesChange: (Set<String>) -> Unit,
    onOpenLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    var showSyncSheet by remember { mutableStateOf(false) }
    var showReminderSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
    ) {
        Text(
            text = "설정",
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextPrimary,
        )

        Spacer(Modifier.height(20.dp))

        Text("LMS 계정", fontSize = 13.sp, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, tint = PrimaryBlue)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("LMS 계정", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text(
                        text = if (loggedIn) "$schoolName 연결됨" else "로그인이 필요해요",
                        fontSize = 13.sp,
                        color = TextSecondary,
                    )
                }
                TextButton(onClick = { if (loggedIn) onLogout() else onOpenLogin() }) {
                    Text(
                        text = if (loggedIn) "로그아웃" else "로그인",
                        color = PrimaryBlue,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Text("동기화", fontSize = 13.sp, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        SettingsRowCard(
            icon = Icons.Filled.Refresh,
            title = "자동 동기화",
            subtitle = syncInterval,
            onClick = { showSyncSheet = true },
        )

        Spacer(Modifier.height(20.dp))

        Text("알림", fontSize = 13.sp, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        SettingsRowCard(
            icon = Icons.Filled.Schedule,
            title = "마감 알림",
            subtitle = if (reminderTimes.isEmpty()) "알림 없음" else reminderTimes.joinToString(", "),
            onClick = { showReminderSheet = true },
        )
    }

    if (showSyncSheet) {
        SyncIntervalSheet(
            selected = syncInterval,
            onSelect = { onSyncIntervalChange(it) },
            onDismiss = { showSyncSheet = false },
        )
    }

    if (showReminderSheet) {
        DeadlineReminderSheet(
            initialSelected = reminderTimes,
            onApply = { onReminderTimesChange(it) },
            onDismiss = { showReminderSheet = false },
        )
    }
}

@Composable
private fun SettingsRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit = {},
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = PrimaryBlue)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                subtitle?.let {
                    Text(it, fontSize = 13.sp, color = TextSecondary)
                }
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary)
        }
    }
}
