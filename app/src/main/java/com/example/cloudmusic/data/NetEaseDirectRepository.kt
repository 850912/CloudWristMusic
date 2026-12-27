package com.cloudwrist.music.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

enum class NetEaseQuality(val level: String, val label: String) {
    STANDARD("standard", "标准音质"),
    EXHIGH("exhigh", "极高音质"),
    LOSSLESS("lossless", "无损 FLAC"),
    DOLBY("dolby", "杜比全景声");

    fun next(): NetEaseQuality = when (this) {
        STANDARD -> EXHIGH
        EXHIGH -> LOSSLESS
        LOSSLESS -> DOLBY
        DOLBY -> STANDARD
    }
}

data class ResolvedTrackAudio(
    val url: String,
    val level: String = "",
    val encodeType: String = "",
    val isDolbyAtmos: Boolean = false,
)

data class TrackQualityOption(
    val quality: NetEaseQuality,
    val label: String,
    val detail: String = "",
)

data class NetEaseAccount(
    val uid: Long,
    val nickname: String,
    val avatarUrl: String = "",
)

data class NetEasePlaylist(
    val id: Long,
    val name: String,
    val coverUrl: String,
    val trackCount: Int,
)

@androidx.compose.runtime.Immutable
data class NetEaseTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverUrl: String,
)

data class NetEaseToplist(
    val id: Long,
    val name: String,
    val coverUrl: String,
    val updateFrequency: String = "",
    val trackCount: Int = 0,
)

data class NetEaseUserProfile(
    val uid: Long,
    val nickname: String,
    val avatarUrl: String,
    val level: Int,
    val listenSongs: Int,
    val createDays: Int,
    val follows: Int,
    val followeds: Int,
    val signature: String,
    val levelProgress: Float = 0f,
    val nextPlayCount: Int = 0,
    val nowPlayCount: Int = 0,
    val nowLoginCount: Int = 0,
    val nextLoginCount: Int = 0,
    val vipType: Int = 0,
    val playlistCount: Int = 0,
    /** Official total listening duration in seconds from NetEase listen/data/total; -1 if unavailable. */
    val totalListenSeconds: Long = -1L,
    /** Official weekly listening duration in seconds from NetEase listen/data/realtime/report; -1 if unavailable. */
    val weekListenSeconds: Long = -1L,
)

enum class NetEaseQrStatus { WAITING, CONFIRMING, AUTHORIZED, EXPIRED, ERROR }

data class NetEaseQrCheck(
    val status: NetEaseQrStatus,
    val message: String = "",
)

data class NetEaseSmsResult(
    val success: Boolean,
    val message: String,
    val riskBlocked: Boolean = false,
)

data class NetEaseHeartbeatBatch(
    val tracks: List<NetEaseTrack>,
    val sourceLabel: String,
    val isOfficialIntelligence: Boolean,
)

data class NetEaseComment(
    val commentId: Long,
    val userName: String,
    val avatarUrl: String,
    val content: String,
    val likedCount: Int,
    val timeStr: String,
    val isHot: Boolean,
    val liked: Boolean = false,
)

class NetEaseDirectRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("netease_direct", Context.MODE_PRIVATE)
    private val _account = MutableStateFlow(loadSavedAccount())
    val account: StateFlow<NetEaseAccount?> = _account.asStateFlow()

    val quality: StateFlow<NetEaseQuality> = sharedQualityFlow(prefs)
    private val _quality: MutableStateFlow<NetEaseQuality>
        get() = sharedQualityFlow(prefs)

    private val _likedSongIds = MutableStateFlow(loadSavedLikedSongIds())
    val likedSongIds: StateFlow<Set<Long>> = _likedSongIds.asStateFlow()
    private val recentLikeOverrides = ConcurrentHashMap<Long, Pair<Boolean, Long>>().apply {
        putAll(loadSavedLikeOverrides())
    }

    private fun loadSavedLikedSongIds(): Set<Long> {
        val raw = prefs.getString("liked_song_ids_csv", null).orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > 0L }
            .toSet()
    }

    private fun saveLikedSongIdsCache(ids: Set<Long>) {
        val csv = ids.asSequence().filter { it > 0L }.joinToString(",")
        prefs.edit().putString("liked_song_ids_csv", csv).apply()
    }

    private fun loadSavedLikeOverrides(): Map<Long, Pair<Boolean, Long>> {
        val raw = prefs.getString("liked_overrides_json", null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        val now = System.currentTimeMillis()
        return runCatching {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<Long, Pair<Boolean, Long>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val sid = k.toLongOrNull() ?: continue
                val item = obj.optJSONObject(k) ?: continue
                val wantLike = item.optBoolean("like", true)
                val expireAt = item.optLong("exp", 0L)
                if (sid > 0L && expireAt > now) {
                    out[sid] = wantLike to expireAt
                }
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun saveLikeOverridesCache() {
        val now = System.currentTimeMillis()
        val obj = JSONObject()
        recentLikeOverrides.forEach { (sid, pair) ->
            if (sid > 0L && pair.second > now) {
                obj.put(sid.toString(), JSONObject().put("like", pair.first).put("exp", pair.second))
            }
        }
        prefs.edit().putString("liked_overrides_json", obj.toString()).apply()
    }
    private val heartbeatHistoryLock = Any()
    private val recentHeartbeatSeedIds = LinkedHashSet<Long>()
    private val recentHeartbeatTrackIds = LinkedHashSet<Long>()

    val isLoggedIn: Boolean get() = !musicU().isNullOrBlank() && _account.value != null

    private fun musicU(): String? = prefs.getString("music_u", null)?.takeIf { it.isNotBlank() }
    private fun csrf(): String = prefs.getString("csrf", "").orEmpty()

    private val sessionCookies = ConcurrentHashMap<String, String>()

    private fun deviceId(): String {
        val existing = prefs.getString("device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val generated = (UUID.randomUUID().toString() + UUID.randomUUID().toString())
            .replace("-", "")
            .uppercase()
            .take(52)
        prefs.edit().putString("device_id", generated).apply()
        return generated
    }

    private fun nmtid(): String {
        sessionCookies["NMTID"]?.takeIf { it.isNotBlank() }?.let { return it }
        val existing = prefs.getString("nmtid", null)
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString().replace("-", "").lowercase()
        prefs.edit().putString("nmtid", generated).apply()
        return generated
    }

    private fun nuid(): String {
        val existing = prefs.getString("nuid", null)
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString().replace("-", "").lowercase()
        prefs.edit().putString("nuid", generated).apply()
        return generated
    }

    private fun absorbSessionCookies(setCookies: List<String>) {
        val parsed = extractAuthCookies(setCookies)
        for ((k, v) in parsed) {
            if (!k.equals("MUSIC_U", ignoreCase = true) && v.isNotBlank()) {
                sessionCookies[k] = v
                if (k == "NMTID") prefs.edit().putString("nmtid", v).apply()
            }
        }
    }

    private suspend fun warmupSessionIfNeeded() {
        if (sessionCookies.containsKey("MUSIC_A") && sessionCookies.containsKey("NMTID")) return
        runCatching {
            val conn = URL("https://music.163.com/").openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "GET"
                conn.connectTimeout = 4_000
                conn.readTimeout = 4_000
                conn.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                )
                conn.responseCode
                val cookies = conn.headerFields.entries
                    .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                    .flatMap { it.value.orEmpty() }
                absorbSessionCookies(cookies)
            } finally {
                conn.disconnect()
            }
        }
        // Obtain genuine server-signed anonymous token (`MUSIC_A`) to prevent 8821/462 risk control on SMS & QR login
        if (!sessionCookies.containsKey("MUSIC_A")) {
            val anonResp = postWeapi(
                path = "/weapi/register/anonimous",
                payload = JSONObject().put("username", "MzEwMjcwMDI2Ng=="),
                useAuthCookie = false,
            )
            if (anonResp != null) {
                absorbSessionCookies(anonResp.setCookies)
                val bodyCookies = anonResp.json.optString("cookie")
                if (bodyCookies.isNotBlank()) {
                    for ((k, v) in extractAuthCookies(emptyList(), bodyCookies)) {
                        if (!k.equals("MUSIC_U", ignoreCase = true) && v.isNotBlank()) {
                            sessionCookies[k] = v
                        }
                    }
                }
            }
        }
    }

    private fun loadSavedAccount(): NetEaseAccount? {
        val token = prefs.getString("music_u", null)
        val uid = prefs.getLong("uid", 0L)
        val nickname = prefs.getString("nickname", null)
        if (token.isNullOrBlank() || uid <= 0L || nickname.isNullOrBlank()) return null
        return NetEaseAccount(uid, nickname, prefs.getString("avatar_url", "").orEmpty())
    }

    private fun loadSavedQuality(): NetEaseQuality = runCatching {
        NetEaseQuality.valueOf(prefs.getString("quality", NetEaseQuality.EXHIGH.name)!!)
    }.getOrDefault(NetEaseQuality.EXHIGH)

    private val _autoDowngradeOnCellular = MutableStateFlow(prefs.getBoolean("auto_downgrade_cellular", true))
    val autoDowngradeOnCellular: StateFlow<Boolean> = _autoDowngradeOnCellular.asStateFlow()

    fun setAutoDowngradeOnCellular(enabled: Boolean) {
        _autoDowngradeOnCellular.value = enabled
        prefs.edit().putBoolean("auto_downgrade_cellular", enabled).apply()
    }

    private fun isOnWifi(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun effectiveQuality(preferred: NetEaseQuality = _quality.value): NetEaseQuality {
        if (_autoDowngradeOnCellular.value && !isOnWifi() &&
            (preferred == NetEaseQuality.DOLBY || preferred == NetEaseQuality.LOSSLESS)
        ) {
            return NetEaseQuality.EXHIGH
        }
        return preferred
    }

    fun setQuality(next: NetEaseQuality) {
        _quality.value = next
        prefs.edit().putString("quality", next.name).apply()
    }

    @Volatile
    private var cachedLikedPlaylistId: Long? = prefs.getLong("liked_playlist_id", 0L).takeIf { it > 0L }

    fun logout() {
        cachedLikedPlaylistId = null
        recentLikeOverrides.clear()
        synchronized(heartbeatHistoryLock) {
            recentHeartbeatSeedIds.clear()
            recentHeartbeatTrackIds.clear()
        }
        resolvedUrlCache.clear()
        _likedSongIds.value = emptySet()
        prefs.edit()
            .remove("music_u")
            .remove("csrf")
            .remove("uid")
            .remove("nickname")
            .remove("avatar_url")
            .remove("liked_playlist_id")
            .remove("liked_song_ids_csv")
            .apply()
        _account.value = null
    }

    private enum class QrChannel { WATCH_EAPI_TYPE3, DESKTOP_RAW_TYPE3, WEAPI_TYPE1 }

    @Volatile
    private var qrChannel: QrChannel = QrChannel.WATCH_EAPI_TYPE3

    @Volatile
    private var qrRotationOffset: Int = 0

    suspend fun createQrKey(): String? = withContext(Dispatchers.IO) {
        // Order channels starting from the rotated preference:
        // 1. Wearable EAPI (`os=andrwear` on interface3.music.163.com, type=3) — avoids PC WEAPI -462 "请完成验证操作"
        // 2. Direct Desktop API (`interface.music.163.com`, type=3) — clean non-WEAPI desktop protocol
        // 3. WEAPI fallback (type=1)
        val channels = listOf(QrChannel.WATCH_EAPI_TYPE3, QrChannel.DESKTOP_RAW_TYPE3, QrChannel.WEAPI_TYPE1)
        val start = qrRotationOffset % channels.size
        val ordered = channels.drop(start) + channels.take(start)
        for (ch in ordered) {
            val resp = when (ch) {
                QrChannel.WATCH_EAPI_TYPE3 -> postWatchEapi(
                    apiPath = "/api/login/qrcode/unikey",
                    payload = JSONObject().put("type", "3"),
                    useAuthCookie = false,
                )
                QrChannel.DESKTOP_RAW_TYPE3 -> postDesktopRawForm(
                    apiPath = "/api/login/qrcode/unikey",
                    formParams = mapOf("type" to "3"),
                )
                QrChannel.WEAPI_TYPE1 -> postWeapi(
                    path = "/weapi/login/qrcode/unikey",
                    payload = JSONObject().put("type", 1),
                    useAuthCookie = false,
                    includeAnonymousCookie = false,
                )
            }
            val key = resp?.json?.optString("unikey")?.takeIf { it.isNotBlank() }
            if (key != null) {
                qrChannel = ch
                return@withContext key
            }
        }
        null
    }

    fun qrUrl(unikey: String): String = "https://music.163.com/login?codekey=$unikey"

    suspend fun checkQrLogin(unikey: String): NetEaseQrCheck = withContext(Dispatchers.IO) {
        // Always check with the EXACT SAME protocol & type that created the unikey
        val response = when (qrChannel) {
            QrChannel.WATCH_EAPI_TYPE3 -> postWatchEapi(
                apiPath = "/api/login/qrcode/client/login",
                payload = JSONObject().put("key", unikey).put("type", "3"),
                useAuthCookie = false,
            )
            QrChannel.DESKTOP_RAW_TYPE3 -> postDesktopRawForm(
                apiPath = "/api/login/qrcode/client/login",
                formParams = mapOf("key" to unikey, "type" to "3"),
            )
            QrChannel.WEAPI_TYPE1 -> postWeapi(
                path = "/weapi/login/qrcode/client/login",
                payload = JSONObject().put("key", unikey).put("type", 1),
                useAuthCookie = false,
                includeAnonymousCookie = false,
            )
        } ?: return@withContext NetEaseQrCheck(NetEaseQrStatus.ERROR, "网络异常，请检查网络连接")

        // Always inspect Set-Cookie / body cookie even if code is non-standard
        val cookies = extractAuthCookies(response.setCookies, response.json.optString("cookie"))
        val token = cookies["MUSIC_U"]
        val code = response.json.optInt("code")
        if (!token.isNullOrBlank() && (code == 803 || code == 200)) {
            val prevU = prefs.getString("music_u", null)
            val prevCsrf = prefs.getString("csrf", "")
            prefs.edit()
                .putString("music_u", token)
                .putString("csrf", cookies["__csrf"].orEmpty())
                .apply()
            val profile = refreshAccountInternal(allowCachedFallback = false)
            return@withContext if (profile != null) {
                NetEaseQrCheck(NetEaseQrStatus.AUTHORIZED, "欢迎，${profile.nickname}")
            } else {
                prefs.edit()
                    .putString("music_u", prevU)
                    .putString("csrf", prevCsrf)
                    .apply()
                NetEaseQrCheck(NetEaseQrStatus.ERROR, "已获取凭证，但读取账号失败")
            }
        }

        val msg = response.json.optString("message").ifBlank { response.json.optString("msg") }
        if (code == -462 || code == 8821 || msg.contains("验证操作")) {
            qrRotationOffset = (qrRotationOffset + 1) % 3
            return@withContext NetEaseQrCheck(
                NetEaseQrStatus.EXPIRED,
                "网易云触发风控（$code），请点击刷新自动切换通道，或改用短信/Cookie 登录",
            )
        }

        when (code) {
            800 -> NetEaseQrCheck(NetEaseQrStatus.EXPIRED, "二维码已过期")
            801 -> NetEaseQrCheck(NetEaseQrStatus.WAITING, "请使用网易云音乐 App 扫码")
            802 -> NetEaseQrCheck(NetEaseQrStatus.CONFIRMING, "已扫码，请在手机上确认登录")
            803 -> NetEaseQrCheck(NetEaseQrStatus.ERROR, "登录成功但未收到凭证，请点击刷新重试")
            else -> NetEaseQrCheck(NetEaseQrStatus.ERROR, msg.ifBlank { "登录状态异常（$code）" })
        }
    }

    suspend fun sendSmsCaptcha(
        phone: String,
        countryCode: String = "86",
    ): NetEaseSmsResult = withContext(Dispatchers.IO) {
        val cleanPhone = normalizePhoneNumber(phone)
        val cleanCode = normalizeCountryCode(countryCode)
        if (cleanPhone.length < 6) {
            return@withContext NetEaseSmsResult(false, "请输入正确的手机号")
        }
        // 1st attempt: Wearable EAPI gateway (`os=andrwear` + `secrete=music_middleuser_andrwarelogin`)
        // Bypasses NetEase PC/Mobile -462 / 8821 "网络环境有风险" risk control.
        val watchPayload = JSONObject()
            .put("cellphone", cleanPhone)
            .put("ctcode", cleanCode)
            .put("secrete", WATCH_SECRET)
        var resp = postWatchEapi(
            apiPath = "/api/sms/captcha/sent",
            payload = watchPayload,
            useAuthCookie = false,
        )
        var firstCode = resp?.json?.optInt("code", -1) ?: -1

        // Fallback to standard mobile EAPI / WEAPI only if wearable gateway failed to return 200 / rate-limit
        if (resp == null || (firstCode != 200 && firstCode != 400 && firstCode != 405)) {
            warmupSessionIfNeeded()
            val payload = JSONObject()
                .put("cellphone", cleanPhone)
                .put("ctcode", cleanCode)
            val eapiResp = postEapi(
                apiPath = "/api/sms/captcha/sent",
                payload = payload,
                useAuthCookie = false,
                mobileProfile = true,
            )
            if (eapiResp != null && (resp == null || eapiResp.json.optInt("code", -1) == 200)) {
                resp = eapiResp
                firstCode = eapiResp.json.optInt("code", -1)
            }
            if (resp == null || (firstCode != 200 && firstCode != 400 && firstCode != 405)) {
                val fallback = postWeapi(
                    path = "/weapi/sms/captcha/sent",
                    payload = JSONObject(payload.toString()),
                    useAuthCookie = false,
                )
                if (fallback != null && (resp == null || fallback.json.optInt("code", -1) == 200)) {
                    resp = fallback
                }
            }
        }
        val finalResp = resp ?: return@withContext NetEaseSmsResult(false, "网络异常，无法发送验证码")

        val code = finalResp.json.optInt("code", -1)
        val msg = finalResp.json.optString("message").ifBlank { finalResp.json.optString("msg") }
        val isRisk = code == 8821 || code == 8810 || code == 462 || code == -462 || msg.contains("风险") || msg.contains("验证")
        when {
            code == 200 -> NetEaseSmsResult(true, "验证码已发送，请查收短信")
            isRisk -> NetEaseSmsResult(false, msg.ifBlank { "网易云触发安全风控，请改用扫码或 Cookie 登录" }, riskBlocked = true)
            code == 400 || code == 405 -> NetEaseSmsResult(false, msg.ifBlank { "发送过于频繁，请稍后再试" })
            else -> NetEaseSmsResult(false, msg.ifBlank { "验证码发送失败（$code）" })
        }
    }

    suspend fun loginWithPhoneCaptcha(
        phone: String,
        captcha: String,
        countryCode: String = "86",
    ): NetEaseSmsResult = loginWithPhoneCaptchaInternal(phone, captcha, countryCode)

    private suspend fun loginWithPhoneCaptchaInternal(
        phone: String,
        captcha: String,
        countryCode: String,
    ): NetEaseSmsResult = withContext(Dispatchers.IO) {
        val cleanPhone = normalizePhoneNumber(phone)
        val cleanCode = normalizeCountryCode(countryCode)
        val cleanCaptcha = captcha.filter { it.isDigit() }
        if (cleanPhone.length < 6) {
            return@withContext NetEaseSmsResult(false, "请输入正确的手机号")
        }
        if (cleanCaptcha.length < 4) {
            return@withContext NetEaseSmsResult(false, "请输入短信验证码")
        }

        // 1st attempt: Wearable EAPI gateway (`/api/login/cellphone`, same os=andrwear device as captcha/sent)
        var resp = postWatchEapi(
            apiPath = "/api/login/cellphone",
            payload = JSONObject()
                .put("phone", cleanPhone)
                .put("countrycode", cleanCode)
                .put("captcha", cleanCaptcha),
            useAuthCookie = false,
        )
        var code = resp?.json?.optInt("code", -1) ?: -1

        // 2nd attempt: Mobile/Desktop EAPI fallback if wearable didn't return 200 or wrong-code 503
        if (resp == null || (code != 200 && code != 503)) {
            warmupSessionIfNeeded()
            val payload = JSONObject()
                .put("phone", cleanPhone)
                .put("countrycode", cleanCode)
                .put("captcha", cleanCaptcha)
                .put("rememberLogin", "true")
                .put("type", "1")
                .put("https", "true")
            val mobileResp = postEapi(
                apiPath = "/api/w/login/cellphone",
                payload = JSONObject(payload.toString()),
                useAuthCookie = false,
                mobileProfile = true,
            )
            if (mobileResp != null && (resp == null || mobileResp.json.optInt("code", -1) == 200)) {
                resp = mobileResp
                code = mobileResp.json.optInt("code", -1)
            }
            if (resp == null || (code != 200 && code != 503)) {
                val webResp = postWeapi(
                    path = "/weapi/login/cellphone",
                    payload = JSONObject(payload.toString()),
                    useAuthCookie = false,
                )
                if (webResp != null && (resp == null || webResp.json.optInt("code", -1) == 200)) {
                    resp = webResp
                    code = webResp.json.optInt("code", -1)
                }
            }
        }
        val finalResp = resp ?: return@withContext NetEaseSmsResult(false, "网络异常，登录失败")
        val msg = finalResp.json.optString("message").ifBlank { finalResp.json.optString("msg") }
        val isRisk = code == 8821 || code == 8810 || code == 462 || code == -462 || msg.contains("风险")
        if (isRisk) {
            return@withContext NetEaseSmsResult(
                false,
                "${msg.ifBlank { "网易云检测到网络环境存在风险" }}（可改用下方扫码或 Cookie 登录）",
                riskBlocked = true,
            )
        }
        if (code == 503) {
            return@withContext NetEaseSmsResult(false, msg.ifBlank { "验证码错误或已过期" })
        }
        if (code != 200) {
            return@withContext NetEaseSmsResult(false, msg.ifBlank { "登录失败（$code）" })
        }

        val cookies = extractAuthCookies(finalResp.setCookies, finalResp.json.optString("cookie"))
        val token = cookies["MUSIC_U"]
        if (token.isNullOrBlank()) {
            return@withContext NetEaseSmsResult(false, "登录成功但未收到凭证，请重试或改用扫码登录")
        }
        val prevU = prefs.getString("music_u", null)
        val prevCsrf = prefs.getString("csrf", "")
        prefs.edit()
            .putString("music_u", token)
            .putString("csrf", cookies["__csrf"].orEmpty())
            .apply()
        val profile = refreshAccountInternal(allowCachedFallback = false)
        return@withContext if (profile != null) {
            NetEaseSmsResult(true, "欢迎，${profile.nickname}")
        } else {
            prefs.edit()
                .putString("music_u", prevU)
                .putString("csrf", prevCsrf)
                .apply()
            NetEaseSmsResult(false, "已获取凭证，但读取账号失败")
        }
    }

    suspend fun loginWithCookie(rawInput: String): NetEaseSmsResult = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return@withContext NetEaseSmsResult(false, "请粘贴 MUSIC_U 或完整 Cookie")
        }
        val parsed = extractAuthCookies(emptyList(), trimmed)
        val token = parsed["MUSIC_U"] ?: trimmed.takeIf { '=' !in it && it.length >= 24 }
        if (token.isNullOrBlank()) {
            return@withContext NetEaseSmsResult(false, "未识别到有效的 MUSIC_U 凭证")
        }
        val prevU = prefs.getString("music_u", null)
        val prevCsrf = prefs.getString("csrf", "")
        prefs.edit()
            .putString("music_u", token)
            .putString("csrf", parsed["__csrf"].orEmpty())
            .apply()
        val profile = refreshAccountInternal(allowCachedFallback = false)
        if (profile != null) {
            NetEaseSmsResult(true, "欢迎，${profile.nickname}")
        } else {
            prefs.edit()
                .putString("music_u", prevU)
                .putString("csrf", prevCsrf)
                .apply()
            NetEaseSmsResult(false, "Cookie 无效或已过期，请重新获取")
        }
    }

    suspend fun refreshAccount(): NetEaseAccount? = withContext(Dispatchers.IO) {
        if (musicU().isNullOrBlank()) return@withContext null
        refreshAccountInternal(allowCachedFallback = true)
    }

    private suspend fun refreshAccountInternal(allowCachedFallback: Boolean = true): NetEaseAccount? {
        val response = postWeapi("/weapi/w/nuser/account/get", JSONObject())
            ?.takeIf { it.json.optJSONObject("profile") != null || it.json.optJSONObject("account") != null }
            ?: postWatchEapi("/api/w/nuser/account/get", JSONObject(), useAuthCookie = true)
            ?: return if (allowCachedFallback) _account.value else null
        val profile = response.json.optJSONObject("profile")
        val accountObj = response.json.optJSONObject("account")
        val uid = profile?.optLong("userId")?.takeIf { it > 0L }
            ?: accountObj?.optLong("id")?.takeIf { it > 0L }
            ?: return null
        val nickname = profile?.optString("nickname").orEmpty().ifBlank { "网易云用户" }
        val avatar = normalizeCoverUrl(profile?.optString("avatarUrl").orEmpty())
        val saved = NetEaseAccount(uid, nickname, avatar)
        val prevUid = prefs.getLong("uid", 0L)
        if (prevUid != 0L && prevUid != uid) {
            cachedLikedPlaylistId = null
            recentLikeOverrides.clear()
            resolvedUrlCache.clear()
            _likedSongIds.value = emptySet()
            prefs.edit()
                .remove("liked_playlist_id")
                .remove("liked_song_ids_csv")
                .remove("liked_overrides_json")
                .apply()
        }
        prefs.edit()
            .putLong("uid", uid)
            .putString("nickname", nickname)
            .putString("avatar_url", avatar)
            .apply()
        _account.value = saved
        return saved
    }

    suspend fun fetchPlaylists(): List<NetEasePlaylist> = withContext(Dispatchers.IO) {
        val uid = _account.value?.uid ?: refreshAccountInternal()?.uid ?: return@withContext emptyList()
        val results = mutableListOf<NetEasePlaylist>()
        val seenIds = HashSet<Long>()
        var offset = 0
        val pageSize = 100
        while (offset < 1000) {
            val payload = JSONObject()
                .put("uid", uid)
                .put("limit", pageSize)
                .put("offset", offset)
                .put("includeVideo", false)
            val response = postWeapi(
                path = "/weapi/user/playlist",
                payload = payload,
            )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONArray("playlist") != null }
                ?: postEapi(
                    apiPath = "/api/user/playlist",
                    payload = payload,
                    useAuthCookie = true,
                    mobileProfile = true,
                )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONArray("playlist") != null }
                ?: break
            val array = response.json.optJSONArray("playlist") ?: break
            if (array.length() == 0) break
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val id = obj.optLong("id")
                if (id <= 0L || !seenIds.add(id)) continue
                results.add(
                    NetEasePlaylist(
                        id = id,
                        name = obj.optString("name").ifBlank { "未命名歌单" },
                        coverUrl = normalizeCoverUrl(obj.optString("coverImgUrl")),
                        trackCount = obj.optInt("trackCount"),
                    ),
                )
            }
            val hasMore = response.json.optBoolean("more", array.length() >= pageSize)
            if (!hasMore || array.length() < pageSize) break
            offset += array.length()
        }
        results
    }

    suspend fun fetchDailyRecommend(): List<NetEaseTrack> = withContext(Dispatchers.IO) {
        val response = postWeapi("/weapi/v3/discovery/recommend/songs", JSONObject())
            ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: postEapi("/api/v3/discovery/recommend/songs", JSONObject(), useAuthCookie = true, mobileProfile = true)
                ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: return@withContext emptyList()
        val songs = response.json.optJSONObject("data")?.optJSONArray("dailySongs")
            ?: response.json.optJSONArray("recommend")
            ?: return@withContext emptyList()
        parseTracks(songs)
    }

    suspend fun fetchLikedPlaylistId(forceRefresh: Boolean = false): Long? = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedLikedPlaylistId?.let { return@withContext it }
        }
        val uid = _account.value?.uid ?: refreshAccountInternal()?.uid ?: return@withContext null
        val payload = JSONObject()
            .put("uid", uid)
            .put("limit", 30)
            .put("offset", 0)
            .put("includeVideo", false)
        val resp = postEapi(
            apiPath = "/api/user/playlist",
            payload = payload,
            useAuthCookie = true,
            mobileProfile = true,
        )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONArray("playlist") != null }
            ?: postWeapi(
                path = "/weapi/user/playlist",
                payload = payload,
            )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONArray("playlist") != null }
            ?: postWatchEapi(
                apiPath = "/api/user/playlist",
                payload = payload,
                useAuthCookie = true,
            )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONArray("playlist") != null }
            ?: return@withContext null
        val array = resp.json.optJSONArray("playlist") ?: return@withContext null
        var ownedSpecialId: Long? = null
        var anySpecialId: Long? = null
        var ownedNameMatchId: Long? = null
        var firstOwnedId: Long? = null
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optLong("id")
            if (id <= 0L) continue
            val creatorId = obj.optLong("userId", obj.optJSONObject("creator")?.optLong("userId") ?: 0L)
            val isOwned = creatorId == uid || creatorId == 0L
            if (isOwned && firstOwnedId == null) firstOwnedId = id
            if (obj.optInt("specialType", 0) == 5) {
                if (isOwned && ownedSpecialId == null) ownedSpecialId = id
                if (anySpecialId == null) anySpecialId = id
            }
            val name = obj.optString("name")
            if (isOwned && name.contains("喜欢的音乐") && ownedNameMatchId == null) {
                ownedNameMatchId = id
            }
        }
        val resolved = ownedSpecialId ?: ownedNameMatchId ?: anySpecialId ?: firstOwnedId
        if (resolved != null) {
            cachedLikedPlaylistId = resolved
            prefs.edit().putLong("liked_playlist_id", resolved).apply()
        }
        resolved
    }

    suspend fun fetchLikedSongIds(): List<Long> = withContext(Dispatchers.IO) {
        val uid = _account.value?.uid ?: refreshAccountInternal()?.uid ?: return@withContext emptyList()
        val payload = JSONObject()
            .put("uid", uid)
            .put("timestamp", System.currentTimeMillis())
        val resp = postEapi(
            apiPath = "/api/song/like/get",
            payload = payload,
            useAuthCookie = true,
            mobileProfile = true,
        )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONArray("ids") != null }
            ?: postWeapi(
                path = "/weapi/likelist",
                payload = payload,
            )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONArray("ids") != null }
            ?: postWatchEapi(
                apiPath = "/api/song/like/get",
                payload = payload,
                useAuthCookie = true,
            )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONArray("ids") != null }

        val ids = ArrayList<Long>()
        val idsArray = resp?.json?.optJSONArray("ids")
        if (idsArray != null) {
            for (i in 0 until idsArray.length()) {
                val id = idsArray.optLong(i)
                if (id > 0L) ids.add(id)
            }
        }
        // Always also check the real "我喜欢的音乐" playlist when ids is empty OR when pending like
        // overrides exist (because /api/song/like/get is heavily CDN-cached on NetEase servers).
        if (ids.isEmpty() || recentLikeOverrides.isNotEmpty()) {
            val likedPid = fetchLikedPlaylistId()
            if (likedPid != null) {
                val detail = postEapi(
                    apiPath = "/api/v6/playlist/detail",
                    payload = JSONObject().put("id", likedPid).put("n", 1000).put("s", 0),
                    useAuthCookie = true,
                    mobileProfile = true,
                )?.takeIf { it.json.optInt("code", -1) == 200 }
                    ?: postWeapi(
                        path = "/weapi/v6/playlist/detail",
                        payload = JSONObject().put("id", likedPid).put("n", 1000).put("s", 0),
                    )?.takeIf { it.json.optInt("code", -1) == 200 }
                val trackIds = detail?.json?.optJSONObject("playlist")?.optJSONArray("trackIds")
                if (trackIds != null && trackIds.length() > 0) {
                    val playlistIds = LinkedHashSet<Long>(trackIds.length())
                    for (i in 0 until trackIds.length()) {
                        val tid = trackIds.optJSONObject(i)?.optLong("id") ?: 0L
                        if (tid > 0L) playlistIds.add(tid)
                    }
                    if (ids.isEmpty()) {
                        ids.addAll(playlistIds)
                    } else {
                        // Prefer playlist trackIds when it has fresher additions not yet in CDN-cached likelist
                        val existing = ids.toHashSet()
                        for (tid in playlistIds) {
                            if (existing.add(tid)) ids.add(tid)
                        }
                    }
                }
            }
        }
        val now = System.currentTimeMillis()
        val serverSet = ids.toSet()
        if (serverSet.isNotEmpty()) {
            // Only retire pending overrides once expired OR the server list agrees with the mutation.
            val beforeSize = recentLikeOverrides.size
            recentLikeOverrides.entries.removeIf { (sid, override) ->
                val (wantLike, expireAt) = override
                now >= expireAt || (wantLike && sid in serverSet) || (!wantLike && sid !in serverSet)
            }
            if (recentLikeOverrides.size != beforeSize) saveLikeOverridesCache()
            // Silently re-sync any still-unconfirmed overrides against the user's liked playlist
            if (recentLikeOverrides.isNotEmpty()) {
                val pid = fetchLikedPlaylistId()
                if (pid != null && pid > 0L) {
                    recentLikeOverrides.entries.take(5).forEach { (sid, pair) ->
                        val (wantLike, expireAt) = pair
                        if (now < expireAt) {
                            runCatching { manipulatePlaylistTrack(pid, sid, add = wantLike) }
                        }
                    }
                }
            }
        } else {
            val beforeSize = recentLikeOverrides.size
            recentLikeOverrides.entries.removeIf { now >= it.value.second }
            if (recentLikeOverrides.size != beforeSize) saveLikeOverridesCache()
        }
        if (serverSet.isNotEmpty() || (resp != null && _likedSongIds.value.isEmpty())) {
            val merged = mergeLikedSongIds(serverSet, recentLikeOverrides, now)
            _likedSongIds.value = merged
            saveLikedSongIdsCache(merged)
        }
        ids
    }

    suspend fun refreshLikedSongIds(): Set<Long> = withContext(Dispatchers.IO) {
        if (!isLoggedIn) return@withContext emptySet()
        fetchLikedSongIds()
        _likedSongIds.value
    }

    private suspend fun manipulatePlaylistTrack(
        playlistId: Long,
        songId: Long,
        add: Boolean,
    ): Boolean {
        if (playlistId <= 0L || songId <= 0L || musicU().isNullOrBlank()) return false
        val op = if (add) "add" else "del"
        val payload = JSONObject()
            .put("op", op)
            .put("pid", playlistId)
            .put("trackIds", "[$songId]")
            .put("imme", "true")
        fun isAccepted(resp: WeapiResponse?): Boolean {
            val json = resp?.json ?: return false
            val code = json.optInt("code", -1)
            val status = json.optInt("status", 200)
            val bodyCode = json.optJSONObject("body")?.optInt("code", 200) ?: 200
            if (status == 512 || code == 512 || bodyCode == 512) return false
            val topOk = code == 200 || (add && code == 502)
            val bodyOk = bodyCode == 200 || (add && bodyCode == 502)
            return topOk && bodyOk
        }
        val ok = isAccepted(postEapi("/api/playlist/manipulate/tracks", payload, useAuthCookie = true, mobileProfile = true)) ||
            isAccepted(postEapi("/api/playlist/manipulate/tracks", payload, useAuthCookie = true, mobileProfile = false)) ||
            isAccepted(postWatchEapi("/api/playlist/manipulate/tracks", payload, useAuthCookie = true)) ||
            isAccepted(postWeapi("/weapi/playlist/manipulate/tracks", payload, useAuthCookie = true))
        return ok
    }

    /**
     * Likes or unlikes a song in NetEase Cloud Music using the official `/api/song/like` mobile EAPI
     * contract (string `trackId` / `like` / `time=3`, avoiding `/api/radio/like` Private FM channel
     * which returns 200 without persisting to "我喜欢的音乐"), with playlist manipulation fallback
     * only if `/api/song/like` fails.
     */
    suspend fun toggleLikeSong(songId: Long, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (songId <= 0L || musicU().isNullOrBlank()) return@withContext false
        // Use native Boolean `like` + Long `trackId` across both /api/radio/like (official NeteaseCloudMusicApi
        // contract) and /api/song/like, AND always synchronize directly against the user's real "我喜欢的音乐" playlist.
        val radioLikePayload = JSONObject()
            .put("alg", "itembased")
            .put("trackId", songId)
            .put("like", like)
            .put("time", "3")
        val songLikePayload = JSONObject()
            .put("trackId", songId)
            .put("like", like)
            .put("time", 3)
            .put("alg", "itembased")

        var likedPlaylistId = fetchLikedPlaylistId()
        var playlistOk = if (likedPlaylistId != null && likedPlaylistId > 0L) {
            manipulatePlaylistTrack(likedPlaylistId, songId, add = like)
        } else {
            false
        }
        if (!playlistOk) {
            val refreshedId = fetchLikedPlaylistId(forceRefresh = true)
            if (refreshedId != null && refreshedId > 0L && refreshedId != likedPlaylistId) {
                likedPlaylistId = refreshedId
                playlistOk = manipulatePlaylistTrack(refreshedId, songId, add = like)
            }
        }

        val radioOrSongLikeOk = postWeapi("/weapi/radio/like", radioLikePayload, useAuthCookie = true)
            ?.takeIf { it.json.optInt("code", -1) == 200 } != null ||
            postEapi("/api/radio/like", radioLikePayload, useAuthCookie = true, mobileProfile = true)
                ?.takeIf { it.json.optInt("code", -1) == 200 } != null ||
            postEapi("/api/song/like", songLikePayload, useAuthCookie = true, mobileProfile = true)
                ?.takeIf { it.json.optInt("code", -1) == 200 } != null ||
            postWatchEapi("/api/song/like", songLikePayload, useAuthCookie = true)
                ?.takeIf { it.json.optInt("code", -1) == 200 } != null

        val persisted = playlistOk || radioOrSongLikeOk
        if (persisted) {
            recentLikeOverrides[songId] = like to (System.currentTimeMillis() + LIKE_OVERRIDE_GRACE_MS)
            saveLikeOverridesCache()
            val updated = if (like) _likedSongIds.value + songId else _likedSongIds.value - songId
            _likedSongIds.value = updated
            saveLikedSongIdsCache(updated)
            true
        } else {
            false
        }
    }

    /**
     * Fetches official hot and recent comments for a NetEase song (`R_SO_4_{songId}`).
     */
    suspend fun fetchSongComments(songId: Long, limit: Int = 20): List<NetEaseComment> = withContext(Dispatchers.IO) {
        if (songId <= 0L) return@withContext emptyList()
        val payload = JSONObject()
            .put("rid", "R_SO_4_$songId")
            .put("limit", limit.coerceIn(1, 50))
            .put("offset", 0)
            .put("beforeTime", 0)
        val resp = postWeapi(
            path = "/weapi/v1/resource/comments/R_SO_4_$songId",
            payload = payload,
            useAuthCookie = !musicU().isNullOrBlank(),
        ) ?: postEapi(
            apiPath = "/api/v1/resource/comments/R_SO_4_$songId",
            payload = payload,
            useAuthCookie = !musicU().isNullOrBlank(),
            mobileProfile = true,
        ) ?: return@withContext emptyList()
        parseCommentsResponse(resp.json)
    }

    /**
     * Likes or unlikes a NetEase song comment via official `/api/v1/comment/like` (or `/unlike`)
     * EAPI endpoints with WEAPI fallback.
     */
    suspend fun toggleLikeComment(
        songId: Long,
        commentId: Long,
        like: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        if (songId <= 0L || commentId <= 0L || musicU().isNullOrBlank()) return@withContext false
        val action = if (like) "like" else "unlike"
        val payload = JSONObject()
            .put("threadId", "R_SO_4_$songId")
            .put("commentId", commentId)
        val resp = postEapi("/api/v1/comment/$action", payload, useAuthCookie = true, mobileProfile = true)
            ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: postEapi("/api/v1/comment/$action", payload, useAuthCookie = true, mobileProfile = false)
                ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: postWatchEapi("/api/v1/comment/$action", payload, useAuthCookie = true)
                ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: postWeapi("/weapi/v1/comment/$action", payload, useAuthCookie = true)
                ?.takeIf { it.json.optInt("code", -1) == 200 }
        resp != null
    }

    /**
     * Posts a new comment on a NetEase song (`R_SO_4_{songId}`) via official `/api/resource/comments/add`
     * with WEAPI fallback. Returns the created [NetEaseComment] on success, or null on failure.
     */
    suspend fun postSongComment(
        songId: Long,
        content: String,
    ): NetEaseComment? = withContext(Dispatchers.IO) {
        val trimmed = content.trim()
        if (songId <= 0L || trimmed.isBlank() || musicU().isNullOrBlank()) return@withContext null
        val payload = JSONObject()
            .put("threadId", "R_SO_4_$songId")
            .put("content", trimmed)
        val resp = postEapi("/api/resource/comments/add", payload, useAuthCookie = true, mobileProfile = true)
            ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: postEapi("/api/resource/comments/add", payload, useAuthCookie = true, mobileProfile = false)
                ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: postWeapi("/weapi/resource/comments/add", payload, useAuthCookie = true)
                ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: return@withContext null
        val commentObj = resp.json.optJSONObject("comment")
        val cid = commentObj?.optLong("commentId") ?: System.currentTimeMillis()
        val user = commentObj?.optJSONObject("user")
        NetEaseComment(
            commentId = cid,
            userName = user?.optString("nickname").orEmpty().ifBlank { _account.value?.nickname ?: "我" },
            avatarUrl = normalizeCoverUrl(user?.optString("avatarUrl").orEmpty()),
            content = commentObj?.optString("content").orEmpty().ifBlank { trimmed },
            likedCount = 0,
            timeStr = "刚刚",
            isHot = false,
            liked = false,
        )
    }

    suspend fun fetchPersonalFmTracks(): List<NetEaseTrack> = withContext(Dispatchers.IO) {
        val resp = postEapi(
            apiPath = "/api/v1/radio/get",
            payload = JSONObject(),
            useAuthCookie = true,
            mobileProfile = true,
        ) ?: postWatchEapi(
            apiPath = "/api/v1/radio/get",
            payload = JSONObject(),
            useAuthCookie = true,
        ) ?: postWeapi(
            path = "/weapi/v1/radio/get",
            payload = JSONObject(),
        ) ?: return@withContext emptyList()
        val data = resp.json.optJSONArray("data") ?: return@withContext emptyList()
        parseTracks(data)
    }

    /**
     * NetEase `/api/v1/radio/get` returns only 3 tracks per request. Fetches multiple rounds
     * and deduplicates against [excludeIds] so Personal FM immediately starts with a rich queue
     * and auto-refills cleanly without repeating.
     */
    suspend fun fetchPersonalFmBatch(
        targetCount: Int = 12,
        excludeIds: Set<Long> = emptySet(),
    ): List<NetEaseTrack> = withContext(Dispatchers.IO) {
        val result = ArrayList<NetEaseTrack>(targetCount)
        val seen = HashSet<Long>(excludeIds)
        val maxRounds = ((targetCount + 2) / 3).coerceIn(2, 6)
        for (round in 0 until maxRounds) {
            coroutineContext.ensureActive()
            val batch = fetchPersonalFmTracks()
            if (batch.isEmpty()) break
            var addedThisRound = 0
            for (tr in batch) {
                if (seen.add(tr.id)) {
                    result.add(tr)
                    addedThisRound++
                }
            }
            if (result.size >= targetCount) break
            if (addedThisRound == 0 && round >= 1) break
        }
        result
    }

    /**
     * Fetches official top/hot songs for a specific artist (e.g. JJ Lin / 林俊杰 artistId = 3684L)
     * with automatic fallback to NetEase artist-filtered search.
     */
    private fun isStudioAlbumTrack(track: NetEaseTrack): Boolean {
        val hay = "${track.title} ${track.album}".lowercase()
        val blockedKeywords = listOf(
            "live", "现场", "演唱会", "巡演", "concert", "tour",
            "伴奏", "instrumental", "纯音乐", "karaoke", "ktv",
            "dj", "remix", "翻唱", "cover", "demo", "试听", "片段",
            "音乐会", "晚会", "跨年", "盛典", "春晚", "音乐节",
            "梦想的声音", "天赐的声音", "声生不息", "我是歌手", "歌手",
            "中国好声音", "我们的歌", "时光音乐会", "unplugged", "不插电",
            "medley", "串烧", "acoustic session",
        )
        return blockedKeywords.none { kw -> hay.contains(kw) }
    }

    suspend fun fetchArtistTopTracks(
        artistId: Long,
        artistName: String,
        shuffle: Boolean = true,
        studioOnly: Boolean = true,
    ): List<NetEaseTrack> = withContext(Dispatchers.IO) {
        val collected = ArrayList<NetEaseTrack>()
        val seen = HashSet<Long>()

        val topPayload = JSONObject().put("id", artistId)
        val topResp = postEapi("/api/v1/artist/top/song", topPayload, useAuthCookie = true, mobileProfile = true)
            ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: postWeapi("/weapi/v1/artist/top/song", topPayload)
                ?.takeIf { it.json.optInt("code", -1) == 200 }
        topResp?.json?.optJSONArray("songs")?.let(::parseTracks).orEmpty().forEach { tr ->
            if (seen.add(tr.id)) collected.add(tr)
        }

        val allPayload = JSONObject()
            .put("id", artistId)
            .put("order", "hot")
            .put("limit", 200)
            .put("offset", 0)
        val allResp = postEapi("/api/v1/artist/songs", allPayload, useAuthCookie = true, mobileProfile = true)
            ?.takeIf { it.json.optInt("code", -1) == 200 }
            ?: postWeapi("/weapi/v1/artist/songs", allPayload)
                ?.takeIf { it.json.optInt("code", -1) == 200 }
        allResp?.json?.optJSONArray("songs")?.let(::parseTracks).orEmpty().forEach { tr ->
            if (seen.add(tr.id)) collected.add(tr)
        }

        if (collected.size < 20 && artistName.isNotBlank()) {
            val searched = searchTracks(artistName, limit = 80, offset = 0)
            val filtered = searched.filter { tr ->
                tr.artist.contains(artistName, ignoreCase = true) ||
                    (artistId == 3684L && tr.artist.contains("JJ Lin", ignoreCase = true))
            }.ifEmpty { searched }
            for (tr in filtered) {
                if (seen.add(tr.id)) collected.add(tr)
            }
        }

        // Deduplicate by normalized studio title so alternate album re-issues don't repeat back-to-back
        val studioFiltered = if (studioOnly) {
            val byTitle = LinkedHashMap<String, NetEaseTrack>()
            for (tr in collected) {
                if (!isStudioAlbumTrack(tr)) continue
                val normTitle = tr.title.trim().lowercase()
                if (normTitle !in byTitle) byTitle[normTitle] = tr
            }
            byTitle.values.toList().ifEmpty { collected }
        } else {
            collected
        }

        if (!shuffle || studioFiltered.size <= 2) {
            studioFiltered
        } else {
            val topPoolSize = minOf(12, studioFiltered.size)
            val openerIndex = (0 until topPoolSize).random()
            val opener = studioFiltered[openerIndex]
            val rest = studioFiltered.filterIndexed { idx, _ -> idx != openerIndex }.shuffled()
            listOf(opener) + rest
        }
    }

    /**
     * Fetches personalized Heartbeat Mode (心动模式) recommendations using NetEase's official
     * `/api/playmode/intelligence/list` (EAPI) and `/weapi/playmode/intelligence/list` (WEAPI),
     * rotating across unvisited liked seeds, deduplicating recent recommendations, and mixing
     * fresh order so refreshing or infinite playback never gets stuck on the same few songs.
     */
    suspend fun fetchHeartbeatTracks(
        seedSongId: Long? = null,
        playlistId: Long? = null,
        excludeIds: Set<Long> = emptySet(),
    ): NetEaseHeartbeatBatch = withContext(Dispatchers.IO) {
        val uid = _account.value?.uid ?: refreshAccountInternal()?.uid
            ?: return@withContext NetEaseHeartbeatBatch(emptyList(), "请先登录网易云账号", false)

        val targetPlaylistId = playlistId?.takeIf { it > 0L } ?: fetchLikedPlaylistId()
        var likedIds = fetchLikedSongIds()
        if (likedIds.isEmpty() && targetPlaylistId != null) {
            val detail = postWeapi(
                path = "/weapi/v6/playlist/detail",
                payload = JSONObject().put("id", targetPlaylistId).put("n", 200).put("s", 0),
            )
            val trackIds = detail?.json?.optJSONObject("playlist")?.optJSONArray("trackIds")
            if (trackIds != null) {
                val extracted = ArrayList<Long>(trackIds.length())
                for (i in 0 until trackIds.length()) {
                    val tid = trackIds.optJSONObject(i)?.optLong("id") ?: 0L
                    if (tid > 0L) extracted.add(tid)
                }
                likedIds = extracted
            }
        }

        val recentSeedsSnapshot: Set<Long>
        val recentTracksSnapshot: Set<Long>
        synchronized(heartbeatHistoryLock) {
            if (likedIds.isNotEmpty() && recentHeartbeatSeedIds.size >= likedIds.size) {
                recentHeartbeatSeedIds.clear()
            }
            recentSeedsSnapshot = recentHeartbeatSeedIds.toSet()
            recentTracksSnapshot = recentHeartbeatTrackIds.toSet()
        }

        val candidateSeeds = buildList {
            if (seedSongId != null && seedSongId > 0L) add(seedSongId)
            if (likedIds.isNotEmpty()) {
                val freshSeeds = likedIds.filter { it !in recentSeedsSnapshot && it !in this }.shuffled()
                for (s in freshSeeds.take(2)) add(s)
                if (size < 2) {
                    for (s in likedIds.filter { it !in this }.shuffled().take(2 - size)) add(s)
                }
            }
        }

        val pool = ArrayList<NetEaseTrack>()
        val poolSeen = HashSet<Long>()
        val usedSeeds = ArrayList<Long>()

        for (candidateSeed in candidateSeeds.take(2)) {
            coroutineContext.ensureActive()
            val payload = JSONObject()
                .put("songId", candidateSeed)
                .put("type", "fromPlayOne")
                .put("startMusicId", candidateSeed)
                .put("count", 2)
            if (targetPlaylistId != null && targetPlaylistId > 0L) {
                payload.put("playlistId", targetPlaylistId)
            }

            val responses = listOf(
                suspend { postEapi("/api/playmode/intelligence/list", payload, useAuthCookie = true, mobileProfile = true) },
                suspend { postEapi("/api/playmode/intelligence/list", payload, useAuthCookie = true, mobileProfile = false) },
                suspend { postWatchEapi("/api/playmode/intelligence/list", payload, useAuthCookie = true) },
                suspend { postWeapi("/weapi/playmode/intelligence/list", payload, useAuthCookie = true) },
            )
            for (call in responses) {
                val resp = call() ?: continue
                if (resp.json.optInt("code", -1) != 200) continue
                val data = resp.json.optJSONArray("data") ?: continue
                val parsed = parseIntelligenceTracks(data)
                if (parsed.isNotEmpty()) {
                    usedSeeds.add(candidateSeed)
                    for (tr in parsed) {
                        if (poolSeen.add(tr.id)) pool.add(tr)
                    }
                    break
                }
            }
        }

        if (pool.isNotEmpty()) {
            val freshTracks = pool.filter { it.id !in excludeIds && it.id !in recentTracksSnapshot }.shuffled()
            val nonExcludedRepeat = pool.filter { it.id !in excludeIds && it.id in recentTracksSnapshot }.shuffled()
            val ordered = when {
                freshTracks.size >= 12 -> freshTracks
                freshTracks.isNotEmpty() -> freshTracks + nonExcludedRepeat
                nonExcludedRepeat.isNotEmpty() -> nonExcludedRepeat
                else -> pool.shuffled()
            }
            val finalTracks = if (seedSongId != null && seedSongId > 0L) {
                val explicit = ordered.firstOrNull { it.id == seedSongId }
                if (explicit != null) listOf(explicit) + ordered.filter { it.id != seedSongId } else ordered
            } else {
                ordered
            }
            synchronized(heartbeatHistoryLock) {
                usedSeeds.forEach { recentHeartbeatSeedIds.add(it) }
                while (recentHeartbeatSeedIds.size > 40) {
                    val first = recentHeartbeatSeedIds.firstOrNull() ?: break
                    recentHeartbeatSeedIds.remove(first)
                }
                finalTracks.take(30).forEach { recentHeartbeatTrackIds.add(it.id) }
                while (recentHeartbeatTrackIds.size > 140) {
                    val first = recentHeartbeatTrackIds.firstOrNull() ?: break
                    recentHeartbeatTrackIds.remove(first)
                }
            }
            return@withContext NetEaseHeartbeatBatch(
                tracks = finalTracks,
                sourceLabel = "官方心动模式 · 已按红心多源轮换推荐",
                isOfficialIntelligence = true,
            )
        }

        // Official fallback when account has no liked songs or intelligence endpoint returned empty
        val fallbackTracks = coroutineScope {
            val fmDeferred = async { fetchPersonalFmBatch(targetCount = 9, excludeIds = excludeIds) }
            val dailyDeferred = async { fetchDailyRecommend() }
            val seen = HashSet<Long>(excludeIds)
            (fmDeferred.await() + dailyDeferred.await().shuffled()).filter { seen.add(it.id) }
        }
        if (fallbackTracks.isNotEmpty()) {
            NetEaseHeartbeatBatch(
                tracks = fallbackTracks,
                sourceLabel = "官方私人FM · 个性推荐",
                isOfficialIntelligence = false,
            )
        } else {
            NetEaseHeartbeatBatch(
                tracks = emptyList(),
                sourceLabel = "暂无可推送的歌曲，可先红心收藏喜欢的歌曲",
                isOfficialIntelligence = false,
            )
        }
    }

    /**
     * Fetches ALL tracks in a playlist (including 1000+ song "我喜欢的音乐" playlists) by
     * reading the full `playlist.trackIds` list and batch-hydrating metadata in chunks of 250
     * via `/weapi/v3/song/detail`, emitting progressive updates via [onProgress] as each batch arrives.
     */
    suspend fun fetchPlaylistTracks(
        playlistId: Long,
        limit: Int = Int.MAX_VALUE,
        onProgress: (suspend (loaded: List<NetEaseTrack>, total: Int) -> Unit)? = null,
    ): List<NetEaseTrack> = withContext(Dispatchers.IO) {
        val response = postWeapi(
            path = "/weapi/v6/playlist/detail",
            payload = JSONObject()
                .put("id", playlistId)
                .put("n", 1000)
                .put("s", 0),
        ) ?: postWatchEapi(
            apiPath = "/api/v6/playlist/detail",
            payload = JSONObject()
                .put("id", playlistId)
                .put("n", 1000)
                .put("s", 0),
            useAuthCookie = true,
        ) ?: return@withContext emptyList()
        val playlist = response.json.optJSONObject("playlist") ?: return@withContext emptyList()
        val directTracks = playlist.optJSONArray("tracks")?.let(::parseTracks).orEmpty()
        val trackIds = playlist.optJSONArray("trackIds")
        if (trackIds == null || trackIds.length() <= directTracks.size) {
            val trimmed = if (limit < directTracks.size) directTracks.take(limit) else directTracks
            onProgress?.invoke(trimmed, trimmed.size)
            return@withContext trimmed
        }

        val ids = LinkedHashSet<Long>(minOf(trackIds.length(), limit.coerceAtMost(20_000)))
        for (i in 0 until trackIds.length()) {
            val id = trackIds.optJSONObject(i)?.optLong("id") ?: 0L
            if (id > 0L) {
                ids.add(id)
                if (ids.size >= limit) break
            }
        }
        val orderedIds = ids.toList()
        if (orderedIds.isEmpty()) return@withContext directTracks

        // Seed with already-hydrated directTracks so the UI renders immediately without waiting
        val byId = HashMap<Long, NetEaseTrack>(orderedIds.size)
        for (track in directTracks) {
            byId[track.id] = track
        }
        val total = orderedIds.size
        if (byId.isNotEmpty()) {
            val initial = orderedIds.mapNotNull { byId[it] }
            onProgress?.invoke(initial, total)
        }

        val missingIds = orderedIds.filter { !byId.containsKey(it) }
        val batchSize = 250
        for (chunk in missingIds.chunked(batchSize)) {
            coroutineContext.ensureActive()
            val cArray = JSONArray()
            chunk.forEach { id -> cArray.put(JSONObject().put("id", id)) }
            val payloadStr = cArray.toString()
            var detail = postWeapi(
                path = "/weapi/v3/song/detail",
                payload = JSONObject().put("c", payloadStr),
            )
            if (detail == null) {
                detail = postWeapi(
                    path = "/weapi/v3/song/detail",
                    payload = JSONObject().put("c", payloadStr),
                )
            }
            val parsed = detail?.json?.optJSONArray("songs")?.let(::parseTracks).orEmpty()
            for (track in parsed) {
                byId[track.id] = track
            }
            if (parsed.isNotEmpty() && onProgress != null) {
                onProgress.invoke(orderedIds.mapNotNull { byId[it] }, total)
            }
        }

        val finalList = orderedIds.mapNotNull { byId[it] }
        finalList.ifEmpty { directTracks }
    }

    suspend fun searchTracks(query: String, limit: Int = 50, offset: Int = 0): List<NetEaseTrack> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val response = postWeapi(
            path = "/weapi/cloudsearch/get/web",
            payload = JSONObject()
                .put("s", query.trim())
                .put("type", 1)
                .put("limit", limit.coerceIn(1, 100))
                .put("offset", offset.coerceAtLeast(0))
                .put("total", true),
        ) ?: return@withContext emptyList()
        val songs = response.json.optJSONObject("result")?.optJSONArray("songs") ?: return@withContext emptyList()
        parseTracks(songs)
    }

    suspend fun searchPlaylists(query: String, limit: Int = 30, offset: Int = 0): List<NetEasePlaylist> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val response = postWeapi(
            path = "/weapi/cloudsearch/get/web",
            payload = JSONObject()
                .put("s", query.trim())
                .put("type", 1000)
                .put("limit", limit.coerceIn(1, 50))
                .put("offset", offset.coerceAtLeast(0))
                .put("total", true),
        ) ?: return@withContext emptyList()
        val arr = response.json.optJSONObject("result")?.optJSONArray("playlists") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = obj.optLong("id")
            if (id <= 0L) return@mapNotNull null
            NetEasePlaylist(
                id = id,
                name = obj.optString("name").ifBlank { "网易云歌单" },
                coverUrl = normalizeCoverUrl(obj.optString("coverImgUrl")),
                trackCount = obj.optInt("trackCount"),
            )
        }
    }

    suspend fun fetchHotSearchKeywords(): List<String> = withContext(Dispatchers.IO) {
        val response = postWeapi(
            path = "/weapi/search/hot",
            payload = JSONObject().put("type", 1111),
            useAuthCookie = false,
        )
        val arr = response?.json?.optJSONObject("result")?.optJSONArray("hots")
        val parsed = if (arr != null) {
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.optString("first")?.trim()?.takeIf { it.isNotBlank() }
            }.distinct().take(10)
        } else emptyList()
        parsed.ifEmpty {
            listOf("周杰伦", "陈奕迅", "林俊杰", "邓紫棋", "薛之谦", "陶喆", "毛不易", "告五人")
        }
    }

    suspend fun fetchSimilarTracks(songId: Long): List<NetEaseTrack> = withContext(Dispatchers.IO) {
        if (songId <= 0L) return@withContext emptyList()
        val response = postWeapi(
            path = "/weapi/discovery/simiSong",
            payload = JSONObject()
                .put("songid", songId)
                .put("limit", 30)
                .put("offset", 0),
        ) ?: return@withContext emptyList()
        val songs = response.json.optJSONArray("songs") ?: return@withContext emptyList()
        parseTracks(songs)
    }

    suspend fun fetchToplists(): List<NetEaseToplist> = withContext(Dispatchers.IO) {
        val response = postWeapi(
            path = "/weapi/toplist",
            payload = JSONObject(),
            useAuthCookie = false,
        )
        val array = response?.json?.optJSONArray("list")
        val parsed = if (array != null) {
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optLong("id")
                if (id <= 0L) return@mapNotNull null
                NetEaseToplist(
                    id = id,
                    name = obj.optString("name").ifBlank { "网易云榜单" },
                    coverUrl = normalizeCoverUrl(obj.optString("coverImgUrl")),
                    updateFrequency = obj.optString("updateFrequency"),
                    trackCount = obj.optInt("trackCount"),
                )
            }
        } else emptyList()
        if (parsed.isNotEmpty()) return@withContext parsed
        // Reliable built-in fallback for official flagship NetEase charts
        listOf(
            NetEaseToplist(19723756L, "飙升榜", "", "每天更新", 100),
            NetEaseToplist(3779629L, "新歌榜", "", "每天更新", 100),
            NetEaseToplist(2884035L, "原创榜", "", "每周四更新", 100),
            NetEaseToplist(3778678L, "热歌榜", "", "每周四更新", 200),
        )
    }

    suspend fun fetchUserProfile(): NetEaseUserProfile? = withContext(Dispatchers.IO) {
        val acc = _account.value ?: refreshAccountInternal() ?: return@withContext null
        coroutineScope {
            val detailDeferred = async { postWeapi("/weapi/v1/user/detail/${acc.uid}", JSONObject()) }
            val levelDeferred = async { postWeapi("/weapi/user/level", JSONObject()) }
            val totalListenDeferred = async { fetchOfficialTotalListenSeconds() }
            val weekListenDeferred = async { fetchOfficialPeriodListenSeconds("week") }

            val detailJson = detailDeferred.await()?.json
            val levelData = levelDeferred.await()?.json?.optJSONObject("data")
            val totalListenSeconds = totalListenDeferred.await()
            val weekListenSeconds = weekListenDeferred.await()

            val profileObj = detailJson?.optJSONObject("profile")
            val level = levelData?.optInt("level")?.takeIf { it > 0 }
                ?: detailJson?.optInt("level")
                ?: 0
            val nowPlay = levelData?.optInt("nowPlayCount") ?: 0
            val nextPlay = levelData?.optInt("nextPlayCount") ?: 0
            val nowLogin = levelData?.optInt("nowLoginCount") ?: 0
            val nextLogin = levelData?.optInt("nextLoginCount") ?: 0
            val listenSongs = maxOf(detailJson?.optInt("listenSongs") ?: 0, nowPlay)
            val createDays = detailJson?.optInt("createDays") ?: 0
            val follows = profileObj?.optInt("follows") ?: 0
            val followeds = profileObj?.optInt("followeds") ?: 0
            val vipType = profileObj?.optInt("vipType") ?: 0
            if (vipType >= 0) prefs.edit().putInt("vip_type", vipType).apply()
            val playlistCount = profileObj?.optInt("playlistCount") ?: 0
            val signature = profileObj?.optString("signature").orEmpty().trim()
            val avatar = normalizeCoverUrl(profileObj?.optString("avatarUrl").orEmpty()).ifBlank { acc.avatarUrl }
            val nickname = profileObj?.optString("nickname").orEmpty().ifBlank { acc.nickname }
            val progress = levelData?.optDouble("progress", 0.0)?.toFloat()?.coerceIn(0f, 1f) ?: 0f

            NetEaseUserProfile(
                uid = acc.uid,
                nickname = nickname,
                avatarUrl = avatar,
                level = level,
                listenSongs = listenSongs,
                createDays = createDays,
                follows = follows,
                followeds = followeds,
                signature = signature,
                levelProgress = progress,
                nextPlayCount = nextPlay,
                nowPlayCount = nowPlay,
                nowLoginCount = nowLogin,
                nextLoginCount = nextLogin,
                vipType = vipType,
                playlistCount = playlistCount,
                totalListenSeconds = totalListenSeconds,
                weekListenSeconds = weekListenSeconds,
            )
        }
    }

    /**
     * Queries NetEase's official total listening duration endpoint (`/api/content/activity/listen/data/total`)
     * via EAPI (falling back to WEAPI). Returns duration in seconds, or -1L if unavailable.
     */
    private suspend fun fetchOfficialTotalListenSeconds(): Long {
        val eapiResp = postEapi("/api/content/activity/listen/data/total", JSONObject())
        parseDurationSeconds(eapiResp?.json)?.let { return it }
        val weapiResp = postWeapi("/weapi/content/activity/listen/data/total", JSONObject())
        return parseDurationSeconds(weapiResp?.json) ?: -1L
    }

    /**
     * Queries NetEase's official weekly/monthly listening report (`/api/content/activity/listen/data/realtime/report`)
     * via EAPI. Returns duration in seconds, or -1L if unavailable.
     */
    private suspend fun fetchOfficialPeriodListenSeconds(type: String): Long {
        val resp = postEapi(
            "/api/content/activity/listen/data/realtime/report",
            JSONObject().put("type", type),
        )
        return parseDurationSeconds(resp?.json) ?: -1L
    }

    private fun parseDurationSeconds(json: JSONObject?): Long? {
        if (json == null || json.optInt("code", -1) != 200) return null
        val data = json.optJSONObject("data") ?: return null
        val candidates = listOf(
            data.optLong("total", -1L),
            data.optLong("totalDuration", -1L),
            data.optLong("duration", -1L),
            data.optLong("time", -1L),
            data.optJSONObject("total")?.optLong("duration", -1L) ?: -1L,
            data.optJSONObject("total")?.optLong("time", -1L) ?: -1L,
        )
        return candidates.firstOrNull { it > 0L }
    }

    private suspend fun resolveScrobbleSourceId(explicitSourceId: Long): Long {
        if (explicitSourceId > 0L) return explicitSourceId
        cachedLikedPlaylistId?.let { if (it > 0L) return it }
        return runCatching { fetchLikedPlaylistId() }.getOrNull()?.takeIf { it > 0L } ?: 0L
    }

    private fun persistentWnmcid(): String {
        sessionCookies["WNMCID"]?.takeIf { it.isNotBlank() }?.let { return it }
        val saved = prefs.getString("wnmcid", null)?.takeIf { it.isNotBlank() }
        if (saved != null) return saved
        val prefix = UUID.randomUUID().toString().replace("-", "").take(6).lowercase()
        val generated = "$prefix.${System.currentTimeMillis()}.01.0"
        prefs.edit().putString("wnmcid", generated).apply()
        return generated
    }

    private fun ncblCookieMap(): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for ((k, v) in sessionCookies) {
            if (v.isNotBlank() && !k.equals("MUSIC_A", ignoreCase = true)) map[k] = v
        }
        musicU()?.let { map["MUSIC_U"] = it }
        csrf().takeIf { it.isNotBlank() }?.let { map["__csrf"] = it }
        map["NMTID"] = nmtid()
        map["_ntes_nuid"] = nuid()
        map["WNMCID"] = persistentWnmcid()
        map["WEVNSM"] = map["WEVNSM"]?.takeIf { it.isNotBlank() } ?: "1.0.0"
        map["deviceId"] = deviceId()
        return map
    }

    private fun currentVipTypeWire(): String {
        val v = prefs.getInt("vip_type", 0)
        return if (v > 0) v.toString() else ""
    }

    private fun currentNcblQualityMeta(): Pair<Int, String> = when (_quality.value) {
        NetEaseQuality.DOLBY -> 768 to "dolby"
        NetEaseQuality.LOSSLESS -> 999 to "lossless"
        NetEaseQuality.EXHIGH -> 320 to "exhigh"
        NetEaseQuality.STANDARD -> 128 to "standard"
    }

    /**
     * Reports `startplay` to `https://clientlog.music.163.com/eapi/feedback/weblog` using the
     * verified macOS EAPI profile (`os=osx; appver=3.1.10.5100; osver=15.5; channel=netease`)
     * so tracks enter "Recent Plays", with fallback to NCBL v3 `_plv` if unreachable.
     */
    suspend fun reportStartPlay(
        songId: Long,
        sourceId: Long = 0L,
        totalSeconds: Long = 0L,
        source: String = "list",
    ): Boolean = withContext(Dispatchers.IO) {
        if (songId <= 0L || musicU().isNullOrBlank()) return@withContext false
        val effectiveSourceId = resolveScrobbleSourceId(sourceId)
        val startLogs = buildStartPlayLogsJson(songId = songId, sourceId = effectiveSourceId)
        val resp = runCatching {
            postEapi(
                apiPath = "/api/feedback/weblog",
                payload = JSONObject().put("logs", startLogs),
                useAuthCookie = true,
                clientLogProfile = true,
            )
        }.getOrNull()
        if (resp?.json?.optInt("code", -1) == 200) return@withContext true

        // Fallback to Desktop NCBL v3 only if clientlog EAPI fails.
        val (bitrateKbps, level) = currentNcblQualityMeta()
        val vipStr = currentVipTypeWire()
        val ncblRes = runCatching {
            NetEaseNcblReporter.uploadPlaybackReport(
                req = NetEaseNcblReporter.PlaybackReport(
                    songId = songId,
                    sourceId = if (effectiveSourceId > 0L) effectiveSourceId.toString() else songId.toString(),
                    source = source,
                    event = NetEaseNcblReporter.PlaybackEvent.PLV,
                    playedSec = 0L,
                    totalSec = totalSeconds.coerceAtLeast(0L),
                    completed = false,
                    bitrateKbps = bitrateKbps,
                    level = level,
                    vipType = vipStr,
                ),
                cookies = ncblCookieMap(),
                fallbackDeviceId = deviceId(),
            )
        }.getOrNull()
        ncblRes?.accepted == true
    }

    /**
     * Reports playback listening count & duration to NetEase Cloud Music using the verified
     * `https://clientlog.music.163.com/eapi/feedback/weblog` macOS EAPI protocol
     * (`os=osx; appver=3.1.10.5100; osver=15.5; channel=netease`), which updates both
     * Recent Plays (`startplay`) and Weekly/All-Time Rankings & cumulative `listenSongs` (`play`).
     * Falls back to NCBL v3 (`clientlog3.music.163.com`) and then WEAPI only on failure.
     */
    suspend fun scrobbleTrack(
        songId: Long,
        playedSeconds: Long,
        sourceId: Long = 0L,
        completed: Boolean = true,
        source: String = "list",
        sendStartPlay: Boolean = false,
        totalSeconds: Long = 0L,
    ): Boolean = withContext(Dispatchers.IO) {
        if (songId <= 0L || playedSeconds < 1L) return@withContext false
        if (musicU().isNullOrBlank()) {
            _lastScrobbleStatus.value = "未登录网易云，跳过上报"
            return@withContext false
        }
        val effectiveSourceId = resolveScrobbleSourceId(sourceId)
        val effectiveSourceIdStr = if (effectiveSourceId > 0L) effectiveSourceId.toString() else songId.toString()
        val effectiveTotal = totalSeconds.coerceAtLeast(playedSeconds)
        // Treat >=60s or >=70% playback as playend so NetEase credits both listening duration
        // and cumulative song count (listenSongs).
        val effectiveCompleted = completed ||
            playedSeconds >= 60L ||
            (effectiveTotal > 0L && playedSeconds * 100L >= effectiveTotal * 70L)

        // Primary verified channel: clientlog.music.163.com EAPI (os=osx).
        if (sendStartPlay) {
            val startLogs = buildStartPlayLogsJson(songId = songId, sourceId = effectiveSourceId)
            runCatching {
                postEapi(
                    apiPath = "/api/feedback/weblog",
                    payload = JSONObject().put("logs", startLogs),
                    useAuthCookie = true,
                    clientLogProfile = true,
                )
            }
        }
        val logsJson = buildScrobbleLogsJson(
            songId = songId,
            playedSeconds = playedSeconds,
            sourceId = effectiveSourceId,
            completed = effectiveCompleted,
            source = source,
        )
        val clientLogResp = runCatching {
            postEapi(
                apiPath = "/api/feedback/weblog",
                payload = JSONObject().put("logs", logsJson),
                useAuthCookie = true,
                clientLogProfile = true,
            )
        }.getOrNull()
        val clCode = clientLogResp?.json?.optInt("code", -1) ?: -1
        if (clCode == 200) {
            _lastScrobbleStatus.value = "已上报 ${playedSeconds}s · clientlog EAPI 200 (歌单 $effectiveSourceIdStr)"
            return@withContext true
        }

        // Secondary fallback: Desktop NCBL v3 (clientlog3.music.163.com).
        val (bitrateKbps, level) = currentNcblQualityMeta()
        val cookies = ncblCookieMap()
        val devId = deviceId()
        val vipStr = currentVipTypeWire()
        val nowSec = System.currentTimeMillis() / 1000L
        if (sendStartPlay) {
            val startSec = (nowSec - playedSeconds).coerceAtLeast(1L)
            runCatching {
                NetEaseNcblReporter.uploadPlaybackReport(
                    req = NetEaseNcblReporter.PlaybackReport(
                        songId = songId,
                        sourceId = effectiveSourceIdStr,
                        source = source,
                        event = NetEaseNcblReporter.PlaybackEvent.PLV,
                        playedSec = 0L,
                        totalSec = effectiveTotal,
                        completed = false,
                        bitrateKbps = bitrateKbps,
                        level = level,
                        vipType = vipStr,
                    ),
                    cookies = cookies,
                    fallbackDeviceId = devId,
                    eventTimeSec = startSec,
                )
            }
        }
        val ncblPld = runCatching {
            NetEaseNcblReporter.uploadPlaybackReport(
                req = NetEaseNcblReporter.PlaybackReport(
                    songId = songId,
                    sourceId = effectiveSourceIdStr,
                    source = source,
                    event = NetEaseNcblReporter.PlaybackEvent.PLD,
                    playedSec = playedSeconds,
                    totalSec = effectiveTotal,
                    completed = effectiveCompleted,
                    bitrateKbps = bitrateKbps,
                    level = level,
                    vipType = vipStr,
                ),
                cookies = cookies,
                fallbackDeviceId = devId,
                eventTimeSec = nowSec,
            )
        }.getOrNull()
        if (ncblPld?.accepted == true) {
            _lastScrobbleStatus.value = "已上报 ${playedSeconds}s · 回退 NCBL v3 ✓ (歌单 $effectiveSourceIdStr)"
            return@withContext true
        }

        val weapiResp = postWeapi("/weapi/feedback/weblog", JSONObject().put("logs", logsJson), useAuthCookie = true)
        val ok = weapiResp?.json?.optInt("code", -1) == 200
        _lastScrobbleStatus.value = if (ok) "已上报 ${playedSeconds}s · 回退 WEAPI" else "上报失败 (cl=$clCode, ncbl=${ncblPld?.code ?: -1})"
        ok
    }

    suspend fun fetchCloudDriveTracks(
        limit: Int = 100,
        offset: Int = 0,
    ): List<NetEaseTrack> = withContext(Dispatchers.IO) {
        if (musicU().isNullOrBlank()) return@withContext emptyList()
        val payload = JSONObject()
            .put("limit", limit.coerceIn(1, 200))
            .put("offset", offset.coerceAtLeast(0))
        val resp = postWeapi("/weapi/v1/cloud/get", payload, useAuthCookie = true)
            ?: postWatchEapi("/api/v1/cloud/get", payload, useAuthCookie = true)
            ?: return@withContext emptyList()
        parseCloudDriveJson(resp.json)
    }

    companion object {
        internal const val LIKE_OVERRIDE_GRACE_MS = 24 * 60 * 60_000L
        @Volatile
        private var sharedQuality: MutableStateFlow<NetEaseQuality>? = null

        private fun sharedQualityFlow(prefs: SharedPreferences): MutableStateFlow<NetEaseQuality> {
            sharedQuality?.let { return it }
            return synchronized(this) {
                sharedQuality ?: MutableStateFlow(
                    runCatching {
                        NetEaseQuality.valueOf(prefs.getString("quality", NetEaseQuality.EXHIGH.name)!!)
                    }.getOrDefault(NetEaseQuality.EXHIGH),
                ).also { sharedQuality = it }
            }
        }

        @Volatile
        private var sharedInstance: NetEaseDirectRepository? = null

        fun getInstance(context: Context): NetEaseDirectRepository {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: NetEaseDirectRepository(context.applicationContext).also {
                    sharedInstance = it
                }
            }
        }

        internal fun mergeLikedSongIds(
            serverIds: Set<Long>,
            overrides: Map<Long, Pair<Boolean, Long>>,
            nowMs: Long = System.currentTimeMillis(),
        ): Set<Long> {
            if (overrides.isEmpty()) return serverIds
            val merged = serverIds.toMutableSet()
            for ((songId, pair) in overrides) {
                val (liked, expiresAt) = pair
                if (nowMs < expiresAt) {
                    if (liked) merged.add(songId) else merged.remove(songId)
                }
            }
            return merged
        }

        private val _lastScrobbleStatus = MutableStateFlow("")
        val lastScrobbleStatus: StateFlow<String> = _lastScrobbleStatus.asStateFlow()

        internal fun formatQualityDetail(br: Int, sizeBytes: Long, sampleRate: Int, fallback: String): String {
            val parts = mutableListOf<String>()
            if (sampleRate >= 44_100) {
                val khz = sampleRate / 1000.0
                val khzStr = if (sampleRate % 1000 == 0) "${sampleRate / 1000} kHz" else String.format(java.util.Locale.US, "%.1f kHz", khz)
                parts.add(khzStr)
            } else if (br >= 64_000) {
                parts.add("${br / 1000} kbps")
            }
            if (sizeBytes >= 100_000L) {
                val mb = sizeBytes / (1024.0 * 1024.0)
                parts.add(String.format(java.util.Locale.US, "%.1f MB", mb))
            }
            return if (parts.isEmpty()) fallback else parts.joinToString(" · ")
        }

        internal fun buildAvailableQualityOptions(
            dolby: Triple<Int, Long, Int>?,
            lossless: Triple<Int, Long, Int>?,
            exhigh: Triple<Int, Long, Int>?,
            standard: Triple<Int, Long, Int>?,
            includeDolby: Boolean = true,
        ): List<TrackQualityOption> = buildList {
            if (includeDolby && dolby != null) {
                add(
                    TrackQualityOption(
                        quality = NetEaseQuality.DOLBY,
                        label = "杜比全景声",
                        detail = formatQualityDetail(dolby.first, dolby.second, dolby.third, "Dolby Atmos"),
                    ),
                )
            }
            if (lossless != null) {
                add(
                    TrackQualityOption(
                        quality = NetEaseQuality.LOSSLESS,
                        label = "无损音质",
                        detail = formatQualityDetail(lossless.first, lossless.second, lossless.third, "FLAC"),
                    ),
                )
            }
            if (exhigh != null) {
                add(
                    TrackQualityOption(
                        quality = NetEaseQuality.EXHIGH,
                        label = "极高音质",
                        detail = formatQualityDetail(exhigh.first, exhigh.second, exhigh.third, "320 kbps"),
                    ),
                )
            }
            if (standard != null) {
                add(
                    TrackQualityOption(
                        quality = NetEaseQuality.STANDARD,
                        label = "标准音质",
                        detail = formatQualityDetail(standard.first, standard.second, standard.third, "128 kbps"),
                    ),
                )
            }
        }

        internal fun isDolbyAudio(level: String, encodeType: String, url: String = ""): Boolean {
            val l = level.lowercase()
            val e = encodeType.lowercase()
            val u = url.lowercase()
            return l == "dolby" || l == "sky" || l.contains("atmos") ||
                e.contains("eac3") || e.contains("ec-3") || e.contains("ec3") ||
                e.contains("dolby") || e.contains("joc") || e.contains("ac4") || e.contains("ac-4") ||
                u.contains("dolby") || u.contains("eac3")
        }

        internal fun isLosslessOrMasterLevel(level: String): Boolean {
            val l = level.trim().lowercase()
            return l == "jymaster" || l == "hires" || l == "jyeffect" || l == "lossless"
        }

        internal fun buildAudioResolveAttempts(
            targetQuality: NetEaseQuality,
            hasAuth: Boolean = true,
        ): List<Triple<String, String, String>> = buildList {
            when (targetQuality) {
                NetEaseQuality.DOLBY -> {
                    if (hasAuth) {
                        add(Triple("dolby", "mp4", "c51"))
                        add(Triple("dolby", "aac", "c51"))
                        add(Triple("sky", "mp4", "c51"))
                        add(Triple("jymaster", "flac", ""))
                        add(Triple("hires", "flac", ""))
                    }
                    add(Triple(NetEaseQuality.LOSSLESS.level, "flac", ""))
                }
                NetEaseQuality.LOSSLESS -> {
                    // Prioritize 24-bit Master (jymaster) & 24-bit Hi-Res (hires) before 16-bit FLAC (lossless) when signed in
                    if (hasAuth) {
                        add(Triple("jymaster", "flac", ""))
                        add(Triple("hires", "flac", ""))
                    }
                    add(Triple(NetEaseQuality.LOSSLESS.level, "flac", ""))
                }
                else -> {
                    add(Triple(targetQuality.level, "aac", ""))
                }
            }
            if (targetQuality != NetEaseQuality.EXHIGH) add(Triple(NetEaseQuality.EXHIGH.level, "aac", ""))
            if (targetQuality != NetEaseQuality.STANDARD) add(Triple(NetEaseQuality.STANDARD.level, "aac", ""))
        }

        private const val WATCH_USER_AGENT =
            "NeteaseMusic/2.9.105.1776866597(29105);Dalvik/2.1.0 (Linux; U; Android 13; Z9 Build/OPM1.171019.026)"
        private const val WATCH_MCONFIG =
            """{"IuRPVVmc3WWul9fT":{"version":"135168","appver":"2.9.105"}}"""
        private const val WATCH_SECRET = "music_middleuser_andrwarelogin"

        internal fun normalizePhoneNumber(raw: String): String = raw.filter { it.isDigit() }

        internal fun normalizeCountryCode(raw: String): String = raw.filter { it.isDigit() }.ifBlank { "86" }

        internal fun extractAuthCookies(setCookieHeaders: List<String>, bodyCookie: String = ""): Map<String, String> {
            val result = mutableMapOf<String, String>()
            fun ingest(chunk: String) {
                val pair = chunk.substringBefore(';').trim()
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val name = pair.substring(0, eq).trim()
                    val value = pair.substring(eq + 1).trim()
                    if (value.isNotEmpty() && !name.equals("Path", true) && !name.equals("Domain", true) &&
                        !name.equals("Expires", true) && !name.equals("Max-Age", true) && !name.equals("SameSite", true)
                    ) {
                        result[name] = value
                    }
                }
            }
            for (header in setCookieHeaders) ingest(header)
            if (bodyCookie.isNotBlank()) {
                for (part in bodyCookie.split(';', '\n')) {
                    val trimmed = part.trim()
                    if (trimmed.startsWith("MUSIC_U=") || trimmed.startsWith("__csrf=")) {
                        ingest(trimmed)
                    }
                }
            }
            return result
        }

        internal fun normalizeCoverUrl(raw: String): String {
            if (raw.isBlank()) return ""
            val secure = if (raw.startsWith("http://")) "https://${raw.removePrefix("http://")}" else raw
            return if (secure.contains(".music.126.net") && !secure.contains("param=")) {
                "$secure${if ('?' in secure) '&' else '?'}param=1000y1000"
            } else secure
        }

        internal fun parseTrackObject(obj: JSONObject?): NetEaseTrack? {
            if (obj == null) return null
            val id = obj.optLong("id")
            if (id <= 0L) return null
            val artistsArray = obj.optJSONArray("ar") ?: obj.optJSONArray("artists") ?: JSONArray()
            val artist = (0 until artistsArray.length())
                .mapNotNull { artistsArray.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
                .joinToString(" / ")
                .ifBlank { "未知音乐人" }
            val albumObj = obj.optJSONObject("al") ?: obj.optJSONObject("album")
            val album = albumObj?.optString("name").orEmpty()
            val coverUrl = normalizeCoverUrl(albumObj?.optString("picUrl").orEmpty())
            val duration = obj.optLong("dt", obj.optLong("duration", 0L)).coerceAtLeast(0L)
            return NetEaseTrack(
                id = id,
                title = obj.optString("name").ifBlank { "未知曲目" },
                artist = artist,
                album = album,
                durationMs = duration,
                coverUrl = coverUrl,
            )
        }

        internal fun parseTracksList(array: JSONArray): List<NetEaseTrack> =
            (0 until array.length()).mapNotNull { parseTrackObject(array.optJSONObject(it)) }

        internal fun parseCloudDriveJson(root: JSONObject?): List<NetEaseTrack> {
            val data = root?.optJSONArray("data") ?: return emptyList()
            val result = ArrayList<NetEaseTrack>(data.length())
            for (i in 0 until data.length()) {
                val entry = data.optJSONObject(i) ?: continue
                val simple = entry.optJSONObject("simpleSong")
                val id = simple?.optLong("id", 0L)?.takeIf { it > 0L }
                    ?: entry.optLong("songId", 0L).takeIf { it > 0L }
                    ?: continue
                val parsed = parseTrackObject(simple)
                val title = entry.optString("songName").ifBlank { parsed?.title.orEmpty() }.ifBlank { "云盘曲目" }
                val artist = entry.optString("artist").ifBlank { parsed?.artist.orEmpty() }.ifBlank { "未知音乐人" }
                val album = entry.optString("album").ifBlank { parsed?.album.orEmpty() }.ifBlank { "网易云音乐云盘" }
                val cover = parsed?.coverUrl.orEmpty()
                val dur = parsed?.durationMs?.takeIf { it > 0L } ?: 0L
                result += NetEaseTrack(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = dur,
                    coverUrl = cover,
                )
            }
            return result
        }

        internal fun parseIntelligenceTracks(array: JSONArray): List<NetEaseTrack> {
            val seen = HashSet<Long>()
            val result = ArrayList<NetEaseTrack>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val trackObj = item.optJSONObject("songInfo") ?: item
                val track = parseTrackObject(trackObj) ?: continue
                if (seen.add(track.id)) {
                    result.add(track)
                }
            }
            return result
        }

        internal fun parseCommentsResponse(json: JSONObject): List<NetEaseComment> {
            val result = ArrayList<NetEaseComment>()
            val seen = HashSet<Long>()
            fun ingest(array: JSONArray?, isHot: Boolean) {
                if (array == null) return
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val cid = obj.optLong("commentId")
                    if (cid <= 0L || !seen.add(cid)) continue
                    val content = obj.optString("content").trim()
                    if (content.isBlank()) continue
                    val user = obj.optJSONObject("user")
                    val nick = user?.optString("nickname").orEmpty().ifBlank { "云村听友" }
                    val avatar = normalizeCoverUrl(user?.optString("avatarUrl").orEmpty())
                    val liked = obj.optInt("likedCount", 0).coerceAtLeast(0)
                    val timeStr = obj.optString("timeStr").ifBlank { "" }
                    result.add(
                        NetEaseComment(
                            commentId = cid,
                            userName = nick,
                            avatarUrl = avatar,
                            content = content,
                            likedCount = liked,
                            timeStr = timeStr,
                            isHot = isHot,
                            liked = obj.optBoolean("liked", false),
                        ),
                    )
                }
            }
            ingest(json.optJSONArray("hotComments"), isHot = true)
            ingest(json.optJSONArray("comments"), isHot = false)
            return result
        }

        internal fun buildStartPlayLogsJson(
            songId: Long,
            sourceId: Long = 0L,
        ): String {
            val src = sourceId.coerceAtLeast(0L)
            return """[{"action":"startplay","json":{"id":$songId,"type":"song","mainsite":"1","mainsiteWeb":"1","content":"id=$src"}}]"""
        }

        private fun escapeJsonString(raw: String): String = buildString(raw.length + 2) {
            append('"')
            for (ch in raw) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\b' -> append("\\b")
                    '\u000C' -> append("\\f")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) {
                        append(String.format(java.util.Locale.US, "\\u%04x", ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
            append('"')
        }

        internal fun buildScrobbleLogsJson(
            songId: Long,
            playedSeconds: Long,
            sourceId: Long = 0L,
            completed: Boolean = true,
            source: String = "list",
        ): String {
            // NetEase clientlog.music.163.com requires end="playend" and string sourceId
            // to credit listening duration and ranking; ScrobbleSessionTracker already gates <30s skips.
            val end = "playend"
            val src = sourceId.coerceAtLeast(0L)
            val sec = playedSeconds.coerceAtLeast(1L)
            val safeSource = escapeJsonString(source.ifBlank { "list" })
            return """[{"action":"play","json":{"type":"song","wifi":0,"download":0,"id":$songId,"time":$sec,"end":"$end","source":$safeSource,"sourceId":"$src","mainsite":"1","mainsiteWeb":"1","content":"id=$src"}}]"""
        }

        /**
         * Merges session, client-profile, and auth cookies into a deduplicated `Cookie` header.
         * Profile and auth cookies always take precedence over `sessionCookies` so critical
         * identity fields (especially `os=osx` / `appver` for `clientlog.music.163.com`) can
         * never be overwritten or duplicated by cookies absorbed from prior server responses.
         */
        internal fun buildCookieHeader(
            profileCookies: Map<String, String>,
            sessionCookies: Map<String, String>,
            authCookies: Map<String, String>,
            includeAnonymousCookie: Boolean = true,
        ): String {
            val merged = LinkedHashMap<String, String>()
            for ((k, v) in sessionCookies) {
                if (v.isBlank()) continue
                if (!includeAnonymousCookie && k.equals("MUSIC_A", ignoreCase = true)) continue
                merged[k] = v
            }
            for ((k, v) in profileCookies) {
                if (v.isNotBlank()) merged[k] = v
            }
            for ((k, v) in authCookies) {
                if (v.isNotBlank()) merged[k] = v
            }
            return merged.entries.joinToString("; ") { (k, v) -> "$k=$v" }
        }
    }

    private val resolvedUrlCache = ConcurrentHashMap<String, Pair<ResolvedTrackAudio, Long>>()

    private fun pruneResolvedUrlCache(now: Long) {
        if (resolvedUrlCache.size < 200) return
        val iter = resolvedUrlCache.entries.iterator()
        while (iter.hasNext()) {
            if (now >= iter.next().value.second) iter.remove()
        }
        if (resolvedUrlCache.size >= 200) {
            resolvedUrlCache.entries
                .sortedBy { it.value.second }
                .take(resolvedUrlCache.size - 150)
                .forEach { resolvedUrlCache.remove(it.key) }
        }
    }

    fun invalidateTrackUrl(songId: Long) {
        val prefix = "$songId:"
        resolvedUrlCache.keys.filter { it.startsWith(prefix) }.forEach { resolvedUrlCache.remove(it) }
    }

    suspend fun subscribePlaylist(playlistId: Long, subscribe: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (playlistId <= 0L || musicU() == null) return@withContext false
        val path = if (subscribe) "/api/playlist/subscribe" else "/api/playlist/unsubscribe"
        val res = postEapi(
            apiPath = path,
            payload = JSONObject().put("id", playlistId),
        )
        res?.json?.optInt("code", -1) == 200
    }

    suspend fun createPlaylist(name: String, privacy: Boolean = false): NetEasePlaylist? = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        if (cleanName.isBlank() || musicU().isNullOrBlank()) return@withContext null
        val payload = JSONObject()
            .put("name", cleanName)
            .put("privacy", if (privacy) "10" else "0")
            .put("type", "NORMAL")
        val res = postEapi("/api/playlist/create", payload, useAuthCookie = true)
            ?: postWeapi("/weapi/playlist/create", payload, useAuthCookie = true)
        val json = res?.json ?: return@withContext null
        if (json.optInt("code", -1) != 200) return@withContext null
        val pl = json.optJSONObject("playlist")
        val id = pl?.optLong("id", 0L)?.takeIf { it > 0L } ?: json.optLong("id", 0L)
        if (id <= 0L) return@withContext null
        NetEasePlaylist(
            id = id,
            name = pl?.optString("name").orEmpty().ifBlank { cleanName },
            coverUrl = normalizeCoverUrl(pl?.optString("coverImgUrl").orEmpty()),
            trackCount = pl?.optInt("trackCount", 0) ?: 0,
        )
    }

    suspend fun deletePlaylist(playlistId: Long): Boolean = withContext(Dispatchers.IO) {
        if (playlistId <= 0L || musicU().isNullOrBlank()) return@withContext false
        val payload = JSONObject().put("ids", "[$playlistId]")
        val res = postEapi("/api/playlist/remove", payload, useAuthCookie = true)
            ?: postWeapi("/weapi/playlist/remove", payload, useAuthCookie = true)
        res?.json?.optInt("code", -1) == 200
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, songId: Long): Boolean = withContext(Dispatchers.IO) {
        manipulatePlaylistTrack(playlistId, songId, add = false)
    }

        suspend fun addTrackToPlaylist(playlistId: Long, songId: Long): Boolean = withContext(Dispatchers.IO) {
        val ok = manipulatePlaylistTrack(playlistId, songId, add = true)
        if (ok && cachedLikedPlaylistId != null && playlistId == cachedLikedPlaylistId) {
            recentLikeOverrides[songId] = true to (System.currentTimeMillis() + LIKE_OVERRIDE_GRACE_MS)
            val updated = _likedSongIds.value + songId
            _likedSongIds.value = updated
            saveLikedSongIdsCache(updated)
        }
        ok
    }

    suspend fun prefetchTrackUrl(
        songId: Long,
        preferred: NetEaseQuality = _quality.value,
    ) {
        if (songId <= 0L) return
        resolveTrackUrl(songId = songId, preferred = preferred)
    }

    /**
     * Queries NetEase's official `/api/song/music/detail/get` (with `/weapi/v3/song/detail` fallback)
     * to discover which audio quality tiers actually exist for [songId], returning ONLY available options.
     */
    suspend fun fetchAvailableQualities(
        songId: Long,
        includeDolby: Boolean = true,
    ): List<TrackQualityOption> = withContext(Dispatchers.IO) {
        if (songId <= 0L) return@withContext emptyList()
        val detailPayload = JSONObject().put("songId", songId)
        val detailResp = postEapi(
            apiPath = "/api/song/music/detail/get",
            payload = detailPayload,
            useAuthCookie = !musicU().isNullOrBlank(),
            mobileProfile = true,
        )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONObject("data") != null }
            ?: postEapi(
                apiPath = "/api/song/music/detail/get",
                payload = detailPayload,
                useAuthCookie = !musicU().isNullOrBlank(),
                mobileProfile = false,
            )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONObject("data") != null }
            ?: postWeapi(
                path = "/weapi/song/music/detail/get",
                payload = detailPayload,
                useAuthCookie = !musicU().isNullOrBlank(),
            )?.takeIf { it.json.optInt("code", -1) == 200 && it.json.optJSONObject("data") != null }

        val dataObj = detailResp?.json?.optJSONObject("data")
        if (dataObj != null) {
            val parsed = parseAvailableQualitiesFromObj(dataObj, includeDolby)
            if (parsed.isNotEmpty()) return@withContext parsed
        }

        // Fallback: `/weapi/v3/song/detail` also includes l / m / h / sq / hr quality descriptors
        val cArray = JSONArray().put(JSONObject().put("id", songId))
        val v3Resp = postWeapi(
            path = "/weapi/v3/song/detail",
            payload = JSONObject().put("c", cArray.toString()),
            useAuthCookie = !musicU().isNullOrBlank(),
        )
        val songObj = v3Resp?.json?.optJSONArray("songs")?.optJSONObject(0)
        if (songObj != null) {
            val parsed = parseAvailableQualitiesFromObj(songObj, includeDolby)
            if (parsed.isNotEmpty()) return@withContext parsed
        }
        emptyList()
    }

    private fun parseAvailableQualitiesFromObj(
        obj: JSONObject,
        includeDolby: Boolean,
    ): List<TrackQualityOption> {
        fun readTier(key: String): Triple<Int, Long, Int>? {
            val t = obj.optJSONObject(key) ?: return null
            val br = t.optInt("br", 0)
            val size = t.optLong("size", 0L)
            val sr = t.optInt("sr", 0)
            return if (br > 0 || size > 0L) Triple(br, size, sr) else null
        }
        return buildAvailableQualityOptions(
            dolby = readTier("db"),
            lossless = readTier("hr") ?: readTier("sq") ?: readTier("jm"),
            exhigh = readTier("h"),
            standard = readTier("l") ?: readTier("m"),
            includeDolby = includeDolby,
        )
    }

    suspend fun resolveTrackUrl(
        songId: Long,
        preferred: NetEaseQuality = _quality.value,
        rejectTrial: Boolean = false,
        expectedDurationMs: Long = 0L,
    ): String? = resolveTrackAudio(
        songId = songId,
        preferred = preferred,
        rejectTrial = rejectTrial,
        expectedDurationMs = expectedDurationMs,
    )?.url

    suspend fun resolveTrackAudio(
        songId: Long,
        preferred: NetEaseQuality = _quality.value,
        rejectTrial: Boolean = false,
        expectedDurationMs: Long = 0L,
        ignoreCellularDowngrade: Boolean = false,
    ): ResolvedTrackAudio? = withContext(Dispatchers.IO) {
        val targetQuality = if (ignoreCellularDowngrade) preferred else effectiveQuality(preferred)
        val cacheKey = "$songId:${targetQuality.level}:$rejectTrial"
        val now = System.currentTimeMillis()
        resolvedUrlCache[cacheKey]?.let { (cachedAudio, expiresAt) ->
            if (now < expiresAt) return@withContext cachedAudio
            resolvedUrlCache.remove(cacheKey)
        }
        val hasAuth = !musicU().isNullOrBlank()
        val attempts = buildAudioResolveAttempts(targetQuality, hasAuth = hasAuth)
        var bestFallback: ResolvedTrackAudio? = null
        var bestTrialFallback: ResolvedTrackAudio? = null
        for ((level, enc, immerse) in attempts) {
            val payload = JSONObject()
                .put("ids", "[$songId]")
                .put("level", level)
                .put("encodeType", enc)
            if (immerse.isNotBlank()) {
                payload.put("immerseType", immerse)
            }
            val isSpatialAttempt = level == "dolby" || level == "sky"
            val isMasterOrHiResAttempt = level == "jymaster" || level == "hires" || level == "jyeffect"
            val preferMobileEapi = isSpatialAttempt || isMasterOrHiResAttempt || hasAuth
            val response = if (preferMobileEapi) {
                postEapi(
                    apiPath = "/api/song/enhance/player/url/v1",
                    payload = payload,
                    useAuthCookie = hasAuth,
                    mobileProfile = true,
                ) ?: postWeapi("/weapi/song/enhance/player/url/v1", payload, useAuthCookie = hasAuth)
            } else {
                postWeapi("/weapi/song/enhance/player/url/v1", payload, useAuthCookie = hasAuth)
            } ?: continue
            val item = response.json.optJSONArray("data")?.optJSONObject(0) ?: continue
            val rawUrl = item.optString("url").takeUnless { it.isBlank() || it == "null" } ?: continue
            val hasTrial = item.optJSONObject("freeTrialInfo") != null
            val returnedTimeMs = item.optLong("time", 0L)
            val looksShortTrial = returnedTimeMs in 1L..45_000L && (expectedDurationMs <= 0L || expectedDurationMs > 60_000L)
            val isTrialClip = hasTrial || looksShortTrial
            if (isTrialClip && rejectTrial) continue

            val finalUrl = if (rawUrl.startsWith("http://")) "https://${rawUrl.removePrefix("http://")}" else rawUrl
            val actualLevel = item.optString("level").ifBlank { level }
            val actualEncode = item.optString("encodeType").ifBlank { item.optString("type") }
            val dolbyMatched = isDolbyAudio(actualLevel, actualEncode, finalUrl)
            val resolved = ResolvedTrackAudio(
                url = finalUrl,
                level = actualLevel,
                encodeType = actualEncode,
                isDolbyAtmos = dolbyMatched,
            )
            // Never stop early on a 30s SVIP/VIP trial clip if a lower quality tier offers the full-length track!
            if (isTrialClip) {
                if (bestTrialFallback == null) bestTrialFallback = resolved
                continue
            }
            // If user specifically requested Dolby but NetEase downgraded this attempt to lossless/exhigh,
            // keep it as fallback and continue trying remaining Dolby/spatial candidates first.
            if (targetQuality == NetEaseQuality.DOLBY && isSpatialAttempt && !dolbyMatched) {
                if (bestFallback == null) bestFallback = resolved
                continue
            }
            // If logged-in user requested Lossless and jymaster/hires unexpectedly dropped below lossless,
            // keep it as fallback and try explicit lossless FLAC once before accepting lossy fallback.
            if (hasAuth &&
                (targetQuality == NetEaseQuality.LOSSLESS || targetQuality == NetEaseQuality.DOLBY) &&
                isMasterOrHiResAttempt &&
                !isLosslessOrMasterLevel(actualLevel)
            ) {
                if (bestFallback == null) bestFallback = resolved
                continue
            }
            pruneResolvedUrlCache(now)
            resolvedUrlCache[cacheKey] = resolved to (now + 10 * 60_000L)
            return@withContext resolved
        }
        (bestFallback ?: bestTrialFallback)?.let { fb ->
            pruneResolvedUrlCache(now)
            resolvedUrlCache[cacheKey] = fb to (now + 5 * 60_000L)
            return@withContext fb
        }
        null
    }

    private fun parseTracks(array: JSONArray): List<NetEaseTrack> = Companion.parseTracksList(array)

    private data class WeapiResponse(val json: JSONObject, val setCookies: List<String>)

    private fun watchDeviceId(): String {
        val existing = prefs.getString("watch_device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val generated = (UUID.randomUUID().toString() + UUID.randomUUID().toString())
            .replace("-", "")
            .lowercase()
            .take(32)
        prefs.edit().putString("watch_device_id", generated).apply()
        return generated
    }

    /**
     * Wearable (`os=andrwear`) EAPI gateway on `https://interface3.music.163.com`.
     * NetEase applies strict `-462` / `8821` risk-control on PC WEAPI login & SMS endpoints,
     * whereas the wearable EAPI gateway handles SMS captcha, phone login, and QR login cleanly.
     */
    private fun openDecodedStream(connection: HttpURLConnection): InputStream {
        val raw = connection.inputStream
        return if (connection.contentEncoding.equals("gzip", ignoreCase = true)) {
            GZIPInputStream(raw)
        } else {
            raw
        }
    }

    private suspend fun postWatchEapi(
        apiPath: String,
        payload: JSONObject,
        useAuthCookie: Boolean = false,
    ): WeapiResponse? {
        coroutineContext.ensureActive()
        val devId = watchDeviceId()
        val csrfToken = if (useAuthCookie) csrf() else ""
        val headerObj = JSONObject()
            .put("osver", "13")
            .put("appver", "2.9.105")
            .put("versioncode", "29105")
            .put("mobilename", "Z9")
            .put("distributeChannel", "andrwear\${\"channel\":\"xtc-store\"}")
            .put("buildver", "1776866597")
            .put("resolution", "360x320")
            .put("brand", "XTC")
            .put("os", "andrwear")
            .put("channel", "xtc-store")
            .put("deviceId", devId)
            .put("requestId", "")
        if (useAuthCookie) {
            musicU()?.let { headerObj.put("MUSIC_U", it) }
            if (csrfToken.isNotBlank()) headerObj.put("__csrf", csrfToken)
        }
        val wrapped = JSONObject(payload.toString())
            .put("header", headerObj)
            .put("e_r", "true")
        val eapiPath = apiPath.replaceFirst("/api/", "/eapi/")
        val paramsHex = NetEaseCrypto.encryptEapi(apiPath, wrapped.toString())
        val url = URL("https://interface3.music.163.com$eapiPath")
        val body = "params=$paramsHex"
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 6_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", WATCH_USER_AGENT)
            connection.setRequestProperty("cmpageid", "WatchMergePlayerActivity")
            connection.setRequestProperty("mconfig-info", WATCH_MCONFIG)
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("Connection", "keep-alive")
            val cookieParts = mutableListOf(
                "osver=13",
                "appver=2.9.105",
                "versioncode=29105",
                "mobilename=Z9",
                "buildver=1776866597",
                "resolution=360x320",
                "brand=XTC",
                "os=andrwear",
                "channel=xtc-store",
                "deviceId=$devId",
            )
            if (useAuthCookie) {
                musicU()?.let { cookieParts.add("MUSIC_U=$it") }
                if (csrfToken.isNotBlank()) cookieParts.add("__csrf=$csrfToken")
            }
            connection.setRequestProperty("Cookie", cookieParts.joinToString("; "))
            connection.outputStream.use { out -> out.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return null
            val rawBytes = openDecodedStream(connection).use { input -> input.readBounded(8_388_608) }
            val text = NetEaseCrypto.decryptEapiResponse(rawBytes)
            val cookies = connection.headerFields.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
            absorbSessionCookies(cookies)
            WeapiResponse(JSONObject(text), cookies)
        } catch (_: IOException) {
            coroutineContext.ensureActive()
            null
        } catch (_: org.json.JSONException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Direct Desktop API form POST on `https://interface.music.163.com` (non-WEAPI QR channel).
     */
    private suspend fun postDesktopRawForm(
        apiPath: String,
        formParams: Map<String, String>,
    ): WeapiResponse? {
        coroutineContext.ensureActive()
        val url = URL("https://interface.music.163.com$apiPath")
        val body = formParams.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 6_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", "NeteaseMusicDesktop/3.0.18")
            connection.setRequestProperty("Referer", "https://music.163.com/")
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("Connection", "keep-alive")
            connection.setRequestProperty("Cookie", "os=pc; appver=3.0.18; deviceId=${deviceId()}")
            connection.outputStream.use { out -> out.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return null
            val text = openDecodedStream(connection).use { input ->
                String(input.readBounded(8_388_608), Charsets.UTF_8)
            }
            val cookies = connection.headerFields.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
            absorbSessionCookies(cookies)
            WeapiResponse(JSONObject(text), cookies)
        } catch (_: IOException) {
            coroutineContext.ensureActive()
            null
        } catch (_: org.json.JSONException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun postEapi(
        apiPath: String,
        payload: JSONObject,
        useAuthCookie: Boolean = true,
        mobileProfile: Boolean = false,
        includeAnonymousCookie: Boolean = true,
        clientLogProfile: Boolean = false,
    ): WeapiResponse? {
        coroutineContext.ensureActive()
        val csrfToken = if (useAuthCookie) csrf() else ""
        val nowMs = System.currentTimeMillis()
        val devId = deviceId()
        val osVal = when {
            clientLogProfile -> "osx"
            mobileProfile -> "ios"
            else -> "pc"
        }
        val appVerVal = when {
            clientLogProfile -> "3.1.10.5100"
            mobileProfile -> "9.1.20"
            else -> "3.1.23.204814"
        }
        val verCodeVal = when {
            clientLogProfile -> "5100"
            mobileProfile -> "9001020"
            else -> "140"
        }
        val osVerVal = when {
            clientLogProfile -> "15.5"
            mobileProfile -> "17.5.1"
            else -> "Microsoft-Windows-10-Professional-build-19045-64bit"
        }
        val channelVal = when {
            clientLogProfile -> "netease"
            mobileProfile -> "appstore"
            else -> "netease"
        }
        val resVal = if (mobileProfile) "1179x2556" else "1920x1080"
        val headerObj = JSONObject()
            .put("os", osVal)
            .put("appver", appVerVal)
            .put("versioncode", verCodeVal)
            .put("osver", osVerVal)
            .put("deviceId", devId)
            .put("mobilename", if (mobileProfile) "iPhone16,2" else "")
            .put("channel", channelVal)
            .put("requestId", "${nowMs}_${(1000..9999).random()}")
            .put("buildver", (nowMs / 1000L).toString())
            .put("resolution", resVal)
            .put("__csrf", csrfToken)
        if (useAuthCookie) {
            musicU()?.let { headerObj.put("MUSIC_U", it) }
        }
        val wrapped = JSONObject(payload.toString())
            .put("header", headerObj.toString())
            .put("e_r", false)
        val eapiPath = apiPath.replaceFirst("/api/", "/eapi/")
        val paramsHex = NetEaseCrypto.encryptEapi(apiPath, wrapped.toString())
        val host = when {
            clientLogProfile -> "https://clientlog.music.163.com"
            mobileProfile -> "https://interface3.music.163.com"
            else -> "https://interface.music.163.com"
        }
        val url = URL("$host$eapiPath")
        val body = "params=$paramsHex"
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 5_000
            connection.readTimeout = 7_000
            connection.setRequestProperty(
                "User-Agent",
                when {
                    clientLogProfile -> "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) NeteaseMusic/3.1.10.5100"
                    mobileProfile -> "NeteaseMusic/9.1.20 CFNetwork/1496.0.7 Darwin/23.5.0"
                    else -> "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                },
            )
            connection.setRequestProperty("Referer", "https://music.163.com/")
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("Connection", "keep-alive")
            val profileCookies = linkedMapOf(
                "os" to osVal,
                "appver" to appVerVal,
                "versioncode" to verCodeVal,
                "osver" to osVerVal,
                "deviceId" to devId,
                "channel" to channelVal,
                "NMTID" to nmtid(),
                "_ntes_nuid" to nuid(),
                "WEVNSM" to "1.0.0",
                "ntes_kaola_ad" to "1",
            )
            val authCookies = linkedMapOf<String, String>()
            if (useAuthCookie) {
                musicU()?.let { authCookies["MUSIC_U"] = it }
                if (csrfToken.isNotBlank()) authCookies["__csrf"] = csrfToken
            }
            connection.setRequestProperty(
                "Cookie",
                buildCookieHeader(
                    profileCookies = profileCookies,
                    sessionCookies = sessionCookies,
                    authCookies = authCookies,
                    includeAnonymousCookie = includeAnonymousCookie && !useAuthCookie,
                ),
            )
            connection.outputStream.use { out -> out.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return null
            val text = openDecodedStream(connection).use { input ->
                NetEaseCrypto.decryptEapiResponse(input.readBounded(8_388_608))
            }
            val cookies = connection.headerFields.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
            absorbSessionCookies(cookies)
            WeapiResponse(JSONObject(text), cookies)
        } catch (_: IOException) {
            coroutineContext.ensureActive()
            null
        } catch (_: org.json.JSONException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun postWeapi(
        path: String,
        payload: JSONObject,
        useAuthCookie: Boolean = true,
        includeAnonymousCookie: Boolean = true,
    ): WeapiResponse? {
        coroutineContext.ensureActive()
        val csrfToken = if (useAuthCookie) csrf() else ""
        payload.put("csrf_token", csrfToken)
        val encrypted = NetEaseCrypto.encryptWeapi(payload.toString())
        val querySuffix = if (csrfToken.isNotBlank()) "?csrf_token=${URLEncoder.encode(csrfToken, "UTF-8")}" else ""
        val url = URL("https://music.163.com$path$querySuffix")
        val body = "params=${URLEncoder.encode(encrypted.params, "UTF-8")}&encSecKey=${URLEncoder.encode(encrypted.encSecKey, "UTF-8")}"
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 5_000
            connection.readTimeout = 7_000
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            connection.setRequestProperty("Referer", "https://music.163.com/")
            connection.setRequestProperty("Origin", "https://music.163.com")
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("Connection", "keep-alive")
            val profileCookies = linkedMapOf(
                "os" to "pc",
                "appver" to "3.1.23.204814",
                "deviceId" to deviceId(),
                "NMTID" to nmtid(),
                "_ntes_nuid" to nuid(),
                "WEVNSM" to "1.0.0",
            )
            val authCookies = linkedMapOf<String, String>()
            if (useAuthCookie) {
                musicU()?.let { authCookies["MUSIC_U"] = it }
                if (csrfToken.isNotBlank()) authCookies["__csrf"] = csrfToken
            }
            connection.setRequestProperty(
                "Cookie",
                buildCookieHeader(
                    profileCookies = profileCookies,
                    sessionCookies = sessionCookies,
                    authCookies = authCookies,
                    includeAnonymousCookie = includeAnonymousCookie && !useAuthCookie,
                ),
            )
            connection.outputStream.use { out -> out.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return null
            val text = openDecodedStream(connection).use { input ->
                String(input.readBounded(8_388_608), Charsets.UTF_8)
            }
            val cookies = connection.headerFields.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
            absorbSessionCookies(cookies)
            WeapiResponse(JSONObject(text), cookies)
        } catch (_: IOException) {
            coroutineContext.ensureActive()
            null
        } catch (_: org.json.JSONException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCookies(headers: List<String>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (header in headers) {
            val pair = header.substringBefore(';').trim()
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val name = pair.substring(0, eq).trim()
                val value = pair.substring(eq + 1).trim()
                if (value.isNotEmpty()) result[name] = value
            }
        }
        return result
    }
}
