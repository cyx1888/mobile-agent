package com.notiradar.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseFilterEngineTest {
    @Test
    fun dropsAcknowledgementsPlaceholdersAndWithdrawals() {
        listOf("收到", "  收到！。 ", "好的", "谢谢老师！", "ＯＫ~", "辛苦了", "1", "[表情]", "😂👍🏻", "[图片][视频]", "小王撤回了一条消息")
            .forEach { value -> assertFalse(value, evaluate(value).keep) }
    }

    @Test
    fun keepsCourseMessagesAndPickupCodes() {
        assertEquals(FilterDecision(true), evaluate("收到作业后请在周五前提交。"))
        assertTrue(evaluate("快递已到，取件码 7218。", NotificationSource.SMS).keep)
        assertFalse(evaluate("快来参加活动，回复T退订", NotificationSource.SMS).keep)
    }

    @Test
    fun privacyAndBlacklistOverrideMentionsAndVip() {
        val vip = NotificationRule("VIP_SENDER", "助教")
        for (value in listOf("验证码 381705", "校验码 1234", "动态密码 3456", "银行卡密码 7788", "交易密码 1234")) {
            assertFalse(value, evaluate("@所有人 $value", NotificationSource.SMS, listOf(vip)).keep)
        }
        assertFalse(evaluate("@所有人 请查看通知", rules = listOf(vip, NotificationRule("GROUP_BLACKLIST", "课程"))).keep)
    }

    @Test
    fun setsMentionAndVipFlagsIndependently() {
        assertEquals(FilterDecision(true, true, false), evaluate("@所有人 [图片]"))
        assertEquals(FilterDecision(true, true, false), evaluate("@我 好的"))
        assertEquals(FilterDecision(true, false, true), evaluate("收到", rules = listOf(NotificationRule("VIP_SENDER", "助教"))))
        assertEquals(
            FilterDecision(true, true, true),
            evaluate("@所有人 考试地点已更新", rules = listOf(NotificationRule("VIP_KEYWORD", "考试"), NotificationRule("VIP_SENDER", " "))),
        )
    }

    private fun evaluate(
        value: String,
        source: NotificationSource = NotificationSource.WECHAT,
        rules: List<NotificationRule> = emptyList(),
    ): FilterDecision = NoiseFilterEngine.evaluate(CapturedNotification(source, "课程群", "助教", value, 0), rules)
}
