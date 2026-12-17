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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.ServerSocket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class DeviceSyncState(
    val syncing: Boolean = false,
    val autoSyncEnabled: Boolean = true,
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
    @Volatile private var activeWifiNetwork: Network? = null
    private var wifiNetworkCallback: ConnectivityManager.NetworkCallback? = null

    fun activeWifiSocketFactory(): javax.net.SocketFactory? {
        activeWifiNetwork?.let { return it.socketFactory }
        val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        return cm.allNetworks.firstOrNull { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }?.socketFactory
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
        wifiNetworkCallback = cb
        runCatching { cm.requestNetwork(req, cb) }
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
        val savedIp = prefs.getString("last_peer_ip", "").orEmpty()
        val lastSync = prefs.getLong("last_sync_ms", 0L)

        refreshConnectivity()
        _state.update {
            it.copy(
                autoSyncEnabled = savedAuto,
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
        return ListeningStatsSync.sendTrackToHost(finalIp, track, socketFactory = activeWifiSocketFactory())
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

        _state.update { it.copy(syncing = true, statusText = "$triggerLabel（$targetIp）…") }
        val res = ListeningStatsSync.syncWithHost(targetIp, sRepo, fRepo, socketFactory = activeWifiSocketFactory())
        if (res.success) {
            val now = System.currentTimeMillis()
            appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()
                ?.putString("last_peer_ip", targetIp)
                ?.putLong("last_sync_ms", now)
                ?.apply()
            _state.update {
                it.copy(
                    syncing = false,
                    savedPeerIp = targetIp,
                    lastSyncTimeMs = now,
                    retryCount = 0,
                    statusText = res.message,
                )
            }
            return true
        } else {
            _state.update {
                it.copy(
                    syncing = false,
                    statusText = res.message,
                )
            }
            return false
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshConnectivity() {
        val ctx = appContext ?: return
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wifi = PlaybackHandoffManager.hasWifiOrLanInterface() ||
            (cm?.allNetworks?.any { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            } == true)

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
