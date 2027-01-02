package com.together.lmsalert.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.together.lmsalert.MainActivity
import com.together.lmsalert.sync.AssignmentChange
import com.together.lmsalert.sync.NoticeAlert
import android.content.pm.PackageManager
import android.Manifest
import android.app.PendingIntent
import com.together.lmsalert.AssignmentActivity
import com.together.lmsalert.assignmentLink
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import com.together.lmsalert.AppPreferences
import com.together.lmsalert.calendar.PersonalEvent
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.LmsAssignment
import com.together.lmsalert.lms.model.LmsFetchResult
import com.together.lmsalert.LmsAlertApp
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object NotificationChannels {
    const val NOTICE_CHANNEL_ID = "lms_new_notices"
    const val CHANGE_CHANNEL_ID = "lms_assignment_changes"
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
            manager.createNotificationChannel(NotificationChannel(
                NOTICE_CHANNEL_ID, "새 과목 공지", NotificationManager.IMPORTANCE_DEFAULT,
            ))
            manager.createNotificationChannel(NotificationChannel(
                CHANGE_CHANNEL_ID, "과제 등록·변경·삭제", NotificationManager.IMPORTANCE_DEFAULT,
            ))
        }
    }
}

object LmsNotifier {
    fun notifyNotice(context: Context, alert: NoticeAlert) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val target = Intent(context, MainActivity::class.java)
            .setAction("com.together.lmsalert.NOTICE." + alert.token)
            .putExtra(MainActivity.NOTICE_TOKEN, alert.token)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tap = PendingIntent.getActivity(context, 0, target,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, NotificationChannels.NOTICE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("${alert.notice.courseName} · 새 공지")
            .setContentText(alert.notice.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.notice.title))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(alert.token, 0, notification)
    }

    fun notifyChanges(context: Context, changes: List<AssignmentChange>) {
        if (changes.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val title = if (changes.size == 1) changes.single().kind.label else "과제 변경 ${changes.size}건"
        val body = changes.joinToString("\n\n") { it.describe() }
        val intent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, NotificationChannels.CHANGE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NotificationChannels.CHANGE_CHANNEL_ID, body.hashCode(), notification)
    }

    fun notifyDeadline(context: Context, id: Int, title: String, content: String, key: String?) {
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
            .apply {
                if (key != null) {
                    val target = AssignmentActivity.notificationIntent(context, key)
                    setContentIntent(PendingIntent.getActivity(
                        context, id, target, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ))
                }
            }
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
        val scheduler = (applicationContext as LmsAlertApp).container.deadlineScheduler
        val eventId = inputData.getString("eventId")
        if (eventId != null && !scheduler.currentEvent(eventId, id.toString())) return Result.success()
        val due = inputData.getLong(KEY_DUE, Long.MAX_VALUE)
        val assignment = inputData.getString(KEY_ASSIGNMENT)
        if (!isStopped && scheduler.accepts(tags, assignment) && System.currentTimeMillis() < due) {
            LmsNotifier.notifyDeadline(applicationContext, id, title, content, assignment)
        }
        if (eventId != null) scheduler.advanceEvent(eventId, id.toString())
        return Result.success()
    }

    companion object {
        const val KEY_ASSIGNMENT = "assignment_key"
        const val KEY_DUE = "due"
        const val KEY_ID = "id"
        const val KEY_TITLE = "title"
        const val KEY_CONTENT = "content"
    }
}

class DeadlineScheduler(private val context: Context) {
    private val store = context.getSharedPreferences("deadline_schedule", Context.MODE_PRIVATE)
    private val preferences = AppPreferences(context)
    private val completions = context.getSharedPreferences("assignment_completions", Context.MODE_PRIVATE)
    private val updates = Mutex()
    private val manager get() = WorkManager.getInstance(context)

    private fun session(): String = store.getString("session", null) ?: "initial"

    fun scopeFor(school: String, result: LmsFetchResult) =
        deadlineScope(school, result.accountId?.toString() ?: session())

    private fun completed(scope: String) = completions.getStringSet(scope, null).orEmpty()

    fun decorate(result: LmsFetchResult): LmsFetchResult {
        val scope = scopeFor(LmsConfig.baseUrl, result)
        return result.withCompletions(scope, completed(scope))
    }

    suspend fun setCompleted(result: LmsFetchResult, task: LmsAssignment) {
        val login = session()
        val scope = scopeFor(LmsConfig.baseUrl, result)
        withContext(Dispatchers.IO) {
            updates.withLock {
                check(login == session() && scope == scopeFor(LmsConfig.baseUrl, result))
                val active = store.getString("scope", null)?.takeIf { it.isNotBlank() }
                check(active == null || active == scope)
                val key = assignmentKey(scope, task)
                val keys = completed(scope)
                val next = if (task.appCompleted) keys - key else keys + key
                check(completions.edit().putStringSet(scope, next).commit())
                // Keep the original server rows for undo, including changes from background sync.
                update(scope, if (active == null) result else null)
            }
        }
    }

    suspend fun applySnapshot(school: String, result: LmsFetchResult) = withContext(Dispatchers.IO) {
        updates.withLock {
            check(school == LmsConfig.baseUrl)
            val scope = scopeFor(school, result)
            update(scope, result)
        }
    }

    suspend fun settingsChanged() = withContext(Dispatchers.IO) {
        updates.withLock { update(store.getString("scope", null).orEmpty(), null) }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        updates.withLock {
            store.edit().clear()
                .putStringSet("tokens", emptySet())
                .putString("session", UUID.randomUUID().toString())
                .commit()
            refreshWidget()
            // The allowlist already blocks delivery if WorkManager is temporarily unavailable.
            runCatching { manager.cancelAllWorkByTag(DEADLINE_TAG).result.get() }
            Unit
        }
    }

    private fun update(scope: String, result: LmsFetchResult?) {
        val previous = if (scope == store.getString("scope", null)) {
            Json.decodeFromString<List<LmsAssignment>>(store.getString("tasks", null) ?: "[]")
        } else emptyList()
        val now = Instant.now()
        val tasks = mergeDeadlines(previous, result, now).map {
            it.copy(htmlUrl = assignmentLink(LmsConfig.baseUrl, it.htmlUrl))
        }
        val lectures = when {
            result?.lectures != null -> result.lectures
            scope == store.getString("scope", null) && (result == null || result.unavailable.any { it.endsWith("강의 진도") }) ->
                Json.decodeFromString<List<com.together.lmsalert.lms.model.HomeLecture>>(store.getString("lectures", null) ?: "[]")
            else -> emptyList()
        }
        val lead = context.getSharedPreferences("lecture_alerts", Context.MODE_PRIVATE).getString("lead", null)
        val timing = lead?.let { ReminderTiming.fromLabel(it) }
        val lecturePlans = lectures.mapNotNull { lecture ->
            val due = lecture.deadline ?: return@mapNotNull null
            if (timing == null || lecture.completed || due <= now) return@mapNotNull null
            val name = "lecture_${scope}_${lecture.courseId}_${lecture.activityId}"
            DeadlinePlan(name, name, due.minusSeconds(timing.minutesBefore * 60), due,
                "${lecture.courseName} · 출석 기한 ${timing.label}", lecture.week)
        }
        val plans = plansFor(scope, tasks, preferences.reminderTimes, completed(scope)) + lecturePlans
        // Publish the new allowlist before cancellation so a racing worker can reject stale work.
        check(store.edit().putString("scope", scope)
            .putString("lectures", Json.encodeToString(lectures))
            .putString("tasks", Json.encodeToString(tasks))
            .putStringSet("tokens", plans.map { it.token }.toSet()).commit())
        refreshWidget()
        val active = manager.getWorkInfosByTag(DEADLINE_TAG).get()
            .filterNot { it.state.isFinished }
            .associate { work -> work.id to work.tags.firstOrNull { it.startsWith("plan-v2:") } }
        val changes = reconcile(active, plans, now)
        changes.cancel.forEach { manager.cancelWorkById(it).result.get() }
        for (plan in changes.enqueue) {
            val delayMs = Duration.between(Instant.now(), plan.trigger).toMillis().coerceAtLeast(0)
            val request = OneTimeWorkRequestBuilder<DeadlineWorker>()
                .addTag(DEADLINE_TAG)
                .addTag(plan.token)
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(
                    DeadlineWorker.KEY_ASSIGNMENT to plan.assignmentKey,
                    DeadlineWorker.KEY_DUE to plan.due.toEpochMilli(),
                    DeadlineWorker.KEY_ID to plan.name.hashCode(),
                    DeadlineWorker.KEY_TITLE to plan.title,
                    DeadlineWorker.KEY_CONTENT to plan.content,
                )).build()
            manager.enqueueUniqueWork(plan.name, ExistingWorkPolicy.REPLACE, request).result.get()
        }
    }

    internal fun refreshWidget() {
        val scope = store.getString("scope", null).orEmpty()
        val keys = completed(scope)
        val rows = runCatching { Json.decodeFromString<List<LmsAssignment>>(store.getString("tasks", null) ?: "[]") }
            .getOrDefault(emptyList())
        val now = Instant.now()
        TaskWidget.render(context, rows.filter { it.dueAt?.isAfter(now) == true && assignmentKey(scope, it) !in keys }
            .sortedBy { it.dueAt }.take(3).map { assignmentKey(scope, it) to it })
    }

    internal fun assignmentUrl(key: String): String? {
        val scope = store.getString("scope", null) ?: return null
        if (key.startsWith("lecture_")) {
            return Json.decodeFromString<List<com.together.lmsalert.lms.model.HomeLecture>>(store.getString("lectures", null) ?: "[]")
                .firstOrNull { "lecture_${scope}_${it.courseId}_${it.activityId}" == key }?.url
        }
        val raw = store.getString("tasks", null) ?: return null
        return runCatching {
            resolveAssignment(scope, Json.decodeFromString<List<LmsAssignment>>(raw), key)
        }.getOrNull()
    }

    internal fun accepts(tags: Set<String>, assignment: String?): Boolean {
        if (DEADLINE_TAG !in tags) return true
        val scope = store.getString("scope", null)
        if (scope != null && assignment != null && assignment in completed(scope)) return false
        val allowed = store.getStringSet("tokens", null) ?: return !store.contains("scope")
        return tags.any { it in allowed }
    }


    /**
     * 캘린더에 추가된 개인 일정의 알림을 WorkManager에 예약한다.
     */
    private val events = context.getSharedPreferences("personal_jobs", Context.MODE_PRIVATE)

    @Synchronized fun cancelPersonal(id: String) {
        events.edit().remove(id).apply()
        manager.cancelUniqueWork("personal_event_$id")
        manager.cancelAllWorkByTag("event:$id")
    }

    fun currentEvent(id: String, token: String) = events.getString(id, null) == token

    @Synchronized fun advanceEvent(id: String, token: String) {
        if (!currentEvent(id, token)) return
        val event = (context.applicationContext as LmsAlertApp).container.personalEventStore.loadAll()
            .find { it.id == id && it.repeat } ?: return
        enqueueEvent(event, token)
    }

    @Synchronized fun schedulePersonalEvent(event: PersonalEvent) {
        cancelPersonal(event.id)
        val token = UUID.randomUUID().hashCode().toString()
        events.edit().putString(event.id, token).apply()
        enqueueEvent(event, token)
    }

    private fun enqueueEvent(event: PersonalEvent, token: String) {
        val timing = ReminderTiming.fromLabel(event.reminder) ?: return
        val now = Instant.now()
        val trigger = event.nextTrigger(now, timing.minutesBefore, ZoneId.systemDefault()) ?: return
        val request = OneTimeWorkRequestBuilder<DeadlineWorker>()
            .addTag(PERSONAL_EVENT_TAG).addTag("event:${event.id}")
            .setInitialDelay(Duration.between(now, trigger).toMillis(), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(
                "eventId" to event.id,
                DeadlineWorker.KEY_ID to token.toInt(),
                DeadlineWorker.KEY_TITLE to "${event.kind} 일정 · ${timing.label}",
                DeadlineWorker.KEY_CONTENT to event.title,
                DeadlineWorker.KEY_DUE to trigger.plusSeconds(timing.minutesBefore * 60).toEpochMilli(),
            )).build()
        manager.enqueueUniqueWork("event:$token:$trigger", ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        private const val DEADLINE_TAG = "lms_deadline_work"
        private const val PERSONAL_EVENT_TAG = "lms_personal_event_work"
    }
}
