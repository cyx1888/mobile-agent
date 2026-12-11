package com.notiradar.app.ui

import android.content.Intent
import android.provider.CalendarContract
import com.notiradar.app.data.DdlItem
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

internal fun calendarInsertIntent(item: DdlItem, now: ZonedDateTime = ZonedDateTime.now()): Intent {
    val halfHour = 30 * 60 * 1000L
    val due = item.dueTimeMillis
    val start = due?.minus(halfHour) ?: now.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
    val description = buildString {
        item.dueTimeText.takeIf { it.isNotBlank() }?.let { appendLine("截止时间原文：$it") }
        item.requirements?.takeIf { it.isNotBlank() }?.let { appendLine("提交要求：$it") }
        appendLine("来源：${item.sourceGroup}")
        append("原文：${item.sourceQuote}")
    }
    return Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, item.title)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, due ?: start + halfHour)
        .putExtra(CalendarContract.Events.EVENT_LOCATION, item.location)
        .putExtra(CalendarContract.Events.DESCRIPTION, description)
}
