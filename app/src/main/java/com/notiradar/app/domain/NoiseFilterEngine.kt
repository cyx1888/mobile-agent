package com.notiradar.app.domain

import java.text.Normalizer

data class NotificationRule(val type: String, val pattern: String)

data class FilterDecision(
    val keep: Boolean,
    val isAtMe: Boolean = false,
    val isVip: Boolean = false,
)

object NoiseFilterEngine {
    private val placeholder = Regex("""(?:\[[^\[\]\r\n]{1,24}]\s*)+""")
    private val emojiOnly = Regex("""(?:[0-9#*]\uFE0F?\u20E3|[\x{1F000}-\x{1FAFF}\u2600-\u27BF\u200D\uFE0E\uFE0F\s])+""")
    private val withdrawn = Regex("""(?:.*(?:撤回了|撤回))一条消息[\p{P}\s]*""")
    private val filler = Regex(
        """(?:收到|好的|谢谢|感谢|谢谢老师|辛苦了|收到谢谢|好的老师|收到老师|1|ok)[\p{P}\s~～]*""",
        RegexOption.IGNORE_CASE,
    )
    private val sensitive = Regex(
        """验证码|校验码|动态密码|短信口令|银行卡.{0,8}(?:密码|口令|PIN)|交易(?:密码|口令)|支付密码|网银密码""",
        RegexOption.IGNORE_CASE,
    )
    private val smsPromotion = Regex("""退订(?:请)?回[复TtNn]+|回[Tt]退订|回复[TtNn]退订""")

    fun evaluate(message: CapturedNotification, rules: List<NotificationRule>): FilterDecision {
        val content = Normalizer.normalize(message.content, Normalizer.Form.NFKC).trim()
        if (sensitive.containsMatchIn(content) || sensitive.containsMatchIn(message.conversationTitle) ||
            sensitive.containsMatchIn(message.senderName)
        ) {
            return FilterDecision(keep = false)
        }

        val hasRule = { type: String, value: String ->
            rules.any { rule ->
                rule.type == type && rule.pattern.isNotBlank() && value.contains(rule.pattern.trim(), ignoreCase = true)
            }
        }
        if (hasRule("GROUP_BLACKLIST", message.conversationTitle)) return FilterDecision(keep = false)

        val isAtMe = "@我" in content || "@所有人" in content
        val isVip = hasRule("VIP_SENDER", message.senderName) || hasRule("VIP_KEYWORD", content)
        if (isAtMe || isVip) return FilterDecision(true, isAtMe, isVip)

        return FilterDecision(
            keep = content.isNotBlank() && !placeholder.matches(content) && !emojiOnly.matches(content) &&
                !withdrawn.matches(content) &&
                !filler.matches(content) &&
                !(message.source == NotificationSource.SMS && smsPromotion.containsMatchIn(content)),
        )
    }
}
