package com.together.lmsalert.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.together.lmsalert.AppPreferences
import com.together.lmsalert.LmsAlertApp
import com.together.lmsalert.sync.noticeToken
import com.together.lmsalert.lms.LmsConfig
import com.together.lmsalert.lms.api.LmsAdapterFactory
import com.together.lmsalert.sync.SyncState
import com.together.lmsalert.sync.SyncPhase
import com.together.lmsalert.lms.model.*
import com.together.lmsalert.ui.theme.*
import kotlinx.coroutines.delay
import java.time.*
import java.time.format.DateTimeFormatter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

private enum class Panel(val title: String) {
    COMPLETED("앱에서 완료한 과제"), TASKS("과제 전체"), CLASSES("미시청 온라인 강의"), NEWS("과목 공지"), ALERTS("알림")
}

private val urgent = Color(0xFFC23F23)
@Composable
internal fun rememberDeadlineClock(tasks: List<LmsAssignment>): ZonedDateTime {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val current by produceState(ZonedDateTime.now(), lifecycle, tasks) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now()
                value = now
                delay(nextTickMillis(now, tasks))
            }
        }
    }
    return current
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    loggedIn: Boolean,
    syncState: SyncState,
    pendingNotice: String?,
    onNoticeHandled: () -> Unit,
    onToggleCompletion: (LmsAssignment) -> Unit,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val fetchResult = syncState.data
    val refreshing = syncState.phase == SyncPhase.RUNNING
    val expired = syncState.phase == SyncPhase.EXPIRED
    val partial = syncState.phase == SyncPhase.PARTIAL
    var showFailure by remember(syncState.phase) {
        mutableStateOf(expired || syncState.phase == SyncPhase.FAILED)
    }
    val lastSuccess = syncState.lastSuccess?.atZone(ZoneId.systemDefault())
        ?.format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")) ?: "아직 없음"
    val now = rememberDeadlineClock(fetchResult?.assignments.orEmpty())
    val context = LocalContext.current
    val preferences = remember { AppPreferences(context) }
    val catalog = remember(fetchResult) { CourseCatalog(fetchResult) }
    val storageKey = hiddenCourseKey(LmsConfig.baseUrl, fetchResult?.accountId)
    var hidden by remember(storageKey, loggedIn, LmsConfig.baseUrl) {
        mutableStateOf(preferences.hiddenCourses(storageKey))
    }
    var selectedCourse by remember(storageKey, loggedIn, LmsConfig.baseUrl) { mutableStateOf<Long?>(null) }
    val filter = CourseFilter(selectedCourse?.takeIf { it in catalog.options }, hidden)
    val changeFilter: (CourseFilter) -> Unit = { next ->
        selectedCourse = next.selected
        if (hidden != next.hidden) {
            hidden = next.hidden
            preferences.saveHiddenCourses(storageKey, hidden)
        }
    }
    val visible = remember(fetchResult, filter) { fetchResult?.let { catalog.visible(it, filter) } }
    val feed = remember(visible, now) { HomeFeed(visible, now) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    val openAssignment: (String?) -> Unit = { url ->
        context.startActivity(com.together.lmsalert.AssignmentActivity.intentFor(context, url))
    }
    val handler = LocalUriHandler.current
    val open: (String?) -> Unit = { url ->
        val link = url?.takeIf { it.startsWith("https://", true) }
        if (link == null || runCatching { handler.openUri(link) }.isFailure) {
            Toast.makeText(context, "링크를 열 수 없어요. 학교 LMS에서 확인해 주세요.", Toast.LENGTH_LONG).show()
        }
    }
    val user = fetchResult?.userName?.trim().orEmpty()
    val prefs = context.getSharedPreferences("home_read", Context.MODE_PRIVATE)
    val account = "${LmsConfig.baseUrl}|${preferences.loginId}|$user"
    var read by remember(account) { mutableStateOf(prefs.getStringSet(account, null).orEmpty()) }
    fun key(n: LmsAnnouncement) = "${n.courseId}:${n.id}"
    val unread = feed.news.filterNot { key(it) in read }
    var detail by remember(account) { mutableStateOf<LmsAnnouncement?>(null) }
    val showNews: (LmsAnnouncement) -> Unit = { n ->
        read = read + key(n)
        prefs.edit().putStringSet(account, read).apply()
        detail = n
    }
    LaunchedEffect(pendingNotice, fetchResult, syncState.phase, loggedIn) {
        val target = pendingNotice ?: return@LaunchedEffect
        if (loggedIn && (syncState.phase == SyncPhase.IDLE || refreshing) && fetchResult == null) {
            return@LaunchedEffect
        }
        val match = fetchResult?.let { result ->
            val session = (context.applicationContext as LmsAlertApp).container.cookieStore.sessionId()
            result.announcements.firstOrNull { noticeToken(LmsConfig.baseUrl, session, result, it) == target }
        }
        if (loggedIn && match != null) {
            panel = null
            showNews(match)
        } else if (loggedIn && refreshing) {
            return@LaunchedEffect
        } else {
            Toast.makeText(context, "현재 계정에서 이 공지를 찾을 수 없어요.", Toast.LENGTH_LONG).show()
        }
        onNoticeHandled()
    }
    val noData = if (!loggedIn) "로그인 후 확인할 수 있어요." else syncState.message ?: "조회 결과가 없어요."
    val provider = fetchResult?.provider ?: LmsAdapterFactory.providerFor(LmsConfig.baseUrl)
    val tasks = syncState.featureStatus(provider, LmsFeature.ASSIGNMENTS)
    val submissions = syncState.featureStatus(provider, LmsFeature.SUBMISSIONS,
        unknownSubmissions = feed.tasks.size == 0 && feed.unverified.size > 0)
    val listOnly = tasks != FeatureStatus.UNSUPPORTED && (submissions == FeatureStatus.UNSUPPORTED || submissions == FeatureStatus.UNKNOWN)
    val news = syncState.featureStatus(provider, LmsFeature.NEWS)
    val lectures = syncState.featureStatus(provider, LmsFeature.PROGRESS)
    val newsEmpty = when {
        loggedIn && news == FeatureStatus.UNSUPPORTED -> "이 학교의 공지 조회는 앱에서 지원하지 않아요."
        news == FeatureStatus.FAILED -> "공지 조회 실패 · 다시 시도해 주세요."
        news == FeatureStatus.EXPIRED -> noData
        fetchResult == null -> noData
        else -> null
    }
    val taskEmpty = when {
        loggedIn && tasks == FeatureStatus.UNSUPPORTED -> "이 학교의 과제 조회는 앱에서 지원하지 않아요."
        tasks == FeatureStatus.FAILED -> "일부 과제 정보를 확인할 수 없어요."
        fetchResult == null || tasks == FeatureStatus.EXPIRED -> noData
        listOnly && feed.unverified.size == 0 -> "조회된 과제가 없어요."
        feed.unverified.size > 0 ->
            "제출 여부가 확인되지 않은 과제는 별도로 표시해요."
        else -> null
    }
    val lectureEmpty = when {
        fetchResult == null -> noData
        lectures == FeatureStatus.UNSUPPORTED -> "강의 진도는 학교 LMS에서 확인해 주세요."
        lectures == FeatureStatus.FAILED || lectures == FeatureStatus.EXPIRED -> noData
        else -> "미시청 강의가 없어요."
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = if (expired || !loggedIn) onOpenLogin else onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (user.isEmpty()) "안녕하세요 👋" else "안녕하세요, ${user}님 👋",
                        fontWeight = FontWeight.Bold, fontSize = 22.sp, color = TextPrimary)
                    Hint("오늘도 화이팅하세요!")
                }
                IconButton({ panel = Panel.ALERTS }) {
                    Icon(Icons.Filled.Notifications, "알림", tint = PrimaryBlue)
                }
            }
            CoursePicker(catalog.options, filter, changeFilter)
            Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFF204AC5), PrimaryBlue)),
                RoundedCornerShape(22.dp)).padding(vertical = 18.dp)) {
                val counts = listOf(
                    if (listOnly) Triple("과제", tasks.count(feed.unverified.size + feed.tasks.size), Panel.TASKS)
                    else Triple("미제출 과제", submissions.count(feed.tasks.size), Panel.TASKS),
                    Triple("미시청 강의", lectures.count(feed.lectures?.size ?: 0), Panel.CLASSES),
                    Triple("새 공지", news.count(unread.size), Panel.NEWS)
                )
                counts.forEach { (label, count, target) ->
                    Column(Modifier.weight(1f).clickable { panel = target }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
                        val display = if (loggedIn) count else "—"
                        Text(display, color = Color.White, fontSize = if (display.endsWith("개")) 23.sp else 16.sp,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }
            if (!loggedIn) Button(onOpenLogin, Modifier.fillMaxWidth()) { Text("학교 LMS 로그인") }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Hint("마지막 전체 동기화 $lastSuccess")
                    if (partial) {
                        TextButton(onClick = { showFailure = true }) { Text("일부 갱신 실패 · 상세 보기") }
                    } else if (syncState.phase == SyncPhase.OFFLINE) {
                        Text(syncState.message.orEmpty(), color = PrimaryBlue, fontSize = 13.sp)
                    } else syncState.message?.let { Hint(it) }
                    if (refreshing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                when (syncState.phase) {
                    SyncPhase.OFFLINE -> Unit
                    SyncPhase.EXPIRED -> TextButton(onOpenLogin) { Text("재로그인") }
                    SyncPhase.FAILED, SyncPhase.PARTIAL -> TextButton(onRefresh) { Text("재시도") }
                    else -> IconButton(onRefresh, enabled = !refreshing) {
                        Icon(Icons.Filled.Refresh, "새로고침", tint = PrimaryBlue)
                    }
                }
            }
            if (loggedIn) {
                val webFeatures = provider.webOnly.filterNot { (it == LmsFeature.PROGRESS && feed.lectures != null) || (it == LmsFeature.SUBMISSIONS && submissions != FeatureStatus.UNSUPPORTED) || (it == LmsFeature.TIMETABLE && !fetchResult?.meetings.isNullOrEmpty()) }
                if (webFeatures.isNotEmpty()) {
                    Hint("앱 미지원 · " + webFeatures.joinToString(", ") { it.label })
                    TextButton(onClick = { open(LmsConfig.baseUrl) }) { Text("학교 LMS에서 확인 ↗", color = PrimaryBlue) }
                }
            }
            if (!loggedIn || (tasks != FeatureStatus.UNSUPPORTED && !listOnly)) {
                Block("🔥 오늘 마감") {
                    if (feed.tasks.today.isEmpty()) Hint(taskEmpty ?: "오늘 마감할 과제가 없어요.")
                    feed.tasks.today.forEach { task -> TaskRow(task, now, openAssignment, onToggleCompletion, true) }
                }
                if (feed.tasks.available.isNotEmpty()) {
                    Block("기한 후 제출 가능", { panel = Panel.TASKS }) {
                        feed.tasks.available.take(3).forEach { TaskRow(it, now, openAssignment, onToggleCompletion) }
                    }
                }
                Block("📚 다가오는 과제", { panel = Panel.TASKS }) {
                    if (feed.tasks.upcoming.isEmpty()) Hint(taskEmpty ?: "예정된 과제가 없어요.")
                    feed.tasks.preview.forEach { TaskRow(it, now, openAssignment, onToggleCompletion) }
                    feed.tasks.secondary.forEach { (label, rows) ->
                        if (rows.isNotEmpty()) TextButton({ panel = Panel.TASKS }) {
                            Text("$label ${rows.size}개 보기")
                        }
                    }
                }
            }
            if (feed.unverified.size > 0 || (loggedIn && listOnly)) {
                val section = if (listOnly) "📚 과제" else "제출 확인 필요 ${feed.unverified.size}개"
                Block(section, { panel = Panel.TASKS }) {
                    if (feed.unverified.size == 0) Hint(taskEmpty ?: "조회된 과제가 없어요.")
                    else Hint("제출 여부는 학교 LMS에서 확인해 주세요.")
                    feed.unverified.ordered.take(3).forEach { TaskRow(it, now, openAssignment, onToggleCompletion) }
                }
            }
            if (feed.completed.isNotEmpty()) {
                TextButton({ panel = Panel.COMPLETED }) { Text("앱에서 완료한 과제 ${feed.completed.size}개 · 보기 및 되돌리기") }
            }
            Block("🎬 미시청 온라인 강의", { panel = Panel.CLASSES }) {
                if (feed.lectures.isNullOrEmpty()) Hint(lectureEmpty)
                feed.lectures.orEmpty().take(2).forEach { LectureRow(it, open) }
            }
            Block("📢 새로운 공지", { panel = Panel.NEWS }) {
                if (unread.isEmpty()) Hint(newsEmpty ?: "새 공지가 없어요.")
                unread.take(3).forEach { NewsRow(it, true, showNews) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    panel?.let { selected ->
        ModalBottomSheet(onDismissRequest = { panel = null }) {
            LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Text(selected.title, fontWeight = FontWeight.Bold, fontSize = 22.sp) }
                item { CoursePicker(catalog.options, filter, changeFilter) }
                val webOnly = when (selected) {
                    Panel.TASKS -> tasks == FeatureStatus.UNSUPPORTED
                    Panel.NEWS -> news == FeatureStatus.UNSUPPORTED
                    Panel.CLASSES -> lectures == FeatureStatus.UNSUPPORTED
                    Panel.COMPLETED, Panel.ALERTS -> false
                }
                if (loggedIn && webOnly) item {
                    TextButton(onClick = { open(LmsConfig.baseUrl) }) { Text("학교 LMS에서 확인 ↗", color = PrimaryBlue) }
                }
                when (selected) {
                    Panel.COMPLETED -> {
                        item { Hint("앱에서만 완료로 표시해요. LMS 제출 상태는 바뀌지 않아요.") }
                        if (feed.completed.isEmpty()) item { Hint("앱에서 완료한 과제가 없어요.") }
                        items(feed.completed) { TaskRow(it, now, openAssignment, onToggleCompletion) }
                    }
                    Panel.TASKS -> {
                        if (feed.completed.isNotEmpty()) item {
                            TextButton({ panel = Panel.COMPLETED }) { Text("앱에서 완료한 과제 ${feed.completed.size}개 보기") }
                        }
                        item { Hint(taskEmpty ?: "미제출 과제 ${feed.tasks.size}개") }
                        taskGroups(feed.tasks, now, openAssignment, onToggleCompletion)
                        if (feed.unverified.size > 0) {
                            item { HorizontalDivider() }
                            item { Hint("제출 확인 필요 ${feed.unverified.size}개") }
                            taskGroups(feed.unverified, now, openAssignment, onToggleCompletion)
                        }
                    }
                    Panel.CLASSES -> {
                        if (feed.lectures.isNullOrEmpty()) item { Hint(lectureEmpty) }
                        items(feed.lectures.orEmpty()) { LectureRow(it, open) }
                    }
                    Panel.NEWS -> {
                        if (feed.news.isEmpty()) item { Hint(newsEmpty ?: "공지가 없어요.") }
                        items(feed.news) { NewsRow(it, key(it) !in read, showNews) }
                    }
                    Panel.ALERTS -> {
                        if (feed.tasks.today.isEmpty() && unread.isEmpty()) item {
                            Hint(if (fetchResult == null) noData else "새 알림이 없어요.")
                        }
                        items(feed.tasks.today) { TaskRow(it, now, openAssignment, onToggleCompletion, true) }
                        items(unread) { NewsRow(it, true, showNews) }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }
    }
    detail?.let { n ->
        NoticeDetail(n, onOpenLink = open, onDismiss = { detail = null })
    }
    if (loggedIn && showFailure && detail == null && panel == null) {
        AlertDialog(
            onDismissRequest = { showFailure = false },
            containerColor = CardSurface,
            title = {
                val title = when {
                    expired -> "로그인 만료"
                    partial -> "일부 갱신 실패"
                    else -> "갱신 실패"
                }
                Text(title, color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(syncState.message.orEmpty(), color = TextPrimary)
                    if (syncState.lastSuccess != null) Hint("마지막 전체 동기화 $lastSuccess")
                }
            },
            confirmButton = {
                Button(onClick = {
                    showFailure = false
                    if (expired) onOpenLogin() else onRefresh()
                }, colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)) {
                    Text(if (expired) "재로그인" else "재시도")
                }
            },
            dismissButton = { TextButton({ showFailure = false }) { Text("닫기") } },
        )
    }
}

@Composable
private fun Hint(value: String) {
    Text(value, fontSize = 14.sp, color = TextSecondary)
}

@Composable
private fun Block(title: String, more: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(CardSurface, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            if (more != null) TextButton(more) { Text("전체 ›", color = PrimaryBlue) }
        }
        content()
    }
}

private fun LazyListScope.taskGroups(tasks: DeadlineGroups, now: ZonedDateTime, open: (String?) -> Unit, toggle: (LmsAssignment) -> Unit) {
    tasks.groups.forEach { (label, rows) ->
        if (rows.isNotEmpty()) {
            item { Text("$label · ${rows.size}개", fontWeight = FontWeight.Bold) }
            items(rows) { TaskRow(it, now, open, toggle) }
        }
    }
}

@Composable
internal fun CompletionButton(task: LmsAssignment, toggle: (LmsAssignment) -> Unit) {
    if (task.appCompleted || task.submissionState != SubmissionState.SUBMITTED) {
        TextButton(onClick = { toggle(task) }) {
            Text(if (task.appCompleted) "앱에서 완료 · 되돌리기" else "앱에서만 완료")
        }
    }
}

@Composable
private fun TaskRow(task: LmsAssignment, now: ZonedDateTime, open: (String?) -> Unit, toggle: (LmsAssignment) -> Unit, today: Boolean = false) {
    val due = task.dueAt?.atZone(now.zone)
    val deadline = deadlineTime(task.dueAt, now)
    val color = if (today) urgent else PrimaryBlue
    Column(Modifier.fillMaxWidth().clickable { open(task.htmlUrl) }.padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(task.courseName, Modifier.weight(1f), color = TextSecondary, fontSize = 13.sp)
            Text(deadline.badge, color = color, fontWeight = FontWeight.Bold)
        }
        Text(task.title, color = TextPrimary, fontWeight = FontWeight.SemiBold)
        deadline.caption?.let { Hint(it) }
        when (task.submissionState) {
            SubmissionState.PENDING -> Hint("미제출")
            SubmissionState.MISSING -> Text("제출 누락", color = urgent, fontWeight = FontWeight.Bold)
            SubmissionState.UNKNOWN -> Hint("제출 여부 확인 필요")
            SubmissionState.SUBMITTED -> Hint("LMS 제출 완료")
        }
        task.submissionDetail?.let { Hint(it) }
        CompletionButton(task, toggle)
        if (task.appCompleted) return@Column
        val late = if (due != null && !due.isAfter(now)) task.lateStatus(now.toInstant()) else null
        if (late != null) {
            val boundary = when (late) {
                LateStatus.OPEN -> task.closesAt
                LateStatus.FUTURE -> task.opensAt
                else -> null
            }
            val time = boundary?.atZone(now.zone)?.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            val suffix = if (time == null) "" else if (late == LateStatus.OPEN) " · $time 까지" else " · $time 부터"
            Text("추가 제출 · ${late.label}$suffix", color = if (late == LateStatus.OPEN) SuccessGreen else TextSecondary)
        }
        if (today || late == LateStatus.OPEN) {
            val hasLink = !task.htmlUrl.isNullOrBlank()
            Button({ open(task.htmlUrl) },
                Modifier.align(Alignment.End), colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)) {
                Text(if (hasLink) "제출하러 가기" else "과제 링크 안내")
            }
        }
    }
}

@Composable
private fun LectureRow(lecture: HomeLecture, open: (String?) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { open(lecture.url) }.padding(vertical = 8.dp)) {
        Text("${lecture.courseName} · ${lecture.week}", fontWeight = FontWeight.SemiBold)
        val deadline = lecture.deadline?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofPattern("MM.dd HH:mm"))
        Hint("인정 기한 ${deadline ?: "미제공"} · 출석 ${lecture.attendance ?: "미제공"}")
        val percent = lecture.percent?.takeIf { it in 0..100 }
        if (percent == null) Hint("진도 미제공") else Row(verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.weight(1f), color = PrimaryBlue)
            Text("$percent%", Modifier.padding(start = 10.dp), color = PrimaryBlue)
        }
    }
}

@Composable
private fun NewsRow(n: LmsAnnouncement, unread: Boolean, show: (LmsAnnouncement) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { show(n) }.padding(vertical = 6.dp)) {
        Hint(n.courseName)
        Text(if (unread) "●  ${n.title}" else n.title, color = if (unread) PrimaryBlue else TextPrimary)
    }
}
