package com.together.lmsalert.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.together.lmsalert.calendar.PersonalEvent
import com.together.lmsalert.lms.model.LmsAssignment
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * 마감 알림 시점 라벨과 분 단위 오프셋 매핑.
 */
enum class ReminderTiming(val label: String, val minutesBefore: Long) {
    D1("1일 전", 1440L),
    H12("12시간 전", 720L),
    H6("6시간 전", 360L),
    H3("3시간 전", 180L),
    H1("1시간 전", 60L),
    M30("30분 전", 30L),
    M10("10분 전", 10L);

    companion object {
        fun fromLabel(label: String): ReminderTiming? =
            entries.firstOrNull { it.label == label }
    }
}

object NotificationChannels {
    const val DEADLINE_CHANNEL_ID = "lms_deadlines"

    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                DEADLINE_CHANNEL_ID,
                "과제 마감 알림",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "선택한 마감 알림 시점에 과제 알림을 보냅니다."
            }
            manager.createNotificationChannel(channel)
        }
    }
}

object LmsNotifier {
    fun notifyDeadline(context: Context, id: Int, title: String, content: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationChannels.ensureCreated(context)
        val notification = NotificationCompat.Builder(context, NotificationChannels.DEADLINE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(content)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}

class DeadlineWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getInt(KEY_ID, 0)
        val title = inputData.getString(KEY_TITLE) ?: return Result.success()
        val content = inputData.getString(KEY_CONTENT) ?: return Result.success()
        LmsNotifier.notifyDeadline(applicationContext, id, title, content)
        return Result.success()
    }

    companion object {
        const val KEY_ID = "id"
        const val KEY_TITLE = "title"
        const val KEY_CONTENT = "content"
    }
}

class DeadlineScheduler(private val context: Context) {
    fun scheduleAll(assignments: List<LmsAssignment>, selectedLabels: Set<String>) {
        val workManager = WorkManager.getInstance(context)
        val timings = selectedLabels.mapNotNull { ReminderTiming.fromLabel(it) }
        if (timings.isEmpty()) {
            workManager.cancelAllWorkByTag(DEADLINE_TAG)
            return
        }

        val now = Instant.now()
        assignments.forEach { assignment ->
            val due = assignment.dueAt ?: return@forEach
            timings.forEach { timing ->
                val triggerAt = due.minus(Duration.ofMinutes(timing.minutesBefore))
                val delayMs = Duration.between(now, triggerAt).toMillis()
                if (delayMs <= 0L) return@forEach

                val workName = "deadline_${assignment.id}_${timing.name}"
                val request = OneTimeWorkRequestBuilder<DeadlineWorker>()
                    .addTag(DEADLINE_TAG)
                    .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                    .setInputData(
                        workDataOf(
                            DeadlineWorker.KEY_ID to workName.hashCode(),
                            DeadlineWorker.KEY_TITLE to "${assignment.courseName} · ${timing.label}",
                            DeadlineWorker.KEY_CONTENT to assignment.title,
                        ),
                    )
                    .build()

                workManager.enqueueUniqueWork(
                    workName,
                    ExistingWorkPolicy.REPLACE,
                    request,
                )
            }
        }
    }

    /**
     * 캘린더에 추가된 개인 일정의 알림을 WorkManager에 예약한다.
     */
    fun schedulePersonalEvent(event: PersonalEvent) {
        val timing = ReminderTiming.fromLabel(event.reminder) ?: return
        val date = runCatching { LocalDate.parse(event.startDate) }.getOrNull() ?: return
        val time = runCatching { LocalTime.parse(event.time) }.getOrDefault(LocalTime.of(9, 0))
        val eventAt = date.atTime(time).atZone(ZoneId.systemDefault()).toInstant()
        val triggerAt = eventAt.minus(Duration.ofMinutes(timing.minutesBefore))
        val delayMs = Duration.between(Instant.now(), triggerAt).toMillis()
        if (delayMs <= 0L) return

        val workName = "personal_event_${event.id}"
        val request = OneTimeWorkRequestBuilder<DeadlineWorker>()
            .addTag(PERSONAL_EVENT_TAG)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    DeadlineWorker.KEY_ID to workName.hashCode(),
                    DeadlineWorker.KEY_TITLE to "개인 일정 · ${timing.label}",
                    DeadlineWorker.KEY_CONTENT to event.title,
                ),
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    companion object {
        private const val DEADLINE_TAG = "lms_deadline_work"
        private const val PERSONAL_EVENT_TAG = "lms_personal_event_work"
    }
}
