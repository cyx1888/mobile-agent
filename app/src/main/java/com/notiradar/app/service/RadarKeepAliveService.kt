package com.notiradar.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.notiradar.app.R
import com.notiradar.app.RadarApplication
import com.notiradar.app.ui.MainActivity
import java.io.IOException
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

class RadarKeepAliveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val radar get() = application as RadarApplication
    private val manager get() = getSystemService(NotificationManager::class.java)
    private var updates: Job? = null
    private var midnight: Job? = null
    private val accessObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!hasNotificationAccess(this@RadarKeepAliveService)) stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor("enabled_notification_listeners"), false, accessObserver,
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            scope.launch {
                try {
                    radar.preferences.setKeepAlive(false)
                } catch (_: IOException) {
                    Log.w(TAG, "Could not remember the stop action")
                } finally {
                    stopSelf()
                }
            }
            return START_NOT_STICKY
        }
        try {
            createChannel()
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(getString(R.string.keep_alive_starting)),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (_: SecurityException) {
            Log.w(TAG, "Foreground service permission unavailable")
            stopSelf()
            return START_NOT_STICKY
        } catch (_: IllegalStateException) {
            Log.w(TAG, "Foreground service start unavailable")
            stopSelf()
            return START_NOT_STICKY
        }
        active.value = true
        if (!hasNotificationAccess(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        updateNotificationVisibility(manager.areNotificationsEnabled())
        observeState()
        return START_STICKY
    }

    private fun observeState() {
        updates?.cancel()
        updates = scope.launch {
            combine(
                radar.preferences.keepAliveEnabled,
                RadarNotificationListenerService.connected,
                radar.preferences.noiseToday,
                radar.pendingCount,
                notificationVisibility,
                ::Snapshot,
            ).collect { state ->
                if (!state.enabled || !hasNotificationAccess(this@RadarKeepAliveService)) {
                    stopSelf()
                } else if (state.visible && manager.areNotificationsEnabled()) {
                    val counts = getString(R.string.keep_alive_counts, state.noise, state.pending)
                    val text = if (state.connected) counts else getString(R.string.keep_alive_reconnecting, counts)
                    manager.notify(NOTIFICATION_ID, buildNotification(text))
                }
            }
        }
        midnight?.cancel()
        midnight = scope.launch {
            while (isActive) {
                radar.preferences.refreshLocalDay()
                val now = ZonedDateTime.now()
                val nextDay = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                delay(Duration.between(now, nextDay).toMillis().coerceAtLeast(1))
            }
        }
    }

    private fun createChannel() {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.keep_alive_channel), NotificationManager.IMPORTANCE_LOW)
                .apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
        )
    }

    private fun buildNotification(text: String): android.app.Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RadarKeepAliveService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_radar_status)
            .setContentTitle(getString(R.string.keep_alive_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(0, getString(R.string.keep_alive_stop), stop)
            .build()
    }

    override fun onDestroy() {
        active.value = false
        contentResolver.unregisterContentObserver(accessObserver)
        scope.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private data class Snapshot(
        val enabled: Boolean, val connected: Boolean, val noise: Int, val pending: Int, val visible: Boolean,
    )

    companion object {
        private const val TAG = "RadarKeepAlive"
        private const val CHANNEL_ID = "radar_keep_alive"
        private const val NOTIFICATION_ID = 2401
        private const val ACTION_STOP = "com.notiradar.app.STOP_KEEP_ALIVE"
        private val active = MutableStateFlow(false)
        private val notificationVisibility = MutableStateFlow(false)
        val running = active.asStateFlow()

        internal fun updateNotificationVisibility(visible: Boolean) {
            notificationVisibility.value = visible
        }
    }
}
