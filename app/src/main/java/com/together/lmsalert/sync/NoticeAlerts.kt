package com.together.lmsalert.sync

import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.LmsFetchResult
import java.util.UUID

internal val LmsAnnouncement.noticeId: String get() = "$courseId:$id"

data class NoticeAlert(val token: String, val notice: LmsAnnouncement)

internal fun noticeToken(school: String, session: String, data: LmsFetchResult, notice: LmsAnnouncement): String =
    UUID.nameUUIDFromBytes(
        "$school\u0000$session\u0000${data.provider}:${data.accountId}:${notice.noticeId}".toByteArray()
    ).toString()

internal data class NoticeComparison(val seen: Set<String>?, val added: List<LmsAnnouncement>)

internal fun compareNotices(previous: SyncState, fresh: LmsFetchResult): NoticeComparison {
    val old = previous.data?.takeIf { it.provider == fresh.provider && it.accountId == fresh.accountId }
    // Old snapshots have no explicit history. A successful empty list is a valid baseline.
    val seen = old?.let {
        previous.seenNotices ?: if (it.announcementsFailed) null
            else it.announcements.mapTo(mutableSetOf()) { row -> row.noticeId }
    }
    if (fresh.announcementsFailed) return NoticeComparison(seen, emptyList())
    val rows = fresh.announcements.associateBy { it.noticeId }
    val added = if (seen == null) emptyList() else rows.filterKeys { it !in seen }.values.toList()
    return NoticeComparison(seen.orEmpty() + rows.keys, added)
}
