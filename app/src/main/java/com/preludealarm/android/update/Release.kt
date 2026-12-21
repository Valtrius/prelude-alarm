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
        fun parse(json: String): Release = from(JSON.decodeFromString<GitHubRelease>(json))

        /** Reads the newest usable release of a list of the GitHub API, whose order is not the one of the versions. */
        fun parseNewest(json: String): Release =
            JSON.decodeFromString<List<GitHubRelease>>(json)
                .mapNotNull { release -> runCatching { from(release).let { it to Version(it.version) } }.getOrNull() }
                .maxBy { (_, version) -> version }
                .first

        private fun from(release: GitHubRelease): Release {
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

fun isNewer(candidate: String, current: String): Boolean = Version(candidate) > Version(current)

/** Orders versions like semver, except that rc10 comes after rc2. */
private class Version(name: String) : Comparable<Version> {
    private val numbers = name.substringBefore('+').substringBefore('-').split('.').map(String::toInt).also { require(it.size == 3) { "Not a version: $name" } }
    private val preRelease = name.substringBefore('+').substringAfter('-', "").let { suffix -> DIGITS_OR_NOT.findAll(suffix).map { it.value }.toList() }

    override fun compareTo(other: Version): Int {
        numbers.zip(other.numbers) { a, b -> a.compareTo(b) }.firstOrNull { it != 0 }?.let { return it }
        if (preRelease.isEmpty() || other.preRelease.isEmpty()) return other.preRelease.size.compareTo(preRelease.size)
        return preRelease.zip(other.preRelease, ::comparePart).firstOrNull { it != 0 } ?: preRelease.size.compareTo(other.preRelease.size)
    }

    private fun comparePart(a: String, b: String): Int {
        val (left, right) = a.toBigIntegerOrNull() to b.toBigIntegerOrNull()
        return if (left != null && right != null) left.compareTo(right) else a.compareTo(b)
    }

    private companion object {
        val DIGITS_OR_NOT = Regex("\\d+|\\D+")
    }
}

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
