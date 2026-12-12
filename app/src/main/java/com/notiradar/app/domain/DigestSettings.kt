package com.notiradar.app.domain

import java.time.LocalTime

enum class DigestSlot(val label: String, val defaultTime: LocalTime) {
    NOON("午间", LocalTime.of(12, 30)),
    EVENING("傍晚", LocalTime.of(18, 30)),
    NIGHT("睡前", LocalTime.of(22, 30)),
}

data class SlotSettings(val enabled: Boolean, val time: LocalTime)

data class DigestSettings(
    val baseUrl: String = "",
    val model: String = "",
    val hasApiKey: Boolean = false,
    val slots: Map<DigestSlot, SlotSettings> = DigestSlot.entries.associateWith {
        SlotSettings(true, it.defaultTime)
    },
)

data class DigestEndpoint(val baseUrl: String, val model: String, val apiKey: String) {
    override fun toString(): String = "DigestEndpoint(baseUrl=$baseUrl, model=$model)"
}

enum class DigestProvider(val label: String, val baseUrl: String, val model: String) {
    CUSTOM("自定义", "", ""),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com/v1", "deepseek-flash"),
    QWEN("通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-flash"),
    GLM("智谱", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash");

    companion object {
        fun matching(settings: DigestSettings): DigestProvider = entries.firstOrNull {
            it.baseUrl == settings.baseUrl.trim().trimEnd('/') && it.model == settings.model.trim()
        } ?: CUSTOM
    }
}
