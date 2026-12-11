package com.notiradar.app.service

import com.notiradar.app.domain.ChatMessage
import com.notiradar.app.domain.DigestEndpoint
import com.notiradar.app.domain.DigestResponse
import com.notiradar.app.domain.DigestResponseParser
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class DigestHttpException(val status: Int) : IOException("Digest endpoint returned HTTP $status") {
    val retryable: Boolean get() = status == 408 || status == 429 || status in 500..599
}

class DigestAiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(90, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun summarize(endpoint: DigestEndpoint, messages: List<ChatMessage>): DigestResponse {
        val completionUrl = completionUrl(endpoint)
        val format = CompletionRequest(endpoint.model, messages, ResponseFormat("json_object"))
        val first = send(completionUrl, endpoint.apiKey, format)
        val response = if (first.code in listOf(400, 422) &&
            first.body.contains("response_format", ignoreCase = true)
        ) {
            send(completionUrl, endpoint.apiKey, format.copy(responseFormat = null))
        } else {
            first
        }
        if (response.code !in 200..299) throw DigestHttpException(response.code)
        return DigestResponseParser.parseResponse(response.body)
    }

    suspend fun testConnection(endpoint: DigestEndpoint) {
        val payload = CompletionRequest(
            model = endpoint.model,
            messages = listOf(ChatMessage("user", "请只回复 OK。")),
            maxTokens = 64,
        )
        val response = send(completionUrl(endpoint), endpoint.apiKey, payload)
        if (response.code !in 200..299) throw DigestHttpException(response.code)
        val body = Json.parseToJsonElement(response.body) as? JsonObject
        val first = (body?.get("choices") as? JsonArray)?.firstOrNull() as? JsonObject
        require(first?.get("message") is JsonObject) { "接口未返回兼容的 Chat Completions 响应。" }
    }

    private fun completionUrl(endpoint: DigestEndpoint): String {
        val url = endpoint.baseUrl.trimEnd('/').toHttpUrl()
        val path = url.encodedPath.trimEnd('/')
        if (path.endsWith("/chat/completions")) return url.toString()
        return url.newBuilder()
            .apply { if (path.isEmpty()) addPathSegment("v1") }
            .addPathSegments("chat/completions")
            .build()
            .toString()
    }

    private suspend fun send(url: String, apiKey: String, payload: CompletionRequest): Reply =
        suspendCancellableCoroutine { continuation ->
            val body = Json.encodeToString(payload).toRequestBody("application/json".toMediaType())
            val request = Request.Builder().url(url).header("Authorization", "Bearer $apiKey").post(body).build()
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            val source = it.body?.source()
                            require(source?.request(1_048_577L) != true) { "Digest response too large" }
                            Reply(it.code, source?.readUtf8().orEmpty())
                        }
                    }
                    continuation.resumeWith(result)
                }
            })
        }

    private data class Reply(val code: Int, val body: String)

    @Serializable
    private data class CompletionRequest(
        val model: String,
        val messages: List<ChatMessage>,
        @SerialName("response_format") val responseFormat: ResponseFormat? = null,
        @SerialName("max_tokens") val maxTokens: Int? = null,
    )

    @Serializable
    private data class ResponseFormat(val type: String)
}
