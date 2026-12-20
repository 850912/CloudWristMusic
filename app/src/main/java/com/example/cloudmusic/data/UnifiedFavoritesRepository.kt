package com.cloudwrist.music.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class FavoritePlatform(val id: String, val label: String) {
    LOCAL("local", "本地"),
    NETEASE("netease", "网易云"),
    QQ("qq", "QQ音乐"),
    KUGOU("kugou", "酷狗"),
    KUWO("kuwo", "酷我"),
    MIGU("migu", "咪咕");

    companion object {
        fun fromId(id: String): FavoritePlatform =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: LOCAL

        fun fromExternalSource(source: ExternalMusicSource): FavoritePlatform = when (source) {
            ExternalMusicSource.QQ -> QQ
            ExternalMusicSource.NETEASE -> NETEASE
            ExternalMusicSource.KUGOU -> KUGOU
            ExternalMusicSource.KUWO -> KUWO
            ExternalMusicSource.MIGU -> MIGU
            ExternalMusicSource.AUTO -> QQ
        }
    }
}

data class UnifiedFavoriteTrack(
    val key: String,
    val platform: FavoritePlatform,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String = "",
    val localMediaId: String = "",
    val localContentUri: String = "",
    val netEaseId: Long = 0L,
    val externalId: String = "",
    val externalSourceId: String = "",
    val externalPicId: String = "",
    val externalUrlId: String = "",
    val externalCopyrightId: String = "",
    val externalDirectStreamUrl: String = "",
    val addedAtMs: Long = System.currentTimeMillis(),
) {
    fun toNetEaseTrack(): NetEaseTrack? {
        if (netEaseId <= 0L) return null
        return NetEaseTrack(
            id = netEaseId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            coverUrl = coverUrl,
        )
    }

    fun toExternalTrack(): ExternalTrack? {
        if (externalId.isBlank()) return null
        val src = ExternalMusicSource.entries.firstOrNull {
            it.id.equals(externalSourceId, ignoreCase = true)
        } ?: when (platform) {
            FavoritePlatform.QQ -> ExternalMusicSource.QQ
            FavoritePlatform.NETEASE -> ExternalMusicSource.NETEASE
            FavoritePlatform.KUGOU -> ExternalMusicSource.KUGOU
            FavoritePlatform.KUWO -> ExternalMusicSource.KUWO
            FavoritePlatform.MIGU -> ExternalMusicSource.MIGU
            FavoritePlatform.LOCAL -> return null
        }
        return ExternalTrack(
            id = externalId,
            source = src,
            title = title,
            artist = artist,
            album = album,
            picId = externalPicId,
            urlId = externalUrlId.ifBlank { externalId },
            coverUrl = coverUrl,
            durationMs = durationMs,
            copyrightId = externalCopyrightId,
            directStreamUrl = externalDirectStreamUrl,
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key)
        put("platform", platform.id)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("durationMs", durationMs)
        put("coverUrl", coverUrl)
        put("localMediaId", localMediaId)
        put("localContentUri", localContentUri)
        put("netEaseId", netEaseId)
        put("externalId", externalId)
        put("externalSourceId", externalSourceId)
        put("externalPicId", externalPicId)
        put("externalUrlId", externalUrlId)
        put("externalCopyrightId", externalCopyrightId)
        put("externalDirectStreamUrl", externalDirectStreamUrl)
        put("addedAtMs", addedAtMs)
    }

    companion object {
        fun keyForLocal(contentUri: String): String = "local:$contentUri"
        fun keyForNetEase(id: Long): String = "netease:$id"
        fun keyForExternal(source: ExternalMusicSource, id: String): String = "ext:${source.id}:$id"

        fun fromLocal(song: Song): UnifiedFavoriteTrack = UnifiedFavoriteTrack(
            key = keyForLocal(song.contentUri),
            platform = FavoritePlatform.LOCAL,
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs,
            coverUrl = song.artworkUri.orEmpty(),
            localMediaId = song.id.toString(),
            localContentUri = song.contentUri,
        )

        fun fromNetEase(track: NetEaseTrack): UnifiedFavoriteTrack = UnifiedFavoriteTrack(
            key = keyForNetEase(track.id),
            platform = FavoritePlatform.NETEASE,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            coverUrl = track.coverUrl,
            netEaseId = track.id,
        )

        fun fromExternal(track: ExternalTrack): UnifiedFavoriteTrack = UnifiedFavoriteTrack(
            key = keyForExternal(track.source, track.id),
            platform = FavoritePlatform.fromExternalSource(track.source),
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            coverUrl = track.coverUrl,
            externalId = track.id,
            externalSourceId = track.source.id,
            externalPicId = track.picId,
            externalUrlId = track.urlId,
            externalCopyrightId = track.copyrightId,
            externalDirectStreamUrl = track.directStreamUrl,
        )

        fun fromJson(obj: JSONObject): UnifiedFavoriteTrack? {
            val key = obj.optString("key").trim()
            val title = obj.optString("title").trim()
            if (key.isEmpty() || title.isEmpty()) return null
            return UnifiedFavoriteTrack(
                key = key,
                platform = FavoritePlatform.fromId(obj.optString("platform")),
                title = title,
                artist = obj.optString("artist"),
                album = obj.optString("album"),
                durationMs = obj.optLong("durationMs", 0L),
                coverUrl = obj.optString("coverUrl"),
                localMediaId = obj.optString("localMediaId"),
                localContentUri = obj.optString("localContentUri"),
                netEaseId = obj.optLong("netEaseId", 0L),
                externalId = obj.optString("externalId"),
                externalSourceId = obj.optString("externalSourceId"),
                externalPicId = obj.optString("externalPicId"),
                externalUrlId = obj.optString("externalUrlId"),
                externalCopyrightId = obj.optString("externalCopyrightId"),
                externalDirectStreamUrl = obj.optString("externalDirectStreamUrl"),
                addedAtMs = obj.optLong("addedAtMs", 0L),
            )
        }
    }
}

internal class UnifiedFavoritesRepository(private val file: File) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "unified_favorites_v1.json"))

    companion object {
        @Volatile
        private var sharedInstance: UnifiedFavoritesRepository? = null

        fun getInstance(context: Context): UnifiedFavoritesRepository {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: UnifiedFavoritesRepository(context.applicationContext).also {
                    sharedInstance = it
                }
            }
        }
    }

    private val lock = Any()
    private val _items = MutableStateFlow(loadFromDisk())
    val items: StateFlow<List<UnifiedFavoriteTrack>> = _items.asStateFlow()

    fun isFavorite(key: String): Boolean = _items.value.any { it.key == key }

    /**
     * Toggles [track] in the unified cross-platform favorites list.
     * @return true if added, false if removed.
     */
    fun toggle(track: UnifiedFavoriteTrack): Boolean {
        synchronized(lock) {
            val current = _items.value
            val exists = current.any { it.key == track.key }
            val next = if (exists) {
                current.filterNot { it.key == track.key }
            } else {
                listOf(track.copy(addedAtMs = System.currentTimeMillis())) + current
            }
            _items.value = next
            saveToDisk(next)
            return !exists
        }
    }

    fun remove(key: String) {
        synchronized(lock) {
            val next = _items.value.filterNot { it.key == key }
            if (next.size != _items.value.size) {
                _items.value = next
                saveToDisk(next)
            }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            if (_items.value.isNotEmpty()) {
                _items.value = emptyList()
                saveToDisk(emptyList())
            }
        }
    }

    fun exportJson(): String = synchronized(lock) {
        val arr = JSONArray()
        for (item in _items.value) arr.put(item.toJson())
        arr.toString(2)
    }

    fun exportM3u(): String = synchronized(lock) {
        buildString {
            appendLine("#EXTM3U")
            for (item in _items.value) {
                val sec = (item.durationMs / 1000L).coerceAtLeast(0L)
                val artistPart = item.artist.ifBlank { "未知音乐人" }
                appendLine("#EXTINF:$sec,$artistPart - ${item.title}")
                val uri = when {
                    item.netEaseId > 0L -> "cloudwrist://netease/${item.netEaseId}"
                    item.localContentUri.isNotBlank() -> item.localContentUri
                    item.externalId.isNotBlank() -> "cloudwrist://ext/${item.externalSourceId}/${item.externalId}"
                    else -> item.key
                }
                appendLine(uri)
            }
        }
    }

    fun importFromText(raw: String): Int {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0
        val parsed = mutableListOf<UnifiedFavoriteTrack>()
        if (trimmed.startsWith("[")) {
            runCatching {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let(UnifiedFavoriteTrack::fromJson)?.let(parsed::add)
                }
            }
        } else {
            val lines = trimmed.lines()
            var pendingDurationMs = 0L
            var pendingTitle = ""
            var pendingArtist = ""
            for (line in lines) {
                val s = line.trim()
                if (s.isEmpty() || s == "#EXTM3U") continue
                if (s.startsWith("#EXTINF:")) {
                    val info = s.removePrefix("#EXTINF:")
                    val sec = info.substringBefore(',').toLongOrNull() ?: 0L
                    pendingDurationMs = (sec * 1000L).coerceAtLeast(0L)
                    val display = info.substringAfter(',', "").trim()
                    if (" - " in display) {
                        pendingArtist = display.substringBefore(" - ").trim()
                        pendingTitle = display.substringAfter(" - ").trim()
                    } else {
                        pendingTitle = display
                        pendingArtist = "未知音乐人"
                    }
                } else if (!s.startsWith("#")) {
                    val track = when {
                        s.startsWith("cloudwrist://netease/") -> {
                            val nid = s.removePrefix("cloudwrist://netease/").toLongOrNull() ?: 0L
                            if (nid > 0L) {
                                UnifiedFavoriteTrack(
                                    key = UnifiedFavoriteTrack.keyForNetEase(nid),
                                    platform = FavoritePlatform.NETEASE,
                                    title = pendingTitle.ifBlank { "曲目 $nid" },
                                    artist = pendingArtist.ifBlank { "未知音乐人" },
                                    durationMs = pendingDurationMs,
                                    netEaseId = nid,
                                )
                            } else null
                        }
                        s.startsWith("cloudwrist://ext/") -> {
                            val parts = s.removePrefix("cloudwrist://ext/").split("/", limit = 2)
                            if (parts.size == 2 && parts[1].isNotBlank()) {
                                val src = ExternalMusicSource.entries.firstOrNull { it.id.equals(parts[0], true) } ?: ExternalMusicSource.QQ
                                UnifiedFavoriteTrack(
                                    key = UnifiedFavoriteTrack.keyForExternal(src, parts[1]),
                                    platform = FavoritePlatform.fromExternalSource(src),
                                    title = pendingTitle.ifBlank { parts[1] },
                                    artist = pendingArtist.ifBlank { "未知音乐人" },
                                    durationMs = pendingDurationMs,
                                    externalId = parts[1],
                                    externalSourceId = src.id,
                                    externalUrlId = parts[1],
                                )
                            } else null
                        }
                        else -> {
                            UnifiedFavoriteTrack(
                                key = UnifiedFavoriteTrack.keyForLocal(s),
                                platform = FavoritePlatform.LOCAL,
                                title = pendingTitle.ifBlank { s.substringAfterLast('/') },
                                artist = pendingArtist.ifBlank { "本地音乐" },
                                durationMs = pendingDurationMs,
                                localContentUri = s,
                            )
                        }
                    }
                    if (track != null) parsed.add(track)
                    pendingDurationMs = 0L
                    pendingTitle = ""
                    pendingArtist = ""
                }
            }
        }
        if (parsed.isEmpty()) return 0
        synchronized(lock) {
            val existingKeys = _items.value.mapTo(HashSet()) { it.key }
            val newlyAdded = parsed.filter { existingKeys.add(it.key) }
            if (newlyAdded.isEmpty()) return 0
            val merged = (newlyAdded + _items.value).sortedByDescending { it.addedAtMs }
            _items.value = merged
            saveToDisk(merged)
            return newlyAdded.size
        }
    }

    private fun loadFromDisk(): List<UnifiedFavoriteTrack> = runCatching {
        if (!file.isFile) return emptyList()
        val raw = AtomicFile(file).readFully().toString(Charsets.UTF_8)
        val arr = JSONArray(raw)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let(UnifiedFavoriteTrack::fromJson)?.let(::add)
            }
        }.sortedByDescending { it.addedAtMs }
    }.getOrDefault(emptyList())

    private fun saveToDisk(list: List<UnifiedFavoriteTrack>) {
        runCatching {
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            for (item in list) arr.put(item.toJson())
            val atomic = AtomicFile(file)
            val out = atomic.startWrite()
            try {
                out.write(arr.toString().toByteArray(Charsets.UTF_8))
                atomic.finishWrite(out)
            } catch (e: Exception) {
                atomic.failWrite(out)
                throw e
            }
        }
    }
}
