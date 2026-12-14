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
