package com.notiradar.app.service

import android.database.sqlite.SQLiteException
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.notiradar.app.RadarApplication
import com.notiradar.app.domain.NotificationSource
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RadarNotificationListenerService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectedAt: Long? = null

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (NotificationSource.fromPackage(sbn.packageName) == null) return
        scope.launch {
            val messages = NotificationParser.parse(sbn.packageName, sbn.notification, sbn.postTime)
            if (messages.isEmpty()) return@launch
            try {
                val radar = application as RadarApplication
                radar.notifications.save(messages, radar.enabledNotificationRules())
            } catch (_: SQLiteException) {
                Log.w(TAG, "Could not persist a notification")
            } catch (_: IOException) {
                Log.w(TAG, "Could not record the daily noise count")
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connection.value = true
        connectedAt = SystemClock.elapsedRealtime()
        pendingRebind?.let(handler::removeCallbacks)
        pendingRebind = null
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connection.value = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || pendingRebind != null) return
        val previousConnection = connectedAt
        connectedAt = null
        if (previousConnection != null &&
            SystemClock.elapsedRealtime() - previousConnection >= STABLE_CONNECTION_MS
        ) {
            nextRebindDelay = INITIAL_DELAY_MS
        }
        // The system can destroy this service before the delayed rebind runs.
        val context = applicationContext
        val rebind = Runnable {
            pendingRebind = null
            recoverIfDisconnected(context)
        }
        pendingRebind = rebind
        handler.postDelayed(rebind, nextRebindDelay)
        nextRebindDelay = (nextRebindDelay * 2).coerceAtMost(MAX_DELAY_MS)
    }

    override fun onDestroy() {
        connection.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RadarListener"
        private const val INITIAL_DELAY_MS = 1_000L
        private const val MAX_DELAY_MS = 60_000L
        private const val STABLE_CONNECTION_MS = 60_000L
        private val handler = Handler(Looper.getMainLooper())
        private var pendingRebind: Runnable? = null
        private var nextRebindDelay = INITIAL_DELAY_MS
        private var requestedAt: Long? = null
        private val connection = MutableStateFlow(false)
        val connected = connection.asStateFlow()

        internal fun recoverIfDisconnected(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || connection.value || pendingRebind != null) return
            if (!hasNotificationAccess(context)) return
            val now = SystemClock.elapsedRealtime()
            if (requestedAt?.let { now - it < INITIAL_DELAY_MS } == true) return
            requestedAt = now
            try {
                NotificationListenerService.requestRebind(listenerComponent(context))
            } catch (_: SecurityException) {
                Log.w(TAG, "Listener access was unavailable during rebind")
            }
        }
    }
}
