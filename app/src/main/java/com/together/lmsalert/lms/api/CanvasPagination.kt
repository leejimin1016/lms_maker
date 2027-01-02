package com.together.lmsalert.lms.api

import okhttp3.HttpUrl
import java.io.IOException

private val linkEntry = Regex("""<([^>]*)>((?:[^",<]|"[^"]*")*)""")
private val relation = Regex(""";\s*rel\s*=\s*(?:"([^"]*)"|([^;\s]+))""", RegexOption.IGNORE_CASE)

// Keep Canvas cursors and query parameters intact. A malformed next link must never
// be mistaken for the end of a complete course snapshot.
internal fun nextCanvasPage(current: HttpUrl, headers: List<String>): HttpUrl? {
    var next: HttpUrl? = null
    for (header in headers) {
        var offset = 0
        for (entry in linkEntry.findAll(header)) {
            if (header.substring(offset, entry.range.first).trim().trim(',').isNotBlank()) {
                throw IOException("잘못된 Canvas 페이지 헤더")
            }
            offset = entry.range.last + 1
            val rel = relation.find(entry.groupValues[2]) ?: throw IOException("Canvas 페이지 관계 누락")
            val values = rel.groupValues[1].ifEmpty { rel.groupValues[2] }
            if (values.split(' ').none { it.equals("next", ignoreCase = true) }) continue
            val url = current.resolve(entry.groupValues[1]) ?: throw IOException("잘못된 다음 페이지 주소")
            if (url.scheme != current.scheme || url.host != current.host || url.port != current.port ||
                url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null ||
                url.encodedPath != current.encodedPath || (next != null && next != url)
            ) throw IOException("Canvas 페이지 주소가 일치하지 않습니다.")
            next = url
        }
        if (header.substring(offset).trim().trim(',').isNotBlank()) throw IOException("불완전한 Canvas 페이지 헤더")
    }
    return next
}
