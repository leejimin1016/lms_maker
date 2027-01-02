package com.together.lmsalert.ui

import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.lms.model.NoticeFile
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.nodes.TextNode
import java.net.URI

internal sealed interface NoticePart {
    data class Text(val html: String) : NoticePart
    data class Image(val url: String, val alt: String, val link: String?) : NoticePart
}

internal data class NoticeContent(
    val parts: List<NoticePart>,
    val files: List<NoticeFile>,
    val original: String?,
)

private fun https(base: String, raw: String?): String? {
    val path = raw?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("#") } ?: return null
    return runCatching {
        val uri = URI(base).resolve(path.replace(" ", "%20"))
        require(uri.scheme.equals("https", true) && uri.host != null && uri.rawUserInfo == null)
        uri.toASCIIString()
    }.getOrNull()
}

internal fun noticeContent(notice: LmsAnnouncement, school: String): NoticeContent {
    val original = https(school, notice.htmlUrl)
    val base = original ?: school
    val parts = mutableListOf<NoticePart>()
    val files = linkedMapOf<String, NoticeFile>()
    fun addFile(url: String, name: String) {
        val safeName = name.substringAfterLast('/').substringAfterLast('\\').trim().ifBlank { "첨부파일" }
        files.putIfAbsent(url, NoticeFile(safeName, url))
    }
    notice.attachments.forEach { file -> https(base, file.url)?.let { addFile(it, file.name) } }
    // Only emit supported text formatting. Scripts, embedded pages and event handlers never reach the UI.
    val body = Jsoup.parseBodyFragment(notice.message).body()
    body.select("script,style,iframe,object,template,noscript").remove()
    val html = StringBuilder()
    val wrappers = mutableListOf<Pair<String, String>>()
    fun flush() {
        val block = html.toString() + wrappers.asReversed().joinToString("") { it.second }
        if (Jsoup.parseBodyFragment(block).text().isNotBlank()) parts.add(NoticePart.Text(block))
        html.clear()
        wrappers.forEach { html.append(it.first) }
    }
    fun newline() {
        if (html.isNotEmpty() && !html.endsWith("<br>")) html.append("<br>")
    }
    fun render(element: Element, depth: Int) {
        if (depth > 80) {
            html.append(Entities.escape(element.text()))
            return
        }
        val tag = element.normalName()
        if (tag == "img") {
            val alt = element.attr("alt").ifBlank { "공지 이미지" }
            val src = https(base, element.attr("src"))
            if (src == null) html.append(Entities.escape(alt)) else {
                flush()
                parts.add(NoticePart.Image(src, alt, https(base, element.closest("a")?.attr("href"))))
            }
            return
        }
        if (element.isBlock || tag == "br") newline()
        if (tag == "li") {
            val index = element.elementSiblingIndex() + 1
            html.append(if (element.parent()?.normalName() == "ol") "$index. " else "• ")
        }
        val link = if (tag == "a") https(base, element.attr("href")) else null
        if (link != null && (element.hasAttr("download") || element.hasClass("instructure_file_link") ||
                URI(link).path.orEmpty().endsWith("/download"))) {
            addFile(link, element.attr("download").ifBlank { element.text() })
        }
        val wrap = when {
            link != null -> "<a href=\"${Entities.escape(link)}\">" to "</a>"
            tag in setOf("b", "strong", "h1", "h2", "h3", "h4", "th") -> "<b>" to "</b>"
            tag in setOf("em", "i") -> "<i>" to "</i>"
            tag in setOf("u", "s", "sub", "sup", "small") -> "<$tag>" to "</$tag>"
            else -> null
        }
        if (wrap != null) {
            html.append(wrap.first)
            wrappers.add(wrap)
        }
        for (node in element.childNodes()) {
            when (node) {
                is TextNode -> {
                    val escaped = Entities.escape(node.wholeText)
                    html.append(if (element === body || tag == "pre") escaped.replace("\n", "<br>") else escaped)
                }
                is Element -> render(node, depth + 1)
            }
        }
        if (wrap != null) html.append(wrappers.removeAt(wrappers.lastIndex).second)
        if (tag == "td" || tag == "th") html.append(" &nbsp; ")
        if (element.isBlock) newline()
    }
    render(body, 0)
    flush()
    return NoticeContent(parts, files.values.toList(), original)
}
