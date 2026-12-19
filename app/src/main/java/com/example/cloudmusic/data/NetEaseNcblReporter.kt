package com.cloudwrist.music.data

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.TreeMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Official NetEase Cloud Music Desktop NCBL v3 encrypted playback log uploader
 * (`_plv` start-play for Recent Plays + `_pld` real playback duration settlement
 * for Listening Duration, Play Count, and Weekly/All-Time Rankings).
 *
 * Adapted from YesPlayMusic-T (`src-tauri/src/ncbl.rs`, MIT License):
 * - Endpoint: `https://clientlog3.music.163.com/api/clientlog/encrypt/upload?multiupload=true`
 *   (with automatic fallback to `interface3.music.163.com` and `music.163.com`).
 * - Pipeline: 256-bit RSA KeyWrap (`e = 65537`), RFC 8439 ChaCha20, RFC 8878 Zstd Raw-Block framing.
 * - Strict receipt check: `code == 200` AND `data.successfiles` contains the uploaded filename.
 */
internal object NetEaseNcblReporter {
    enum class PlaybackEvent(val wireName: String) {
        PLV("_plv"),
        PLD("_pld"),
    }

    data class PlaybackReport(
        val songId: Long,
        val sourceId: String,
        val source: String = "list",
        val event: PlaybackEvent,
        val playedSec: Long = 0L,
        val totalSec: Long = 0L,
        val completed: Boolean = false,
        val bitrateKbps: Int = 320,
        val level: String = "exhigh",
        val fee: Int = 0,
        val vipType: String = "",
    )

    data class UploadResult(
        val code: Int,
        val accepted: Boolean,
        val event: String,
        val fileName: String,
        val endpoint: String,
    )

    private val UPLOAD_URLS = listOf(
        "https://clientlog3.music.163.com/api/clientlog/encrypt/upload?multiupload=true",
        "https://interface3.music.163.com/api/clientlog/encrypt/upload?multiupload=true",
        "https://music.163.com/api/clientlog/encrypt/upload?multiupload=true",
    )

    private const val APP_VERSION = "3.1.35"
    private const val APP_VERSION_CODE = "205293"
    private const val OS_VER = "Microsoft-Windows-10-Professional-build-19045-64bit"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/3.1.35"
    private const val REFERER = "https://music.163.com/di"

    private val NCBL_MAGIC = byteArrayOf('N'.code.toByte(), 'C'.code.toByte(), 'B'.code.toByte(), 'L'.code.toByte())
    private const val NCBL_VERSION = 3
    internal const val HEADER_FIXED_LEN = 70
    private const val META_BLOCK_TYPE = 0x4343
    private const val DEFAULT_MAX_FRAME = 0x8000
    internal const val ZSTD_MAX_RAW_BLOCK = 128 * 1024

    // NetEase NCBL fixed 256-bit RSA modulus (e = 65537)
    private val RSA_N = BigInteger("fd90bd466ff9bc8a3fec2fbcf263b90d5c564879fa5d7aab89b31c1d5cb4139d", 16)
    private val RSA_E = BigInteger.valueOf(65537L)

    private val CHACHA_SIGMA = intArrayOf(0x61707865, 0x3320646e, 0x79622d32, 0x6b206574)

    private val rng = SecureRandom()
    private val preferredUploadIdx = AtomicInteger(0)

    @Volatile
    private var cachedWnmcid: String? = null

    private fun stableWnmcid(): String {
        cachedWnmcid?.let { return it }
        val bytes = ByteArray(3).also { rng.nextBytes(it) }
        val prefix = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        val generated = "$prefix.${System.currentTimeMillis()}.01.0"
        cachedWnmcid = generated
        return generated
    }

    internal fun normalizeSource(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "album" -> "album"
        "artist" -> "artist"
        "fm" -> "fm"
        else -> "list"
    }

    // ---- RFC 8439 ChaCha20 ----

    private fun quarterRound(s: IntArray, a: Int, b: Int, c: Int, d: Int) {
        s[a] = s[a] + s[b]; s[d] = Integer.rotateLeft(s[d] xor s[a], 16)
        s[c] = s[c] + s[d]; s[b] = Integer.rotateLeft(s[b] xor s[c], 12)
        s[a] = s[a] + s[b]; s[d] = Integer.rotateLeft(s[d] xor s[a], 8)
        s[c] = s[c] + s[d]; s[b] = Integer.rotateLeft(s[b] xor s[c], 7)
    }

    private fun leInt(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

    private fun chachaBlock(key: ByteArray, counter: Int, nonce: ByteArray): ByteArray {
        val state = IntArray(16)
        for (i in 0..3) state[i] = CHACHA_SIGMA[i]
        for (i in 0..7) state[4 + i] = leInt(key, i * 4)
        state[12] = counter
        state[13] = leInt(nonce, 0)
        state[14] = leInt(nonce, 4)
        state[15] = leInt(nonce, 8)

        val work = state.copyOf()
        repeat(10) {
            quarterRound(work, 0, 4, 8, 12)
            quarterRound(work, 1, 5, 9, 13)
            quarterRound(work, 2, 6, 10, 14)
            quarterRound(work, 3, 7, 11, 15)
            quarterRound(work, 0, 5, 10, 15)
            quarterRound(work, 1, 6, 11, 12)
            quarterRound(work, 2, 7, 8, 13)
            quarterRound(work, 3, 4, 9, 14)
        }

        val out = ByteArray(64)
        for (i in 0..15) {
            val w = work[i] + state[i]
            val o = i * 4
            out[o] = (w and 0xFF).toByte()
            out[o + 1] = ((w ushr 8) and 0xFF).toByte()
            out[o + 2] = ((w ushr 16) and 0xFF).toByte()
            out[o + 3] = ((w ushr 24) and 0xFF).toByte()
        }
        return out
    }

    internal fun chacha20(key: ByteArray, counter: Int, nonce: ByteArray, data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var blockIdx = 0
        var off = 0
        while (off < data.size) {
            val ks = chachaBlock(key, counter + blockIdx, nonce)
            val len = minOf(64, data.size - off)
            for (i in 0 until len) {
                out[off + i] = (data[off + i].toInt() xor ks[i].toInt()).toByte()
            }
            off += len
            blockIdx++
        }
        return out
    }

    // ---- 256-bit RSA KeyWrap (e = 65537, mod RSA_N) ----

    internal fun rsaWrap(keyA: ByteArray): ByteArray {
        require(keyA.size == 32)
        val base = BigInteger(1, keyA)
        val wrapped = base.modPow(RSA_E, RSA_N)
        val raw = wrapped.toByteArray()
        val out = ByteArray(32)
        if (raw.size >= 32) {
            System.arraycopy(raw, raw.size - 32, out, 0, 32)
        } else {
            System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
        }
        return out
    }

    // ---- RFC 8878 Zstd Raw-Block Frame ----

    internal fun zstdRawFrame(data: ByteArray): ByteArray {
        require(data.size <= 1_048_576) { "NCBL payload exceeds 1MB limit" }
        val out = ByteArrayOutputStream(data.size + 32)
        // Magic (0xFD2FB528 LE) + FHD (0xA0: Single_Segment=1, 4-byte FCS, no dict/checksum)
        out.write(byteArrayOf(0x28, 0xb5.toByte(), 0x2f, 0xfd.toByte(), 0xa0.toByte()))
        val fcs = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.size).array()
        out.write(fcs)
        if (data.isEmpty()) {
            out.write(byteArrayOf(0x01, 0x00, 0x00))
            return out.toByteArray()
        }
        var offset = 0
        while (offset < data.size) {
            val count = minOf(data.size - offset, ZSTD_MAX_RAW_BLOCK)
            val last = offset + count == data.size
            val header = (count shl 3) or if (last) 1 else 0
            out.write(header and 0xFF)
            out.write((header ushr 8) and 0xFF)
            out.write((header ushr 16) and 0xFF)
            out.write(data, offset, count)
            offset += count
        }
        return out.toByteArray()
    }

    // ---- NCBL v3 Packet ----

    private fun writeU16Le(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
    }

    private fun writeU32Le(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    internal fun encryptNcblWithParams(
        metaJson: ByteArray,
        body: ByteArray,
        keyAIn: ByteArray,
        uuid: ByteArray,
        baseSeq: Int,
    ): ByteArray {
        val keyA = keyAIn.copyOf()
        if ((keyA[0].toInt() and 0xFF) >= 0xa3) {
            keyA[0] = 0xa2.toByte()
        }
        val keyB = rsaWrap(keyA)
        val nonce = uuid.copyOfRange(0, 12)
        val counter = leInt(uuid, 12) ushr 2

        val metaCipher = chacha20(keyB, counter, nonce, metaJson)
        val metaBlock = ByteArrayOutputStream(4 + metaCipher.size)
        writeU16Le(metaBlock, META_BLOCK_TYPE)
        writeU16Le(metaBlock, metaCipher.size)
        metaBlock.write(metaCipher)
        val metaBlockBytes = metaBlock.toByteArray()

        val headerLen = HEADER_FIXED_LEN + metaBlockBytes.size
        val compressed = zstdRawFrame(body)

        val frames = ByteArrayOutputStream(compressed.size + 32)
        var seq = baseSeq and 0xFFFF
        var frameCount = 0
        var off = 0
        while (true) {
            val end = minOf(off + DEFAULT_MAX_FRAME, compressed.size)
            val slice = compressed.copyOfRange(off, end)
            val cipher = chacha20(keyA, counter, nonce, slice)
            writeU16Le(frames, cipher.size)
            writeU32Le(frames, seq)
            frames.write(cipher)
            seq++
            frameCount++
            off = end
            if (off >= compressed.size) break
        }
        val framesBytes = frames.toByteArray()

        val packet = ByteArrayOutputStream(HEADER_FIXED_LEN + metaBlockBytes.size + framesBytes.size)
        packet.write(NCBL_MAGIC)
        writeU32Le(packet, NCBL_VERSION)
        writeU16Le(packet, headerLen)
        packet.write(uuid)
        packet.write(keyB)
        writeU32Le(packet, baseSeq and 0xFFFF)
        writeU32Le(packet, (baseSeq and 0xFFFF) + frameCount - 1)
        writeU32Le(packet, framesBytes.size)
        packet.write(metaBlockBytes)
        packet.write(framesBytes)
        return packet.toByteArray()
    }

    internal fun encryptNcbl(metaJson: ByteArray, body: ByteArray): ByteArray {
        val keyA = ByteArray(32).also { rng.nextBytes(it) }
        val uuid = ByteArray(16).also { rng.nextBytes(it) }
        uuid[6] = ((uuid[6].toInt() and 0x0f) or 0x40).toByte()
        uuid[8] = ((uuid[8].toInt() and 0x3f) or 0x80).toByte()
        val seqBytes = ByteArray(2).also { rng.nextBytes(it) }
        val baseSeq = (seqBytes[0].toInt() and 0xFF) or ((seqBytes[1].toInt() and 0xFF) shl 8)
        return encryptNcblWithParams(metaJson, body, keyA, uuid, baseSeq)
    }

    // ---- Metadata, Cookie & PLV/PLD Records ----

    private fun jsonQuote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    internal fun buildMetadataAndCookie(
        cookies: Map<String, String>,
        fallbackDeviceId: String,
    ): Pair<String, String>? {
        val token = cookies["MUSIC_U"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val deviceId = cookies["deviceId"]?.takeIf { it.isNotBlank() }
            ?: cookies["sDeviceId"]?.takeIf { it.isNotBlank() }
            ?: fallbackDeviceId
        val wnmcid = cookies["WNMCID"]?.takeIf { it.isNotBlank() } ?: stableWnmcid()

        val meta = TreeMap<String, String>()
        meta["JSESSIONID-WYYY"] = cookies["JSESSIONID-WYYY"].orEmpty()
        meta["MUSIC_U"] = token
        meta["NMTID"] = cookies["NMTID"].orEmpty()
        meta["WEVNSM"] = cookies["WEVNSM"]?.takeIf { it.isNotBlank() } ?: "1.0.0"
        meta["WNMCID"] = wnmcid
        meta["__csrf"] = cookies["__csrf"].orEmpty()
        meta["_iuqxldmzr_"] = "33"
        meta["_ntes_nnid"] = cookies["_ntes_nnid"]?.takeIf { it.isNotBlank() } ?: ","
        meta["_ntes_nuid"] = cookies["_ntes_nuid"].orEmpty()
        meta["appver"] = "$APP_VERSION.$APP_VERSION_CODE"
        meta["channel"] = "netease"
        meta["clientSign"] = cookies["clientSign"].orEmpty()
        meta["deviceId"] = deviceId
        meta["mode"] = ""
        meta["ntes_kaola_ad"] = "1"
        meta["os"] = "pc"
        meta["osver"] = OS_VER

        val metaJson = meta.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
            "${jsonQuote(k)}:${jsonQuote(v)}"
        }

        val headerCookies = TreeMap(meta)
        headerCookies["__remember_me"] = "true"
        val cookieHeader = headerCookies.entries.joinToString("; ") { (k, v) -> "$k=$v" }
        return metaJson to cookieHeader
    }

    internal fun buildLogRecord(req: PlaybackReport, nowSec: Long): ByteArray {
        val sourceId = req.sourceId.trim().ifEmpty { req.songId.toString() }
        val sourceName = normalizeSource(req.source)
        val totalSec = req.totalSec.coerceAtLeast(0L)

        val fields = TreeMap<String, String>()
        fields["alg"] = jsonQuote("")
        fields["app_mode"] = (if (req.event == PlaybackEvent.PLV) 2 else 1).toString()
        if (req.bitrateKbps > 0) fields["bitrate"] = req.bitrateKbps.toString()
        val level = req.level.trim().lowercase()
        if (level.isNotEmpty()) fields["bitrate_level"] = jsonQuote(level)
        fields["channel"] = jsonQuote("netease")
        fields["curStartChannel"] = jsonQuote("")
        fields["download"] = "0"
        fields["fee"] = req.fee.coerceAtLeast(0).toString()
        fields["file"] = "4"
        fields["id"] = jsonQuote(req.songId.toString())
        fields["is_heart"] = "0"
        fields["is_listentogether"] = "0"
        fields["libra_abt"] = jsonQuote("")
        fields["mode"] = jsonQuote("circulation")
        fields["musiceffect_id"] = jsonQuote("")
        fields["resource_ratio"] = jsonQuote("")
        fields["resource_time"] = totalSec.toString()
        fields["rightSource"] = "0"
        fields["source"] = jsonQuote(sourceName)
        fields["sourceId"] = jsonQuote(sourceId)
        fields["sourcetype"] = jsonQuote("track")
        fields["status"] = jsonQuote("front")
        fields["type"] = jsonQuote("song")
        fields["vipType"] = jsonQuote(req.vipType)

        if (req.event == PlaybackEvent.PLD) {
            val elapsed = if (totalSec > 0L) req.playedSec.coerceIn(0L, totalSec) else req.playedSec.coerceAtLeast(0L)
            fields["end"] = jsonQuote(if (req.completed) "playend" else "interrupt")
            fields["realtime"] = elapsed.toString()
            fields["time"] = elapsed.toString()
        }

        val json = fields.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
            "${jsonQuote(k)}:$v"
        }
        val line = "$nowSec\u0001${req.event.wireName}\u0001$json"
        return line.toByteArray(Charsets.UTF_8)
    }

    private fun buildMultipart(payload: ByteArray): Triple<String, String, ByteArray> {
        val b = ByteArray(16).also { rng.nextBytes(it) }
        val boundary = b.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        val pidPart = 10_000 + rng.nextInt(90_000)
        val randPart = (rng.nextInt() and 0x7FFF_FFFF).coerceAtLeast(1)
        val fileName = "op_${pidPart}_0_$randPart"

        val header =
            "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\nContent-Type: multipart/form-data\r\n\r\n"
        val footer = "\r\n--$boundary--\r\n"
        val body = ByteArrayOutputStream(header.length + payload.size + footer.length)
        body.write(header.toByteArray(Charsets.UTF_8))
        body.write(payload)
        body.write(footer.toByteArray(Charsets.UTF_8))
        return Triple(boundary, fileName, body.toByteArray())
    }

    fun uploadPlaybackReport(
        req: PlaybackReport,
        cookies: Map<String, String>,
        fallbackDeviceId: String,
    ): UploadResult? {
        val (metaJson, cookieHeader) = buildMetadataAndCookie(cookies, fallbackDeviceId) ?: return null
        val record = buildLogRecord(req, System.currentTimeMillis() / 1000L)
        val packet = encryptNcbl(metaJson.toByteArray(Charsets.UTF_8), record)
        val (boundary, fileName, multipartBody) = buildMultipart(packet)

        val pref = preferredUploadIdx.get().coerceIn(0, UPLOAD_URLS.lastIndex)
        val order = List(UPLOAD_URLS.size) { offset -> (pref + offset) % UPLOAD_URLS.size }
        var lastUnaccepted: UploadResult? = null

        for (idx in order) {
            val endpoint = UPLOAD_URLS[idx]
            val conn = runCatching { URL(endpoint).openConnection() as HttpURLConnection }.getOrNull() ?: continue
            try {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 6_000
                conn.readTimeout = 8_000
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                conn.setRequestProperty("Referer", REFERER)
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.setRequestProperty("Accept", "application/json, text/plain, */*")
                conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.8")
                conn.setRequestProperty("Cookie", cookieHeader)
                conn.outputStream.use { it.write(multipartBody) }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                val code = json?.optInt("code", -1) ?: -1
                val successFiles = json?.optJSONObject("data")?.optJSONArray("successfiles")
                var accepted = false
                if (code == 200 && successFiles != null) {
                    for (i in 0 until successFiles.length()) {
                        if (successFiles.optString(i) == fileName) {
                            accepted = true
                            break
                        }
                    }
                }
                val result = UploadResult(
                    code = code,
                    accepted = accepted,
                    event = req.event.wireName,
                    fileName = fileName,
                    endpoint = endpoint,
                )
                if (accepted) {
                    if (idx != pref) preferredUploadIdx.set(idx)
                    return result
                }
                lastUnaccepted = result
            } catch (_: Throwable) {
                // Try next fallback endpoint
            } finally {
                conn.disconnect()
            }
        }
        return lastUnaccepted
    }
}
