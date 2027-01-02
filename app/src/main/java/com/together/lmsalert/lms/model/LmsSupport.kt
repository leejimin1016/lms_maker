package com.together.lmsalert.lms.model

enum class LmsFeature(val label: String) {
    ASSIGNMENTS("과제"), SUBMISSIONS("제출 상태"), NEWS("공지"), PROGRESS("강의 진도"), TIMETABLE("시간표"),
}

// Describes implemented adapter features, independently of a particular request succeeding.
enum class LmsProvider(val label: String, vararg supported: LmsFeature) {
    CANVAS("Canvas", LmsFeature.ASSIGNMENTS, LmsFeature.SUBMISSIONS, LmsFeature.NEWS),
    COURSEMOS("Coursemos", LmsFeature.ASSIGNMENTS, LmsFeature.NEWS),
    ECLASS("eClass", LmsFeature.ASSIGNMENTS, LmsFeature.NEWS),
    BLACKBOARD("Blackboard", LmsFeature.ASSIGNMENTS, LmsFeature.NEWS),
    JNU("전남대 웹 연동 (시험 운영)", LmsFeature.ASSIGNMENTS, LmsFeature.NEWS),
    WEB("LMS 웹");

    val features = supported.toSet()
    val webOnly get() = LmsFeature.entries.filterNot { it in features }
}
