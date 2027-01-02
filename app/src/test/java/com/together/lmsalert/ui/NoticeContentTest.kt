package com.together.lmsalert.ui

import com.together.lmsalert.lms.api.CanvasAnnouncementDto
import com.together.lmsalert.lms.api.CanvasNoticeFileDto
import com.together.lmsalert.lms.model.LmsAnnouncement
import org.junit.Assert.*
import org.junit.Test

class NoticeContentTest {
    private val school = "https://lms.example.edu/"
    private fun parse(message: String) = noticeContent(
        LmsAnnouncement(1, 2, "수학", "시험", message, htmlUrl = "/posts/3"), school
    )

    @Test fun preservesFormattingOrderAndRelativeLinks() {
        val data = parse("""<p><strong>일정</strong></p><ol><li>오전</li><li>오후</li></ol>
            <img src="/img/a.png" alt="시간표"><p><a href="notes">안내</a></p>""")
        assertEquals(school + "posts/3", data.original)
        assertEquals(3, data.parts.size)
        val text = (data.parts.first() as NoticePart.Text).html
        assertTrue(text.contains("<b>일정</b>"))
        assertTrue(text.contains("1. 오전"))
        assertTrue(text.contains("2. 오후"))
        assertEquals(NoticePart.Image(school + "img/a.png", "시간표", null), data.parts[1])
        assertTrue((data.parts.last() as NoticePart.Text).html.contains(school + "posts/notes"))
    }

    @Test fun preservesPlainTextAndEmptyStates() {
        assertTrue((parse("첫 줄\n둘째 줄").parts.single() as NoticePart.Text).html.contains("첫 줄<br>둘째 줄"))
        assertTrue(parse("<p>&nbsp;</p>").parts.isEmpty())
        val empty = noticeContent(LmsAnnouncement(1, 2, "수학", "시험", ""), school)
        assertNull(empty.original)
        assertTrue(empty.parts.isEmpty())
    }

    @Test fun dropsActiveContentAndUnsafeLinks() {
        val content = parse("""<script>hidden()</script><iframe>iframe</iframe>
            <a href="javascript:void(0)">본문</a><img src="file:///tmp/a" alt="그림">""")
        val text = (content.parts.single() as NoticePart.Text).html
        assertTrue(text.contains("본문"))
        assertTrue(text.contains("그림"))
        assertFalse(text.contains("hidden") || text.contains("href") || text.contains("iframe"))
    }

    @Test fun mergesAttachmentsByUrlAndPreservesDisplayName() {
        val dto = CanvasAnnouncementDto(id = 3, message = """<a href="/files/1/download">첨부</a>""",
            attachments = listOf(CanvasNoticeFileDto("/files/1/download", "시험.pdf"),
                CanvasNoticeFileDto(url = null), CanvasNoticeFileDto("file:///private")))
        val files = noticeContent(dto.toModel(emptyMap()), school).files
        assertEquals("시험.pdf", files.single().name)
        assertEquals(school + "files/1/download", files.single().url)
    }
}
