package com.cloudwrist.music.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URL

data class StatsSyncResult(
    val success: Boolean,
    val addedLocal: Int = 0,
    val addedFavorites: Int = 0,
    val message: String,
)

/**
 * Zero-cloud bidirectional LAN HTTP sync between Android Phone and Wear OS Watch.
 * One device runs the lightweight host on port 18923; the peer connects to `ip:18923`,
 * exchanges listening stats + unified favorites in 1 round trip, and merges both ways.
 */
object ListeningStatsSync {
    const val DEFAULT_PORT = 18923

    fun localLanIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .asSequence()
            .filter { it.isUp && !it.isLoopback }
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
    ): String {
        val statsJson = statsRepo.exportJson()
        if (favoritesRepo == null) return statsJson
        return JSONObject()
            .put("version", 2)
            .put("stats", JSONArray(statsJson))
            .put("favorites", favoritesRepo.exportJson())
            .toString()
    }

    internal fun mergeSyncPayload(
        rawPayload: String,
        statsRepo: ListeningStatsRepository,
        favoritesRepo: UnifiedFavoritesRepository? = null,
    ): Pair<Int, Int> {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) return 0 to 0
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null && obj.has("stats")) {
                val statsArr = obj.optJSONArray("stats")?.toString().orEmpty()
                val addedStats = if (statsArr.isNotBlank()) statsRepo.mergeFromJson(statsArr) else 0
                val favRaw = obj.optString("favorites")
                val addedFavs = if (favoritesRepo != null && favRaw.isNotBlank()) {
                    favoritesRepo.importFromText(favRaw)
                } else 0
                return addedStats to addedFavs
            }
        }
        return statsRepo.mergeFromJson(trimmed) to 0
    }

    internal fun startHost(
        scope: CoroutineScope,
        repository: ListeningStatsRepository,
        favoritesRepository: UnifiedFavoritesRepository? = null,
        port: Int = DEFAULT_PORT,
        onSynced: (Int) -> Unit = {},
    ): Pair<ServerSocket?, Job?> {
        val server = runCatching { ServerSocket(port) }.getOrNull() ?: return null to null
        val job = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && !server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        socket.use { s ->
                            s.soTimeout = 6_000
                            val input = BufferedInputStream(s.getInputStream())
                            val headerBuilder = StringBuilder()
                            var contentLength = 0
                            while (true) {
                                val line = readAsciiLine(input) ?: break
                                if (line.isEmpty()) break
                                headerBuilder.append(line).append('\n')
                                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                    contentLength = line.substringAfter(':').trim().toIntOrNull()?.coerceIn(0, 4_194_304) ?: 0
                                }
                            }
                            val bodyBytes = if (contentLength > 0) {
                                val buf = ByteArray(contentLength)
                                var read = 0
                                while (read < contentLength) {
                                    val n = input.read(buf, read, contentLength - read)
                                    if (n <= 0) break
                                    read += n
                                }
                                buf.copyOf(read)
                            } else ByteArray(0)

                            val (addedStats, addedFavs) = if (bodyBytes.isNotEmpty()) {
                                mergeSyncPayload(
                                    String(bodyBytes, Charsets.UTF_8),
                                    repository,
                                    favoritesRepository,
                                )
                            } else 0 to 0
                            if (addedStats + addedFavs > 0) onSynced(addedStats + addedFavs)

                            val mergedPayload = buildSyncEnvelope(repository, favoritesRepository).toByteArray(Charsets.UTF_8)
                            val out = BufferedOutputStream(s.getOutputStream())
                            val respHeader = "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/json; charset=utf-8\r\n" +
                                "Content-Length: ${mergedPayload.size}\r\n" +
                                "Connection: close\r\n\r\n"
                            out.write(respHeader.toByteArray(Charsets.US_ASCII))
                            out.write(mergedPayload)
                            out.flush()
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
    ): StatsSyncResult = withContext(Dispatchers.IO) {
        val cleaned = hostInput.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore('/')
        if (cleaned.isBlank()) {
            return@withContext StatsSyncResult(false, message = "请输入对方设备的局域网 IP 地址")
        }
        val address = if (':' in cleaned) cleaned else "$cleaned:$DEFAULT_PORT"
        val url = runCatching { URL("http://$address/sync") }.getOrNull()
            ?: return@withContext StatsSyncResult(false, message = "IP 地址格式无效")
        val conn = runCatching { url.openConnection() as HttpURLConnection }.getOrNull()
            ?: return@withContext StatsSyncResult(false, message = "无法连接目标设备")
        try {
            val payload = buildSyncEnvelope(repository, favoritesRepository).toByteArray(Charsets.UTF_8)
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 4_500
            conn.readTimeout = 7_000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Content-Length", payload.size.toString())
            conn.outputStream.use { it.write(payload) }
            if (conn.responseCode !in 200..299) {
                return@withContext StatsSyncResult(false, message = "同步失败（HTTP ${conn.responseCode}）")
            }
            val respText = conn.inputStream.use { String(it.readBounded(4_194_304), Charsets.UTF_8) }
            val (addedStats, addedFavs) = mergeSyncPayload(respText, repository, favoritesRepository)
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
        } catch (_: Exception) {
            StatsSyncResult(false, message = "连接失败，请确认手机与手表在同一 Wi-Fi 且对方已打开 App")
        } finally {
            conn.disconnect()
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }
}
