@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.notiradar.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.work.WorkInfo
import com.notiradar.app.RadarApplication
import com.notiradar.app.data.DdlItem
import com.notiradar.app.data.DigestReport
import com.notiradar.app.data.RawNotification
import com.notiradar.app.domain.DigestSettings
import com.notiradar.app.domain.NotificationSource
import com.notiradar.app.service.RadarKeepAliveService
import com.notiradar.app.service.RadarNotificationListenerService
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardScreen(
    radar: RadarApplication,
    hasAccess: Boolean,
    onSettings: () -> Unit,
    onGuide: () -> Unit,
    onApi: () -> Unit,
    onCalendar: (DdlItem) -> Unit,
    onTaskState: (Long, String) -> Unit,
    onCopyDigest: (String) -> Unit,
    onShareDigest: (String) -> Unit,
) {
    val priority by radar.priorityNotifications.collectAsStateWithLifecycle(emptyList())
    val deadlines by radar.deadlineItems.collectAsStateWithLifecycle(emptyList())
    val reports by radar.digestReports.collectAsStateWithLifecycle(emptyList())
    val noise by radar.preferences.noiseToday.collectAsStateWithLifecycle(0)
    val pending by radar.pendingCount.collectAsStateWithLifecycle(0)
    val settings by radar.preferences.digestSettings.collectAsStateWithLifecycle(DigestSettings())
    val workList by radar.digestScheduler.manualWork.collectAsStateWithLifecycle(emptyList())
    val listenerConnected by RadarNotificationListenerService.connected.collectAsStateWithLifecycle()
    val foregroundRunning by RadarKeepAliveService.running.collectAsStateWithLifecycle()
    val work = workList.firstOrNull { !it.state.isFinished } ?: workList.firstOrNull()
    val scope = rememberCoroutineScope()
    var submitting by remember { mutableStateOf(false) }
    var launchError by remember { mutableStateOf(false) }
    val busy = submitting || work?.state?.isFinished == false
    val clock = dashboardClock()
    val activeItems = deadlines.filter { it.status == "PENDING" }
    val archivedItems = deadlines.filter { it.status != "PENDING" }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showAllPriority by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Column {
                    TopAppBar(title = { Text("NotiRadar") }, actions = {
                        TextButton(onClick = onSettings) { Text("设置") }
                    })
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val badge = when {
                            !hasAccess -> "通知使用权未开启"
                            !listenerConnected -> "等待监听连接"
                            foregroundRunning -> "前台值守中"
                            else -> "通知监听已连接"
                        }
                        StatusTag(badge, hasAccess && listenerConnected)
                        Button(
                            enabled = !busy,
                            onClick = {
                                if (!settings.hasApiKey) {
                                    onApi()
                                } else {
                                    submitting = true
                                    launchError = false
                                    scope.launch {
                                        try {
                                            radar.digestScheduler.runDigestNow()
                                        } catch (_: IllegalStateException) {
                                            launchError = true
                                        } finally {
                                            submitting = false
                                        }
                                    }
                                }
                            },
                        ) { Text(if (busy) "简报处理中" else "立即生成简报") }
                    }
                }
            }
        },
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "state") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("待总结 $pending 条 · 今日拦截 $noise 条", style = MaterialTheme.typography.bodyMedium)
                    (if (launchError) "暂时无法安排提炼，请重试。" else digestStatus(work))?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!hasAccess) TextButton(onClick = onGuide) { Text("打开权限引导") }
                }
            }
            item(key = "priority-title") { SectionHeading("高优指令") }
            if (priority.isEmpty()) item(key = "priority-empty") { EmptyCard("暂无提及消息或 VIP 消息。") }
            items(if (showAllPriority) priority else priority.take(3), key = { "priority-${it.id}" }) { notification ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    NotificationContent(notification, highlight = true, modifier = Modifier.padding(14.dp))
                }
            }
            if (priority.size > 3) item(key = "priority-more") {
                TextButton(onClick = { showAllPriority = !showAllPriority }) {
                    Text(if (showAllPriority) "收起高优消息" else "查看最近 ${priority.size} 条高优消息")
                }
            }
            item(key = "ddl-title") { SectionHeading("DDL 雷达") }
            if (activeItems.isEmpty()) item(key = "ddl-empty") { EmptyCard("暂无待完成的截止事项。") }
            items(activeItems, key = { "ddl-${it.id}" }) {
                DeadlineCard(it, clock, onCalendar, onTaskState)
            }
            if (archivedItems.isNotEmpty()) {
                item(key = "archive") {
                    TextButton(onClick = { showArchived = !showArchived }) {
                        Text(if (showArchived) "收起已处理事项" else "已处理事项（${archivedItems.size}）")
                    }
                }
                if (showArchived) {
                    items(archivedItems, key = { "ddl-${it.id}" }) {
                        DeadlineCard(it, clock, onCalendar, onTaskState)
                    }
                }
            }
            item(key = "report-title") { SectionHeading("30 秒跨群日报") }
            if (reports.isEmpty()) item(key = "report-empty") { EmptyCard("生成简报后，这里会按批次显示。") }
            items(reports, key = { "report-${it.id}" }) { ReportCard(it, radar, onCopyDigest, onShareDigest) }
        }
    }
}

@Composable
private fun DeadlineCard(
    item: DdlItem,
    clock: Long,
    onCalendar: (DdlItem) -> Unit,
    onTaskState: (Long, String) -> Unit,
) {
    var expanded by rememberSaveable(item.id) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium)
            if (item.status == "PENDING" && item.dueTimeMillis != null) {
                val overdue = item.dueTimeMillis < clock
                Text(
                    deadlineCountdown(item.dueTimeMillis, clock),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
            val deadline = item.dueTimeMillis?.let { formatLocal(it) }
                ?: item.dueTimeText.ifBlank { "时间待确认" }
            Text("截止 · $deadline", style = MaterialTheme.typography.bodyMedium)
            if (item.dueTimeMillis == null && !item.isAddedToCalendar && item.status == "PENDING") {
                Text("精确时间待确认，可在日历编辑页调整。", style = MaterialTheme.typography.bodySmall)
            }
            item.location?.takeIf { it.isNotBlank() }?.let { Text("地点 · $it") }
            item.requirements?.takeIf { it.isNotBlank() }?.let { Text("提交要求 · $it") }
            if (item.isAddedToCalendar) StatusTag("已入日历", true)
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HorizontalDivider()
                    Text(item.sourceGroup, style = MaterialTheme.typography.labelLarge)
                    Text(item.sourceQuote)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起原文" else "查看原文") }
                if (item.status == "PENDING") {
                    if (!item.isAddedToCalendar) TextButton(onClick = { onCalendar(item) }) { Text("加入日历") }
                    FilledTonalButton(onClick = { onTaskState(item.id, "DONE") }) { Text("完成") }
                    TextButton(onClick = { onTaskState(item.id, "DISMISSED") }) { Text("忽略") }
                } else {
                    StatusTag(if (item.status == "DONE") "已完成" else "已忽略", item.status == "DONE")
                    TextButton(onClick = { onTaskState(item.id, "PENDING") }) { Text("恢复待办") }
                }
            }
        }
    }
}

@Composable
private fun ReportCard(
    report: DigestReport,
    radar: RadarApplication,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    var expanded by rememberSaveable(report.id) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${slotLabel(report.slotType)} · ${formatLocal(report.createdAt)}", style = MaterialTheme.typography.titleMedium)
            Text(
                report.summaryMarkdown,
                maxLines = if (expanded) Int.MAX_VALUE else 6,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "收起原始通知" else "查看原始通知")
                }
                TextButton(onClick = { onCopy(digestMarkdown(report)) }) { Text("复制 Markdown") }
                TextButton(onClick = { onShare(digestMarkdown(report)) }) { Text("分享") }
            }
            if (expanded) {
                val flow = remember(report.id) { radar.batchNotifications(report.id) }
                val records by flow.collectAsStateWithLifecycle(null)
                records?.let { rows ->
                    if (rows.size < report.rawCount) {
                        Text("已保留 ${rows.size} / ${report.rawCount} 条原始通知。", style = MaterialTheme.typography.bodySmall)
                    }
                    rows.forEach {
                        HorizontalDivider()
                        NotificationContent(it, highlight = false, modifier = Modifier.padding(vertical = 4.dp))
                    }
                }
            }
        }
    }
}

private fun slotLabel(slotType: String): String = when (slotType) {
    "NOON" -> "午休"
    "EVENING" -> "傍晚"
    "NIGHT" -> "睡前"
    else -> "手动"
}

private fun digestMarkdown(report: DigestReport): String = buildString {
    appendLine("# ${slotLabel(report.slotType)}跨群日报")
    appendLine()
    appendLine(formatLocal(report.createdAt))
    appendLine()
    append(report.summaryMarkdown)
}

@Composable
internal fun NotificationContent(notification: RawNotification, highlight: Boolean, modifier: Modifier = Modifier) {
    val app = NotificationSource.entries.firstOrNull { it.id == notification.sourceApp }?.displayName
        ?: notification.sourceApp
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val group = notification.conversationTitle.ifBlank { "未识别会话" }
        val sender = notification.senderName.ifBlank { "未知发送人" }
        Text("$group · $sender", style = MaterialTheme.typography.titleSmall)
        val tags = listOfNotNull(if (notification.isAtMe) "提及" else null, if (notification.isVip) "VIP" else null)
        val time = formatLocal(notification.timestamp)
        Text(
            (listOf(app, time) + if (highlight) tags else emptyList()).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
        )
        Text(notification.content)
    }
}

@Composable
internal fun SectionHeading(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun EmptyCard(label: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun StatusTag(label: String, positive: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (positive) colors.primaryContainer else colors.surfaceVariant,
        contentColor = if (positive) colors.onPrimaryContainer else colors.onSurfaceVariant,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Text(label, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun dashboardClock(): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(15_000)
            }
        }
    }
    return now
}

internal fun formatLocal(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))

internal fun deadlineCountdown(deadline: Long, now: Long): String {
    if (deadline == now) return "已到截止时间"
    val duration = Duration.between(Instant.ofEpochMilli(now), Instant.ofEpochMilli(deadline)).abs()
    val minutes = duration.toMinutes()
    val detail = when {
        minutes >= 1440 -> "${minutes / 1440} 天 ${minutes % 1440 / 60} 小时"
        minutes >= 60 -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
        minutes > 0 -> "$minutes 分钟"
        else -> "不足 1 分钟"
    }
    return if (deadline < now) "已逾期 $detail" else "剩余 $detail"
}

internal fun digestStatus(work: WorkInfo?): String? = when (work?.state) {
    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "等待联网或系统调度。"
    WorkInfo.State.RUNNING -> "正在生成简报。"
    WorkInfo.State.SUCCEEDED -> when (work.outputData.getString("status")) {
        "empty" -> "没有待总结的新消息。"
        "saved" -> "简报已保存。"
        else -> null
    }
    WorkInfo.State.FAILED -> when (work.outputData.getString("status")) {
        "unconfigured" -> "请重新保存 API Key。"
        "response" -> "模型未返回可读取的日报，可重试。"
        "http" -> "接口请求失败，请检查模型配置。"
        "network" -> "网络请求失败，请稍后重试。"
        else -> "本次提炼未完成，请重试。"
    }
    else -> null
}
