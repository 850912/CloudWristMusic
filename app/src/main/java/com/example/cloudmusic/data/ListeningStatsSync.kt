package com.cloudwrist.music.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val message: String,
)

/**
 * Zero-cloud bidirectional LAN HTTP sync between Android Phone and Wear OS Watch.
 * One device starts the lightweight host on port 18923; the peer connects to `ip:18923`,
 * sends its sessions JSON, merges both ways in 1 round trip, and receives the merged JSON back.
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

    fun startHost(
        scope: CoroutineScope,
        repository: ListeningStatsRepository,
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

                            val added = if (bodyBytes.isNotEmpty()) {
                                repository.mergeFromJson(String(bodyBytes, Charsets.UTF_8))
                            } else 0
                            if (added > 0) onSynced(added)

                            val mergedPayload = repository.exportJson().toByteArray(Charsets.UTF_8)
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

    suspend fun syncWithHost(
        hostInput: String,
        repository: ListeningStatsRepository,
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
            val payload = repository.exportJson().toByteArray(Charsets.UTF_8)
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
            val added = repository.mergeFromJson(respText)
            StatsSyncResult(
                success = true,
                addedLocal = added,
                message = if (added > 0) "双向同步完成，新增 $added 条播放记录" else "双向同步完成，数据已是最新",
            )
        } catch (_: Exception) {
            StatsSyncResult(false, message = "连接失败，请确认手机与手表在同一 Wi-Fi 且对方已开启同步")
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
