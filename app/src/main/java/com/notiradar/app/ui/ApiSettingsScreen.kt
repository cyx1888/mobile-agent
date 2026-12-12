@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.notiradar.app.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import com.notiradar.app.data.DigestTokenUsage
import com.notiradar.app.domain.DigestProvider
import com.notiradar.app.domain.DigestSettings
import com.notiradar.app.domain.DigestSlot
import com.notiradar.app.service.DigestHttpException
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.GeneralSecurityException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable
internal fun ApiSettingsScreen(
    original: DigestSettings,
    usage: DigestTokenUsage,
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
    var testing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf(FormMessage("", false)) }
    var promptPrice by remember(original) { mutableStateOf(original.promptPrice?.toString().orEmpty()) }
    var completionPrice by remember(original) { mutableStateOf(original.completionPrice?.toString().orEmpty()) }
    val sameEndpoint = original.hasApiKey && draft.baseUrl.trim().trimEnd('/') == original.baseUrl

    fun doAction(test: Boolean) {
        loading = true
        testing = test
        message = FormMessage(if (test) "正在测试连接…" else "正在保存…", false)
        scope.launch {
            try {
                if (test) {
                    onTest(draft, key, clearKey)
                    message = FormMessage("接口连通，模型响应正常。", false)
                } else {
                    val settings = draft.copy(
                        promptPrice = readPrice(promptPrice),
                        completionPrice = readPrice(completionPrice),
                    )
                    onSave(settings, key, clearKey)
                    key = ""
                    clearKey = false
                    message = FormMessage("设置已保存。", false)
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

    FormPage("AI 与定时", onBack) {
        SectionHeading("模型接口")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DigestProvider.entries.forEach { provider ->
                FilterChip(
                    selected = draft.baseUrl == provider.baseUrl && draft.model == provider.model,
                    label = { Text(provider.label) },
                    enabled = !loading,
                    onClick = {
                        if (draft.baseUrl != provider.baseUrl) key = ""
                        draft = draft.copy(baseUrl = provider.baseUrl, model = provider.model)
                    },
                )
            }
        }
        OutlinedTextField(
            value = draft.baseUrl, onValueChange = { draft = draft.copy(baseUrl = it) },
            label = { Text("接口地址（Base URL）") }, enabled = !loading, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        if (draft.baseUrl.trim().startsWith("http://", ignoreCase = true)) {
            Text("HTTP 会以明文传输 API Key 和筛选后的通知。", color = MaterialTheme.colorScheme.error)
        }
        OutlinedTextField(
            value = draft.model, onValueChange = { draft = draft.copy(model = it) },
            label = { Text("模型名称") }, enabled = !loading, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = key, onValueChange = { key = it; clearKey = false },
            label = { Text(if (sameEndpoint && !clearKey) "API Key（留空保留）" else "API Key") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            enabled = !loading, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        if (sameEndpoint && !clearKey) TextButton(
            enabled = !loading, onClick = { key = ""; clearKey = true },
        ) { Text("保存时清除密钥") }
        if (clearKey) Text("保存后将清除旧密钥。", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(enabled = !loading && !clearKey, onClick = { doAction(test = true) }) { Text("测试连通性") }
        Text("测试只发送一条固定短消息。生成简报时，筛选后的通知会发往所选接口。", style = MaterialTheme.typography.bodySmall)
        if (testing && message.text.isNotEmpty()) {
            Text(message.text, color = if (message.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }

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
                            draft = draft.copy(slots = draft.slots + (slot to config.copy(time = LocalTime.of(hour, minute))))
                        }, config.time.hour, config.time.minute, true).show()
                    },
                ) { Text(config.time.format(DateTimeFormatter.ofPattern("HH:mm"))) }
                Switch(
                    checked = config.enabled, enabled = !loading,
                    modifier = Modifier.semantics { contentDescription = "${slot.label}定时提炼" },
                    onCheckedChange = { checked ->
                        draft = draft.copy(slots = draft.slots + (slot to config.copy(enabled = checked)))
                    },
                )
            }
        }

        SectionHeading("累计用量与费用")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("输入 ${usage.prompt} Token · 输出 ${usage.completion} Token")
                val estimated = estimatedCost(usage, promptPrice.toDoubleOrNull(), completionPrice.toDoubleOrNull())
                Text(if (estimated == null) "填写两项单价后显示估算。" else "预估 ¥$estimated")
                Text("按当前单价估算已保存简报的累计用量。", style = MaterialTheme.typography.bodySmall)
            }
        }
        PriceField("输入单价（元 / 百万 Token）", promptPrice, !loading) { promptPrice = it }
        PriceField("输出单价（元 / 百万 Token）", completionPrice, !loading) { completionPrice = it }
        Button(onClick = { doAction(test = false) }, enabled = !loading) { Text("保存设置") }
        if (!testing && message.text.isNotEmpty()) {
            Text(message.text, color = if (message.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun PriceField(label: String, value: String, enabled: Boolean, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onValue, label = { Text(label) }, enabled = enabled, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun readPrice(value: String): Double? {
    if (value.isBlank()) return null
    val price = value.toDoubleOrNull()
    require(price != null && price.isFinite() && price >= 0) { "单价须为非负数字。" }
    return price
}

internal fun estimatedCost(usage: DigestTokenUsage, prompt: Double?, completion: Double?): String? {
    if (prompt == null || completion == null || !prompt.isFinite() || !completion.isFinite() ||
        prompt < 0 || completion < 0
    ) return null
    return BigDecimal.valueOf(prompt).multiply(BigDecimal.valueOf(usage.prompt))
        .add(BigDecimal.valueOf(completion).multiply(BigDecimal.valueOf(usage.completion)))
        .movePointLeft(6).setScale(6, RoundingMode.HALF_UP).toPlainString()
}

private data class FormMessage(val text: String, val error: Boolean)
