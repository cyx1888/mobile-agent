package com.notiradar.app.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale

internal data class PermissionStatus(
    val notificationAccess: Boolean = false,
    val batteryExempt: Boolean = false,
    val visibleNotifications: Boolean = false,
)

private enum class GuideStep(val title: String) {
    RESTRICTIONS("允许受限设置"),
    ACCESS("开启通知使用权"),
    POWER("设置后台值守"),
    DEVICE("检查厂商后台设置"),
    WECHAT("保留微信重要群通知"),
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingScreen(
    status: PermissionStatus,
    keepAliveEnabled: Boolean,
    initialRun: Boolean,
    onBack: (() -> Unit)?,
    onAppDetails: () -> Unit,
    onListenerSettings: () -> Unit,
    onBattery: () -> Unit,
    onPostNotifications: () -> Unit,
    onKeepAlive: (Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    val steps = GuideStep.entries.filter { it != GuideStep.RESTRICTIONS || Build.VERSION.SDK_INT >= 33 }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index.coerceIn(steps.indices)]
    FormPage(if (initialRun) "开始使用 NotiRadar" else "权限与保活", onBack) {
        StatusTag("第 ${index + 1} / ${steps.size} 步", positive = false)
        SectionHeading(step.title)
        if (!status.visibleNotifications && (initialRun || step == GuideStep.POWER)) {
            Text("允许通知后，才能在通知栏看到值守状态和日报提醒。", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onPostNotifications) { Text("开启通知显示权限") }
        }
        when (step) {
            GuideStep.RESTRICTIONS -> {
                Text("若侧载安装后通知使用权开关不可用，先在应用详情中允许受限设置。")
                GuideDiagram("应用详情 · NotiRadar", listOf("右上角 ⋮", "允许受限设置", "按系统提示验证身份"), 1)
                if (status.notificationAccess) StatusTag("已获得通知使用权", true)
                OutlinedButton(onClick = onAppDetails) { Text("打开应用详情") }
            }
            GuideStep.ACCESS -> {
                Text("在系统通知使用权列表选择 NotiRadar，并允许访问通知。返回后可查看授权状态。")
                StatusTag(if (status.notificationAccess) "已授权" else "未授权", status.notificationAccess)
                GuideDiagram("通知使用权", listOf("NotiRadar", "允许访问通知"), 1)
                OutlinedButton(onClick = onListenerSettings) { Text("打开通知使用权设置") }
            }
            GuideStep.POWER -> {
                StatusTag(if (status.batteryExempt) "已关闭电池优化" else "电池优化仍开启", status.batteryExempt)
                Text("如后台捕获经常中断，可为 NotiRadar 关闭电池优化。")
                if (!status.batteryExempt) OutlinedButton(onClick = onBattery) { Text("打开电池优化设置") }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("前台值守", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (status.notificationAccess) "显示静音状态通知，可随时关闭。" else "开启通知使用权后即可启用。",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = keepAliveEnabled,
                        enabled = status.notificationAccess || keepAliveEnabled,
                        onCheckedChange = onKeepAlive,
                        modifier = Modifier.semantics { contentDescription = "前台值守" },
                    )
                }
            }
            GuideStep.DEVICE -> {
                val device = deviceGuide(Build.MANUFACTURER, Build.BRAND)
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                Text(device.startup)
                Text(device.lock)
                Text("不同系统版本的菜单名称可能不同。", style = MaterialTheme.typography.bodySmall)
            }
            GuideStep.WECHAT -> {
                Text("只调整你要关注的微信群，静音时保留系统的微信通知权限。")
                GuideDiagram("微信 · 重要群聊天详情", listOf("消息免打扰", "关闭"), 1)
                GuideDiagram("手机设置 · 微信通知", listOf("允许通知", "选择静音或关闭铃声和横幅"), 1)
                Text("用另一台设备发送一条普通群消息，在「历史消息搜索」查看。")
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (index > 0) TextButton(onClick = { index-- }) { Text("上一步") }
            Button(onClick = { if (index < steps.lastIndex) index++ else onFinish() }) {
                Text(if (index == steps.lastIndex) "完成引导" else "下一步")
            }
            if (initialRun && index < steps.lastIndex) TextButton(onClick = onFinish) { Text("稍后设置") }
        }
    }
}

@Composable
private fun GuideDiagram(title: String, rows: List<String>, highlighted: Int) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            rows.forEachIndexed { index, label ->
                val emphasized = index == highlighted
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = if (emphasized) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(label, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

internal data class DeviceGuide(val name: String, val startup: String, val lock: String)

internal fun deviceGuide(manufacturer: String, brand: String): DeviceGuide {
    val device = "$manufacturer $brand".lowercase(Locale.ROOT)
    return when {
        listOf("xiaomi", "redmi", "poco").any { it in device } -> DeviceGuide(
            "小米 / Redmi", "在应用管理的权限或自启动设置中，允许 NotiRadar 后台自启动。",
            "打开最近任务，长按 NotiRadar 卡片，选择锁图标（如系统提供）。",
        )
        listOf("huawei", "honor").any { it in device } -> DeviceGuide(
            "华为 / 荣耀", "在设置的应用启动管理中找到 NotiRadar，改为手动管理并允许自启动和后台活动。",
            "在最近任务中下拉或锁定 NotiRadar 卡片（如系统提供）。",
        )
        listOf("oppo", "realme", "oneplus").any { it in device } -> DeviceGuide(
            "OPPO / 一加 / realme", "在应用管理的自启动或电池用量页面，允许 NotiRadar 自启动与后台活动。",
            "在最近任务中打开 NotiRadar 卡片的菜单，选择锁定（如系统提供）。",
        )
        listOf("vivo", "iqoo").any { it in device } -> DeviceGuide(
            "vivo / iQOO", "在权限管理或 i 管家的自启动管理中允许 NotiRadar，并检查后台耗电管理。",
            "在最近任务中打开卡片菜单，选锁定或加入白名单（如系统提供）。",
        )
        else -> DeviceGuide(
            manufacturer.ifBlank { "当前机型" }, "在应用设置的电池页面检查 NotiRadar 的后台活动权限。",
            "若最近任务提供锁定卡片功能，可以锁定 NotiRadar。",
        )
    }
}
