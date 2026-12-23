package com.cloudwrist.music.bluetooth

import com.cloudwrist.music.playback.PlaybackExtrasHost

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin

data class PairedEarbudDevice(
    val address: String,
    val name: String,
    val detectedBrand: EarbudBrand,
    val connected: Boolean,
    val systemBattery: Int?,
    val isAudioClass: Boolean = true,
)

enum class FinderChannel(val label: String) {
    LEFT("左耳"),
    BOTH("双耳"),
    RIGHT("右耳"),
}

data class EarbudControllerState(
    val hasConnectPermission: Boolean = false,
    val hasScanPermission: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val showAllBonded: Boolean = false,
    val pairedDevices: List<PairedEarbudDevice> = emptyList(),
    val selectedAddress: String? = null,
    val activeBrand: EarbudBrand = EarbudBrand.GENERIC_BT,
    val protocolConnected: Boolean = false,
    val connecting: Boolean = false,
    val statusText: String = "未连接耳机控制通道",
    val battery: EarbudBatteryInfo = EarbudBatteryInfo(),
    val ancMode: EarbudAncMode? = null,
    val sonyAmbientLevel: Int = 12,
    val sonyVoiceFocus: Boolean = false,
    val samsungFamily: SamsungModelFamily = SamsungModelFamily.BUDS3_SERIES,
    val samsungFirmware: String = "",
    val samsungEq: SamsungEqPreset = SamsungEqPreset.NORMAL,
    val samsungHardwareRing: Boolean = false,
    val samsungSpatialAudio: Boolean = false,
    val samsungAdaptiveVolume: Boolean = false,
    val samsungSirenDetect: Boolean = false,
    val samsungWearPause: Boolean = false,
    val huaweiAutoPause: Boolean? = null,
    val gameModeEnabled: Boolean = false,
    val acousticFinderChannel: FinderChannel? = null,
    val appAutoWearPause: Boolean = true,
    val lowBatteryAlert: Boolean = true,
    val recentLogs: List<String> = emptyList(),
)

internal class EarbudControllerManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("earbud_controller_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(
        EarbudControllerState(
            appAutoWearPause = prefs.getBoolean("app_auto_wear_pause", true),
            lowBatteryAlert = prefs.getBoolean("low_battery_alert", true),
        ),
    )
    val state: StateFlow<EarbudControllerState> = _state.asStateFlow()

    @Volatile private var rfcommSocket: BluetoothSocket? = null
    @Volatile private var rfcommOut: OutputStream? = null
    @Volatile private var connectedUuid: UUID? = null
    private var connectJob: Job? = null
    private var readerJob: Job? = null
    private var bleScanCallback: ScanCallback? = null
    private var finderJob: Job? = null
    private var sonyTxSeq = 0
    private var genericTxSeq = 1
    @Volatile private var pendingAfterConnect: (() -> Unit)? = null
    @Volatile private var lastObservedInEar: Boolean? = null
    @Volatile private var lowBatteryNotifiedForSession: Boolean = false

    fun setAppAutoWearPause(enabled: Boolean) {
        prefs.edit().putBoolean("app_auto_wear_pause", enabled).apply()
        _state.update { it.copy(appAutoWearPause = enabled) }
    }

    fun setLowBatteryAlert(enabled: Boolean) {
        prefs.edit().putBoolean("low_battery_alert", enabled).apply()
        _state.update { it.copy(lowBatteryAlert = enabled) }
    }

    private fun handleWearAndBatteryTelemetry(battery: EarbudBatteryInfo) {
        val curState = _state.value
        // 1. In-ear wear detection auto-pause / resume (works independently on Watch without Galaxy Wearable)
        if (battery.leftInEar != null || battery.rightInEar != null) {
            val anyInEar = (battery.leftInEar == true) || (battery.rightInEar == true)
            val prev = lastObservedInEar
            lastObservedInEar = anyInEar
            if (curState.appAutoWearPause && prev != null && prev != anyInEar) {
                PlaybackExtrasHost.handleEarbudWearChange(anyInEar)
                appendLog(if (anyInEar) "检测到重新佩戴耳机 → 自动尝试续播" else "检测到摘下双耳 → 自动暂停播放")
            }
        }
        // 2. Low battery alert (<=15%, not charging, once per connection session)
        if (curState.lowBatteryAlert && !lowBatteryNotifiedForSession) {
            val lowL = battery.left != null && battery.left in 1..15 && !battery.leftCharging
            val lowR = battery.right != null && battery.right in 1..15 && !battery.rightCharging
            val lowS = battery.single != null && battery.single in 1..15
            if (lowL || lowR || lowS) {
                lowBatteryNotifiedForSession = true
                val detail = when {
                    lowL && lowR -> "左 ${battery.left}% · 右 ${battery.right}%"
                    lowL -> "左耳仅剩 ${battery.left}%"
                    lowR -> "右耳仅剩 ${battery.right}%"
                    else -> "耳机仅剩 ${battery.single}%"
                }
                appendLog("低电量提醒：$detail")
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching {
                        val vib = appContext.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            vib?.vibrate(android.os.VibrationEffect.createOneShot(120L, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            vib?.vibrate(120L)
                        }
                    }
                    android.widget.Toast.makeText(appContext, "耳机低电量提醒：$detail", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun bluetoothAdapter(): BluetoothAdapter? {
        val mgr = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter
    }

    fun checkPermissions(): Pair<Boolean, Boolean> {
        val canConnect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
        val canScan = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            canConnect
        }
        return canConnect to canScan
    }

    fun toggleShowAllBonded() {
        _state.update { it.copy(showAllBonded = !it.showAllBonded) }
        refreshPairedDevices(autoConnect = false)
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices(autoConnect: Boolean = true) {
        val (canConnect, canScan) = checkPermissions()
        val adapter = bluetoothAdapter()
        val btOn = adapter?.isEnabled == true
        if (!canConnect || adapter == null || !btOn) {
            _state.update {
                it.copy(
                    hasConnectPermission = canConnect,
                    hasScanPermission = canScan,
                    bluetoothEnabled = btOn,
                    statusText = when {
                        !canConnect -> "需要授予蓝牙连接权限以识别已配对耳机"
                        !btOn -> "请先开启系统蓝牙"
                        else -> "设备不支持蓝牙"
                    },
                )
            }
            return
        }

        val showAll = _state.value.showAllBonded
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val mapped = bonded.mapNotNull { dev ->
            val major = dev.bluetoothClass?.majorDeviceClass
            val name = runCatching { dev.name }.getOrNull().orEmpty().ifBlank { dev.address }
            val uuids = runCatching { dev.uuids?.map { it.uuid }.orEmpty() }.getOrDefault(emptyList())
            val brand = EarbudBrandDetector.detect(name, uuids)
            val isAudio = major == BluetoothClass.Device.Major.AUDIO_VIDEO ||
                major == BluetoothClass.Device.Major.UNCATEGORIZED ||
                brand != EarbudBrand.GENERIC_BT
            if (!showAll && !isAudio) return@mapNotNull null
            PairedEarbudDevice(
                address = dev.address,
                name = name,
                detectedBrand = brand,
                connected = isDeviceConnected(dev),
                systemBattery = readSystemBattery(dev),
                isAudioClass = major == BluetoothClass.Device.Major.AUDIO_VIDEO,
            )
        }.sortedWith(
            compareByDescending<PairedEarbudDevice> { it.connected }
                .thenByDescending { it.detectedBrand != EarbudBrand.GENERIC_BT }
                .thenByDescending { it.isAudioClass }
                .thenBy { it.name },
        )

        val prevSelected = _state.value.selectedAddress
        val chosen = mapped.firstOrNull { it.address == prevSelected }
            ?: mapped.firstOrNull { it.connected }
            ?: mapped.firstOrNull()

        _state.update {
            it.copy(
                hasConnectPermission = canConnect,
                hasScanPermission = canScan,
                bluetoothEnabled = btOn,
                pairedDevices = mapped,
                selectedAddress = chosen?.address,
                activeBrand = chosen?.detectedBrand ?: EarbudBrand.GENERIC_BT,
                samsungFamily = if (chosen?.detectedBrand == EarbudBrand.SAMSUNG_BUDS) {
                    SamsungBudsCodec.detectFamily(chosen.name)
                } else it.samsungFamily,
                battery = if (chosen?.systemBattery != null && it.battery.left == null && it.battery.single == null) {
                    it.battery.copy(single = chosen.systemBattery)
                } else it.battery,
                statusText = when {
                    chosen == null -> "未发现已配对蓝牙耳机（可开启显示全部已配对设备）"
                    it.protocolConnected -> it.statusText
                    chosen.connected -> "已检测到 ${chosen.name}（${chosen.detectedBrand.label}）"
                    else -> "${chosen.name} 未连接蓝牙音频"
                },
            )
        }

        if (autoConnect && chosen != null && chosen.connected && !_state.value.protocolConnected && !_state.value.connecting) {
            connectSelected(chosen.address, chosen.detectedBrand)
        }
    }

    fun selectDevice(address: String) {
        val dev = _state.value.pairedDevices.firstOrNull { it.address == address } ?: return
        disconnectProtocol()
        _state.update {
            it.copy(
                selectedAddress = dev.address,
                activeBrand = dev.detectedBrand,
                samsungFamily = if (dev.detectedBrand == EarbudBrand.SAMSUNG_BUDS) {
                    SamsungBudsCodec.detectFamily(dev.name)
                } else it.samsungFamily,
                samsungFirmware = "",
                battery = EarbudBatteryInfo(single = dev.systemBattery),
                ancMode = null,
                huaweiAutoPause = null,
                gameModeEnabled = false,
                statusText = "已选择 ${dev.name}",
            )
        }
        if (dev.connected) {
            connectSelected(dev.address, dev.detectedBrand)
        } else {
            appendLog("提示：请先在系统蓝牙连接 ${dev.name}")
        }
    }

    fun overrideBrand(brand: EarbudBrand) {
        val addr = _state.value.selectedAddress
        disconnectProtocol()
        _state.update { it.copy(activeBrand = brand, ancMode = null, gameModeEnabled = false) }
        if (addr != null) {
            connectSelected(addr, brand)
        }
    }

    @SuppressLint("MissingPermission")
    fun connectSelected(address: String? = _state.value.selectedAddress, brand: EarbudBrand = _state.value.activeBrand) {
        val (canConnect, _) = checkPermissions()
        val adapter = bluetoothAdapter()
        if (!canConnect || adapter == null || address == null) return

        disconnectProtocol()

        if (brand == EarbudBrand.APPLE_AIRPODS) {
            startAppleBleScan()
            return
        }
        if (brand == EarbudBrand.GENERIC_BT) {
            val dev = _state.value.pairedDevices.firstOrNull { it.address == address }
            _state.update {
                it.copy(
                    protocolConnected = false,
                    connecting = false,
                    battery = EarbudBatteryInfo(single = dev?.systemBattery),
                    statusText = "通用模式：已读取系统电量；如需控制降噪请在下方选择对应品牌驱动",
                )
            }
            return
        }

        _state.update { it.copy(connecting = true, statusText = "正在握手 ${brand.label} 协议通道…") }
        connectJob = scope.launch {
            runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
            val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
            if (device == null) {
                _state.update { it.copy(connecting = false, statusText = "无法获取蓝牙设备句柄") }
                return@launch
            }

            // Refresh SDP cache if empty
            val advertisedUuids = runCatching { device.uuids?.map { it.uuid }.orEmpty() }.getOrDefault(emptyList())
            if (advertisedUuids.isEmpty()) {
                runCatching { device.fetchUuidsWithSdp() }
            }

            val candidateUuids = buildCandidateUuids(brand, advertisedUuids)
            val fallbackChannels = buildFallbackChannels(brand)

            var openedSocket: BluetoothSocket? = null
            var matchedUuid: UUID? = null
            var lastError: String? = null

            // Phase 1: Try candidate Service UUIDs (Secure -> Insecure) with per-attempt 4.5s watchdog
            for (uuid in candidateUuids) {
                if (!isActive) return@launch
                val secureSock = connectWithTimeout(3_500L) {
                    device.createRfcommSocketToServiceRecord(uuid)
                }
                if (secureSock != null) {
                    openedSocket = secureSock
                    matchedUuid = uuid
                    appendLog("RFCOMM 安全连接成功 (${uuid.toString().take(8)})")
                    break
                }
                val insecureSock = connectWithTimeout(3_500L) {
                    device.createInsecureRfcommSocketToServiceRecord(uuid)
                }
                if (insecureSock != null) {
                    openedSocket = insecureSock
                    matchedUuid = uuid
                    appendLog("RFCOMM 非加密连接成功 (${uuid.toString().take(8)})")
                    break
                }
                lastError = "UUID ${uuid.toString().take(8)} 未响应"
            }

            // Phase 2: Reflection RFCOMM channel fallback (critical for OPPO ch15, Xiaomi ch28, Huawei ch16, Bose ch8/2, Soundcore ch5!)
            if (openedSocket == null && fallbackChannels.isNotEmpty()) {
                for (ch in fallbackChannels) {
                    if (!isActive) return@launch
                    val reflSock = connectWithTimeout(3_500L) {
                        createRfcommChannelSocket(device, ch, insecure = false)
                    } ?: connectWithTimeout(3_500L) {
                        createRfcommChannelSocket(device, ch, insecure = true)
                    }
                    if (reflSock != null) {
                        openedSocket = reflSock
                        appendLog("RFCOMM 通道 $ch 直连成功")
                        break
                    }
                    lastError = "通道 $ch 拒绝连接"
                }
            }

            if (openedSocket == null) {
                _state.update {
                    it.copy(
                        connecting = false,
                        protocolConnected = false,
                        statusText = if (brand == EarbudBrand.SAMSUNG_BUDS) {
                            "三星通道握手超时：系统「Galaxy Wearable」可能正占用控制通道，请先强行停止官方穿戴 App（或用手表直连耳机）后重试"
                        } else {
                            "协议握手失败（可能官方耳机 App 正占用通道或蓝牙未完全连上），请关闭官方 App 后点「刷新并重新握手」"
                        },
                    )
                }
                appendLog("连接失败: ${lastError ?: "SPP/RFCOMM 拒绝"}")
                return@launch
            }

            rfcommSocket = openedSocket
            rfcommOut = openedSocket.outputStream
            connectedUuid = matchedUuid
            sonyTxSeq = 0
            genericTxSeq = 1
            lastObservedInEar = null
            lowBatteryNotifiedForSession = false
            runCatching { PlaybackExtrasHost.onBluetoothDeviceChanged(device.name) }
            _state.update {
                it.copy(
                    connecting = false,
                    protocolConnected = true,
                    statusText = "已连接 ${brand.label} 原生协议",
                )
            }

            startReadLoop(openedSocket.inputStream, brand)

            // Initial state queries per brand
            delay(180)
            sendInitialQueries(brand)
            pendingAfterConnect?.let { action ->
                pendingAfterConnect = null
                delay(160)
                action()
            }
        }
    }

    private fun buildCandidateUuids(brand: EarbudBrand, advertised: List<UUID>): List<UUID> {
        val list = linkedSetOf<UUID>()
        when (brand) {
            EarbudBrand.OPPO_ONEPLUS -> {
                list += OppoOnePlusCodec.UUID_OPO_PRIMARY
                list += OppoOnePlusCodec.UUID_OPO_ALT
                list += OppoOnePlusCodec.UUID_SPP_FALLBACK
            }
            EarbudBrand.XIAOMI_REDMI -> {
                list += XiaomiBudsCodec.UUID_MIUI_FD2D
                list += XiaomiBudsCodec.UUID_REDMI_ALT
                list += XiaomiBudsCodec.UUID_SPP_FALLBACK
            }
            EarbudBrand.HUAWEI_FREEBUDS -> {
                list += HuaweiFreeBudsCodec.UUID_SPP
                list += HuaweiFreeBudsCodec.UUID_HUAWEI_HILINK
            }
            EarbudBrand.SAMSUNG_BUDS -> {
                when (_state.value.samsungFamily) {
                    SamsungModelFamily.LEGACY_2019 -> list += SamsungBudsCodec.UUID_LEGACY_SPP
                    SamsungModelFamily.BUDS_PLUS_LIVE_PRO -> {
                        list += SamsungBudsCodec.UUID_SPP_FALLBACK
                        list += SamsungBudsCodec.UUID_GEARMANAGER
                    }
                    else -> {
                        // Buds2 / Buds3 / Buds3 Pro / Buds4 ONLY speak on UUID_GEARMANAGER (per PairFree & GalaxyBudsClient)
                        list += SamsungBudsCodec.UUID_GEARMANAGER
                    }
                }
            }
            EarbudBrand.VIVO_TWS -> {
                list += VivoTwsCodec.UUID_VIVO_GAIA
            }
            EarbudBrand.SONY_MDR -> {
                list += SonyMdrCodec.UUID_V2
                list += SonyMdrCodec.UUID_V1
            }
            EarbudBrand.ANKER_SOUNDCORE -> {
                // Soundcore puts the model ID in the last 5 hex chars of its vendor UUID!
                advertised.filter { it.toString().lowercase().startsWith(SoundcoreCodec.UUID_VENDOR_PREFIX) }
                    .forEach { list += it }
                list += SoundcoreCodec.UUID_SPP_FALLBACK
            }
            EarbudBrand.NOTHING_CMF -> {
                list += NothingEarCodec.UUID_NT_LINK
            }
            EarbudBrand.BOSE_BMAP -> {
                list += BoseBmapCodec.UUID_SPP
            }
            EarbudBrand.QUALCOMM_GAIA -> {
                list += QualcommGaiaCodec.UUID_GAIA_LEGACY
                list += QualcommGaiaCodec.UUID_SPP
            }
            else -> Unit
        }
        // Prioritize UUIDs actually advertised in SDP first while preserving fallback order
        val advSet = advertised.toSet()
        return list.sortedByDescending { it in advSet }
    }

    private fun buildFallbackChannels(brand: EarbudBrand): List<Int> = when (brand) {
        EarbudBrand.OPPO_ONEPLUS -> listOf(OppoOnePlusCodec.FALLBACK_RFCOMM_CHANNEL)
        EarbudBrand.XIAOMI_REDMI -> listOf(XiaomiBudsCodec.FALLBACK_RFCOMM_CHANNEL)
        EarbudBrand.HUAWEI_FREEBUDS -> listOf(HuaweiFreeBudsCodec.FALLBACK_RFCOMM_CHANNEL)
        EarbudBrand.ANKER_SOUNDCORE -> listOf(SoundcoreCodec.FALLBACK_RFCOMM_CHANNEL)
        EarbudBrand.BOSE_BMAP -> BoseBmapCodec.FALLBACK_CHANNELS
        EarbudBrand.VIVO_TWS -> listOf(VivoTwsCodec.FALLBACK_RFCOMM_CHANNEL)
        else -> emptyList()
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectWithTimeout(timeoutMs: Long, factory: () -> BluetoothSocket?): BluetoothSocket? {
        val sock = runCatching { factory() }.getOrNull() ?: return null
        val done = CompletableDeferred<Boolean>()
        val worker = Thread({
            val ok = try {
                sock.connect()
                sock.isConnected
            } catch (_: Throwable) {
                false
            }
            done.complete(ok)
        }, "bt-rfcomm-connect")
        worker.isDaemon = true
        worker.start()
        val connected = withTimeoutOrNull(timeoutMs) { done.await() } == true
        if (connected && sock.isConnected) {
            return sock
        }
        runCatching { sock.close() }
        return null
    }

    private fun createRfcommChannelSocket(device: BluetoothDevice, channel: Int, insecure: Boolean): BluetoothSocket? {
        return runCatching {
            val methodName = if (insecure) "createInsecureRfcommSocket" else "createRfcommSocket"
            val m = device.javaClass.getMethod(methodName, Int::class.javaPrimitiveType)
            m.invoke(device, channel) as? BluetoothSocket
        }.getOrNull()
    }

    private suspend fun sendInitialQueries(brand: EarbudBrand) {
        when (brand) {
            EarbudBrand.OPPO_ONEPLUS -> {
                sendRaw(OppoOnePlusCodec.buildGetBattery(), "查询 OPPO/一加 三路电量")
                delay(140)
                sendRaw(OppoOnePlusCodec.buildGetAnc(), "查询 OPPO/一加 降噪状态")
            }
            EarbudBrand.HUAWEI_FREEBUDS -> {
                sendRaw(HuaweiFreeBudsCodec.buildGetBattery(), "查询华为三路电量")
                delay(120)
                sendRaw(HuaweiFreeBudsCodec.buildGetAncMode(), "查询华为降噪状态")
                delay(120)
                sendRaw(HuaweiFreeBudsCodec.buildGetAutoPause(), "查询佩戴检测")
            }
            EarbudBrand.SONY_MDR -> {
                sendRaw(SonyMdrCodec.buildGetNcAsm(nextSonySeq()), "查询索尼 NC/ASM")
                delay(150)
                sendRaw(SonyMdrCodec.buildGetBattery(nextSonySeq(), dual = true), "查询索尼双耳电量")
                delay(150)
                sendRaw(SonyMdrCodec.buildGetBattery(nextSonySeq(), dual = false), "查询索尼头戴电量")
            }
            EarbudBrand.ANKER_SOUNDCORE -> {
                sendRaw(SoundcoreCodec.buildRequestState(), "查询 Soundcore 耳机状态")
            }
            EarbudBrand.NOTHING_CMF -> {
                sendRaw(NothingEarCodec.buildGetBattery(nextGenericSeq()), "查询 Nothing 电量")
                delay(140)
                sendRaw(NothingEarCodec.buildGetAnc(nextGenericSeq()), "查询 Nothing 降噪状态")
            }
            EarbudBrand.BOSE_BMAP -> {
                sendRaw(BoseBmapCodec.buildGetBattery(), "查询 Bose 电量")
                delay(140)
                sendRaw(BoseBmapCodec.buildGetAnr(), "查询 Bose 降噪状态")
            }
            EarbudBrand.VIVO_TWS -> {
                val devName = _state.value.pairedDevices.firstOrNull { it.address == _state.value.selectedAddress }?.name
                val profile = VivoTwsCodec.detectProfile(devName)
                sendRaw(VivoTwsCodec.buildHandshake(), "握手 vivo GAIA (${profile.label})")
                delay(120)
                for (pkt in VivoTwsCodec.buildNotifySubscribeChain()) {
                    sendRaw(pkt, null)
                    delay(40)
                }
                delay(80)
                sendRaw(VivoTwsCodec.buildGetBattery(), "查询 vivo 三路电量")
                delay(120)
                sendRaw(VivoTwsCodec.buildGetAnc(profile), "查询 vivo 降噪状态")
            }
            EarbudBrand.QUALCOMM_GAIA -> {
                sendRaw(QualcommGaiaCodec.buildGetVersion(), "握手高通 GAIA v3")
                delay(140)
                sendRaw(QualcommGaiaCodec.buildGetAncState(), "查询 GAIA 降噪状态")
            }
            EarbudBrand.SAMSUNG_BUDS -> {
                val fam = _state.value.samsungFamily
                val isSamsungDevice = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
                sendRaw(
                    SamsungBudsCodec.buildManagerInfo(isSamsungPhone = isSamsungDevice, sdkInt = Build.VERSION.SDK_INT),
                    "发送三星管理器握手 (${fam.label})",
                )
                delay(120)
                sendRaw(SamsungBudsCodec.buildRequestVersion(fam), null)
            }
            EarbudBrand.XIAOMI_REDMI -> {
                appendLog("已建立小米/Redmi SPP 通道（部分新款若需鉴权请关闭小米耳机App）")
            }
            else -> Unit
        }
    }

    private fun nextSonySeq(): Int {
        val s = sonyTxSeq and 1
        sonyTxSeq = (sonyTxSeq + 1) and 1
        return s
    }

    private fun nextGenericSeq(): Int {
        val s = genericTxSeq
        genericTxSeq = if (genericTxSeq >= 250) 1 else genericTxSeq + 1
        return s
    }

    private fun startReadLoop(input: InputStream, brand: EarbudBrand) {
        readerJob?.cancel()
        readerJob = scope.launch {
            val readBuf = ByteArray(1024)
            var accum = ByteArray(0)
            while (isActive) {
                val n = try {
                    input.read(readBuf)
                } catch (_: Throwable) {
                    -1
                }
                if (n <= 0) break
                val merged = ByteArray(accum.size + n)
                accum.copyInto(merged)
                readBuf.copyInto(merged, destinationOffset = accum.size, endIndex = n)

                when (brand) {
                    EarbudBrand.VIVO_TWS -> {
                        val (frames, rem) = VivoTwsCodec.parseFrames(merged)
                        accum = rem
                        for (f in frames) {
                            VivoTwsCodec.parseBattery(f)?.let { bat ->
                                _state.update { cur ->
                                    cur.copy(
                                        battery = cur.battery.copy(
                                            left = bat.left ?: cur.battery.left,
                                            right = bat.right ?: cur.battery.right,
                                            caseLevel = bat.caseLevel ?: cur.battery.caseLevel,
                                            leftCharging = bat.leftCharging,
                                            rightCharging = bat.rightCharging,
                                            caseCharging = bat.caseCharging,
                                        ),
                                    )
                                }
                                appendLog("vivo 电量 L:${bat.left ?: "-"} R:${bat.right ?: "-"} 盒:${bat.caseLevel ?: "-"}")
                            }
                            VivoTwsCodec.parseAncMode(f)?.let { mode ->
                                _state.update { it.copy(ancMode = mode) }
                                appendLog("vivo 降噪同步: ${mode.label}")
                            }
                        }
                    }
                    EarbudBrand.OPPO_ONEPLUS -> {
                        val (frames, rem) = OppoOnePlusCodec.parseFrames(merged)
                        accum = rem
                        for (f in frames) {
                            OppoOnePlusCodec.parseBattery(f)?.let { bat ->
                                _state.update { cur ->
                                    cur.copy(
                                        battery = cur.battery.copy(
                                            left = bat.left ?: cur.battery.left,
                                            right = bat.right ?: cur.battery.right,
                                            caseLevel = bat.caseLevel ?: cur.battery.caseLevel,
                                            leftCharging = bat.leftCharging,
                                            rightCharging = bat.rightCharging,
                                            caseCharging = bat.caseCharging,
                                        ),
                                    )
                                }
                                appendLog("电量更新 L:${bat.left ?: "-"} R:${bat.right ?: "-"} 盒:${bat.caseLevel ?: "-"}")
                            }
                            OppoOnePlusCodec.parseAncMode(f)?.let { mode ->
                                _state.update { it.copy(ancMode = mode) }
                                appendLog("降噪同步: ${mode.label}")
                            }
                        }
                    }
                    EarbudBrand.SAMSUNG_BUDS -> {
                        val (frames, rem) = SamsungBudsCodec.parseFrames(merged)
                        accum = rem
                        val fam = _state.value.samsungFamily
                        for (f in frames) {
                            SamsungBudsCodec.parseLongVersion(f)?.let { fw ->
                                _state.update { it.copy(samsungFirmware = fw) }
                                appendLog("三星固件: $fw")
                            }
                            SamsungBudsCodec.parseStatusSnapshot(f, fam)?.let { snap ->
                                val hasChargingByte = (f.msgId == SamsungBudsCodec.MSG_STATUS_UPDATED && f.payload.size > 7) ||
                                    (f.msgId == SamsungBudsCodec.MSG_EXTENDED_STATUS_UPDATED && f.payload.size > 42)
                                _state.update { cur ->
                                    val nextBat = snap.battery?.let { nb ->
                                        cur.battery.copy(
                                            left = nb.left ?: cur.battery.left,
                                            right = nb.right ?: cur.battery.right,
                                            caseLevel = nb.caseLevel ?: cur.battery.caseLevel,
                                            leftCharging = if (hasChargingByte) nb.leftCharging else cur.battery.leftCharging,
                                            rightCharging = if (hasChargingByte) nb.rightCharging else cur.battery.rightCharging,
                                            caseCharging = if (hasChargingByte) nb.caseCharging else cur.battery.caseCharging,
                                            leftInEar = nb.leftInEar ?: cur.battery.leftInEar,
                                            rightInEar = nb.rightInEar ?: cur.battery.rightInEar,
                                        )
                                    } ?: cur.battery
                                    cur.copy(
                                        battery = nextBat,
                                        ancMode = snap.ancMode ?: cur.ancMode,
                                        samsungEq = snap.eqPreset ?: cur.samsungEq,
                                        samsungWearPause = snap.wearPause ?: cur.samsungWearPause,
                                        samsungSpatialAudio = snap.spatialAudio ?: cur.samsungSpatialAudio,
                                        samsungAdaptiveVolume = snap.adaptiveVolume ?: cur.samsungAdaptiveVolume,
                                        samsungSirenDetect = snap.sirenDetect ?: cur.samsungSirenDetect,
                                    )
                                }
                                snap.battery?.let { bat ->
                                    val wearStr = "佩戴 L:${if (bat.leftInEar == true) "入耳" else "未戴"} R:${if (bat.rightInEar == true) "入耳" else "未戴"}"
                                    appendLog("三星状态 L:${bat.left ?: "-"}% R:${bat.right ?: "-"}% 盒:${bat.caseLevel ?: "-"}% · $wearStr")
                                    handleWearAndBatteryTelemetry(_state.value.battery)
                                }
                                snap.ancMode?.let { mode ->
                                    appendLog("三星降噪同步: ${mode.label}")
                                }
                            }
                        }
                    }
                    EarbudBrand.HUAWEI_FREEBUDS -> {
                        val (pkts, rem) = HuaweiFreeBudsCodec.parsePackets(merged)
                        accum = rem
                        for (p in pkts) {
                            HuaweiFreeBudsCodec.parseBattery(p)?.let { bat ->
                                _state.update { it.copy(battery = bat) }
                                appendLog("华为电量 L:${bat.left ?: "-"} R:${bat.right ?: "-"} 盒:${bat.caseLevel ?: "-"}")
                            }
                            HuaweiFreeBudsCodec.parseAncMode(p)?.let { mode ->
                                _state.update { it.copy(ancMode = mode) }
                                appendLog("华为降噪: ${mode.label}")
                            }
                            if (p.cmdId == HuaweiFreeBudsCodec.CMD_GET_AUTO_PAUSE) {
                                val en = p.params[1]?.firstOrNull()?.toInt() == 1
                                _state.update { it.copy(huaweiAutoPause = en) }
                            }
                        }
                    }
                    EarbudBrand.SONY_MDR -> {
                        val (frames, rem) = SonyMdrCodec.parseFrames(merged)
                        accum = rem
                        for (f in frames) {
                            if (f.dataType == SonyMdrCodec.TYPE_DATA_MDR || f.dataType == SonyMdrCodec.TYPE_DATA_MDR_V2) {
                                sendRaw(SonyMdrCodec.buildAck(f.seq), null)
                                SonyMdrCodec.parseNcAsm(f)?.let { nc ->
                                    _state.update {
                                        it.copy(
                                            ancMode = nc.mode,
                                            sonyAmbientLevel = nc.ambientLevel,
                                            sonyVoiceFocus = nc.voiceFocus,
                                        )
                                    }
                                    appendLog("索尼环境声: ${nc.mode.label} (${nc.ambientLevel}/20)")
                                }
                                SonyMdrCodec.parseBattery(f)?.let { bat ->
                                    _state.update { cur ->
                                        cur.copy(
                                            battery = cur.battery.copy(
                                                left = bat.left ?: cur.battery.left,
                                                right = bat.right ?: cur.battery.right,
                                                single = bat.single ?: cur.battery.single,
                                                leftCharging = bat.leftCharging,
                                                rightCharging = bat.rightCharging,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    EarbudBrand.ANKER_SOUNDCORE -> {
                        val (pkts, rem) = SoundcoreCodec.parsePackets(merged)
                        accum = rem
                        for (p in pkts) {
                            appendLog("Soundcore 应答 0x${p.group.toString(16)}${p.id.toString(16)} (${p.payload.size}B)")
                        }
                    }
                    EarbudBrand.NOTHING_CMF -> {
                        val (frames, rem) = NothingEarCodec.parseFrames(merged)
                        accum = rem
                        for (f in frames) {
                            NothingEarCodec.parseBattery(f)?.let { bat ->
                                _state.update { it.copy(battery = bat) }
                                appendLog("Nothing电量 L:${bat.left ?: "-"} R:${bat.right ?: "-"} 盒:${bat.caseLevel ?: "-"}")
                            }
                            NothingEarCodec.parseAncMode(f)?.let { mode ->
                                _state.update { it.copy(ancMode = mode) }
                                appendLog("Nothing降噪: ${mode.label}")
                            }
                        }
                    }
                    EarbudBrand.BOSE_BMAP -> {
                        BoseBmapCodec.parseBatteryFromChunk(merged)?.let { bat ->
                            _state.update { it.copy(battery = bat) }
                            appendLog("Bose 电量: ${bat.single}%")
                        }
                        accum = if (merged.size > 64) merged.copyOfRange(merged.size - 16, merged.size) else merged
                    }
                    else -> {
                        if (merged.isNotEmpty()) {
                            appendLog("收到耳机数据 ${merged.size}B")
                        }
                        accum = ByteArray(0)
                    }
                }
            }
            if (rfcommSocket == null || rfcommOut == null) {
                _state.update {
                    it.copy(
                        protocolConnected = false,
                        statusText = "耳机控制通道已断开",
                    )
                }
            }
        }
    }

    private var bleScanTimeoutJob: Job? = null

    @SuppressLint("MissingPermission")
    private fun startAppleBleScan() {
        val (_, canScan) = checkPermissions()
        val scanner = bluetoothAdapter()?.bluetoothLeScanner
        if (!canScan || scanner == null) {
            _state.update {
                it.copy(
                    protocolConnected = false,
                    statusText = "需要授予附近蓝牙扫描权限以读取 AirPods 实况电量",
                )
            }
            return
        }
        stopAppleBleScan()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val data = result?.scanRecord?.getManufacturerSpecificData(AppleAirPodsBleCodec.COMPANY_ID_APPLE)
                    ?: return
                val parsed = AppleAirPodsBleCodec.parseProximityPairing(data) ?: return
                _state.update {
                    it.copy(
                        protocolConnected = true,
                        battery = parsed,
                        statusText = "已通过 Apple Continuity BLE 同步实况电量",
                    )
                }
            }
        }
        bleScanCallback = cb
        val filter = ScanFilter.Builder()
            .setManufacturerData(AppleAirPodsBleCodec.COMPANY_ID_APPLE, byteArrayOf(0x07))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .build()
        runCatching {
            scanner.startScan(listOf(filter), settings, cb)
            _state.update {
                it.copy(
                    connecting = false,
                    protocolConnected = true,
                    statusText = "正在监听 AirPods / Beats 实况广播（25秒后自动节能暂停）",
                )
            }
            appendLog("启动 Apple BLE Continuity 广播监听（节能定时 25s）")
            bleScanTimeoutJob?.cancel()
            bleScanTimeoutJob = scope.launch {
                delay(25_000L)
                if (bleScanCallback === cb) {
                    stopAppleBleScan()
                    appendLog("BLE 扫描定时完成，已停止以节省电量")
                }
            }
        }.onFailure { err ->
            _state.update { it.copy(statusText = "BLE 广播扫描启动失败: ${err.message}") }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopAppleBleScan() {
        bleScanTimeoutJob?.cancel()
        bleScanTimeoutJob = null
        val cb = bleScanCallback ?: return
        bleScanCallback = null
        runCatching { bluetoothAdapter()?.bluetoothLeScanner?.stopScan(cb) }
    }

    private fun ensureConnectedOrReconnect(onReady: (() -> Unit)? = null): Boolean {
        if (rfcommOut != null && _state.value.protocolConnected) return true
        pendingAfterConnect = onReady
        appendLog("协议通道未连接，正在自动尝试重新握手…")
        _state.update { it.copy(statusText = "控制通道未连接，正在自动重新握手…") }
        connectSelected()
        return false
    }

    fun setAncMode(mode: EarbudAncMode) {
        if (!ensureConnectedOrReconnect { setAncMode(mode) }) return
        val brand = _state.value.activeBrand
        scope.launch {
            val ok = when (brand) {
                EarbudBrand.OPPO_ONEPLUS -> {
                    val sent = sendRaw(OppoOnePlusCodec.buildSetAnc(mode), "OPPO/一加 切换 ${mode.label}")
                    if (sent) {
                        delay(180)
                        sendRaw(OppoOnePlusCodec.buildGetAnc(), null)
                    }
                    sent
                }
                EarbudBrand.XIAOMI_REDMI -> {
                    sendRaw(XiaomiBudsCodec.buildSetAncMode(mode, nextGenericSeq()), "小米/Redmi 切换 ${mode.label}")
                }
                EarbudBrand.HUAWEI_FREEBUDS -> {
                    // Send both 2-byte (Pro/5i/6i/FreeLace) and 1-byte (4i/4/SE) ANC frames for broad generation coverage
                    val s1 = sendRaw(HuaweiFreeBudsCodec.buildSetAncModeTwoByte(mode), "华为切换 ${mode.label} (Pro/新款)")
                    delay(70)
                    val s2 = sendRaw(HuaweiFreeBudsCodec.buildSetAncMode(mode), null)
                    s1 || s2
                }
                EarbudBrand.SAMSUNG_BUDS -> {
                    val s1 = sendRaw(SamsungBudsCodec.buildSetNoiseControl(mode), "三星切换 ${mode.label}")
                    if (connectedUuid != SamsungBudsCodec.UUID_GEARMANAGER) {
                        for (pkt in SamsungBudsCodec.buildSetNoiseControlLegacy(mode)) {
                            delay(60)
                            sendRaw(pkt, null)
                        }
                    }
                    s1
                }
                EarbudBrand.SONY_MDR -> {
                    val cur = _state.value
                    val pkt = if (connectedUuid == SonyMdrCodec.UUID_V1) {
                        SonyMdrCodec.buildSetNcAsmV1(nextSonySeq(), mode, cur.sonyAmbientLevel, cur.sonyVoiceFocus)
                    } else {
                        SonyMdrCodec.buildSetNcAsm(nextSonySeq(), mode, cur.sonyAmbientLevel, cur.sonyVoiceFocus)
                    }
                    sendRaw(pkt, "索尼切换 ${mode.label}")
                }
                EarbudBrand.ANKER_SOUNDCORE -> {
                    sendRaw(SoundcoreCodec.buildSetAncMode(mode), "Soundcore 切换 ${mode.label}")
                }
                EarbudBrand.NOTHING_CMF -> {
                    sendRaw(NothingEarCodec.buildSetAnc(mode, nextGenericSeq()), "Nothing/CMF 切换 ${mode.label}")
                }
                EarbudBrand.BOSE_BMAP -> {
                    sendRaw(BoseBmapCodec.buildSetAnr(mode), "Bose 切换 ${mode.label}")
                }
                EarbudBrand.VIVO_TWS -> {
                    val devName = _state.value.pairedDevices.firstOrNull { it.address == _state.value.selectedAddress }?.name
                    val profile = VivoTwsCodec.detectProfile(devName)
                    val sent = sendRaw(VivoTwsCodec.buildSetAnc(mode, profile), "vivo 切换 ${mode.label} (${profile.label})")
                    if (sent) {
                        delay(160)
                        sendRaw(VivoTwsCodec.buildGetAnc(profile), null)
                    }
                    sent
                }
                EarbudBrand.QUALCOMM_GAIA -> {
                    var anySent = false
                    for (pkt in QualcommGaiaCodec.buildSetAncCommands(mode)) {
                        if (sendRaw(pkt, if (!anySent) "高通 GAIA 切换 ${mode.label}" else null)) {
                            anySent = true
                        }
                        delay(70)
                    }
                    anySent
                }
                else -> false
            }
            if (ok) {
                _state.update { it.copy(ancMode = mode) }
            }
        }
    }

    fun setGameMode(enabled: Boolean) {
        if (!ensureConnectedOrReconnect()) return
        val brand = _state.value.activeBrand
        scope.launch {
            val ok = when (brand) {
                EarbudBrand.OPPO_ONEPLUS ->
                    sendRaw(OppoOnePlusCodec.buildSetGameMode(enabled), "游戏低延迟: ${if (enabled) "开" else "关"}")
                EarbudBrand.NOTHING_CMF ->
                    sendRaw(NothingEarCodec.buildSetLowLatency(enabled, nextGenericSeq()), "Nothing 低延迟: ${if (enabled) "开" else "关"}")
                EarbudBrand.VIVO_TWS -> {
                    val devName = _state.value.pairedDevices.firstOrNull { it.address == _state.value.selectedAddress }?.name
                    val profile = VivoTwsCodec.detectProfile(devName)
                    sendRaw(VivoTwsCodec.buildSetGameMode(enabled, profile), "vivo 游戏低延迟: ${if (enabled) "开" else "关"}")
                }
                else -> false
            }
            if (ok) {
                _state.update { it.copy(gameModeEnabled = enabled) }
            }
        }
    }

    fun setSonyAmbient(level: Int, voiceFocus: Boolean) {
        if (!ensureConnectedOrReconnect()) return
        val clamped = level.coerceIn(0, 20)
        scope.launch {
            val pkt = if (connectedUuid == SonyMdrCodec.UUID_V1) {
                SonyMdrCodec.buildSetNcAsmV1(nextSonySeq(), EarbudAncMode.AMBIENT, clamped, voiceFocus)
            } else {
                SonyMdrCodec.buildSetNcAsm(nextSonySeq(), EarbudAncMode.AMBIENT, clamped, voiceFocus)
            }
            if (sendRaw(pkt, "索尼环境声 $clamped/20 人声聚焦:${if (voiceFocus) "开" else "关"}")) {
                _state.update { it.copy(sonyAmbientLevel = clamped, sonyVoiceFocus = voiceFocus, ancMode = EarbudAncMode.AMBIENT) }
            }
        }
    }

    fun setSamsungEq(preset: SamsungEqPreset) {
        if (!ensureConnectedOrReconnect { setSamsungEq(preset) }) return
        scope.launch {
            if (sendRaw(SamsungBudsCodec.buildSetEqualizer(preset), "三星原生 EQ: ${preset.label}")) {
                _state.update { it.copy(samsungEq = preset) }
            }
        }
    }

    fun toggleSamsungHardwareRing() {
        if (!ensureConnectedOrReconnect { toggleSamsungHardwareRing() }) return
        val next = !_state.value.samsungHardwareRing
        val fam = _state.value.samsungFamily
        val allowWhileWearing = fam == SamsungModelFamily.BUDS2_SERIES ||
            fam == SamsungModelFamily.BUDS3_SERIES ||
            fam == SamsungModelFamily.BUDS4_SERIES
        scope.launch {
            val sent = sendRaw(
                SamsungBudsCodec.buildFindMyEarbuds(next, allowWhileWearing = allowWhileWearing),
                if (next) "三星原生查找响铃开启" else "三星原生查找响铃关闭",
            )
            if (next && allowWhileWearing) {
                delay(80)
                sendRaw(SamsungBudsCodec.buildFindMyEarbuds(true, allowWhileWearing = false), null)
            }
            if (sent) {
                _state.update { it.copy(samsungHardwareRing = next) }
            }
        }
    }

    fun setSamsungSpatialAudio(enabled: Boolean) {
        // Always engage in-app hardware Virtualizer DSP so 360 Spatial Audio is immediately audible
        // on Galaxy Watch 7 (Wear OS) and non-Samsung phones without Samsung SoundAlive.
        PlaybackExtrasHost.setSpatialAudio(enabled)
        _state.update { it.copy(samsungSpatialAudio = enabled) }
        if (!ensureConnectedOrReconnect { setSamsungSpatialAudio(enabled) }) return
        val fam = _state.value.samsungFamily
        scope.launch {
            sendRaw(
                SamsungBudsCodec.buildSetSpatialAudio(enabled, headTracking = enabled, family = fam),
                "三星 360 空间音频 + 声场虚拟化: ${if (enabled) "开" else "关"}",
            )
        }
    }

    fun setSamsungAdaptiveVolume(enabled: Boolean) {
        if (!ensureConnectedOrReconnect { setSamsungAdaptiveVolume(enabled) }) return
        scope.launch {
            if (sendRaw(SamsungBudsCodec.buildSetAdaptiveVolume(enabled), "三星自适应音量: ${if (enabled) "开" else "关"}")) {
                _state.update { it.copy(samsungAdaptiveVolume = enabled) }
            }
        }
    }

    fun setSamsungSirenDetect(enabled: Boolean) {
        if (!ensureConnectedOrReconnect { setSamsungSirenDetect(enabled) }) return
        scope.launch {
            if (sendRaw(SamsungBudsCodec.buildSetSirenDetect(enabled), "三星警笛/人声检测: ${if (enabled) "开" else "关"}")) {
                _state.update { it.copy(samsungSirenDetect = enabled) }
            }
        }
    }

    fun setSamsungWearPause(enabled: Boolean) {
        if (!ensureConnectedOrReconnect { setSamsungWearPause(enabled) }) return
        scope.launch {
            if (sendRaw(SamsungBudsCodec.buildSetWearPause(enabled), "三星摘下自动暂停: ${if (enabled) "开" else "关"}")) {
                _state.update { it.copy(samsungWearPause = enabled) }
            }
        }
    }

    fun setHuaweiAutoPause(enabled: Boolean) {
        if (!ensureConnectedOrReconnect()) return
        scope.launch {
            if (sendRaw(HuaweiFreeBudsCodec.buildSetAutoPause(enabled), "华为摘下暂停: ${if (enabled) "开" else "关"}")) {
                _state.update { it.copy(huaweiAutoPause = enabled) }
            }
        }
    }

    /**
     * Universal Find My Earbuds (works on EVERY Bluetooth brand):
     * Escalating 2950 Hz + 3450 Hz dual-tone locator beep panned strictly to Left, Right, or Both ears.
     */
    fun toggleAcousticFinder(channel: FinderChannel) {
        if (_state.value.acousticFinderChannel == channel) {
            stopAcousticFinder()
            return
        }
        stopAcousticFinder()
        _state.update { it.copy(acousticFinderChannel = channel) }
        appendLog("通用声波查找：${channel.label}响铃")

        finderJob = scope.launch {
            val sampleRate = 44_100
            val pulseSamples = (sampleRate * 0.22).toInt()
            val gapSamples = (sampleRate * 0.28).toInt()
            val bufSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast((pulseSamples + gapSamples) * 4)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build(),
                    )
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: run {
                _state.update { it.copy(acousticFinderChannel = null) }
                return@launch
            }

            try {
                track.play()
                val leftGain = if (channel == FinderChannel.RIGHT) 0f else 1f
                val rightGain = if (channel == FinderChannel.LEFT) 0f else 1f
                val silence = ShortArray(gapSamples * 2)
                var step = 0
                while (isActive && step < 40) {
                    val amp = (0.18f + (step / 30f).coerceAtMost(1f) * 0.72f) * Short.MAX_VALUE
                    val pcm = ShortArray(pulseSamples * 2)
                    for (i in 0 until pulseSamples) {
                        val t = i.toDouble() / sampleRate
                        val env = when {
                            i < 400 -> i / 400.0
                            i > pulseSamples - 400 -> (pulseSamples - i) / 400.0
                            else -> 1.0
                        }
                        val wave = (0.55 * sin(2.0 * PI * 2950.0 * t) + 0.45 * sin(2.0 * PI * 3450.0 * t)) * env * amp
                        pcm[i * 2] = (wave * leftGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        pcm[i * 2 + 1] = (wave * rightGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    track.write(pcm, 0, pcm.size)
                    track.write(silence, 0, silence.size)
                    step++
                }
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
                _state.update { cur -> if (cur.acousticFinderChannel == channel) cur.copy(acousticFinderChannel = null) else cur }
            }
        }
    }

    fun stopAcousticFinder() {
        finderJob?.cancel()
        finderJob = null
        _state.update { it.copy(acousticFinderChannel = null) }
    }

    private val txLock = Any()

    private fun sendRaw(bytes: ByteArray, logMsg: String?): Boolean {
        val out = rfcommOut ?: return false
        return synchronized(txLock) {
            runCatching {
                out.write(bytes)
                out.flush()
                if (logMsg != null) appendLog(logMsg)
                true
            }.onFailure { err ->
                appendLog("发送失败: ${err.message}")
                _state.update { it.copy(protocolConnected = false, statusText = "指令发送失败，通道已断开") }
            }.getOrDefault(false)
        }
    }

    private fun appendLog(entry: String) {
        _state.update { cur ->
            cur.copy(recentLogs = (listOf(entry) + cur.recentLogs).take(8))
        }
    }

    fun disconnectProtocol() {
        connectJob?.cancel()
        connectJob = null
        readerJob?.cancel()
        readerJob = null
        stopAppleBleScan()
        runCatching { rfcommOut?.close() }
        rfcommOut = null
        runCatching { rfcommSocket?.close() }
        rfcommSocket = null
        connectedUuid = null
        _state.update { it.copy(protocolConnected = false, connecting = false, samsungHardwareRing = false) }
    }

    fun release() {
        stopAcousticFinder()
        disconnectProtocol()
        scope.cancel()
    }

    private fun isDeviceConnected(device: BluetoothDevice): Boolean {
        return runCatching {
            val m = device.javaClass.getMethod("isConnected")
            (m.invoke(device) as? Boolean) == true
        }.getOrDefault(false)
    }

    private fun readSystemBattery(device: BluetoothDevice): Int? {
        return runCatching {
            val m = device.javaClass.getMethod("getBatteryLevel")
            val v = (m.invoke(device) as? Int) ?: -1
            v.takeIf { it in 0..100 }
        }.getOrNull()
    }
}
