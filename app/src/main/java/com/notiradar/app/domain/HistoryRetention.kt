package com.notiradar.app.domain

import java.time.Instant
import java.time.temporal.ChronoUnit

enum class HistoryRetention(val label: String, val days: Long?) {
    SEVEN_DAYS("7 天", 7),
    THIRTY_DAYS("30 天", 30),
    FOREVER("永久", null);

    fun cutoff(now: Instant): Long? = days?.let { now.minus(it, ChronoUnit.DAYS).toEpochMilli() }

    companion object {
        fun fromSetting(value: String?): HistoryRetention = entries.firstOrNull { it.name == value } ?: THIRTY_DAYS
    }
}
