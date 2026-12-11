package com.notiradar.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.notiradar.app.RadarApplication
import kotlinx.coroutines.launch

class DigestClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIME_CHANGED && intent.action != Intent.ACTION_TIMEZONE_CHANGED) return
        val radar = context.applicationContext as RadarApplication
        val pending = goAsync()
        radar.backgroundScope.launch {
            try {
                radar.preferences.refreshLocalDay()
                radar.refreshDigestSchedule(replace = true)
            } finally {
                pending.finish()
            }
        }
    }
}
