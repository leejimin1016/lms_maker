package com.together.lmsalert.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.together.lmsalert.lms.model.LmsAnnouncement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

// Local extractive TextRank: rank original sentences by shared terms, never generate missing facts.
private fun summarize(text: String): List<String> {
    val doc = Jsoup.parse(text.take(150000))
    doc.select("br, p, li, tr, div").forEach { it.before(org.jsoup.nodes.TextNode("\n")) }
    val sentences = doc.wholeText().split(Regex("\\n+|(?<=[.!?])\\s+")).map { it.trim() }
        .filter { it.length > 1 }.distinct().take(140)
    val terms = sentences.map { s -> Regex("[가-힣a-zA-Z0-9]{2,}").findAll(s.lowercase()).map { it.value }.toSet() }
    val graph = terms.mapIndexed { i, words ->
        terms.mapIndexed { j, other ->
            if (i == j) 0.0 else words.intersect(other).size.toDouble() / (words.size + other.size + 1)
        }
    }
    val totals = graph.map { it.sum().coerceAtLeast(0.001) }
    var rank = List(terms.size) { 1.0 }
    repeat(12) {
        rank = terms.indices.map { i -> 0.15 + 0.85 * terms.indices.sumOf { j -> rank[j] * graph[j][i] / totals[j] } }
    }
    return listOf(
        "일정" to Regex("\\d{1,2}월|\\d{1,2}일|\\d{1,2}[:./-]\\d{1,2}|오늘|내일|매주|월요일|화요일|수요일|목요일|금요일"),
        "준비물" to Regex("준비물|준비해|지참|가져오|필수 장비"),
        "제출 방법" to Regex("제출 방법|업로드|제출처|이메일|메일로|온라인 제출|방문 제출|제출 양식|제출 경로|으로 제출")
    ).map { (label, pattern) ->
        val evidence = sentences.indices.filter { pattern.containsMatchIn(sentences[it]) }
            .sortedByDescending { rank[it] }.take(2).sorted().joinToString("\n") { sentences[it] }
        "$label · " + evidence.ifBlank { "미기재" }
    }
}

@Composable
internal fun SummaryPanel(notice: LmsAnnouncement, url: String?, open: (String?) -> Unit) {
    var visible by remember(notice) { mutableStateOf(false) }
    TextButton({ visible = !visible }) { Text(if (visible) "요약 접기" else "기기에서 공지 요약") }
    if (!visible) return
    val rows by produceState<List<String>?>(null, notice) {
        value = withContext(Dispatchers.Default) {
            runCatching { summarize(notice.title + "\n" + notice.message) }.getOrElse { listOf("요약 실패 · 아래 원문을 확인해 주세요.") }
        }
    }
    rows?.forEach { Text(it) } ?: LinearProgressIndicator()
    if (url != null) TextButton({ open(url) }) { Text("원문에서 확인 ↗") }
}
