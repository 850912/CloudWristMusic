package com.cloudwrist.music.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.coroutineContext

internal data class SongInfoCatalog(
    val entries: Map<String, SongInfo> = emptyMap(),
    val excluded: Set<String> = emptySet(),
    val ready: Boolean = false,
)

internal enum class InfoFetchResult { SAVED, SKIPPED, NO_MATCH, FAILED }

internal class SongInfoRepository(context: Context) {
    private val directory = File(context.applicationContext.filesDir, "song_info")
    private val catalogFile = AtomicFile(File(directory, "catalog.json"))
    private val lock = Mutex()
    private val mutableCatalog = MutableStateFlow(SongInfoCatalog())
    val catalog = mutableCatalog.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (mutableCatalog.value.ready) return@withLock
            val saved = runCatching { JSONObject(String(catalogFile.readFully(), Charsets.UTF_8)) }.getOrNull()
            val records = saved?.optJSONArray("entries") ?: JSONArray()
            val entries = (0 until records.length()).mapNotNull { index ->
                runCatching {
                    val record = records.getJSONObject(index)
                    val key = record.getString("key")
                    require(key.matches(Regex("[a-f0-9]{64}")))
                    val cover = record.optString("cover").takeIf { it.matches(Regex("$key(?:-[0-9]+)?\\.jpg")) && File(directory, it).isFile }.orEmpty()
                    key to SongInfo(key, record.getString("trackUri"), record.getString("title"), record.getString("artist"),
                        record.optString("album"), record.getLong("cloudId"), cover, record.optLong("savedAt"), record.optString("source", "网易云音乐"))
                }.getOrNull()
            }.toMap()
            val exclusions = saved?.optJSONArray("excluded") ?: JSONArray()
            mutableCatalog.value = SongInfoCatalog(entries,
                (0 until exclusions.length()).map { exclusions.optString(it) }.toSet(), true)
        }
    }

    fun decorate(song: Song, info: SongInfo? = mutableCatalog.value.entries[SongInfoMatch.key(song)]): Song =
        if (info == null && song.cloudId == null && song.title == song.sourceTitle && song.artist == song.sourceArtist && song.album == song.sourceAlbum) song
        else if (info == null) song.copy(title = song.sourceTitle, artist = song.sourceArtist, album = song.sourceAlbum, cloudId = null)
        else song.copy(title = info.title, artist = info.artist, album = info.album, cloudId = info.cloudId.takeIf { it > 0 })

    fun coverUri(info: SongInfo?): String? = info?.coverFile?.takeIf { it.isNotEmpty() }
        ?.let { android.net.Uri.fromFile(File(directory, it)).toString() }

    suspend fun fetch(song: Song, skipExisting: Boolean, automatic: Boolean = false): InfoFetchResult = withContext(Dispatchers.IO) {
        load()
        // Serialize scan/automatic requests and deletes so a deleted record cannot
        // be restored by an older in-flight request after the user removes it.
        lock.withLock {
            val key = SongInfoMatch.key(song)
            val current = mutableCatalog.value
            if ((skipExisting && current.entries.containsKey(key)) || (automatic && key in current.excluded)) return@withLock InfoFetchResult.SKIPPED
            try {
                val candidate = find(song) ?: return@withLock InfoFetchResult.NO_MATCH
                coroutineContext.ensureActive()
                val coverName = if (candidate.coverUrl.isNotBlank() && saveCover(key, candidate.id, candidate.coverUrl)) "$key-${candidate.id}.jpg"
                    else current.entries[key]?.takeIf { it.source == candidate.source &&
                        (it.cloudId == candidate.id || candidate.source == "Apple Music") }?.coverFile.orEmpty()
                val info = SongInfo(key, song.contentUri, SongInfoMatch.simplify(candidate.title),
                    SongInfoMatch.simplify(candidate.artists.joinToString(" / ")), SongInfoMatch.simplify(candidate.album),
                    if (candidate.source == "网易云音乐") candidate.id else 0, coverName, System.currentTimeMillis(), candidate.source)
                coroutineContext.ensureActive()
                val next = current.copy(entries = current.entries + (key to info), excluded = current.excluded - key)
                persist(next)
                ArtworkRepository.invalidate(song.contentUri, song.artworkUri)
                mutableCatalog.value = next
                current.entries[key]?.coverFile?.takeIf { it.isNotEmpty() && it != coverName }?.let { AtomicFile(File(directory, it)).delete() }
                InfoFetchResult.SAVED
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: IOException) { InfoFetchResult.FAILED }
            catch (_: org.json.JSONException) { InfoFetchResult.FAILED }
        }
    }

    suspend fun delete(song: Song) = withContext(Dispatchers.IO) {
        load()
        lock.withLock {
            val key = SongInfoMatch.key(song)
            val current = mutableCatalog.value
            val next = current.copy(entries = current.entries - key, excluded = current.excluded + key)
            persist(next)
            current.entries[key]?.coverFile?.takeIf { it.isNotEmpty() }?.let { AtomicFile(File(directory, it)).delete() }
            ArtworkRepository.invalidate(song.contentUri, song.artworkUri)
            mutableCatalog.value = next
        }
    }


    suspend fun forceRefreshAllCovers(
        localSongs: List<Song> = emptyList(),
        priorityTrackUri: String? = null,
    ): Int = withContext(Dispatchers.IO) {
        load()
        val seenKeys = HashSet<String>()
        val queue = ArrayList<Song>()

        // 1. Prioritize currently playing song first so user sees 1024px HD cover immediately
        if (!priorityTrackUri.isNullOrBlank()) {
            localSongs.firstOrNull { it.contentUri == priorityTrackUri }?.let { current ->
                if (seenKeys.add(SongInfoMatch.key(current))) queue.add(current)
            }
        }
        // 2. All local library songs (even ones never scanned into catalog yet!)
        for (song in localSongs) {
            if (seenKeys.add(SongInfoMatch.key(song))) queue.add(song)
        }
        // 3. Any remaining catalog entries
        val snapshot = lock.withLock { mutableCatalog.value.entries.values.toList() }
        for (info in snapshot) {
            val pseudoSong = Song(
                id = 0L,
                title = info.title,
                artist = info.artist,
                album = info.album,
                durationMs = 0L,
                contentUri = info.trackUri,
                artworkUri = null,
                sourceTitle = info.title,
                sourceArtist = info.artist,
                sourceAlbum = info.album,
                cloudId = info.cloudId.takeIf { it > 0L },
            )
            if (seenKeys.add(SongInfoMatch.key(pseudoSong))) queue.add(pseudoSong)
        }

        var upgraded = 0
        for (song in queue) {
            coroutineContext.ensureActive()
            val res = fetch(song, skipExisting = false, automatic = false)
            if (res == InfoFetchResult.SAVED) upgraded++
        }
        upgraded
    }

    private fun persist(value: SongInfoCatalog) {
        directory.mkdirs()
        val entries = JSONArray()
        value.entries.values.forEach { info -> entries.put(JSONObject()
            .put("key", info.key).put("trackUri", info.trackUri).put("title", info.title).put("artist", info.artist)
            .put("album", info.album).put("cloudId", info.cloudId).put("cover", info.coverFile).put("savedAt", info.savedAt).put("source", info.source)) }
        val data = JSONObject().put("entries", entries).put("excluded", JSONArray(value.excluded.toList())).toString()
        val output = catalogFile.startWrite()
        try { output.write(data.toByteArray(Charsets.UTF_8)); catalogFile.finishWrite(output) }
        catch (error: Exception) { catalogFile.failWrite(output); throw error }
    }

    private suspend fun find(song: Song): SongCandidate? {
        if (song.sourceArtist.isBlank() || song.sourceArtist == "未知音乐人") return null
        val query = URLEncoder.encode("${song.sourceTitle} ${song.sourceArtist}", "UTF-8")
        val cloud = try { findCloud(song, query) } catch (_: IOException) { null }
        return cloud ?: findAppleMusic(song, query)
    }

    private suspend fun findAppleMusic(song: Song, query: String): SongCandidate? {
        for (country in listOf("cn", "hk", "us")) {
            val json = try {
                requestJson("https://itunes.apple.com/search?term=$query&entity=song&country=$country&limit=25")
            } catch (_: IOException) { continue }
            val results = json.optJSONArray("results") ?: continue
            val candidates = (0 until results.length()).mapNotNull { index -> results.optJSONObject(index)?.let { item ->
                SongCandidate(item.optLong("trackId"), item.optString("trackName"), listOf(item.optString("artistName")),
                    item.optString("collectionName"), item.optLong("trackTimeMillis"),
                    item.optString("artworkUrl100").replace("100x100bb", "1000x1000bb"), "Apple Music")
            } }
            SongInfoMatch.choose(song, candidates)?.let { return it }
        }
        return null
    }

    private suspend fun findCloud(song: Song, query: String): SongCandidate? {
        val json = requestJson("https://music.163.com/api/search/get?s=$query&type=1&limit=15")
        val songs = json.optJSONObject("result")?.optJSONArray("songs") ?: return null
        val candidates = (0 until songs.length()).mapNotNull { index -> songs.optJSONObject(index)?.let(::readCandidate) }
        val match = SongInfoMatch.choose(song, candidates) ?: return null
        val detail = try { requestJson("https://music.163.com/api/song/detail/?id=${match.id}&ids=%5B${match.id}%5D")
            .optJSONArray("songs")?.optJSONObject(0)?.let(::readCandidate) } catch (_: IOException) { null }
        return detail?.takeIf { it.id == match.id && SongInfoMatch.choose(song, listOf(it)) != null } ?: match
    }

    private fun readCandidate(json: JSONObject): SongCandidate {
        val artists = json.optJSONArray("artists") ?: json.optJSONArray("ar") ?: JSONArray()
        val album = json.optJSONObject("album") ?: json.optJSONObject("al") ?: JSONObject()
        return SongCandidate(json.optLong("id"), json.optString("name"),
            (0 until artists.length()).mapNotNull { artists.optJSONObject(it)?.optString("name") },
            album.optString("name"), json.optLong("duration", json.optLong("dt")), album.optString("picUrl"))
    }

    private suspend fun requestJson(address: String): JSONObject = JSONObject(String(request(address, 1_048_576), Charsets.UTF_8))

    private suspend fun request(address: String, limit: Int): ByteArray {
        coroutineContext.ensureActive()
        val connection = URL(address).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 3_500; connection.readTimeout = 4_000
            connection.setRequestProperty("User-Agent", "CloudWristMusic/0.4")
            connection.setRequestProperty("Referer", "https://music.163.com/")
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    coroutineContext.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > limit) throw IOException("Response too large")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally { connection.disconnect() }
    }

    private suspend fun saveCover(key: String, id: Long, address: String): Boolean {
        val secure = if (address.startsWith("http://")) "https://${address.removePrefix("http://")}" else address
        val url = runCatching { URL(secure) }.getOrNull() ?: return false
        if (url.protocol != "https" || !(url.host.endsWith(".music.126.net") || url.host.endsWith(".mzstatic.com") || url.host == "music.163.com")) return false
        val cleanSecure = secure.substringBefore("?param=").substringBefore("&param=")
        val imageUrl = if (url.host.endsWith(".music.126.net")) "$cleanSecure${if ('?' in cleanSecure) '&' else '?'}param=1000y1000" else secure
        val bytes = try { request(imageUrl, 4_194_304) }
            catch (_: IOException) { return false }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || maxOf(bounds.outWidth, bounds.outHeight) > 8192) return false
        val options = BitmapFactory.Options().apply {
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize.coerceAtLeast(1) > 2048) inSampleSize = inSampleSize.coerceAtLeast(1) * 2
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
        val scale = 1024f / maxOf(decoded.width, decoded.height).coerceAtLeast(1024)
        val bitmap = Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1), true)
        directory.mkdirs()
        val file = AtomicFile(File(directory, "$key-$id.jpg"))
        val output = file.startWrite()
        try {
            coroutineContext.ensureActive()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, output)) throw IOException("Image encoding failed")
            file.finishWrite(output)
        } catch (error: Exception) { file.failWrite(output); throw error }
        finally { if (bitmap !== decoded) bitmap.recycle(); decoded.recycle() }
        return true
    }
}
