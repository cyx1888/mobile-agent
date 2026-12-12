package com.notiradar.app.service

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseCheckerTest {
    private val release = PublishedRelease(
        "v0.10.0",
        listOf(PublishedRelease.Asset("NotiRadar-v0.10.0.apk", "uploaded", 100)),
        draft = false,
        prerelease = false,
    )

    @Test
    fun comparesNumericVersionsAndRejectsUnexpectedTags() {
        assertTrue(release.newerThan("0.2.0-preview"))
        assertFalse(release.newerThan("0.10.0"))
        assertFalse(release.newerThan("1.0.0"))
        assertThrows(IllegalArgumentException::class.java) {
            release.copy(tag = "v1.0.0-beta").newerThan("0.2.0")
        }
    }

    @Test
    fun requiresAnUploadedApkForTheInstalledChannel() {
        assertNull(release.downloadUrl(preview = true))
        val asset = release.assets.single().copy(name = "NotiRadar-v0.10.0-preview.apk")
        assertTrue(release.copy(assets = listOf(asset)).downloadUrl(true)!!.endsWith(asset.name))
        assertNull(release.copy(assets = listOf(asset.copy(size = 0))).downloadUrl(true))
        assertNull(release.copy(assets = listOf(asset.copy(state = "starter"))).downloadUrl(true))
    }

    @Test
    fun checksThePublicReleaseWithoutForwardingCredentials() {
        MockWebServer().use { server ->
            server.start()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                assertEquals("https://api.github.com/repos/cyx1888/mobile-agent/releases/latest", request.url.toString())
                assertNull(request.header("Authorization"))
                chain.proceed(request.newBuilder().url(server.url("/latest")).build())
            }.build()
            val checker = ReleaseChecker(client)
            val body = """
                {"tag_name":"v0.10.0","draft":false,"prerelease":false,
                 "assets":[{"name":"NotiRadar-v0.10.0.apk","size":100,"state":"uploaded",
                 "browser_download_url":"https://example.org/untrusted.apk"}]}
            """.trimIndent()
            server.enqueue(MockResponse().setBody(body))
            assertEquals(
                "https://github.com/cyx1888/mobile-agent/releases/download/v0.10.0/NotiRadar-v0.10.0.apk",
                runBlocking { checker.latest() }?.downloadUrl(false),
            )
            server.enqueue(MockResponse().setBody(body.replace("false", "true")))
            assertNull(runBlocking { checker.latest() })
            server.enqueue(MockResponse().setResponseCode(404))
            assertNull(runBlocking { checker.latest() })
            server.enqueue(MockResponse().setResponseCode(403))
            assertThrows(IOException::class.java) { runBlocking { checker.latest() } }
        }
    }
}
