package com.together.lmsalert.lms.api

import com.together.lmsalert.assignmentLink
import com.together.lmsalert.lms.model.*
import org.jsoup.Jsoup
import java.time.*

// Only use fields rendered for the signed-in student. Do not infer attendance from playback.
internal class CoursePage(private val base: String) {
    val lectures = mutableListOf<HomeLecture>()
    val meetings = mutableListOf<ClassMeeting>()
    val materials = mutableListOf<StudyFile>()
    val grades = mutableListOf<GradeItem>()

    fun collect(html: String, courses: List<LmsCourse>, current: LmsCourse? = null) {
        val doc = Jsoup.parse(html, base)
        for (row in doc.select("[data-course-id], [data-courseid], .activity, tr, [data-day]")) {
            val id = row.attr("data-course-id").ifBlank { row.attr("data-courseid") }.toLongOrNull()
            val course = current ?: courses.find { it.id == id } ?: courses.singleOrNull {
                row.selectFirst(".course-name, .coursename, [data-course-name]")?.text() == it.name
            } ?: continue
            fun field(key: String): String? = row.attr("data-$key").ifBlank {
                row.selectFirst(".$key")?.text().orEmpty()
            }.trim().ifBlank { null }
            val day = field("day")?.let { value ->
                value.toIntOrNull() ?: ("월화수목금토일".indexOf(value.first()) + 1)
            }
            val start = field("start-time")
            val end = field("end-time")
            val period = field("period")
            if (day != null && day in 1..7 && ((start != null && end != null) || period != null)) {
                meetings += ClassMeeting(course.id, day, start ?: "${period}교시", end.orEmpty(), field("room").orEmpty())
            }
            val name = field("grade-name")
            if (name != null && field("max-score") != null) {
                grades += GradeItem(course.id, name, field("score")?.toDoubleOrNull(),
                    field("max-score")?.toDoubleOrNull(), field("group") ?: name, field("weight")?.removeSuffix("%")?.toDoubleOrNull())
            }
            val a = row.selectFirst("a[href*=/mod/vod/], a[href*=/mod/ubfile/], a[href*=/mod/resource/], a[download], a.lecture, a[href*=video], a[href*=lecture]") ?: continue
            val url = assignmentLink(base, a.absUrl("href")) ?: continue
            val title = a.text().ifBlank { a.attr("title") }
            if (title.isBlank()) continue
            if (a.hasAttr("download") || url.contains("/mod/resource/") || url.contains("/mod/ubfile/")) {
                materials += StudyFile(course.id, course.name, title, url, "강의자료")
                continue
            }
            val percent = (field("progress") ?: row.selectFirst("[aria-valuenow]")?.attr("aria-valuenow"))
                ?.removeSuffix("%")?.trim()?.toDoubleOrNull()?.takeIf { it in 0.0..100.0 }?.toInt()
            val status = field("attendance")
            val due = (field("attendance-deadline") ?: field("deadline") ?: row.selectFirst("time[datetime]")?.attr("datetime"))
                ?.let { raw -> runCatching { Instant.parse(raw) }.getOrNull()
                    ?: runCatching { LocalDateTime.parse(raw.replace(" ", "T")).atZone(ZoneId.systemDefault()).toInstant() }.getOrNull() }
            if (percent == null && status == null && due == null && !url.contains("/mod/vod/")) continue
            val week = field("week") ?: row.closest(".section")?.selectFirst(".sectionname")?.text()
            lectures += HomeLecture(course.name, listOfNotNull(week, title).joinToString(" · "), percent,
                percent == 100 || field("completed") == "true" || status in listOf("출석", "인정", "출석 인정"),
                url, course.id, status, due, url.hashCode().toString())
        }
    }
}
