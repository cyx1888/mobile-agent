package com.notiradar.app.ui

import android.content.Intent
import android.provider.CalendarContract
import com.notiradar.app.data.DdlItem
import java.time.Instant
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class DeadlineCalendarTest {
    private val due = Instant.parse("2026-12-12T09:00:00Z").toEpochMilli()
    private val task = DdlItem(
        reportId = 1L, title = "提交实验报告", dueTimeMillis = due, dueTimeText = "明天 17:00",
        location = "教三 201", requirements = "PDF", sourceGroup = "操作系统课程群",
        sourceQuote = "明天 17:00 前提交 PDF。",
    )

    @Test
    fun preFillsTheCalendarEditorWithDeadlineAndEvidence() {
        val intent = calendarInsertIntent(task)
        assertEquals(Intent.ACTION_INSERT, intent.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, intent.data)
        assertEquals(task.title, intent.getStringExtra(CalendarContract.Events.TITLE))
        assertEquals(task.location, intent.getStringExtra(CalendarContract.Events.EVENT_LOCATION))
        assertEquals(due - 30 * 60_000, intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
        assertEquals(due, intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
        val description = requireNotNull(intent.getStringExtra(CalendarContract.Events.DESCRIPTION))
        assertTrue(task.sourceGroup in description)
        assertTrue(task.sourceQuote in description)
    }

    @Test
    fun usesAnEditableUpcomingTimeWhenDeadlineIsUnknown() {
        val localNow = ZonedDateTime.parse("2026-12-11T10:20:00+08:00[Asia/Shanghai]")
        val intent = calendarInsertIntent(task.copy(dueTimeMillis = null, dueTimeText = ""), localNow)
        assertEquals(Instant.parse("2026-12-11T03:00:00Z").toEpochMilli(),
            intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
        assertEquals(Instant.parse("2026-12-11T03:30:00Z").toEpochMilli(),
            intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
    }
}
