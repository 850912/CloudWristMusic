package com.cloudwrist.music.data

import android.content.Context

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder

data class StatsSyncResult(
    val success: Boolean,
    val addedLocal: Int = 0,
    val addedFavorites: Int = 0,
    val message: String,
)

/**
 * Zero-cloud bidirectional LAN TCP/HTTP sync & Wi-Fi audio transfer between Android Phone and Wear OS Watch.
 * Uses raw TCP sockets (immune to Android Cleartext HTTP policy) on port 18923:
 * - POST /sync : exchanges listening stats + unified favorites in 1 round trip
 * - POST /upload-track : receives an offline audio file pushed from Phone to Watch
 */
object ListeningStatsSync {
    const val DEFAULT_PORT = 18923
    private const val MAX_JSON_BYTES = 4 * 1024 * 1024
    private const val MAX_AUDIO_BYTES = 64 * 1024 * 1024
    private const val MAX_HEADER_LINE_LEN = 4096

    @Volatile
    var pairingToken: String? = null

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val ab = a.toByteArray(Charsets.UTF_8)
        val bb = b.toByteArray(Charsets.UTF_8)
        if (ab.size != bb.size) return false
        var diff = 0
        for (i in ab.indices) diff = diff or (ab[i].toInt() xor bb[i].toInt())
        return diff == 0
    }

    private fun tokenHeaderLine(): String =
        pairingToken?.takeIf { it.isNotBlank() }?.let { "X-Sync-Token: $it\r\n" }.orEmpty()

    fun localLanIp(): String? = runCatching {
        val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
        // Prefer wlan interfaces first
        val sorted = ifaces.sortedByDescending { it.name.startsWith("wlan", ignoreCase = true) }
        sorted.asSequence()
            .flatMap { it.inetAddresses.toList().asSequence() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .firstOrNull { ip ->
                ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")
            }
    }.getOrNull()

    internal fun buildSyncEnvelope(
        statsRepo: ListeningStatsRepository,
        favoritesRepo: UnifiedFavoritesRepository? = null,
        includeStats: Boolean = true,
        includeFavorites: Boolean = true,
        uiPrefsJson: String? = null,
        audioAndOffsetsJson: String? = null,
    ): String {
        if (!includeFavorites && uiPrefsJson == null && audioAndOffsetsJson == null && includeStats && favoritesRepo == null) {
            return statsRepo.exportJson()
        }
        val obj = JSONObject().put("version", 4)
        if (includeStats) {
            val statsJson = statsRepo.exportJson()
            val statsValue: Any = when {
                statsJson.trim().startsWith("{") -> JSONObject(statsJson)
                statsJson.trim().startsWith("[") -> JSONArray(statsJson)
                else -> statsJson
            }
            obj.put("stats", statsValue)
        }
        if (includeFavorites && favoritesRepo != null) {
            obj.put("favorites", favoritesRepo.exportJson())
        }
        if (!uiPrefsJson.isNullOrBlank()) {
            obj.put("uiPrefs", uiPrefsJson)
        }
        if (!audioAndOffsetsJson.isNullOrBlank()) {
            obj.put("audioAndOffsets", audioAndOffsetsJson)
        }
        return obj.toString()
    }

    internal fun mergeSyncPayload(
        rawPayload: String,
        statsRepo: ListeningStatsRepository,
        favoritesRepo: UnifiedFavoritesRepository? = null,
        applyStats: Boolean = true,
        applyFavorites: Boolean = true,
        onUiPrefsReceived: ((String) -> Unit)? = null,
        onAudioAndOffsetsReceived: ((String) -> Unit)? = null,
    ): Pair<Int, Int> {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) return 0 to 0
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null && (obj.has("stats") || obj.has("favorites") || obj.has("uiPrefs") || obj.has("audioAndOffsets") || obj.has("version"))) {
                val statsRaw = if (applyStats && obj.has("stats")) {
                    obj.optJSONObject("stats")?.toString()
                        ?: obj.optJSONArray("stats")?.toString()
                        ?: obj.optString("stats")
                } else ""
                val addedStats = if (statsRaw.isNotBlank()) statsRepo.mergeFromJson(statsRaw) else 0
                val favRaw = if (applyFavorites) obj.optString("favorites") else ""
                val addedFavs = if (favoritesRepo != null && favRaw.isNotBlank()) {
                    favoritesRepo.importFromText(favRaw)
                } else 0
                val uiPrefs = obj.optString("uiPrefs")
                if (uiPrefs.isNotBlank()) {
                    onUiPrefsReceived?.invoke(uiPrefs)
                }
                val audioAndOffsets = obj.optString("audioAndOffsets")
                if (audioAndOffsets.isNotBlank()) {
                    onAudioAndOffsetsReceived?.invoke(audioAndOffsets)
                }
                return addedStats to addedFavs
            }
        }
        return (if (applyStats) statsRepo.mergeFromJson(trimmed) else 0) to 0
    }

    internal fun startHost(
        scope: CoroutineScope,
        repository: ListeningStatsRepository,
        favoritesRepository: UnifiedFavoritesRepository? = null,
        downloadRepository: NetEaseDownloadRepository? = null,
        port: Int = DEFAULT_PORT,
        onSynced: (Int) -> Unit = {},
        onTrackReceived: (String) -> Unit = {},
        includeStatsProvider: () -> Boolean = { true },
        includeFavoritesProvider: () -> Boolean = { true },
        uiPrefsProvider: () -> String? = { null },
        onUiPrefsReceived: ((String) -> Unit)? = null,
        audioAndOffsetsProvider: () -> String? = { null },
        onAudioAndOffsetsReceived: ((String) -> Unit)? = null,
        onLyricAssetReceived: ((Long, String, String, String, Long, String) -> Unit)? = null,
        onMetadataBatchReceived: ((JSONArray) -> Int)? = null,
    ): Pair<ServerSocket?, Job?> {
        val server = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(port))
            }
        }.getOrNull() ?: return null to null

        val job = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && !server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        runCatching {
                            socket.use { s ->
                                s.soTimeout = 20_000
                                val input = BufferedInputStream(s.getInputStream())
                                val requestLine = readAsciiLine(input) ?: return@use
                                val path = requestLine.split(' ').getOrNull(1).orEmpty()
                                val headers = mutableMapOf<String, String>()
                                var contentLength = 0
                                var headerCount = 0
                                while (headerCount < 64) {
                                    val line = readAsciiLine(input) ?: break
                                    if (line.isEmpty()) break
                                    headerCount++
                                    val colon = line.indexOf(':')
                                    if (colon > 0) {
                                        val k = line.substring(0, colon).trim().lowercase()
                                        val v = line.substring(colon + 1).trim()
                                        headers[k] = v
                                        if (k == "content-length") {
                                            contentLength = v.toIntOrNull()?.coerceIn(0, MAX_AUDIO_BYTES) ?: 0
                                        }
                                    }
                                }

                                val out = BufferedOutputStream(s.getOutputStream())
                                val requiredToken = pairingToken
                                if (!requiredToken.isNullOrBlank()) {
                                    val provided = headers["x-sync-token"].orEmpty()
                                    if (!constantTimeEquals(requiredToken, provided)) {
                                        writeHttpResponse(out, 403, """{"ok":false,"error":"unauthorized"}""".toByteArray())
                                        return@use
                                    }
                                }
                                if (path.startsWith("/downloaded-ids")) {
                                    val idsArr = JSONArray()
                                    downloadRepository?.tracks?.value?.forEach { idsArr.put(it.id) }
                                    val resp = JSONObject().put("ids", idsArr).toString().toByteArray(Charsets.UTF_8)
                                    writeHttpResponse(out, 200, resp)
                                } else if (path.startsWith("/upload-metadata")) {
                                    val clampedLen = contentLength.coerceAtMost(12 * 1024 * 1024)
                                    val bodyBytes = if (clampedLen > 0) readExact(input, clampedLen) else ByteArray(0)
                                    val importedCount = runCatching {
                                        val obj = JSONObject(String(bodyBytes, Charsets.UTF_8))
                                        val items = obj.optJSONArray("items") ?: JSONArray()
                                        onMetadataBatchReceived?.invoke(items) ?: 0
                                    }.getOrDefault(0)
                                    val respBody = JSONObject().put("ok", true).put("imported", importedCount).toString().toByteArray(Charsets.UTF_8)
                                    writeHttpResponse(out, 200, respBody)
                                } else if (path.startsWith("/upload-track-assets")) {
                                    val clampedLen = contentLength.coerceAtMost(8 * 1024 * 1024)
                                    val bodyBytes = if (clampedLen > 0) readExact(input, clampedLen) else ByteArray(0)
                                    val ok = runCatching {
                                        val obj = JSONObject(String(bodyBytes, Charsets.UTF_8))
                                        val id = obj.optLong("id", 0L)
                                        val title = obj.optString("title")
                                        val artist = obj.optString("artist")
                                        val album = obj.optString("album")
                                        val durationMs = obj.optLong("durationMs", 0L)
                                        val coverB64 = obj.optString("coverBase64")
                                        if (id != 0L && coverB64.isNotBlank() && downloadRepository != null) {
                                            val cBytes = Base64.decode(coverB64, Base64.DEFAULT)
                                            downloadRepository.attachTransferredCover(id, cBytes)
                                        }
                                        val lyricJson = obj.optString("lyricJson")
                                        if (lyricJson.isNotBlank()) {
                                            onLyricAssetReceived?.invoke(id, title, artist, album, durationMs, lyricJson)
                                        }
                                        true
                                    }.getOrDefault(false)
                                    val respBody = JSONObject().put("ok", ok).toString().toByteArray(Charsets.UTF_8)
                                    writeHttpResponse(out, if (ok) 200 else 400, respBody)
                                } else if (path.startsWith("/upload-track")) {
                                    if (downloadRepository == null || contentLength <= 0) {
                                        writeHttpResponse(out, 400, """{"ok":false,"error":"empty"}""".toByteArray())
                                        return@use
                                    }
                                    val trackId = headers["x-track-id"]?.toLongOrNull() ?: 0L
                                    val title = decodeHeader(headers["x-track-title"].orEmpty())
                                    val artist = decodeHeader(headers["x-track-artist"].orEmpty())
                                    val album = decodeHeader(headers["x-track-album"].orEmpty())
                                    val durationMs = headers["x-track-duration"]?.toLongOrNull() ?: 0L
                                    val ext = headers["x-track-ext"].orEmpty().ifBlank { "mp3" }
                                    // Stream directly from socket to disk in 32KB chunks (zero 64MB heap OOM on Wear OS)
                                    val saved = downloadRepository.importTransferredTrackStream(
                                        id = trackId,
                                        title = title,
                                        artist = artist,
                                        album = album,
                                        durationMs = durationMs,
                                        ext = ext,
                                        inputStream = input,
                                        expectedBytes = contentLength.toLong(),
                                    )
                                    if (saved != null) {
                                        onTrackReceived(saved.title)
                                        writeHttpResponse(out, 200, """{"ok":true}""".toByteArray())
                                    } else {
                                        writeHttpResponse(out, 500, """{"ok":false}""".toByteArray())
                                    }
                                } else {
                                    val clampedLen = contentLength.coerceAtMost(MAX_JSON_BYTES)
                                    val bodyBytes = if (clampedLen > 0) readExact(input, clampedLen) else ByteArray(0)
                                    val allowStats = includeStatsProvider()
                                    val allowFavs = includeFavoritesProvider()
                                    val (addedStats, addedFavs) = if (bodyBytes.isNotEmpty()) {
                                        mergeSyncPayload(
                                            String(bodyBytes, Charsets.UTF_8),
                                            repository,
                                            favoritesRepository,
                                            applyStats = allowStats,
                                            applyFavorites = allowFavs,
                                            onUiPrefsReceived = onUiPrefsReceived,
                                            onAudioAndOffsetsReceived = onAudioAndOffsetsReceived,
                                        )
                                    } else 0 to 0
                                    onSynced(addedStats + addedFavs)
                                    val mergedPayload = buildSyncEnvelope(
                                        statsRepo = repository,
                                        favoritesRepo = favoritesRepository,
                                        includeStats = allowStats,
                                        includeFavorites = allowFavs,
                                        uiPrefsJson = uiPrefsProvider(),
                                        audioAndOffsetsJson = audioAndOffsetsProvider(),
                                    ).toByteArray(Charsets.UTF_8)
                                    writeHttpResponse(out, 200, mergedPayload)
                                }
                            }
                        }
                    }
                }
            } finally {
                runCatching { server.close() }
            }
        }
        return server to job
    }

    internal suspend fun syncWithHost(
        hostInput: String,
        repository: ListeningStatsRepository,
        favoritesRepository: UnifiedFavoritesRepository? = null,
        socketFactory: javax.net.SocketFactory? = null,
        includeStats: Boolean = true,
        includeFavorites: Boolean = true,
        uiPrefsJson: String? = null,
        onUiPrefsReceived: ((String) -> Unit)? = null,
        audioAndOffsetsJson: String? = null,
        onAudioAndOffsetsReceived: ((String) -> Unit)? = null,
    ): StatsSyncResult = withContext(Dispatchers.IO) {
        val (host, port) = parseHostPort(hostInput)
            ?: return@withContext StatsSyncResult(false, message = "请输入有效的局域网 IP 地址")
        try {
            val payload = buildSyncEnvelope(
                statsRepo = repository,
                favoritesRepo = favoritesRepository,
                includeStats = includeStats,
                includeFavorites = includeFavorites,
                uiPrefsJson = uiPrefsJson,
                audioAndOffsetsJson = audioAndOffsetsJson,
            ).toByteArray(Charsets.UTF_8)
            (socketFactory?.createSocket() ?: Socket()).use { sock ->
                sock.connect(InetSocketAddress(host, port), 4_500)
                sock.soTimeout = 7_000
                val out = BufferedOutputStream(sock.getOutputStream())
                val reqHeader = "POST /sync HTTP/1.1\r\n" +
                    "Host: $host:$port\r\n" +
                    "Content-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: ${payload.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(reqHeader.toByteArray(Charsets.US_ASCII))
                out.write(payload)
                out.flush()

                val input = BufferedInputStream(sock.getInputStream())
                val statusLine = readAsciiLine(input).orEmpty()
                val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                var respLen = -1
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        respLen = line.substringAfter(':').trim().toIntOrNull()?.coerceIn(0, MAX_JSON_BYTES) ?: -1
                    }
                }
                if (statusCode !in 200..299) {
                    return@withContext StatsSyncResult(false, message = "对端返回异常（HTTP $statusCode）")
                }
                val respBytes = if (respLen >= 0) readExact(input, respLen) else input.readBounded(MAX_JSON_BYTES)
                val respText = String(respBytes, Charsets.UTF_8)
                val (addedStats, addedFavs) = mergeSyncPayload(
                    rawPayload = respText,
                    statsRepo = repository,
                    favoritesRepo = favoritesRepository,
                    applyStats = includeStats,
                    applyFavorites = includeFavorites,
                    onUiPrefsReceived = onUiPrefsReceived,
                    onAudioAndOffsetsReceived = onAudioAndOffsetsReceived,
                )
                val msg = when {
                    addedStats > 0 && addedFavs > 0 -> "双向同步完成，新增 $addedStats 条记录、$addedFavs 首收藏"
                    addedStats > 0 -> "双向同步完成，新增 $addedStats 条播放记录"
                    addedFavs > 0 -> "双向同步完成，新增 $addedFavs 首收藏"
                    else -> "双向同步完成，数据已是最新"
                }
                StatsSyncResult(
                    success = true,
                    addedLocal = addedStats,
                    addedFavorites = addedFavs,
                    message = msg,
                )
            }
        } catch (_: SocketTimeoutException) {
            StatsSyncResult(false, message = "连接 $host:$port 超时，请确认同一 Wi-Fi 且对方已打开 App")
        } catch (e: Exception) {
            val detail = e.message?.take(42).orEmpty()
            StatsSyncResult(false, message = "连接 $host:$port 失败${if (detail.isNotBlank()) "（$detail）" else ""}")
        }
    }

    /**
     * Transfers a downloaded local audio file from Phone to Watch over Wi-Fi LAN TCP.
     */
    internal suspend fun fetchPeerDownloadedIds(
        hostInput: String,
        socketFactory: javax.net.SocketFactory? = null,
    ): Set<Long>? = withContext(Dispatchers.IO) {
        val (host, port) = parseHostPort(hostInput) ?: return@withContext null
        runCatching {
            (socketFactory?.createSocket() ?: Socket()).use { sock ->
                sock.connect(InetSocketAddress(host, port), 3_500)
                sock.soTimeout = 5_000
                val out = BufferedOutputStream(sock.getOutputStream())
                val reqHeader = "GET /downloaded-ids HTTP/1.1\r\n" +
                    "Host: $host:$port\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(reqHeader.toByteArray(Charsets.US_ASCII))
                out.flush()

                val input = BufferedInputStream(sock.getInputStream())
                val statusLine = readAsciiLine(input).orEmpty()
                val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                var respLen = -1
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        respLen = line.substringAfter(':').trim().toIntOrNull() ?: -1
                    }
                }
                if (code !in 200..299) return@withContext null
                val respBytes = if (respLen >= 0) readExact(input, respLen.coerceAtMost(MAX_JSON_BYTES)) else input.readBytes()
                val obj = JSONObject(String(respBytes, Charsets.UTF_8))
                val arr = obj.optJSONArray("ids") ?: return@withContext emptySet()
                val set = LinkedHashSet<Long>(arr.length())
                for (i in 0 until arr.length()) {
                    set.add(arr.optLong(i))
                }
                set
            }
        }.getOrNull()
    }

    internal suspend fun sendMetadataBatchToHost(
        hostPort: String,
        items: List<JSONObject>,
        socketFactory: javax.net.SocketFactory? = null,
    ): Pair<Boolean, Int> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext true to 0
        val (host, port) = parseHostPort(hostPort) ?: return@withContext false to 0
        val payload = JSONObject().put("items", JSONArray(items)).toString().toByteArray(Charsets.UTF_8)
        runCatching {
            val sock = socketFactory?.createSocket() ?: Socket()
            sock.use { s ->
                s.connect(InetSocketAddress(host, port), 5_000)
                s.soTimeout = 15_000
                val out = BufferedOutputStream(s.getOutputStream())
                val reqHeader = "POST /upload-metadata HTTP/1.1\r\n" +
                    "Host: $host:$port\r\n" +
                    "Content-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: ${payload.size}\r\n" +
                    tokenHeaderLine() +
                    "Connection: close\r\n\r\n"
                out.write(reqHeader.toByteArray(Charsets.US_ASCII))
                out.write(payload)
                out.flush()
                val input = BufferedInputStream(s.getInputStream())
                val statusLine = readAsciiLine(input).orEmpty()
                if (!statusLine.contains(" 200")) return@withContext false to 0
                var contentLen = 0
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("content-length:", ignoreCase = true)) {
                        contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                    }
                }
                val body = if (contentLen > 0) String(readExact(input, contentLen.coerceAtMost(65_536)), Charsets.UTF_8) else ""
                val imported = runCatching { JSONObject(body).optInt("imported", 0) }.getOrDefault(0)
                true to imported
            }
        }.getOrDefault(false to 0)
    }

    internal suspend fun sendTrackAssetsToHost(
        hostInput: String,
        track: DownloadedNetEaseTrack,
        coverBytes: ByteArray?,
        lyricJson: String?,
        socketFactory: javax.net.SocketFactory? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        if ((coverBytes == null || coverBytes.isEmpty()) && lyricJson.isNullOrBlank()) return@withContext true
        val (host, port) = parseHostPort(hostInput) ?: return@withContext false
        runCatching {
            val obj = JSONObject()
                .put("id", track.id)
                .put("title", track.title)
                .put("artist", track.artist)
                .put("album", track.album)
                .put("durationMs", track.durationMs)
            if (coverBytes != null && coverBytes.isNotEmpty() && coverBytes.size <= 3 * 1024 * 1024) {
                obj.put("coverBase64", Base64.encodeToString(coverBytes, Base64.NO_WRAP))
            }
            if (!lyricJson.isNullOrBlank()) {
                obj.put("lyricJson", lyricJson)
            }
            val payload = obj.toString().toByteArray(Charsets.UTF_8)
            (socketFactory?.createSocket() ?: Socket()).use { sock ->
                sock.connect(InetSocketAddress(host, port), 4_000)
                sock.soTimeout = 10_000
                val out = BufferedOutputStream(sock.getOutputStream())
                val reqHeader = "POST /upload-track-assets HTTP/1.1\r\n" +
                    "Host: $host:$port\r\n" +
                    "Content-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: ${payload.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(reqHeader.toByteArray(Charsets.US_ASCII))
                out.write(payload)
                out.flush()
                val input = BufferedInputStream(sock.getInputStream())
                val statusLine = readAsciiLine(input).orEmpty()
                val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                code in 200..299
            }
        }.getOrDefault(false)
    }

    internal suspend fun sendTrackToHost(
        hostInput: String,
        track: DownloadedNetEaseTrack,
        socketFactory: javax.net.SocketFactory? = null,
        onProgress: ((sentBytes: Long, totalBytes: Long, bytesPerSec: Long) -> Unit)? = null,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val (host, port) = parseHostPort(hostInput) ?: return@withContext (false to "未找到手表 IP，请先在同步页输入或等待发现")
        val file = File(track.filePath)
        if (!file.isFile || file.length() <= 0L) {
            return@withContext (false to "本地音频文件不存在")
        }
        val fileLen = file.length()
        if (fileLen > MAX_AUDIO_BYTES) {
            return@withContext (false to "文件超过 64MB 限制")
        }
        try {
            val ext = file.extension.ifBlank { "mp3" }
            (socketFactory?.createSocket() ?: Socket()).use { sock ->
                sock.connect(InetSocketAddress(host, port), 5_000)
                sock.soTimeout = 30_000
                val out = BufferedOutputStream(sock.getOutputStream(), 32 * 1024)
                val reqHeader = "POST /upload-track HTTP/1.1\r\n" +
                    "Host: $host:$port\r\n" +
                    tokenHeaderLine() +
                    "Content-Type: application/octet-stream\r\n" +
                    "Content-Length: $fileLen\r\n" +
                    "X-Track-Id: ${track.id}\r\n" +
                    "X-Track-Title: ${encodeHeader(track.title)}\r\n" +
                    "X-Track-Artist: ${encodeHeader(track.artist)}\r\n" +
                    "X-Track-Album: ${encodeHeader(track.album)}\r\n" +
                    "X-Track-Duration: ${track.durationMs}\r\n" +
                    "X-Track-Ext: $ext\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(reqHeader.toByteArray(Charsets.US_ASCII))
                val startNs = System.nanoTime()
                var lastReportNs = startNs
                var sentTotal = 0L
                file.inputStream().buffered(32 * 1024).use { fis ->
                    val buf = ByteArray(32 * 1024)
                    var remaining = fileLen
                    while (remaining > 0L) {
                        val n = fis.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        remaining -= n
                        sentTotal += n
                        val nowNs = System.nanoTime()
                        if (onProgress != null && (nowNs - lastReportNs >= 250_000_000L || remaining == 0L)) {
                            val elapsedSec = ((nowNs - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                            val bps = (sentTotal / elapsedSec).toLong()
                            onProgress(sentTotal, fileLen, bps)
                            lastReportNs = nowNs
                        }
                    }
                }
                out.flush()

                val input = BufferedInputStream(sock.getInputStream())
                val statusLine = readAsciiLine(input).orEmpty()
                val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                if (code in 200..299) {
                    true to "已无线传输「${track.title}」到手表"
                } else {
                    false to "手表接收失败（HTTP $code）"
                }
            }
        } catch (e: Exception) {
            false to "传输失败：${e.message?.take(40) ?: "请确认同 Wi-Fi 且手表已打开云腕音乐"}"
        }
    }

    /**
     * Transfers any local Song (via filePath or ContentResolver Uri) from Phone to Watch over Wi-Fi LAN TCP
     * using streaming chunked I/O (zero 64MB heap spike).
     */
    internal suspend fun sendLocalSongToHost(
        context: Context,
        hostInput: String,
        song: Song,
        socketFactory: javax.net.SocketFactory? = null,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val (host, port) = parseHostPort(hostInput) ?: return@withContext (false to "未找到手表 IP，请先在同步页输入或等待发现")
        val directFile = song.filePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile && it.length() > 0L }
        var tempFile: File? = null
        val sourceFile: File
        val ext: String
        if (directFile != null) {
            if (directFile.length() > MAX_AUDIO_BYTES) return@withContext (false to "「${song.title}」超过 64MB 限制")
            sourceFile = directFile
            ext = directFile.extension.ifBlank { "mp3" }
        } else {
            val mime = runCatching { context.contentResolver.getType(android.net.Uri.parse(song.contentUri)) }.getOrNull().orEmpty()
            ext = when {
                mime.contains("flac", true) -> "flac"
                mime.contains("mp4", true) || mime.contains("m4a", true) -> "m4a"
                mime.contains("ogg", true) -> "ogg"
                mime.contains("wav", true) -> "wav"
                else -> "mp3"
            }
            val staged = File(context.applicationContext.cacheDir, "lan_send_${System.nanoTime()}.$ext")
            val copied = runCatching {
                context.contentResolver.openInputStream(android.net.Uri.parse(song.contentUri))?.use { input ->
                    staged.outputStream().buffered(32 * 1024).use { out ->
                        val buf = ByteArray(32 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_AUDIO_BYTES) return@use -1L
                            out.write(buf, 0, n)
                        }
                        total
                    }
                } ?: -1L
            }.getOrDefault(-1L)
            if (copied <= 0L) {
                runCatching { staged.delete() }
                return@withContext (false to "无法读取「${song.title}」音频文件（或超过 64MB）")
            }
            tempFile = staged
            sourceFile = staged
        }
        try {
            val fileLen = sourceFile.length()
            val numericId = song.cloudId?.takeIf { it > 0L } ?: kotlin.math.abs(song.id.hashCode().toLong()).coerceAtLeast(1L)
            (socketFactory?.createSocket() ?: Socket()).use { sock ->
                sock.connect(InetSocketAddress(host, port), 5_000)
                sock.soTimeout = 30_000
                val out = BufferedOutputStream(sock.getOutputStream(), 32 * 1024)
                val reqHeader = "POST /upload-track HTTP/1.1\r\n" +
                    "Host: $host:$port\r\n" +
                    tokenHeaderLine() +
                    "Content-Type: application/octet-stream\r\n" +
                    "Content-Length: $fileLen\r\n" +
                    "X-Track-Id: $numericId\r\n" +
                    "X-Track-Title: ${encodeHeader(song.title)}\r\n" +
                    "X-Track-Artist: ${encodeHeader(song.artist)}\r\n" +
                    "X-Track-Album: ${encodeHeader(song.album)}\r\n" +
                    "X-Track-Duration: ${song.durationMs}\r\n" +
                    "X-Track-Ext: $ext\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(reqHeader.toByteArray(Charsets.US_ASCII))
                sourceFile.inputStream().buffered(32 * 1024).use { fis ->
                    val buf = ByteArray(32 * 1024)
                    var remaining = fileLen
                    while (remaining > 0L) {
                        val n = fis.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        remaining -= n
                    }
                }
                out.flush()

                val input = BufferedInputStream(sock.getInputStream())
                val statusLine = readAsciiLine(input).orEmpty()
                val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                if (code in 200..299) {
                    true to "已传输「${song.title}」到手表"
                } else {
                    false to "手表接收失败（HTTP $code）"
                }
            }
        } catch (e: Exception) {
            false to "传输失败：${e.message?.take(40) ?: "请确认同 Wi-Fi 且手表已打开云腕音乐"}"
        } finally {
            runCatching { tempFile?.delete() }
        }
    }

    private fun parseHostPort(raw: String): Pair<String, Int>? {
        val cleaned = raw.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore('/')
        if (cleaned.isBlank()) return null
        val host = cleaned.substringBefore(':').trim()
        val port = if (':' in cleaned) cleaned.substringAfter(':').toIntOrNull() ?: DEFAULT_PORT else DEFAULT_PORT
        if (host.isBlank() || port !in 1..65535) return null
        return host to port
    }

    private fun writeHttpResponse(out: BufferedOutputStream, code: Int, body: ByteArray) {
        val reason = if (code == 200) "OK" else "ERROR"
        val header = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun readExact(input: BufferedInputStream, length: Int): ByteArray {
        val buf = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(buf, read, length - read)
            if (n <= 0) break
            read += n
        }
        return if (read == length) buf else buf.copyOf(read)
    }

    private fun encodeHeader(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault("")

    private fun decodeHeader(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (sb.length < MAX_HEADER_LINE_LEN) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }
}
