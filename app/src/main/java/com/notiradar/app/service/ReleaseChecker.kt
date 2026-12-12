package com.notiradar.app.service

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

private const val REPOSITORY = "cyx1888/mobile-agent"
private const val LATEST = "https://api.github.com/repos/$REPOSITORY/releases/latest"
private val versionPattern = Regex("""[0-9]+\.[0-9]+\.[0-9]+""")
private val json = Json { ignoreUnknownKeys = true }

@Serializable
internal data class PublishedRelease(
    @SerialName("tag_name") val tag: String,
    val assets: List<Asset>,
    val draft: Boolean,
    val prerelease: Boolean,
) {
    @Serializable
    data class Asset(val name: String, val state: String, val size: Long)

    fun newerThan(installed: String): Boolean {
        val candidate = tag.removePrefix("v")
        val current = installed.substringBefore('-')
        require(tag.startsWith("v") && versionPattern.matches(candidate) && versionPattern.matches(current))
        val local = current.split('.').map(String::toInt)
        val remote = candidate.split('.').map(String::toInt)
        for (index in local.indices) {
            if (remote[index] != local[index]) return remote[index] > local[index]
        }
        return false
    }

    fun downloadUrl(preview: Boolean): String? {
        val suffix = if (preview) "-preview" else ""
        val filename = "NotiRadar-$tag$suffix.apk"
        if (assets.none { it.name == filename && it.state == "uploaded" && it.size > 0 }) return null
        return "https://github.com/$REPOSITORY/releases/download/$tag/$filename"
    }
}

internal class ReleaseChecker(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false)
        .build(),
) {
    suspend fun latest(): PublishedRelease? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(LATEST)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "NotiRadar-Android")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) throw IOException("GitHub HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("Missing release data")
            json.decodeFromString<PublishedRelease>(body).takeUnless { it.draft || it.prerelease }
        }
    }
}
