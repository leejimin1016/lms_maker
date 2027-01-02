package com.together.lmsalert.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.ui.platform.LocalContext
import com.together.lmsalert.calendar.PersonalEvent
import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.ui.theme.CardSurface
import com.together.lmsalert.ui.theme.PrimaryBlue
import com.together.lmsalert.ui.theme.TextPrimary
import com.together.lmsalert.ui.theme.TextSecondary
import java.time.LocalDate

val SyncIntervalOptions = listOf("15분", "30분", "1시간", "2시간", "4시간", "8시간", "12시간", "24시간")
val ReminderOptions = listOf("1일 전", "12시간 전", "6시간 전", "3시간 전", "1시간 전", "30분 전", "10분 전")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncIntervalSheet(
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFFF6F2FA),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
        ) {
            Text("자동 동기화 주기", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Spacer(Modifier.height(12.dp))
            SyncIntervalOptions.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelect(option)
                            onDismiss()
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = option == selected,
                        onClick = {
                            onSelect(option)
                            onDismiss()
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = PrimaryBlue),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(option, fontSize = 15.sp, color = TextPrimary)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeadlineReminderSheet(
    initialSelected: Set<String>,
    onApply: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var noneSelected by remember { mutableStateOf(initialSelected.isEmpty()) }
    val selected = remember { mutableStateListOf<String>().apply { addAll(initialSelected) } }
    val allSelected = !noneSelected && selected.size == ReminderOptions.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFFF6F2FA),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
        ) {
            Text("마감 알림 시점", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        noneSelected = true
                        selected.clear()
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = noneSelected,
                    onClick = {
                        noneSelected = true
                        selected.clear()
                    },
                    colors = RadioButtonDefaults.colors(selectedColor = PrimaryBlue),
                )
                Spacer(Modifier.width(8.dp))
                Text("알림 없음", fontSize = 15.sp, color = TextPrimary)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        noneSelected = false
                        if (allSelected) selected.clear() else {
                            selected.clear()
                            selected.addAll(ReminderOptions)
                        }
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = allSelected,
                    onCheckedChange = { checked ->
                        noneSelected = false
                        selected.clear()
                        if (checked) selected.addAll(ReminderOptions)
                    },
                    colors = CheckboxDefaults.colors(checkedColor = PrimaryBlue),
                )
                Spacer(Modifier.width(8.dp))
                Text("전체선택", fontSize = 15.sp, color = TextPrimary)
            }

            ReminderOptions.forEach { option ->
                val isChecked = !noneSelected && selected.contains(option)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            noneSelected = false
                            if (selected.contains(option)) selected.remove(option) else selected.add(option)
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { checked ->
                            noneSelected = false
                            if (checked) {
                                if (!selected.contains(option)) selected.add(option)
                            } else {
                                selected.remove(option)
                            }
                        },
                        colors = CheckboxDefaults.colors(checkedColor = PrimaryBlue),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(option, fontSize = 15.sp, color = TextPrimary)
                }
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = {
                    onApply(if (noneSelected) emptySet() else selected.toSet())
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
            ) {
                Text("적용", modifier = Modifier.padding(vertical = 4.dp), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonalEventSheet(
    selectedDate: LocalDate,
    onSave: (PersonalEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf(selectedDate) }
    var endDate by remember { mutableStateOf(selectedDate) }
    var time by remember { mutableStateOf("09:00") }
    var reminder by remember { mutableStateOf("10분 전") }
    var repeatEnabled by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFFF5F7FB),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("개인 일정 추가", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("일정 제목") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
            ) {
                Column {
                    SheetInfoRow(
                        icon = Icons.Filled.CalendarMonth,
                        label = "시작일",
                        value = startDate.toString(),
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    startDate = LocalDate.of(y, m + 1, d)
                                    if (endDate.isBefore(startDate)) endDate = startDate
                                },
                                startDate.year,
                                startDate.monthValue - 1,
                                startDate.dayOfMonth,
                            ).show()
                        },
                    )
                    HorizontalDivider(color = Color(0xFFF0F2F7))
                    SheetInfoRow(
                        icon = Icons.Filled.CalendarMonth,
                        label = "마감일",
                        value = endDate.toString(),
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val picked = LocalDate.of(y, m + 1, d)
                                    endDate = if (picked.isBefore(startDate)) startDate else picked
                                },
                                endDate.year,
                                endDate.monthValue - 1,
                                endDate.dayOfMonth,
                            ).show()
                        },
                    )
                    HorizontalDivider(color = Color(0xFFF0F2F7))
                    SheetInfoRow(
                        icon = Icons.Filled.Schedule,
                        label = "시간",
                        value = time,
                        onClick = {
                            val parts = time.split(":")
                            val h = parts.getOrNull(0)?.toIntOrNull() ?: 9
                            val min = parts.getOrNull(1)?.toIntOrNull() ?: 0
                            TimePickerDialog(
                                context,
                                { _, pickedH, pickedM ->
                                    time = String.format("%02d:%02d", pickedH, pickedM)
                                },
                                h,
                                min,
                                true,
                            ).show()
                        },
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
            ) {
                Column {
                    SheetInfoRow(
                        icon = Icons.Filled.Notifications,
                        label = "알림",
                        value = reminder,
                        onClick = {
                            val idx = ReminderOptions.indexOf(reminder)
                            reminder = ReminderOptions[(idx + 1) % ReminderOptions.size]
                        },
                    )
                    HorizontalDivider(color = Color(0xFFF0F2F7))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Repeat, contentDescription = null, tint = PrimaryBlue)
                        Spacer(Modifier.width(12.dp))
                        Text("반복 일정", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, modifier = Modifier.weight(1f))
                        Switch(checked = repeatEnabled, onCheckedChange = { repeatEnabled = it })
                    }
                }
            }

            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            PersonalEvent(
                                title = title.trim(),
                                startDate = startDate.toString(),
                                endDate = endDate.toString(),
                                time = time,
                                reminder = reminder,
                                repeat = repeatEnabled,
                            ),
                        )
                        onDismiss()
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
            ) {
                Text("일정 저장", modifier = Modifier.padding(vertical = 4.dp), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllAssignmentsSheet(
    assignments: List<LmsAssignment>,
    onDismiss: () -> Unit,
) {
    // 위(최신) → 밑(과거) 순으로 정렬된 Column 표시
    val sorted = remember(assignments) {
        assignments.sortedByDescending { it.dueAt }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFFF6F2FA),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("미제출 과제 전체", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            }
            if (sorted.isEmpty()) {
                item {
                    Text("표시할 미제출 과제가 없습니다.", fontSize = 14.sp, color = TextSecondary)
                }
            } else {
                items(sorted, key = { it.id }) { assignment ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardSurface),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(assignment.courseName, fontSize = 12.sp, color = TextSecondary)
                            Spacer(Modifier.height(4.dp))
                            Text(assignment.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            assignment.dueAt?.let {
                                Spacer(Modifier.height(4.dp))
                                Text("마감: $it", fontSize = 12.sp, color = PrimaryBlue)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllAnnouncementsSheet(
    announcements: List<LmsAnnouncement>,
    onDismiss: () -> Unit,
) {
    // 위(최신) → 밑(과거) 순으로 정렬된 Column 표시
    val sorted = remember(announcements) {
        announcements.sortedByDescending { it.postedAt }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFFF6F2FA),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("과목 공지 전체", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            }
            if (sorted.isEmpty()) {
                item {
                    Text("표시할 공지가 없습니다.", fontSize = 14.sp, color = TextSecondary)
                }
            } else {
                items(sorted, key = { it.id }) { notice ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardSurface),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(notice.courseName, fontSize = 12.sp, color = TextSecondary)
                            Spacer(Modifier.height(4.dp))
                            Text(notice.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            notice.postedAt?.let {
                                Spacer(Modifier.height(4.dp))
                                Text("등록: $it", fontSize = 12.sp, color = PrimaryBlue)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SheetInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = PrimaryBlue)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(value, fontSize = 13.sp, color = TextSecondary)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary)
    }
}
