package com.preludealarm.android.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A published version of the app and its APK. */
@Serializable
data class Release(
    val version: String,
    val notesUrl: String,
    val apkUrl: String,
    val apkSize: Long,
    val apkSha256: String,
) {
    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }

        /** Reads a release of the GitHub API, and throws when it has no APK or no digest to check it against. */
        fun parse(json: String): Release {
            val release = JSON.decodeFromString<GitHubRelease>(json)
            val apk = release.assets.first { it.name.endsWith(".apk") }
            return Release(
                version = release.tagName,
                notesUrl = release.htmlUrl,
                apkUrl = apk.downloadUrl,
                apkSize = apk.size,
                apkSha256 = requireNotNull(apk.digest) { "No digest for ${apk.name}" }.removePrefix("sha256:"),
            )
        }
    }
}

/** Whether the stable version [candidate] should replace [current], which may be a pre-release. */
fun isNewer(candidate: String, current: String): Boolean {
    val order = compareValuesBy(numbers(candidate), numbers(current), { it[0] }, { it[1] }, { it[2] })
    return order > 0 || (order == 0 && '-' in current && '-' !in candidate)
}

private fun numbers(version: String): List<Int> =
    version.substringBefore('+').substringBefore('-').split('.').map(String::toInt).also { require(it.size == 3) { "Not a version: $version" } }

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tagName: String,
    @SerialName("html_url") val htmlUrl: String,
    val assets: List<GitHubAsset>,
)

@Serializable
private data class GitHubAsset(
    val name: String,
    @SerialName("browser_download_url") val downloadUrl: String,
    val size: Long,
    val digest: String? = null,
)
