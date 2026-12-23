package com.cloudwrist.music.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.cloudwrist.music.data.ArtworkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

internal data class CacheUsageSnapshot(
    val audioBytes: Long = 0L,
    val artworkBytes: Long = 0L,
    val lyricsBytes: Long = 0L,
) {
    val totalBytes: Long get() = audioBytes + artworkBytes + lyricsBytes
}

/**
 * Manages Media3 [SimpleCache] for streaming audio ("listen & cache" + next-track head prefetch)
 * as well as unified cache sizing & cleanup across audio, artwork, and lyrics caches.
 */
@OptIn(UnstableApi::class)
internal object MediaCacheManager {
    private const val PREFS_NAME = "media_cache_prefs"
    private const val KEY_MAX_MB = "audio_cache_max_mb"
    private const val KEY_WIFI_AUTO_CACHE = "wifi_auto_cache_enabled"
    private const val DEFAULT_MAX_MB = 256
    private const val PREFETCH_HEAD_BYTES = 1_500_000L // ~1.5 MB head prefetch for instant track start

    private val lock = Any()
    private var simpleCache: SimpleCache? = null
    private var activeMaxMb: Int = DEFAULT_MAX_MB

    private val _maxCacheMb = MutableStateFlow(DEFAULT_MAX_MB)
    val maxCacheMb: StateFlow<Int> = _maxCacheMb.asStateFlow()

    private val _wifiAutoCache = MutableStateFlow(true)
    val wifiAutoCache: StateFlow<Boolean> = _wifiAutoCache.asStateFlow()

    fun loadWifiAutoCache(context: Context): Boolean {
        val enabled = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WIFI_AUTO_CACHE, true)
        _wifiAutoCache.value = enabled
        return enabled
    }

    fun setWifiAutoCache(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WIFI_AUTO_CACHE, enabled)
            .apply()
        _wifiAutoCache.value = enabled
    }

    fun isOnWifi(context: Context): Boolean = runCatching {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    fun loadMaxCacheMb(context: Context): Int {
        val mb = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MAX_MB, DEFAULT_MAX_MB)
            .coerceIn(0, 2048)
        _maxCacheMb.value = mb
        return mb
    }

    fun setMaxCacheMb(context: Context, mb: Int) {
        val safe = mb.coerceIn(0, 2048)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MAX_MB, safe)
            .apply()
        _maxCacheMb.value = safe
        // Never release an active SimpleCache while ExoPlayer holds it; if capped to 0, evict keys safely in place.
        if (safe == 0) {
            synchronized(lock) {
                val active = simpleCache ?: return
                runCatching {
                    active.keys.toList().forEach { key -> runCatching { active.removeResource(key) } }
                }
            }
        }
    }

    private fun audioCacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, "media_stream_cache")

    private fun artworkCacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, "artwork_cache_v2")

    private fun lyricsCacheDir(context: Context): File =
        File(context.applicationContext.filesDir, "lyrics")

    private var dbProviderRef: StandaloneDatabaseProvider? = null

    private fun getOrCreateCache(context: Context): SimpleCache? {
        val maxMb = loadMaxCacheMb(context)
        if (maxMb <= 0) return null
        synchronized(lock) {
            simpleCache?.let { return it }
            val dir = audioCacheDir(context).apply { mkdirs() }
            val evictor = LeastRecentlyUsedCacheEvictor(maxMb.toLong() * 1024L * 1024L)
            val dbProvider = dbProviderRef ?: StandaloneDatabaseProvider(context.applicationContext).also { dbProviderRef = it }
            simpleCache = runCatching { SimpleCache(dir, evictor, dbProvider) }.getOrNull()
            activeMaxMb = maxMb
            return simpleCache
        }
    }

    fun createDataSourceFactory(context: Context): DataSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(12_000)
        val upstreamFactory = DefaultDataSource.Factory(context.applicationContext, httpFactory)
        val cache = getOrCreateCache(context) ?: return upstreamFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Pre-buffers the first ~1.5 MB of [streamUrl] into [SimpleCache] so the next track starts
     * instantaneously with zero network stall. Cancels IO immediately on coroutine cancellation.
     */
    suspend fun prefetchStreamHead(context: Context, streamUrl: String) = withContext(Dispatchers.IO) {
        if (!streamUrl.startsWith("http://") && !streamUrl.startsWith("https://")) return@withContext
        val cache = getOrCreateCache(context) ?: return@withContext
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(6_000)
            .setReadTimeoutMs(8_000)
        val cacheDataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
        val spec = DataSpec.Builder()
            .setUri(Uri.parse(streamUrl))
            .setPosition(0L)
            .setLength(PREFETCH_HEAD_BYTES)
            .build()
        val writer = CacheWriter(cacheDataSource, spec, null, null)
        val completionHandle = coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { writer.cancel() }
        }
        try {
            runCatching { writer.cache() }
        } finally {
            completionHandle?.dispose()
        }
    }

    suspend fun computeUsage(context: Context): CacheUsageSnapshot = withContext(Dispatchers.IO) {
        val audio = directorySizeBytes(audioCacheDir(context)) +
            directorySizeBytes(File(context.applicationContext.cacheDir, "netease_uc_decoded"))
        val artwork = directorySizeBytes(artworkCacheDir(context))
        val lyrics = directorySizeBytes(lyricsCacheDir(context))
        CacheUsageSnapshot(audioBytes = audio, artworkBytes = artwork, lyricsBytes = lyrics)
    }

    suspend fun clearAudioCache(context: Context) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val active = simpleCache
            if (active != null) {
                // Evict all cached entries in place so ExoPlayer's live CacheDataSource keeps working cleanly
                runCatching {
                    active.keys.toList().forEach { key -> runCatching { active.removeResource(key) } }
                }
            } else {
                runCatching { audioCacheDir(context).deleteRecursively() }
            }
        }
        runCatching { File(context.applicationContext.cacheDir, "netease_uc_decoded").deleteRecursively() }
    }

    suspend fun clearArtworkCache(context: Context) = withContext(Dispatchers.IO) {
        runCatching { ArtworkRepository.clearDiskCache(context) }
        runCatching { artworkCacheDir(context).deleteRecursively() }
    }

    suspend fun clearLyricsCache(context: Context) = withContext(Dispatchers.IO) {
        runCatching { lyricsCacheDir(context).deleteRecursively() }
    }

    suspend fun clearAllCaches(context: Context) {
        clearAudioCache(context)
        clearArtworkCache(context)
        clearLyricsCache(context)
    }

    fun formatSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> String.format("%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L -> String.format("%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format("%.0f KB", safe / 1024.0)
            else -> "$safe B"
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) total += f.length() }
        return total
    }
}
