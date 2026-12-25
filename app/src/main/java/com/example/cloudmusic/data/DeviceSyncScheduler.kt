package com.cloudwrist.music.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.core.content.ContextCompat
import com.cloudwrist.music.remote.HandoffPeer
import com.cloudwrist.music.remote.PlaybackHandoffManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class DeviceSyncState(
    val syncing: Boolean = false,
    val autoSyncEnabled: Boolean = true,
    val syncStats: Boolean = true,
    val syncFavorites: Boolean = true,
    val syncDownloads: Boolean = false,
    val syncSongInfo: Boolean = true,
    val syncSettings: Boolean = false,
    val syncAudioAndOffsets: Boolean = true,
    val uiPrefsRevision: Int = 0,
    val audioPrefsRevision: Int = 0,
    val wifiConnected: Boolean = false,
    val bluetoothConnected: Boolean = false,
    val hostRunning: Boolean = false,
    val localIp: String? = null,
    val discoveredPeerName: String? = null,
    val discoveredPeerIp: String? = null,
    val savedPeerIp: String = "",
    val lastSyncTimeMs: Long = 0L,
    val retryCount: Int = 0,
    val statusText: String = "等待同 Wi-Fi 就绪",
) {
    fun formattedLastSync(): String {
        if (lastSyncTimeMs <= 0L) return "尚未同步"
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(lastSyncTimeMs))
    }
}

internal object DeviceSyncPolicy {
    const val AUTO_INTERVAL_MS = 60L * 60L * 1000L  // 1 hour
    const val RETRY_DELAY_MS = 10L * 60L * 1000L    // 10 minutes
    const val MAX_RETRIES = 3

    fun nextDelayMs(succeeded: Boolean, failedRetryCount: Int): Long = when {
        succeeded -> AUTO_INTERVAL_MS
        failedRetryCount in 1..MAX_RETRIES -> RETRY_DELAY_MS
        else -> AUTO_INTERVAL_MS
    }

    fun shouldRunAutoSync(
        autoEnabled: Boolean,
        wifiConnected: Boolean,
        bluetoothConnected: Boolean,
    ): Boolean = autoEnabled && wifiConnected && bluetoothConnected
}

/**
 * Unified singleton coordinator for Phone <-> Watch LAN sync & Wi-Fi audio transfer.
 * Owns the single port 18923 ServerSocket so UI pages never conflict with BindException.
 */
internal object DeviceSyncScheduler {
    private const val PREFS_NAME = "device_sync_prefs"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(DeviceSyncState())
    val state: StateFlow<DeviceSyncState> = _state.asStateFlow()

    @Volatile private var started = false
    @Volatile private var isPhoneDevice = true
    private var appContext: Context? = null
    private var statsRepo: ListeningStatsRepository? = null
    private var favRepo: UnifiedFavoritesRepository? = null
    private var downloadRepo: NetEaseDownloadRepository? = null
    private var onTrackReceivedCallback: ((String) -> Unit)? = null
    private var hostSocket: ServerSocket? = null
    private var hostJob: Job? = null
    private var loopJob: Job? = null
    private var peerObserverJob: Job? = null
    private var startupSyncTriggered = false
    private var lyricsRepo: LyricsRepository? = null
    private var songInfoRepo: SongInfoRepository? = null
    private var localSongsProvider: () -> List<Song> = { emptyList() }
    @Volatile private var activeWifiNetwork: Network? = null
    private var wifiNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var passiveWifiCallback: ConnectivityManager.NetworkCallback? = null
    private val trackedWifiNetworks = ConcurrentHashMap.newKeySet<Network>()

    fun activeWifiSocketFactory(): javax.net.SocketFactory? {
        activeWifiNetwork?.let { return it.socketFactory }
        trackedWifiNetworks.firstOrNull()?.let { return it.socketFactory }
        val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val active = cm.activeNetwork
        if (active != null && cm.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
            return active.socketFactory
        }
        return null
    }

    private fun ensurePassiveWifiObserver(ctx: Context) {
        if (passiveWifiCallback != null) return
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trackedWifiNetworks.add(network)
                refreshConnectivity()
            }

            override fun onLost(network: Network) {
                trackedWifiNetworks.remove(network)
                refreshConnectivity()
            }
        }
        passiveWifiCallback = cb
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    /**
     * Explicitly requests TRANSPORT_WIFI on Wear OS so the watch wakes its Wi-Fi radio
     * when the Sync page is open or manual sync runs, instead of sleeping on Bluetooth proxy.
     */
    fun requestWifiForSyncSession() {
        val ctx = appContext ?: return
        if (wifiNetworkCallback != null) return
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                activeWifiNetwork = network
                refreshConnectivity()
                ensureHostRunning()
                PlaybackHandoffManager.burstDiscoverNow()
            }

            override fun onLost(network: Network) {
                if (activeWifiNetwork == network) activeWifiNetwork = null
                refreshConnectivity()
            }
        }
        val registered = runCatching {
            cm.requestNetwork(req, cb)
            true
        }.getOrDefault(false)
        if (registered) {
            wifiNetworkCallback = cb
        }
    }

    fun releaseWifiForSyncSession() {
        val ctx = appContext ?: return
        val cb = wifiNetworkCallback ?: return
        wifiNetworkCallback = null
        activeWifiNetwork = null
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    fun start(
        context: Context,
        isPhone: Boolean,
        statsRepository: ListeningStatsRepository,
        favoritesRepository: UnifiedFavoritesRepository,
        downloadRepository: NetEaseDownloadRepository? = null,
        onTrackReceived: ((String) -> Unit)? = null,
    ) {
        val ctx = context.applicationContext
        appContext = ctx
        isPhoneDevice = isPhone
        statsRepo = statsRepository
        favRepo = favoritesRepository
        if (downloadRepository != null) downloadRepo = downloadRepository
        if (onTrackReceived != null) onTrackReceivedCallback = onTrackReceived

        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedAuto = prefs.getBoolean("auto_sync_enabled", true)
        val savedSyncStats = prefs.getBoolean("sync_stats", true)
        val savedSyncFavs = prefs.getBoolean("sync_favorites", true)
        val savedSyncDl = prefs.getBoolean("sync_downloads", false)
        val savedSyncSongInfo = prefs.getBoolean("sync_song_info", true)
        val savedSyncSettings = prefs.getBoolean("sync_settings", false)
        val savedSyncAudioOffsets = prefs.getBoolean("sync_audio_offsets", true)
        val savedIp = prefs.getString("last_peer_ip", "").orEmpty()
        val lastSync = prefs.getLong("last_sync_ms", 0L)
        if (lyricsRepo == null) lyricsRepo = LyricsRepository(ctx)
        ensurePassiveWifiObserver(ctx)

        refreshConnectivity()
        _state.update {
            it.copy(
                autoSyncEnabled = savedAuto,
                syncStats = savedSyncStats,
                syncFavorites = savedSyncFavs,
                syncDownloads = savedSyncDl,
                syncSongInfo = savedSyncSongInfo,
                syncSettings = savedSyncSettings,
                syncAudioAndOffsets = savedSyncAudioOffsets,
                savedPeerIp = savedIp,
                lastSyncTimeMs = lastSync,
                localIp = ListeningStatsSync.localLanIp(),
            )
        }

        ensureHostRunning()

        if (!started) {
            started = true
            peerObserverJob = scope.launch {
                PlaybackHandoffManager.peers.collect { peers ->
                    val target = pickOppositePeer(peers, isPhoneDevice)
                    _state.update {
                        it.copy(
                            discoveredPeerName = target?.deviceName,
                            discoveredPeerIp = target?.hostAddress,
                            localIp = ListeningStatsSync.localLanIp(),
                        )
                    }
                }
            }
            startAutoLoop()
        }

        if (isPhone && !startupSyncTriggered) {
            startupSyncTriggered = true
            scope.launch {
                PlaybackHandoffManager.burstDiscoverNow()
                var waited = 0
                while (waited < 3_000 && _state.value.discoveredPeerIp.isNullOrBlank()) {
                    delay(350)
                    waited += 350
                }
                refreshConnectivity()
                if (_state.value.wifiConnected && (!_state.value.discoveredPeerIp.isNullOrBlank() || _state.value.savedPeerIp.isNotBlank())) {
                    performSyncInternal(isManual = false, manualIp = null, triggerLabel = "打开手机端自动同步")
                }
            }
        }
    }

    fun toggleHost() {
        if (hostSocket != null && hostSocket?.isClosed == false) {
            stopHost()
        } else {
            ensureHostRunning()
        }
    }

    fun stopHost() {
        runCatching { hostSocket?.close() }
        hostJob?.cancel()
        hostSocket = null
        hostJob = null
        _state.update {
            it.copy(
                hostRunning = false,
                statusText = "已暂停局域网接收主机",
            )
        }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("auto_sync_enabled", enabled)?.apply()
        _state.update {
            it.copy(
                autoSyncEnabled = enabled,
                statusText = if (enabled) "已开启自动同步（需 Wi-Fi + 蓝牙，每小时一次）" else "已关闭自动同步，可随时手动同步",
            )
        }
    }

    fun setSyncStats(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("sync_stats", enabled)?.apply()
        _state.update { it.copy(syncStats = enabled) }
    }

    fun setSyncFavorites(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("sync_favorites", enabled)?.apply()
        _state.update { it.copy(syncFavorites = enabled) }
    }

    fun setSyncDownloads(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("sync_downloads", enabled)?.apply()
        _state.update { it.copy(syncDownloads = enabled) }
    }

    fun setSyncSongInfo(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("sync_song_info", enabled)?.apply()
        _state.update { it.copy(syncSongInfo = enabled) }
    }

    fun setSyncSettings(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("sync_settings", enabled)?.apply()
        _state.update { it.copy(syncSettings = enabled) }
    }

    fun setSyncAudioAndOffsets(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("sync_audio_offsets", enabled)?.apply()
        _state.update { it.copy(syncAudioAndOffsets = enabled) }
    }

    private fun exportAudioAndOffsetsJson(): String? {
        val ctx = appContext ?: return null
        val audioPrefs = ctx.getSharedPreferences("audio_effects", Context.MODE_PRIVATE)
        val offsetPrefs = ctx.getSharedPreferences("song_lyric_offsets", Context.MODE_PRIVATE)
        val audioObj = JSONObject()
        audioPrefs.all.forEach { (k, v) -> if (v != null) audioObj.put(k, v) }
        val offsetObj = JSONObject()
        offsetPrefs.all.forEach { (k, v) ->
            if (v is Number) offsetObj.put(k, v.toInt().coerceIn(-10_000, 10_000))
        }
        return JSONObject()
            .put("audio", audioObj)
            .put("offsets", offsetObj)
            .toString()
    }

    private fun applyAudioAndOffsetsJson(jsonStr: String) {
        val ctx = appContext ?: return
        runCatching {
            val root = JSONObject(jsonStr)
            var changed = false
            root.optJSONObject("audio")?.let { audioObj ->
                val ed = ctx.getSharedPreferences("audio_effects", Context.MODE_PRIVATE).edit()
                val keys = audioObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = audioObj.opt(k)
                    val isFloatKey = k == "playback_speed" ||
                        k.startsWith("custom_band_") ||
                        k.startsWith("custom10_band_")
                    val isIntKey = k == "crossfade_seconds"
                    when {
                        isFloatKey && v is Number -> { ed.putFloat(k, v.toFloat()); changed = true }
                        isIntKey && v is Number -> { ed.putInt(k, v.toInt()); changed = true }
                        v is Boolean -> { ed.putBoolean(k, v); changed = true }
                        v is Int -> { ed.putInt(k, v); changed = true }
                        v is Long -> { ed.putLong(k, v); changed = true }
                        v is Double -> { ed.putFloat(k, v.toFloat()); changed = true }
                        v is String -> { ed.putString(k, v); changed = true }
                    }
                }
                ed.apply()
            }
            root.optJSONObject("offsets")?.let { offsetObj ->
                val ed = ctx.getSharedPreferences("song_lyric_offsets", Context.MODE_PRIVATE).edit()
                val keys = offsetObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = offsetObj.optInt(k, Int.MIN_VALUE)
                    if (v != Int.MIN_VALUE) {
                        ed.putInt(k, v.coerceIn(-10_000, 10_000))
                        changed = true
                    }
                }
                ed.apply()
            }
            if (changed) {
                _state.update { it.copy(audioPrefsRevision = it.audioPrefsRevision + 1) }
            }
        }
    }

    private fun exportSyncableUiPrefs(): String? {
        val ctx = appContext ?: return null
        val p = ctx.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        val obj = JSONObject()
        val stringKeys = listOf("animation_mode", "power_saving_mode", "download_quality")
        val intKeys = listOf("lyric_spacing", "lyric_letter_spacing", "background_strength")
        val boolKeys = listOf(
            "show_translation",
            "show_romanization",
            "word_highlight",
            "prefer_word_synced_lyrics",
            "lyric_edge_fade",
            "fluid_drift_v2",
            "keep_lyrics_screen_on",
            "use_system_font",
        )
        for (k in stringKeys) p.getString(k, null)?.let { obj.put(k, it) }
        for (k in intKeys) if (p.contains(k)) obj.put(k, p.getInt(k, 0))
        for (k in boolKeys) if (p.contains(k)) obj.put(k, p.getBoolean(k, true))
        return obj.toString()
    }

    private fun applySyncedUiPrefs(jsonStr: String) {
        val ctx = appContext ?: return
        runCatching {
            val obj = JSONObject(jsonStr)
            val editor = ctx.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
            val stringKeys = setOf("animation_mode", "power_saving_mode", "download_quality")
            val intKeys = setOf("lyric_spacing", "lyric_letter_spacing", "background_strength")
            val boolKeys = setOf(
                "show_translation",
                "show_romanization",
                "word_highlight",
                "prefer_word_synced_lyrics",
                "lyric_edge_fade",
                "fluid_drift_v2",
                "keep_lyrics_screen_on",
                "use_system_font",
            )
            var changed = false
            for (k in stringKeys) {
                if (obj.has(k) && !obj.isNull(k)) {
                    editor.putString(k, obj.getString(k))
                    changed = true
                }
            }
            for (k in intKeys) {
                if (obj.has(k) && !obj.isNull(k)) {
                    editor.putInt(k, obj.getInt(k))
                    changed = true
                }
            }
            for (k in boolKeys) {
                if (obj.has(k) && !obj.isNull(k)) {
                    editor.putBoolean(k, obj.getBoolean(k))
                    changed = true
                }
            }
            if (changed) {
                editor.apply()
                _state.update { it.copy(uiPrefsRevision = it.uiPrefsRevision + 1) }
            }
        }
    }

    fun manualSync(manualIp: String? = null) {
        scope.launch {
            ensureHostRunning()
            if (manualIp.isNullOrBlank() && _state.value.discoveredPeerIp.isNullOrBlank()) {
                _state.update { it.copy(statusText = "正在搜索同 Wi-Fi 对端设备…") }
                PlaybackHandoffManager.burstDiscoverNow()
                var waited = 0
                while (waited < 2_400 && _state.value.discoveredPeerIp.isNullOrBlank()) {
                    delay(300)
                    waited += 300
                }
            }
            performSyncInternal(isManual = true, manualIp = manualIp, triggerLabel = "手动同步")
        }
    }

    fun attachMetadataSync(
        songInfoRepository: SongInfoRepository,
        songsProvider: () -> List<Song>,
    ) {
        songInfoRepo = songInfoRepository
        localSongsProvider = songsProvider
    }

    /**
     * Pushes Phone-scraped SongInfo + HD cover + cached word-synced lyrics to Watch over LAN.
     */
    suspend fun syncMetadataToWatch(
        songs: List<Song>,
        songInfoRepository: SongInfoRepository,
        lyricsRepository: LyricsRepository? = null,
        manualIp: String? = null,
        onProgress: ((sent: Int, total: Int) -> Unit)? = null,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        var targetIp = manualIp?.trim().takeIf { !it.isNullOrBlank() }
            ?: _state.value.discoveredPeerIp
            ?: _state.value.savedPeerIp.takeIf { it.isNotBlank() }
        if (targetIp.isNullOrBlank()) {
            PlaybackHandoffManager.burstDiscoverNow()
            delay(1_500)
            targetIp = _state.value.discoveredPeerIp ?: _state.value.savedPeerIp.takeIf { it.isNotBlank() }
        }
        val finalIp = targetIp ?: return@withContext false to "未发现手表，请确认同一 Wi-Fi 且手表已打开云腕音乐"
        val packets = ArrayList<JSONObject>()
        for (song in songs) {
            songInfoRepository.exportMetadataPacket(song, lyricsRepository, includeCover = true)?.let { packets.add(it) }
        }
        if (packets.isEmpty()) return@withContext false to "暂无已获取的歌曲信息或歌词可同步"
        var totalImported = 0
        var sent = 0
        val sf = activeWifiSocketFactory()
        // Send in compact batches of 5 tracks so Wear OS memory stays low and progress updates smoothly
        for (chunk in packets.chunked(5)) {
            val (ok, imported) = ListeningStatsSync.sendMetadataBatchToHost(finalIp, chunk, sf)
            if (!ok) {
                return@withContext (sent > 0) to if (sent > 0) "已同步 $sent 首后连接中断" else "同步失败，请检查局域网连接"
            }
            sent += chunk.size
            totalImported += imported
            onProgress?.invoke(sent, packets.size)
        }
        _state.update { it.copy(statusText = "已向手表同步 $sent 首歌曲信息与歌词") }
        true to "已同步 $sent 首歌曲信息与歌词到手表"
    }

    suspend fun sendTrackToWatch(
        track: DownloadedNetEaseTrack,
        manualIp: String? = null,
    ): Pair<Boolean, String> {
        val targetIp = manualIp?.trim().takeIf { !it.isNullOrBlank() }
            ?: _state.value.discoveredPeerIp
            ?: _state.value.savedPeerIp.takeIf { it.isNotBlank() }
        if (targetIp.isNullOrBlank()) {
            PlaybackHandoffManager.burstDiscoverNow()
            delay(1_800)
        }
        val finalIp = manualIp?.trim().takeIf { !it.isNullOrBlank() }
            ?: _state.value.discoveredPeerIp
            ?: _state.value.savedPeerIp.takeIf { it.isNotBlank() }
            ?: return false to "未发现手表，请确认手表与手机连同一 Wi-Fi 且已打开云腕音乐"
        val (ok, msg) = ListeningStatsSync.sendTrackToHost(finalIp, track, socketFactory = activeWifiSocketFactory())
        if (ok) {
            val coverBytes = track.coverPath.takeIf { it.isNotBlank() }
                ?.let { File(it) }
                ?.takeIf { it.isFile && it.length() in 1L..(3 * 1024 * 1024L) }
                ?.let { runCatching { it.readBytes() }.getOrNull() }
            val lyricJson = lyricsRepo?.exportRawCachedLyricJson(
                title = track.title,
                artist = track.artist,
                album = track.album,
                duration = track.durationMs,
                id = track.id.takeIf { it > 0L },
            )
            if (coverBytes != null || !lyricJson.isNullOrBlank()) {
                ListeningStatsSync.sendTrackAssetsToHost(finalIp, track, coverBytes, lyricJson, activeWifiSocketFactory())
            }
        }
        return ok to msg
    }

    fun ensureHostRunning() {
        if (hostSocket != null && hostSocket?.isClosed == false) {
            _state.update { it.copy(hostRunning = true, localIp = ListeningStatsSync.localLanIp()) }
            return
        }
        val sRepo = statsRepo ?: return
        val fRepo = favRepo
        val (sock, job) = ListeningStatsSync.startHost(
            scope = scope,
            repository = sRepo,
            favoritesRepository = fRepo,
            downloadRepository = downloadRepo,
            onSynced = { added ->
                val now = System.currentTimeMillis()
                appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    ?.edit()?.putLong("last_sync_ms", now)?.apply()
                _state.update {
                    it.copy(
                        lastSyncTimeMs = now,
                        statusText = if (added > 0) "收到对端同步，合并 $added 条数据" else "收到对端同步，数据已是最新",
                    )
                }
            },
            onTrackReceived = { title ->
                _state.update { it.copy(statusText = "已无线接收曲目：$title") }
                onTrackReceivedCallback?.invoke(title)
            },
            includeStatsProvider = { _state.value.syncStats },
            includeFavoritesProvider = { _state.value.syncFavorites },
            uiPrefsProvider = { if (_state.value.syncSettings) exportSyncableUiPrefs() else null },
            onUiPrefsReceived = { json -> if (_state.value.syncSettings) applySyncedUiPrefs(json) },
            audioAndOffsetsProvider = { if (_state.value.syncAudioAndOffsets) exportAudioAndOffsetsJson() else null },
            onAudioAndOffsetsReceived = { json -> if (_state.value.syncAudioAndOffsets) applyAudioAndOffsetsJson(json) },
            onLyricAssetReceived = { id, title, artist, album, durationMs, lyricJson ->
                lyricsRepo?.importRawCachedLyricJson(
                    title = title,
                    artist = artist,
                    album = album,
                    duration = durationMs,
                    id = id.takeIf { it > 0L },
                    rawJson = lyricJson,
                )
            },
            onMetadataBatchReceived = { items ->
                val sInfo = songInfoRepo ?: return@startHost 0
                val lSongs = localSongsProvider()
                val lRepo = lyricsRepo
                kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                    var count = 0
                    for (i in 0 until items.length()) {
                        val obj = items.optJSONObject(i) ?: continue
                        if (sInfo.importMetadataPacket(obj, lSongs, lRepo)) count++
                    }
                    if (count > 0) {
                        _state.update { it.copy(statusText = "已从手机同步 $count 首歌曲信息与歌词") }
                    }
                    count
                }
            },
        )
        hostSocket = sock
        hostJob = job
        val ip = ListeningStatsSync.localLanIp()
        _state.update {
            it.copy(
                hostRunning = sock != null,
                localIp = ip,
                statusText = if (sock != null) {
                    if (ip != null) "局域网同步已就绪（$ip:${ListeningStatsSync.DEFAULT_PORT}）" else "主机已就绪，请连接 Wi-Fi"
                } else {
                    "局域网同步端口被占用，请重启 App 后重试"
                },
            )
        }
    }

    private fun startAutoLoop() {
        loopJob?.cancel()
        loopJob = scope.launch {
            var consecutiveFailures = 0
            while (isActive) {
                val waitMs = if (consecutiveFailures == 0) {
                    DeviceSyncPolicy.AUTO_INTERVAL_MS
                } else {
                    DeviceSyncPolicy.nextDelayMs(succeeded = false, failedRetryCount = consecutiveFailures)
                }
                delay(waitMs)
                refreshConnectivity()
                val cur = _state.value
                if (!DeviceSyncPolicy.shouldRunAutoSync(cur.autoSyncEnabled, cur.wifiConnected, cur.bluetoothConnected)) {
                    consecutiveFailures = 0
                    _state.update { it.copy(retryCount = 0) }
                    continue
                }
                val ok = performSyncInternal(
                    isManual = false,
                    manualIp = null,
                    triggerLabel = if (consecutiveFailures > 0) "自动重试 ($consecutiveFailures/${DeviceSyncPolicy.MAX_RETRIES})" else "定时自动同步",
                )
                if (ok) {
                    consecutiveFailures = 0
                    _state.update { it.copy(retryCount = 0) }
                } else {
                    consecutiveFailures++
                    if (consecutiveFailures > DeviceSyncPolicy.MAX_RETRIES) {
                        consecutiveFailures = 0
                        _state.update {
                            it.copy(
                                retryCount = 0,
                                statusText = "自动同步重试 3 次未成功，1 小时后再试",
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                retryCount = consecutiveFailures,
                                statusText = "自动同步失败，10 分钟后第 $consecutiveFailures/${DeviceSyncPolicy.MAX_RETRIES} 次重试",
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun performSyncInternal(
        isManual: Boolean,
        manualIp: String?,
        triggerLabel: String,
    ): Boolean {
        val sRepo = statsRepo ?: return false
        val fRepo = favRepo
        if (_state.value.syncing) return false

        refreshConnectivity()
        val cur = _state.value
        val targetIp = manualIp?.trim().takeIf { !it.isNullOrBlank() }
            ?: cur.discoveredPeerIp
            ?: cur.savedPeerIp.takeIf { it.isNotBlank() }

        if (targetIp.isNullOrBlank()) {
            _state.update {
                it.copy(
                    statusText = if (isManual) "未发现同 Wi-Fi 对端设备，请确认对方已打开 App 或手动输入 IP" else "未发现对端设备，等待同 Wi-Fi 发现",
                )
            }
            return false
        }

        if (!cur.syncStats && !cur.syncFavorites && !cur.syncDownloads && !cur.syncSongInfo && !cur.syncSettings && !cur.syncAudioAndOffsets) {
            _state.update { it.copy(statusText = "请至少开启一项同步内容") }
            return false
        }

        _state.update { it.copy(syncing = true, statusText = "$triggerLabel（$targetIp）…") }
        val needJsonSync = cur.syncStats || cur.syncFavorites || cur.syncSettings || cur.syncAudioAndOffsets
        val res = if (needJsonSync) {
            ListeningStatsSync.syncWithHost(
                hostInput = targetIp,
                repository = sRepo,
                favoritesRepository = fRepo,
                socketFactory = activeWifiSocketFactory(),
                includeStats = cur.syncStats,
                includeFavorites = cur.syncFavorites,
                uiPrefsJson = if (cur.syncSettings) exportSyncableUiPrefs() else null,
                onUiPrefsReceived = { json -> if (_state.value.syncSettings) applySyncedUiPrefs(json) },
                audioAndOffsetsJson = if (cur.syncAudioAndOffsets) exportAudioAndOffsetsJson() else null,
                onAudioAndOffsetsReceived = { json -> if (_state.value.syncAudioAndOffsets) applyAudioAndOffsetsJson(json) },
            )
        } else {
            StatsSyncResult(success = true, message = "跳过元数据同步")
        }

        var transferredTracks = 0
        var skippedExisting = 0
        var trackErrors = 0
        if (res.success && cur.syncDownloads) {
            val allLocal = downloadRepo?.tracks?.value.orEmpty()
            if (allLocal.isNotEmpty()) {
                val peerIds = ListeningStatsSync.fetchPeerDownloadedIds(targetIp, activeWifiSocketFactory()).orEmpty()
                val missing = allLocal.filterNot { it.id in peerIds }
                skippedExisting = allLocal.size - missing.size
                val toSend = missing
                for ((idx, tr) in toSend.withIndex()) {
                    _state.update {
                        it.copy(statusText = "增量同步歌曲 (${idx + 1}/${toSend.size})：${tr.title}")
                    }
                    var ok = false
                    for (attempt in 1..2) {
                        val (sentOk, _) = ListeningStatsSync.sendTrackToHost(
                            hostInput = targetIp,
                            track = tr,
                            socketFactory = activeWifiSocketFactory(),
                            onProgress = { sentBytes, totalBytes, bps ->
                                val pct = if (totalBytes > 0L) ((sentBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                                val speedStr = if (bps >= 1024L * 1024L) {
                                    "%.1f MB/s".format(bps / (1024.0 * 1024.0))
                                } else {
                                    "${(bps / 1024L).coerceAtLeast(1L)} KB/s"
                                }
                                _state.update {
                                    it.copy(statusText = "同步 (${idx + 1}/${toSend.size}) ${tr.title} · $speedStr · $pct%")
                                }
                            },
                        )
                        if (sentOk) {
                            ok = true
                            break
                        }
                        if (attempt == 1) delay(600L)
                    }
                    if (ok) {
                        transferredTracks++
                        val coverBytes = tr.coverPath.takeIf { it.isNotBlank() }
                            ?.let { File(it) }
                            ?.takeIf { it.isFile && it.length() in 1L..(3 * 1024 * 1024L) }
                            ?.let { runCatching { it.readBytes() }.getOrNull() }
                        val lyricJson = lyricsRepo?.exportRawCachedLyricJson(
                            title = tr.title,
                            artist = tr.artist,
                            album = tr.album,
                            duration = tr.durationMs,
                            id = tr.id.takeIf { it > 0L },
                        )
                        if (coverBytes != null || !lyricJson.isNullOrBlank()) {
                            ListeningStatsSync.sendTrackAssetsToHost(
                                hostInput = targetIp,
                                track = tr,
                                coverBytes = coverBytes,
                                lyricJson = lyricJson,
                                socketFactory = activeWifiSocketFactory(),
                            )
                        }
                    } else {
                        trackErrors++
                    }
                }
            }
        }

        var syncedMetaCount = 0
        var metaErrors = 0
        if (res.success && cur.syncSongInfo) {
            val sInfo = songInfoRepo
            val allSongs = localSongsProvider()
            if (sInfo != null && allSongs.isNotEmpty()) {
                val packets = ArrayList<JSONObject>()
                for (song in allSongs) {
                    sInfo.exportMetadataPacket(song, lyricsRepo, includeCover = true)?.let { packets.add(it) }
                }
                if (packets.isNotEmpty()) {
                    var sentMeta = 0
                    val sf = activeWifiSocketFactory()
                    for (chunk in packets.chunked(5)) {
                        _state.update {
                            it.copy(statusText = "正在同步歌曲信息 (${minOf(sentMeta + chunk.size, packets.size)}/${packets.size})…")
                        }
                        val (ok, imported) = ListeningStatsSync.sendMetadataBatchToHost(targetIp, chunk, sf)
                        if (ok) {
                            sentMeta += chunk.size
                            syncedMetaCount += if (imported > 0) imported else chunk.size
                        } else {
                            metaErrors++
                            break
                        }
                    }
                }
            }
        }

        val overallSuccess = res.success && (transferredTracks > 0 || trackErrors == 0) && (syncedMetaCount > 0 || metaErrors == 0)
        if (overallSuccess) {
            val now = System.currentTimeMillis()
            appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()
                ?.putString("last_peer_ip", targetIp)
                ?.putLong("last_sync_ms", now)
                ?.apply()
            val dlSuffix = when {
                !cur.syncDownloads -> ""
                transferredTracks > 0 && trackErrors == 0 ->
                    if (skippedExisting > 0) " · 新增 $transferredTracks 首（跳过 $skippedExisting 首已有，含封面/歌词）"
                    else " · 已传 $transferredTracks 首离线歌曲（含封面/歌词）"
                transferredTracks > 0 -> " · 新增 $transferredTracks 首（$trackErrors 首失败）"
                skippedExisting > 0 -> " · 离线歌曲已是最新（跳过 $skippedExisting 首）"
                else -> " · 暂无本地已下载歌曲"
            }
            val metaSuffix = when {
                !cur.syncSongInfo -> ""
                syncedMetaCount > 0 && metaErrors == 0 -> " · 已同步 $syncedMetaCount 首歌曲信息/歌词"
                syncedMetaCount > 0 -> " · 已同步 $syncedMetaCount 首信息（部分中断）"
                else -> ""
            }
            val baseMsg = when {
                needJsonSync -> res.message
                cur.syncDownloads -> "已下载歌曲同步完成"
                else -> "歌曲信息同步完成"
            }
            _state.update {
                it.copy(
                    syncing = false,
                    savedPeerIp = targetIp,
                    lastSyncTimeMs = now,
                    retryCount = 0,
                    statusText = "$baseMsg$dlSuffix$metaSuffix",
                )
            }
            return true
        } else {
            _state.update {
                it.copy(
                    syncing = false,
                    statusText = when {
                        !res.success -> res.message
                        trackErrors > 0 -> "已下载歌曲传输失败（共 $trackErrors 首）"
                        else -> "歌曲信息同步失败，请检查局域网连接"
                    },
                )
            }
            return false
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshConnectivity() {
        val ctx = appContext ?: return
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val wifi = PlaybackHandoffManager.hasWifiOrLanInterface() ||
            trackedWifiNetworks.isNotEmpty() ||
            (activeNet != null && cm.getNetworkCapabilities(activeNet)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true)

        val bt = runCatching {
            val hasPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            if (!hasPerm || adapter == null || !adapter.isEnabled) {
                false
            } else {
                val a2dp = adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED
                val headset = adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED
                val gatt = adapter.getProfileConnectionState(BluetoothProfile.GATT) == BluetoothProfile.STATE_CONNECTED
                a2dp || headset || gatt || adapter.bondedDevices.orEmpty().any { dev ->
                    runCatching {
                        val m = dev.javaClass.getMethod("isConnected")
                        m.invoke(dev) as? Boolean ?: false
                    }.getOrDefault(false)
                }
            }
        }.getOrDefault(false)

        _state.update {
            it.copy(
                wifiConnected = wifi,
                bluetoothConnected = bt,
                localIp = ListeningStatsSync.localLanIp(),
            )
        }
    }

    private fun pickOppositePeer(peers: List<HandoffPeer>, selfIsPhone: Boolean): HandoffPeer? =
        peers.firstOrNull { it.isPhone != selfIsPhone } ?: peers.firstOrNull()
}
