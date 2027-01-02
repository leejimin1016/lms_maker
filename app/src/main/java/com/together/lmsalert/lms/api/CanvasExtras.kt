package com.together.lmsalert.lms.api

import com.together.lmsalert.lms.model.*
import kotlinx.serialization.json.*
import java.time.*

private fun JsonObject.value(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private fun JsonObject.date(key: String) = value(key)?.let { runCatching { Instant.parse(it) }.getOrNull() }

// Missing optional permissions never invalidate the course assignment list.
internal class CanvasExtras(private val pages: suspend (String) -> List<JsonObject>) {
    val meetings = mutableListOf<ClassMeeting>()
    val exams = mutableListOf<LmsAssignment>()
    val files = mutableListOf<StudyFile>()
    val grades = mutableListOf<GradeItem>()
    val lectures = mutableListOf<HomeLecture>()
    val unavailable = mutableSetOf<String>()
    var lectureData = false

    suspend fun load(course: LmsCourse, tasks: List<CanvasAssignmentDto>?) {
        val id = course.id
        val path = "api/v1/courses/$id"
        suspend fun read(section: String, url: String): List<JsonObject> {
            return optionalSection { pages(url) } ?: run {
                unavailable.add("${course.name} · $section")
                emptyList()
            }
        }
        val groups = read("성적 비율", "$path/assignment_groups?per_page=100").associateBy { it.value("id") }
        if (tasks == null) unavailable.add("${course.name} · 점수")
        tasks.orEmpty().forEach { task ->
            val group = groups[task.groupId?.toString()]
            grades += GradeItem(id, task.name ?: "과제", task.submission?.score, task.maximum,
                group?.value("name") ?: "분류 미제공", group?.value("group_weight")?.toDoubleOrNull(),
                task.groupId?.toString() ?: "?")
        }
        for (file in read("강의자료", "$path/files?per_page=100")) {
            val url = file.value("url")?.takeIf { it.startsWith("https://") } ?: continue
            if (file.value("locked_for_user") == "true" || file.value("hidden_for_user") == "true") continue
            files += StudyFile(id, course.name, file.value("display_name") ?: file.value("filename") ?: "파일", url, "강의자료")
        }
        val today = LocalDate.now()
        val from = today.minusDays(7)
        val to = today.plusDays(120)
        for (event in read("시간표·시험", "api/v1/calendar_events?type=event&context_codes[]=course_$id&start_date=$from&end_date=$to&per_page=100")) {
            val start = event.date("start_at") ?: continue
            val title = event.value("title") ?: continue
            val place = event.value("location_name").orEmpty()
            val kind = examKind(title)
            if (kind != null) {
                val key = event.value("id")?.toLongOrNull() ?: continue
                exams += LmsAssignment(-key, id, course.name, title, start, htmlUrl = event.value("html_url"),
                    location = place, examType = kind)
            } else if (event.value("all_day") != "true" && (event.value("type") == "sub_assignment" ||
                    Regex("수업|강의|실습|lecture|class", RegexOption.IGNORE_CASE).containsMatchIn(title))) {
                val local = start.atZone(ZoneId.systemDefault())
                val end = event.date("end_at")?.atZone(local.zone) ?: continue
                meetings += ClassMeeting(id, local.dayOfWeek.value, local.toLocalTime().toString().take(5),
                    end.toLocalTime().toString().take(5), place, local.toLocalDate().toString())
            }
        }
        for (module in read("강의 진도", "$path/modules?include[]=items&include[]=content_details&per_page=100")) {
            val items = module["items"] as? JsonArray ?: continue
            for (element in items) {
                val item = element as? JsonObject ?: continue
                val title = item.value("title") ?: continue
                if (!Regex("동영상|온라인 강의|영상강의|video|lecture|녹화", RegexOption.IGNORE_CASE).containsMatchIn(title)) continue
                val details = item["content_details"] as? JsonObject
                val done = (item["completion_requirement"] as? JsonObject)?.value("completed") == "true"
                val percent = item.value("progress_percent")?.toIntOrNull()?.takeIf { it in 0..100 }
                val linked = if (item.value("type") == "Assignment")
                    tasks?.find { it.id.toString() == item.value("content_id") } else null
                lectureData = true
                lectures += HomeLecture(course.name, listOfNotNull(module.value("name"), title).joinToString(" · "),
                    percent, done || percent == 100, item.value("html_url"), id, item.value("attendance_status"),
                    item.date("attendance_due_at") ?: details?.date("due_at") ?: linked?.dueAt?.let { runCatching { Instant.parse(it) }.getOrNull() }, item.value("id") ?: title)
            }
        }
    }
}
