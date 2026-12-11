package com.notiradar.app.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.notiradar.app.R
import com.notiradar.app.domain.DigestSlot
import com.notiradar.app.ui.MainActivity

internal class DigestReadyNotifier(private val context: Context) {
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    fun createChannel() {
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL_ID, context.getString(R.string.digest_ready_channel), NotificationManager.IMPORTANCE_DEFAULT,
        ))
    }

    fun post(slot: DigestSlot, outcome: DigestOutcome.Saved) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!manager.areNotificationsEnabled()) return

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java)
                .setData("notiradar://digest/${outcome.reportId}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = context.getString(R.string.digest_ready_title, slot.label)
        val body = if (outcome.ddlCount > 0) {
            context.getString(R.string.digest_ready_with_ddl, outcome.ddlCount)
        } else {
            context.getString(R.string.digest_ready_no_ddl)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_radar_status)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        try {
            manager.notify("digest_ready:${outcome.reportId}", NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission can change while an automatic digest is finishing.
        }
    }

    fun cancelAll() {
        manager.activeNotifications.filter { it.notification.channelId == CHANNEL_ID }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    fun settingsIntent() = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)

    private companion object {
        const val CHANNEL_ID = "digest_ready"
        const val NOTIFICATION_ID = 2402
    }
}
