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
    existing: PersonalEvent?,
    selectedDate: LocalDate,
    onSave: (PersonalEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var startDate by remember { mutableStateOf(existing?.startDate?.let { LocalDate.parse(it) } ?: selectedDate) }
    var endDate by remember { mutableStateOf(existing?.endDate?.let { LocalDate.parse(it) } ?: selectedDate) }
    var time by remember { mutableStateOf(existing?.time ?: "09:00") }
    var reminder by remember { mutableStateOf(existing?.reminder ?: "10분 전") }
    var repeatEnabled by remember { mutableStateOf(existing?.repeat == true) }
    var frequency by remember { mutableStateOf(existing?.frequency ?: "매주") }
    var until by remember { mutableStateOf(existing?.until?.let { LocalDate.parse(it) }) }
    var kind by remember { mutableStateOf(existing?.kind ?: "개인") }
    var place by remember { mutableStateOf(existing?.place.orEmpty()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFFF5F7FB),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(if (existing == null) "일정 추가" else "일정 수정", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)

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
                            val options = ReminderOptions + "없음"
                            reminder = options[(options.indexOf(reminder) + 1) % options.size]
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

            SheetInfoRow(icon = Icons.Filled.CalendarMonth, label = "일정 유형", value = kind, onClick = {
                val options = listOf("개인", "중간고사", "기말고사", "퀴즈", "시험")
                kind = options[(options.indexOf(kind) + 1) % options.size]
            })
            OutlinedTextField(place, { place = it }, label = { Text("장소 (선택)") }, singleLine = true)
            if (repeatEnabled) {
                SheetInfoRow(icon = Icons.Filled.Repeat, label = "주기", value = frequency, onClick = {
                    frequency = when (frequency) { "매일" -> "매주"; "매주" -> "매월"; else -> "매일" }
                })
                SheetInfoRow(icon = Icons.Filled.CalendarMonth, label = "마지막 반복일", value = until?.toString() ?: "계속", onClick = {
                    val day = until ?: startDate
                    DatePickerDialog(context, { _, y, m, d -> until = maxOf(startDate, LocalDate.of(y, m + 1, d)) },
                        day.year, day.monthValue - 1, day.dayOfMonth).show()
                })
                if (until != null) androidx.compose.material3.TextButton({ until = null }) { Text("종료일 해제") }
            }
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            PersonalEvent(
                                id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                                frequency = frequency, kind = kind, place = place.trim(),
                                until = until?.takeIf { repeatEnabled }?.let { maxOf(startDate, it).toString() },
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
