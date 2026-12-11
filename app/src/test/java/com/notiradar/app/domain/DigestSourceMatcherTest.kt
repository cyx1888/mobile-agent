package com.notiradar.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DigestSourceMatcherTest {
    private val content = "【提醒】请在１７：００ 前交 PDF，地点：教三 201。"
    private val matcher = DigestSourceMatcher(listOf(
        DigestInputMessage("操作系统（A）", "wechat", "陈老师", content, 0L, false, false),
    ))

    @Test
    fun matchesPunctuationWhitespaceWidthAndLetterCase() {
        assertEquals(
            DigestEvidence("操作系统（A）", content),
            matcher.match("操作系统(A)", "请在 17:00 前交 pdf! 地点: 教三２０１"),
        )
    }

    @Test
    fun retainsAnExactExcerptWhenAvailable() {
        assertEquals(
            DigestEvidence("操作系统（A）", "地点：教三 201"),
            matcher.match("操作系统（A）", "地点：教三 201"),
        )
    }

    @Test
    fun rejectsChangedTimesAndOtherGroups() {
        assertNull(matcher.match("操作系统（A）", "请在 17:30 前交 PDF"))
        assertNull(matcher.match("操作系统（B）", "地点：教三 201"))
        assertNull(matcher.match("操作系统（A）", "，！"))
    }
}
