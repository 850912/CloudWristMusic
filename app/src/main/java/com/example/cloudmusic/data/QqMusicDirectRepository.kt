package com.cloudwrist.music.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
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
import kotlin.random.Random

enum class QqLoginMethod(val id: String, val label: String) {
    WECHAT("wx", "微信扫码"),
    MOBILE_QQ("qq", "手机 QQ 扫码"),
}

data class QqQrSession(
    val identifier: String,
    val method: QqLoginMethod,
    val qrImageBytes: ByteArray,
)

enum class QqQrState { WAITING, SCANNED, CONFIRMED, EXPIRED, ERROR }

data class QqQrCheckResult(
    val state: QqQrState,
    val message: String = "",
    val account: PlatformAccount? = null,
)

/**
 * Direct QQ Music account repository using `https://u.y.qq.com/cgi-bin/musicu.fcg`.
 * - Supports WeChat QR login & Mobile QQ QR login.
 * - Supports Phone-to-Watch one-tap credential sync.
 * - Supports user playlists, My Favorite (dirid=201), Radar Daily Recommend, search,
 *   24h persistent like-override anti-loss, authenticated vkey audio resolution, and lyrics.
 */
class QqMusicDirectRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val likeOverrides = PersistentLikeOverrideStore(prefs, KEY_LIKE_OVERRIDES)

    private val _account = MutableStateFlow(loadAccountFromPrefs())
    val account: StateFlow<PlatformAccount?> = _account.asStateFlow()

    private val _likedSongMids = MutableStateFlow(loadCachedLikedMids())
    val likedSongMids: StateFlow<Set<String>> = _likedSongMids.asStateFlow()

    private fun currentMusicId(): String = prefs.getString(KEY_MUSIC_ID, null).orEmpty()
    private fun currentMusicKey(): String = prefs.getString(KEY_MUSIC_KEY, null).orEmpty()

    fun isLoggedIn(): Boolean = currentMusicId().isNotBlank() && currentMusicKey().isNotBlank()

    fun logout() {
        likeOverrides.clearAll()
        prefs.edit()
            .remove(KEY_MUSIC_ID)
            .remove(KEY_MUSIC_KEY)
            .remove(KEY_REFRESH_KEY)
            .remove(KEY_NICKNAME)
            .remove(KEY_AVATAR)
            .remove(KEY_VIP_LABEL)
            .remove(KEY_IS_VIP)
            .remove(KEY_LIKED_CACHE)
            .apply()
        _account.value = null
        _likedSongMids.value = emptySet()
    }

    /** Export session JSON for Phone -> Watch one-tap credential sync. */
    fun exportSyncCredentialJson(): String? {
        if (!isLoggedIn()) return null
        val acc = _account.value
        return JSONObject()
            .put("platform", StreamingPlatform.QQ.id)
            .put("musicid", currentMusicId())
            .put("musickey", currentMusicKey())
            .put("refreshKey", prefs.getString(KEY_REFRESH_KEY, "").orEmpty())
            .put("nickname", acc?.nickname.orEmpty())
            .put("avatar", acc?.avatarUrl.orEmpty())
            .put("vipLabel", acc?.vipLabel.orEmpty())
            .put("isVip", acc?.isVip ?: false)
            .toString()
    }

    /** Import session JSON received from Phone on Watch. */
    fun importSyncCredentialJson(rawJson: String): Boolean {
        return runCatching {
            val obj = JSONObject(rawJson)
            val mid = obj.optString("musicid").trim()
            val mkey = obj.optString("musickey").trim()
            if (mid.isBlank() || mkey.isBlank()) return false
            saveSession(
                musicId = mid,
                musicKey = mkey,
                refreshKey = obj.optString("refreshKey").trim(),
                nickname = obj.optString("nickname").trim().ifBlank { "QQ音乐用户 $mid" },
                avatarUrl = normalizeHttpsUrl(obj.optString("avatar")),
                vipLabel = obj.optString("vipLabel").trim(),
                isVip = obj.optBoolean("isVip", false),
            )
            true
        }.getOrDefault(false)
    }

    private fun saveSession(
        musicId: String,
        musicKey: String,
        refreshKey: String = "",
        nickname: String,
        avatarUrl: String,
        vipLabel: String = "",
        isVip: Boolean = false,
    ) {
        prefs.edit()
            .putString(KEY_MUSIC_ID, musicId)
            .putString(KEY_MUSIC_KEY, musicKey)
            .putString(KEY_REFRESH_KEY, refreshKey)
            .putString(KEY_NICKNAME, nickname)
            .putString(KEY_AVATAR, avatarUrl)
            .putString(KEY_VIP_LABEL, vipLabel)
            .putBoolean(KEY_IS_VIP, isVip)
            .apply()
        _account.value = PlatformAccount(
            platform = StreamingPlatform.QQ,
            userId = musicId,
            nickname = nickname,
            avatarUrl = avatarUrl,
            vipLabel = vipLabel,
            isVip = isVip,
            editionLabel = if (musicKey.startsWith("W_X")) "微信账号" else "QQ 账号",
        )
    }

    private fun loadAccountFromPrefs(): PlatformAccount? {
        val mid = prefs.getString(KEY_MUSIC_ID, null).orEmpty()
        val mkey = prefs.getString(KEY_MUSIC_KEY, null).orEmpty()
        if (mid.isBlank() || mkey.isBlank()) return null
        return PlatformAccount(
            platform = StreamingPlatform.QQ,
            userId = mid,
            nickname = prefs.getString(KEY_NICKNAME, "QQ音乐用户").orEmpty().ifBlank { "QQ音乐用户" },
            avatarUrl = normalizeHttpsUrl(prefs.getString(KEY_AVATAR, "")),
            vipLabel = prefs.getString(KEY_VIP_LABEL, "").orEmpty(),
            isVip = prefs.getBoolean(KEY_IS_VIP, false),
            editionLabel = if (mkey.startsWith("W_X")) "微信账号" else "QQ 账号",
        )
    }

    private fun loadCachedLikedMids(): Set<String> {
        val raw = prefs.getString(KEY_LIKED_CACHE, "").orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
    }

    private fun saveCachedLikedMids(mids: Set<String>) {
        prefs.edit().putString(KEY_LIKED_CACHE, mids.take(2000).joinToString(",")).apply()
    }

    // ==================== WeChat & Mobile QQ QR Login ====================

    suspend fun createQrSession(method: QqLoginMethod): QqQrSession? = withContext(Dispatchers.IO) {
        when (method) {
            QqLoginMethod.WECHAT -> createWeChatQr()
            QqLoginMethod.MOBILE_QQ -> createMobileQqQr()
        }
    }

    private fun createWeChatQr(): QqQrSession? {
        val authUrl = "https://open.weixin.qq.com/connect/qrconnect" +
            "?appid=wx48db31d50e334801" +
            "&redirect_uri=" + URLEncoder.encode("https://y.qq.com/portal/wx_redirect.html?login_type=2&surl=https://y.qq.com/", "UTF-8") +
            "&response_type=code&scope=snsapi_login&state=STATE"
        val html = httpGetText(authUrl) ?: return null
        val uuid = Regex("""uuid=([^"&]+)""").find(html)?.groupValues?.getOrNull(1)?.trim() ?: return null
        val imgBytes = httpGetBytes(
            "https://open.weixin.qq.com/connect/qrcode/$uuid",
            extraHeaders = mapOf("Referer" to "https://open.weixin.qq.com/connect/qrconnect"),
        ) ?: return null
        if (imgBytes.size < 200) return null
        return QqQrSession(identifier = uuid, method = QqLoginMethod.WECHAT, qrImageBytes = imgBytes)
    }

    private fun createMobileQqQr(): QqQrSession? {
        val url = "https://ssl.ptlogin2.qq.com/ptqrshow" +
            "?appid=716027609&e=2&l=M&s=3&d=72&v=4&t=${Random.nextDouble()}&daid=383&pt_3rd_aid=100497308"
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", "https://y.qq.com/")
            }
            val cookies = conn.headerFields["Set-Cookie"].orEmpty() + conn.headerFields["set-cookie"].orEmpty()
            val qrsig = cookies.firstNotNullOfOrNull { c ->
                Regex("""qrsig=([^;]+)""").find(c)?.groupValues?.getOrNull(1)
            }.orEmpty()
            val bytes = conn.inputStream.use { it.readBytes() }
            conn.disconnect()
            if (qrsig.isBlank() || bytes.size < 200) null
            else QqQrSession(identifier = qrsig, method = QqLoginMethod.MOBILE_QQ, qrImageBytes = bytes)
        }.getOrNull()
    }

    suspend fun pollQrStatus(session: QqQrSession): QqQrCheckResult = withContext(Dispatchers.IO) {
        when (session.method) {
            QqLoginMethod.WECHAT -> pollWeChatQr(session.identifier)
            QqLoginMethod.MOBILE_QQ -> pollMobileQqQr(session.identifier)
        }
    }

    private fun pollWeChatQr(uuid: String): QqQrCheckResult {
        val raw = httpGetText(
            "https://lp.open.weixin.qq.com/connect/l/qrconnect?uuid=${URLEncoder.encode(uuid, "UTF-8")}&_=${System.currentTimeMillis()}",
            extraHeaders = mapOf("Referer" to "https://open.weixin.qq.com/"),
        ) ?: return QqQrCheckResult(QqQrState.WAITING, "等待微信扫码…")
        val errCode = Regex("""window\.wx_errcode=(\d+);""").find(raw)?.groupValues?.getOrNull(1).orEmpty()
        val wxCode = Regex("""window\.wx_code='([^']*)';""").find(raw)?.groupValues?.getOrNull(1).orEmpty()
        return when (errCode) {
            "405" -> {
                if (wxCode.isBlank()) return QqQrCheckResult(QqQrState.ERROR, "未获取到微信授权码")
                authorizeWxCode(wxCode)
            }
            "404" -> QqQrCheckResult(QqQrState.SCANNED, "已扫码，请在微信上点击确认")
            "403" -> QqQrCheckResult(QqQrState.EXPIRED, "已取消或拒绝登录")
            "402" -> QqQrCheckResult(QqQrState.EXPIRED, "二维码已过期，请刷新")
            else -> QqQrCheckResult(QqQrState.WAITING, "请使用微信扫一扫登录")
        }
    }

    private fun authorizeWxCode(wxCode: String): QqQrCheckResult {
        val body = JSONObject()
            .put("comm", buildCommonParams(authenticated = false).put("tmeLoginType", "1"))
            .put(
                "music.login.LoginServer.Login",
                JSONObject()
                    .put("module", "music.login.LoginServer")
                    .put("method", "Login")
                    .put(
                        "param",
                        JSONObject()
                            .put("code", wxCode)
                            .put("strAppid", "wx48db31d50e334801"),
                    ),
            )
        val resp = postMusicu(body, authenticated = false)
            ?: return QqQrCheckResult(QqQrState.ERROR, "微信换取音乐凭证失败")
        val login = resp.optJSONObject("music.login.LoginServer.Login")
        val user = login?.optJSONObject("data")
        val musicId = user?.optString("str_musicid").orEmpty()
            .ifBlank { user?.optString("musicid").orEmpty() }
            .ifBlank { user?.optString("uin").orEmpty() }
            .trim()
        val musicKey = user?.optString("musickey").orEmpty()
            .ifBlank { user?.optString("music_key").orEmpty() }
            .trim()
        if (musicId.isBlank() || musicKey.isBlank()) {
            return QqQrCheckResult(QqQrState.ERROR, login?.optString("msg").orEmpty().ifBlank { "QQ 音乐授权失败" })
        }
        val nick = user?.optString("nick").orEmpty()
            .ifBlank { user?.optString("nickname").orEmpty() }
            .ifBlank { "QQ音乐用户 $musicId" }
        val avatar = normalizeHttpsUrl(user?.optString("headurl").orEmpty().ifBlank { user?.optString("avatar").orEmpty() })
        saveSession(
            musicId = musicId,
            musicKey = musicKey,
            refreshKey = user?.optString("refresh_key").orEmpty(),
            nickname = nick,
            avatarUrl = avatar,
            vipLabel = "QQ 音乐直连",
            isVip = false,
        )
        return QqQrCheckResult(QqQrState.CONFIRMED, "QQ 音乐登录成功", _account.value)
    }

    private fun pollMobileQqQr(qrsig: String): QqQrCheckResult {
        val url = "https://ssl.ptlogin2.qq.com/ptqrlogin" +
            "?u1=" + URLEncoder.encode("https://y.qq.com/", "UTF-8") +
            "&ptqrtoken=${hash33(qrsig)}&ptredirect=0&h=1&t=1&g=1&from_ui=1&ptlang=2052" +
            "&action=0-0-${System.currentTimeMillis()}&js_ver=20102616&js_type=1&login_sig=" +
            "&pt_uistyle=40&aid=716027609&daid=383&pt_3rd_aid=100497308"
        val raw = httpGetText(
            url,
            extraHeaders = mapOf(
                "Cookie" to "qrsig=$qrsig;",
                "Referer" to "https://xui.ptlogin2.qq.com/",
            ),
        ) ?: return QqQrCheckResult(QqQrState.WAITING, "等待手机 QQ 扫码…")
        return when {
            raw.contains("'66'") -> QqQrCheckResult(QqQrState.WAITING, "请使用手机 QQ 扫码")
            raw.contains("'67'") -> QqQrCheckResult(QqQrState.SCANNED, "已扫码，请在手机 QQ 确认")
            raw.contains("'65'") -> QqQrCheckResult(QqQrState.EXPIRED, "二维码已过期，请刷新")
            raw.contains("'0'") -> {
                val redirectUrl = Regex("""'0','0','([^']+)'""").find(raw)?.groupValues?.getOrNull(1).orEmpty()
                if (redirectUrl.isBlank()) {
                    QqQrCheckResult(QqQrState.ERROR, "QQ 回调解析失败，建议改用微信扫码")
                } else {
                    completeMobileQqRedirect(redirectUrl)
                }
            }
            else -> QqQrCheckResult(QqQrState.WAITING, "等待扫码确认…")
        }
    }

    private fun completeMobileQqRedirect(redirectUrl: String): QqQrCheckResult {
        return runCatching {
            val conn = (URL(redirectUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val cookies = (conn.headerFields["Set-Cookie"].orEmpty() + conn.headerFields["set-cookie"].orEmpty()).joinToString("; ")
            conn.disconnect()
            val uin = Regex("""uin=o?0*(\d+)""").find(cookies)?.groupValues?.getOrNull(1).orEmpty()
            val key = Regex("""(?:qqmusic_key|qm_keyst|p_skey)=([^;]+)""").find(cookies)?.groupValues?.getOrNull(1).orEmpty()
            if (uin.isNotBlank() && key.isNotBlank()) {
                saveSession(
                    musicId = uin,
                    musicKey = key,
                    nickname = "QQ用户 $uin",
                    avatarUrl = "https://q1.qlogo.cn/g?b=qq&nk=$uin&s=640",
                    vipLabel = "QQ 音乐直连",
                )
                QqQrCheckResult(QqQrState.CONFIRMED, "登录成功", _account.value)
            } else {
                QqQrCheckResult(QqQrState.ERROR, "手机 QQ 凭证受限，推荐使用「微信扫码」直连登录")
            }
        }.getOrElse {
            QqQrCheckResult(QqQrState.ERROR, "手机 QQ 登录失败，推荐使用「微信扫码」")
        }
    }

    // ==================== User Playlists, Favorite, Radar & Search ====================

    suspend fun fetchPlaylists(): List<PlatformPlaylist> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext emptyList()
        val playlists = mutableListOf<PlatformPlaylist>()
        playlists += PlatformPlaylist(
            id = "201",
            platform = StreamingPlatform.QQ,
            name = "我喜欢的音乐",
            coverUrl = _account.value?.avatarUrl.orEmpty(),
            trackCount = _likedSongMids.value.size,
            isFavorite = true,
            listId = 201,
        )
        val body = JSONObject().put(
            "music.musicasset.PlaylistBaseRead",
            JSONObject()
                .put("module", "music.musicasset.PlaylistBaseRead")
                .put("method", "GetPlaylistByUin")
                .put("param", JSONObject().put("uin", currentMusicId())),
        )
        val resp = postMusicu(body, authenticated = true) ?: return@withContext playlists
        val data = resp.optJSONObject("music.musicasset.PlaylistBaseRead")?.optJSONObject("data")
        val arr = data?.optJSONArray("v_playlist") ?: return@withContext playlists
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val tid = item.optLong("tid", 0L)
            val dirId = item.optInt("dirId", 0)
            val name = item.optString("dirName").trim()
            if (name.isBlank() || dirId == 201) continue
            playlists += PlatformPlaylist(
                id = if (tid > 0L) tid.toString() else dirId.toString(),
                platform = StreamingPlatform.QQ,
                name = name,
                coverUrl = normalizeHttpsUrl(item.optString("picUrl")),
                trackCount = item.optInt("songNum", 0),
                isFavorite = false,
                listId = dirId,
            )
        }
        playlists
    }

    suspend fun fetchPlaylistTracks(playlist: PlatformPlaylist, limit: Int = 80): List<PlatformTrack> =
        withContext(Dispatchers.IO) {
            if (!isLoggedIn()) return@withContext emptyList()
            val param = if (playlist.isFavorite) {
                val encUin = fetchEncryptUin()
                JSONObject()
                    .put("disstid", 0)
                    .put("dirid", 201)
                    .put("tag", true)
                    .put("song_begin", 0)
                    .put("song_num", limit)
                    .put("userinfo", true)
                    .put("orderlist", true)
                    .put("enc_host_uin", encUin)
            } else {
                JSONObject()
                    .put("disstid", playlist.id.toLongOrNull() ?: 0L)
                    .put("dirid", 0)
                    .put("tag", true)
                    .put("song_begin", 0)
                    .put("song_num", limit)
                    .put("userinfo", true)
                    .put("orderlist", true)
                    .put("onlysonglist", false)
            }
            val body = JSONObject().put(
                "music.srfDissInfo.DissInfo",
                JSONObject()
                    .put("module", "music.srfDissInfo.DissInfo")
                    .put("method", "CgiGetDiss")
                    .put("param", param),
            )
            val resp = postMusicu(body, authenticated = true) ?: return@withContext emptyList()
            val arr = resp.optJSONObject("music.srfDissInfo.DissInfo")
                ?.optJSONObject("data")
                ?.optJSONArray("songlist") ?: return@withContext emptyList()
            val tracks = parseQqSongArray(arr)
            if (playlist.isFavorite) {
                val serverMids = tracks.mapNotNull { it.songMid.takeIf(String::isNotBlank) }.toSet()
                val merged = likeOverrides.mergeWithServer(serverMids)
                _likedSongMids.value = merged
                saveCachedLikedMids(merged)
            }
            tracks
        }

    suspend fun fetchDailyRecommend(): List<PlatformTrack> = withContext(Dispatchers.IO) {
        val body = JSONObject().put(
            "music.recommend.TrackRelationServer",
            JSONObject()
                .put("module", "music.recommend.TrackRelationServer")
                .put("method", "GetRadarSong")
                .put(
                    "param",
                    JSONObject()
                        .put("Page", 1)
                        .put("ReqType", 0)
                        .put("FavSongs", JSONArray())
                        .put("EntranceSongs", JSONArray()),
                ),
        )
        val resp = postMusicu(body, authenticated = isLoggedIn()) ?: return@withContext emptyList()
        val data = resp.optJSONObject("music.recommend.TrackRelationServer")?.optJSONObject("data")
        val arr = data?.optJSONArray("TrackList") ?: data?.optJSONArray("SongList") ?: return@withContext emptyList()
        parseQqSongArray(arr)
    }

    suspend fun searchTracks(query: String, limit: Int = 25): List<PlatformTrack> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val body = JSONObject().put(
            "music.search.SearchCgiService",
            JSONObject()
                .put("module", "music.search.SearchCgiService")
                .put("method", "DoSearchForQQMusicDesktop")
                .put(
                    "param",
                    JSONObject()
                        .put("query", trimmed)
                        .put("pageNum", 1)
                        .put("numPerPage", limit)
                        .put("search_type", 0),
                ),
        )
        val resp = postMusicu(body, authenticated = isLoggedIn()) ?: return@withContext emptyList()
        val arr = resp.optJSONObject("music.search.SearchCgiService")
            ?.optJSONObject("data")
            ?.optJSONObject("body")
            ?.optJSONObject("song")
            ?.optJSONArray("list") ?: return@withContext emptyList()
        parseQqSongArray(arr)
    }

    suspend fun toggleLike(track: PlatformTrack): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext false to "请先登录 QQ 音乐账号"
        val mid = track.songMid.ifBlank { track.id }
        val currentlyLiked = mid in _likedSongMids.value
        val targetLiked = !currentlyLiked
        likeOverrides.record(mid, targetLiked)
        val optimistic = if (targetLiked) _likedSongMids.value + mid else _likedSongMids.value - mid
        _likedSongMids.value = optimistic
        saveCachedLikedMids(optimistic)

        val method = if (targetLiked) "AddSonglist" else "DelSonglist"
        val ok = if (track.numericSongId > 0L) {
            val body = JSONObject().put(
                "music.musicasset.PlaylistDetailWrite",
                JSONObject()
                    .put("module", "music.musicasset.PlaylistDetailWrite")
                    .put("method", method)
                    .put(
                        "param",
                        JSONObject()
                            .put("dirId", 201)
                            .put(
                                "v_songInfo",
                                JSONArray().put(
                                    JSONObject().put("songType", 0).put("songId", track.numericSongId),
                                ),
                            ),
                    ),
            )
            val resp = postMusicu(body, authenticated = true)
            resp?.optJSONObject("music.musicasset.PlaylistDetailWrite")?.optInt("code", -1) == 0
        } else {
            false
        }
        val msg = if (targetLiked) {
            if (ok) "已添加到 QQ 音乐「我喜欢」" else "已本地标记喜欢（稍后同步）"
        } else {
            if (ok) "已取消喜欢" else "已取消本地喜欢标记"
        }
        true to msg
    }

    /**
     * Resolve authenticated QQ Music stream URL via `music.vkey.GetVkey.UrlGetVkey`.
     */
    suspend fun resolveTrackAudio(
        track: ExternalTrack,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): ResolvedExternalAudio? = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext null
        val mid = track.urlId.ifBlank { track.id }
        if (mid.isBlank()) return@withContext null
        val tiers = when (quality) {
            NetEaseQuality.LOSSLESS, NetEaseQuality.DOLBY -> listOf(
                Triple("F000", ".flac", "QQ 无损"),
                Triple("M800", ".mp3", "QQ 320k"),
                Triple("M500", ".mp3", "QQ 标准"),
            )
            NetEaseQuality.EXHIGH -> listOf(
                Triple("M800", ".mp3", "QQ 320k"),
                Triple("M500", ".mp3", "QQ 标准"),
            )
            NetEaseQuality.STANDARD -> listOf(Triple("M500", ".mp3", "QQ 标准"))
        }
        for ((prefix, ext, label) in tiers) {
            val filename = "$prefix$mid$mid$ext"
            val body = JSONObject()
                .put("comm", buildCommonParams(authenticated = true).put("ct", "19"))
                .put(
                    "music.vkey.GetVkey.UrlGetVkey",
                    JSONObject()
                        .put("module", "music.vkey.GetVkey")
                        .put("method", "UrlGetVkey")
                        .put(
                            "param",
                            JSONObject()
                                .put("filename", JSONArray().put(filename))
                                .put("guid", randomGuid())
                                .put("songmid", JSONArray().put(mid))
                                .put("songtype", JSONArray().put(0)),
                        ),
                )
            val resp = postMusicu(body, authenticated = true) ?: continue
            val data = resp.optJSONObject("music.vkey.GetVkey.UrlGetVkey")?.optJSONObject("data") ?: continue
            val sipArr = data.optJSONArray("sip")
            val sip = (0 until (sipArr?.length() ?: 0))
                .mapNotNull { sipArr?.optString(it)?.trim()?.takeIf { s -> s.startsWith("http") } }
                .firstOrNull() ?: "https://ws.stream.qqmusic.qq.com/"
            val purl = data.optJSONArray("midurlinfo")?.optJSONObject(0)?.optString("purl").orEmpty().trim()
            if (purl.isNotBlank()) {
                return@withContext ResolvedExternalAudio(
                    url = normalizeHttpsUrl(sip + purl),
                    qualityLabel = label,
                    isDolbyAtmos = false,
                    isLossless = ext == ".flac",
                )
            }
        }
        null
    }

    /**
     * Fetch QQ Music official lyrics (LRC + translation) via `music.musichallSong.PlayLyricInfo.GetPlayLyricInfo`.
     */
    suspend fun fetchLyrics(songMid: String): LyricsResult? = withContext(Dispatchers.IO) {
        if (songMid.isBlank()) return@withContext null
        val body = JSONObject().put(
            "music.musichallSong.PlayLyricInfo",
            JSONObject()
                .put("module", "music.musichallSong.PlayLyricInfo")
                .put("method", "GetPlayLyricInfo")
                .put("param", JSONObject().put("songMid", songMid)),
        )
        val resp = postMusicu(body, authenticated = isLoggedIn()) ?: return@withContext null
        val data = resp.optJSONObject("music.musichallSong.PlayLyricInfo")?.optJSONObject("data") ?: return@withContext null
        val lrcB64 = data.optString("lyric").trim()
        val transB64 = data.optString("trans").trim()
        val lrc = decodeBase64Utf8(lrcB64)
        if (lrc.isBlank()) return@withContext null
        val trans = decodeBase64Utf8(transB64)
        LyricsResult(
            text = lrc,
            synced = lrc.contains("["),
            translatedText = trans,
        )
    }

    // ==================== Internal Helpers ====================

    private fun fetchEncryptUin(): String {
        val url = "https://c6.y.qq.com/rsc/fcgi-bin/fcg_get_profile_homepage.fcg?ct=20&cv=4747474&cid=205360838&userid=${currentMusicId()}"
        val text = httpGetText(url, extraHeaders = buildCookieHeader()) ?: return ""
        return runCatching {
            JSONObject(text).optJSONObject("data")?.optJSONObject("creator")?.optString("encrypt_uin").orEmpty()
        }.getOrDefault("")
    }

    private fun parseQqSongArray(arr: JSONArray): List<PlatformTrack> {
        val out = mutableListOf<PlatformTrack>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val mid = item.optString("mid").trim().ifBlank { item.optString("songmid").trim() }
            val name = item.optString("name").trim()
                .ifBlank { item.optString("title").trim() }
                .ifBlank { item.optString("songname").trim() }
            if (mid.isBlank() || name.isBlank()) continue
            val singersArr = item.optJSONArray("singer")
            val artist = buildString {
                if (singersArr != null) {
                    for (j in 0 until singersArr.length()) {
                        val sn = singersArr.optJSONObject(j)?.optString("name").orEmpty().trim()
                        if (sn.isNotBlank()) {
                            if (isNotEmpty()) append(" / ")
                            append(sn)
                        }
                    }
                }
            }.ifBlank { "未知音乐人" }
            val albumObj = item.optJSONObject("album")
            val albumName = albumObj?.optString("name").orEmpty().trim()
                .ifBlank { item.optString("albumname").trim() }
            val albumMid = albumObj?.optString("mid").orEmpty().trim()
                .ifBlank { item.optString("albummid").trim() }
            val coverUrl = if (albumMid.isNotBlank()) {
                "https://y.gtimg.cn/music/photo_new/T002R800x800M000$albumMid.jpg"
            } else ""
            val numericId = item.optLong("id", item.optLong("songid", 0L))
            val intervalSec = item.optLong("interval", 0L)
            out += PlatformTrack(
                id = mid,
                platform = StreamingPlatform.QQ,
                title = name,
                artist = artist,
                album = albumName,
                coverUrl = coverUrl,
                durationMs = intervalSec * 1000L,
                songMid = mid,
                numericSongId = numericId,
            )
        }
        return out
    }

    private fun buildCommonParams(authenticated: Boolean): JSONObject {
        val obj = JSONObject()
            .put("ct", "11")
            .put("cv", "13020508")
            .put("format", "json")
            .put("inCharset", "utf-8")
            .put("outCharset", "utf-8")
            .put("uid", "0")
        if (authenticated && isLoggedIn()) {
            val mid = currentMusicId()
            val mkey = currentMusicKey()
            val loginType = if (mkey.startsWith("W_X")) "1" else "2"
            obj.put("uid", mid)
                .put("qq", mid)
                .put("authst", mkey)
                .put("tmeLoginType", loginType)
                .put("loginUin", mid)
                .put("tmeAppID", "qqmusic")
        }
        return obj
    }

    private fun buildCookieHeader(): Map<String, String> {
        if (!isLoggedIn()) return emptyMap()
        val mid = currentMusicId()
        val mkey = currentMusicKey()
        val loginType = if (mkey.startsWith("W_X")) "1" else "2"
        val sb = StringBuilder("uin=$mid; qqmusic_key=$mkey; qm_keyst=$mkey; tmeLoginType=$loginType;")
        if (loginType == "1") sb.append(" wxuin=$mid;")
        return mapOf("Cookie" to sb.toString())
    }

    private fun postMusicu(body: JSONObject, authenticated: Boolean): JSONObject? {
        if (!body.has("comm")) {
            body.put("comm", buildCommonParams(authenticated))
        }
        return runCatching {
            val conn = (URL(MUSICU_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", "https://y.qq.com/")
                setRequestProperty("Origin", "https://y.qq.com")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                if (authenticated) {
                    buildCookieHeader().forEach { (k, v) -> setRequestProperty(k, v) }
                }
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            conn.disconnect()
            text?.let { JSONObject(it) }
        }.getOrNull()
    }

    private fun httpGetText(urlStr: String, extraHeaders: Map<String, String> = emptyMap()): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", "https://y.qq.com/")
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            conn.disconnect()
            text
        }.getOrNull()
    }

    private fun httpGetBytes(urlStr: String, extraHeaders: Map<String, String> = emptyMap()): ByteArray? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", USER_AGENT)
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            conn.disconnect()
            bytes
        }.getOrNull()
    }

    private fun decodeBase64Utf8(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun randomGuid(): String = (1..10).map { Random.nextInt(0, 10) }.joinToString("")

    companion object {
        private const val PREFS_NAME = "qqmusic_direct_session"
        private const val KEY_MUSIC_ID = "music_id"
        private const val KEY_MUSIC_KEY = "music_key"
        private const val KEY_REFRESH_KEY = "refresh_key"
        private const val KEY_NICKNAME = "nickname"
        private const val KEY_AVATAR = "avatar"
        private const val KEY_VIP_LABEL = "vip_label"
        private const val KEY_IS_VIP = "is_vip"
        private const val KEY_LIKED_CACHE = "liked_mids_cache"
        private const val KEY_LIKE_OVERRIDES = "qq_like_overrides_json"
        private const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        internal fun hash33(value: String): Int {
            var result = 0
            for (ch in value) {
                result += (result shl 5) + ch.code
            }
            return result and 2147483647
        }
    }
}
