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
    private val STATIC_MANIFEST_URLS = listOf(
        "https://850912.github.io/CloudWristMusic/latest_release.json",
        "https://cdn.jsdelivr.net/gh/850912/CloudWristMusic@main/docs/latest_release.json",
        "https://raw.githubusercontent.com/850912/CloudWristMusic/main/docs/latest_release.json",
    )
    private const val RELEASES_ATOM_URL = "https://github.com/850912/CloudWristMusic/releases.atom"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/850912/CloudWristMusic/releases/latest"
    private const val DEFAULT_RELEASES_URL = "https://github.com/850912/CloudWristMusic/releases"

    private data class ParsedVersion(
        val core: List<Int>,
        val isPre: Boolean,
        val preNum: Int,
    )

    private fun parseVersion(raw: String): ParsedVersion {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val preMatch = Regex("""(?i)(?:-|\s)?(alpha|beta|rc|pre)[._-]?(\d*)""").find(cleaned)
        val isPre = preMatch != null || cleaned.contains('-')
        val preNum = preMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        val coreStr = if (preMatch != null) {
            cleaned.substring(0, preMatch.range.first)
        } else {
            cleaned.substringBefore('-').substringBefore(' ')
        }
        val nums = coreStr.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        return ParsedVersion(nums, isPre, preNum)
    }

    internal fun isPrereleaseVersion(version: String): Boolean = parseVersion(version).isPre

    /**
     * Compares two dot-separated version strings (e.g. "1.2.0.0" vs "v1.2.1.0", "1.3.0.0beta3" vs "v1.3.0.0beta5").
     * Returns > 0 if [latest] is newer than [current], 0 if equal, < 0 if older.
     */
    fun compareVersions(current: String, latest: String): Int {
        val cur = parseVersion(current)
        val lat = parseVersion(latest)
        val maxLen = maxOf(cur.core.size, lat.core.size)
        for (i in 0 until maxLen) {
            val c = cur.core.getOrElse(i) { 0 }
            val l = lat.core.getOrElse(i) { 0 }
            if (l != c) return l.compareTo(c)
        }
        // Same core numeric version: stable release is newer than pre-release/beta
        if (cur.isPre && !lat.isPre) return 1
        if (!cur.isPre && lat.isPre) return -1
        // Both pre-release on same core version: compare beta/pre number (e.g. beta5 > beta3)
        if (cur.isPre && lat.isPre && cur.preNum != lat.preNum) {
            return lat.preNum.compareTo(cur.preNum)
        }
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

    private fun extractJsonString(json: String, key: String): String {
        val pattern = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val match = pattern.find(json) ?: return ""
        return unescapeJsonString(match.groupValues[1])
    }

    private fun extractJsonLong(json: String, key: String): Long? {
        val pattern = Regex(""""${Regex.escape(key)}"\s*:\s*(\d+)""")
        return pattern.find(json)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    private fun extractJsonObject(json: String, key: String): String? {
        val keyMatch = Regex(""""${Regex.escape(key)}"\s*:\s*\{""").find(json) ?: return null
        val start = keyMatch.range.last
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until json.length) {
            val ch = json[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) return json.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun extractFirstApkDownloadUrl(json: String): String? {
        val direct = extractJsonString(json, "apk_url").trim()
        if (direct.endsWith(".apk", ignoreCase = true)) return direct
        val pattern = Regex(""""browser_download_url"\s*:\s*"((?:\\.|[^"\\])*)"""")
        return pattern.findAll(json)
            .map { unescapeJsonString(it.groupValues[1]).trim() }
            .firstOrNull { it.endsWith(".apk", ignoreCase = true) }
    }

    private fun buildUpdateResult(
        tag: String,
        name: String,
        body: String,
        htmlUrl: String,
        apkUrl: String?,
        remoteBuild: Long?,
        currentVersionName: String,
        currentVersionCode: Long,
    ): GitHubReleaseUpdate {
        val verCmp = compareVersions(currentVersionName, tag)
        val isNewer = when {
            verCmp > 0 -> true
            verCmp < 0 -> false
            remoteBuild != null && currentVersionCode > 0L -> remoteBuild > currentVersionCode
            else -> false
        }
        return GitHubReleaseUpdate(
            hasUpdate = isNewer,
            latestTag = tag,
            releaseName = name.ifBlank { tag },
            releaseNotes = body,
            releaseUrl = htmlUrl.ifBlank { DEFAULT_RELEASES_URL },
            apkDownloadUrl = apkUrl,
        )
    }

    fun parseReleaseJson(
        jsonBody: String,
        currentVersionName: String,
        currentVersionCode: Long,
    ): GitHubReleaseUpdate {
        val tag = extractJsonString(jsonBody, "tag_name").trim()
        val name = extractJsonString(jsonBody, "name").trim().ifBlank { tag }
        val body = extractJsonString(jsonBody, "body").trim()
        val htmlUrl = extractJsonString(jsonBody, "html_url").trim().ifBlank { DEFAULT_RELEASES_URL }
        val apkUrl = extractFirstApkDownloadUrl(jsonBody)
        val remoteBuild = extractJsonLong(jsonBody, "version_code")
            ?: (extractBuildCode(name) ?: extractBuildCode(body))?.toLong()
        return buildUpdateResult(tag, name, body, htmlUrl, apkUrl, remoteBuild, currentVersionName, currentVersionCode)
    }

    /**
     * Parses our zero-rate-limit static manifest (`docs/latest_release.json`) containing both
     * `stable` and `prerelease` tracks. Users running a beta/pre-release build automatically
     * check both tracks and receive whichever is newer; stable users track `stable`.
     */
    fun parseStaticManifestJson(
        jsonBody: String,
        currentVersionName: String,
        currentVersionCode: Long,
    ): GitHubReleaseUpdate? {
        val stableObj = extractJsonObject(jsonBody, "stable")
        val preObj = extractJsonObject(jsonBody, "prerelease")
        val stableRes = stableObj?.let { parseReleaseJson(it, currentVersionName, currentVersionCode) }
            ?.takeIf { it.latestTag.isNotBlank() }
        val preRes = preObj?.let { parseReleaseJson(it, currentVersionName, currentVersionCode) }
            ?.takeIf { it.latestTag.isNotBlank() }

        if (isPrereleaseVersion(currentVersionName)) {
            if (preRes != null && stableRes != null) {
                return if (compareVersions(stableRes.latestTag, preRes.latestTag) >= 0) preRes else stableRes
            }
            return preRes ?: stableRes
        }
        return stableRes ?: preRes
    }

    /**
     * Fallback parser for GitHub's public `releases.atom` feed (zero API rate limit).
     */
    fun parseReleasesAtom(
        xmlBody: String,
        currentVersionName: String,
        currentVersionCode: Long,
    ): GitHubReleaseUpdate? {
        val wantPre = isPrereleaseVersion(currentVersionName)
        val entryRegex = Regex("""<entry>([\s\S]*?)</entry>""")
        for (m in entryRegex.findAll(xmlBody)) {
            val entry = m.groupValues[1]
            val title = Regex("""<title[^>]*>([\s\S]*?)</title>""").find(entry)?.groupValues?.get(1)?.trim().orEmpty()
            val href = Regex("""<link[^>]*href="([^"]+)"""").find(entry)?.groupValues?.get(1)?.trim().orEmpty()
            val tag = href.substringAfter("/releases/tag/", "").ifBlank { title.substringBefore(' ') }.trim()
            if (tag.isBlank()) continue
            if (!wantPre && isPrereleaseVersion(tag)) continue
            val remoteBuild = extractBuildCode(title)?.toLong()
            return buildUpdateResult(
                tag = tag,
                name = title.ifBlank { tag },
                body = "",
                htmlUrl = href.ifBlank { DEFAULT_RELEASES_URL },
                apkUrl = null,
                remoteBuild = remoteBuild,
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
            )
        }
        return null
    }

    private fun httpGet(urlStr: String, accept: String, userAgent: String): Pair<Int, String?> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 7_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Cache-Control", "no-cache")
        }
        return try {
            val code = conn.responseCode
            if (code in 200..299) {
                code to conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                code to null
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun checkLatestRelease(
        currentVersionName: String,
        currentVersionCode: Long,
    ): GitHubReleaseUpdate = withContext(Dispatchers.IO) {
        val ua = "CloudWristMusic/$currentVersionName"
        var lastErrorCode: Int? = null
        var lastException: String? = null

        // 1. Zero-rate-limit static manifest across GitHub Pages, jsDelivr CDN, and GitHub Raw
        for (manifestUrl in STATIC_MANIFEST_URLS) {
            val res = runCatching { httpGet(manifestUrl, "application/json", ua) }
            val (code, body) = res.getOrElse { e ->
                lastException = e.message
                -1 to null
            }
            if (code in 200..299 && !body.isNullOrBlank()) {
                val parsed = parseStaticManifestJson(body, currentVersionName, currentVersionCode)
                if (parsed != null) return@withContext parsed
            } else if (code > 0) {
                lastErrorCode = code
            }
        }

        // 2. GitHub public Releases Atom feed (zero API rate limit)
        runCatching { httpGet(RELEASES_ATOM_URL, "application/atom+xml, application/xml, text/xml", ua) }
            .onSuccess { (code, body) ->
                if (code in 200..299 && !body.isNullOrBlank()) {
                    val parsed = parseReleasesAtom(body, currentVersionName, currentVersionCode)
                    if (parsed != null) return@withContext parsed
                } else if (code > 0) {
                    lastErrorCode = code
                }
            }
            .onFailure { lastException = it.message }

        // 3. Last-resort GitHub REST API
        runCatching { httpGet(LATEST_RELEASE_API, "application/vnd.github+json", ua) }
            .onSuccess { (code, body) ->
                if (code in 200..299 && !body.isNullOrBlank()) {
                    return@withContext parseReleaseJson(body, currentVersionName, currentVersionCode)
                } else if (code > 0) {
                    lastErrorCode = code
                }
            }
            .onFailure { lastException = it.message }

        val errMsg = when {
            lastErrorCode == 403 -> "检查失败（接口访问受限，请稍后重试）"
            lastErrorCode != null -> "检查失败（HTTP $lastErrorCode）"
            else -> "网络不可用：${lastException?.take(32) ?: "请稍后重试"}"
        }
        GitHubReleaseUpdate(hasUpdate = false, error = errMsg)
    }
}
