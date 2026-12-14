package com.cloudwrist.music.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
    val discoveredPeerName: String? = null,
    val discoveredPeerIp: String? = null,
    val savedPeerIp: String = "",
    val lastSyncTimeMs: Long = 0L,
    val retryCount: Int = 0,
    val statusText: String = "等待同 Wi-Fi 与蓝牙就绪",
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
 * Coordinates automatic and manual Phone <-> Watch bidirectional data sync:
 * - Manual sync: works anytime on Wi-Fi using auto-discovered peer or manual IP.
 * - Auto sync: requires BOTH Wi-Fi AND active Bluetooth connection, runs every 1 hour,
 *   retries every 10 minutes on failure up to 3 times.
 * - Phone app launch: automatically triggers an immediate sync with the paired Watch once.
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
    private var hostSocket: ServerSocket? = null
    private var hostJob: Job? = null
    private var loopJob: Job? = null
    private var peerObserverJob: Job? = null
    private var startupSyncTriggered = false

    fun start(
        context: Context,
        isPhone: Boolean,
        statsRepository: ListeningStatsRepository,
        favoritesRepository: UnifiedFavoritesRepository,
    ) {
        val ctx = context.applicationContext
        appContext = ctx
        isPhoneDevice = isPhone
        statsRepo = statsRepository
        favRepo = favoritesRepository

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
                        )
                    }
                }
            }
            startAutoLoop()
        }

        // Opening the Phone app automatically triggers one sync with the Watch
        if (isPhone && !startupSyncTriggered) {
            startupSyncTriggered = true
            scope.launch {
                // Wait briefly for UDP discovery to find the Watch on LAN
                var waited = 0
                while (waited < 4_000 && _state.value.discoveredPeerIp.isNullOrBlank()) {
                    delay(400)
                    waited += 400
                }
                refreshConnectivity()
                if (_state.value.wifiConnected) {
                    performSyncInternal(isManual = false, manualIp = null, triggerLabel = "打开手机端自动同步")
                }
            }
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
            performSyncInternal(isManual = true, manualIp = manualIp, triggerLabel = "手动同步")
        }
    }

    private fun ensureHostRunning() {
        if (hostSocket != null && hostSocket?.isClosed == false) return
        val sRepo = statsRepo ?: return
        val fRepo = favRepo
        val (sock, job) = ListeningStatsSync.startHost(
            scope = scope,
            repository = sRepo,
            favoritesRepository = fRepo,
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
        )
        hostSocket = sock
        hostJob = job
        _state.update { it.copy(hostRunning = sock != null) }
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
                    statusText = if (isManual) "未发现同 Wi-Fi 的${if (isPhoneDevice) "手表" else "手机"}，可输入对方 IP 同步" else "未发现局域网对端设备",
                )
            }
            return false
        }

        _state.update { it.copy(syncing = true, statusText = "$triggerLabel 中…") }
        val result = ListeningStatsSync.syncWithHost(targetIp, sRepo, fRepo)
        val now = System.currentTimeMillis()
        if (result.success) {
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
                    statusText = result.message,
                )
            }
            return true
        } else {
            _state.update {
                it.copy(
                    syncing = false,
                    statusText = result.message,
                )
            }
            return false
        }
    }

    private fun pickOppositePeer(peers: List<HandoffPeer>, selfIsPhone: Boolean): HandoffPeer? =
        peers.firstOrNull { it.isPhone != selfIsPhone } ?: peers.firstOrNull()

    fun refreshConnectivity() {
        val ctx = appContext ?: return
        val wifi = checkWifiConnected(ctx)
        val bt = checkBluetoothConnected(ctx)
        _state.update { it.copy(wifiConnected = wifi, bluetoothConnected = bt) }
    }

    private fun checkWifiConnected(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun checkBluetoothConnected(ctx: Context): Boolean = runCatching {
        val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return false
        val adapter = mgr.adapter ?: return false
        if (!adapter.isEnabled) return false
        val hasConnectPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else true
        if (!hasConnectPerm) return false

        // Check active Bluetooth profiles (GATT/Watch companion, A2DP, Headset) or bonded connected devices
        val gattConnected = runCatching { mgr.getConnectedDevices(BluetoothProfile.GATT).isNotEmpty() }.getOrDefault(false)
        if (gattConnected) return true
        val profileConnected = listOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP).any { profile ->
            runCatching { adapter.getProfileConnectionState(profile) == BluetoothAdapter.STATE_CONNECTED }.getOrDefault(false)
        }
        if (profileConnected) return true
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        bonded.any { dev ->
            runCatching {
                val m = dev.javaClass.getMethod("isConnected")
                (m.invoke(dev) as? Boolean) == true
            }.getOrDefault(false)
        }
    }.getOrDefault(false)
}
