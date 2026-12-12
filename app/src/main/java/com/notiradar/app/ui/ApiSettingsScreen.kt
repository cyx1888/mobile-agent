@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.notiradar.app.ui

import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.notiradar.app.domain.DigestProvider
import com.notiradar.app.domain.DigestSettings
import com.notiradar.app.domain.DigestSlot
import com.notiradar.app.service.DigestHttpException
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable
internal fun ApiSettingsScreen(
    original: DigestSettings,
    onBack: () -> Unit,
    onSave: suspend (DigestSettings, String, Boolean) -> Unit,
    onTest: suspend (DigestSettings, String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember(original) { mutableStateOf(original) }
    var key by remember { mutableStateOf("") }
    var clearKey by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var showExit by remember { mutableStateOf(false) }
    var pendingProvider by remember { mutableStateOf<DigestProvider?>(null) }
    var message by remember { mutableStateOf(FormMessage("", false)) }
    val selectedProvider = DigestProvider.matching(draft)
    val sameEndpoint = original.hasApiKey && draft.baseUrl.trim().trimEnd('/') == original.baseUrl

    fun requestExit() {
        if (loading) return
        if (draft != original || key.isNotEmpty() || clearKey) showExit = true else onBack()
    }

    BackHandler { requestExit() }

    fun updateDraft(settings: DigestSettings) {
        draft = settings
        message = FormMessage("", false)
    }

    fun doAction(test: Boolean, exitAfterSave: Boolean = false) {
        if (loading) return
        loading = true
        message = FormMessage(if (test) "正在测试连接…" else "正在保存…", false)
        scope.launch {
            try {
                if (test) {
                    onTest(draft, key, clearKey)
                    message = FormMessage("接口连通，模型响应正常。", false)
                } else {
                    onSave(draft, key, clearKey)
                    key = ""
                    clearKey = false
                    message = FormMessage("设置已保存。", false)
                    if (exitAfterSave) onBack()
                }
            } catch (failure: DigestHttpException) {
                val problem = when (failure.status) {
                    401, 403 -> "接口拒绝访问，请检查 API Key 和模型权限。"
                    404 -> "接口未找到，请检查 Base URL 和模型名称。"
                    else -> "接口返回 HTTP ${failure.status}。"
                }
                message = FormMessage(problem, true)
            } catch (failure: IllegalArgumentException) {
                message = FormMessage(failure.message?.takeIf { it.endsWith("。") } ?: "配置无效或接口响应格式不兼容。", true)
            } catch (_: GeneralSecurityException) {
                message = FormMessage("系统密钥库不可用，请重新填写密钥或稍后重试。", true)
            } catch (_: IOException) {
                message = FormMessage(if (test) "暂时无法连接接口。" else "暂时无法保存设置。", true)
            } finally {
                loading = false
            }
        }
    }

    if (showExit) {
        SettingsConfirmation(
            title = "保存本次修改？",
            description = "API 配置或定时提炼设置有未保存的修改。",
            cancelLabel = "放弃修改",
            confirmLabel = "保存并退出",
            onDismiss = { showExit = false },
            onCancel = {
                showExit = false
                onBack()
            },
            onConfirm = {
                showExit = false
                doAction(test = false, exitAfterSave = true)
            },
            showContinue = true,
        )
    }
    pendingProvider?.let { provider ->
        SettingsConfirmation(
            title = "切换到${provider.label}？",
            description = "将替换当前地址和模型，清空正在输入的密钥。保存新地址后会移除旧接口的密钥。",
            cancelLabel = "取消",
            confirmLabel = "确认切换",
            onDismiss = { pendingProvider = null },
            onConfirm = {
                val custom = provider == DigestProvider.CUSTOM && DigestProvider.matching(original) == provider
                val baseUrl = if (custom) original.baseUrl else provider.baseUrl
                val model = if (custom) original.model else provider.model
                updateDraft(draft.copy(baseUrl = baseUrl, model = model))
                key = ""
                clearKey = false
                pendingProvider = null
            },
        )
    }

    FormPage("API配置与定时提炼", ::requestExit, bottomBar = {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (message.text.isNotEmpty()) {
                Text(message.text, color = if (message.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
            Button(
                onClick = { doAction(test = false) },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存设置") }
        }
    }) {
        SectionHeading("API 配置")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DigestProvider.entries.forEach { provider ->
                FilterChip(
                    selected = selectedProvider == provider,
                    label = { Text(provider.label) },
                    enabled = !loading,
                    onClick = {
                        if (provider != selectedProvider) pendingProvider = provider
                    },
                )
            }
        }
        OutlinedTextField(
            value = draft.baseUrl, onValueChange = { updateDraft(draft.copy(baseUrl = it)) },
            label = { Text("接口地址（Base URL）") }, enabled = !loading, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        if (draft.baseUrl.trim().startsWith("http://", ignoreCase = true)) {
            Text("HTTP 会以明文传输 API Key 和筛选后的通知。", color = MaterialTheme.colorScheme.error)
        }
        OutlinedTextField(
            value = draft.model, onValueChange = { updateDraft(draft.copy(model = it)) },
            label = { Text("模型名称") }, enabled = !loading, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = key,
            onValueChange = {
                key = it
                clearKey = false
                message = FormMessage("", false)
            },
            label = { Text(if (sameEndpoint && !clearKey) "API Key（留空保留）" else "API Key") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            enabled = !loading, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        if (sameEndpoint && !clearKey) TextButton(
            enabled = !loading,
            onClick = {
                key = ""
                clearKey = true
                message = FormMessage("", false)
            },
        ) { Text("保存时清除密钥") }
        if (clearKey) Text("保存后将清除旧密钥。", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(enabled = !loading && !clearKey, onClick = { doAction(test = true) }) { Text("测试连通性") }
        Text("测试只发送一条固定短消息。生成简报时，筛选后的通知会发往所选接口。", style = MaterialTheme.typography.bodySmall)

        SectionHeading("定时提炼")
        DigestSlot.entries.forEach { slot ->
            val config = draft.slots.getValue(slot)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(slot.label)
                TextButton(
                    enabled = !loading,
                    onClick = {
                        TimePickerDialog(context, { _, hour, minute ->
                            val updated = config.copy(time = LocalTime.of(hour, minute))
                            updateDraft(draft.copy(slots = draft.slots + (slot to updated)))
                        }, config.time.hour, config.time.minute, true).show()
                    },
                ) { Text(config.time.format(DateTimeFormatter.ofPattern("HH:mm"))) }
                Switch(
                    checked = config.enabled, enabled = !loading,
                    modifier = Modifier.semantics { contentDescription = "${slot.label}定时提炼" },
                    onCheckedChange = { checked ->
                        updateDraft(draft.copy(slots = draft.slots + (slot to config.copy(enabled = checked))))
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingsConfirmation(
    title: String,
    description: String,
    cancelLabel: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit = onDismiss,
    showContinue: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(description) },
        confirmButton = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    contentPadding = PaddingValues(0.dp),
                ) { Text(cancelLabel) }
                if (showContinue) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("继续编辑") }
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1.25f),
                    contentPadding = PaddingValues(4.dp),
                ) { Text(confirmLabel) }
            }
        },
    )
}

private data class FormMessage(val text: String, val error: Boolean)
