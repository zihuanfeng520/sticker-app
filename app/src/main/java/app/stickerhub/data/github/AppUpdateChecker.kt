package app.stickerhub.data.github

import app.stickerhub.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
private data class GitHubLatestReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubReleaseAssetDto> = emptyList()
)

@Serializable
private data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

data class AppUpdateInfo(
    val versionTag: String,
    val title: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val releasePageUrl: String
)

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateCheckResult
    data object UpToDate : AppUpdateCheckResult
    data object Error : AppUpdateCheckResult
}

class AppUpdateChecker {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(LATEST_RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "StickerHub-Android/$currentVersion")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext AppUpdateCheckResult.Error
                }
                val body = response.body.string()
                val dto = json.decodeFromString(GitHubLatestReleaseDto.serializer(), body)
                if (dto.tagName.isBlank()) {
                    return@withContext AppUpdateCheckResult.UpToDate
                }
                if (!isNewerVersion(dto.tagName, currentVersion)) {
                    return@withContext AppUpdateCheckResult.UpToDate
                }
                val apkUrl = dto.assets
                    .firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                    ?.browserDownloadUrl
                    ?.takeIf { it.isNotBlank() }
                    ?: dto.htmlUrl

                AppUpdateCheckResult.UpdateAvailable(
                    AppUpdateInfo(
                        versionTag = dto.tagName,
                        title = dto.name.ifBlank { dto.tagName },
                        releaseNotes = dto.body.trim(),
                        downloadUrl = apkUrl,
                        releasePageUrl = dto.htmlUrl
                    )
                )
            }
        } catch (_: Throwable) {
            AppUpdateCheckResult.Error
        }
    }

    companion object {
        private const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/zihuanfeng520/sticker-app/releases/latest"

        fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
            val remoteParts = parseSemver(remoteTag)
            val currentParts = parseSemver(currentVersion)
            val len = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until len) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun parseSemver(raw: String): List<Int> {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
            return cleaned.split('.').map { it.toIntOrNull() ?: 0 }
        }
    }
}
