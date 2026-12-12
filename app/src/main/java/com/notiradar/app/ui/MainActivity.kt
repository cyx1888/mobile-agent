package com.notiradar.app.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.PersistableBundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.notiradar.app.R
import com.notiradar.app.RadarApplication
import com.notiradar.app.data.DdlItem
import com.notiradar.app.data.DigestTokenUsage
import com.notiradar.app.domain.HistoryRetention
import com.notiradar.app.service.RadarKeepAliveService
import com.notiradar.app.service.RadarNotificationListenerService
import com.notiradar.app.service.hasNotificationAccess
import com.notiradar.app.service.redactedDiagnostics
import java.io.IOException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val updates by lazy { AppUpdates(this) }
    private val radar get() = application as RadarApplication
    private var permissions by mutableStateOf(PermissionStatus())
    private var pendingCalendarId: Long? = null
    private var confirmCalendarId by mutableStateOf<Long?>(null)
    private var notificationRequestInProgress = false

    private val calendar = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingCalendarId
        pendingCalendarId = null
        if (id != null) {
            if (result.resultCode == Activity.RESULT_OK) markCalendar(id) else confirmCalendarId = id
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationRequestInProgress = false
        refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingCalendarId = savedInstanceState?.getLong(CALENDAR_PENDING)?.takeIf { it > 0 }
        confirmCalendarId = savedInstanceState?.getLong(CALENDAR_CONFIRM)?.takeIf { it > 0 }
        enableEdgeToEdge()
        refreshPermissions()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                refreshPermissions()
                if (permissions.notificationAccess) {
                    RadarNotificationListenerService.recoverIfDisconnected(this@MainActivity)
                }
                radar.preferences.keepAliveEnabled.collect(::syncKeepAlive)
            }
        }
        setContent { RadarTheme { Content() } }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
        radar.preferences.refreshLocalDay()
        lifecycleScope.launch { updates.check(manual = false) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingCalendarId?.let { outState.putLong(CALENDAR_PENDING, it) }
        confirmCalendarId?.let { outState.putLong(CALENDAR_CONFIRM, it) }
    }

    @Composable
    private fun Content() {
        var page by rememberSaveable { mutableStateOf(Page.HOME) }
        var fromHome by rememberSaveable { mutableStateOf(false) }
        val onboardingDone by radar.preferences.hasFinishedOnboarding.collectAsStateWithLifecycle(null)
        val stateHolder = rememberSaveableStateHolder()
        val back: () -> Unit = { page = if (page == Page.MENU || fromHome) Page.HOME else Page.MENU }
        BackHandler(enabled = onboardingDone == true && page != Page.HOME, onBack = back)
        if (onboardingDone == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return
        }
        val shown = if (onboardingDone == false) Page.GUIDE else page
        stateHolder.SaveableStateProvider(if (onboardingDone == false) "first-guide" else shown.name) {
            when (shown) {
                Page.HOME -> DashboardScreen(
                    radar, permissions.notificationAccess,
                    onSettings = {
                        fromHome = false
                        page = Page.MENU
                    },
                    onGuide = {
                        fromHome = true
                        page = Page.GUIDE
                    },
                    onApi = {
                        fromHome = true
                        page = Page.API
                    },
                    onCalendar = ::launchCalendar, onTaskState = { id, status ->
                        updateDatabase { radar.setTaskStatus(id, status) }
                    },
                    onCopyDigest = {
                        copySensitiveText("跨群日报", it)
                        if (Build.VERSION.SDK_INT < 33) toast("日报已复制。")
                    },
                    onShareDigest = ::shareDigest,
                )
                Page.MENU -> SettingsMenu(
                    onBack = back, onApi = { page = Page.API },
                    onUsage = { page = Page.USAGE }, onRules = { page = Page.RULES },
                    onGuide = { page = Page.GUIDE }, onCaptures = { page = Page.CAPTURES },
                    localDataContent = {
                        updates.Settings { lifecycleScope.launch { updates.check(manual = true) } }
                        val retention by radar.preferences.historyRetention.collectAsStateWithLifecycle(HistoryRetention.THIRTY_DAYS)
                        LocalDataControls(
                            retention = retention,
                            onRetention = radar::setHistoryRetention,
                            onClear = radar::clearHistory,
                            onDemo = radar::injectCampusDemo,
                            onDiagnostics = ::copyDiagnostics,
                            onReminderSettings = ::openReminderSettings,
                            onHome = { page = Page.HOME },
                        )
                    },
                )
                Page.API -> {
                    val settings by radar.preferences.digestSettings.collectAsStateWithLifecycle(null)
                    settings?.let {
                        ApiSettingsScreen(it, back, radar.preferences::saveDigestSettings, radar::testDigestConnection)
                    }
                }
                Page.USAGE -> {
                    val usage by radar.tokenUsage.collectAsStateWithLifecycle(DigestTokenUsage())
                    UsageScreen(usage, back)
                }
                Page.RULES -> {
                    val rules by radar.rules.collectAsStateWithLifecycle(emptyList())
                    RulesScreen(rules, back, radar::addRule, radar::removeRule)
                }
                Page.CAPTURES -> {
                    CapturesScreen(radar.notifications, back)
                }
                Page.GUIDE -> {
                    val keepAlive by radar.preferences.keepAliveEnabled.collectAsStateWithLifecycle(false)
                    OnboardingScreen(
                        status = permissions, keepAliveEnabled = keepAlive, initialRun = onboardingDone == false,
                        onBack = back.takeIf { onboardingDone == true },
                        onAppDetails = { openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())) },
                        onListenerSettings = { openSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                        onBattery = ::requestBatteryExemption, onPostNotifications = ::requestNotificationVisibility,
                        onKeepAlive = ::setKeepAlive,
                        onFinish = {
                            lifecycleScope.launch {
                                try {
                                    radar.preferences.finishOnboarding()
                                    page = Page.HOME
                                } catch (_: IOException) {
                                    toast("暂时无法保存引导进度。")
                                }
                            }
                        },
                    )
                }
            }
        }
        if ((shown == Page.HOME || shown == Page.MENU) && confirmCalendarId == null) {
            updates.Prompt { url ->
                if (!tryStart(Intent(Intent.ACTION_VIEW, url.toUri()))) toast("无法打开浏览器，请检查浏览器设置。")
            }
        }
        confirmCalendarId?.let { id ->
            AlertDialog(
                onDismissRequest = { confirmCalendarId = null },
                title = { Text("日历事件已保存？") },
                text = { Text("日历应用未返回保存结果。若你已点保存，可在这里标记为已入日历。") },
                confirmButton = { TextButton(onClick = { markCalendar(id) }) { Text("已保存") } },
                dismissButton = { TextButton(onClick = { confirmCalendarId = null }) { Text("未保存") } },
            )
        }
    }

    private fun refreshPermissions() {
        val visible = NotificationManagerCompat.from(this).areNotificationsEnabled()
        permissions = PermissionStatus(
            notificationAccess = hasNotificationAccess(this),
            batteryExempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            visibleNotifications = visible,
        )
        RadarKeepAliveService.updateNotificationVisibility(visible)
    }

    private fun setKeepAlive(enabled: Boolean) {
        lifecycleScope.launch {
            try {
                radar.preferences.setKeepAlive(enabled)
                if (!enabled) stopService(Intent(this@MainActivity, RadarKeepAliveService::class.java))
                else if (!permissions.visibleNotifications) requestNotificationVisibility()
            } catch (_: IOException) {
                toast("暂时无法保存值守设置。")
            }
        }
    }

    private fun syncKeepAlive(enabled: Boolean) {
        val intent = Intent(this, RadarKeepAliveService::class.java)
        if (!enabled || !permissions.notificationAccess) {
            if (RadarKeepAliveService.running.value) stopService(intent)
        } else if (!RadarKeepAliveService.running.value) {
            try {
                ContextCompat.startForegroundService(this, intent)
            } catch (_: IllegalStateException) {
                toast("系统暂不允许启动前台值守。")
            } catch (_: SecurityException) {
                toast("系统未允许启动前台值守。")
            }
        }
    }

    private fun requestNotificationVisibility() {
        if (notificationRequestInProgress) return
        notificationRequestInProgress = true
        lifecycleScope.launch {
            var launched = false
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) ||
                        !radar.preferences.hasRequestedNotificationPermission())
                ) {
                    radar.preferences.recordNotificationPermissionRequest()
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        launched = true
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                } else {
                    openAppNotificationSettings()
                }
            } catch (_: IOException) {
                openAppNotificationSettings()
            } finally {
                if (!launched) notificationRequestInProgress = false
            }
        }
    }

    private fun openAppNotificationSettings() {
        openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    private fun requestBatteryExemption() {
        openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun openReminderSettings() {
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            requestNotificationVisibility()
        } else {
            openSettings(radar.digestReadyNotifier.settingsIntent())
        }
    }

    private fun copySensitiveText(label: String, text: String) {
        val clip = ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    private suspend fun copyDiagnostics() {
        val snapshot = radar.recentDiagnosticRows()
        val text = redactedDiagnostics(
            granted = hasNotificationAccess(this),
            connected = RadarNotificationListenerService.connected.value,
            notificationDisplay = NotificationManagerCompat.from(this).areNotificationsEnabled(),
            notifications = snapshot,
        )
        copySensitiveText("NotiRadar 脱敏诊断", text)
    }

    private fun shareDigest(markdown: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "NotiRadar 跨群日报")
            .putExtra(Intent.EXTRA_TEXT, markdown)
        if (!tryStart(Intent.createChooser(send, "分享日报"))) toast("暂时无法打开系统分享。")
    }

    private fun packageUri() = "package:$packageName".toUri()

    private fun launchCalendar(item: DdlItem) {
        if (pendingCalendarId != null) return
        val intent = calendarInsertIntent(item)
        if (intent.resolveActivity(packageManager) == null) {
            intent.setDataAndType(intent.data, "vnd.android.cursor.dir/event")
        }
        if (intent.resolveActivity(packageManager) == null) {
            toast("未找到可添加事件的日历应用。")
            return
        }
        pendingCalendarId = item.id
        try {
            calendar.launch(intent)
        } catch (_: ActivityNotFoundException) {
            pendingCalendarId = null
            toast("无法打开日历应用。")
        } catch (_: SecurityException) {
            pendingCalendarId = null
            toast("系统未允许打开日历应用。")
        }
    }

    private fun markCalendar(id: Long) {
        confirmCalendarId = null
        updateDatabase { radar.markAddedToCalendar(id) }
    }

    private fun updateDatabase(action: suspend () -> Unit) {
        lifecycleScope.launch {
            try {
                action()
            } catch (_: android.database.sqlite.SQLiteException) {
                toast("暂时无法保存任务状态。")
            }
        }
    }

    private fun openSettings(intent: Intent) {
        if (!tryStart(intent)) toast(getString(R.string.settings_unavailable))
    }

    private fun tryStart(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private enum class Page { HOME, MENU, API, USAGE, RULES, GUIDE, CAPTURES }

    private companion object {
        const val CALENDAR_PENDING = "calendar_pending"
        const val CALENDAR_CONFIRM = "calendar_confirm"
    }
}
