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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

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

data class FailedDownloadTask(
    val id: Long,
    val title: String,
    val artist: String,
    val quality: NetEaseQuality,
    val reason: String,
    val netEaseTrack: NetEaseTrack? = null,
    val externalTrack: ExternalTrack? = null,
    val failedAt: Long = System.currentTimeMillis(),
)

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
    private val failedFile: File = File(downloadsDir, "failed_tasks.json")
    private val failedIoLock = Any()

    private val indexMutex = Mutex()
    private val activeDownloads = ConcurrentHashMap<Long, Boolean>()
    private val failedTaskMap = ConcurrentHashMap<Long, FailedDownloadTask>()
    @Volatile private var lastLoadedIndexMtime: Long = -1L
    @Volatile private var batchCancelRequested: Boolean = false

    private val _tracks = MutableStateFlow<List<DownloadedNetEaseTrack>>(emptyList())
    val tracks: StateFlow<List<DownloadedNetEaseTrack>> = _tracks.asStateFlow()

    private val _statuses = MutableStateFlow<Map<Long, DownloadStatus>>(emptyMap())
    val statuses: StateFlow<Map<Long, DownloadStatus>> = _statuses.asStateFlow()

    private val _failedTasks = MutableStateFlow<List<FailedDownloadTask>>(emptyList())
    val failedTasks: StateFlow<List<FailedDownloadTask>> = _failedTasks.asStateFlow()

    private val prefs = appContext.getSharedPreferences("netease_download_prefs", Context.MODE_PRIVATE)
    private val _autoCacheLikedOnWifi = MutableStateFlow(prefs.getBoolean("auto_cache_liked_wifi", false))
    val autoCacheLikedOnWifi: StateFlow<Boolean> = _autoCacheLikedOnWifi.asStateFlow()

    private val _maxCacheSizeMb = MutableStateFlow(prefs.getInt("max_cache_size_mb", 0))
    val maxCacheSizeMb: StateFlow<Int> = _maxCacheSizeMb.asStateFlow()

    private val wifiSyncInProgress = ConcurrentHashMap<String, Boolean>()

    fun cancelActiveBatch() {
        batchCancelRequested = true
        dismissDownloadNotification()
    }

    private fun recordFailure(task: FailedDownloadTask) {
        failedTaskMap[task.id] = task
        val sorted = failedTaskMap.values.sortedByDescending { it.failedAt }
        _failedTasks.value = sorted
        persistFailedTasksSync(sorted)
    }

    private fun clearFailure(id: Long) {
        if (failedTaskMap.remove(id) != null) {
            val sorted = failedTaskMap.values.sortedByDescending { it.failedAt }
            _failedTasks.value = sorted
            persistFailedTasksSync(sorted)
        }
    }

    fun clearAllFailures() {
        failedTaskMap.clear()
        _failedTasks.value = emptyList()
        persistFailedTasksSync(emptyList())
    }

    private fun persistFailedTasksSync(list: List<FailedDownloadTask>) {
        synchronized(failedIoLock) {
            runCatching {
                downloadsDir.mkdirs()
                val arr = JSONArray()
                list.take(120).forEach { t ->
                    val o = JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("artist", t.artist)
                        .put("quality", t.quality.name)
                        .put("reason", t.reason)
                        .put("failedAt", t.failedAt)
                    t.netEaseTrack?.let { tr ->
                        o.put(
                            "ne",
                            JSONObject()
                                .put("id", tr.id)
                                .put("title", tr.title)
                                .put("artist", tr.artist)
                                .put("album", tr.album)
                                .put("durationMs", tr.durationMs)
                                .put("coverUrl", tr.coverUrl),
                        )
                    }
                    t.externalTrack?.let { et ->
                        o.put(
                            "ext",
                            JSONObject()
                                .put("id", et.id)
                                .put("source", et.source.name)
                                .put("title", et.title)
                                .put("artist", et.artist)
                                .put("album", et.album)
                                .put("coverUrl", et.coverUrl)
                                .put("durationMs", et.durationMs)
                                .put("directStreamUrl", et.directStreamUrl),
                        )
                    }
                    arr.put(o)
                }
                val af = AtomicFile(failedFile)
                val fos = af.startWrite()
                try {
                    fos.write(arr.toString().toByteArray(Charsets.UTF_8))
                    af.finishWrite(fos)
                } catch (e: Throwable) {
                    af.failWrite(fos)
                    throw e
                }
            }
        }
    }

    private fun loadPersistedFailedTasks(): List<FailedDownloadTask> = runCatching {
        if (!failedFile.isFile) return@runCatching emptyList()
        val arr = JSONArray(String(AtomicFile(failedFile).readFully(), Charsets.UTF_8))
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                val title = o.optString("title")
                if (id == 0L || title.isBlank()) continue
                val q = runCatching { NetEaseQuality.valueOf(o.optString("quality", NetEaseQuality.EXHIGH.name)) }
                    .getOrDefault(NetEaseQuality.EXHIGH)
                val neObj = o.optJSONObject("ne")
                val neTrack = neObj?.let {
                    NetEaseTrack(
                        id = it.optLong("id"),
                        title = it.optString("title"),
                        artist = it.optString("artist"),
                        album = it.optString("album"),
                        durationMs = it.optLong("durationMs"),
                        coverUrl = it.optString("coverUrl"),
                    )
                }
                val extObj = o.optJSONObject("ext")
                val extTrack = extObj?.let {
                    val src = runCatching { ExternalMusicSource.valueOf(it.optString("source")) }.getOrDefault(ExternalMusicSource.KUWO)
                    ExternalTrack(
                        id = it.optString("id"),
                        source = src,
                        title = it.optString("title"),
                        artist = it.optString("artist"),
                        album = it.optString("album"),
                        coverUrl = it.optString("coverUrl"),
                        durationMs = it.optLong("durationMs"),
                        directStreamUrl = it.optString("directStreamUrl"),
                    )
                }
                if (neTrack == null && extTrack == null) continue
                add(
                    FailedDownloadTask(
                        id = id,
                        title = title,
                        artist = o.optString("artist"),
                        quality = q,
                        reason = o.optString("reason").ifBlank { "网络中断" },
                        netEaseTrack = neTrack,
                        externalTrack = extTrack,
                        failedAt = o.optLong("failedAt"),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun postDownloadNotification(done: Int, total: Int, succeeded: Int, finished: Boolean = false) {
        runCatching {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
            val channelId = "cloudwrist_downloads"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    android.app.NotificationChannel(channelId, "离线下载进度", android.app.NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                    },
                )
            }
            val builder = androidx.core.app.NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(com.cloudwrist.music.R.drawable.ic_widget_play)
                .setOnlyAlertOnce(true)
                .setSilent(true)
            if (finished) {
                val fail = (total - succeeded).coerceAtLeast(0)
                builder.setContentTitle("多线程下载已完成")
                    .setContentText(if (fail == 0) "成功缓存 $succeeded 首歌曲" else "成功 $succeeded 首 · 失败 $fail 首（可一键重试）")
                    .setOngoing(false)
                    .setAutoCancel(true)
                    .setProgress(0, 0, false)
            } else {
                builder.setContentTitle("正在多线程下载 ($done/$total)")
                    .setContentText("已完成 $succeeded 首 · 支持后台续传")
                    .setOngoing(true)
                    .setProgress(total.coerceAtLeast(1), done.coerceIn(0, total.coerceAtLeast(1)), false)
            }
            nm.notify(42088, builder.build())
        }
    }

    private fun dismissDownloadNotification() {
        runCatching {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            nm?.cancel(42088)
        }
    }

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
        val initStatuses: MutableMap<Long, DownloadStatus> =
            loaded.associateTo(LinkedHashMap()) { it.id to DownloadStatus.Downloaded(it.filePath, it.fileSizeBytes) }
        val persistedFailed = loadPersistedFailedTasks().filter { ft -> loaded.none { it.id == ft.id && it.quality == ft.quality.level } }
        persistedFailed.forEach { ft ->
            failedTaskMap[ft.id] = ft
            initStatuses.putIfAbsent(ft.id, DownloadStatus.Failed(ft.reason))
        }
        _failedTasks.value = persistedFailed.sortedByDescending { it.failedAt }
        _statuses.value = initStatuses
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
                recordFailure(FailedDownloadTask(track.id, track.title, track.artist, quality, msg, netEaseTrack = track))
                return@withContext Result.failure(IOException(msg))
            }

            downloadsDir.mkdirs()
            coversDir.mkdirs()

            val ext = inferAudioExtension(streamUrl)
            val targetFile = File(downloadsDir, "netease_${track.id}.$ext")
            val tempFile = File(downloadsDir, "netease_${track.id}.$ext.tmp")

            val sizeBytes = streamToFileMultiThread(streamUrl, tempFile) { progress ->
                updateStatus(track.id, DownloadStatus.Downloading(progress.coerceIn(0.03f, 0.96f)))
            }
            if (sizeBytes < 4_096L) {
                tempFile.delete()
                val msg = "音频文件不完整"
                updateStatus(track.id, DownloadStatus.Failed(msg))
                recordFailure(FailedDownloadTask(track.id, track.title, track.artist, quality, msg, netEaseTrack = track))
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
                val previous = _tracks.value.firstOrNull { it.id == saved.id }
                if (previous != null && previous.filePath != saved.filePath) {
                    runCatching { File(previous.filePath).delete() }
                }
                val updated = listOf(saved) + _tracks.value.filterNot { it.id == saved.id }
                writeIndexSync(updated)
                _tracks.value = updated
            }
            exportToPublicMusicFolder(targetFile, track.title, track.artist, ext)
            clearFailure(track.id)
            updateStatus(track.id, DownloadStatus.Downloaded(saved.filePath, saved.fileSizeBytes))
            enforceCacheLimitLocked()
            Result.success(saved)
        } catch (e: CancellationException) {
            updateStatus(track.id, DownloadStatus.NotDownloaded)
            throw e
        } catch (e: Exception) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "网络中断，下载失败"
            updateStatus(track.id, DownloadStatus.Failed(msg))
            recordFailure(FailedDownloadTask(track.id, track.title, track.artist, quality, msg, netEaseTrack = track))
            Result.failure(e)
        } finally {
            activeDownloads.remove(track.id)
        }
    }

    suspend fun downloadBatchConcurrently(
        tracks: List<NetEaseTrack>,
        directRepo: NetEaseDirectRepository,
        lyricsRepo: LyricsRepository? = null,
        quality: NetEaseQuality = directRepo.quality.value,
        concurrency: Int = 3,
        onItemDone: ((done: Int, total: Int, succeeded: Int) -> Unit)? = null,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val pending = tracks.filter { findDownloadedTrack(it.id)?.quality != quality.level }
        if (pending.isEmpty()) return@withContext (0 to 0)
        batchCancelRequested = false
        val sem = Semaphore(concurrency.coerceIn(1, 4))
        val doneCount = java.util.concurrent.atomic.AtomicInteger(0)
        val okCount = java.util.concurrent.atomic.AtomicInteger(0)
        val failCount = java.util.concurrent.atomic.AtomicInteger(0)
        postDownloadNotification(0, pending.size, 0, finished = false)
        try {
            coroutineScope {
                pending.map { tr ->
                    async {
                        sem.withPermit {
                            if (batchCancelRequested) return@withPermit
                            val res = downloadTrack(tr, directRepo, lyricsRepo, quality)
                            if (res.isSuccess) okCount.incrementAndGet() else failCount.incrementAndGet()
                            val d = doneCount.incrementAndGet()
                            val ok = okCount.get()
                            postDownloadNotification(d, pending.size, ok, finished = false)
                            onItemDone?.invoke(d, pending.size, ok)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            if (batchCancelRequested) {
                dismissDownloadNotification()
            } else {
                postDownloadNotification(doneCount.get(), pending.size, okCount.get(), finished = true)
            }
        }
        okCount.get() to failCount.get()
    }

    suspend fun retryAllFailed(
        directRepo: NetEaseDirectRepository? = null,
        lyricsRepo: LyricsRepository? = null,
        concurrency: Int = 3,
        onItemDone: ((done: Int, total: Int, succeeded: Int) -> Unit)? = null,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val snapshot = _failedTasks.value.toList()
        if (snapshot.isEmpty()) return@withContext (0 to 0)
        batchCancelRequested = false
        val sem = Semaphore(concurrency.coerceIn(1, 4))
        val extRepo = ExternalMusicRepository()
        val doneCount = java.util.concurrent.atomic.AtomicInteger(0)
        val okCount = java.util.concurrent.atomic.AtomicInteger(0)
        val failCount = java.util.concurrent.atomic.AtomicInteger(0)
        postDownloadNotification(0, snapshot.size, 0, finished = false)
        try {
            coroutineScope {
                snapshot.map { task ->
                    async {
                        sem.withPermit {
                            if (batchCancelRequested) return@withPermit
                            val ok = when {
                                task.netEaseTrack != null && directRepo != null ->
                                    downloadTrack(task.netEaseTrack, directRepo, lyricsRepo, task.quality).isSuccess
                                task.externalTrack != null ->
                                    downloadExternalTrack(task.externalTrack, extRepo, lyricsRepo, task.quality).isSuccess
                                else -> false
                            }
                            if (ok) okCount.incrementAndGet() else failCount.incrementAndGet()
                            val d = doneCount.incrementAndGet()
                            val okSoFar = okCount.get()
                            postDownloadNotification(d, snapshot.size, okSoFar, finished = false)
                            onItemDone?.invoke(d, snapshot.size, okSoFar)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            if (batchCancelRequested) {
                dismissDownloadNotification()
            } else {
                postDownloadNotification(doneCount.get(), snapshot.size, okCount.get(), finished = true)
            }
        }
        okCount.get() to failCount.get()
    }

    suspend fun downloadExternalTrack(
        track: ExternalTrack,
        externalRepo: ExternalMusicRepository,
        lyricsRepo: LyricsRepository? = null,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): Result<DownloadedNetEaseTrack> = withContext(Dispatchers.IO) {
        val trackId = externalTrackId(track.mediaId)
        findDownloadedTrack(trackId)?.takeIf { it.quality == quality.level }?.let { existing ->
            clearFailure(trackId)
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
                recordFailure(FailedDownloadTask(trackId, track.title, track.artist, quality, msg, externalTrack = track))
                return@withContext Result.failure(IOException(msg))
            }

            downloadsDir.mkdirs()
            coversDir.mkdirs()

            val ext = inferAudioExtension(streamUrl)
            val safeKey = track.mediaId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48)
            val targetFile = File(downloadsDir, "ext_${safeKey}.$ext")
            val tempFile = File(downloadsDir, "ext_${safeKey}.$ext.tmp")

            val sizeBytes = streamToFileMultiThread(streamUrl, tempFile) { progress ->
                updateStatus(trackId, DownloadStatus.Downloading(progress.coerceIn(0.03f, 0.96f)))
            }
            if (sizeBytes < 4_096L) {
                tempFile.delete()
                val msg = "音频文件不完整"
                updateStatus(trackId, DownloadStatus.Failed(msg))
                recordFailure(FailedDownloadTask(trackId, track.title, track.artist, quality, msg, externalTrack = track))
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
                val previous = _tracks.value.firstOrNull { it.id == saved.id }
                if (previous != null && previous.filePath != saved.filePath) {
                    runCatching { File(previous.filePath).delete() }
                }
                val updated = listOf(saved) + _tracks.value.filterNot { it.id == saved.id }
                writeIndexSync(updated)
                _tracks.value = updated
            }
            exportToPublicMusicFolder(targetFile, track.title, track.artist, ext)
            clearFailure(trackId)
            updateStatus(trackId, DownloadStatus.Downloaded(saved.filePath, saved.fileSizeBytes))
            enforceCacheLimitLocked()
            Result.success(saved)
        } catch (e: CancellationException) {
            updateStatus(trackId, DownloadStatus.NotDownloaded)
            throw e
        } catch (e: Exception) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "网络中断，下载失败"
            updateStatus(trackId, DownloadStatus.Failed(msg))
            recordFailure(FailedDownloadTask(trackId, track.title, track.artist, quality, msg, externalTrack = track))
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

    private val statusLock = Any()

    private fun updateStatus(songId: Long, status: DownloadStatus) {
        synchronized(statusLock) {
            _statuses.value = _statuses.value.toMutableMap().apply { put(songId, status) }
        }
    }

    /**
     * Default multi-threaded HTTP Range downloader (3 parallel range chunks for files >= 512 KB when server supports
     * `Accept-Ranges: bytes`), with per-chunk retry and automatic single-stream fallback.
     */
    private suspend fun streamToFileMultiThread(
        urlString: String,
        target: File,
        chunkCount: Int = 3,
        onProgress: (Float) -> Unit,
    ): Long = coroutineScope {
        val probe = probeRangeSupport(urlString)
        val totalLen = probe?.first ?: -1L
        val supportsRange = probe?.second == true
        if (!supportsRange || totalLen < 512_000L || chunkCount <= 1) {
            return@coroutineScope streamToFileWithRetry(urlString, target, onProgress)
        }
        val chunks = chunkCount.coerceIn(2, 4)
        val chunkSize = (totalLen + chunks - 1L) / chunks
        // Pre-allocate exact target size
        RandomAccessFile(target, "rw").use { it.setLength(totalLen) }
        val downloadedTotal = AtomicLong(0L)
        val lastEmit = AtomicLong(0L)
        try {
            val jobs = (0 until chunks).mapNotNull { idx ->
                val start = idx * chunkSize
                if (start >= totalLen) return@mapNotNull null
                val end = minOf(totalLen - 1L, start + chunkSize - 1L)
                async(Dispatchers.IO) {
                    downloadRangeChunkWithRetry(
                        urlString = urlString,
                        target = target,
                        startByte = start,
                        endByte = end,
                        totalBytes = totalLen,
                        downloadedTotal = downloadedTotal,
                        lastEmit = lastEmit,
                        onProgress = onProgress,
                    )
                }
            }
            jobs.awaitAll()
            if (target.length() == totalLen) {
                onProgress(0.96f)
                return@coroutineScope totalLen
            }
        } catch (e: CancellationException) {
            runCatching { target.delete() }
            throw e
        } catch (_: Exception) {
            // Fall back cleanly to single-stream download if CDN drops a Range request mid-transfer
            runCatching { target.delete() }
        }
        streamToFileWithRetry(urlString, target, onProgress)
    }

    private fun probeRangeSupport(urlString: String): Pair<Long, Boolean>? = runCatching {
        val conn = URL(urlString).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "HEAD"
            conn.connectTimeout = 5_000
            conn.readTimeout = 6_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            if (conn.responseCode !in 200..299) return@runCatching null
            val len = conn.contentLengthLong
            val ranges = conn.getHeaderField("Accept-Ranges").orEmpty()
            val okRange = ranges.equals("bytes", ignoreCase = true)
            len to okRange
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun downloadRangeChunkWithRetry(
        urlString: String,
        target: File,
        startByte: Long,
        endByte: Long,
        totalBytes: Long,
        downloadedTotal: AtomicLong,
        lastEmit: AtomicLong,
        onProgress: (Float) -> Unit,
    ) {
        var attempt = 0
        var lastErr: Exception? = null
        while (attempt < 2) {
            var writtenThisAttempt = 0L
            val conn = URL(urlString).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 8_000
                conn.readTimeout = 20_000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("Range", "bytes=$startByte-$endByte")
                conn.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                )
                if (conn.responseCode != HttpURLConnection.HTTP_PARTIAL) {
                    throw IOException("Range 返回 ${conn.responseCode}")
                }
                val expected = endByte - startByte + 1L
                conn.inputStream.use { input ->
                    RandomAccessFile(target, "rw").use { raf ->
                        raf.seek(startByte)
                        val buf = ByteArray(16_384)
                        while (writtenThisAttempt < expected) {
                            val toRead = minOf(buf.size.toLong(), expected - writtenThisAttempt).toInt()
                            val n = input.read(buf, 0, toRead)
                            if (n <= 0) break
                            raf.write(buf, 0, n)
                            writtenThisAttempt += n
                            val acc = downloadedTotal.addAndGet(n.toLong())
                            val prev = lastEmit.get()
                            if (acc - prev >= 65_536L && lastEmit.compareAndSet(prev, acc)) {
                                onProgress((acc.toFloat() / totalBytes.toFloat()).coerceIn(0.03f, 0.96f))
                            }
                        }
                    }
                }
                if (writtenThisAttempt == expected) return
                throw IOException("分段数据不完整 ($writtenThisAttempt/$expected)")
            } catch (e: Exception) {
                if (writtenThisAttempt > 0L) downloadedTotal.addAndGet(-writtenThisAttempt)
                lastErr = e
                attempt++
            } finally {
                conn.disconnect()
            }
        }
        throw lastErr ?: IOException("多线程分段下载失败")
    }

    private fun streamToFileWithRetry(urlString: String, target: File, onProgress: (Float) -> Unit): Long {
        var lastErr: Exception? = null
        repeat(3) { attempt ->
            try {
                // Keep partial .tmp file across attempts so transient drops resume via Range: bytes=<offset>-
                return streamToFile(urlString, target, allowResume = attempt > 0 || target.length() > 4_096L, onProgress = onProgress)
            } catch (e: Exception) {
                lastErr = e
                if (attempt == 1) {
                    // On second consecutive failure, clear partial file and try one clean full download
                    runCatching { target.delete() }
                }
            }
        }
        throw lastErr ?: IOException("下载失败")
    }

    private fun streamToFile(
        urlString: String,
        target: File,
        allowResume: Boolean = false,
        onProgress: (Float) -> Unit,
    ): Long {
        val existingBytes = if (allowResume && target.isFile) target.length().coerceAtLeast(0L) else 0L
        val connection = URL(urlString).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            if (existingBytes > 0L) {
                connection.setRequestProperty("Range", "bytes=$existingBytes-")
            }
            val code = connection.responseCode
            if (code == 416 && existingBytes > 0L) {
                // Already fully downloaded or server range mismatch — verify or restart cleanly
                runCatching { target.delete() }
                throw IOException("Range 416，正在重新下载")
            }
            if (code !in 200..299) {
                throw IOException("服务器返回 $code")
            }
            val resuming = (code == HttpURLConnection.HTTP_PARTIAL) && existingBytes > 0L
            val contentLen = connection.contentLengthLong
            val total = if (contentLen > 0L) (if (resuming) existingBytes + contentLen else contentLen) else -1L
            var downloaded = if (resuming) existingBytes else 0L
            var lastEmit = downloaded
            connection.inputStream.use { input ->
                FileOutputStream(target, resuming).use { output ->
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
        @Volatile
        private var instance: NetEaseDownloadRepository? = null

        fun getInstance(context: Context): NetEaseDownloadRepository =
            instance ?: synchronized(this) {
                instance ?: NetEaseDownloadRepository(context.applicationContext).also { instance = it }
            }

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
    ): DownloadedNetEaseTrack? = importTransferredTrackStream(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        ext = ext,
        inputStream = java.io.ByteArrayInputStream(audioBytes),
        expectedBytes = audioBytes.size.toLong(),
    )

    suspend fun importTransferredTrackStream(
        id: Long,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        ext: String,
        inputStream: java.io.InputStream,
        expectedBytes: Long,
    ): DownloadedNetEaseTrack? = withContext(Dispatchers.IO) {
        if (expectedBytes <= 0L) return@withContext null
        runCatching {
            downloadsDir.mkdirs()
            val safeExt = ext.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "mp3" }
            val safeId = if (id != 0L) id else -(System.currentTimeMillis() and 0x7FFFFFFFL)
            val target = File(downloadsDir, "transfer_${safeId}.$safeExt")
            val temp = File(downloadsDir, "transfer_${safeId}.$safeExt.tmp")
            var written = 0L
            try {
                temp.outputStream().buffered(32 * 1024).use { out ->
                    val buf = ByteArray(32 * 1024)
                    var remaining = expectedBytes
                    while (remaining > 0L) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val n = inputStream.read(buf, 0, toRead)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        written += n
                        remaining -= n
                    }
                }
                if (written <= 0L) {
                    temp.delete()
                    return@withContext null
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
            } catch (t: Throwable) {
                runCatching { temp.delete() }
                throw t
            }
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
                val previous = _tracks.value.firstOrNull { it.id == safeId }
                if (previous != null && previous.filePath != target.absolutePath) {
                    runCatching { File(previous.filePath).delete() }
                }
                val updated = _tracks.value.filterNot { it.id == safeId } + entry
                _tracks.value = updated.sortedByDescending { it.downloadedAt }
                _statuses.value = _statuses.value + (safeId to DownloadStatus.Downloaded(target.absolutePath, target.length()))
                writeIndexSync(_tracks.value)
            }
            enforceCacheLimitLocked()
            entry
        }.getOrNull()
    }

    suspend fun attachTransferredCover(id: Long, coverBytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        if (id == 0L || coverBytes.isEmpty() || coverBytes.size > 4 * 1024 * 1024) return@withContext false
        runCatching {
            indexMutex.withLock {
                val cur = _tracks.value
                val idx = cur.indexOfFirst { it.id == id }
                if (idx < 0) return@withContext false
                coversDir.mkdirs()
                val coverFile = File(coversDir, "cover_${id}.jpg")
                val afCover = AtomicFile(coverFile)
                val out = afCover.startWrite()
                try {
                    out.write(coverBytes)
                    afCover.finishWrite(out)
                } catch (t: Throwable) {
                    afCover.failWrite(out)
                    throw t
                }
                val updated = cur.toMutableList()
                updated[idx] = cur[idx].copy(coverPath = coverFile.absolutePath)
                _tracks.value = updated
                writeIndexSync(updated)
            }
            true
        }.getOrDefault(false)
    }

}
