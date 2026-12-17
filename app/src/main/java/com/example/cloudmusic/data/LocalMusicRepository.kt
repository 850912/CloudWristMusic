package com.cloudwrist.music.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class DeleteSongsResult(
    val deletedCount: Int = 0,
    val pendingMediaStoreUris: List<Uri> = emptyList(),
    val suppressedCount: Int = 0,
)

enum class SongOrigin(val badge: String?) {
    LOCAL(null),
    NETEASE_DOWNLOAD("已下载"),
    WATCH_NETEASE("网易云"),
}

@androidx.compose.runtime.Immutable
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val contentUri: String,
    val artworkUri: String?,
    val sourceTitle: String = title,
    val sourceArtist: String = artist,
    val sourceAlbum: String = album,
    val cloudId: Long? = null,
    val origin: SongOrigin = SongOrigin.LOCAL,
    val filePath: String? = null,
) {
    // Body property is recomputed for copies, including changes to file identity.
    internal val informationKey: String by lazy { SongInfoMatch.computeKey(this) }
}

internal object NetEaseLocalFileHelper {
    private val AUDIO_EXTENSIONS = setOf("mp3", "flac", "m4a", "aac", "ogg", "wav", "opus")
    private val CACHE_EXTENSIONS = setOf("uc", "uc!")
    private const val NETEASE_UC_XOR = 0xA3

    fun isAudioFileName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in AUDIO_EXTENSIONS
    }

    fun isNetEaseCacheFileName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".uc") || lower.endsWith(".uc!")
    }

    fun isNetEasePath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val lower = path.lowercase()
        return "netease" in lower || "cloudmusic" in lower
    }

    fun parseCloudIdFromFilename(fileName: String): Long? {
        val base = fileName.substringBeforeLast('.')
        val head = base.substringBefore('-')
        return if (head.length >= 5 && head.all(Char::isDigit)) head.toLongOrNull() else null
    }

    fun parseTitleAndArtistFromFilename(fileName: String): Pair<String, String> {
        val stem = fileName.substringBeforeLast('.').trim()
        val separators = listOf(" - ", " – ", " — ")
        for (sep in separators) {
            val idx = stem.indexOf(sep)
            if (idx > 0 && idx + sep.length < stem.length) {
                val left = stem.substring(0, idx).trim()
                val right = stem.substring(idx + sep.length).trim()
                if (left.isNotEmpty() && right.isNotEmpty()) {
                    // NetEase downloads commonly use "Artist - Title.mp3"
                    return right to left
                }
            }
        }
        return stem.ifBlank { "未知曲目" } to "未知音乐人"
    }

    fun decodeUcCacheFile(source: File, cacheDir: File): File? {
        if (!source.isFile || source.length() < 8_192L) return null
        val decodedDir = File(cacheDir, "netease_uc_decoded")
        decodedDir.mkdirs()
        val key = "${source.nameWithoutExtension}_${source.length()}"
        val outFile = File(decodedDir, "$key.mp3")
        if (outFile.isFile && outFile.length() == source.length()) return outFile
        return runCatching {
            val temp = File(decodedDir, "$key.tmp")
            FileInputStream(source).use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(16_384)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        for (i in 0 until read) {
                            buffer[i] = (buffer[i].toInt() xor NETEASE_UC_XOR).toByte()
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            if (outFile.exists()) outFile.delete()
            if (!temp.renameTo(outFile)) {
                temp.copyTo(outFile, overwrite = true)
                temp.delete()
            }
            outFile
        }.getOrNull()
    }

    fun stableFileSongId(canonicalPath: String): Long {
        var hash = 1125899906842597L
        for (ch in canonicalPath) {
            hash = 31L * hash + ch.code
        }
        val positive = hash and 0x3FFF_FFFF_FFFF_FFFFL
        return -(2_000_000_000L + (positive % 900_000_000L))
    }
}

class LocalMusicRepository(private val context: Context) {
    private val appContext = context.applicationContext

    suspend fun loadSongs(): List<Song> = withContext(Dispatchers.IO) {
        val result = mutableListOf<Song>()
        val seenPaths = HashSet<String>()
        val seenCloudIds = HashSet<Long>()

        // 1. App's own downloads (highest priority so offline downloads are always playable & tagged).
        val appDownloads = runCatching { NetEaseDownloadRepository(appContext).toLocalSongs() }.getOrDefault(emptyList())
        val appDownloadKeys = HashSet<String>(appDownloads.size)
        for (song in appDownloads) {
            result += song
            song.cloudId?.let(seenCloudIds::add)
            appDownloadKeys += duplicateKey(song)
            Uri.parse(song.contentUri).path?.let { runCatching { File(it).canonicalPath }.getOrNull() }?.let(seenPaths::add)
        }

        // 2. MediaStore audio (skip mirrored copies exported into Music/CloudWristMusic that already exist in appDownloads).
        val mediaStoreSongs = queryMediaStore(seenPaths).filterNot { song ->
            val pathLower = song.filePath.orEmpty().lowercase()
            "cloudwristmusic" in pathLower && duplicateKey(song) in appDownloadKeys
        }
        result += mediaStoreSongs

        // 3. Direct filesystem scan of watch NetEase Cloud Music download & cache directories.
        val watchNetEaseSongs = scanWatchNetEaseDirectories(seenPaths, seenCloudIds)
        result += watchNetEaseSongs

        val suppressed = suppressedUris()
        if (suppressed.isEmpty()) result else result.filterNot { it.contentUri in suppressed }
    }

    suspend fun loadWatchNetEaseSongs(): List<Song> = withContext(Dispatchers.IO) {
        val seenPaths = HashSet<String>()
        val seenCloudIds = HashSet<Long>()
        val mediaWatch = queryMediaStore(seenPaths).filter { it.origin == SongOrigin.WATCH_NETEASE }
        mediaWatch.forEach { it.cloudId?.let(seenCloudIds::add) }
        val dirWatch = scanWatchNetEaseDirectories(seenPaths, seenCloudIds)
        mediaWatch + dirWatch
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStore(seenPaths: MutableSet<String>): List<Song> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val baseProjection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            baseProjection += MediaStore.Audio.Media.RELATIVE_PATH
        }
        val projection = baseProjection.toTypedArray()
        val expandedSelection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR " +
                "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE '%netease%' OR " +
                "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE '%cloudmusic%' OR " +
                "${MediaStore.Audio.Media.DATA} LIKE '%netease%' OR " +
                "${MediaStore.Audio.Media.DATA} LIKE '%cloudmusic%')"
        } else {
            "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR " +
                "${MediaStore.Audio.Media.DATA} LIKE '%netease%' OR " +
                "${MediaStore.Audio.Media.DATA} LIKE '%cloudmusic%')"
        }
        val cursor = runCatching {
            appContext.contentResolver.query(
                collection,
                projection,
                expandedSelection,
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )
        }.getOrNull() ?: appContext.contentResolver.query(
            collection,
            projection.copyOfRange(0, 6),
            null,
            null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        ) ?: return emptyList()

        val result = mutableListOf<Song>()
        cursor.use { c ->
            val idColumn = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleColumn = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistColumn = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumColumn = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationColumn = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val albumIdColumn = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val dataColumn = c.getColumnIndex(MediaStore.Audio.Media.DATA)
            val displayNameColumn = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val relPathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1

            while (c.moveToNext()) {
                val id = c.getLong(idColumn)
                val rawDuration = c.getLong(durationColumn)
                val filePath = if (dataColumn >= 0) c.getString(dataColumn) else null
                val displayName = if (displayNameColumn >= 0) c.getString(displayNameColumn).orEmpty() else ""
                val relPath = if (relPathColumn >= 0) c.getString(relPathColumn).orEmpty() else ""
                val isNetEaseFile = NetEaseLocalFileHelper.isNetEasePath(filePath) ||
                    NetEaseLocalFileHelper.isNetEasePath(relPath)

                // Do NOT drop NetEase App downloads whose MediaStore DURATION wasn't indexed yet (duration == 0)
                if (rawDuration <= 0L && !isNetEaseFile) continue
                val canonical = filePath?.let { runCatching { File(it).canonicalPath }.getOrNull() }
                if (canonical != null && !seenPaths.add(canonical)) continue

                val fileName = displayName.ifBlank { filePath?.let { File(it).name }.orEmpty() }
                val (parsedTitle, parsedArtist) = if (fileName.isNotBlank()) {
                    NetEaseLocalFileHelper.parseTitleAndArtistFromFilename(fileName)
                } else "未知曲目" to "未知音乐人"
                val rawTitle = c.getString(titleColumn).orEmpty().trim()
                val rawArtist = c.getString(artistColumn).orEmpty().trim()
                val finalTitle = if (rawTitle.isBlank() || rawTitle.equals("<unknown>", true)) parsedTitle else rawTitle
                val finalArtist = if (rawArtist.isBlank() || rawArtist.equals("<unknown>", true)) parsedArtist else rawArtist
                val cloudId = fileName.takeIf { it.isNotBlank() }?.let(NetEaseLocalFileHelper::parseCloudIdFromFilename)
                result += Song(
                    id = id,
                    title = finalTitle,
                    artist = finalArtist,
                    album = c.getString(albumColumn).orEmpty().ifBlank { if (isNetEaseFile) "网易云本地" else "本地音乐" },
                    durationMs = rawDuration.coerceAtLeast(1_000L),
                    contentUri = ContentUris.withAppendedId(collection, id).toString(),
                    artworkUri = c.getLong(albumIdColumn).takeIf { it > 0L }?.let {
                        ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            it,
                        ).toString()
                    },
                    cloudId = cloudId,
                    origin = if (isNetEaseFile) SongOrigin.WATCH_NETEASE else SongOrigin.LOCAL,
                    filePath = filePath,
                )
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun scanWatchNetEaseDirectories(
        seenPaths: MutableSet<String>,
        seenCloudIds: MutableSet<Long>,
    ): List<Song> {
        val root = runCatching { Environment.getExternalStorageDirectory() }.getOrNull() ?: return emptyList()
        if (!root.exists() || !root.canRead()) return emptyList()

        val candidateDirs = listOf(
            "netease/cloudmusic/Music",
            "netease/cloudmusic/Music1",
            "netease/cloudmusic/Download",
            "netease/cloudmusic/Cache/Cache",
            "netease/cloudmusic/Cache/Music1",
            "netease/cloudmusic/Cache",
            "Music/netease/cloudmusic/Music",
            "Music/netease/cloudmusic/Music1",
            "Music/netease",
            "Music/CloudMusic",
            "Music/CloudWristMusic",
            "Download/netease/cloudmusic/Music",
            "Download/netease",
            "Download/CloudMusic",
            "Android/data/com.netease.cloudmusic/files/netease/cloudmusic/Music1",
            "Android/data/com.netease.cloudmusic/cache/Music1",
            "CloudMusic",
            "CloudMusic/Music",
            "CloudMusic/Download",
            "Android/data/com.netease.cloudmusic.watch/files/Download",
            "Android/data/com.netease.cloudmusic.watch/files/Music",
            "Android/data/com.netease.cloudmusic.watch/files/netease/cloudmusic/Music",
            "Android/data/com.netease.cloudmusic.watch/files/cache",
            "Android/data/com.netease.cloudmusic.iot/files/Download",
            "Android/data/com.netease.cloudmusic.iot/files/Music",
            "Android/data/com.netease.cloudmusic.iot/files/cache",
            "Android/data/com.netease.cloudmusic.wear/files/Download",
            "Android/data/com.netease.cloudmusic.wear/files/Music",
            "Android/data/com.netease.cloudmusic.wear/files/cache",
            "Android/data/com.netease.cloudmusic.lite/files/Download",
            "Android/data/com.netease.cloudmusic.lite/files/Music",
            "Android/data/com.netease.cloudmusic/files/netease/cloudmusic/Music",
            "Android/data/com.netease.cloudmusic/files/Download",
        ).map { File(root, it) }.filter { it.isDirectory && it.canRead() }

        if (candidateDirs.isEmpty()) return emptyList()

        val found = mutableListOf<Song>()
        val discoveredFiles = mutableListOf<File>()
        for (dir in candidateDirs) {
            collectAudioFiles(dir, maxDepth = 3, out = discoveredFiles)
        }
        discoveredFiles.sortByDescending { it.lastModified() }

        for (file in discoveredFiles) {
            if (file.length() < 8_192L) continue
            val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            if (!seenPaths.add(canonical)) continue

            val playableFile = if (NetEaseLocalFileHelper.isNetEaseCacheFileName(file.name)) {
                NetEaseLocalFileHelper.decodeUcCacheFile(file, appContext.cacheDir) ?: continue
            } else {
                file
            }

            val cloudId = NetEaseLocalFileHelper.parseCloudIdFromFilename(file.name)
            if (cloudId != null && !seenCloudIds.add(cloudId)) continue

            val song = extractFileSong(playableFile, file.name, cloudId) ?: continue
            found += song
        }
        return found
    }

    private fun collectAudioFiles(dir: File, maxDepth: Int, out: MutableList<File>) {
        if (maxDepth < 0) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (child.isDirectory) {
                if (maxDepth > 0 && !child.name.startsWith(".")) {
                    collectAudioFiles(child, maxDepth - 1, out)
                }
            } else if (child.isFile && (NetEaseLocalFileHelper.isAudioFileName(child.name) || NetEaseLocalFileHelper.isNetEaseCacheFileName(child.name))) {
                out += child
            }
        }
    }

    private fun extractFileSong(playableFile: File, displayFileName: String, cloudId: Long?): Song? {
        val (fallbackTitle, fallbackArtist) = NetEaseLocalFileHelper.parseTitleAndArtistFromFilename(displayFileName)
        var title = fallbackTitle
        var artist = fallbackArtist
        var album = "手表网易云"
        var durationMs = 0L

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(playableFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { album = it }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            // Keep filename-derived fallback metadata if retriever cannot read tags.
        } finally {
            runCatching { retriever.release() }
        }

        if (durationMs <= 0L) durationMs = 1_000L
        val canonical = runCatching { playableFile.canonicalPath }.getOrDefault(playableFile.absolutePath)
        return Song(
            id = NetEaseLocalFileHelper.stableFileSongId(canonical),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            contentUri = Uri.fromFile(playableFile).toString(),
            artworkUri = null,
            cloudId = cloudId,
            origin = SongOrigin.WATCH_NETEASE,
        )
    }

    private val dedupPrefs by lazy {
        appContext.getSharedPreferences("cloudwrist_dedup_prefs", Context.MODE_PRIVATE)
    }

    private fun suppressedUris(): Set<String> =
        dedupPrefs.getStringSet("suppressed_uris", emptySet()).orEmpty()

    private fun addSuppressedUris(uris: Collection<String>) {
        if (uris.isEmpty()) return
        val next = suppressedUris().toMutableSet().apply { addAll(uris) }
        dedupPrefs.edit().putStringSet("suppressed_uris", next).apply()
    }

    suspend fun deleteSongs(targets: List<Song>): DeleteSongsResult = withContext(Dispatchers.IO) {
        if (targets.isEmpty()) return@withContext DeleteSongsResult()
        val downloadRepo = NetEaseDownloadRepository(appContext)
        val indexedByPath = downloadRepo.tracks.value.associateBy { it.filePath }
        var deleted = 0
        var suppressed = 0
        val pendingUris = mutableListOf<Uri>()
        val toSuppress = mutableListOf<String>()

        for (song in targets) {
            var removed = false
            // 1. Remove from app's download index & private file if present
            val byPath = song.filePath?.let { indexedByPath[it] }
            if (byPath != null) {
                downloadRepo.deleteDownload(byPath.id)
                removed = true
            } else if (song.cloudId != null && song.origin == SongOrigin.NETEASE_DOWNLOAD) {
                downloadRepo.deleteDownload(song.cloudId)
                removed = true
            }

            // 2. Delete MediaStore entry if content:// URI (on Android 11+ Scoped Storage, queue for createDeleteRequest if blocked)
            var needsSystemConfirm = false
            if (!removed && song.contentUri.startsWith("content://")) {
                val uri = Uri.parse(song.contentUri)
                val rows = runCatching {
                    appContext.contentResolver.delete(uri, null, null)
                }.getOrElse { err ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ||
                        err is android.app.RecoverableSecurityException ||
                        err is SecurityException
                    ) {
                        needsSystemConfirm = true
                    }
                    0
                }
                if (rows > 0) {
                    removed = true
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    needsSystemConfirm = true
                }
                if (needsSystemConfirm) {
                    pendingUris += uri
                }
            }

            // 3. Delete backing file if still present on disk
            if (!removed && !needsSystemConfirm) {
                val rawPath = song.filePath ?: Uri.parse(song.contentUri).takeIf { it.scheme == "file" }?.path
                if (!rawPath.isNullOrBlank()) {
                    val f = File(rawPath)
                    if (f.isFile && runCatching { f.delete() }.getOrDefault(false)) {
                        removed = true
                    }
                }
            }

            if (removed) {
                deleted++
            } else if (!needsSystemConfirm) {
                // Read-only external file (e.g., another app's cache without MediaStore URI): suppress from library cleanly
                toSuppress += song.contentUri
                suppressed++
            }
        }
        if (toSuppress.isNotEmpty()) addSuppressedUris(toSuppress)
        DeleteSongsResult(
            deletedCount = deleted,
            pendingMediaStoreUris = pendingUris,
            suppressedCount = suppressed,
        )
    }

    companion object {
        fun duplicateKey(song: Song): String {
            val t = song.title.lowercase().replace(Regex("[\\s\\p{Punct}（）【】《》·—]+"), "")
            val a = song.artist.lowercase().substringBefore('/').substringBefore('(').replace(Regex("[\\s\\p{Punct}]+"), "")
            return "$t|$a"
        }

        /**
         * Returns redundant duplicate Song entries grouped by normalized (title, artist),
         * always preserving the single best copy (preferring NETEASE_DOWNLOAD > LOCAL > WATCH_NETEASE, then longer duration).
         */
        fun findDuplicateSongs(songs: List<Song>): List<Song> {
            val grouped = songs.groupBy(::duplicateKey)
            val duplicates = mutableListOf<Song>()
            for ((key, list) in grouped) {
                if (key == "|" || list.size <= 1) continue
                val sorted = list.sortedWith(
                    compareByDescending<Song> {
                        when (it.origin) {
                            SongOrigin.NETEASE_DOWNLOAD -> 3
                            SongOrigin.LOCAL -> 2
                            SongOrigin.WATCH_NETEASE -> 1
                        }
                    }.thenByDescending { it.durationMs },
                )
                duplicates += sorted.drop(1)
            }
            return duplicates
        }
    }
}
