package com.cloudwrist.music.remote

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.util.Base64
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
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
import java.net.InetSocketAddress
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

data class RemotePosterRequest(
    val requestId: String = UUID.randomUUID().toString(),
    val title: String,
    val artist: String,
    val album: String = "",
    val cloudSongId: Long = 0L,
    val coverUrl: String = "",
    val positionMs: Long = 0L,
    val selectedLineTexts: List<String> = emptyList(),
    val selectedLineTimesMs: List<Long> = emptyList(),
    val bgStyle: String = "BLUR_COVER",
    val festivalId: String = "spring_festival",
    val fontStyle: String = "MODERN_SANS",
    val aspectRatio: String = "AUTO",
    val exportMode: String = "STATIC_IMAGE",
    val includeTranslation: Boolean = true,
    val includeRomanization: Boolean = false,
    val includeQr: Boolean = true,
    val cardShadow: Boolean = true,
    val autoSave: Boolean = true,
    val customStampText: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("requestId", requestId)
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("cloudSongId", cloudSongId)
        .put("coverUrl", coverUrl)
        .put("positionMs", positionMs)
        .put("selectedLineTexts", org.json.JSONArray(selectedLineTexts.take(20)))
        .put("selectedLineTimesMs", org.json.JSONArray(selectedLineTimesMs.take(20)))
        .put("bgStyle", bgStyle)
        .put("festivalId", festivalId)
        .put("fontStyle", fontStyle)
        .put("aspectRatio", aspectRatio)
        .put("exportMode", exportMode)
        .put("includeTranslation", includeTranslation)
        .put("includeRomanization", includeRomanization)
        .put("includeQr", includeQr)
        .put("cardShadow", cardShadow)
        .put("autoSave", autoSave)
        .put("customStampText", customStampText)

    fun toDeepLinkUriString(): String {
        val raw = toJson().toString().toByteArray(Charsets.UTF_8)
        val encoded = Base64.encodeToString(raw, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return "cloudwrist://remote_poster?p=$encoded"
    }

    companion object {
        fun fromJson(obj: JSONObject?): RemotePosterRequest? {
            if (obj == null) return null
            val title = obj.optString("title").trim()
            if (title.isBlank()) return null
            val textsArr = obj.optJSONArray("selectedLineTexts")
            val texts = buildList {
                if (textsArr != null) {
                    for (i in 0 until textsArr.length().coerceAtMost(20)) {
                        val t = textsArr.optString(i).trim()
                        if (t.isNotBlank()) add(t)
                    }
                }
            }
            val timesArr = obj.optJSONArray("selectedLineTimesMs")
            val times = buildList {
                if (timesArr != null) {
                    for (i in 0 until timesArr.length().coerceAtMost(20)) {
                        add(timesArr.optLong(i, -1L))
                    }
                }
            }
            return RemotePosterRequest(
                requestId = obj.optString("requestId").trim().ifBlank { UUID.randomUUID().toString() },
                title = title,
                artist = obj.optString("artist").trim(),
                album = obj.optString("album").trim(),
                cloudSongId = obj.optLong("cloudSongId", 0L).coerceAtLeast(0L),
                coverUrl = obj.optString("coverUrl").trim(),
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                selectedLineTexts = texts,
                selectedLineTimesMs = times,
                bgStyle = obj.optString("bgStyle", "BLUR_COVER").ifBlank { "BLUR_COVER" },
                festivalId = obj.optString("festivalId", "spring_festival").ifBlank { "spring_festival" },
                fontStyle = obj.optString("fontStyle", "MODERN_SANS").ifBlank { "MODERN_SANS" },
                aspectRatio = obj.optString("aspectRatio", "AUTO").ifBlank { "AUTO" },
                exportMode = obj.optString("exportMode", "STATIC_IMAGE").ifBlank { "STATIC_IMAGE" },
                includeTranslation = obj.optBoolean("includeTranslation", true),
                includeRomanization = obj.optBoolean("includeRomanization", false),
                includeQr = obj.optBoolean("includeQr", true),
                cardShadow = obj.optBoolean("cardShadow", true),
                autoSave = obj.optBoolean("autoSave", true),
                customStampText = obj.optString("customStampText", "").trim().take(6),
            )
        }

        fun fromDeepLinkPayload(encoded: String?): RemotePosterRequest? {
            if (encoded.isNullOrBlank()) return null
            return runCatching {
                val bytes = Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
                fromJson(JSONObject(String(bytes, Charsets.UTF_8)))
            }.getOrNull()
        }

        fun fromDeepLinkUri(uri: Uri?): RemotePosterRequest? {
            if (uri == null) return null
            if (!uri.scheme.equals("cloudwrist", ignoreCase = true)) return null
            if (!uri.host.equals("remote_poster", ignoreCase = true)) return null
            return fromDeepLinkPayload(uri.getQueryParameter("p"))
        }
    }
}

internal data class RemotePosterDispatchResult(
    val lanSent: Boolean,
    val wearIntentSent: Boolean,
)

data class RemotePosterAck(
    val requestId: String,
    val success: Boolean,
    val modeLabel: String,
    val sourceLabel: String,
    val message: String,
    val title: String = "",
    val watchDialImageBase64: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("requestId", requestId)
        .put("success", success)
        .put("modeLabel", modeLabel)
        .put("sourceLabel", sourceLabel)
        .put("message", message)
        .put("title", title)
        .put("watchDialImageBase64", watchDialImageBase64)

    companion object {
        fun fromJson(obj: JSONObject?): RemotePosterAck? {
            if (obj == null) return null
            val id = obj.optString("requestId").trim()
            if (id.isBlank()) return null
            return RemotePosterAck(
                requestId = id,
                success = obj.optBoolean("success", false),
                modeLabel = obj.optString("modeLabel", "海报").trim(),
                sourceLabel = obj.optString("sourceLabel", "").trim(),
                message = obj.optString("message", "").trim(),
                title = obj.optString("title", "").trim(),
                watchDialImageBase64 = obj.optString("watchDialImageBase64", "").trim(),
            )
        }
    }
}

internal data class HandoffPayload(
    val netEaseId: Long = 0L,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String = "",
    val positionMs: Long = 0L,
    val batchOfflineTracks: List<HandoffPayload> = emptyList(),
    val queueTracks: List<HandoffPayload> = emptyList(),
    val remotePoster: RemotePosterRequest? = null,
    val remotePosterAck: RemotePosterAck? = null,
    val syncCredentialJson: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("netEaseId", netEaseId)
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("durationMs", durationMs)
        .put("coverUrl", coverUrl)
        .put("positionMs", positionMs)
        .apply {
            if (batchOfflineTracks.isNotEmpty()) {
                val arr = org.json.JSONArray()
                batchOfflineTracks.take(50).forEach { t ->
                    arr.put(
                        JSONObject()
                            .put("netEaseId", t.netEaseId)
                            .put("title", t.title)
                            .put("artist", t.artist)
                            .put("album", t.album)
                            .put("durationMs", t.durationMs)
                            .put("coverUrl", t.coverUrl),
                    )
                }
                put("batchOfflineTracks", arr)
            }
            if (queueTracks.isNotEmpty()) {
                val qArr = org.json.JSONArray()
                queueTracks.take(20).forEach { t ->
                    qArr.put(
                        JSONObject()
                            .put("netEaseId", t.netEaseId)
                            .put("title", t.title)
                            .put("artist", t.artist)
                            .put("album", t.album)
                            .put("durationMs", t.durationMs)
                            .put("coverUrl", t.coverUrl),
                    )
                }
                put("queueTracks", qArr)
            }
            if (remotePoster != null) {
                put("remotePoster", remotePoster.toJson())
            }
            if (remotePosterAck != null) {
                put("remotePosterAck", remotePosterAck.toJson())
            }
            if (syncCredentialJson.isNotBlank()) {
                put("syncCredentialJson", syncCredentialJson)
            }
        }

    companion object {
        fun fromJson(obj: JSONObject): HandoffPayload? {
            fun parseTrackList(arr: org.json.JSONArray?, cap: Int, requireId: Boolean): List<HandoffPayload> = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length().coerceAtMost(cap)) {
                        val item = arr.optJSONObject(i) ?: continue
                        val t = item.optString("title").trim()
                        val id = item.optLong("netEaseId", 0L).coerceAtLeast(0L)
                        if (t.isNotBlank() && (!requireId || id > 0L)) {
                            add(
                                HandoffPayload(
                                    netEaseId = id,
                                    title = t,
                                    artist = item.optString("artist").trim(),
                                    album = item.optString("album").trim(),
                                    durationMs = item.optLong("durationMs", 0L).coerceAtLeast(0L),
                                    coverUrl = item.optString("coverUrl").trim(),
                                ),
                            )
                        }
                    }
                }
            }
            val batch = parseTrackList(obj.optJSONArray("batchOfflineTracks"), 50, requireId = true)
            val queue = parseTrackList(obj.optJSONArray("queueTracks"), 20, requireId = false)
            val remotePoster = RemotePosterRequest.fromJson(obj.optJSONObject("remotePoster"))
            val remotePosterAck = RemotePosterAck.fromJson(obj.optJSONObject("remotePosterAck"))
            val syncCred = obj.optString("syncCredentialJson").trim()
            val title = obj.optString("title").trim()
            if (title.isBlank() && batch.isEmpty() && remotePoster == null && remotePosterAck == null && syncCred.isBlank()) return null
            return HandoffPayload(
                netEaseId = obj.optLong("netEaseId", 0L).coerceAtLeast(0L),
                title = title.ifBlank { remotePoster?.title ?: remotePosterAck?.title ?: if (syncCred.isNotBlank()) "账号凭证同步" else "批量离线推送" },
                artist = obj.optString("artist").trim().ifBlank { remotePoster?.artist.orEmpty() },
                album = obj.optString("album").trim().ifBlank { remotePoster?.album.orEmpty() },
                durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                coverUrl = obj.optString("coverUrl").trim().ifBlank { remotePoster?.coverUrl.orEmpty() },
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                batchOfflineTracks = batch,
                queueTracks = queue,
                remotePoster = remotePoster,
                remotePosterAck = remotePosterAck,
                syncCredentialJson = syncCred,
            )
        }
    }
}

/**
 * Battery-aware LAN (same-Wi-Fi) playback handoff & peer discovery manager between Phone and Watch.
 * - Gates UDP announcements strictly on active Wi-Fi.
 * - Uses relaxed 18s beacon interval on Watch (5s on Phone) to avoid waking the Watch radio.
 * - Exposes [burstDiscoverNow] for instant on-demand discovery when manual sync or transfer runs.
 */
internal object PlaybackHandoffManager {
    private const val DISCOVERY_PORT = 45821
    private const val PEER_TTL_MS = 45_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var started = false
    @Volatile private var tcpPort = 0
    @Volatile private var selfDeviceId = ""
    @Volatile private var selfDeviceName = Build.MODEL.ifBlank { "云腕设备" }
    @Volatile private var selfIsPhone = true
    @Volatile private var appContextRef: Context? = null
    private var discoveryJobs = mutableListOf<Job>()
    private var serverSocket: ServerSocket? = null
    private var onIncomingHandoff: ((HandoffPayload) -> Unit)? = null

    private val _peers = MutableStateFlow<List<HandoffPeer>>(emptyList())
    val peers: StateFlow<List<HandoffPeer>> = _peers.asStateFlow()

    @Volatile private var foregroundActive = true
    private var udpListenSocket: DatagramSocket? = null
    private val jobsLock = Any()

    fun setForegroundActive(active: Boolean) {
        foregroundActive = active
    }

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
        synchronized(jobsLock) {
            if (srv != null) {
                serverSocket = srv
                tcpPort = srv.localPort
                discoveryJobs += scope.launch { runTcpServer(srv) }
            }
            discoveryJobs += scope.launch { runUdpListener() }
            discoveryJobs += scope.launch { runUdpAnnouncer() }
        }
    }

    fun stop() {
        started = false
        synchronized(jobsLock) {
            discoveryJobs.forEach { it.cancel() }
            discoveryJobs.clear()
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { udpListenSocket?.close() }
        udpListenSocket = null
        _peers.value = emptyList()
    }

    /**
     * Sends a brief 3-packet UDP discovery burst (and briefly holds MulticastLock) so manual sync
     * discovers peers immediately without keeping the Watch Wi-Fi radio awake continuously.
     */
    fun burstDiscoverNow() {
        if (!started || tcpPort <= 0) return
        scope.launch {
            val lock = runCatching {
                val wm = appContextRef?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                wm?.createMulticastLock("cloudwrist_discover")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
            try {
                runCatching {
                    DatagramSocket().use { s ->
                        s.broadcast = true
                        repeat(3) { idx ->
                            sendAnnouncementPacket(s)
                            if (idx < 2) delay(600)
                        }
                    }
                }
                // Keep MulticastLock briefly so Samsung One UI / Wear OS delivers peer replies
                delay(2_400)
            } finally {
                runCatching { if (lock?.isHeld == true) lock.release() }
            }
        }
    }

    suspend fun sendHandoff(peer: HandoffPeer, payload: HandoffPayload): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(peer.hostAddress, peer.tcpPort), 4_000)
                sock.soTimeout = 4_000
                val out = sock.getOutputStream()
                val line = payload.toJson().toString() + "\n"
                out.write(line.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Dispatches a Watch-selected lyric poster request to the companion Phone:
     * 1) Instant LAN TCP handoff if Phone peer is reachable on the same Wi-Fi.
     * 2) Wear OS REMOTE_INTENT deep link (`cloudwrist://remote_poster?p=...`) so Phone auto-opens 云腕音乐
     *    even when closed or connected only over Bluetooth.
     */
    suspend fun sendRemotePosterToPhone(
        context: Context,
        request: RemotePosterRequest,
    ): RemotePosterDispatchResult = withContext(Dispatchers.IO) {
        var phonePeer = _peers.value.firstOrNull { it.isPhone }
        if (phonePeer == null && hasWifiOrLanInterface()) {
            burstDiscoverNow()
            delay(900)
            phonePeer = _peers.value.firstOrNull { it.isPhone }
        }
        val lanSent = if (phonePeer != null) {
            val payload = HandoffPayload(
                netEaseId = request.cloudSongId,
                title = request.title,
                artist = request.artist,
                album = request.album,
                coverUrl = request.coverUrl,
                positionMs = request.positionMs,
                remotePoster = request,
            )
            sendHandoff(phonePeer, payload)
        } else {
            false
        }

        // Always also send Wear OS RemoteIntent deep link when LAN wasn't reached (or to wake a backgrounded Phone app)
        val wearIntentSent = runCatching {
            val deepLinkUri = Uri.parse(request.toDeepLinkUriString())
            val phoneViewIntent = Intent(Intent.ACTION_VIEW, deepLinkUri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val remoteBroadcast = Intent("com.google.android.wearable.intent.action.REMOTE_INTENT").apply {
                putExtra("com.google.android.wearable.intent.extra.INTENT", phoneViewIntent)
            }
            context.applicationContext.sendBroadcast(remoteBroadcast)
            true
        }.getOrDefault(false)

        RemotePosterDispatchResult(lanSent = lanSent, wearIntentSent = wearIntentSent)
    }

    suspend fun sendRemotePosterAckToWatch(ack: RemotePosterAck): Boolean = withContext(Dispatchers.IO) {
        val watchPeer = _peers.value.firstOrNull { !it.isPhone } ?: return@withContext false
        val payload = HandoffPayload(
            title = ack.title.ifBlank { "海报制作回执" },
            artist = "云腕音乐",
            remotePosterAck = ack,
        )
        sendHandoff(watchPeer, payload)
    }

    suspend fun sendPlatformCredentialToWatch(credentialJson: String): Boolean = withContext(Dispatchers.IO) {
        if (credentialJson.isBlank()) return@withContext false
        val watchPeer = _peers.value.firstOrNull { !it.isPhone } ?: return@withContext false
        val payload = HandoffPayload(
            title = "账号凭证同步",
            artist = "云腕音乐",
            syncCredentialJson = credentialJson,
        )
        sendHandoff(watchPeer, payload)
    }

    private fun readBoundedLine(input: java.io.InputStream, maxBytes: Int = 512 * 1024): String? {
        val buf = java.io.ByteArrayOutputStream(256)
        while (buf.size() < maxBytes) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return if (buf.size() == 0) null else buf.toString(Charsets.UTF_8.name())
    }

    private suspend fun runTcpServer(srv: ServerSocket) {
        while (scope.isActive && started && !srv.isClosed) {
            val client = runCatching { srv.accept() }.getOrNull()
            if (client == null) {
                if (!started || srv.isClosed) break
                delay(200)
                continue
            }
            scope.launch {
                runCatching {
                    client.use { s ->
                        s.soTimeout = 4_000
                        val line = readBoundedLine(s.getInputStream())
                        if (!line.isNullOrBlank()) {
                            val payload = HandoffPayload.fromJson(JSONObject(line))
                            if (payload != null) {
                                if (payload.remotePoster != null && selfIsPhone && !foregroundActive) {
                                    appContextRef?.let { ctx ->
                                        runCatching {
                                            val launch = Intent(ctx, com.cloudwrist.music.MainActivity::class.java).apply {
                                                addFlags(
                                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                                                )
                                                putExtra(
                                                    com.cloudwrist.music.MainActivity.EXTRA_REMOTE_POSTER_JSON,
                                                    payload.remotePoster.toJson().toString(),
                                                )
                                            }
                                            ctx.startActivity(launch)
                                        }
                                    }
                                }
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
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(DISCOVERY_PORT))
                soTimeout = 4_000
            }
        }.getOrNull() ?: return
        udpListenSocket = sock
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
                            if (!obj.optBoolean("reply", false) && packet.address != null) {
                                sendUnicastReply(packet.address)
                            }
                        }
                    }
                } else {
                    val pruned = _peers.value.filter { now - it.lastSeenMs <= PEER_TTL_MS }
                    if (pruned.size != _peers.value.size) _peers.value = pruned
                }
            }
        }
        if (udpListenSocket === sock) udpListenSocket = null
    }

    internal fun hasWifiOrLanInterface(): Boolean {
        val ctx = appContextRef
        if (ctx != null) {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNet = cm?.activeNetwork
            val hasWifiNet = activeNet != null &&
                cm.getNetworkCapabilities(activeNet)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            if (hasWifiNet) return true
        }
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().any { iface ->
                val n = iface.name.orEmpty().lowercase()
                val isCellular = n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("pdp") || n.startsWith("wwan")
                iface.isUp && !iface.isLoopback && !isCellular && iface.inetAddresses.toList().any { addr ->
                    if (addr !is Inet4Address) return@any false
                    val b = addr.address
                    val b0 = b[0].toInt() and 0xFF
                    val b1 = b[1].toInt() and 0xFF
                    (b0 == 192 && b1 == 168) || b0 == 10 || (b0 == 172 && b1 in 16..31)
                }
            }
        }.getOrDefault(false)
    }

    private fun sendUnicastReply(target: InetAddress) {
        if (tcpPort <= 0) return
        runCatching {
            val msg = JSONObject()
                .put("id", selfDeviceId)
                .put("name", selfDeviceName)
                .put("isPhone", selfIsPhone)
                .put("port", tcpPort)
                .put("reply", true)
                .toString()
                .toByteArray(Charsets.UTF_8)
            DatagramSocket().use { s ->
                s.send(DatagramPacket(msg, msg.size, target, DISCOVERY_PORT))
            }
        }
    }

    private fun sendAnnouncementPacket(socket: DatagramSocket) {
        if (tcpPort <= 0) return
        val msg = JSONObject()
            .put("id", selfDeviceId)
            .put("name", selfDeviceName)
            .put("isPhone", selfIsPhone)
            .put("port", tcpPort)
            .toString()
            .toByteArray(Charsets.UTF_8)
        for (addr in broadcastAddresses()) {
            runCatching {
                socket.send(DatagramPacket(msg, msg.size, addr, DISCOVERY_PORT))
            }
        }
    }

    private suspend fun runUdpAnnouncer() {
        val sock = runCatching {
            DatagramSocket().apply { broadcast = true }
        }.getOrNull() ?: return
        sock.use { s ->
            while (scope.isActive && started) {
                if (foregroundActive && tcpPort > 0 && hasWifiOrLanInterface()) {
                    sendAnnouncementPacket(s)
                }
                delay(if (!foregroundActive) 30_000L else if (selfIsPhone) 6_000L else 18_000L)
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
        runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        return result.distinct()
    }
}
