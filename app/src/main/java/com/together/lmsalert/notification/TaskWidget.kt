package com.together.lmsalert.notification

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.together.lmsalert.*
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class TaskWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        (context.applicationContext as LmsAlertApp).container.deadlineScheduler.refreshWidget()
    }

    companion object {
        fun render(context: Context, rows: List<Pair<String, com.together.lmsalert.lms.model.LmsAssignment>>) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, TaskWidget::class.java)
            if (manager.getAppWidgetIds(component).isEmpty()) return
            val views = RemoteViews(context.packageName, R.layout.tasks_widget)
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val home = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), flags)
            views.setOnClickPendingIntent(R.id.task_heading, home)
            val format = DateTimeFormatter.ofPattern("MM.dd HH:mm").withZone(ZoneId.systemDefault())
            listOf(R.id.task_1, R.id.task_2, R.id.task_3).forEachIndexed { index, id ->
                val row = rows.getOrNull(index)
                if (row == null) {
                    views.setTextViewText(id, if (index == 0) "예정된 과제가 없어요" else "")
                    views.setOnClickPendingIntent(id, home)
                } else {
                    val (key, task) = row
                    views.setTextViewText(id, "${format.format(task.dueAt)} · ${task.courseName}\n${task.title}")
                    views.setOnClickPendingIntent(id, PendingIntent.getActivity(context, id,
                        AssignmentActivity.notificationIntent(context, key), flags))
                }
            }
            manager.updateAppWidget(component, views)
        }
    }
}
