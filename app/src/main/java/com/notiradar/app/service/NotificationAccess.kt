package com.notiradar.app.service

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat

internal fun listenerComponent(context: Context): ComponentName =
    ComponentName(context, RadarNotificationListenerService::class.java)

internal fun hasNotificationAccess(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(listenerComponent(context))
    } else {
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
    }
