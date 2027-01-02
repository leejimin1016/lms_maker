package com.together.lmsalert.ui

import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.api.*
import com.together.lmsalert.lms.model.*
import com.together.lmsalert.sync.*
import okhttp3.CookieJar
import org.junit.Assert.*
import org.junit.Test

class FeatureStatusTest {
    private val empty = LmsFetchResult(null, emptyList(), emptyList(), emptyList())
    private val success = SyncState(SyncPhase.SUCCESS, empty)

    @Test fun schoolPreviewMatchesActualAdapter() {
        val original = LmsConfig.currentSchool
        try {
            for (school in LmsConfig.presets) {
                LmsConfig.updateSchool(school)
                assertEquals(school.name, LmsAdapterFactory.providerFor(school.baseUrl),
                    LmsAdapterFactory.create(CookieJar.NO_COOKIES).provider)
            }
        } finally {
            LmsConfig.updateSchool(original)
        }
    }

    @Test fun matchesOnlySchoolHostAndSubdomains() {
        assertEquals(LmsProvider.COURSEMOS, LmsAdapterFactory.providerFor("https://school.coursemos.kr/"))
        assertEquals(LmsProvider.BLACKBOARD, LmsAdapterFactory.providerFor("https://kulms.korea.ac.kr/"))
        assertEquals(LmsProvider.ECLASS, LmsAdapterFactory.providerFor("https://e-campus.khu.ac.kr/"))
        assertEquals(LmsProvider.CANVAS, LmsAdapterFactory.providerFor("https://example.org/e-campus.khu.ac.kr"))
    }

    @Test fun emptyAndUnsupportedDiffer() {
        assertEquals("0개", success.featureStatus(LmsProvider.CANVAS, LmsFeature.SUBMISSIONS).count(0))
        assertEquals("0개", success.featureStatus(LmsProvider.BLACKBOARD, LmsFeature.ASSIGNMENTS).count(0))
        assertEquals("0개", success.featureStatus(LmsProvider.BLACKBOARD, LmsFeature.NEWS).count(0))
        assertEquals("미지원", success.featureStatus(LmsProvider.WEB, LmsFeature.NEWS).count(0))
        assertEquals("미지원", success.featureStatus(LmsProvider.CANVAS, LmsFeature.PROGRESS).count(0))
    }

    @Test fun assignmentsDoNotImplySubmissionSupport() {
        for (provider in listOf(LmsProvider.COURSEMOS, LmsProvider.ECLASS, LmsProvider.BLACKBOARD)) {
            assertEquals(FeatureStatus.AVAILABLE, success.featureStatus(provider, LmsFeature.ASSIGNMENTS))
            assertEquals(FeatureStatus.UNSUPPORTED, success.featureStatus(provider, LmsFeature.SUBMISSIONS))
        }
        assertEquals("확인 필요", success.featureStatus(LmsProvider.CANVAS, LmsFeature.SUBMISSIONS, true).count(0))
    }

    @Test fun failedSectionsDoNotMaskOtherCounts() {
        val partial = SyncState(SyncPhase.PARTIAL, empty.copy(failedCourseIds = setOf(1L)))
        assertEquals("조회 실패", partial.featureStatus(LmsProvider.CANVAS, LmsFeature.SUBMISSIONS).count(0))
        assertEquals("0개", partial.featureStatus(LmsProvider.CANVAS, LmsFeature.NEWS).count(0))
        val failed = SyncState(SyncPhase.FAILED, empty)
        assertEquals("조회 실패", failed.featureStatus(LmsProvider.CANVAS, LmsFeature.NEWS).count(0))
        assertEquals("조회 실패", failed.featureStatus(LmsProvider.BLACKBOARD, LmsFeature.ASSIGNMENTS).count(0))
        assertEquals("로그인 필요", SyncState(SyncPhase.EXPIRED).featureStatus(LmsProvider.CANVAS, LmsFeature.NEWS).count(0))
    }
}
