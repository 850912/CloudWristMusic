package com.cloudwrist.music.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseUpdate(
    val hasUpdate: Boolean,
    val latestTag: String = "",
    val releaseName: String = "",
    val releaseNotes: String = "",
    val releaseUrl: String = "https://github.com/850912/CloudWristMusic/releases",
    val apkDownloadUrl: String? = null,
    val error: String? = null,
)

object GitHubUpdateChecker {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/850912/CloudWristMusic/releases/latest"

    /**
     * Compares two dot-separated version strings (e.g. "1.2.0.0" vs "v1.2.1.0").
     * Returns > 0 if [latest] is newer than [current], 0 if equal, < 0 if older.
     */
    fun compareVersions(current: String, latest: String): Int {
        fun parseParts(raw: String): Pair<List<Int>, Boolean> {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            val isPre = cleaned.contains("-", ignoreCase = true) || cleaned.contains("beta", ignoreCase = true)
            val core = cleaned.substringBefore('-').substringBefore(' ')
            val nums = core.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            return nums to isPre
        }
        val (curParts, curPre) = parseParts(current)
        val (latParts, latPre) = parseParts(latest)
        val maxLen = maxOf(curParts.size, latParts.size)
        for (i in 0 until maxLen) {
            val c = curParts.getOrElse(i) { 0 }
            val l = latParts.getOrElse(i) { 0 }
            if (l != c) return l.compareTo(c)
        }
        // Same numeric version: stable release is newer than pre-release/beta
        if (curPre && !latPre) return 1
        if (!curPre && latPre) return -1
        return 0
    }

    fun extractBuildCode(text: String): Int? =
        Regex("""\(b(\d+)\)|\bBuild\s*(\d+)\b""", RegexOption.IGNORE_CASE)
            .find(text)
            ?.let { m -> (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull() }

    private fun unescapeJsonString(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val code = raw.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 6
                                continue
                            }
                        }
                        sb.append(c)
                        i++
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun extractTopLevelJsonString(json: String, key: String): String {
        val pattern = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val match = pattern.find(json) ?: return ""
        return unescapeJsonString(match.groupValues[1])
    }

    private fun extractFirstApkDownloadUrl(json: String): String? {
        val pattern = Regex(""""browser_download_url"\s*:\s*"((?:\\.|[^"\\])*)"""")
        return pattern.findAll(json)
            .map { unescapeJsonString(it.groupValues[1]).trim() }
            .firstOrNull { it.endsWith(".apk", ignoreCase = true) }
    }

    fun parseReleaseJson(
        jsonBody: String,
        currentVersionName: String,
        currentVersionCode: Long,
    ): GitHubReleaseUpdate {
        val tag = extractTopLevelJsonString(jsonBody, "tag_name").trim()
        val name = extractTopLevelJsonString(jsonBody, "name").trim().ifBlank { tag }
        val body = extractTopLevelJsonString(jsonBody, "body").trim()
        val htmlUrl = extractTopLevelJsonString(jsonBody, "html_url").trim()
            .ifBlank { "https://github.com/850912/CloudWristMusic/releases" }
        val apkUrl = extractFirstApkDownloadUrl(jsonBody)

        val verCmp = compareVersions(currentVersionName, tag)
        val remoteBuild = extractBuildCode(name) ?: extractBuildCode(body)
        val isNewer = when {
            verCmp > 0 -> true
            verCmp < 0 -> false
            remoteBuild != null && currentVersionCode > 0L -> remoteBuild.toLong() > currentVersionCode
            else -> false
        }
        return GitHubReleaseUpdate(
            hasUpdate = isNewer,
            latestTag = tag,
            releaseName = name,
            releaseNotes = body,
            releaseUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
        )
    }

    suspend fun checkLatestRelease(
        currentVersionName: String,
        currentVersionCode: Long,
    ): GitHubReleaseUpdate = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "CloudWristMusic/$currentVersionName")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    return@runCatching GitHubReleaseUpdate(
                        hasUpdate = false,
                        error = "检查失败（HTTP $code）",
                    )
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseReleaseJson(body, currentVersionName, currentVersionCode)
            } finally {
                conn.disconnect()
            }
        }.getOrElse { e ->
            GitHubReleaseUpdate(
                hasUpdate = false,
                error = "网络不可用：${e.message?.take(32) ?: "请稍后重试"}",
            )
        }
    }
}
