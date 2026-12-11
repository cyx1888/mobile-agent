package com.notiradar.app.service

import com.notiradar.app.domain.DigestEndpoint
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DigestConnectionTest {
    @Test
    fun sendsOnlyTheFixedProbeToTheSelectedEndpoint() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"OK"}}]}"""))
            DigestAiClient().testConnection(DigestEndpoint(server.url("/compatible-mode/v1").toString(), "model", "test-key"))

            val call = requireNotNull(server.takeRequest(3, TimeUnit.SECONDS))
            assertEquals("/compatible-mode/v1/chat/completions", call.path)
            val data = Json.parseToJsonElement(call.body.readUtf8()).jsonObject
            val message = data.getValue("messages").jsonArray.single().jsonObject
            assertEquals("请只回复 OK。", message.getValue("content").jsonPrimitive.content)
            assertFalse("response_format" in data)
            assertEquals("64", data.getValue("max_tokens").jsonPrimitive.content)
        }
    }
}
