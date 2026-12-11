@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.notiradar.app.ui

import android.database.sqlite.SQLiteException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.notiradar.app.data.IntakeResult
import com.notiradar.app.domain.HistoryRetention
import java.io.IOException
import kotlinx.coroutines.launch

@Composable
internal fun LocalDataControls(
    retention: HistoryRetention,
    onRetention: suspend (HistoryRetention) -> Unit,
    onClear: suspend () -> Unit,
    onDemo: suspend () -> IntakeResult,
    onDiagnostics: suspend () -> Unit,
    onReminderSettings: () -> Unit,
    onHome: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showDemoNextStep by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    fun perform(action: suspend () -> String) {
        busy = true
        status = ""
        showDemoNextStep = false
        scope.launch {
            try {
                status = action()
            } catch (_: IOException) {
                status = "暂时无法完成操作，请重试。"
            } catch (_: SQLiteException) {
                status = "暂时无法访问本地数据，请重试。"
            } finally {
                busy = false
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeading("本地数据保留周期")
        Text("每天清理超过保留周期的原始通知，已生成的日报和 DDL 仍可查看。")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HistoryRetention.entries.forEach { choice ->
                FilterChip(
                    selected = choice == retention,
                    enabled = !busy,
                    onClick = {
                        if (choice != retention) perform {
                            onRetention(choice)
                            "已保存保留周期。"
                        }
                    },
                    label = { Text(choice.label) },
                )
            }
        }
        OutlinedButton(onClick = { confirmClear = true }, enabled = !busy) {
            Text("清空所有本地通知与日报", color = MaterialTheme.colorScheme.error)
        }

        SectionHeading("通知")
        Text("自动提炼成功后发送提醒。可在系统设置中调整日报提醒的声音。")
        OutlinedButton(onClick = onReminderSettings) { Text("日报提醒设置") }

        SectionHeading("诊断与演示")
        Text("模拟消息和真实通知使用同一套降噪规则。注入后可在首页试生成简报。")
        OutlinedButton(
            enabled = !busy,
            onClick = {
                perform {
                    val result = onDemo()
                    showDemoNextStep = result.savedCount > 0
                    "已写入 ${result.savedCount} 条演示消息，拦截 ${result.filteredCount} 条。"
                }
            },
        ) { Text("注入模拟高校群消息") }
        OutlinedButton(enabled = !busy, onClick = {
            perform {
                onDiagnostics()
                "脱敏诊断信息已复制。"
            }
        }) { Text("复制脱敏诊断信息") }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
        if (showDemoNextStep) TextButton(onClick = onHome) { Text("返回首页生成简报") }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空本地通知与日报？") },
            text = { Text("这会删除原始通知、日报和 DDL，并清零相关统计。API 配置和 VIP 规则会保留。删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    perform {
                        onClear()
                        "已清空本地通知、日报和 DDL。"
                    }
                }) { Text("确认清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
        )
    }
}
