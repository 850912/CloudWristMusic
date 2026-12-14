package com.cloudwrist.music.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

internal data class HandoffPeer(
    val deviceId: String,
    val deviceName: String,
    val isPhone: Boolean,
    val hostAddress: String,
    val tcpPort: Int,
    val lastSeenMs: Long,
)

internal data class HandoffPayload(
    val netEaseId: Long = 0L,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String = "",
    val positionMs: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("netEaseId", netEaseId)
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("durationMs", durationMs)
        .put("coverUrl", coverUrl)
        .put("positionMs", positionMs)

    companion object {
        fun fromJson(obj: JSONObject): HandoffPayload? {
            val title = obj.optString("title").trim()
            if (title.isBlank()) return null
            return HandoffPayload(
                netEaseId = obj.optLong("netEaseId", 0L).coerceAtLeast(0L),
                title = title,
                artist = obj.optString("artist").trim(),
                album = obj.optString("album").trim(),
                durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                coverUrl = obj.optString("coverUrl").trim(),
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
            )
        }
    }
}

/**
 * Lightweight LAN (same-Wi-Fi) playback handoff manager between Phone and Watch.
 * Uses UDP broadcast discovery (port 45821) + direct TCP JSON transfer so no cloud server
 * or cleartext HTTP policy exception is required.
 */
internal object PlaybackHandoffManager {
    private const val DISCOVERY_PORT = 45821
    private const val PEER_TTL_MS = 12_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false
    private var tcpPort = 0
    private var selfDeviceId = ""
    private var selfDeviceName = Build.MODEL.ifBlank { "云腕设备" }
    private var selfIsPhone = true
    private var discoveryJobs = mutableListOf<Job>()
    private var serverSocket: ServerSocket? = null
    private var onIncomingHandoff: ((HandoffPayload) -> Unit)? = null

    private val _peers = MutableStateFlow<List<HandoffPeer>>(emptyList())
    val peers: StateFlow<List<HandoffPeer>> = _peers.asStateFlow()

    fun start(
        context: Context,
        isPhone: Boolean,
        onReceive: (HandoffPayload) -> Unit,
    ) {
        onIncomingHandoff = onReceive
        if (started) return
        started = true
        appContextRef = context.applicationContext
        selfIsPhone = isPhone
        val prefs = context.applicationContext.getSharedPreferences("handoff_prefs", Context.MODE_PRIVATE)
        selfDeviceId = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
        selfDeviceName = "${Build.MODEL.ifBlank { "云腕设备" }} (${if (isPhone) "手机" else "手表"})"

        val srv = runCatching { ServerSocket(0) }.getOrNull()
        if (srv != null) {
            serverSocket = srv
            tcpPort = srv.localPort
            discoveryJobs += scope.launch { runTcpServer(srv) }
        }
        discoveryJobs += scope.launch { runUdpListener() }
        discoveryJobs += scope.launch { runUdpAnnouncer() }
    }

    fun stop() {
        started = false
        discoveryJobs.forEach { it.cancel() }
        discoveryJobs.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        _peers.value = emptyList()
    }

    suspend fun sendHandoff(peer: HandoffPeer, payload: HandoffPayload): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Socket(peer.hostAddress, peer.tcpPort).use { sock ->
                sock.soTimeout = 4_000
                val out = sock.getOutputStream()
                val line = payload.toJson().toString() + "\n"
                out.write(line.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            true
        }.getOrDefault(false)
    }

    private suspend fun runTcpServer(srv: ServerSocket) {
        while (scope.isActive && !srv.isClosed) {
            val client = runCatching { srv.accept() }.getOrNull() ?: break
            scope.launch {
                runCatching {
                    client.use { s ->
                        s.soTimeout = 4_000
                        val line = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8)).readLine()
                        if (!line.isNullOrBlank()) {
                            val payload = HandoffPayload.fromJson(JSONObject(line))
                            if (payload != null) {
                                onIncomingHandoff?.invoke(payload)
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun runUdpListener() {
        val sock = runCatching {
            DatagramSocket(DISCOVERY_PORT).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 3_000
            }
        }.getOrNull() ?: return
        sock.use { s ->
            val buf = ByteArray(1024)
            while (scope.isActive && started) {
                val packet = DatagramPacket(buf, buf.size)
                val ok = runCatching { s.receive(packet); true }.getOrDefault(false)
                val now = System.currentTimeMillis()
                if (ok) {
                    runCatching {
                        val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val obj = JSONObject(text)
                        val id = obj.optString("id")
                        val port = obj.optInt("port", 0)
                        val name = obj.optString("name")
                        val isPhone = obj.optBoolean("isPhone", false)
                        val addr = packet.address?.hostAddress.orEmpty()
                        if (id.isNotBlank() && id != selfDeviceId && port > 0 && addr.isNotBlank()) {
                            val peer = HandoffPeer(
                                deviceId = id,
                                deviceName = name.ifBlank { addr },
                                isPhone = isPhone,
                                hostAddress = addr,
                                tcpPort = port,
                                lastSeenMs = now,
                            )
                            val updated = (_peers.value.filterNot { it.deviceId == id || now - it.lastSeenMs > PEER_TTL_MS } + peer)
                                .sortedByDescending { it.lastSeenMs }
                            _peers.value = updated
                        }
                    }
                } else {
                    val pruned = _peers.value.filter { now - it.lastSeenMs <= PEER_TTL_MS }
                    if (pruned.size != _peers.value.size) _peers.value = pruned
                }
            }
        }
    }

    private var appContextRef: Context? = null

    private fun isWifiConnected(): Boolean {
        val ctx = appContextRef ?: return true
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private suspend fun runUdpAnnouncer() {
        val sock = runCatching {
            DatagramSocket().apply { broadcast = true }
        }.getOrNull() ?: return
        sock.use { s ->
            while (scope.isActive && started) {
                if (tcpPort > 0) {
                    val msg = JSONObject()
                        .put("id", selfDeviceId)
                        .put("name", selfDeviceName)
                        .put("isPhone", selfIsPhone)
                        .put("port", tcpPort)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                    val targets = broadcastAddresses()
                    for (addr in targets) {
                        runCatching {
                            s.send(DatagramPacket(msg, msg.size, addr, DISCOVERY_PORT))
                        }
                    }
                }
                delay(3_500)
            }
        }
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val result = mutableListOf<InetAddress>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) {
                    val addr = ia.address
                    if (addr is Inet4Address) {
                        ia.broadcast?.let(result::add)
                    }
                }
            }
        }
        if (result.isEmpty()) {
            runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        }
        return result.distinct()
    }
}
