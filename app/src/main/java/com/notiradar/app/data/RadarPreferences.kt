package com.notiradar.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.notiradar.app.domain.DigestEndpoint
import com.notiradar.app.domain.DigestSettings
import com.notiradar.app.domain.DigestSlot
import com.notiradar.app.domain.HistoryRetention
import com.notiradar.app.domain.SlotSettings
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val Context.radarDataStore by preferencesDataStore(name = "radar_preferences")

class RadarPreferences(context: Context) {
    private val store = context.applicationContext.radarDataStore
    private val baseUrlKey = stringPreferencesKey("digest_base_url")
    private val modelKey = stringPreferencesKey("digest_model")
    private val encryptedKey = stringPreferencesKey("digest_key_encrypted")
    private val noiseDay = stringPreferencesKey("noise_day")
    private val dailyNoise = intPreferencesKey("daily_noise")
    private val totalNoise = longPreferencesKey("total_noise")
    private val retentionKey = stringPreferencesKey("history_retention")
    private val onboardingDone = booleanPreferencesKey("onboarding_finished")
    private val keepAlive = booleanPreferencesKey("keep_alive_enabled")
    private val notificationPermissionRequested = booleanPreferencesKey("notification_permission_requested")
    private val promptPrice = doublePreferencesKey("digest_prompt_price")
    private val completionPrice = doublePreferencesKey("digest_completion_price")
    private val cipher = ApiKeyCipher()
    private val localDay = MutableStateFlow(LocalDate.now())

    private val preferences = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
    val hasFinishedOnboarding = preferences.map { it[onboardingDone] == true }
    val keepAliveEnabled = preferences.map { it[keepAlive] == true }
    val digestSettings = preferences.map(::readSettings)
    val historyRetention = preferences.map { HistoryRetention.fromSetting(it[retentionKey]) }
    val noiseToday = combine(preferences, localDay) { values, day ->
        if (values[noiseDay] == day.toString()) values[dailyNoise] ?: 0 else 0
    }

    suspend fun finishOnboarding() {
        store.edit { it[onboardingDone] = true }
    }

    suspend fun setKeepAlive(enabled: Boolean) {
        store.edit { it[keepAlive] = enabled }
    }

    suspend fun hasRequestedNotificationPermission(): Boolean =
        store.data.first()[notificationPermissionRequested] == true

    suspend fun recordNotificationPermissionRequest() {
        store.edit { it[notificationPermissionRequested] = true }
    }

    fun refreshLocalDay() {
        localDay.value = LocalDate.now()
    }

    suspend fun recordNoise(count: Int, day: LocalDate = LocalDate.now()) {
        if (count <= 0) return
        refreshLocalDay()
        store.edit {
            val previous = if (it[noiseDay] == day.toString()) it[dailyNoise] ?: 0 else 0
            it[noiseDay] = day.toString()
            it[dailyNoise] = (previous.toLong() + count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            it[totalNoise] = (it[totalNoise] ?: 0L) + count
        }
    }

    suspend fun totalFilteredNoise(): Long = store.data.first()[totalNoise] ?: 0L

    suspend fun readHistoryRetention(): HistoryRetention = HistoryRetention.fromSetting(store.data.first()[retentionKey])

    suspend fun setHistoryRetention(retention: HistoryRetention) {
        store.edit { it[retentionKey] = retention.name }
    }

    suspend fun resetNoiseCounts() {
        store.edit {
            it.remove(noiseDay)
            it.remove(dailyNoise)
            it.remove(totalNoise)
        }
    }

    suspend fun saveDigestSettings(settings: DigestSettings, newKey: String, clearKey: Boolean) {
        val normalizedUrl = validateEndpoint(settings, newKey)
        val model = settings.model.trim()
        val secret = newKey.trim()
        val prices = listOfNotNull(settings.promptPrice, settings.completionPrice)
        require(prices.all { it.isFinite() && it >= 0 }) { "单价须为非负数字。" }
        val ciphertext = if (secret.isNotEmpty() && !clearKey) {
            withContext(Dispatchers.IO) { cipher.encrypt(secret) }
        } else {
            null
        }
        store.edit {
            if (clearKey || it[baseUrlKey] != normalizedUrl) it.remove(encryptedKey)
            if (ciphertext != null) it[encryptedKey] = ciphertext
            it[baseUrlKey] = normalizedUrl
            it[modelKey] = model
            if (settings.promptPrice != null) it[promptPrice] = settings.promptPrice else it.remove(promptPrice)
            if (settings.completionPrice != null) it[completionPrice] = settings.completionPrice else it.remove(completionPrice)
            settings.slots.forEach { (slot, config) ->
                it[slotEnabled(slot)] = config.enabled
                it[slotMinute(slot)] = config.time.toSecondOfDay() / 60
            }
        }
    }

    suspend fun previewEndpoint(settings: DigestSettings, newKey: String, clearKey: Boolean): DigestEndpoint {
        val url = validateEndpoint(settings, newKey)
        require(url.isNotEmpty()) { "请填写接口地址及模型名称。" }
        val secret = if (newKey.isNotBlank() && !clearKey) newKey.trim() else {
            val values = store.data.first()
            val ciphertext = values[encryptedKey]
            require(!clearKey && values[baseUrlKey] == url && ciphertext != null) { "请填写此接口的 API Key。" }
            withContext(Dispatchers.IO) { cipher.decrypt(ciphertext) }
        }
        return DigestEndpoint(url, settings.model.trim(), secret)
    }

    private fun validateEndpoint(settings: DigestSettings, newKey: String): String {
        val base = settings.baseUrl.trim()
        if (base.isEmpty() && settings.model.isBlank() && newKey.isBlank()) return ""
        val url = requireNotNull(base.toHttpUrlOrNull()) { "请填写有效的 HTTP 或 HTTPS Base URL。" }
        require(url.username.isEmpty() && url.password.isEmpty() && url.query == null &&
            url.fragment == null) { "Base URL 请只填写接口地址。" }
        require(settings.model.isNotBlank()) { "请填写模型名称。" }
        require(newKey.trim().all { it.code in 33..126 }) { "API Key 含有无效字符。" }
        return url.toString().trimEnd('/')
    }

    suspend fun readEndpoint(): DigestEndpoint? {
        val values = store.data.first()
        val baseUrl = values[baseUrlKey] ?: return null
        val model = values[modelKey] ?: return null
        val secret = values[encryptedKey] ?: return null
        return withContext(Dispatchers.IO) { DigestEndpoint(baseUrl, model, cipher.decrypt(secret)) }
    }

    private fun readSettings(values: Preferences) = DigestSettings(
        baseUrl = values[baseUrlKey].orEmpty(),
        model = values[modelKey].orEmpty(),
        hasApiKey = values[encryptedKey] != null,
        slots = DigestSlot.entries.associateWith { slot ->
            val minute = values[slotMinute(slot)]
            SlotSettings(
                enabled = values[slotEnabled(slot)] ?: true,
                time = minute?.let { LocalTime.ofSecondOfDay(it * 60L) } ?: slot.defaultTime,
            )
        },
        promptPrice = values[promptPrice],
        completionPrice = values[completionPrice],
    )

    private fun slotEnabled(slot: DigestSlot) = booleanPreferencesKey("digest_enabled_${slot.name}")
    private fun slotMinute(slot: DigestSlot) = intPreferencesKey("digest_minute_${slot.name}")
}
