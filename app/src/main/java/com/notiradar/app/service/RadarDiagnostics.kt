package com.notiradar.app.service

import android.os.Build
import com.notiradar.app.data.RawNotification

internal fun redactedDiagnostics(
    granted: Boolean,
    connected: Boolean,
    notificationDisplay: Boolean,
    notifications: List<RawNotification>,
): String = buildString {
    appendLine("NotiRadar 脱敏诊断")
    appendLine("Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
    appendLine("厂商：${Build.MANUFACTURER} · 型号：${Build.MODEL}")
    appendLine("通知使用权：${if (granted) "已授权" else "未授权"}")
    appendLine("通知显示：${if (notificationDisplay) "开启" else "关闭"}")
    appendLine("监听连接：${if (connected) "已连接" else "未连接"}")
    appendLine("最近 ${notifications.size} 条解析结构")
    notifications.forEachIndexed { index, item ->
        appendLine(
            "${index + 1}. source_app=${item.sourceApp}; " +
                "conversation_title=${masked(item.conversationTitle)}; sender_name=${masked(item.senderName)}; " +
                "content=${masked(item.content)}; timestamp=${if (item.timestamp > 0) "有" else "无"}; " +
                "is_at_me=${item.isAtMe}; is_vip=${item.isVip}",
        )
    }
}.trimEnd()

private fun masked(value: String): String = if (value.isBlank()) "无" else "[已脱敏，${value.length} 字符]"
