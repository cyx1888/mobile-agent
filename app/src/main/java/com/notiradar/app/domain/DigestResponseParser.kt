package com.notiradar.app.domain

import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement

data class DigestOutput(
    val ddlItems: List<DigestDdl>,
    val priorityInstructions: List<PriorityInstruction>,
    val summary: String,
)

@Serializable
data class DigestDdl(
    val title: String,
    @SerialName("due_time_iso") val dueTimeIso: String?,
    @SerialName("due_time_text") val dueTimeText: String,
    val location: String?,
    val requirements: String?,
    @SerialName("source_group") val sourceGroup: String,
    @SerialName("source_quote") val sourceQuote: String,
) {
    fun dueTimeMillis(zone: ZoneId): Long? = dueTimeIso?.let {
        val instant = try {
            OffsetDateTime.parse(it).toInstant()
        } catch (_: DateTimeParseException) {
            LocalDateTime.parse(it).atZone(zone).toInstant()
        }
        instant.toEpochMilli()
    }
}

@Serializable
data class PriorityInstruction(
    val instruction: String,
    @SerialName("source_group") val sourceGroup: String,
    @SerialName("source_quote") val sourceQuote: String,
)

data class DigestResponse(val output: DigestOutput, val promptTokens: Int, val completionTokens: Int)

object DigestResponseParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val fenced = Regex("""^```(?:json)?[ \t]*\r?\n(.*?)\r?\n[ \t]*```$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun parseContent(content: String): DigestOutput {
        val clean = content.trim()
        val output = json.decodeFromString<Content>(fenced.matchEntire(clean)?.groupValues?.get(1) ?: clean)
        require(output.summary.isNotBlank())
        return DigestOutput(
            ddlItems = output.ddlItems.mapNotNull { decodeItem<DigestDdl>(it) }
                .filter { it.title.isNotBlank() && it.sourceQuote.isNotBlank() },
            priorityInstructions = output.priorityInstructions.mapNotNull { decodeItem<PriorityInstruction>(it) }
                .filter { it.instruction.isNotBlank() && it.sourceQuote.isNotBlank() },
            summary = output.summary,
        )
    }

    private inline fun <reified T> decodeItem(value: JsonElement): T? = try {
        json.decodeFromJsonElement<T>(value)
    } catch (_: SerializationException) {
        null
    }

    @Serializable
    private data class Content(
        @SerialName("ddl_items") val ddlItems: List<JsonElement>,
        @SerialName("priority_instructions") val priorityInstructions: List<JsonElement>,
        @SerialName("cross_group_summary") val summary: String,
    )

    fun parseResponse(body: String): DigestResponse {
        val envelope = json.decodeFromString<Completion>(body)
        val choice = requireNotNull(envelope.choices.firstOrNull())
        require(choice.finishReason == null || choice.finishReason == "stop")
        return DigestResponse(
            output = parseContent(requireNotNull(choice.message.content)),
            promptTokens = envelope.usage?.promptTokens?.coerceAtLeast(0) ?: 0,
            completionTokens = envelope.usage?.completionTokens?.coerceAtLeast(0) ?: 0,
        )
    }

    @Serializable
    private data class Completion(val choices: List<Choice>, val usage: Usage? = null)

    @Serializable
    private data class Choice(
        val message: Message,
        @SerialName("finish_reason") val finishReason: String? = null,
    )

    @Serializable
    private data class Message(val content: String? = null)

    @Serializable
    private data class Usage(
        @SerialName("prompt_tokens") val promptTokens: Int = 0,
        @SerialName("completion_tokens") val completionTokens: Int = 0,
    )
}
