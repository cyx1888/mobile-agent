package com.notiradar.app.domain

enum class NotificationSource(val id: String, val displayName: String) {
    WECHAT("wechat", "微信"),
    QQ("qq", "QQ"),
    DINGTALK("dingtalk", "钉钉"),
    WEWORK("wework", "企业微信"),
    SMS("sms", "短信");

    companion object {
        fun fromPackage(packageName: String): NotificationSource? = when (packageName) {
            "com.tencent.mm" -> WECHAT
            "com.tencent.mobileqq" -> QQ
            "com.alibaba.android.rimet" -> DINGTALK
            "com.tencent.wework" -> WEWORK
            else -> SMS.takeIf { packageName.contains("mms", ignoreCase = true) }
        }
    }
}

data class CapturedNotification(
    val source: NotificationSource,
    val conversationTitle: String,
    val senderName: String,
    val content: String,
    val timestamp: Long,
)
