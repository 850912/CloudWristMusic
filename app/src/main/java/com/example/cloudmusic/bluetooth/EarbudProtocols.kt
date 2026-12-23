package com.cloudwrist.music.bluetooth

import java.io.ByteArrayOutputStream
import java.util.UUID

enum class EarbudBrand(
    val label: String,
    val subtitle: String,
    val supportsAnc: Boolean = false,
    val supportsAdaptive: Boolean = false,
    val supportsGameMode: Boolean = false,
) {
    OPPO_ONEPLUS(
        label = "OPPO / 一加 / 真我",
        subtitle = "Enco / OnePlus / realme / Technics · 降噪/低延迟/三路电量",
        supportsAnc = true,
        supportsAdaptive = true,
        supportsGameMode = true,
    ),
    XIAOMI_REDMI(
        label = "小米 / Redmi Buds",
        subtitle = "Xiaomi / Redmi Buds 3~8 · 降噪/通透/电量",
        supportsAnc = true,
    ),
    HUAWEI_FREEBUDS(
        label = "华为 / 荣耀 FreeBuds",
        subtitle = "FreeBuds / FreeLace / Honor · 降噪/透传/佩戴检测/电量",
        supportsAnc = true,
    ),
    SAMSUNG_BUDS(
        label = "三星 Galaxy Buds",
        subtitle = "Buds+ / 2 / FE / 3 / 3 Pro / 4 / 4 Pro · 降噪/自适应/EQ",
        supportsAnc = true,
        supportsAdaptive = true,
    ),
    SONY_MDR(
        label = "索尼 WH / WF / ULT",
        subtitle = "XM3~XM6 / LinkBuds / CH720N · 降噪/20级环境声/人声",
        supportsAnc = true,
    ),
    ANKER_SOUNDCORE(
        label = "安克声阔 Soundcore",
        subtitle = "Liberty / Space / Life Q/P · 降噪/通透/电量",
        supportsAnc = true,
    ),
    NOTHING_CMF(
        label = "Nothing / CMF",
        subtitle = "Nothing Ear / CMF Buds · 四档降噪/低延迟/电量",
        supportsAnc = true,
        supportsAdaptive = true,
        supportsGameMode = true,
    ),
    BOSE_BMAP(
        label = "Bose QuietComfort",
        subtitle = "QC35 / QC45 / QC Ultra / NC700 · 降噪/通透/电量",
        supportsAnc = true,
    ),
    VIVO_TWS(
        label = "vivo / iQOO TWS",
        subtitle = "TWS 4 / 4 Hi-Fi / 3e / Air3 Pro / 5 · 降噪/电量/低延迟",
        supportsAnc = true,
        supportsGameMode = true,
    ),
    QUALCOMM_GAIA(
        label = "高通 GAIA 通用协议",
        subtitle = "漫步者/水月雨/森海塞尔/万魔/泥炭/倍思/绿联/EarFun",
        supportsAnc = true,
    ),
    APPLE_AIRPODS(
        label = "苹果 AirPods / Beats",
        subtitle = "BLE Continuity · 实况三路电量/入耳与充电状态",
        supportsAnc = false,
    ),
    GENERIC_BT(
        label = "通用蓝牙耳机",
        subtitle = "系统电量 · 声波左右耳定位查找",
        supportsAnc = false,
    ),
}

enum class EarbudAncMode(val label: String) {
    ANC("降噪"),
    AMBIENT("通透"),
    OFF("关闭"),
    ADAPTIVE("自适应"),
}

enum class SamsungEqPreset(val code: Byte, val label: String) {
    NORMAL(0, "均衡"),
    BASS_BOOST(1, "低音"),
    SOFT(2, "柔和"),
    DYNAMIC(3, "动感"),
    CLEAR(4, "清晰"),
    TREBLE_BOOST(5, "高音"),
}

data class EarbudBatteryInfo(
    val left: Int? = null,
    val right: Int? = null,
    val caseLevel: Int? = null,
    val single: Int? = null,
    val leftCharging: Boolean = false,
    val rightCharging: Boolean = false,
    val caseCharging: Boolean = false,
    val leftInEar: Boolean? = null,
    val rightInEar: Boolean? = null,
)

internal object EarbudBrandDetector {
    fun detect(deviceName: String?, uuids: List<UUID> = emptyList()): EarbudBrand {
        val uuidStrings = uuids.map { it.toString().lowercase() }
        // 1. Exact Vendor UUID detection (immune to renamed earbuds!)
        if (uuids.any { it == SamsungBudsCodec.UUID_GEARMANAGER } ||
            uuidStrings.any { it.startsWith(SamsungBudsCodec.UUID_MODEL_ID_PREFIX) }
        ) return EarbudBrand.SAMSUNG_BUDS
        if (uuids.any { it == SonyMdrCodec.UUID_V2 || it == SonyMdrCodec.UUID_V1 }) return EarbudBrand.SONY_MDR
        if (uuids.any { it == OppoOnePlusCodec.UUID_OPO_PRIMARY }) return EarbudBrand.OPPO_ONEPLUS
        if (uuids.any { it == NothingEarCodec.UUID_NT_LINK }) return EarbudBrand.NOTHING_CMF
        if (uuidStrings.any { it.startsWith(SoundcoreCodec.UUID_VENDOR_PREFIX) }) return EarbudBrand.ANKER_SOUNDCORE
        if (uuids.any { it == XiaomiBudsCodec.UUID_MIUI_FD2D || it == XiaomiBudsCodec.UUID_REDMI_ALT }) return EarbudBrand.XIAOMI_REDMI
        if (uuids.any { it == HuaweiFreeBudsCodec.UUID_HUAWEI_HILINK }) return EarbudBrand.HUAWEI_FREEBUDS
        if (uuids.any { it == VivoTwsCodec.UUID_VIVO_GAIA }) return EarbudBrand.VIVO_TWS

        // 2. Comprehensive model & brand name matching
        val n = deviceName.orEmpty().lowercase()
        return when {
            "oppo" in n || "enco" in n || "oneplus" in n || "nord buds" in n || "realme buds" in n || "technics" in n || "eah-az" in n ->
                EarbudBrand.OPPO_ONEPLUS
            "redmi buds" in n || "xiaomi buds" in n || "mi buds" in n || "flipbuds" in n || "mi true wireless" in n || "airdots" in n || "小米" in n || "红米" in n ->
                EarbudBrand.XIAOMI_REDMI
            "freebuds" in n || "freelace" in n || "freeclip" in n || "honor earbuds" in n || "honor choice" in n || "huawei" in n || "华为" in n || "荣耀" in n ->
                EarbudBrand.HUAWEI_FREEBUDS
            "nothing" in n || "ear (" in n || "ear (a)" in n || "ear (1)" in n || "ear (2)" in n || "ear (3)" in n || "cmf buds" in n || "cmf neckband" in n ->
                EarbudBrand.NOTHING_CMF
            "soundcore" in n || "liberty 4" in n || "liberty 5" in n || "liberty air" in n || "space a40" in n || "space q45" in n || "life q30" in n || "life q35" in n || "life p3" in n || "p40i" in n || "r50i" in n || "anker" in n ->
                EarbudBrand.ANKER_SOUNDCORE
            "wh-1000" in n || "wf-1000" in n || "wh-ch" in n || "wf-c" in n || "linkbuds" in n || "ult wear" in n || "sony" in n || "mdr-" in n ->
                EarbudBrand.SONY_MDR
            "bose" in n || "quietcomfort" in n || "qc35" in n || "qc45" in n || "qc ultra" in n || "nc 700" in n || "nc700" in n ->
                EarbudBrand.BOSE_BMAP
            "vivo tws" in n || "iqoo tws" in n || "tws 4" in n || "tws4" in n || "tws 3e" in n || "tws air" in n || "tws 5" in n ->
                EarbudBrand.VIVO_TWS
            "edifier" in n || "漫步者" in n || "neobuds" in n || "lollipods" in n || "w820nb" in n ||
                "moondrop" in n || "水月雨" in n || "space travel" in n || "sennheiser" in n || "momentum" in n ||
                "1more" in n || "万魔" in n || "soundpeats" in n || "泥炭" in n || "baseus" in n || "倍思" in n ||
                "ugreen" in n || "绿联" in n || "earfun" in n || "haylou" in n || "qcy" in n || "fiil" in n ->
                EarbudBrand.QUALCOMM_GAIA
            "galaxy buds" in n || "buds2" in n || "buds 2" in n || "buds3" in n || "buds 3" in n || "buds4" in n || "buds 4" in n || "buds pro" in n || "buds fe" in n || "buds live" in n || "buds+" in n || "buds core" in n || "sm-r630" in n || "sm-r640" in n || "sm-r530" in n || "sm-r540" in n || "sm-r510" in n || "sm-r400" in n || "samsung" in n ->
                EarbudBrand.SAMSUNG_BUDS
            "airpods" in n || "beats" in n || "powerbeats" in n ->
                EarbudBrand.APPLE_AIRPODS
            uuids.any { it == QualcommGaiaCodec.UUID_GAIA_LEGACY } ->
                EarbudBrand.QUALCOMM_GAIA
            else -> EarbudBrand.GENERIC_BT
        }
    }
}

/**
 * Standard CRC-16/XMODEM (poly 0x1021, init 0x0000, no reflection).
 * Used by Samsung Galaxy Buds RFCOMM and Huawei FreeBuds SPP protocols.
 */
internal object Crc16Xmodem {
    fun compute(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0x0000
        for (i in offset until (offset + length)) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc and 0xFFFF
    }
}

/**
 * CRC-16/ARC (Modbus/Nothing variant: init 0xFFFF, reflected poly 0xA001, no final XOR).
 * Used by Nothing Ear / CMF Buds RFCOMM protocol.
 */
internal object Crc16ArcModbus {
    fun compute(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        for (i in offset until (offset + length)) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 1) != 0) {
                    (crc ushr 1) xor 0xA001
                } else {
                    crc ushr 1
                }
            }
        }
        return crc and 0xFFFF
    }
}

// ---------------------------------------------------------------------------
// 1. Samsung Galaxy Buds RFCOMM Protocol (reference: ThePBone/GalaxyBudsClient)
// Supports both modern Buds Pro/2/2 Pro/FE/3 (SOM=0xFD) and legacy Buds+/Live (SOM=0xFE)
// ---------------------------------------------------------------------------
internal data class SamsungFrame(val msgId: Int, val payload: ByteArray)

enum class SamsungModelFamily(val label: String) {
    LEGACY_2019("Buds (2019)"),
    BUDS_PLUS_LIVE_PRO("Buds+ / Live / Pro"),
    BUDS2_SERIES("Buds2 / 2 Pro / FE"),
    BUDS3_SERIES("Buds3 / 3 Pro / 3 FE"),
    BUDS4_SERIES("Buds4 / 4 Pro"),
}

internal data class SamsungStatusSnapshot(
    val battery: EarbudBatteryInfo? = null,
    val ancMode: EarbudAncMode? = null,
    val eqPreset: SamsungEqPreset? = null,
    val wearPause: Boolean? = null,
    val spatialAudio: Boolean? = null,
    val adaptiveVolume: Boolean? = null,
    val sirenDetect: Boolean? = null,
)

internal object SamsungBudsCodec {
    val UUID_GEARMANAGER: UUID = UUID.fromString("2e73a4ad-332d-41fc-90e2-16bef06523f2")
    val UUID_LEGACY_SPP: UUID = UUID.fromString("00001102-0000-1000-8000-00805f9b34fd")
    val UUID_SPP_FALLBACK: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    const val UUID_MODEL_ID_PREFIX = "d908aab5-7a90-4cbe-8641-86a553db"

    const val SOM: Byte = 0xFD.toByte()
    const val SOM_LEGACY: Byte = 0xFE.toByte()
    const val EOM: Byte = 0xDD.toByte()

    const val MSG_UNIVERSAL_ACK = 0x42          // 66
    const val MSG_SET_EXTRA_CLEAR_CALL = 0x48   // 72
    const val MSG_STATUS_UPDATED = 0x60         // 96
    const val MSG_EXTENDED_STATUS_UPDATED = 0x61 // 97
    const val MSG_VERSION_INFO = 0x63           // 99
    const val MSG_LONG_VERSION = 0x68           // 104
    const val MSG_PAUSE_WHEN_TAKEN_OUT = 0x6C   // 108
    const val MSG_NOISE_CONTROL_UPDATE = 0x77   // 119
    const val MSG_SET_NOISE_CONTROL = 0x78      // 120 (fixed from 0x79!)
    const val MSG_SET_SPATIAL_AUDIO = 0x7C      // 124
    const val MSG_SET_AMBIENT_LEGACY = 0x80     // 128 (Buds / Buds+)
    const val MSG_SET_EQUALIZER = 0x86          // 134
    const val MSG_MANAGER_INFO = 0x88           // 136 (handshake)
    const val MSG_SET_CUSTOM_EQUALIZER = 0x89   // 137 (9-band custom EQ for Buds3/4)
    const val MSG_SET_NOISE_REDUCTION_LEGACY = 0x98 // 152 (Buds Live)
    const val MSG_FIND_MY_EARBUDS_START = 0xA0  // 160
    const val MSG_FIND_MY_EARBUDS_STOP = 0xA1   // 161
    const val MSG_FIND_MY_EARBUDS_WEARING_START = 0xA6 // 166
    const val MSG_SET_ADAPTIVE_VOLUME = 0xD9    // 217 (Buds3/4)
    const val MSG_SET_SIREN_DETECT = 0xDE       // 222 (Buds3/4)

    fun detectFamily(deviceName: String?, uuids: List<UUID> = emptyList()): SamsungModelFamily {
        val n = deviceName.orEmpty().lowercase()
        return when {
            "buds4" in n || "buds 4" in n || "sm-r640" in n || "sm-r540" in n || "sm-r545" in n ->
                SamsungModelFamily.BUDS4_SERIES
            "buds3" in n || "buds 3" in n || "sm-r630" in n || "sm-r530" in n ->
                SamsungModelFamily.BUDS3_SERIES
            "buds2" in n || "buds 2" in n || "buds fe" in n || "buds core" in n || "sm-r510" in n || "sm-r400" in n || "sm-r177" in n ->
                SamsungModelFamily.BUDS2_SERIES
            "buds+" in n || "buds plus" in n || "buds live" in n || "buds pro" in n || "sm-r175" in n || "sm-r180" in n || "sm-r190" in n ->
                SamsungModelFamily.BUDS_PLUS_LIVE_PRO
            uuids.any { it == UUID_GEARMANAGER } -> SamsungModelFamily.BUDS3_SERIES
            uuids.any { it == UUID_LEGACY_SPP } -> SamsungModelFamily.LEGACY_2019
            else -> SamsungModelFamily.BUDS2_SERIES
        }
    }

    fun encodeFrame(msgId: Int, payload: ByteArray = ByteArray(0), som: Byte = SOM): ByteArray {
        val body = ByteArray(1 + payload.size)
        body[0] = (msgId and 0xFF).toByte()
        payload.copyInto(body, destinationOffset = 1)

        val crc = Crc16Xmodem.compute(body)
        val totalLen = body.size + 2
        val out = ByteArray(1 + 2 + body.size + 2 + 1)
        out[0] = som
        out[1] = (totalLen and 0xFF).toByte()
        out[2] = ((totalLen shr 8) and 0x03).toByte()
        body.copyInto(out, destinationOffset = 3)
        val crcOffset = 3 + body.size
        out[crcOffset] = (crc and 0xFF).toByte()
        out[crcOffset + 1] = ((crc shr 8) and 0xFF).toByte()
        out[crcOffset + 2] = EOM
        return out
    }

    fun buildManagerInfo(isSamsungPhone: Boolean = false, sdkInt: Int = 34): ByteArray =
        encodeFrame(
            MSG_MANAGER_INFO,
            byteArrayOf(
                0x01,
                if (isSamsungPhone) 0x01 else 0x02,
                sdkInt.coerceIn(21, 127).toByte(),
            ),
        )

    fun buildRequestVersion(family: SamsungModelFamily): ByteArray =
        encodeFrame(
            if (family == SamsungModelFamily.BUDS3_SERIES || family == SamsungModelFamily.BUDS4_SERIES) {
                MSG_LONG_VERSION
            } else {
                MSG_VERSION_INFO
            },
        )

    fun buildSetNoiseControl(mode: EarbudAncMode): ByteArray {
        val code: Byte = when (mode) {
            EarbudAncMode.OFF -> 0
            EarbudAncMode.ANC -> 1
            EarbudAncMode.AMBIENT -> 2
            EarbudAncMode.ADAPTIVE -> 3
        }
        return encodeFrame(MSG_SET_NOISE_CONTROL, byteArrayOf(code))
    }

    fun buildSetNoiseControlLegacy(mode: EarbudAncMode): List<ByteArray> = when (mode) {
        EarbudAncMode.ANC -> listOf(
            encodeFrame(MSG_SET_AMBIENT_LEGACY, byteArrayOf(0), SOM_LEGACY),
            encodeFrame(MSG_SET_NOISE_REDUCTION_LEGACY, byteArrayOf(1), SOM_LEGACY),
        )
        EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> listOf(
            encodeFrame(MSG_SET_NOISE_REDUCTION_LEGACY, byteArrayOf(0), SOM_LEGACY),
            encodeFrame(MSG_SET_AMBIENT_LEGACY, byteArrayOf(1), SOM_LEGACY),
        )
        EarbudAncMode.OFF -> listOf(
            encodeFrame(MSG_SET_NOISE_REDUCTION_LEGACY, byteArrayOf(0), SOM_LEGACY),
            encodeFrame(MSG_SET_AMBIENT_LEGACY, byteArrayOf(0), SOM_LEGACY),
        )
    }

    fun buildSetEqualizer(preset: SamsungEqPreset): ByteArray =
        encodeFrame(MSG_SET_EQUALIZER, byteArrayOf(preset.code))

    fun buildSetCustomEqualizer(bands9: List<Int>): ByteArray {
        val payload = ByteArray(10)
        payload[0] = 0x09
        for (i in 0 until 9) {
            payload[1 + i] = bands9.getOrElse(i) { 0 }.coerceIn(-10, 10).toByte()
        }
        return encodeFrame(MSG_SET_CUSTOM_EQUALIZER, payload)
    }

    fun buildSetAdaptiveVolume(enabled: Boolean): ByteArray =
        encodeFrame(MSG_SET_ADAPTIVE_VOLUME, byteArrayOf(if (enabled) 1 else 0))

    fun buildSetSirenDetect(enabled: Boolean): ByteArray =
        encodeFrame(MSG_SET_SIREN_DETECT, byteArrayOf(if (enabled) 1 else 0))

    fun buildSetWearPause(enabled: Boolean): ByteArray =
        encodeFrame(MSG_PAUSE_WHEN_TAKEN_OUT, byteArrayOf(if (enabled) 1 else 0))

    fun buildSetSpatialAudio(
        enabled: Boolean,
        headTracking: Boolean = false,
        family: SamsungModelFamily = SamsungModelFamily.BUDS3_SERIES,
    ): ByteArray {
        // Buds4 / H1 uses 2-byte [enabled, headTracking]; Buds3 / Buds3 Pro (paranmgr) & Buds2 Pro use 1-byte [enabled]
        val payload = if (family == SamsungModelFamily.BUDS4_SERIES) {
            byteArrayOf(if (enabled) 1 else 0, if (enabled && headTracking) 1 else 0)
        } else {
            byteArrayOf(if (enabled) 1 else 0)
        }
        return encodeFrame(MSG_SET_SPATIAL_AUDIO, payload)
    }

    fun buildFindMyEarbuds(start: Boolean, allowWhileWearing: Boolean = false): ByteArray =
        encodeFrame(
            when {
                !start -> MSG_FIND_MY_EARBUDS_STOP
                allowWhileWearing -> MSG_FIND_MY_EARBUDS_WEARING_START
                else -> MSG_FIND_MY_EARBUDS_START
            },
        )

    fun parseFrames(buffer: ByteArray): Pair<List<SamsungFrame>, ByteArray> {
        val frames = mutableListOf<SamsungFrame>()
        var pos = 0
        while (pos < buffer.size) {
            if (buffer[pos] != SOM && buffer[pos] != SOM_LEGACY) {
                pos++
                continue
            }
            if (pos + 4 > buffer.size) break
            val header = (buffer[pos + 1].toInt() and 0xFF) or ((buffer[pos + 2].toInt() and 0xFF) shl 8)
            val dataLen = header and 0x03FF
            if (dataLen < 3) {
                pos++
                continue
            }
            val frameTotal = 3 + dataLen + 1
            if (pos + frameTotal > buffer.size) break
            if (buffer[pos + frameTotal - 1] != EOM) {
                pos++
                continue
            }
            val bodyLen = dataLen - 2
            val msgId = buffer[pos + 3].toInt() and 0xFF
            val payload = if (bodyLen > 1) buffer.copyOfRange(pos + 4, pos + 3 + bodyLen) else ByteArray(0)
            val expectedCrc = Crc16Xmodem.compute(buffer, pos + 3, bodyLen)
            val actualCrc = (buffer[pos + 3 + bodyLen].toInt() and 0xFF) or
                ((buffer[pos + 3 + bodyLen + 1].toInt() and 0xFF) shl 8)
            if (expectedCrc == actualCrc) {
                frames += SamsungFrame(msgId, payload)
                pos += frameTotal
            } else {
                pos++
            }
        }
        val remainder = if (pos < buffer.size) buffer.copyOfRange(pos, buffer.size) else ByteArray(0)
        return frames to remainder
    }

    private fun decodeAncCode(code: Int): EarbudAncMode? = when (code) {
        0 -> EarbudAncMode.OFF
        1 -> EarbudAncMode.ANC
        2 -> EarbudAncMode.AMBIENT
        3 -> EarbudAncMode.ADAPTIVE
        else -> null
    }

    private fun decodeEqCode(code: Int): SamsungEqPreset? = when (code) {
        0 -> SamsungEqPreset.NORMAL
        1, 6 -> SamsungEqPreset.BASS_BOOST
        2, 7 -> SamsungEqPreset.SOFT
        3, 8 -> SamsungEqPreset.DYNAMIC
        4, 9 -> SamsungEqPreset.CLEAR
        5, 10 -> SamsungEqPreset.TREBLE_BOOST
        else -> null
    }

    fun parseLongVersion(frame: SamsungFrame): String? {
        if (frame.msgId != MSG_LONG_VERSION || frame.payload.size < 22) return null
        val leftSw = frame.payload.copyOfRange(2, minOf(22, frame.payload.size))
            .takeWhile { it != 0.toByte() }
            .toByteArray()
            .toString(Charsets.US_ASCII)
            .trim()
        return leftSw.takeIf { it.isNotBlank() }
    }

    fun parseStatusSnapshot(frame: SamsungFrame, family: SamsungModelFamily): SamsungStatusSnapshot? {
        val p = frame.payload
        return when (frame.msgId) {
            MSG_STATUS_UPDATED -> {
                if (p.size < 7) return null
                // Official SPP layout (GalaxyBudsClient StatusUpdateDecoder):
                // [0]=Rev, [1]=BatL, [2]=BatR, [3]=IsCoupled, [4]=MainConn, [5]=Placement (hi=L, lo=R), [6]=BatCase, [7]=Charging
                val l = (p[1].toInt() and 0xFF).takeIf { it in 1..100 }
                val r = (p[2].toInt() and 0xFF).takeIf { it in 1..100 }
                val c = (p[6].toInt() and 0xFF).takeIf { it in 1..100 }
                val placement = p.getOrNull(5)?.toInt()?.and(0xFF) ?: 0
                val leftPlacement = (placement shr 4) and 0x0F
                val rightPlacement = placement and 0x0F
                val chargingByte = p.getOrNull(7)?.toInt()?.and(0xFF) ?: 0
                val leftCharging = p.size > 7 && (chargingByte and 0x10) != 0
                val rightCharging = p.size > 7 && (chargingByte and 0x04) != 0
                val caseCharging = p.size > 7 && (chargingByte and 0x01) != 0
                val leftInEar = if (p.size > 5 && leftPlacement != 0) (!leftCharging && leftPlacement == 1) else if (p.size > 5) false else null
                val rightInEar = if (p.size > 5 && rightPlacement != 0) (!rightCharging && rightPlacement == 1) else if (p.size > 5) false else null
                SamsungStatusSnapshot(
                    battery = EarbudBatteryInfo(
                        left = l,
                        right = r,
                        caseLevel = c,
                        leftCharging = leftCharging,
                        rightCharging = rightCharging,
                        caseCharging = caseCharging,
                        leftInEar = leftInEar,
                        rightInEar = rightInEar,
                    ),
                )
            }
            MSG_EXTENDED_STATUS_UPDATED -> {
                if (p.size < 8) return null
                // Official SPP layout (GalaxyBudsClient ExtendedStatusUpdateDecoder):
                // [0]=Rev, [1]=EarType, [2]=BatL, [3]=BatR, [4]=IsCoupled, [5]=MainConn, [6]=Placement, [7]=BatCase,
                // [9]=EqMode, [12]=NoiseControlMode, [35]=SpatialAudio
                val l = (p[2].toInt() and 0xFF).takeIf { it in 1..100 }
                val r = (p[3].toInt() and 0xFF).takeIf { it in 1..100 }
                val c = (p[7].toInt() and 0xFF).takeIf { it in 1..100 }
                val placement = p.getOrNull(6)?.toInt()?.and(0xFF) ?: 0
                val leftPlacement = (placement shr 4) and 0x0F
                val rightPlacement = placement and 0x0F
                val chargingByte = when (family) {
                    SamsungModelFamily.BUDS4_SERIES -> p.getOrNull(43)?.toInt()?.and(0xFF) ?: 0
                    SamsungModelFamily.BUDS3_SERIES -> p.getOrNull(42)?.toInt()?.and(0xFF) ?: 0
                    else -> p.getOrNull(42)?.toInt()?.and(0xFF) ?: 0
                }
                val leftCharging = (chargingByte and 0x10) != 0
                val rightCharging = (chargingByte and 0x04) != 0
                val caseCharging = (chargingByte and 0x01) != 0
                val leftInEar = if (p.size > 6) (!leftCharging && leftPlacement == 1) else null
                val rightInEar = if (p.size > 6) (!rightCharging && rightPlacement == 1) else null
                val eqCode = p.getOrNull(9)?.toInt()?.and(0xFF)
                val ancCode = p.getOrNull(12)?.toInt()?.and(0xFF)
                val spatialAudio = p.getOrNull(35)?.let { (it.toInt() and 0xFF) == 1 }
                val wearPause = when (family) {
                    SamsungModelFamily.BUDS4_SERIES -> p.getOrNull(46)?.let { (it.toInt() and 0xFF) == 1 }
                    SamsungModelFamily.BUDS3_SERIES -> p.getOrNull(45)?.let { (it.toInt() and 0xFF) == 1 }
                    else -> null
                }
                val adaptiveVol = when (family) {
                    SamsungModelFamily.BUDS4_SERIES -> p.getOrNull(50)?.let { (it.toInt() and 0xFF) == 1 }
                    SamsungModelFamily.BUDS3_SERIES -> p.getOrNull(49)?.let { (it.toInt() and 0xFF) == 1 }
                    else -> null
                }
                val sirenDetect = when (family) {
                    SamsungModelFamily.BUDS4_SERIES -> p.getOrNull(52)?.let { (it.toInt() and 0xFF) == 1 }
                    SamsungModelFamily.BUDS3_SERIES -> p.getOrNull(53)?.let { (it.toInt() and 0xFF) == 1 }
                    else -> null
                }
                SamsungStatusSnapshot(
                    battery = EarbudBatteryInfo(
                        left = l,
                        right = r,
                        caseLevel = c,
                        leftCharging = leftCharging,
                        rightCharging = rightCharging,
                        caseCharging = caseCharging,
                        leftInEar = leftInEar,
                        rightInEar = rightInEar,
                    ),
                    ancMode = ancCode?.let(::decodeAncCode),
                    eqPreset = eqCode?.let(::decodeEqCode),
                    wearPause = wearPause,
                    spatialAudio = spatialAudio,
                    adaptiveVolume = adaptiveVol,
                    sirenDetect = sirenDetect,
                )
            }
            MSG_NOISE_CONTROL_UPDATE -> {
                val anc = p.getOrNull(0)?.toInt()?.and(0xFF)?.let(::decodeAncCode) ?: return null
                SamsungStatusSnapshot(ancMode = anc)
            }
            MSG_UNIVERSAL_ACK -> {
                if (p.size < 2) return null
                val targetId = p[0].toInt() and 0xFF
                val value = p[1].toInt() and 0xFF
                when (targetId) {
                    MSG_SET_NOISE_CONTROL -> SamsungStatusSnapshot(ancMode = decodeAncCode(value))
                    MSG_SET_EQUALIZER -> SamsungStatusSnapshot(eqPreset = decodeEqCode(value))
                    MSG_PAUSE_WHEN_TAKEN_OUT -> SamsungStatusSnapshot(wearPause = value == 1)
                    MSG_SET_SPATIAL_AUDIO -> SamsungStatusSnapshot(spatialAudio = value == 1)
                    MSG_SET_ADAPTIVE_VOLUME -> SamsungStatusSnapshot(adaptiveVolume = value == 1)
                    MSG_SET_SIREN_DETECT -> SamsungStatusSnapshot(sirenDetect = value == 1)
                    else -> null
                }
            }
            else -> null
        }
    }

    fun parseBatteryFromFrame(frame: SamsungFrame): EarbudBatteryInfo? =
        parseStatusSnapshot(frame, SamsungModelFamily.BUDS2_SERIES)?.battery
}

// ---------------------------------------------------------------------------
// 2. Huawei / Honor FreeBuds SPP Protocol (reference: melianmiko/OpenFreebuds)
// Frame: 0x5A | dataLen(2B BE = tlvLen + 3) | 0x00 | cmdId(2B) | TLVs | CRC16-XMODEM(2B BE)
// ---------------------------------------------------------------------------
internal data class HuaweiPacket(
    val cmdHi: Int,
    val cmdLo: Int,
    val params: Map<Int, ByteArray>,
) {
    val cmdId: Int get() = ((cmdHi and 0xFF) shl 8) or (cmdLo and 0xFF)
}

internal object HuaweiFreeBudsCodec {
    val UUID_HUAWEI_HILINK: UUID = UUID.fromString("f8620674-a1ed-41ab-a8b9-de9ad655729d")
    val UUID_SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    const val FALLBACK_RFCOMM_CHANNEL = 16
    const val MAGIC: Byte = 0x5A

    const val CMD_GET_BATTERY = 0x0108
    const val CMD_BATTERY_NOTIFY = 0x0127
    const val CMD_IN_EAR_OR_ANC_NOTIFY = 0x2B03
    const val CMD_SET_ANC = 0x2B04
    const val CMD_GET_ANC = 0x2B2A
    const val CMD_SET_AUTO_PAUSE = 0x2B10
    const val CMD_GET_AUTO_PAUSE = 0x2B11

    fun encodePacket(cmdHi: Int, cmdLo: Int, params: List<Pair<Int, ByteArray>> = emptyList()): ByteArray {
        val tlvOut = ByteArrayOutputStream()
        for ((type, value) in params) {
            tlvOut.write(type and 0xFF)
            tlvOut.write(value.size and 0xFF)
            tlvOut.write(value)
        }
        val tlvBytes = tlvOut.toByteArray()
        val dataLen = tlvBytes.size + 3

        val headerAndBody = ByteArray(6 + tlvBytes.size)
        headerAndBody[0] = MAGIC
        headerAndBody[1] = ((dataLen shr 8) and 0xFF).toByte()
        headerAndBody[2] = (dataLen and 0xFF).toByte()
        headerAndBody[3] = 0x00
        headerAndBody[4] = (cmdHi and 0xFF).toByte()
        headerAndBody[5] = (cmdLo and 0xFF).toByte()
        tlvBytes.copyInto(headerAndBody, destinationOffset = 6)

        val crc = Crc16Xmodem.compute(headerAndBody)
        val out = ByteArray(headerAndBody.size + 2)
        headerAndBody.copyInto(out)
        out[headerAndBody.size] = ((crc shr 8) and 0xFF).toByte()
        out[headerAndBody.size + 1] = (crc and 0xFF).toByte()
        return out
    }

    fun buildGetBattery(): ByteArray = encodePacket(0x01, 0x08)
    fun buildGetAncMode(): ByteArray = encodePacket(0x2B, 0x2A, listOf(1 to ByteArray(0)))
    fun buildGetAutoPause(): ByteArray = encodePacket(0x2B, 0x11)

    /** FreeBuds 4i / 4 / SE single-byte ANC mode packet */
    fun buildSetAncMode(mode: EarbudAncMode): ByteArray {
        val code: Byte = when (mode) {
            EarbudAncMode.OFF -> 0
            EarbudAncMode.ANC -> 1
            EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> 2
        }
        return encodePacket(0x2B, 0x04, listOf(1 to byteArrayOf(code)))
    }

    /** FreeBuds Pro / Pro 2 / Pro 3 / 5i / 6i / FreeLace Pro 2-byte [mode, level] ANC packet */
    fun buildSetAncModeTwoByte(mode: EarbudAncMode): ByteArray {
        val bytes = when (mode) {
            EarbudAncMode.OFF -> byteArrayOf(0x00, 0x00)
            EarbudAncMode.ANC -> byteArrayOf(0x01, 0xFF.toByte())
            EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> byteArrayOf(0x02, 0x00)
        }
        return encodePacket(0x2B, 0x04, listOf(1 to bytes))
    }

    fun buildSetAutoPause(enabled: Boolean): ByteArray =
        encodePacket(0x2B, 0x10, listOf(1 to byteArrayOf(if (enabled) 1 else 0)))

    fun parsePackets(buffer: ByteArray): Pair<List<HuaweiPacket>, ByteArray> {
        val packets = mutableListOf<HuaweiPacket>()
        var pos = 0
        while (pos < buffer.size) {
            if (buffer[pos] != MAGIC) {
                pos++
                continue
            }
            if (pos + 8 > buffer.size) break
            val dataLen = ((buffer[pos + 1].toInt() and 0xFF) shl 8) or (buffer[pos + 2].toInt() and 0xFF)
            if (dataLen < 3 || dataLen > 2048) {
                pos++
                continue
            }
            val totalLen = 3 + dataLen + 2
            if (pos + totalLen > buffer.size) break
            val expectedCrc = Crc16Xmodem.compute(buffer, pos, 3 + dataLen)
            val actualCrc = ((buffer[pos + 3 + dataLen].toInt() and 0xFF) shl 8) or
                (buffer[pos + 3 + dataLen + 1].toInt() and 0xFF)
            if (expectedCrc != actualCrc) {
                pos++
                continue
            }
            val cmdHi = buffer[pos + 4].toInt() and 0xFF
            val cmdLo = buffer[pos + 5].toInt() and 0xFF
            val params = mutableMapOf<Int, ByteArray>()
            var p = pos + 6
            val tlvEnd = pos + 3 + dataLen
            while (p + 2 <= tlvEnd) {
                val t = buffer[p].toInt() and 0xFF
                val l = buffer[p + 1].toInt() and 0xFF
                p += 2
                if (p + l > tlvEnd) break
                params[t] = buffer.copyOfRange(p, p + l)
                p += l
            }
            packets += HuaweiPacket(cmdHi, cmdLo, params)
            pos += totalLen
        }
        val remainder = if (pos < buffer.size) buffer.copyOfRange(pos, buffer.size) else ByteArray(0)
        return packets to remainder
    }

    fun parseBattery(pkt: HuaweiPacket): EarbudBatteryInfo? {
        if (pkt.cmdId != CMD_GET_BATTERY && pkt.cmdId != CMD_BATTERY_NOTIFY) return null
        val levels = pkt.params[2] ?: return null
        if (levels.size >= 3) {
            val charging = pkt.params[3]
            val l = (levels[0].toInt() and 0xFF).takeIf { it in 1..100 }
            val r = (levels[1].toInt() and 0xFF).takeIf { it in 1..100 }
            val c = (levels[2].toInt() and 0xFF).takeIf { it in 1..100 }
            return EarbudBatteryInfo(
                left = l,
                right = r,
                caseLevel = c,
                leftCharging = charging != null && charging.size >= 3 && charging[0].toInt() == 1,
                rightCharging = charging != null && charging.size >= 3 && charging[1].toInt() == 1,
                caseCharging = charging != null && charging.size >= 3 && charging[2].toInt() == 1,
            )
        }
        if (levels.size == 1) {
            val single = (levels[0].toInt() and 0xFF).takeIf { it in 1..100 }
            val chg = pkt.params[3]?.firstOrNull()?.toInt() == 1
            return EarbudBatteryInfo(single = single, leftCharging = chg)
        }
        return null
    }

    fun parseAncMode(pkt: HuaweiPacket): EarbudAncMode? {
        if (pkt.cmdId != CMD_GET_ANC && pkt.cmdId != CMD_IN_EAR_OR_ANC_NOTIFY) return null
        val p1 = pkt.params[1] ?: return null
        if (p1.isEmpty()) return null
        val code = if (p1.size >= 2) p1[1].toInt() and 0xFF else p1[0].toInt() and 0xFF
        return when (code) {
            0 -> EarbudAncMode.OFF
            1 -> EarbudAncMode.ANC
            2 -> EarbudAncMode.AMBIENT
            else -> null
        }
    }
}

// ---------------------------------------------------------------------------
// 3. Sony MDR v1/v2 RFCOMM Protocol (reference: Plutoberth/SonyHeadphonesClient)
// Frame: 0x3E | ESCAPE( type(1) | seq(1) | len(4 BE) | payload(N) | checksum(1) ) | 0x3C
// ---------------------------------------------------------------------------
internal data class SonyMdrFrame(
    val dataType: Int,
    val seq: Int,
    val payload: ByteArray,
)

internal data class SonyNcAsmState(
    val mode: EarbudAncMode,
    val ambientLevel: Int,
    val voiceFocus: Boolean,
)

internal object SonyMdrCodec {
    val UUID_V2: UUID = UUID.fromString("956c7b26-d49a-4ba8-b03f-b17d393cb6e2")
    val UUID_V1: UUID = UUID.fromString("96cc203e-5068-46ad-b32d-e316f5e069ba")

    const val START_MARKER: Byte = 0x3E
    const val END_MARKER: Byte = 0x3C
    const val ESCAPE_BYTE: Byte = 0x3D

    const val TYPE_DATA_MDR = 0x0C
    const val TYPE_DATA_MDR_V2 = 0x0E
    const val TYPE_ACK = 0x01

    fun encodeFrame(dataType: Int, seq: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val inner = ByteArray(1 + 1 + 4 + payload.size + 1)
        inner[0] = (dataType and 0xFF).toByte()
        inner[1] = (seq and 0xFF).toByte()
        val len = payload.size
        inner[2] = ((len shr 24) and 0xFF).toByte()
        inner[3] = ((len shr 16) and 0xFF).toByte()
        inner[4] = ((len shr 8) and 0xFF).toByte()
        inner[5] = (len and 0xFF).toByte()
        payload.copyInto(inner, destinationOffset = 6)

        var sum = 0
        for (i in 0 until inner.size - 1) {
            sum += inner[i].toInt() and 0xFF
        }
        inner[inner.size - 1] = (sum and 0xFF).toByte()

        val out = ByteArrayOutputStream(inner.size + 8)
        out.write(START_MARKER.toInt())
        for (b in inner) {
            if (b == END_MARKER || b == ESCAPE_BYTE || b == START_MARKER) {
                out.write(ESCAPE_BYTE.toInt())
                out.write(((b.toInt() and 0xFF) - 0x10) and 0xFF)
            } else {
                out.write(b.toInt() and 0xFF)
            }
        }
        out.write(END_MARKER.toInt())
        return out.toByteArray()
    }

    fun buildAck(rxSeq: Int): ByteArray = encodeFrame(TYPE_ACK, 1 - (rxSeq and 1))

    fun buildGetNcAsm(seq: Int): ByteArray =
        encodeFrame(TYPE_DATA_MDR, seq and 1, byteArrayOf(0x66, 0x17))

    fun buildSetNcAsm(
        seq: Int,
        mode: EarbudAncMode,
        ambientLevel: Int = 12,
        voiceFocus: Boolean = false,
    ): ByteArray {
        val payload = when (mode) {
            EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> byteArrayOf(
                0x68, 0x17, 0x01, 0x01, 0x01,
                if (voiceFocus) 0x01 else 0x00,
                ambientLevel.coerceIn(0, 20).toByte(),
            )
            EarbudAncMode.ANC -> byteArrayOf(0x68, 0x17, 0x01, 0x01, 0x00, 0x00, 0x00)
            EarbudAncMode.OFF -> byteArrayOf(0x68, 0x17, 0x01, 0x00, 0x00, 0x00, 0x00)
        }
        return encodeFrame(TYPE_DATA_MDR, seq and 1, payload)
    }

    /** MDR v1 fallback for WH-1000XM3 / WF-1000XM3 / WH-H900N */
    fun buildSetNcAsmV1(
        seq: Int,
        mode: EarbudAncMode,
        ambientLevel: Int = 12,
        voiceFocus: Boolean = false,
    ): ByteArray {
        val payload = when (mode) {
            EarbudAncMode.ANC -> byteArrayOf(0x68, 0x02, 0x01, 0x02, 0x01, 0x00, 0x00)
            EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> byteArrayOf(
                0x68, 0x02, 0x01, 0x00, 0x01,
                if (voiceFocus) 0x01 else 0x00,
                ambientLevel.coerceIn(0, 20).toByte(),
            )
            EarbudAncMode.OFF -> byteArrayOf(0x68, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00)
        }
        return encodeFrame(TYPE_DATA_MDR, seq and 1, payload)
    }

    fun buildGetBattery(seq: Int, dual: Boolean): ByteArray =
        encodeFrame(TYPE_DATA_MDR, seq and 1, byteArrayOf(0x10, if (dual) 0x01 else 0x00))

    fun parseFrames(buffer: ByteArray): Pair<List<SonyMdrFrame>, ByteArray> {
        val frames = mutableListOf<SonyMdrFrame>()
        var pos = 0
        while (pos < buffer.size) {
            if (buffer[pos] != START_MARKER) {
                pos++
                continue
            }
            val endIdx = (pos + 1 until buffer.size).firstOrNull { buffer[it] == END_MARKER } ?: break
            val unescaped = ByteArrayOutputStream(endIdx - pos)
            var i = pos + 1
            while (i < endIdx) {
                val b = buffer[i]
                if (b == ESCAPE_BYTE && i + 1 < endIdx) {
                    val next = ((buffer[i + 1].toInt() and 0xFF) + 0x10) and 0xFF
                    unescaped.write(next)
                    i += 2
                } else {
                    unescaped.write(b.toInt() and 0xFF)
                    i++
                }
            }
            val inner = unescaped.toByteArray()
            if (inner.size >= 7) {
                var sum = 0
                for (k in 0 until inner.size - 1) sum += inner[k].toInt() and 0xFF
                if ((sum and 0xFF) == (inner.last().toInt() and 0xFF)) {
                    val type = inner[0].toInt() and 0xFF
                    val seq = inner[1].toInt() and 0xFF
                    val len = ((inner[2].toInt() and 0xFF) shl 24) or
                        ((inner[3].toInt() and 0xFF) shl 16) or
                        ((inner[4].toInt() and 0xFF) shl 8) or
                        (inner[5].toInt() and 0xFF)
                    if (len >= 0 && 6 + len == inner.size - 1) {
                        val payload = inner.copyOfRange(6, 6 + len)
                        frames += SonyMdrFrame(type, seq, payload)
                    }
                }
            }
            pos = endIdx + 1
        }
        val remainder = if (pos < buffer.size) buffer.copyOfRange(pos, buffer.size) else ByteArray(0)
        return frames to remainder
    }

    fun parseNcAsm(frame: SonyMdrFrame): SonyNcAsmState? {
        val p = frame.payload
        if (p.size < 7) return null
        val cmd = p[0].toInt() and 0xFF
        val inquired = p[1].toInt() and 0xFF
        if ((cmd != 0x67 && cmd != 0x69) || (inquired != 0x17 && inquired != 0x02)) return null
        val enabled = (p[3].toInt() and 0xFF) != 0
        val ambient = (p[4].toInt() and 0xFF) != 0
        val voice = (p[5].toInt() and 0xFF) != 0
        val level = (p[6].toInt() and 0xFF).coerceIn(0, 20)
        val mode = when {
            !enabled -> EarbudAncMode.OFF
            ambient -> EarbudAncMode.AMBIENT
            else -> EarbudAncMode.ANC
        }
        return SonyNcAsmState(mode = mode, ambientLevel = level, voiceFocus = voice)
    }

    fun parseBattery(frame: SonyMdrFrame): EarbudBatteryInfo? {
        val p = frame.payload
        if (p.size < 4) return null
        val cmd = p[0].toInt() and 0xFF
        if (cmd != 0x11 && cmd != 0x13) return null
        val type = p[1].toInt() and 0xFF
        return when (type) {
            0x00 -> {
                val lvl = (p[2].toInt() and 0xFF).takeIf { it in 0..100 }
                val chg = p.size >= 4 && (p[3].toInt() and 0xFF) != 0
                EarbudBatteryInfo(single = lvl, leftCharging = chg)
            }
            0x01 -> {
                if (p.size < 6) return null
                val l = (p[2].toInt() and 0xFF).takeIf { it in 1..100 }
                val lChg = (p[3].toInt() and 0xFF) != 0
                val r = (p[4].toInt() and 0xFF).takeIf { it in 1..100 }
                val rChg = (p[5].toInt() and 0xFF) != 0
                EarbudBatteryInfo(left = l, right = r, leftCharging = lChg, rightCharging = rChg)
            }
            else -> null
        }
    }
}

// ---------------------------------------------------------------------------
// 4. OPPO Enco / OnePlus Buds / realme Buds / Technics OPO RFCOMM Protocol
// Reference: spizganed/QuickBuds, Leaf-lsgtky/OppoPods, silverpoetry/HyperEars
// Frame: 0xAA | totalLen(1B = 7+payLen) | 0x00 0x00 | cmd(2B LE) | seq(1B) | payLen(2B LE) | payload
// ---------------------------------------------------------------------------
internal data class OppoFrame(val cmd: Int, val seq: Int, val payload: ByteArray)

internal object OppoOnePlusCodec {
    val UUID_OPO_PRIMARY: UUID = UUID.fromString("0000079a-d102-11e1-9b23-00025b00a5a5")
    val UUID_OPO_ALT: UUID = UUID.fromString("00001107-d102-11e1-9b23-00025b00a5a5")
    val UUID_SPP_FALLBACK: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    const val FALLBACK_RFCOMM_CHANNEL = 15

    const val MAGIC: Byte = 0xAA.toByte()
    const val DEFAULT_SEQ: Int = 0xF0

    const val CMD_GET_BATTERY = 0x0106
    const val CMD_RESP_BATTERY = 0x8106
    const val CMD_GET_ANC = 0x010C
    const val CMD_RESP_ANC = 0x810C
    const val CMD_PUSH_STATUS = 0x0204
    const val CMD_SET_GAME_MODE = 0x0403
    const val CMD_SET_ANC = 0x0404

    fun encodeFrame(cmd: Int, payload: ByteArray = ByteArray(0), seq: Int = DEFAULT_SEQ): ByteArray {
        val payLen = payload.size
        val totalLen = 7 + payLen
        val out = ByteArray(2 + totalLen)
        out[0] = MAGIC
        out[1] = (totalLen and 0xFF).toByte()
        out[2] = 0x00
        out[3] = 0x00
        out[4] = (cmd and 0xFF).toByte()
        out[5] = ((cmd shr 8) and 0xFF).toByte()
        out[6] = (seq and 0xFF).toByte()
        out[7] = (payLen and 0xFF).toByte()
        out[8] = ((payLen shr 8) and 0xFF).toByte()
        payload.copyInto(out, destinationOffset = 9)
        return out
    }

    fun buildGetBattery(seq: Int = DEFAULT_SEQ): ByteArray = encodeFrame(CMD_GET_BATTERY, ByteArray(0), seq)
    fun buildGetAnc(seq: Int = DEFAULT_SEQ): ByteArray = encodeFrame(CMD_GET_ANC, byteArrayOf(0x01, 0x01), seq)

    fun buildSetAnc(mode: EarbudAncMode, seq: Int = DEFAULT_SEQ): ByteArray {
        val payload = when (mode) {
            EarbudAncMode.OFF -> byteArrayOf(0x01, 0x01, 0x01)
            EarbudAncMode.ANC -> byteArrayOf(0x01, 0x01, 0x02)
            EarbudAncMode.AMBIENT -> byteArrayOf(0x01, 0x01, 0x04)
            EarbudAncMode.ADAPTIVE -> byteArrayOf(0x01, 0x01, 0x00, 0x08)
        }
        return encodeFrame(CMD_SET_ANC, payload, seq)
    }

    fun buildSetGameMode(enabled: Boolean, seq: Int = DEFAULT_SEQ): ByteArray =
        encodeFrame(CMD_SET_GAME_MODE, byteArrayOf(0x28, if (enabled) 0x01 else 0x00), seq)

    fun parseFrames(buffer: ByteArray): Pair<List<OppoFrame>, ByteArray> {
        val frames = mutableListOf<OppoFrame>()
        var pos = 0
        while (pos < buffer.size) {
            if (buffer[pos] != MAGIC) {
                pos++
                continue
            }
            if (pos + 2 > buffer.size) break
            val totalLen = buffer[pos + 1].toInt() and 0xFF
            if (totalLen < 7) {
                pos++
                continue
            }
            val frameSize = 2 + totalLen
            if (pos + frameSize > buffer.size) break
            val cmd = (buffer[pos + 4].toInt() and 0xFF) or ((buffer[pos + 5].toInt() and 0xFF) shl 8)
            val seq = buffer[pos + 6].toInt() and 0xFF
            val payLen = (buffer[pos + 7].toInt() and 0xFF) or ((buffer[pos + 8].toInt() and 0xFF) shl 8)
            val actualPayLen = minOf(payLen, totalLen - 7).coerceAtLeast(0)
            val payload = if (actualPayLen > 0) buffer.copyOfRange(pos + 9, pos + 9 + actualPayLen) else ByteArray(0)
            frames += OppoFrame(cmd, seq, payload)
            pos += frameSize
        }
        val remainder = if (pos < buffer.size) buffer.copyOfRange(pos, buffer.size) else ByteArray(0)
        return frames to remainder
    }

    fun parseBattery(frame: OppoFrame): EarbudBatteryInfo? {
        val p = frame.payload
        var left: Int? = null
        var right: Int? = null
        var caseLvl: Int? = null
        var lChg = false
        var rChg = false
        var cChg = false

        when (frame.cmd) {
            CMD_RESP_BATTERY -> {
                var i = if (p.size >= 3 && p[0].toInt() == 0) 1 else 0
                while (i + 1 < p.size) {
                    val comp = p[i].toInt() and 0xFF
                    val raw = p[i + 1].toInt() and 0xFF
                    val pct = (raw and 0x7F).takeIf { it in 1..100 }
                    val chg = (raw and 0x80) != 0
                    when (comp) {
                        1 -> { left = pct; lChg = chg }
                        2 -> { right = pct; rChg = chg }
                        3 -> { caseLvl = pct; cChg = chg }
                    }
                    i += 2
                }
            }
            CMD_PUSH_STATUS -> {
                if (p.size < 4 || p[0].toInt() != 0x01) return null
                val count = p[1].toInt() and 0xFF
                var i = 2
                repeat(count) {
                    if (i + 1 >= p.size) return@repeat
                    val comp = p[i].toInt() and 0xFF
                    val raw = p[i + 1].toInt() and 0xFF
                    val pct = (raw and 0x7F).takeIf { it in 1..100 }
                    val chg = (raw and 0x80) != 0
                    when (comp) {
                        1 -> { left = pct; lChg = chg }
                        2 -> { right = pct; rChg = chg }
                        3 -> { caseLvl = pct; cChg = chg }
                    }
                    i += 2
                }
            }
            else -> return null
        }
        if (left == null && right == null && caseLvl == null) return null
        return EarbudBatteryInfo(
            left = left,
            right = right,
            caseLevel = caseLvl,
            leftCharging = lChg,
            rightCharging = rChg,
            caseCharging = cChg,
        )
    }

    fun parseAncMode(frame: OppoFrame): EarbudAncMode? {
        if (frame.cmd != CMD_RESP_ANC) return null
        val p = frame.payload
        if (p.isEmpty()) return null
        val last = p.last().toInt() and 0xFF
        return when (last) {
            0x01 -> EarbudAncMode.OFF
            0x02 -> EarbudAncMode.ANC
            0x04 -> EarbudAncMode.AMBIENT
            0x08 -> EarbudAncMode.ADAPTIVE
            else -> null
        }
    }
}

// ---------------------------------------------------------------------------
// 5. Anker Soundcore RFCOMM Protocol (reference: Oppzippy/OpenSCQ30 & QuickBuds)
// Outbound: 08 EE 00 00 00 | group(1) | id(1) | totalLen(2 LE) | payload | sum8
// Inbound:  09 FF 00 00 01 | group(1) | id(1) | totalLen(2 LE) | payload | sum8
// ---------------------------------------------------------------------------
internal data class SoundcorePacket(val group: Int, val id: Int, val payload: ByteArray)

internal object SoundcoreCodec {
    const val UUID_VENDOR_PREFIX = "0cf12d31-fac3-4553-bd80-d6832e7"
    val UUID_SPP_FALLBACK: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    const val FALLBACK_RFCOMM_CHANNEL = 5

    fun encodePacket(group: Int, id: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val totalLen = 5 + 2 + 2 + payload.size + 1
        val out = ByteArray(totalLen)
        out[0] = 0x08
        out[1] = 0xEE.toByte()
        out[2] = 0x00
        out[3] = 0x00
        out[4] = 0x00
        out[5] = (group and 0xFF).toByte()
        out[6] = (id and 0xFF).toByte()
        out[7] = (totalLen and 0xFF).toByte()
        out[8] = ((totalLen shr 8) and 0xFF).toByte()
        payload.copyInto(out, destinationOffset = 9)
        var sum = 0
        for (i in 0 until totalLen - 1) sum += out[i].toInt() and 0xFF
        out[totalLen - 1] = (sum and 0xFF).toByte()
        return out
    }

    fun buildRequestState(): ByteArray = encodePacket(0x01, 0x01)

    fun buildSetAncMode(mode: EarbudAncMode): ByteArray {
        val payload = when (mode) {
            EarbudAncMode.ANC -> byteArrayOf(0x00, 0x00, 0x00, 0x00)
            EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> byteArrayOf(0x01, 0x00, 0x00, 0x00)
            EarbudAncMode.OFF -> byteArrayOf(0x02, 0x00, 0x00, 0x00)
        }
        return encodePacket(0x06, 0x81, payload)
    }

    fun parsePackets(buffer: ByteArray): Pair<List<SoundcorePacket>, ByteArray> {
        val packets = mutableListOf<SoundcorePacket>()
        var pos = 0
        while (pos + 10 <= buffer.size) {
            if (buffer[pos] != 0x09.toByte() || buffer[pos + 1] != 0xFF.toByte()) {
                pos++
                continue
            }
            val totalLen = (buffer[pos + 7].toInt() and 0xFF) or ((buffer[pos + 8].toInt() and 0xFF) shl 8)
            if (totalLen < 10 || totalLen > 512) {
                pos++
                continue
            }
            if (pos + totalLen > buffer.size) break
            var sum = 0
            for (i in pos until pos + totalLen - 1) sum += buffer[i].toInt() and 0xFF
            if ((sum and 0xFF) == (buffer[pos + totalLen - 1].toInt() and 0xFF)) {
                val group = buffer[pos + 5].toInt() and 0xFF
                val id = buffer[pos + 6].toInt() and 0xFF
                val payload = buffer.copyOfRange(pos + 9, pos + totalLen - 1)
                packets += SoundcorePacket(group, id, payload)
                pos += totalLen
            } else {
                pos++
            }
        }
        val remainder = if (pos < buffer.size) buffer.copyOfRange(pos, buffer.size) else ByteArray(0)
        return packets to remainder
    }
}

// ---------------------------------------------------------------------------
// 6. Nothing Ear / CMF Buds NT Link RFCOMM Protocol
// Reference: abhineet00/cmf-tray, Zyrecx/noctalia-plugins, xhain/earctl
// Frame: 55 60 01 | cmdLo | cmdHi | len | 00 | seq | payload | CRC16-ARC(2 LE)
// ---------------------------------------------------------------------------
internal data class NothingFrame(val cmd: Int, val seq: Int, val payload: ByteArray)

internal object NothingEarCodec {
    val UUID_NT_LINK: UUID = UUID.fromString("aeac4a03-dff5-498f-843a-34487cf133eb")

    const val CMD_GET_BATTERY = 0xC007
    const val CMD_RESP_BATTERY = 0x4007
    const val CMD_PUSH_BATTERY = 0xE001
    const val CMD_GET_ANC = 0xC01E
    const val CMD_RESP_ANC = 0x401E
    const val CMD_SET_ANC = 0xF00F
    const val CMD_SET_LOW_LATENCY = 0xF040

    fun encodeFrame(cmd: Int, payload: ByteArray = ByteArray(0), seq: Int = 1): ByteArray {
        val headerAndBody = ByteArray(8 + payload.size)
        headerAndBody[0] = 0x55
        headerAndBody[1] = 0x60
        headerAndBody[2] = 0x01
        headerAndBody[3] = (cmd and 0xFF).toByte()
        headerAndBody[4] = ((cmd shr 8) and 0xFF).toByte()
        headerAndBody[5] = (payload.size and 0xFF).toByte()
        headerAndBody[6] = 0x00
        headerAndBody[7] = (seq and 0xFF).toByte()
        payload.copyInto(headerAndBody, destinationOffset = 8)

        val crc = Crc16ArcModbus.compute(headerAndBody)
        val out = ByteArray(headerAndBody.size + 2)
        headerAndBody.copyInto(out)
        out[headerAndBody.size] = (crc and 0xFF).toByte()
        out[headerAndBody.size + 1] = ((crc shr 8) and 0xFF).toByte()
        return out
    }

    fun buildGetBattery(seq: Int = 1): ByteArray = encodeFrame(CMD_GET_BATTERY, ByteArray(0), seq)
    fun buildGetAnc(seq: Int = 2): ByteArray = encodeFrame(CMD_GET_ANC, ByteArray(0), seq)

    fun buildSetAnc(mode: EarbudAncMode, seq: Int = 3): ByteArray {
        val code: Byte = when (mode) {
            EarbudAncMode.ANC -> 0x01       // High ANC
            EarbudAncMode.ADAPTIVE -> 0x04  // Adaptive ANC
            EarbudAncMode.OFF -> 0x05       // Off
            EarbudAncMode.AMBIENT -> 0x07   // Transparency
        }
        return encodeFrame(CMD_SET_ANC, byteArrayOf(0x01, code, 0x00), seq)
    }

    fun buildSetLowLatency(enabled: Boolean, seq: Int = 4): ByteArray =
        encodeFrame(CMD_SET_LOW_LATENCY, byteArrayOf(if (enabled) 0x01 else 0x02, 0x00), seq)

    fun parseFrames(buffer: ByteArray): Pair<List<NothingFrame>, ByteArray> {
        val frames = mutableListOf<NothingFrame>()
        var pos = 0
        while (pos + 10 <= buffer.size) {
            if (buffer[pos] != 0x55.toByte() || buffer[pos + 1] != 0x60.toByte() || buffer[pos + 2] != 0x01.toByte()) {
                pos++
                continue
            }
            val len = buffer[pos + 5].toInt() and 0xFF
            val totalLen = 8 + len + 2
            if (pos + totalLen > buffer.size) break
            val expectedCrc = Crc16ArcModbus.compute(buffer, pos, 8 + len)
            val actualCrc = (buffer[pos + 8 + len].toInt() and 0xFF) or
                ((buffer[pos + 9 + len].toInt() and 0xFF) shl 8)
            if (expectedCrc == actualCrc) {
                val cmd = (buffer[pos + 3].toInt() and 0xFF) or ((buffer[pos + 4].toInt() and 0xFF) shl 8)
                val seq = buffer[pos + 7].toInt() and 0xFF
                val payload = if (len > 0) buffer.copyOfRange(pos + 8, pos + 8 + len) else ByteArray(0)
                frames += NothingFrame(cmd, seq, payload)
                pos += totalLen
            } else {
                pos++
            }
        }
        val remainder = if (pos < buffer.size) buffer.copyOfRange(pos, buffer.size) else ByteArray(0)
        return frames to remainder
    }

    fun parseBattery(frame: NothingFrame): EarbudBatteryInfo? {
        if (frame.cmd != CMD_RESP_BATTERY && frame.cmd != CMD_PUSH_BATTERY) return null
        val p = frame.payload
        if (p.size < 2) return null
        val count = p[0].toInt() and 0xFF
        var left: Int? = null
        var right: Int? = null
        var caseLvl: Int? = null
        var lChg = false
        var rChg = false
        var cChg = false
        var i = 1
        repeat(count) {
            if (i + 1 >= p.size) return@repeat
            val id = p[i].toInt() and 0xFF
            val raw = p[i + 1].toInt() and 0xFF
            val pct = (raw and 0x7F).takeIf { it in 1..100 }
            val chg = (raw and 0x80) != 0
            when (id) {
                0x02 -> { left = pct; lChg = chg }
                0x03 -> { right = pct; rChg = chg }
                0x04 -> { caseLvl = pct; cChg = chg }
            }
            i += 2
        }
        if (left == null && right == null && caseLvl == null) return null
        return EarbudBatteryInfo(
            left = left, right = right, caseLevel = caseLvl,
            leftCharging = lChg, rightCharging = rChg, caseCharging = cChg,
        )
    }

    fun parseAncMode(frame: NothingFrame): EarbudAncMode? {
        if (frame.cmd != CMD_RESP_ANC) return null
        val p = frame.payload
        if (p.size < 2) return null
        return when (p[1].toInt() and 0xFF) {
            0x01, 0x02, 0x03 -> EarbudAncMode.ANC
            0x04 -> EarbudAncMode.ADAPTIVE
            0x05 -> EarbudAncMode.OFF
            0x07 -> EarbudAncMode.AMBIENT
            else -> null
        }
    }
}

// ---------------------------------------------------------------------------
// 7. Bose BMAP RFCOMM Protocol (reference: aaronsb/bosectl, Denton-L/based-connect)
// Frame: block(1) | func(1) | op(1) | len(1) | payload(len)
// ---------------------------------------------------------------------------
internal object BoseBmapCodec {
    val UUID_SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    val FALLBACK_CHANNELS = listOf(8, 2)

    fun buildGetBattery(): ByteArray = byteArrayOf(0x02, 0x02, 0x01, 0x00)
    fun buildGetAnr(): ByteArray = byteArrayOf(0x01, 0x06, 0x01, 0x00)

    /** QC35/QC45 ANR SETGET: 0x01=High ANC, 0x03=Low/Aware, 0x00=Off */
    fun buildSetAnr(mode: EarbudAncMode): ByteArray {
        val code: Byte = when (mode) {
            EarbudAncMode.ANC -> 0x01
            EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> 0x03
            EarbudAncMode.OFF -> 0x00
        }
        return byteArrayOf(0x01, 0x06, 0x02, 0x01, code)
    }

    fun parseBatteryFromChunk(chunk: ByteArray): EarbudBatteryInfo? {
        for (i in 0..chunk.size - 5) {
            if (chunk[i] == 0x02.toByte() && chunk[i + 1] == 0x02.toByte() && chunk[i + 2] == 0x03.toByte() && chunk[i + 3] == 0x01.toByte()) {
                val pct = (chunk[i + 4].toInt() and 0xFF).takeIf { it in 0..100 }
                if (pct != null) return EarbudBatteryInfo(single = pct)
            }
        }
        return null
    }
}

// ---------------------------------------------------------------------------
// 8. Qualcomm GAIA v3 Universal RFCOMM Protocol (reference: VoidedKN0X/TalkCtrl, Gadgetbridge)
// Covers Edifier, Moondrop, Sennheiser Momentum, 1MORE, SoundPEATS, Baseus, UGREEN, EarFun, Haylou
// Frame: FF 03 flags(00) payLen(1) | vendor(00 1D) | cmd(2 BE) | payload
// cmd = (feature << 9) | (type << 7) | id  (Audio Curation feature = 0x02)
// ---------------------------------------------------------------------------
internal object QualcommGaiaCodec {
    val UUID_GAIA_LEGACY: UUID = UUID.fromString("00001107-d102-11e1-9b23-00025b00a5a5")
    val UUID_SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    const val FEATURE_BASIC = 0x00
    const val FEATURE_AUDIO_CURATION = 0x02

    fun encodeV3(feature: Int, cmdId: Int, payload: ByteArray = ByteArray(0), type: Int = 0): ByteArray {
        val cmd = ((feature and 0x7F) shl 9) or ((type and 0x03) shl 7) or (cmdId and 0x7F)
        val out = ByteArray(8 + payload.size)
        out[0] = 0xFF.toByte()
        out[1] = 0x03
        out[2] = 0x00 // flags: no checksum
        out[3] = (payload.size and 0xFF).toByte()
        out[4] = 0x00 // Qualcomm Vendor ID 0x001D
        out[5] = 0x1D
        out[6] = ((cmd shr 8) and 0xFF).toByte()
        out[7] = (cmd and 0xFF).toByte()
        payload.copyInto(out, destinationOffset = 8)
        return out
    }

    fun buildGetVersion(): ByteArray = encodeV3(FEATURE_BASIC, 0x00)
    fun buildGetAncState(): ByteArray = encodeV3(FEATURE_AUDIO_CURATION, 0x00)

    fun buildSetAncCommands(mode: EarbudAncMode): List<ByteArray> = when (mode) {
        EarbudAncMode.OFF -> listOf(
            encodeV3(FEATURE_AUDIO_CURATION, 0x01, byteArrayOf(0x00)), // Set State = Disabled
        )
        EarbudAncMode.ANC -> listOf(
            encodeV3(FEATURE_AUDIO_CURATION, 0x01, byteArrayOf(0x01)), // Set State = Enabled
            encodeV3(FEATURE_AUDIO_CURATION, 0x03, byteArrayOf(0x01)), // Set Mode = 1 (ANC)
        )
        EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> listOf(
            encodeV3(FEATURE_AUDIO_CURATION, 0x01, byteArrayOf(0x01)), // Set State = Enabled
            encodeV3(FEATURE_AUDIO_CURATION, 0x03, byteArrayOf(0x02)), // Set Mode = 2 (Leakthrough/Ambient)
        )
    }
}

// ---------------------------------------------------------------------------
// 9. Xiaomi / Redmi Buds RFCOMM Protocol (MIUI FastConnect FD2D / MMA)
// Reference: Gadgetbridge, JackWPP/MiPods, Apechi/XiaomayEarbudsWin
// ---------------------------------------------------------------------------
internal object XiaomiBudsCodec {
    val UUID_MIUI_FD2D: UUID = UUID.fromString("0000fd2d-0000-1000-8000-00805f9b34fb")
    val UUID_REDMI_ALT: UUID = UUID.fromString("df21fe2c-2515-4fdb-8886-f12c4d67927c")
    val UUID_SPP_FALLBACK: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    const val FALLBACK_RFCOMM_CHANNEL = 28

    /** Standard MMA frame: FE DC BA | flag | opcode | len(2 BE) | payload | EF */
    fun encodeMmaFrame(opcode: Int, payload: ByteArray, flag: Int = 0xC0): ByteArray {
        val out = ByteArray(7 + payload.size + 1)
        out[0] = 0xFE.toByte()
        out[1] = 0xDC.toByte()
        out[2] = 0xBA.toByte()
        out[3] = (flag and 0xFF).toByte()
        out[4] = (opcode and 0xFF).toByte()
        out[5] = ((payload.size shr 8) and 0xFF).toByte()
        out[6] = (payload.size and 0xFF).toByte()
        payload.copyInto(out, destinationOffset = 7)
        out[out.lastIndex] = 0xEF.toByte()
        return out
    }

    fun buildSetAncMode(mode: EarbudAncMode, seq: Int = 1): ByteArray {
        val ancByte: Byte = when (mode) {
            EarbudAncMode.OFF -> 0x00
            EarbudAncMode.ANC -> 0x01
            EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> 0x02
        }
        // MMA config set (opcode 0x0E): [seq, configType=0x03(ANC), len=1, mode]
        return encodeMmaFrame(0x0E, byteArrayOf((seq and 0xFF).toByte(), 0x03, 0x01, ancByte))
    }
}

// ---------------------------------------------------------------------------
// 10. Apple AirPods / Beats Continuity BLE Proximity Pairing
// Company ID: 0x004C, Type: 0x07, Length: 0x19 (25 bytes)
// ---------------------------------------------------------------------------
internal object AppleAirPodsBleCodec {
    const val COMPANY_ID_APPLE = 0x004C

    fun parseProximityPairing(data: ByteArray): EarbudBatteryInfo? {
        if (data.size < 8) return null
        val type = data[0].toInt() and 0xFF
        val len = data[1].toInt() and 0xFF
        if (type != 0x07 || len < 0x19) return null

        val status = data[5].toInt() and 0xFF
        val isLeftPrimary = (status and 0x20) != 0
        val inEarA = (status and 0x08) != 0
        val inEarB = (status and 0x02) != 0

        val batByte = data[6].toInt() and 0xFF
        val podANibble = (batByte shr 4) and 0x0F
        val podBNibble = batByte and 0x0F

        val flagAndCase = data[7].toInt() and 0xFF
        val flags = (flagAndCase shr 4) and 0x0F
        val caseNibble = flagAndCase and 0x0F

        fun nibbleToPct(n: Int): Int? = if (n in 0..10) n * 10 else null

        val podAPct = nibbleToPct(podANibble)
        val podBPct = nibbleToPct(podBNibble)
        val casePct = nibbleToPct(caseNibble)

        val leftPct = if (isLeftPrimary) podAPct else podBPct
        val rightPct = if (isLeftPrimary) podBPct else podAPct
        val leftInEar = if (isLeftPrimary) inEarA else inEarB
        val rightInEar = if (isLeftPrimary) inEarB else inEarA
        val chgA = (flags and 0x01) != 0
        val chgB = (flags and 0x02) != 0
        val chgCase = (flags and 0x04) != 0

        return EarbudBatteryInfo(
            left = leftPct,
            right = rightPct,
            caseLevel = casePct,
            leftCharging = if (isLeftPrimary) chgA else chgB,
            rightCharging = if (isLeftPrimary) chgB else chgA,
            caseCharging = chgCase,
            leftInEar = leftInEar,
            rightInEar = rightInEar,
        )
    }
}

// ---------------------------------------------------------------------------
// 11. vivo / iQOO TWS Private GAIA RFCOMM Protocol
// Reference: Zhaoyi-ya/TWS-Pods-PC (vivo/PROTOCOL.md) & hdzw1155/vivo-tws-watch-control
// UUID: 00000837-d102-11e1-9b23-00025b00a5a5 (fallback RFCOMM channel 13)
// Frame: FF | ver(3 or 4) | 00 | len | vendor(2B BE) | cmd(2B BE) | payload
// ---------------------------------------------------------------------------
internal enum class VivoModelProfile(val label: String, val controlVer: Int, val ancSuffix: ByteArray) {
    TWS4_FAMILY("TWS 4 / 5 系", 4, byteArrayOf(0x03, 0x01)),
    AIR3_PRO("TWS Air3 Pro", 3, byteArrayOf(0x04, 0x00)),
    TWS3E("TWS 3e / 3 系", 3, byteArrayOf(0x03)),
}

internal data class VivoFrame(
    val version: Int,
    val vendor: Int,
    val cmd: Int,
    val payload: ByteArray,
)

internal object VivoTwsCodec {
    val UUID_VIVO_GAIA: UUID = UUID.fromString("00000837-d102-11e1-9b23-00025b00a5a5")
    const val FALLBACK_RFCOMM_CHANNEL = 13

    const val VENDOR_GAIA = 0x000A
    const val VENDOR_VIVO = 0x001B

    const val CMD_HANDSHAKE = 0x0300
    const val CMD_GET_BATTERY = 0x0207
    const val CMD_REPORT_BATTERY = 0x8207
    const val CMD_SET_NOISE_MODE = 0x0130
    const val CMD_GET_NOISE_MODE = 0x0230
    const val CMD_ACK_NOISE_MODE = 0x8130
    const val CMD_REPORT_NOISE_MODE = 0x8230
    const val CMD_FIND_EARBUDS = 0x0120
    const val CMD_SET_GAME_MODE = 0x0151

    fun detectProfile(deviceName: String?): VivoModelProfile {
        val n = deviceName.orEmpty().lowercase()
        return when {
            "air3" in n || "air 3" in n -> VivoModelProfile.AIR3_PRO
            "3e" in n || "tws3" in n || "tws 3" in n -> VivoModelProfile.TWS3E
            else -> VivoModelProfile.TWS4_FAMILY
        }
    }

    fun encodeFrame(version: Int, vendor: Int, cmd: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArray(8 + payload.size)
        out[0] = 0xFF.toByte()
        out[1] = (version and 0xFF).toByte()
        out[2] = 0x00
        out[3] = (payload.size and 0xFF).toByte()
        out[4] = ((vendor shr 8) and 0xFF).toByte()
        out[5] = (vendor and 0xFF).toByte()
        out[6] = ((cmd shr 8) and 0xFF).toByte()
        out[7] = (cmd and 0xFF).toByte()
        if (payload.isNotEmpty()) payload.copyInto(out, destinationOffset = 8)
        return out
    }

    fun buildHandshake(): ByteArray = encodeFrame(4, VENDOR_GAIA, CMD_HANDSHAKE)

    fun buildNotifySubscribeChain(): List<ByteArray> =
        (0x0202..0x0206).map { cmd -> encodeFrame(4, VENDOR_VIVO, cmd) }

    // Battery query is ALWAYS v4 across all vivo TWS generations
    fun buildGetBattery(): ByteArray = encodeFrame(4, VENDOR_VIVO, CMD_GET_BATTERY)

    fun buildGetAnc(profile: VivoModelProfile): ByteArray =
        encodeFrame(profile.controlVer, VENDOR_VIVO, CMD_GET_NOISE_MODE)

    fun buildSetAnc(mode: EarbudAncMode, profile: VivoModelProfile): ByteArray {
        val code: Byte = when (mode) {
            EarbudAncMode.ANC -> 0x00
            EarbudAncMode.OFF -> 0x01
            EarbudAncMode.AMBIENT, EarbudAncMode.ADAPTIVE -> 0x02
        }
        val payload = ByteArray(1 + profile.ancSuffix.size)
        payload[0] = code
        profile.ancSuffix.copyInto(payload, destinationOffset = 1)
        return encodeFrame(profile.controlVer, VENDOR_VIVO, CMD_SET_NOISE_MODE, payload)
    }

    fun buildSetGameMode(enabled: Boolean, profile: VivoModelProfile): ByteArray =
        encodeFrame(profile.controlVer, VENDOR_VIVO, CMD_SET_GAME_MODE, byteArrayOf(if (enabled) 1 else 0))

    fun buildFindEarbuds(start: Boolean, profile: VivoModelProfile): ByteArray =
        encodeFrame(profile.controlVer, VENDOR_VIVO, CMD_FIND_EARBUDS, byteArrayOf(if (start) 1 else 0))

    fun parseFrames(data: ByteArray): Pair<List<VivoFrame>, ByteArray> {
        val frames = mutableListOf<VivoFrame>()
        var i = 0
        while (i < data.size) {
            if ((data[i].toInt() and 0xFF) != 0xFF) {
                i++
                continue
            }
            if (i + 8 > data.size) break
            val ver = data[i + 1].toInt() and 0xFF
            val flags = data[i + 2].toInt() and 0xFF
            val payloadLen = data[i + 3].toInt() and 0xFF
            val checksumLen = if ((flags and 0x01) != 0) 1 else 0
            val totalLen = 8 + payloadLen + checksumLen
            if (ver !in 1..5 || totalLen > 260) {
                i++
                continue
            }
            if (i + totalLen > data.size) break
            val vendor = ((data[i + 4].toInt() and 0xFF) shl 8) or (data[i + 5].toInt() and 0xFF)
            val cmd = ((data[i + 6].toInt() and 0xFF) shl 8) or (data[i + 7].toInt() and 0xFF)
            val payload = data.copyOfRange(i + 8, i + 8 + payloadLen)
            frames += VivoFrame(ver, vendor, cmd, payload)
            i += totalLen
        }
        val rem = if (i < data.size) data.copyOfRange(i, data.size) else ByteArray(0)
        return frames to rem
    }

    fun parseBattery(frame: VivoFrame): EarbudBatteryInfo? {
        if (frame.vendor != VENDOR_VIVO || frame.cmd != CMD_REPORT_BATTERY) return null
        val p = frame.payload
        if (p.size < 4) return null
        val offset = if (p.size >= 5 && (p[0].toInt() and 0xFF) == 0x00) 1 else 0
        if (p.size < offset + 3) return null
        val left = (p[offset].toInt() and 0xFF).takeIf { it in 0..100 }
        val right = (p[offset + 1].toInt() and 0xFF).takeIf { it in 0..100 }
        val caseLvl = (p[offset + 2].toInt() and 0xFF).takeIf { it in 0..100 }
        val chg = if (p.size > offset + 3) (p[offset + 3].toInt() and 0xFF) else 0
        if (left == null && right == null && caseLvl == null) return null
        return EarbudBatteryInfo(
            left = left,
            right = right,
            caseLevel = caseLvl,
            leftCharging = (chg and 0x01) != 0,
            rightCharging = (chg and 0x02) != 0,
            caseCharging = (chg and 0x04) != 0,
        )
    }

    fun parseAncMode(frame: VivoFrame): EarbudAncMode? {
        if (frame.vendor != VENDOR_VIVO) return null
        if (frame.cmd != CMD_ACK_NOISE_MODE && frame.cmd != CMD_REPORT_NOISE_MODE) return null
        val p = frame.payload
        if (p.size < 2) return null
        val modeByte = p[1].toInt() and 0xFF
        return when (modeByte) {
            0 -> EarbudAncMode.ANC
            1 -> EarbudAncMode.OFF
            2 -> EarbudAncMode.AMBIENT
            else -> null
        }
    }
}
