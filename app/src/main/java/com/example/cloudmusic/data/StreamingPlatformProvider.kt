package com.cloudwrist.music.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Unified multi-platform streaming abstraction for CloudWristMusic:
 * NetEase Cloud Music, Kugou Music (Concept Edition / Standard Edition), and QQ Music.
 */
enum class StreamingPlatform(
    val id: String,
    val label: String,
    val shortLabel: String,
) {
    NETEASE("netease", "网易云音乐", "网易云"),
    KUGOU_CONCEPT("kugou_concept", "酷狗概念版", "酷狗概念"),
    KUGOU_STANDARD("kugou_standard", "酷狗音乐", "酷狗音乐"),
    QQ("qq", "QQ 音乐", "QQ音乐");

    val isKugou: Boolean
        get() = this == KUGOU_CONCEPT || this == KUGOU_STANDARD

    fun kugouEditionOrNull(): KugouEdition? = when (this) {
        KUGOU_CONCEPT -> KugouEdition.CONCEPT
        KUGOU_STANDARD -> KugouEdition.STANDARD
        else -> null
    }

    companion object {
        fun fromId(raw: String?): StreamingPlatform {
            val normalized = raw?.trim().orEmpty()
            if (normalized.equals("kugou", ignoreCase = true)) return KUGOU_CONCEPT
            return entries.firstOrNull { it.id.equals(normalized, ignoreCase = true) } ?: NETEASE
        }
    }
}

/**
 * Kugou shares the same underlying protocol between Concept Edition (概念版 lite) and Standard Edition (正式版),
 * differing in appid, clientver, MD5 signing salts, and Concept VIP endpoints.
 */
enum class KugouEdition(
    val id: String,
    val label: String,
    val shortLabel: String,
    val appid: Int,
    val clientver: Int,
    val androidSalt: String,
    val signKeySalt: String,
    val pid: Int,
    val pageId: Int,
    val ppageId: String,
) {
    CONCEPT(
        id = "lite",
        label = "酷狗概念版",
        shortLabel = "概念版",
        appid = 3116,
        clientver = 11440,
        androidSalt = "LnT6xpN3khm36zse0QzvmgTZ3waWdRSA",
        signKeySalt = "185672dd44712f60bb1736df5a377e82",
        pid = 411,
        pageId = 967177915,
        ppageId = "356753938,823673182,967485191",
    ),
    STANDARD(
        id = "standard",
        label = "酷狗正式版",
        shortLabel = "正式版",
        appid = 1005,
        clientver = 20489,
        androidSalt = "OIlwieks28dk2k092lksi2UIkp",
        signKeySalt = "57ae12eb6890223e355ccfcb74edf70d",
        pid = 2,
        pageId = 151369488,
        ppageId = "463467626,350369493,788954147",
    );

    companion object {
        fun fromId(raw: String?): KugouEdition =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: CONCEPT
    }
}

@androidx.compose.runtime.Immutable
data class PlatformAccount(
    val platform: StreamingPlatform,
    val userId: String,
    val nickname: String,
    val avatarUrl: String = "",
    val vipLabel: String = "",
    val isVip: Boolean = false,
    val vipExpireText: String = "",
    val editionLabel: String = "",
)

@androidx.compose.runtime.Immutable
data class PlatformPlaylist(
    val id: String,
    val platform: StreamingPlatform,
    val name: String,
    val coverUrl: String = "",
    val trackCount: Int = 0,
    val isFavorite: Boolean = false,
    val globalCollectionId: String = id,
    val listId: Int = 0,
)

@androidx.compose.runtime.Immutable
data class PlatformTrack(
    val id: String,
    val platform: StreamingPlatform,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val hash: String = "",
    val albumId: Long = 0L,
    val albumAudioId: Long = 0L,
    val mixSongId: Long = 0L,
    val fileId: Long = 0L,
    val songMid: String = "",
    val numericSongId: Long = 0L,
) {
    fun toExternalTrack(): ExternalTrack = when (platform) {
        StreamingPlatform.KUGOU_CONCEPT, StreamingPlatform.KUGOU_STANDARD -> ExternalTrack(
            id = hash.ifBlank { id },
            source = ExternalMusicSource.KUGOU,
            title = title,
            artist = artist.ifBlank { "未知音乐人" },
            album = album,
            picId = albumId.takeIf { it > 0L }?.toString().orEmpty(),
            urlId = hash.ifBlank { id },
            coverUrl = normalizeHttpsUrl(coverUrl),
            durationMs = durationMs,
            copyrightId = albumAudioId.takeIf { it > 0L }?.toString().orEmpty(),
        )
        StreamingPlatform.QQ -> ExternalTrack(
            id = songMid.ifBlank { id },
            source = ExternalMusicSource.QQ,
            title = title,
            artist = artist.ifBlank { "未知音乐人" },
            album = album,
            picId = songMid.ifBlank { id },
            urlId = songMid.ifBlank { id },
            coverUrl = normalizeHttpsUrl(coverUrl),
            durationMs = durationMs,
            copyrightId = numericSongId.takeIf { it > 0L }?.toString().orEmpty(),
        )
        StreamingPlatform.NETEASE -> ExternalTrack(
            id = id,
            source = ExternalMusicSource.NETEASE,
            title = title,
            artist = artist.ifBlank { "未知音乐人" },
            album = album,
            coverUrl = normalizeHttpsUrl(coverUrl),
            durationMs = durationMs,
        )
    }
}

/**
 * Reusable 24-hour persisted like-override store (same anti-loss architecture proven in beta8 NetEase fix).
 * Prevents CDN-cached server lists or Wear OS background kills from reverting recent user likes/unlikes.
 */
class PersistentLikeOverrideStore(
    private val prefs: SharedPreferences,
    private val prefKey: String,
) {
    private val overrides = ConcurrentHashMap<String, Pair<Boolean, Long>>()

    init {
        loadFromPrefs()
    }

    fun record(trackKey: String, liked: Boolean, nowMs: Long = System.currentTimeMillis()) {
        if (trackKey.isBlank()) return
        overrides[trackKey] = liked to (nowMs + LIKE_OVERRIDE_GRACE_MS)
        saveToPrefs(nowMs)
    }

    fun clearAll() {
        overrides.clear()
        prefs.edit().remove(prefKey).apply()
    }

    fun mergeWithServer(serverIds: Set<String>, nowMs: Long = System.currentTimeMillis()): Set<String> {
        val merged = mergeIds(serverIds, overrides.toMap(), nowMs)
        var changed = false
        for ((k, entry) in overrides.entries.toList()) {
            val (liked, expiresAt) = entry
            val confirmed = (liked && k in serverIds) || (!liked && k !in serverIds)
            if (expiresAt < nowMs || confirmed) {
                overrides.remove(k)
                changed = true
            }
        }
        if (changed) saveToPrefs(nowMs)
        return merged
    }

    private fun loadFromPrefs() {
        val raw = prefs.getString(prefKey, null).orEmpty()
        if (raw.isBlank()) return
        val now = System.currentTimeMillis()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val item = obj.optJSONObject(k) ?: continue
                val exp = item.optLong("exp", 0L)
                if (exp > now) {
                    overrides[k] = item.optBoolean("like", true) to exp
                }
            }
        }
    }

    private fun saveToPrefs(nowMs: Long = System.currentTimeMillis()) {
        runCatching {
            val obj = JSONObject()
            for ((k, entry) in overrides) {
                if (entry.second > nowMs) {
                    obj.put(k, JSONObject().put("like", entry.first).put("exp", entry.second))
                }
            }
            prefs.edit().putString(prefKey, obj.toString()).apply()
        }
    }

    companion object {
        const val LIKE_OVERRIDE_GRACE_MS: Long = 24L * 60L * 60_000L

        internal fun mergeIds(
            serverIds: Set<String>,
            overrides: Map<String, Pair<Boolean, Long>>,
            nowMs: Long,
        ): Set<String> {
            val result = serverIds.toMutableSet()
            for ((id, entry) in overrides) {
                val (liked, expiresAt) = entry
                if (expiresAt >= nowMs) {
                    if (liked) result.add(id) else result.remove(id)
                }
            }
            return result
        }
    }
}

internal fun md5Hex(input: String): String {
    val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

internal fun normalizeHttpsUrl(raw: String?): String {
    val t = raw?.trim().orEmpty()
    return when {
        t.startsWith("https://") -> t
        t.startsWith("http://") -> "https://" + t.removePrefix("http://")
        t.startsWith("//") -> "https:$t"
        else -> t
    }
}

/**
 * Shared preference helper for remembering which online streaming platform the user last selected
 * in the Online Music Hub (NetEase / Kugou·Concept / QQ Music).
 */
object StreamingPlatformPrefs {
    private const val PREF_NAME = "streaming_platform_prefs"
    private const val KEY_ACTIVE_PLATFORM = "active_platform"

    fun getActivePlatform(context: Context): StreamingPlatform {
        val raw = context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_PLATFORM, StreamingPlatform.NETEASE.id)
        return StreamingPlatform.fromId(raw)
    }

    fun setActivePlatform(context: Context, platform: StreamingPlatform) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_PLATFORM, platform.id)
            .apply()
    }
}
