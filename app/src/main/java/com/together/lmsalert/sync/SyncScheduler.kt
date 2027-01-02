package com.together.lmsalert.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.together.lmsalert.LmsAlertApp
import java.util.concurrent.TimeUnit

/**
 * UI 라벨과 WorkManager 주기(분) 매핑.
 */
enum class SyncInterval(val label: String, val minutes: Long) {
    M15("15분", 15L),
    M30("30분", 30L),
    H1("1시간", 60L),
    H2("2시간", 120L),
    H4("4시간", 240L),
    H8("8시간", 480L),
    H12("12시간", 720L),
    H24("24시간", 1440L);

    companion object {
        fun fromLabel(label: String): SyncInterval =
            entries.firstOrNull { it.label == label } ?: H1
    }
}

/**
 * 백그라운드에서 현재 선택된 학교 LMS 데이터를 동기화하는 Worker.
 */
class LmsSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? LmsAlertApp ?: return Result.failure()
        val container = app.container
        if (!container.sessionManager.isLoggedIn()) {
            return Result.success()
        }
        return runCatching {
            val fetched = container.apiClient.fetchAll()
            container.deadlineScheduler.scheduleAll(
                assignments = fetched.assignments,
                selectedLabels = container.preferences.reminderTimes,
            )
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

/**
 * WorkManager를 통해 [LmsSyncWorker]의 실행 주기를 등록/갱신하는 스케줄러.
 */
class SyncScheduler(private val context: Context) {
    fun schedule(label: String) {
        val interval = SyncInterval.fromLabel(label)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<LmsSyncWorker>(
            interval.minutes,
            TimeUnit.MINUTES,
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "lms_periodic_sync"
    }
}
