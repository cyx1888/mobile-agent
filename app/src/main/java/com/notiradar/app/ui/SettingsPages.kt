package com.notiradar.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notiradar.app.data.DigestTokenUsage
import com.notiradar.app.data.NotificationRepository
import com.notiradar.app.data.VipRule
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageLayout(
    title: String,
    onBack: (() -> Unit)?,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = onBack) { Text("返回") }
                },
            )
        },
        bottomBar = bottomBar,
        content = content,
    )
}

@Composable
internal fun FormPage(
    title: String,
    onBack: (() -> Unit)?,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    PageLayout(title, onBack, bottomBar) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun SettingsMenu(
    onBack: () -> Unit,
    onApi: () -> Unit,
    onUsage: () -> Unit,
    onRules: () -> Unit,
    onGuide: () -> Unit,
    onCaptures: () -> Unit,
    localDataContent: @Composable () -> Unit,
) {
    FormPage("设置", onBack) {
        SettingLink("API配置与定时提炼", "配置模型接口、密钥和自动提炼时间", onApi)
        SettingLink("使用统计", "查看已保存简报的 Token 用量", onUsage)
        SettingLink("VIP 与黑名单", "管理关键联系人、关键词和屏蔽群", onRules)
        SettingLink("权限与保活", "通知使用权、前台值守和机型引导", onGuide)
        SettingLink("历史消息搜索", "按正文、群名或发送人检索本机记录", onCaptures)
        localDataContent()
    }
}

@Composable
internal fun UsageScreen(usage: DigestTokenUsage, onBack: () -> Unit) {
    FormPage("使用统计", onBack) {
        SectionHeading("累计 Token 用量")
        Text("输入  ${usage.prompt}")
        Text("输出  ${usage.completion}")
        Text("合计  ${usage.prompt + usage.completion}", style = MaterialTheme.typography.titleMedium)
        Text("仅统计已保存简报中接口返回的用量。", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SettingLink(title: String, description: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun CapturesScreen(repository: NotificationRepository, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val results = remember(repository, term) {
        if (term.isEmpty()) repository.latest else repository.search(term)
    }
    val notifications by results.collectAsStateWithLifecycle(emptyList())
    PageLayout("历史消息搜索", onBack) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    label = { Text("关键词、群名或发送人") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
            if (notifications.isEmpty()) {
                item(key = "empty") {
                    EmptyCard(if (term.isEmpty()) "暂无已保存的通知。" else "未找到匹配的通知。")
                }
            }
            items(notifications, key = { it.id }) { row ->
                Card(Modifier.fillMaxWidth()) { NotificationContent(row, highlight = false, modifier = Modifier.padding(14.dp)) }
            }
        }
    }
}

private enum class EditableRule(val code: String, val title: String, val label: String) {
    SENDER("VIP_SENDER", "关键联系人", "发送人昵称"),
    KEYWORD("VIP_KEYWORD", "关键词", "通知关键词"),
    BLACKLIST("GROUP_BLACKLIST", "屏蔽群", "群名"),
}

@Composable
internal fun RulesScreen(
    rules: List<VipRule>,
    onBack: () -> Unit,
    onAdd: suspend (String, String) -> Unit,
    onDelete: suspend (Long) -> Unit,
) {
    FormPage("VIP 与黑名单", onBack) {
        Text("按文字片段匹配，黑名单优先于 VIP。", style = MaterialTheme.typography.bodyMedium)
        EditableRule.entries.forEach { kind ->
            RuleSection(kind, rules.filter { it.ruleType == kind.code }, onAdd, onDelete)
        }
    }
}

@Composable
private fun RuleSection(
    kind: EditableRule,
    rules: List<VipRule>,
    onAdd: suspend (String, String) -> Unit,
    onDelete: suspend (Long) -> Unit,
) {
    var input by rememberSaveable(kind.name) { mutableStateOf("") }
    var error by rememberSaveable(kind.name) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(kind.title, style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; error = null },
                    modifier = Modifier.weight(1f),
                    label = { Text(kind.label) },
                    singleLine = true,
                )
                TextButton(
                    enabled = input.isNotBlank(),
                    onClick = {
                        val value = input
                        scope.launch {
                            try {
                                onAdd(kind.code, value)
                                if (input == value) input = ""
                                error = null
                            } catch (failure: IllegalArgumentException) {
                                error = failure.message
                            } catch (_: android.database.sqlite.SQLiteException) {
                                error = "暂时无法保存规则。"
                            }
                        }
                    },
                ) { Text("添加") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            rules.forEach { rule ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (rule.enabled) rule.pattern else "${rule.pattern}（已停用）",
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        scope.launch {
                            try {
                                onDelete(rule.id)
                                error = null
                            } catch (_: android.database.sqlite.SQLiteException) {
                                error = "暂时无法删除规则。"
                            }
                        }
                    }) { Text("删除") }
                }
            }
        }
    }
}
