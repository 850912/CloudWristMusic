package com.cloudwrist.music.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Size
import android.util.AtomicFile
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

internal object ArtworkRepository {
    // Keep enough source detail for the 225dp round display and backdrop sampling.
    // The blur layer creates its own small texture, so this does not increase GPU cost.
    private const val COVER_SIZE = 1024
    private const val WATCH_COVER_SIZE = 384
    private const val XIAOMI_WATCH_COVER_SIZE = 256
    private const val THUMB_SIZE = 160
    private const val MISS_TTL_MS = 30_000L
    private const val MAX_DISK_COVERS = 120
    private val playerDecoders = Semaphore(2)
    private val thumbDecoders = Semaphore(3)
    private val publicationLock = Any()
    private val revisions = mutableMapOf<String, Long>()
    private val cache = object : LruCache<String, Bitmap>(18 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val misses = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 64
    }

    private fun baseKey(trackUri: String?, albumUri: String?): String? = when {
        !trackUri.isNullOrBlank() -> "track:$trackUri"
        !albumUri.isNullOrBlank() -> "art:$albumUri"
        else -> null
    }

    private fun key(
        trackUri: String?,
        albumUri: String?,
        thumb: Boolean = false,
        highRes: Boolean = false,
        savedCoverUri: String? = null,
    ): String? {
        val base = baseKey(trackUri, albumUri) ?: return null
        val savedPart = if (!savedCoverUri.isNullOrBlank()) "|s:$savedCoverUri" else ""
        return when {
            thumb -> "t:$base$savedPart"
            highRes -> "hd:$base$savedPart"
            else -> "$base$savedPart"
        }
    }

    internal fun upgradeCoverUrl(address: String, highRes: Boolean): String {
        val secure = if (address.startsWith("http://")) "https://${address.removePrefix("http://")}" else address
        if (!highRes) return secure
        return when {
            secure.contains(".music.126.net") || secure.contains("music.163.com") -> {
                val base = secure.substringBefore("?param=").substringBefore("&param=")
                val sep = if ('?' in base) "&" else "?"
                "${base}${sep}param=${COVER_SIZE}y${COVER_SIZE}"
            }
            secure.contains(".mzstatic.com") ->
                secure.replace(Regex("/\\d+x\\d+bb"), "/1000x1000bb")
            secure.contains("y.gtimg.cn") || secure.contains("y.qq.com") ->
                secure.replace(Regex("T002R\\d+x\\d+M000"), "T002R800x800M000")
            secure.contains("kuwo.cn/star/albumcover/") ->
                secure.replace(Regex("/star/albumcover/(?:120|240|300)/"), "/star/albumcover/500/")
            else -> secure
        }
    }

    fun cached(
        trackUri: String?,
        albumUri: String?,
        preferFastAlbumArt: Boolean = false,
        highResCover: Boolean = false,
        savedCoverUri: String? = null,
    ): Bitmap? {
        val k = key(trackUri, albumUri, preferFastAlbumArt, highResCover, savedCoverUri) ?: return null
        return synchronized(publicationLock) { cache.get(k) }
    }

    private fun isRecentMiss(cacheKey: String): Boolean = synchronized(misses) {
        val until = misses[cacheKey] ?: return false
        if (SystemClock.elapsedRealtime() < until) true
        else {
            misses.remove(cacheKey)
            false
        }
    }

    private fun diskCacheDir(context: Context): File = File(context.applicationContext.cacheDir, "artwork_cache_v2")

    private fun diskCacheFile(context: Context, uri: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8)).toHexString()
        return File(diskCacheDir(context), "$hash.jpg")
    }

    fun diskCacheBytes(context: Context): Long =
        diskCacheDir(context).listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    fun clearDiskCache(context: Context) {
        synchronized(publicationLock) {
            cache.evictAll()
            synchronized(misses) { misses.clear() }
        }
        diskCacheDir(context).listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun readDiskCache(context: Context, uri: String, maxSize: Int): Bitmap? {
        val file = diskCacheFile(context, uri)
        if (!file.isFile) return null
        return runCatching {
            val bytes = AtomicFile(file).readFully()
            decodeBytes(bytes, maxSize)?.also { file.setLastModified(System.currentTimeMillis()) }
        }.getOrNull()
    }

    private fun writeDiskCache(context: Context, uri: String, bitmap: Bitmap) {
        runCatching {
            val file = diskCacheFile(context, uri)
            file.parentFile?.mkdirs()
            val atomic = AtomicFile(file)
            val output = atomic.startWrite()
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, output)) {
                    atomic.failWrite(output)
                    return
                }
                atomic.finishWrite(output)
            } catch (error: Exception) {
                atomic.failWrite(output)
                throw error
            }
            val dir = file.parentFile ?: return
            val files = dir.listFiles { item -> item.isFile && item.name.endsWith(".jpg") } ?: return
            if (files.size > MAX_DISK_COVERS) {
                files.sortedBy { it.lastModified() }.take(files.size - MAX_DISK_COVERS).forEach { runCatching { it.delete() } }
            }
        }
    }

    fun invalidate(trackUri: String?, albumUri: String?) {
        val base = baseKey(trackUri, albumUri) ?: return
        val prefixes = listOf(base, "t:$base", "hd:$base")
        synchronized(publicationLock) {
            if (revisions.size > 512) revisions.clear()
            val snapshotKeys = cache.snapshot().keys
            for (k in snapshotKeys) {
                if (prefixes.any { p -> k == p || k.startsWith("$p|s:") }) {
                    revisions[k] = (revisions[k] ?: 0L) + 1L
                    cache.remove(k)
                }
            }
            for (k in prefixes) {
                revisions[k] = (revisions[k] ?: 0L) + 1L
                cache.remove(k)
            }
            synchronized(misses) {
                prefixes.forEach { misses.remove(it) }
            }
        }
    }

    suspend fun load(
        context: Context,
        trackUri: String?,
        albumUri: String?,
        savedCoverUri: String? = null,
        preferFastAlbumArt: Boolean = false,
        highResCover: Boolean = false,
        xiaomiWatch: Boolean = false,
    ): Bitmap? {
        val targetSize = when {
            preferFastAlbumArt -> THUMB_SIZE
            highResCover -> COVER_SIZE
            xiaomiWatch -> XIAOMI_WATCH_COVER_SIZE
            else -> WATCH_COVER_SIZE
        }
        val cacheKey = key(trackUri, albumUri, preferFastAlbumArt, highResCover, savedCoverUri) ?: return null
        val startedRevision = synchronized(publicationLock) { revisions[cacheKey] ?: 0L }
        cached(trackUri, albumUri, preferFastAlbumArt, highResCover, savedCoverUri)?.let { return it }
        if (savedCoverUri == null && isRecentMiss(cacheKey)) return null
        val semaphore = if (preferFastAlbumArt) thumbDecoders else playerDecoders
        return semaphore.withPermit {
            withContext(Dispatchers.IO) {
                cached(trackUri, albumUri, preferFastAlbumArt, highResCover, savedCoverUri)?.let { return@withContext it }
                if (savedCoverUri == null && isRecentMiss(cacheKey)) return@withContext null

                fun decodeUri(uri: String, maxSize: Int): Bitmap? = runCatching {
                    if (uri.startsWith("https://") || uri.startsWith("http://")) {
                        val effectiveUrl = upgradeCoverUrl(uri, highRes = maxSize >= COVER_SIZE)
                        return@runCatching readDiskCache(context, effectiveUrl, maxSize)
                            ?: download(effectiveUrl, maxSize)?.also { writeDiskCache(context, effectiveUrl, it) }
                    }
                    val parsed = Uri.parse(uri)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, decodeOptions(bounds, maxSize)) }
                        ?.let { bounded(it, maxSize) }
                }.getOrNull()

                fun decodeEmbedded(maxSize: Int): Bitmap? = trackUri?.let { uri ->
                    val parsed = Uri.parse(uri)
                    val retriever = MediaMetadataRetriever()
                    val fromRetriever = try {
                        val direct = runCatching {
                            retriever.setDataSource(context, parsed)
                            retriever.embeddedPicture?.let { decodeBytes(it, maxSize) }
                        }.getOrNull()
                        if (direct != null) {
                            direct
                        } else if (uri.startsWith("content://")) {
                            runCatching {
                                context.contentResolver.openFileDescriptor(parsed, "r")?.use { pfd ->
                                    retriever.setDataSource(pfd.fileDescriptor)
                                    retriever.embeddedPicture?.let { decodeBytes(it, maxSize) }
                                }
                            }.getOrNull()
                        } else {
                            null
                        }
                    } finally {
                        runCatching { retriever.release() }
                    }
                    // Never fall back to ContentResolver.loadThumbnail() on audio URIs: Android MediaProvider
                    // returns shared folder/album_id cover art from OTHER songs when a file has no embedded cover!
                    fromRetriever
                }

                // Phone HD path: ALWAYS prefer saved 1024px HD cover or upgraded online HD art over blurry embedded MP3 ID3 art!
                val result: Bitmap? = if (highResCover && !preferFastAlbumArt) {
                    val hdSaved = savedCoverUri?.let { decodeUri(it, targetSize) }
                    if (hdSaved != null) {
                        hdSaved
                    } else {
                        val httpAlbum = albumUri?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                        val hdOnline = httpAlbum?.let { decodeUri(it, targetSize) }
                        hdOnline ?: decodeEmbedded(targetSize) ?: albumUri?.takeIf { trackUri == null || it.startsWith("file://") }?.let { decodeUri(it, targetSize) }
                    }
                } else {
                    // Watch / list thumbnail path: use saved cover, online URL, or track's own embedded/thumbnail art.
                    // Never fall back to MediaStore albumart/<albumId> when trackUri is known, because MediaStore
                    // groups unrelated local songs in the same folder under a shared albumId.
                    val directSaved = savedCoverUri?.let { decodeUri(it, targetSize) }
                    if (directSaved != null) {
                        directSaved
                    } else {
                        val httpAlbum = albumUri?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                        val onlineThumb = httpAlbum?.let { decodeUri(it, targetSize) }
                        onlineThumb ?: decodeEmbedded(targetSize) ?: albumUri?.takeIf {
                            trackUri == null || it.startsWith("file://") || it.startsWith("http")
                        }?.let { decodeUri(it, targetSize) }
                    }
                }
                synchronized(publicationLock) {
                    if (startedRevision == (revisions[cacheKey] ?: 0L)) {
                        if (result != null) {
                            cache.put(cacheKey, result)
                            if (xiaomiWatch) cache.trimToSize(6 * 1024 * 1024)
                            synchronized(misses) { misses.remove(cacheKey) }
                        } else {
                            synchronized(misses) { misses[cacheKey] = SystemClock.elapsedRealtime() + MISS_TTL_MS }
                        }
                    }
                    result
                }
            }
        }
    }

    private fun download(address: String, maxSize: Int = COVER_SIZE): Bitmap? {
        val secure = if (address.startsWith("http://")) "https://${address.removePrefix("http://")}" else address
        val connection = java.net.URL(secure).openConnection() as java.net.HttpURLConnection
        return try {
            connection.connectTimeout = 3500
            connection.readTimeout = 4000
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > 4_194_304) return null
                    output.write(buffer, 0, count)
                }
                val bytes = output.toByteArray()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || maxOf(bounds.outWidth, bounds.outHeight) > 8192) null
                else BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions(bounds, maxSize))?.let { bounded(it, maxSize) }
            }
        } finally { connection.disconnect() }
    }

    private fun decodeBytes(bytes: ByteArray, maxSize: Int = COVER_SIZE): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions(bounds, maxSize))?.let { bounded(it, maxSize) }
    }

    private fun decodeOptions(bounds: BitmapFactory.Options, maxSize: Int = COVER_SIZE) = BitmapFactory.Options().apply {
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSize * 2) sample *= 2
        inSampleSize = sample
        // Album art contains fine gradients and text; RGB_565 causes visible
        // banding after the same bitmap is sampled for the background.
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }

    private fun bounded(bitmap: Bitmap, maxSize: Int = COVER_SIZE): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSize) return bitmap
        val scale = maxSize.toFloat() / longest
        val resized = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1), true)
        if (resized !== bitmap) bitmap.recycle()
        return resized
    }
}
