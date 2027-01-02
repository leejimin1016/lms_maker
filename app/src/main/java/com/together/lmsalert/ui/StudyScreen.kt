package com.together.lmsalert.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.*
import com.together.lmsalert.ui.theme.*
import java.time.*
import kotlinx.coroutines.*

@Composable
internal fun StudyScreen(result: LmsFetchResult?, login: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("내 수업", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("시간표", "자료", "성적").forEachIndexed { index, label ->
                FilterChip(selected = tab == index, onClick = { tab = index }, label = { Text(label) })
            }
        }
        if (result == null) {
            Text("수강 정보가 없어요. 학교 계정과 동기화 상태를 확인해 주세요.")
            TextButton(login) { Text("학교 LMS 로그인") }
            return@Column
        }
        when (tab) {
            0 -> Week(result)
            1 -> Materials(result)
            else -> Grades(result)
        }
        val errors = result.unavailable.filter { it.substringAfterLast(" · ") in when (tab) {
            0 -> listOf("시간표·시험")
            1 -> listOf("강의자료")
            else -> listOf("성적 비율", "점수")
        } }
        if (errors.isNotEmpty()) Text("조회 불가 · " + errors.joinToString(), color = TextSecondary)
        val handler = LocalUriHandler.current
        TextButton({ runCatching { handler.openUri(LmsConfig.baseUrl) } }) { Text("학교 LMS에서 확인 ↗") }
    }
}

@Composable
private fun Week(result: LmsFetchResult) {
    var monday by remember { mutableStateOf(LocalDate.now().with(DayOfWeek.MONDAY)) }
    Row {
        TextButton({ monday = monday.minusWeeks(1) }) { Text("‹ 이전") }
        TextButton({ monday = LocalDate.now().with(DayOfWeek.MONDAY) }) { Text("$monday 주") }
        TextButton({ monday = monday.plusWeeks(1) }) { Text("다음 ›") }
    }
    val slots = result.meetings.orEmpty().distinct()
    val courses = result.courses.associateBy { it.id }
    if (result.meetings == null) Text("학교에서 수업 시간을 연동하지 못했어요.")
    for (day in 1..7) {
        val date = monday.plusDays(day - 1L)
        val rows = slots.filter { it.day == day && (it.date == null || it.date == date.toString()) }.sortedBy { it.start }
        if (rows.isEmpty()) continue
        Text("${"월화수목금토일"[day - 1]}요일 · $date", color = PrimaryBlue, fontWeight = FontWeight.Bold)
        rows.forEach { slot ->
            val clash = rows.any { it != slot && (it.start == slot.start || it.start < slot.end && slot.start < it.end) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(courses[slot.courseId]?.name ?: "수업", fontWeight = FontWeight.Bold)
                    Text("${slot.start}${if (slot.end.isEmpty()) "" else "–" + slot.end} · ${slot.room.ifBlank { "강의실 미정" }}")
                    if (clash) Text("시간 중복", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    val missing = courses.values.filter { c -> slots.none { it.courseId == c.id } }
    if (missing.isNotEmpty()) Text("시간 미정 · " + missing.joinToString { it.name })
}

@Composable
private fun Materials(result: LmsFetchResult) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val handler = LocalUriHandler.current
    val client = remember(LmsConfig.baseUrl) { noticeClient(LmsConfig.baseUrl) }
    var pending by remember { mutableStateOf<StudyFile?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val file = pending
        pending = null
        if (uri != null && file != null) scope.launch {
            val message = try {
                saveAttachment(context, client, file.url, uri)
                "저장했어요."
            } catch (e: IllegalStateException) { e.message ?: "파일을 확인할 수 없어요." }
            catch (_: Exception) { "다운로드 실패 · 연결 상태를 확인해 주세요." }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    val files = remember(result) {
        (result.materials.orEmpty() + result.announcements.flatMap { n ->
            noticeContent(n, LmsConfig.baseUrl).files.map { StudyFile(n.courseId, n.courseName, it.name, it.url, "공지 · ${n.title}") }
        }).distinctBy { it.courseId to it.url.substringBefore('#') }
    }
    if (result.materials == null) Text("강의자료 직접 연동 미지원 · 공지 첨부파일만 표시합니다.")
    if (files.isEmpty()) Text("표시할 파일이 없어요.")
    files.groupBy { it.courseId }.values.forEach { group ->
        Text(group.first().course, color = PrimaryBlue, fontWeight = FontWeight.Bold)
        group.forEach { file ->
            Text(file.name, fontWeight = FontWeight.SemiBold)
            Text(file.name.substringAfterLast('.', "파일").uppercase() + " · " + file.source, color = TextSecondary)
            Row {
                TextButton({ runCatching { handler.openUri(file.url) }.onFailure {
                    Toast.makeText(context, "파일을 열 수 없어요.", Toast.LENGTH_SHORT).show()
                } }) { Text("열기 ↗") }
                TextButton({ pending = file; picker.launch(file.name.substringAfterLast('/')) }) { Text("다운로드") }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun Grades(data: LmsFetchResult) {
    if (data.grades == null) { Text("이 학교의 점수 연동은 미지원이에요."); return }
    Text("공개된 점수만 사용합니다. 미채점은 0점으로 계산하지 않아요.")
    data.courses.forEach { course ->
        val items = data.grades.filter { it.courseId == course.id }
        Text(course.name, fontWeight = FontWeight.Bold, color = PrimaryBlue)
        if (items.isEmpty()) Text("공개된 평가 항목 없음")
        var total = 0.0
        var weights = 0.0
        var complete = items.isNotEmpty()
        items.groupBy { it.groupId }.values.forEach { group ->
            val first = group.first()
            val weight = first.weight
            Text("${first.group} · " + (weight?.let { "$it%" } ?: "반영 비율 미제공"))
            val graded = group.filter { it.score != null && (it.maximum ?: 0.0) > 0 }
            val points = graded.sumOf { it.score!! }
            val max = graded.sumOf { it.maximum!! }
            group.forEach { item -> Text("${item.name}   ${item.score ?: "미채점"} / ${item.maximum ?: "만점 미제공"}") }
            if (weight == null || weight < 0 || max <= 0) complete = false
            else {
                val value = points / max * weight
                total += value
                weights += weight
                Text("$points ÷ $max × $weight = %.2f점".format(value), color = TextSecondary)
            }
        }
        if (items.isNotEmpty()) Text(if (complete && kotlin.math.abs(weights - 100) < 0.01)
            "현재 채점분 기준 예상 %.2f / 100 · 확정 성적 아님".format(total)
            else "평가 비율 또는 채점 정보 부족 · 총점 계산 보류")
        HorizontalDivider()
    }
}
