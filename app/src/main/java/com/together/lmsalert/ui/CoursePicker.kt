package com.together.lmsalert.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.together.lmsalert.ui.theme.*

@Composable
internal fun CoursePicker(
    options: Map<Long, String>,
    filter: CourseFilter,
    onChange: (CourseFilter) -> Unit,
) {
    if (options.isEmpty()) return
    var show by remember { mutableStateOf(false) }
    val hiddenCount = options.keys.count { it in filter.hidden }
    val label = filter.selected?.let { options[it] } ?: "전체 과목"
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { show = true }, modifier = Modifier.weight(1f)) {
            Text(if (hiddenCount > 0) "$label · 숨김 ${hiddenCount}개 ▾" else "$label ▾", color = PrimaryBlue)
        }
        if (filter.selected != null) {
            TextButton(onClick = { onChange(filter.copy(selected = null)) }) { Text("선택 해제") }
        }
    }
    if (!show) return
    var draft by remember { mutableStateOf(filter) }
    AlertDialog(
        onDismissRequest = { show = false },
        containerColor = CardSurface,
        title = { Text("과목 필터", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("숨긴 과목의 마감 알림은 그대로 유지돼요.", color = TextSecondary, fontSize = 14.sp)
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    item {
                        Row(Modifier.fillMaxWidth().clickable { draft = draft.copy(selected = null) }
                            .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = draft.selected == null, onClick = null)
                            Text("전체 과목 (숨김 제외)", Modifier.padding(start = 10.dp))
                        }
                    }
                    items(options.keys.toList(), key = { it }) { id ->
                        val hidden = id in draft.hidden
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clickable(enabled = !hidden) {
                                draft = draft.copy(selected = id)
                            }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = draft.selected == id, enabled = !hidden, onClick = null)
                                Text(options.getValue(id), Modifier.padding(start = 10.dp),
                                    color = if (hidden) TextSecondary else TextPrimary)
                            }
                            TextButton(onClick = { draft = draft.toggleHidden(id) }) {
                                Text(if (hidden) "숨김 해제" else "숨기기", color = PrimaryBlue)
                            }
                        }
                    }
                }
                TextButton(onClick = { draft = CourseFilter() }) { Text("전체 보기 · 숨김 모두 해제") }
            }
        },
        dismissButton = { TextButton(onClick = { show = false }) { Text("취소") } },
        confirmButton = {
            Button(onClick = { onChange(draft); show = false },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)) { Text("적용") }
        },
    )
}
