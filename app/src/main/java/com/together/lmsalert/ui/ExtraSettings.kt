package com.together.lmsalert.ui

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.together.lmsalert.LmsAlertApp
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.LmsFetchResult
import kotlinx.coroutines.*

@Composable
internal fun LectureSettings() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("lecture_alerts", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var lead by remember { mutableStateOf(prefs.getString("lead", null) ?: "끔") }
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton({ expanded = true }) { Text("온라인 강의 출석 기한 알림 · $lead") }
        DropdownMenu(expanded, { expanded = false }) {
            (listOf("끔") + ReminderOptions).forEach { label ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    expanded = false
                    lead = label
                    prefs.edit().putString("lead", label).apply()
                    scope.launch { runCatching { (context.applicationContext as LmsAlertApp).container.deadlineScheduler.settingsChanged() } }
                })
            }
        }
    }
}

@Composable
internal fun CalendarSettings(data: LmsFetchResult?) {
    val container = (LocalContext.current.applicationContext as LmsAlertApp).container
    val export = container.export
    val scope = rememberCoroutineScope()
    var opened by remember { mutableStateOf(false) }
    var calendars by remember { mutableStateOf(emptyMap<Long, String>()) }
    var id by remember { mutableStateOf(export.selected) }
    var types by remember { mutableStateOf(export.types) }
    var status by remember { mutableStateOf(if (id >= 0) "연동 중" else "연동 안 함") }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        opened = export.allowed
        if (!opened) status = "캘린더 권한이 필요해요"
    }
    LaunchedEffect(opened) {
        if (opened) calendars = withContext(Dispatchers.IO) { runCatching { export.calendars() }.getOrDefault(emptyMap()) }
    }
    TextButton({ if (export.allowed) opened = !opened else request.launch(arrayOf(
        Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }) { Text("Google 캘린더 · $status") }
    if (!opened) return
    Text("선택한 Google 캘린더에 과목명, 제목, 시간과 장소를 내보냅니다. 연동 해제 시 앱이 만든 일정만 삭제합니다.")
    if (calendars.isEmpty()) Text("쓰기 가능한 Google 캘린더가 없어요.")
    calendars.forEach { (key, name) ->
        Row { RadioButton(id == key, { id = key }); Text(name, Modifier.padding(top = 12.dp)) }
    }
    Row {
        for (type in listOf("과제", "시험")) {
            Checkbox(type in types, { types = if (it) types + type else types - type })
            Text(type, Modifier.padding(top = 12.dp))
        }
    }
    fun applyCalendar(target: Long) {
        val owner = data?.let { container.deadlineScheduler.scopeFor(LmsConfig.baseUrl, it) }.orEmpty()
        scope.launch {
            status = "처리 중"
            status = try {
                withContext(Dispatchers.IO) { export.configure(target, types, owner, data) }
                id = target
                opened = false
                if (target >= 0) "연동 중" else "연동 안 함"
            } catch (_: Exception) { "저장 실패 · 권한을 확인해 주세요" }
        }
    }
    Row {
        Button({ applyCalendar(id) }, enabled = id in calendars && types.isNotEmpty() && data != null && status != "처리 중") { Text("내보내기") }
        TextButton({ applyCalendar(-1) }, enabled = export.selected >= 0 && status != "처리 중") { Text("연동 해제") }
    }
}
