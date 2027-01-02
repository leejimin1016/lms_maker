package com.together.lmsalert.ui

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.model.LmsAnnouncement
import com.together.lmsalert.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Recheck the origin on each redirect. Never forward LMS cookies to a file host.
internal fun noticeClient(school: String): OkHttpClient {
    val origin = school.toHttpUrl()
    return OkHttpClient.Builder().followSslRedirects(false).addNetworkInterceptor { chain ->
        val request = chain.request()
        val url = request.url
        val builder = request.newBuilder().removeHeader("Cookie")
        if (url.isHttps && url.host == origin.host && url.port == origin.port) {
            CookieManager.getInstance().getCookie(url.toString())?.let { builder.header("Cookie", it) }
        }
        chain.proceed(builder.build())
    }.build()
}

internal suspend fun saveAttachment(context: Context, client: OkHttpClient, url: String, destination: Uri) =
    withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code in listOf(401, 403)) error("로그인 또는 열람 권한이 필요해요.")
            if (response.code in listOf(404, 410)) error("삭제되었거나 찾을 수 없는 파일이에요.")
            check(response.isSuccessful) { "다운로드 실패" }
            val body = checkNotNull(response.body)
            check(body.contentType()?.subtype != "html" || response.header("Content-Disposition") != null) { "로그인 상태를 확인해 주세요." }
            checkNotNull(context.contentResolver.openOutputStream(destination)).use { output ->
                body.byteStream().copyTo(output)
            }
        }
    }

@Composable
internal fun NoticeDetail(
    notice: LmsAnnouncement,
    onOpenLink: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val school = LmsConfig.baseUrl
    val content = remember(notice, school) { noticeContent(notice, school) }
    val client = remember(school) { noticeClient(school) }
    val loader = remember(client) {
        ImageLoader.Builder(context).okHttpClient(client).diskCache(null).build()
    }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }

    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val url = pending
        if (uri == null || url == null) pending = null
        else scope.launch {
            val saved = runCatching { saveAttachment(context, client, url, uri) }.isSuccess
            pending = null
            Toast.makeText(context, if (saved) "첨부파일을 저장했어요." else
                "저장하지 못했어요. 학교 LMS에서 로그인 상태를 확인해 주세요.", Toast.LENGTH_LONG).show()
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = AppBackground) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("‹ 뒤로", color = PrimaryBlue) }
                    Text("공지사항", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 18.sp)
                }
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item {
                        Card(shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(notice.courseName, color = PrimaryBlue, fontWeight = FontWeight.SemiBold)
                                Text(notice.title, fontSize = 22.sp, lineHeight = 30.sp,
                                    color = TextPrimary, fontWeight = FontWeight.Bold)
                                notice.postedAt?.let {
                                    Text(it.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")),
                                        color = TextSecondary, fontSize = 13.sp)
                                }
                                SummaryPanel(notice, content.original, onOpenLink)
                                HorizontalDivider()
                                if (content.parts.isEmpty()) {
                                    Text("학교 LMS에서 공지 본문을 제공하지 않았어요.", color = TextSecondary)
                                }
                                content.parts.forEach { part ->
                                    when (part) {
                                        is NoticePart.Text -> {
                                            val richText = remember(part) {
                                                AnnotatedString.fromHtml(
                                                    htmlString = part.html.trim().removeSuffix("<br>"),
                                                    linkStyles = TextLinkStyles(style = SpanStyle(color = PrimaryBlue)),
                                                    linkInteractionListener = { link ->
                                                        if (link is LinkAnnotation.Url) onOpenLink(link.url)
                                                    },
                                                )
                                            }
                                            SelectionContainer {
                                                Text(richText, color = TextPrimary, fontSize = 16.sp, lineHeight = 26.sp)
                                            }
                                        }
                                        is NoticePart.Image -> SubcomposeAsyncImage(
                                            model = part.url, imageLoader = loader, contentDescription = part.alt,
                                            modifier = Modifier.fillMaxWidth().clickable { onOpenLink(part.link ?: part.url) },
                                            loading = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
                                            error = { Text("${part.alt} · 이미지 열기", color = PrimaryBlue) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (content.files.isNotEmpty()) {
                        item { Text("첨부파일 ${content.files.size}개", fontWeight = FontWeight.Bold, color = TextPrimary) }
                        items(content.files) { file ->
                            Card(shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = CardSurface)) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(file.name, Modifier.weight(1f), color = TextPrimary)
                                    TextButton(enabled = pending == null, onClick = {
                                        pending = file.url
                                        picker.launch(file.name)
                                    }) { Text(if (pending == file.url) "저장 중…" else "다운로드", color = PrimaryBlue) }
                                }
                            }
                        }
                    }
                    content.original?.let { url ->
                        item {
                            OutlinedButton(onClick = { onOpenLink(url) }, modifier = Modifier.fillMaxWidth()) {
                                Text("LMS에서 원문 보기 ↗", color = PrimaryBlue)
                            }
                        }
                    }
                }
            }
        }
    }
}
