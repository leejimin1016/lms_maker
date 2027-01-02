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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.together.lmsalert.AssignmentActivity
import com.together.lmsalert.calendar.PersonalEvent
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.sync.SyncState
import com.together.lmsalert.sync.SyncPhase
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.calendarRows
import com.together.lmsalert.lms.model.examKind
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
import com.together.lmsalert.lms.model.SubmissionState
import java.time.format.TextStyle
import java.util.Locale

enum class AppTab(val label: String, val icon: ImageVector) {
    HOME("홈", Icons.Filled.Home),
    CALENDAR("캘린더", Icons.Filled.CalendarMonth),
    TIMETABLE("시간표", Icons.Filled.Schedule),
    SETTINGS("설정", Icons.Filled.Settings),
}

@Composable
fun AppScreen(
    loggedIn: Boolean,
    syncState: SyncState,
    pendingNotice: String?,
    onNoticeHandled: () -> Unit,
    syncInterval: String,
    onSyncIntervalChange: (String) -> Unit,
    reminderTimes: Set<String>,
    onReminderTimesChange: (Set<String>) -> Unit,
    personalEvents: List<PersonalEvent>,
    onDeleteEvent: (String) -> Unit,
    onAddPersonalEvent: (PersonalEvent) -> Unit,
    onToggleCompletion: (LmsAssignment) -> Unit,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    val fetchResult = syncState.data
    var activeTab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    androidx.compose.runtime.LaunchedEffect(pendingNotice) {
        if (pendingNotice != null) activeTab = AppTab.HOME
    }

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
                    syncState = syncState,
                    pendingNotice = pendingNotice,
                    onNoticeHandled = onNoticeHandled,
                    onToggleCompletion = onToggleCompletion,
                    onRefresh = onRefresh,
                    onOpenLogin = onOpenLogin,
                )
                AppTab.CALENDAR -> CalendarScreen(
                    personalEvents = personalEvents,
                    onToggleCompletion = onToggleCompletion,
                    assignments = fetchResult?.calendarRows().orEmpty(),
                    onDeleteEvent = onDeleteEvent,
                    onAddEvent = onAddPersonalEvent,
                )
                AppTab.TIMETABLE -> StudyScreen(fetchResult, onOpenLogin)
                AppTab.SETTINGS -> SettingsScreen(
                    data = fetchResult,
                    loggedIn = loggedIn && syncState.phase != SyncPhase.EXPIRED,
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
private fun CalendarScreen(
    personalEvents: List<PersonalEvent>,
    assignments: List<LmsAssignment>,
    onToggleCompletion: (LmsAssignment) -> Unit,
    onDeleteEvent: (String) -> Unit,
    onAddEvent: (PersonalEvent) -> Unit,
) {
    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var editing by remember { mutableStateOf<PersonalEvent?>(null) }
    var deleting by remember { mutableStateOf<PersonalEvent?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val now = rememberDeadlineClock(assignments)
    val zoneId = now.zone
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
                                                    text = day.toString() + if (personalEvents.any { it.includesDate(date) } ||
                                                        assignments.any { it.dueAt?.atZone(zoneId)?.toLocalDate() == date }) "•" else "",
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
                            modifier = Modifier.fillMaxWidth().clickable {
                                context.startActivity(AssignmentActivity.intentFor(context, assignment.htmlUrl))
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(assignment.courseName, fontSize = 12.sp, color = PrimaryBlue)
                                Text(assignment.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                val kind = assignment.examType ?: examKind(assignment.title)
                                if (kind != null) Text(listOfNotNull(kind, assignment.location).joinToString(" · "), color = PrimaryBlue)
                                if (assignment.id >= 0 || assignment.examType == null) CompletionButton(assignment, onToggleCompletion)
                                val deadline = deadlineTime(assignment.dueAt, now)
                                deadline.caption?.let { caption ->
                                    val status = if (assignment.submissionState == SubmissionState.SUBMITTED) "제출 완료" else deadline.badge
                                    Text("$caption · $status", fontSize = 13.sp, color = TextSecondary)
                                }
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
                                Text(listOf(ev.kind, ev.title, ev.place).filter { it.isNotBlank() }.joinToString(" · "), color = TextPrimary)
                                Row {
                                    TextButton({ editing = ev; showAddDialog = true }) { Text("수정") }
                                    TextButton({ deleting = ev }) { Text("삭제") }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { editing = null; showAddDialog = true },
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

    deleting?.let { event ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("일정 삭제") },
            text = { Text("‘${event.title}’ 일정과 예약된 알림을 삭제할까요?" + if (event.repeat) " 모든 반복 회차가 삭제됩니다." else "") },
            confirmButton = { TextButton({ onDeleteEvent(event.id); deleting = null }) { Text("삭제") } },
            dismissButton = { TextButton({ deleting = null }) { Text("취소") } },
        )
    }
    if (showAddDialog) {
        PersonalEventSheet(
            existing = editing,
            selectedDate = selectedDate,
            onSave = onAddEvent,
            onDismiss = { showAddDialog = false },
        )
    }
}

@Composable
private fun SettingsScreen(
    data: com.together.lmsalert.lms.model.LmsFetchResult?,
    loggedIn: Boolean,
    schoolName: String,
    syncInterval: String,
    onSyncIntervalChange: (String) -> Unit,
    reminderTimes: Set<String>,
    onReminderTimesChange: (Set<String>) -> Unit,
    onOpenLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember(context) { com.together.lmsalert.AppPreferences(context) }
    var noticeAlerts by remember { mutableStateOf(preferences.noticeAlertsEnabled) }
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
                        text = if (loggedIn) "로그인됨" else "로그인이 필요해요",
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

        CalendarSettings(data)
        Text("알림", fontSize = 13.sp, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        SettingsRowCard(
            icon = Icons.Filled.Schedule,
            title = "마감 알림",
            subtitle = if (reminderTimes.isEmpty()) "알림 없음" else reminderTimes.joinToString(", "),
            onClick = { showReminderSheet = true },
        )
        LectureSettings()
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("새 과목 공지 알림", Modifier.weight(1f), color = TextPrimary)
            Switch(checked = noticeAlerts, onCheckedChange = { enabled ->
                preferences.noticeAlertsEnabled = enabled
                noticeAlerts = enabled
            })
        }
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
