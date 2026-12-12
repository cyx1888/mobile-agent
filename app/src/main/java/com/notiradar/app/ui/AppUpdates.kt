package com.notiradar.app.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notiradar.app.service.PublishedRelease
import com.notiradar.app.service.ReleaseChecker
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class AppUpdates(context: Context) {
    private val preferences = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private val checker by lazy { ReleaseChecker() }
    private val preview = context.packageName.endsWith(".preview")
    private val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    private var checking by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var available by mutableStateOf<PublishedRelease?>(null)

    suspend fun check(manual: Boolean) {
        if (checking || available != null) return
        val now = System.currentTimeMillis()
        val elapsed = now - preferences.getLong("last_check", 0)
        if (!manual && elapsed in 0 until TimeUnit.DAYS.toMillis(1)) return

        preferences.edit().putLong("last_check", now).apply()
        checking = true
        status = ""
        try {
            val release = checker.latest()
            val result = when {
                release == null -> "GitHub 暂无正式发布。"
                !release.newerThan(version) -> "当前已是最新版本。"
                release.downloadUrl(preview) == null -> if (preview) {
                    "${release.tag} 暂无配套验收包。"
                } else {
                    "${release.tag} 暂无可下载的安装包。"
                }
                debug && !preview -> "当前为调试包，无法保证与正式版签名一致。"
                else -> {
                    available = release
                    ""
                }
            }
            if (manual) status = result
        } catch (_: IOException) {
            if (manual) status = "暂时无法连接 GitHub，请稍后重试。"
        } catch (_: IllegalArgumentException) {
            if (manual) status = "无法识别发布信息，请稍后重试。"
        } finally {
            checking = false
        }
    }

    @Composable
    fun Settings(onCheck: () -> Unit) {
        SectionHeading("应用更新")
        Text("当前版本 $version")
        OutlinedButton(enabled = !checking, onClick = onCheck) {
            Text(if (checking) "正在检查…" else "检查更新")
        }
        if (status.isNotEmpty()) Text(status)
    }

    @Composable
    fun Prompt(onDownload: (String) -> Unit) {
        val release = available ?: return
        val url = release.downloadUrl(preview) ?: return
        AlertDialog(
            onDismissRequest = { available = null },
            title = { Text("发现新版本 ${release.tag}") },
            text = { Text("当前版本 $version。将通过浏览器下载 APK，下载后请打开安装包确认更新。") },
            confirmButton = {
                TextButton(onClick = {
                    available = null
                    onDownload(url)
                }) { Text("下载更新") }
            },
            dismissButton = { TextButton(onClick = { available = null }) { Text("稍后再说") } },
        )
    }
}
