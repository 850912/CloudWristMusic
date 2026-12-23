package com.cloudwrist.music.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class LocalCustomPlaylist(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val songUris: List<String> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Persistent local custom playlists repository (supports create, rename, delete, add/remove/reorder songs,
 * and importing/exporting standard .m3u8 playlists).
 */
class LocalPlaylistRepository(context: Context) {
    private val appContext = context.applicationContext
    private val storeFile = File(appContext.filesDir, "local_custom_playlists.json")
    private val lock = Any()

    private val _playlists = MutableStateFlow<List<LocalCustomPlaylist>>(loadSync())
    val playlists: StateFlow<List<LocalCustomPlaylist>> = _playlists.asStateFlow()

    fun createPlaylist(name: String, initialSongUris: List<String> = emptyList()): LocalCustomPlaylist {
        val clean = name.trim().ifBlank { "我的歌单 ${_playlists.value.size + 1}" }
        val pl = LocalCustomPlaylist(name = clean, songUris = initialSongUris.distinct())
        synchronized(lock) {
            val next = listOf(pl) + _playlists.value
            _playlists.value = next
            saveSync(next)
        }
        return pl
    }

    fun renamePlaylist(id: String, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        synchronized(lock) {
            val next = _playlists.value.map {
                if (it.id == id) it.copy(name = clean, updatedAt = System.currentTimeMillis()) else it
            }
            _playlists.value = next
            saveSync(next)
        }
    }

    fun deletePlaylist(id: String) {
        synchronized(lock) {
            val next = _playlists.value.filterNot { it.id == id }
            _playlists.value = next
            saveSync(next)
        }
    }

    fun addSong(playlistId: String, songUri: String) {
        if (songUri.isBlank()) return
        synchronized(lock) {
            val next = _playlists.value.map { pl ->
                if (pl.id == playlistId && songUri !in pl.songUris) {
                    pl.copy(songUris = pl.songUris + songUri, updatedAt = System.currentTimeMillis())
                } else pl
            }
            _playlists.value = next
            saveSync(next)
        }
    }

    fun removeSong(playlistId: String, songUri: String) {
        synchronized(lock) {
            val next = _playlists.value.map { pl ->
                if (pl.id == playlistId) {
                    pl.copy(songUris = pl.songUris.filterNot { it == songUri }, updatedAt = System.currentTimeMillis())
                } else pl
            }
            _playlists.value = next
            saveSync(next)
        }
    }

    fun moveSong(playlistId: String, fromIndex: Int, toIndex: Int) {
        synchronized(lock) {
            val next = _playlists.value.map { pl ->
                if (pl.id == playlistId && fromIndex in pl.songUris.indices && toIndex in pl.songUris.indices && fromIndex != toIndex) {
                    val list = pl.songUris.toMutableList()
                    val moved = list.removeAt(fromIndex)
                    list.add(toIndex, moved)
                    pl.copy(songUris = list, updatedAt = System.currentTimeMillis())
                } else pl
            }
            _playlists.value = next
            saveSync(next)
        }
    }

    fun resolveSongs(playlist: LocalCustomPlaylist, librarySongs: List<Song>): List<Song> {
        val byUri = librarySongs.associateBy { it.contentUri }
        val byPath = librarySongs.mapNotNull { s -> s.filePath?.let { it to s } }.toMap()
        return playlist.songUris.mapNotNull { key -> byUri[key] ?: byPath[key] }
    }

    private fun loadSync(): List<LocalCustomPlaylist> = runCatching {
        if (!storeFile.isFile) return@runCatching emptyList()
        val text = String(AtomicFile(storeFile).readFully(), Charsets.UTF_8)
        val arr = JSONArray(text)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                val name = o.optString("name").ifBlank { continue }
                val urisArr = o.optJSONArray("songUris")
                val uris = buildList {
                    if (urisArr != null) {
                        for (j in 0 until urisArr.length()) {
                            val u = urisArr.optString(j)
                            if (u.isNotBlank()) add(u)
                        }
                    }
                }
                add(LocalCustomPlaylist(id, name, uris, o.optLong("updatedAt")))
            }
        }
    }.getOrDefault(emptyList())

    private fun saveSync(list: List<LocalCustomPlaylist>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { pl ->
                val uris = JSONArray()
                pl.songUris.forEach { uris.put(it) }
                arr.put(
                    JSONObject()
                        .put("id", pl.id)
                        .put("name", pl.name)
                        .put("songUris", uris)
                        .put("updatedAt", pl.updatedAt),
                )
            }
            val af = AtomicFile(storeFile)
            val out = af.startWrite()
            try {
                out.write(arr.toString().toByteArray(Charsets.UTF_8))
                af.finishWrite(out)
            } catch (t: Throwable) {
                af.failWrite(out)
                throw t
            }
        }
    }

    companion object {
        @Volatile private var instance: LocalPlaylistRepository? = null
        fun getInstance(context: Context): LocalPlaylistRepository =
            instance ?: synchronized(this) {
                instance ?: LocalPlaylistRepository(context.applicationContext).also { instance = it }
            }
    }
}
