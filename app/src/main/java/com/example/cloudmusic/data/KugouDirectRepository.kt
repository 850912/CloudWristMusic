package com.cloudwrist.music.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class KugouQrSession(
    val key: String,
    val qrUrl: String,
    val qrImageBase64: String = "",
)

enum class KugouQrState { EXPIRED, WAITING, SCANNED, CONFIRMED, ERROR }

data class KugouQrCheckResult(
    val state: KugouQrState,
    val message: String = "",
    val account: PlatformAccount? = null,
)

data class KugouVipClaimResult(
    val success: Boolean,
    val message: String,
)

/**
 * Direct Kugou Music + Kugou Concept Edition (酷狗正式版 / 酷狗概念版) repository.
 * - Uses official Kugou gateway endpoints with MD5 Android/Web parameter signing.
 * - Single repository supports instant switching between Concept Edition (appid=3116) and Standard Edition (appid=1005).
 * - Concept Edition daily VIP claim is strictly user-triggered (manual click only).
 * - Supports Phone-to-Watch credential sync export/import.
 */
class KugouDirectRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val likeOverrides = PersistentLikeOverrideStore(prefs, KEY_LIKE_OVERRIDES)

    private val _edition = MutableStateFlow(KugouEdition.fromId(prefs.getString(KEY_EDITION, KugouEdition.CONCEPT.id)))
    val edition: StateFlow<KugouEdition> = _edition.asStateFlow()

    private val _account = MutableStateFlow(loadAccountFromPrefs())
    val account: StateFlow<PlatformAccount?> = _account.asStateFlow()

    private val _likedHashes = MutableStateFlow(loadCachedLikedHashes())
    val likedHashes: StateFlow<Set<String>> = _likedHashes.asStateFlow()

    private var cachedFavoriteListId: Int = prefs.getInt(KEY_FAV_LIST_ID, 2)
    private val cachedTrackFileIds = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun ensureMid(): String {
        val existing = prefs.getString(KEY_MID, null).orEmpty()
        if (existing.isNotBlank()) return existing
        val generated = md5Hex(UUID.randomUUID().toString())
        prefs.edit().putString(KEY_MID, generated).apply()
        return generated
    }

    private fun ensureDfid(): String {
        return prefs.getString(KEY_DFID, null).orEmpty().ifBlank { "-" }
    }

    private fun currentToken(): String = prefs.getString(KEY_TOKEN, null).orEmpty()
    private fun currentUserId(): String = prefs.getString(KEY_USER_ID, null).orEmpty()
    private fun currentPlatform(): StreamingPlatform =
        if (_edition.value == KugouEdition.CONCEPT) StreamingPlatform.KUGOU_CONCEPT else StreamingPlatform.KUGOU_STANDARD

    fun isLoggedIn(): Boolean = currentToken().isNotBlank() && currentUserId().isNotBlank()

    fun setEdition(newEdition: KugouEdition) {
        _edition.value = newEdition
        prefs.edit().putString(KEY_EDITION, newEdition.id).apply()
        _account.value?.let { acc ->
            _account.value = acc.copy(editionLabel = newEdition.label)
        }
    }

    fun logout() {
        likeOverrides.clearAll()
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_NICKNAME)
            .remove(KEY_AVATAR)
            .remove(KEY_VIP_LABEL)
            .remove(KEY_IS_VIP)
            .remove(KEY_VIP_EXPIRE)
            .remove(KEY_LIKED_CACHE)
            .apply()
        _account.value = null
        _likedHashes.value = emptySet()
    }

    /** Export session JSON for Phone -> Watch one-tap credential sync. */
    fun exportSyncCredentialJson(): String? {
        if (!isLoggedIn()) return null
        val acc = _account.value
        return JSONObject()
            .put("platform", currentPlatform().id)
            .put("edition", _edition.value.id)
            .put("userid", currentUserId())
            .put("token", currentToken())
            .put("mid", ensureMid())
            .put("dfid", ensureDfid())
            .put("nickname", acc?.nickname.orEmpty())
            .put("avatar", acc?.avatarUrl.orEmpty())
            .put("vipLabel", acc?.vipLabel.orEmpty())
            .put("isVip", acc?.isVip ?: false)
            .put("vipExpire", acc?.vipExpireText.orEmpty())
            .toString()
    }

    /** Import session JSON received from Phone on Watch. */
    fun importSyncCredentialJson(rawJson: String): Boolean {
        return runCatching {
            val obj = JSONObject(rawJson)
            val uid = obj.optString("userid").trim()
            val tok = obj.optString("token").trim()
            if (uid.isBlank() || tok.isBlank()) return false
            val ed = KugouEdition.fromId(obj.optString("edition", KugouEdition.CONCEPT.id))
            val mid = obj.optString("mid").trim().ifBlank { ensureMid() }
            val dfid = obj.optString("dfid").trim().ifBlank { "-" }
            val nick = obj.optString("nickname").trim().ifBlank { "酷狗用户 $uid" }
            val avatar = normalizeHttpsUrl(obj.optString("avatar"))
            val vipLabel = obj.optString("vipLabel").trim()
            val isVip = obj.optBoolean("isVip", false)
            val vipExpire = obj.optString("vipExpire").trim()
            saveSession(uid, tok, nick, avatar, ed, mid, dfid, vipLabel, isVip, vipExpire)
            true
        }.getOrDefault(false)
    }

    private fun saveSession(
        userId: String,
        token: String,
        nickname: String,
        avatarUrl: String,
        edition: KugouEdition = _edition.value,
        mid: String = ensureMid(),
        dfid: String = ensureDfid(),
        vipLabel: String = prefs.getString(KEY_VIP_LABEL, "").orEmpty(),
        isVip: Boolean = prefs.getBoolean(KEY_IS_VIP, false),
        vipExpire: String = prefs.getString(KEY_VIP_EXPIRE, "").orEmpty(),
    ) {
        _edition.value = edition
        prefs.edit()
            .putString(KEY_EDITION, edition.id)
            .putString(KEY_USER_ID, userId)
            .putString(KEY_TOKEN, token)
            .putString(KEY_MID, mid)
            .putString(KEY_DFID, dfid)
            .putString(KEY_NICKNAME, nickname)
            .putString(KEY_AVATAR, avatarUrl)
            .putString(KEY_VIP_LABEL, vipLabel)
            .putBoolean(KEY_IS_VIP, isVip)
            .putString(KEY_VIP_EXPIRE, vipExpire)
            .apply()
        _account.value = PlatformAccount(
            platform = currentPlatform(),
            userId = userId,
            nickname = nickname,
            avatarUrl = avatarUrl,
            vipLabel = vipLabel,
            isVip = isVip,
            vipExpireText = vipExpire,
            editionLabel = edition.label,
        )
    }

    private fun loadAccountFromPrefs(): PlatformAccount? {
        val uid = prefs.getString(KEY_USER_ID, null).orEmpty()
        val tok = prefs.getString(KEY_TOKEN, null).orEmpty()
        if (uid.isBlank() || tok.isBlank()) return null
        val ed = KugouEdition.fromId(prefs.getString(KEY_EDITION, KugouEdition.CONCEPT.id))
        return PlatformAccount(
            platform = currentPlatform(),
            userId = uid,
            nickname = prefs.getString(KEY_NICKNAME, "酷狗用户").orEmpty().ifBlank { "酷狗用户" },
            avatarUrl = normalizeHttpsUrl(prefs.getString(KEY_AVATAR, "")),
            vipLabel = prefs.getString(KEY_VIP_LABEL, "").orEmpty(),
            isVip = prefs.getBoolean(KEY_IS_VIP, false),
            vipExpireText = prefs.getString(KEY_VIP_EXPIRE, "").orEmpty(),
            editionLabel = ed.label,
        )
    }

    private fun loadCachedLikedHashes(): Set<String> {
        val raw = prefs.getString(KEY_LIKED_CACHE, "").orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
    }

    private fun saveCachedLikedHashes(hashes: Set<String>) {
        prefs.edit().putString(KEY_LIKED_CACHE, hashes.take(2000).joinToString(",")).apply()
    }

    // ==================== QR Login ====================

    suspend fun createQrSession(): KugouQrSession? = withContext(Dispatchers.IO) {
        val ed = _edition.value
        val qrTxt = "https://h5.kugou.com/apps/loginQRCode/html/index.html?appid=${ed.appid}&"
        val params = linkedMapOf(
            "appid" to "1001",
            "type" to "1",
            "plat" to "4",
            "qrcode_txt" to qrTxt,
            "srcappid" to SRC_APP_ID.toString(),
        )
        val json = requestWeb(
            baseUrl = "https://login-user.kugou.com",
            path = "/v2/qrcode",
            params = params,
        ) ?: return@withContext null
        val data = json.optJSONObject("data") ?: return@withContext null
        val key = data.optString("qrcode").trim()
        if (key.isBlank()) return@withContext null
        val qrImg = data.optString("qrcode_img").trim()
        KugouQrSession(
            key = key,
            qrUrl = "https://h5.kugou.com/apps/loginQRCode/html/index.html?appid=${ed.appid}&qrcode=$key",
            qrImageBase64 = qrImg,
        )
    }

    suspend fun pollQrStatus(qrKey: String): KugouQrCheckResult = withContext(Dispatchers.IO) {
        val ed = _edition.value
        val params = linkedMapOf(
            "plat" to "4",
            "appid" to ed.appid.toString(),
            "srcappid" to SRC_APP_ID.toString(),
            "qrcode" to qrKey,
        )
        val json = requestWeb(
            baseUrl = "https://login-user.kugou.com",
            path = "/v2/get_userinfo_qrcode",
            params = params,
        ) ?: return@withContext KugouQrCheckResult(KugouQrState.ERROR, "网络请求失败")
        val data = json.optJSONObject("data")
            ?: return@withContext KugouQrCheckResult(KugouQrState.ERROR, json.optString("error_msg", "状态查询失败"))
        when (data.optInt("status", -1)) {
            0 -> KugouQrCheckResult(KugouQrState.EXPIRED, "二维码已过期，请刷新")
            1 -> KugouQrCheckResult(KugouQrState.WAITING, "请使用酷狗音乐 App 扫码")
            2 -> KugouQrCheckResult(KugouQrState.SCANNED, "已扫码，请在手机上确认登录")
            4 -> {
                val uid = data.optString("userid").trim()
                val tok = data.optString("token").trim()
                val nick = data.optString("nickname").trim().ifBlank { "酷狗用户 $uid" }
                val pic = normalizeHttpsUrl(data.optString("pic"))
                if (uid.isNotBlank() && tok.isNotBlank()) {
                    saveSession(uid, tok, nick, pic, ed)
                    refreshVipInfo()
                    KugouQrCheckResult(KugouQrState.CONFIRMED, "登录成功", _account.value)
                } else {
                    KugouQrCheckResult(KugouQrState.ERROR, "未获取到登录凭证")
                }
            }
            else -> KugouQrCheckResult(KugouQrState.WAITING, "等待扫码…")
        }
    }

    // ==================== Phone SMS Login ====================

    suspend fun sendSmsCode(mobile: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val clean = mobile.filter { it.isDigit() }
        if (clean.length < 11) return@withContext false to "请输入 11 位手机号"
        val body = JSONObject()
            .put("businessid", 5)
            .put("mobile", clean)
            .put("plat", 3)
            .toString()
        val json = requestAndroid(
            baseUrl = "https://login.user.kugou.com",
            path = "/v7/send_mobile_code",
            method = "POST",
            extraParams = emptyMap(),
            bodyJson = body,
        ) ?: return@withContext false to "发送验证码失败，请检查网络"
        val status = json.optInt("status", 0)
        if (status == 1) {
            true to "验证码已发送，请查收短信"
        } else {
            false to json.optString("error_msg", "发送失败（错误码 ${json.optInt("error_code", -1)}）")
        }
    }

    suspend fun loginWithSms(mobile: String, code: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanMobile = mobile.filter { it.isDigit() }
        val cleanCode = code.trim()
        if (cleanMobile.length < 11 || cleanCode.length < 4) {
            return@withContext false to "请填写完整手机号与验证码"
        }
        val body = JSONObject()
            .put("mobile", cleanMobile)
            .put("code", cleanCode)
            .put("plat", 1)
            .put("support_multi", 1)
            .put("clienttime_ms", System.currentTimeMillis())
            .toString()
        val json = requestAndroid(
            baseUrl = "https://login.user.kugou.com",
            path = "/v7/login_by_verifycode",
            method = "POST",
            extraParams = emptyMap(),
            bodyJson = body,
        ) ?: return@withContext false to "登录请求失败"
        val data = json.optJSONObject("data")
        val uid = data?.optString("userid").orEmpty().trim()
        val tok = data?.optString("token").orEmpty().trim()
        if (json.optInt("status", 0) == 1 && uid.isNotBlank() && tok.isNotBlank()) {
            val nick = data?.optString("nickname").orEmpty().trim().ifBlank { "酷狗用户 $uid" }
            val pic = normalizeHttpsUrl(data?.optString("pic"))
            saveSession(uid, tok, nick, pic, _edition.value)
            refreshVipInfo()
            true to "登录成功"
        } else {
            false to (json.optString("error_msg").ifBlank { "验证码登录失败，建议使用酷狗 App 扫码登录" })
        }
    }

    // ==================== Concept VIP Status & Manual Daily Claim ====================

    suspend fun refreshVipInfo(): PlatformAccount? = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext null
        val json = requestAndroid(
            baseUrl = "https://kugouvip.kugou.com",
            path = "/v1/get_union_vip",
            method = "GET",
            extraParams = mapOf("busi_type" to if (_edition.value == KugouEdition.CONCEPT) "concept" else "kugou"),
        )
        val data = json?.optJSONObject("data")
        if (data != null) {
            val isVip = data.optInt("is_vip", 0) == 1 || data.optInt("vip_type", 0) > 0
            val expire = data.optString("vip_end_time")
                .ifBlank { data.optString("m_end_time") }
                .ifBlank { data.optString("su_vip_end_time") }
                .trim()
            val label = when {
                isVip && _edition.value == KugouEdition.CONCEPT -> "概念版 VIP"
                isVip -> "酷狗 VIP"
                _edition.value == KugouEdition.CONCEPT -> "概念版 · 可手动领每日 VIP"
                else -> "普通用户"
            }
            val current = _account.value
            if (current != null) {
                saveSession(
                    userId = current.userId,
                    token = currentToken(),
                    nickname = current.nickname,
                    avatarUrl = current.avatarUrl,
                    edition = _edition.value,
                    vipLabel = label,
                    isVip = isVip,
                    vipExpire = expire,
                )
            }
        }
        _account.value
    }

    /**
     * Strictly manual user-initiated Concept Edition daily VIP claim.
     * Never invoked automatically in the background.
     */
    suspend fun claimConceptDailyVip(): KugouVipClaimResult = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            return@withContext KugouVipClaimResult(false, "请先登录酷狗概念版账号")
        }
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val json = requestAndroid(
            baseUrl = "https://gateway.kugou.com",
            path = "/youth/v1/recharge/receive_vip_listen_song",
            method = "POST",
            extraParams = mapOf(
                "source_id" to "90139",
                "receive_day" to todayStr,
            ),
            bodyJson = "",
            contentType = "application/x-www-form-urlencoded",
            forceEdition = KugouEdition.CONCEPT,
        ) ?: return@withContext KugouVipClaimResult(false, "网络异常，领取失败，请稍后重试")

        val status = json.optInt("status", 0)
        val errCode = json.optInt("error_code", 0)
        val errMsg = json.optString("error_msg").trim()
        if (status == 1 || errCode == 0) {
            refreshVipInfo()
            KugouVipClaimResult(true, "已成功领取今日概念版免费 VIP（1 天）")
        } else if (errMsg.contains("已领取") || errCode == 131001) {
            refreshVipInfo()
            KugouVipClaimResult(true, "今日免费 VIP 已领取过，当前权益有效")
        } else {
            KugouVipClaimResult(false, errMsg.ifBlank { "领取失败（错误码 $errCode），请确认已切换至酷狗概念版账号" })
        }
    }

    // ==================== Playlists, Likes, Daily Recommend & Search ====================

    suspend fun fetchPlaylists(): List<PlatformPlaylist> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext emptyList()
        val uid = currentUserId()
        val tok = currentToken()
        val body = JSONObject()
            .put("userid", uid)
            .put("token", tok)
            .put("total_ver", 979)
            .put("type", 2)
            .put("page", 1)
            .put("pagesize", 50)
            .toString()
        val json = requestAndroid(
            baseUrl = "https://gateway.kugou.com",
            path = "/v7/get_all_list",
            method = "POST",
            extraParams = mapOf(
                "plat" to "1",
                "userid" to uid,
                "token" to tok,
            ),
            bodyJson = body,
            extraHeaders = mapOf("x-router" to "cloudlist.service.kugou.com"),
        ) ?: return@withContext emptyList()

        val listArr = json.optJSONObject("data")?.optJSONArray("info") ?: return@withContext emptyList()
        val result = mutableListOf<PlatformPlaylist>()
        for (i in 0 until listArr.length()) {
            val item = listArr.optJSONObject(i) ?: continue
            val name = item.optString("name").trim()
            if (name.isBlank()) continue
            val listId = item.optInt("listid", 0)
            val globalId = item.optString("global_collection_id").trim().ifBlank { listId.toString() }
            val count = item.optInt("count", 0)
            val pic = normalizeHttpsUrl(item.optString("pic").replace("{size}", "400"))
            val isFav = listId == 2 || name == "我喜欢" || name.contains("我喜欢的音乐")
            if (isFav && listId > 0) {
                cachedFavoriteListId = listId
                prefs.edit().putInt(KEY_FAV_LIST_ID, listId).apply()
            }
            result += PlatformPlaylist(
                id = globalId,
                platform = currentPlatform(),
                name = name,
                coverUrl = pic,
                trackCount = count,
                isFavorite = isFav,
                globalCollectionId = globalId,
                listId = listId,
            )
        }
        result.sortedByDescending { it.isFavorite }
    }

    suspend fun fetchPlaylistTracks(playlist: PlatformPlaylist, pageSize: Int = 80): List<PlatformTrack> =
        withContext(Dispatchers.IO) {
            if (!isLoggedIn()) return@withContext emptyList()
            val json = requestAndroid(
                baseUrl = "https://gateway.kugou.com",
                path = "/pubsongs/v2/get_other_list_file_nofilt",
                method = "GET",
                extraParams = mapOf(
                    "area_code" to "1",
                    "begin_idx" to "0",
                    "plat" to "1",
                    "type" to "1",
                    "mode" to "1",
                    "personal_switch" to "1",
                    "pagesize" to pageSize.toString(),
                    "global_collection_id" to playlist.globalCollectionId,
                ),
            ) ?: return@withContext emptyList()
            val songsArr = json.optJSONObject("data")?.optJSONArray("songs") ?: return@withContext emptyList()
            val tracks = parseKugouSongArray(songsArr)
            if (playlist.isFavorite) {
                val serverHashes = tracks.mapNotNull { t ->
                    val h = t.hash.lowercase()
                    if (h.isNotBlank() && t.fileId > 0L) cachedTrackFileIds[h] = t.fileId
                    h.takeIf { it.isNotBlank() }
                }.toSet()
                val merged = likeOverrides.mergeWithServer(serverHashes)
                _likedHashes.value = merged
                saveCachedLikedHashes(merged)
            }
            tracks
        }

    suspend fun fetchDailyRecommend(): List<PlatformTrack> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext emptyList()
        val json = requestAndroid(
            baseUrl = "https://gateway.kugou.com",
            path = "/everyday_song_recommend",
            method = "POST",
            extraParams = mapOf("platform" to "ios"),
            bodyJson = "",
            extraHeaders = mapOf("x-router" to "everydayrec.service.kugou.com"),
        ) ?: return@withContext emptyList()
        val arr = json.optJSONObject("data")?.optJSONArray("song_list") ?: return@withContext emptyList()
        parseKugouSongArray(arr)
    }

    suspend fun searchTracks(query: String, limit: Int = 25): List<PlatformTrack> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val url = "https://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=" +
            URLEncoder.encode(trimmed, "UTF-8") + "&page=1&pagesize=$limit&showtype=1"
        val text = httpGetPlain(url) ?: return@withContext emptyList()
        val arr = runCatching { JSONObject(text).optJSONObject("data")?.optJSONArray("info") }.getOrNull()
            ?: return@withContext emptyList()
        val list = mutableListOf<PlatformTrack>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val hash = item.optString("hash").trim().ifBlank { item.optString("sqhash").trim() }
            val title = item.optString("songname").trim()
            if (hash.isBlank() || title.isBlank()) continue
            val artist = item.optString("singername").trim().ifBlank { "未知音乐人" }
            val album = item.optString("album_name").trim()
            val albumId = item.optString("album_id").toLongOrNull() ?: item.optLong("album_id", 0L)
            val albumAudioId = item.optLong("album_audio_id", 0L)
            val durationMs = item.optLong("duration", 0L) * 1000L
            list += PlatformTrack(
                id = hash,
                platform = currentPlatform(),
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                hash = hash,
                albumId = albumId,
                albumAudioId = albumAudioId,
            )
        }
        list
    }

    suspend fun toggleLike(track: PlatformTrack): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext false to "请先登录酷狗账号"
        val h = track.hash.lowercase().ifBlank { track.id.lowercase() }
        val currentlyLiked = h in _likedHashes.value
        val targetLiked = !currentlyLiked
        likeOverrides.record(h, targetLiked)
        val optimistic = if (targetLiked) _likedHashes.value + h else _likedHashes.value - h
        _likedHashes.value = optimistic
        saveCachedLikedHashes(optimistic)

        val uid = currentUserId()
        val tok = currentToken()
        val ok = if (targetLiked) {
            val nowSec = (System.currentTimeMillis() / 1000L).toString()
            val resource = JSONArray().put(
                JSONObject()
                    .put("number", 1)
                    .put("name", "${track.artist} - ${track.title}")
                    .put("hash", track.hash.ifBlank { track.id })
                    .put("size", 0)
                    .put("sort", 0)
                    .put("timelen", track.durationMs)
                    .put("bitrate", 0)
                    .put("album_id", track.albumId)
                    .put("mixsongid", track.mixSongId),
            )
            val body = JSONObject()
                .put("userid", uid)
                .put("token", tok)
                .put("listid", cachedFavoriteListId)
                .put("list_ver", 0)
                .put("type", 0)
                .put("slow_upload", 1)
                .put("scene", "false;null")
                .put("data", resource)
                .toString()
            val res = requestAndroid(
                baseUrl = "https://gateway.kugou.com",
                path = "/cloudlist.service/v6/add_song",
                method = "POST",
                extraParams = mapOf(
                    "last_time" to nowSec,
                    "last_area" to "gztx",
                    "userid" to uid,
                    "token" to tok,
                ),
                bodyJson = body,
            )
            res?.optInt("status", 0) == 1
        } else {
            val fid = track.fileId.takeIf { it > 0L } ?: cachedTrackFileIds[h] ?: 0L
            if (fid > 0L) {
                val body = JSONObject()
                    .put("listid", cachedFavoriteListId)
                    .put("userid", uid)
                    .put("data", JSONArray().put(JSONObject().put("fileid", fid)))
                    .put("type", 0)
                    .put("token", tok)
                    .put("list_ver", 0)
                    .toString()
                val res = requestAndroid(
                    baseUrl = "https://gateway.kugou.com",
                    path = "/v4/delete_songs",
                    method = "POST",
                    extraParams = emptyMap(),
                    bodyJson = body,
                    extraHeaders = mapOf("x-router" to "cloudlist.service.kugou.com"),
                )
                res?.optInt("status", 0) == 1
            } else {
                false
            }
        }
        val msg = if (targetLiked) {
            if (ok) "已添加到酷狗「我喜欢」" else "已本地标记喜欢（稍后自动同步）"
        } else {
            if (ok) "已取消喜欢" else "已取消本地喜欢标记"
        }
        true to msg
    }

    /**
     * Resolve authenticated Kugou / Concept Edition stream URL (supports 128/320/flac).
     */
    suspend fun resolveTrackAudio(
        track: ExternalTrack,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): ResolvedExternalAudio? = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext null
        val hash = track.urlId.ifBlank { track.id }.lowercase()
        if (hash.length < 16) return@withContext null
        val ed = _edition.value
        val qualityCandidates = when (quality) {
            NetEaseQuality.LOSSLESS, NetEaseQuality.DOLBY -> listOf("flac", "320", "128")
            NetEaseQuality.EXHIGH -> listOf("320", "128")
            NetEaseQuality.STANDARD -> listOf("128")
        }
        for (q in qualityCandidates) {
            val params = linkedMapOf(
                "album_id" to (track.picId.toLongOrNull() ?: 0L).toString(),
                "area_code" to "1",
                "hash" to hash,
                "ssa_flag" to "is_fromtrack",
                "version" to "11430",
                "page_id" to ed.pageId.toString(),
                "quality" to q,
                "album_audio_id" to (track.copyrightId.toLongOrNull() ?: 0L).toString(),
                "behavior" to "play",
                "pid" to ed.pid.toString(),
                "cmd" to "26",
                "pidversion" to "3001",
                "IsFreePart" to "0",
                "ppage_id" to ed.ppageId,
                "cdnBackup" to "1",
                "module" to "",
                "clientver" to "11430",
            )
            val json = requestAndroid(
                baseUrl = "https://gateway.kugou.com",
                path = "/v5/url",
                method = "GET",
                extraParams = params,
                extraHeaders = mapOf("x-router" to "trackercdn.kugou.com"),
                includeSignKey = true,
                signKeyHash = hash,
            ) ?: continue
            val urlArr = json.optJSONArray("url")
            val firstUrl = if (urlArr != null && urlArr.length() > 0) urlArr.optString(0).trim() else ""
            if (firstUrl.startsWith("http")) {
                val isLossless = q == "flac" || firstUrl.contains(".flac", ignoreCase = true)
                return@withContext ResolvedExternalAudio(
                    url = normalizeHttpsUrl(firstUrl),
                    qualityLabel = when {
                        isLossless -> "${ed.shortLabel} 无损"
                        q == "320" -> "${ed.shortLabel} 320k"
                        else -> "${ed.shortLabel} 标准"
                    },
                    isDolbyAtmos = false,
                    isLossless = isLossless,
                )
            }
        }
        null
    }

    // ==================== Parsing & Signed HTTP Helpers ====================

    private fun parseKugouSongArray(arr: JSONArray): List<PlatformTrack> {
        val out = mutableListOf<PlatformTrack>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val hash = item.optString("hash").trim()
                .ifBlank { item.optJSONObject("audio_info")?.optString("hash").orEmpty().trim() }
            val rawName = item.optString("name").trim()
                .ifBlank { item.optString("songname").trim() }
                .ifBlank { item.optString("filename").trim() }
            if (hash.isBlank() || rawName.isBlank()) continue
            val parts = rawName.split(" - ", limit = 2)
            val artistFromField = item.optString("singername").trim()
                .ifBlank { item.optString("author_name").trim() }
            val (artist, title) = if (artistFromField.isNotBlank()) {
                artistFromField to rawName.removePrefix("$artistFromField - ").trim()
            } else if (parts.size == 2) {
                parts[0].trim() to parts[1].trim()
            } else {
                "未知音乐人" to rawName
            }
            val cover = normalizeHttpsUrl(
                item.optString("cover").ifBlank { item.optString("sizable_cover") }.replace("{size}", "400"),
            )
            val album = item.optString("albuminfo").takeIf { !it.startsWith("{") }.orEmpty()
                .ifBlank { item.optJSONObject("albuminfo")?.optString("name").orEmpty() }
                .ifBlank { item.optString("album_name").trim() }
            val albumId = item.optLong("album_id", 0L)
            val albumAudioId = item.optLong("album_audio_id", 0L)
            val mixSongId = item.optLong("mixsongid", 0L)
            val fileId = item.optLong("fileid", 0L)
            val rawDur = item.optLong("timelen", item.optLong("duration", 0L))
            val durationMs = if (rawDur in 1L..3600L) rawDur * 1000L else rawDur
            out += PlatformTrack(
                id = hash,
                platform = currentPlatform(),
                title = title,
                artist = artist,
                album = album,
                coverUrl = cover,
                durationMs = durationMs,
                hash = hash,
                albumId = albumId,
                albumAudioId = albumAudioId,
                mixSongId = mixSongId,
                fileId = fileId,
            )
        }
        return out
    }

    private fun requestWeb(
        baseUrl: String,
        path: String,
        params: Map<String, String>,
    ): JSONObject? {
        val ed = _edition.value
        val dfid = ensureDfid()
        val mid = ensureMid()
        val clientTimeSec = (System.currentTimeMillis() / 1000L).toString()
        val fullParams = buildWebSignedParams(
            params = params,
            clientVer = ed.clientver.toString(),
            dfid = dfid,
            mid = mid,
            clientTimeSec = clientTimeSec,
        )
        val qs = fullParams.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val text = httpRequest(
            urlStr = "$baseUrl$path?$qs",
            method = "GET",
            headers = mapOf(
                "dfid" to dfid,
                "mid" to mid,
                "clienttime" to clientTimeSec,
            ),
        ) ?: return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    private fun requestAndroid(
        baseUrl: String,
        path: String,
        method: String,
        extraParams: Map<String, String>,
        bodyJson: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        contentType: String = "application/json; charset=UTF-8",
        includeSignKey: Boolean = false,
        signKeyHash: String = "",
        forceEdition: KugouEdition? = null,
    ): JSONObject? {
        val ed = forceEdition ?: _edition.value
        val mid = ensureMid()
        val dfid = ensureDfid()
        val uid = currentUserId().ifBlank { "0" }
        val tok = currentToken()
        val clientTimeSec = (System.currentTimeMillis() / 1000L).toString()

        val params = linkedMapOf<String, String>()
        params["dfid"] = dfid
        params["mid"] = mid
        params["uuid"] = mid
        params["appid"] = ed.appid.toString()
        params["clientver"] = ed.clientver.toString()
        params["clienttime"] = clientTimeSec
        if (uid != "0") params["userid"] = uid
        if (tok.isNotBlank()) params["token"] = tok
        params.putAll(extraParams)
        if (includeSignKey && signKeyHash.isNotBlank()) {
            params["key"] = signKey(signKeyHash, mid, uid, ed)
        }
        params["signature"] = signatureAndroidParams(params, bodyJson.orEmpty(), ed)

        val qs = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val headers = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "clienttime" to clientTimeSec,
            "kg-rc" to "1",
            "kg-thash" to "5d816a0",
            "kg-rec" to "1",
            "kg-rf" to "B9EDA08A64250DE12A48D8A1A3C6E9F4",
            "Content-Type" to contentType,
        )
        headers.putAll(extraHeaders)
        val text = httpRequest(
            urlStr = "$baseUrl$path?$qs",
            method = method,
            headers = headers,
            body = bodyJson,
        ) ?: return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    private fun httpGetPlain(urlStr: String): String? = httpRequest(urlStr, "GET", emptyMap(), null)

    private fun httpRequest(
        urlStr: String,
        method: String,
        headers: Map<String, String>,
        body: String? = null,
    ): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", USER_AGENT)
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (method == "POST") {
                    doOutput = true
                }
            }
            if (method == "POST") {
                conn.outputStream.use { os ->
                    os.write((body ?: "").toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            conn.disconnect()
            text
        }.getOrNull()
    }

    companion object {
        private const val PREFS_NAME = "kugou_direct_session"
        private const val KEY_EDITION = "edition"
        private const val KEY_USER_ID = "userid"
        private const val KEY_TOKEN = "token"
        private const val KEY_MID = "mid"
        private const val KEY_DFID = "dfid"
        private const val KEY_NICKNAME = "nickname"
        private const val KEY_AVATAR = "avatar"
        private const val KEY_VIP_LABEL = "vip_label"
        private const val KEY_IS_VIP = "is_vip"
        private const val KEY_VIP_EXPIRE = "vip_expire"
        private const val KEY_FAV_LIST_ID = "fav_list_id"
        private const val KEY_LIKED_CACHE = "liked_hashes_cache"
        private const val KEY_LIKE_OVERRIDES = "kugou_like_overrides_json"
        private const val SRC_APP_ID = 2919
        private const val WEB_SIGN_SALT = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        internal fun buildWebSignedParams(
            params: Map<String, String>,
            clientVer: String,
            dfid: String,
            mid: String,
            clientTimeSec: String,
        ): LinkedHashMap<String, String> {
            val fullParams = linkedMapOf<String, String>()
            fullParams["dfid"] = dfid
            fullParams["mid"] = mid
            fullParams["uuid"] = "-"
            fullParams["clientver"] = clientVer
            fullParams["clienttime"] = clientTimeSec
            fullParams.putAll(params)
            fullParams["signature"] = signatureWebParams(fullParams)
            return fullParams
        }

        internal fun signatureWebParams(params: Map<String, String>, data: String = ""): String {
            val sorted = params.entries
                .map { "${it.key}=${it.value}" }
                .sorted()
                .joinToString("")
            return md5Hex("$WEB_SIGN_SALT$sorted$data$WEB_SIGN_SALT")
        }

        internal fun signatureAndroidParams(
            params: Map<String, String>,
            data: String = "",
            edition: KugouEdition = KugouEdition.CONCEPT,
        ): String {
            val salt = edition.androidSalt
            val sorted = params.keys.sorted().joinToString("") { k -> "$k=${params[k]}" }
            return md5Hex("$salt$sorted$data$salt")
        }

        internal fun signKey(
            hash: String,
            mid: String,
            userId: String,
            edition: KugouEdition = KugouEdition.CONCEPT,
        ): String {
            return md5Hex("$hash${edition.signKeySalt}${edition.appid}$mid${userId.ifBlank { "0" }}")
        }
    }
}
