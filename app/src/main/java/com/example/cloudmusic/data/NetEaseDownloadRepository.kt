package com.cloudwrist.music.data

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class DownloadedNetEaseTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverUrl: String,
    val filePath: String,
    val coverPath: String = "",
    val quality: String = NetEaseQuality.EXHIGH.level,
    val fileSizeBytes: Long = 0L,
    val downloadedAt: Long = System.currentTimeMillis(),
) {
    fun toNetEaseTrack(): NetEaseTrack = NetEaseTrack(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        coverUrl = coverPath.takeIf { it.isNotBlank() && File(it).isFile }
            ?.let { Uri.fromFile(File(it)).toString() }
            ?: coverUrl,
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("durationMs", durationMs)
        .put("coverUrl", coverUrl)
        .put("filePath", filePath)
        .put("coverPath", coverPath)
        .put("quality", quality)
        .put("fileSizeBytes", fileSizeBytes)
        .put("downloadedAt", downloadedAt)

    companion object {
        fun fromJson(obj: JSONObject): DownloadedNetEaseTrack? {
            val id = obj.optLong("id")
            val filePath = obj.optString("filePath")
            if (id == 0L || filePath.isBlank()) return null
            return DownloadedNetEaseTrack(
                id = id,
                title = obj.optString("title").ifBlank { "未知曲目" },
                artist = obj.optString("artist").ifBlank { "未知音乐人" },
                album = obj.optString("album"),
                durationMs = obj.optLong("durationMs").coerceAtLeast(0L),
                coverUrl = obj.optString("coverUrl"),
                filePath = filePath,
                coverPath = obj.optString("coverPath"),
                quality = obj.optString("quality").ifBlank { NetEaseQuality.EXHIGH.level },
                fileSizeBytes = obj.optLong("fileSizeBytes").coerceAtLeast(0L),
                downloadedAt = obj.optLong("downloadedAt"),
            )
        }
    }
}

sealed interface DownloadStatus {
    data object NotDownloaded : DownloadStatus
    data class Downloading(val progress: Float) : DownloadStatus
    data class Downloaded(val filePath: String, val sizeBytes: Long) : DownloadStatus
    data class Failed(val reason: String) : DownloadStatus
}

class NetEaseDownloadRepository(context: Context) {
    private val appContext = context.applicationContext
    private val downloadsDir: File = File(
        appContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: appContext.filesDir,
        "CloudWristNetEase",
    )
    private val coversDir: File = File(downloadsDir, "covers")
    private val indexFile: File = File(downloadsDir, "downloads_index.json")

    private val indexMutex = Mutex()
    private val activeDownloads = ConcurrentHashMap<Long, Boolean>()
    @Volatile private var lastLoadedIndexMtime: Long = -1L

    private val _tracks = MutableStateFlow<List<DownloadedNetEaseTrack>>(emptyList())
    val tracks: StateFlow<List<DownloadedNetEaseTrack>> = _tracks.asStateFlow()

    private val _statuses = MutableStateFlow<Map<Long, DownloadStatus>>(emptyMap())
    val statuses: StateFlow<Map<Long, DownloadStatus>> = _statuses.asStateFlow()

    private val prefs = appContext.getSharedPreferences("netease_download_prefs", Context.MODE_PRIVATE)
    private val _autoCacheLikedOnWifi = MutableStateFlow(prefs.getBoolean("auto_cache_liked_wifi", false))
    val autoCacheLikedOnWifi: StateFlow<Boolean> = _autoCacheLikedOnWifi.asStateFlow()

    private val _maxCacheSizeMb = MutableStateFlow(prefs.getInt("max_cache_size_mb", 0))
    val maxCacheSizeMb: StateFlow<Int> = _maxCacheSizeMb.asStateFlow()

    private val wifiSyncInProgress = ConcurrentHashMap<String, Boolean>()

    fun setAutoCacheLikedOnWifi(enabled: Boolean) {
        prefs.edit().putBoolean("auto_cache_liked_wifi", enabled).apply()
        _autoCacheLikedOnWifi.value = enabled
    }

    suspend fun setMaxCacheSizeMb(mb: Int) = withContext(Dispatchers.IO) {
        val safeMb = mb.coerceAtLeast(0)
        prefs.edit().putInt("max_cache_size_mb", safeMb).apply()
        _maxCacheSizeMb.value = safeMb
        if (safeMb > 0) enforceCacheLimitLocked()
    }

    fun isOnWifi(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    suspend fun enforceCacheLimitLocked() {
        val limitMb = _maxCacheSizeMb.value
        if (limitMb <= 0) return
        val maxBytes = limitMb.toLong() * 1024L * 1024L
        indexMutex.withLock {
            var currentList = _tracks.value.toMutableList()
            var total = currentList.sumOf { File(it.filePath).let { f -> if (f.isFile) f.length() else 0L } }
            if (total <= maxBytes) return
            // Evict oldest downloaded tracks (LRU by downloadedAt)
            val oldestFirst = currentList.sortedBy { it.downloadedAt }
            val nextStatuses = _statuses.value.toMutableMap()
            for (victim in oldestFirst) {
                if (total <= maxBytes) break
                val audio = File(victim.filePath)
                val sz = if (audio.isFile) audio.length() else 0L
                runCatching { audio.delete() }
                if (victim.coverPath.isNotBlank()) runCatching { File(victim.coverPath).delete() }
                currentList.removeAll { it.id == victim.id }
                nextStatuses.remove(victim.id)
                total = (total - sz).coerceAtLeast(0L)
            }
            writeIndexSync(currentList)
            _tracks.value = currentList
            _statuses.value = nextStatuses
        }
    }

    suspend fun syncLikedTopTracksIfWifi(
        directRepo: NetEaseDirectRepository,
        lyricsRepo: LyricsRepository? = null,
        limit: Int = 30,
    ): Int = withContext(Dispatchers.IO) {
        if (!_autoCacheLikedOnWifi.value || !directRepo.isLoggedIn || !isOnWifi()) return@withContext 0
        if (wifiSyncInProgress.putIfAbsent("sync", true) != null) return@withContext 0
        var downloadedCount = 0
        try {
            val playlists = runCatching { directRepo.fetchPlaylists() }.getOrDefault(emptyList())
            val likedPlaylist = playlists.firstOrNull() ?: return@withContext 0
            val tracks = runCatching { directRepo.fetchPlaylistTracks(likedPlaylist.id) }.getOrDefault(emptyList()).take(limit)
            for (tr in tracks) {
                if (!isOnWifi() || !_autoCacheLikedOnWifi.value) break
                if (findDownloadedTrack(tr.id) != null) continue
                val res = downloadTrack(tr, directRepo, lyricsRepo, directRepo.quality.value)
                if (res.isSuccess) downloadedCount++
            }
            enforceCacheLimitLocked()
        } finally {
            wifiSyncInProgress.remove("sync")
        }
        downloadedCount
    }

    init {
        val loaded = readIndexSync()
        _tracks.value = loaded
        _statuses.value = loaded.associate { it.id to DownloadStatus.Downloaded(it.filePath, it.fileSizeBytes) }
    }

    fun findDownloadedTrack(songId: Long): DownloadedNetEaseTrack? =
        _tracks.value.firstOrNull { it.id == songId && File(it.filePath).isFile && File(it.filePath).length() > 1024L }

    fun findDownloadedFile(songId: Long): File? =
        findDownloadedTrack(songId)?.let { File(it.filePath) }

    fun totalDownloadedBytes(): Long =
        _tracks.value.sumOf { track ->
            val file = File(track.filePath)
            if (file.isFile) file.length() else 0L
        }

    suspend fun reload(force: Boolean = false) = withContext(Dispatchers.IO) {
        indexMutex.withLock {
            val mtime = if (indexFile.isFile) indexFile.lastModified() else 0L
            if (!force && lastLoadedIndexMtime == mtime && lastLoadedIndexMtime >= 0L) return@withContext
            val loaded = readIndexSync()
            lastLoadedIndexMtime = mtime
            val current = _statuses.value.toMutableMap()
            loaded.forEach { current[it.id] = DownloadStatus.Downloaded(it.filePath, it.fileSizeBytes) }
            _tracks.value = loaded
            _statuses.value = current
        }
    }

    suspend fun downloadTrack(
        track: NetEaseTrack,
        directRepo: NetEaseDirectRepository,
        lyricsRepo: LyricsRepository? = null,
        quality: NetEaseQuality = directRepo.quality.value,
    ): Result<DownloadedNetEaseTrack> = withContext(Dispatchers.IO) {
        findDownloadedTrack(track.id)?.takeIf { it.quality == quality.level }?.let { existing ->
            updateStatus(track.id, DownloadStatus.Downloaded(existing.filePath, existing.fileSizeBytes))
            return@withContext Result.success(existing)
        }
        if (activeDownloads.putIfAbsent(track.id, true) != null) {
            return@withContext Result.failure(IllegalStateException("正在下载中"))
        }
        try {
            updateStatus(track.id, DownloadStatus.Downloading(0.02f))
            // Reject 30s NetEase VIP trial previews; automatically fall back to official Kuwo/Migu full studio audio!
            var streamUrl = directRepo.resolveTrackUrl(
                songId = track.id,
                preferred = quality,
                rejectTrial = true,
                expectedDurationMs = track.durationMs,
            )
            if (streamUrl.isNullOrBlank()) {
                val extRepo = ExternalMusicRepository()
                val query = "${track.title} ${track.artist.substringBefore('/').trim()}".trim()
                val match = runCatching { extRepo.search(query, ExternalMusicSource.AUTO, limit = 6).firstOrNull() }.getOrNull()
                if (match != null) {
                    streamUrl = runCatching { extRepo.resolveStreamUrl(match, quality) }.getOrNull()
                }
            }
            if (streamUrl.isNullOrBlank()) {
                val msg = "暂无可用完整版下载音源"
                updateStatus(track.id, DownloadStatus.Failed(msg))
                return@withContext Result.failure(IOException(msg))
            }

            downloadsDir.mkdirs()
            coversDir.mkdirs()

            val ext = inferAudioExtension(streamUrl)
            val targetFile = File(downloadsDir, "netease_${track.id}.$ext")
            val tempFile = File(downloadsDir, "netease_${track.id}.$ext.tmp")

            val sizeBytes = streamToFile(streamUrl, tempFile) { progress ->
                updateStatus(track.id, DownloadStatus.Downloading(progress.coerceIn(0.03f, 0.96f)))
            }
            if (sizeBytes < 4_096L) {
                tempFile.delete()
                val msg = "音频文件不完整"
                updateStatus(track.id, DownloadStatus.Failed(msg))
                return@withContext Result.failure(IOException(msg))
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            val coverFile = if (track.coverUrl.isNotBlank()) {
                downloadCover(track.id, track.coverUrl)
            } else null

            // Best-effort offline lyrics cache so downloaded tracks have lyrics offline too.
            if (lyricsRepo != null) {
                runCatching {
                    lyricsRepo.findLyrics(track.title, track.artist, track.album, track.durationMs, track.id, null)
                }
            }

            val saved = DownloadedNetEaseTrack(
                id = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                coverUrl = track.coverUrl,
                filePath = targetFile.absolutePath,
                coverPath = coverFile?.absolutePath.orEmpty(),
                quality = quality.level,
                fileSizeBytes = sizeBytes,
                downloadedAt = System.currentTimeMillis(),
            )
            indexMutex.withLock {
                val updated = listOf(saved) + _tracks.value.filterNot { it.id == saved.id }
                writeIndexSync(updated)
                _tracks.value = updated
            }
            exportToPublicMusicFolder(targetFile, track.title, track.artist, ext)
            updateStatus(track.id, DownloadStatus.Downloaded(saved.filePath, saved.fileSizeBytes))
            enforceCacheLimitLocked()
            Result.success(saved)
        } catch (e: CancellationException) {
            updateStatus(track.id, DownloadStatus.NotDownloaded)
            throw e
        } catch (e: Exception) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "下载失败"
            updateStatus(track.id, DownloadStatus.Failed(msg))
            Result.failure(e)
        } finally {
            activeDownloads.remove(track.id)
        }
    }

    suspend fun downloadExternalTrack(
        track: ExternalTrack,
        externalRepo: ExternalMusicRepository,
        lyricsRepo: LyricsRepository? = null,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): Result<DownloadedNetEaseTrack> = withContext(Dispatchers.IO) {
        val trackId = externalTrackId(track.mediaId)
        findDownloadedTrack(trackId)?.takeIf { it.quality == quality.level }?.let { existing ->
            updateStatus(trackId, DownloadStatus.Downloaded(existing.filePath, existing.fileSizeBytes))
            return@withContext Result.success(existing)
        }
        if (activeDownloads.putIfAbsent(trackId, true) != null) {
            return@withContext Result.failure(IllegalStateException("正在下载中"))
        }
        try {
            updateStatus(trackId, DownloadStatus.Downloading(0.02f))
            val streamUrl = externalRepo.resolveStreamUrl(track, quality)
            if (streamUrl.isNullOrBlank()) {
                val msg = "暂无可用下载音源"
                updateStatus(trackId, DownloadStatus.Failed(msg))
                return@withContext Result.failure(IOException(msg))
            }

            downloadsDir.mkdirs()
            coversDir.mkdirs()

            val ext = inferAudioExtension(streamUrl)
            val safeKey = track.mediaId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48)
            val targetFile = File(downloadsDir, "ext_${safeKey}.$ext")
            val tempFile = File(downloadsDir, "ext_${safeKey}.$ext.tmp")

            val sizeBytes = streamToFile(streamUrl, tempFile) { progress ->
                updateStatus(trackId, DownloadStatus.Downloading(progress.coerceIn(0.03f, 0.96f)))
            }
            if (sizeBytes < 4_096L) {
                tempFile.delete()
                val msg = "音频文件不完整"
                updateStatus(trackId, DownloadStatus.Failed(msg))
                return@withContext Result.failure(IOException(msg))
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            val resolvedCover = track.coverUrl.ifBlank { externalRepo.resolveCoverUrl(track) }
            val coverFile = if (resolvedCover.startsWith("http")) {
                downloadCover(trackId, resolvedCover)
            } else null

            if (lyricsRepo != null) {
                runCatching {
                    lyricsRepo.findLyrics(track.title, track.artist, track.album, track.durationMs, null, null)
                }
            }

            val saved = DownloadedNetEaseTrack(
                id = trackId,
                title = track.title,
                artist = track.artist,
                album = track.album.ifBlank { track.source.label },
                durationMs = track.durationMs.coerceAtLeast(1_000L),
                coverUrl = resolvedCover,
                filePath = targetFile.absolutePath,
                coverPath = coverFile?.absolutePath.orEmpty(),
                quality = quality.level,
                fileSizeBytes = sizeBytes,
                downloadedAt = System.currentTimeMillis(),
            )
            indexMutex.withLock {
                val updated = listOf(saved) + _tracks.value.filterNot { it.id == saved.id }
                writeIndexSync(updated)
                _tracks.value = updated
            }
            exportToPublicMusicFolder(targetFile, track.title, track.artist, ext)
            updateStatus(trackId, DownloadStatus.Downloaded(saved.filePath, saved.fileSizeBytes))
            Result.success(saved)
        } catch (e: CancellationException) {
            updateStatus(trackId, DownloadStatus.NotDownloaded)
            throw e
        } catch (e: Exception) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "下载失败"
            updateStatus(trackId, DownloadStatus.Failed(msg))
            Result.failure(e)
        } finally {
            activeDownloads.remove(trackId)
        }
    }

    private fun exportToPublicMusicFolder(sourceFile: File, title: String, artist: String, ext: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val cleanName = "${artist.take(28)} - ${title.take(40)}"
                .replace(Regex("""[\\/:*?"<>|]"""), "_")
                .trim()
                .ifBlank { sourceFile.nameWithoutExtension }
            val mime = when (ext.lowercase()) {
                "flac" -> "audio/flac"
                "m4a" -> "audio/mp4"
                "aac" -> "audio/aac"
                "ogg" -> "audio/ogg"
                "wav" -> "audio/wav"
                else -> "audio/mpeg"
            }
            val resolver = appContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$cleanName.$ext")
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.ARTIST, artist)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/CloudWristMusic")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { it.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
    }

    suspend fun deleteDownload(songId: Long) = withContext(Dispatchers.IO) {
        indexMutex.withLock {
            val target = _tracks.value.firstOrNull { it.id == songId }
            if (target != null) {
                runCatching { File(target.filePath).delete() }
                if (target.coverPath.isNotBlank()) runCatching { File(target.coverPath).delete() }
            }
            val updated = _tracks.value.filterNot { it.id == songId }
            writeIndexSync(updated)
            _tracks.value = updated
        }
        updateStatus(songId, DownloadStatus.NotDownloaded)
    }

    fun toLocalSongs(): List<Song> {
        val list = readIndexSync()
        return list.mapNotNull { item ->
            val file = File(item.filePath)
            if (!file.isFile || file.length() <= 1024L) return@mapNotNull null
            val coverUri = item.coverPath.takeIf { it.isNotBlank() && File(it).isFile }
                ?.let { Uri.fromFile(File(it)).toString() }
                ?: item.coverUrl.ifBlank { null }
            Song(
                id = syntheticSongId(item.id),
                title = item.title,
                artist = item.artist,
                album = item.album.ifBlank { "网易云下载" },
                durationMs = item.durationMs.coerceAtLeast(1_000L),
                contentUri = Uri.fromFile(file).toString(),
                artworkUri = coverUri,
                cloudId = item.id.takeIf { it > 0L },
                origin = if (item.id > 0L) SongOrigin.NETEASE_DOWNLOAD else SongOrigin.LOCAL,
                filePath = file.absolutePath,
            )
        }
    }

    private fun updateStatus(songId: Long, status: DownloadStatus) {
        _statuses.value = _statuses.value.toMutableMap().apply { put(songId, status) }
    }

    private fun streamToFile(urlString: String, target: File, onProgress: (Float) -> Unit): Long {
        val connection = URL(urlString).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            if (connection.responseCode !in 200..299) {
                throw IOException("服务器返回 ${connection.responseCode}")
            }
            val total = connection.contentLengthLong
            var downloaded = 0L
            var lastEmit = 0L
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(16_384)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastEmit >= 65_536L) {
                            lastEmit = downloaded
                            val progress = if (total > 0L) downloaded.toFloat() / total.toFloat() else 0.5f
                            onProgress(progress)
                        }
                    }
                    output.flush()
                }
            }
            downloaded
        } finally {
            connection.disconnect()
        }
    }

    suspend fun refreshDownloadedCovers(): Int = withContext(Dispatchers.IO) {
        var count = 0
        val current = _tracks.value.toList()
        for (tr in current) {
            if (tr.coverUrl.startsWith("http")) {
                val refreshed = downloadCover(tr.id, tr.coverUrl)
                if (refreshed != null) count++
            }
        }
        count
    }

    private suspend fun downloadCover(songId: Long, coverUrl: String): File? = runCatching {
        val out = File(coversDir, "cover_$songId.jpg")
        val hdUrl = if (coverUrl.contains(".music.126.net")) {
            val base = coverUrl.substringBefore("?param=").substringBefore("&param=")
            "$base${if ('?' in base) '&' else '?'}param=1000y1000"
        } else coverUrl
        val conn = URL(hdUrl).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 5_000
            conn.readTimeout = 8_000
            if (conn.responseCode !in 200..299) return@runCatching null
            val bytes = conn.inputStream.use { it.readBounded(4_194_304) }
            if (bytes.size < 256) return@runCatching null
            out.writeBytes(bytes)
            out
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun readIndexSync(): List<DownloadedNetEaseTrack> {
        if (!indexFile.isFile) return emptyList()
        return runCatching {
            val text = String(AtomicFile(indexFile).readFully(), Charsets.UTF_8)
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let(DownloadedNetEaseTrack::fromJson)
                    ?.takeIf { File(it.filePath).isFile && File(it.filePath).length() > 1024L }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeIndexSync(tracks: List<DownloadedNetEaseTrack>) {
        downloadsDir.mkdirs()
        val array = JSONArray()
        tracks.forEach { array.put(it.toJson()) }
        val atomic = AtomicFile(indexFile)
        val out = atomic.startWrite()
        try {
            out.write(array.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            throw e
        }
    }

    companion object {
        fun syntheticSongId(netEaseId: Long): Long =
            if (netEaseId > 0L) -(1_000_000_000L + netEaseId) else netEaseId

        fun externalTrackId(mediaId: String): Long {
            val h = mediaId.hashCode().toLong() and 0x7FFF_FFFFL
            return -(2_000_000_000L + h.coerceAtLeast(1L))
        }

        fun inferAudioExtension(url: String): String {
            val clean = url.substringBefore('?').lowercase()
            return when {
                clean.endsWith(".flac") -> "flac"
                clean.endsWith(".m4a") -> "m4a"
                clean.endsWith(".aac") -> "aac"
                clean.endsWith(".ogg") -> "ogg"
                clean.endsWith(".wav") -> "wav"
                else -> "mp3"
            }
        }
    }

    suspend fun importTransferredTrack(
        id: Long,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        ext: String,
        audioBytes: ByteArray,
    ): DownloadedNetEaseTrack? = withContext(Dispatchers.IO) {
        if (audioBytes.isEmpty()) return@withContext null
        runCatching {
            downloadsDir.mkdirs()
            val safeExt = ext.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "mp3" }
            val safeId = if (id != 0L) id else -(System.currentTimeMillis() and 0x7FFFFFFFL)
            val target = File(downloadsDir, "transfer_${safeId}.$safeExt")
            target.writeBytes(audioBytes)
            val entry = DownloadedNetEaseTrack(
                id = safeId,
                title = title.ifBlank { "无线传输曲目" },
                artist = artist.ifBlank { "未知音乐人" },
                album = album,
                durationMs = durationMs.coerceAtLeast(0L),
                coverUrl = "",
                filePath = target.absolutePath,
                quality = "wifi",
                fileSizeBytes = target.length(),
                downloadedAt = System.currentTimeMillis(),
            )
            indexMutex.withLock {
                val updated = _tracks.value.filterNot { it.id == safeId } + entry
                _tracks.value = updated.sortedByDescending { it.downloadedAt }
                _statuses.value = _statuses.value + (safeId to DownloadStatus.Downloaded(target.absolutePath, target.length()))
                val arr = JSONArray()
                _tracks.value.forEach { arr.put(it.toJson()) }
                val af = AtomicFile(indexFile)
                val fos = af.startWrite()
                try {
                    fos.write(arr.toString().toByteArray(Charsets.UTF_8))
                    af.finishWrite(fos)
                } catch (t: Throwable) {
                    af.failWrite(fos)
                    throw t
                }
            }
            entry
        }.getOrNull()
    }

    suspend fun attachTransferredCover(id: Long, coverBytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        if (id == 0L || coverBytes.isEmpty() || coverBytes.size > 4 * 1024 * 1024) return@withContext false
        runCatching {
            coversDir.mkdirs()
            val coverFile = File(coversDir, "cover_${id}.jpg")
            coverFile.writeBytes(coverBytes)
            indexMutex.withLock {
                val cur = _tracks.value
                val idx = cur.indexOfFirst { it.id == id }
                if (idx < 0) return@withContext false
                val updated = cur.toMutableList()
                updated[idx] = cur[idx].copy(coverPath = coverFile.absolutePath)
                _tracks.value = updated
                val arr = JSONArray()
                updated.forEach { arr.put(it.toJson()) }
                val af = AtomicFile(indexFile)
                val fos = af.startWrite()
                try {
                    fos.write(arr.toString().toByteArray(Charsets.UTF_8))
                    af.finishWrite(fos)
                } catch (t: Throwable) {
                    af.failWrite(fos)
                    throw t
                }
            }
            true
        }.getOrDefault(false)
    }

}
