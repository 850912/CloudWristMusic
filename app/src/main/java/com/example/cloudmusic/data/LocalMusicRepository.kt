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
        val appDownloads = runCatching { NetEaseDownloadRepository.getInstance(appContext).toLocalSongs() }.getOrDefault(emptyList())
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
        val downloadRepo = NetEaseDownloadRepository.getInstance(appContext)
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
        private val UNKNOWN_ARTIST_TOKENS = setOf(
            "", "未知歌手", "未知", "unknown", "<unknown>", "unknownartist", "群星", "variousartists", "various",
        )
        private val TRACK_NUM_PREFIX = Regex("""^\s*\d{1,3}\s*[._\-、]+\s*""")
        private val COPY_SUFFIX_REGEX = Regex("""\s*(?:[-_]?\s*副本|[-_]\s*copy(?:\s*\d+)?|\(\d+\)|（\d+）|\[\d+]|_\d+)$""", RegexOption.IGNORE_CASE)
        private val NOISE_PAREN_REGEX = Regex(
            """[（(\[【]\s*(?:flac|mp3|wav|aac|ogg|m4a|ape|dsd|hi[- ]?res|hq|sq|lossless|320k|128k|192k|256k|无损|极高|标准|杜比(?:全景声)?|全景声|空间音频|臻品(?:音质|母带)?|母带|高解析|高清|官方(?:版|音频|mv)?|official(?:\s*(?:audio|video|mv|lyric(?:s)?))?|audio|mv|video|lyric(?:s)?|single|album|ver(?:sion)?\.?|explicit|clean|remaster(?:ed)?(?:\s*\d{2,4})?|网易云|qq音乐|酷狗|酷我|下载|完整版|高音质|纯享版|\d{1,2}|副本)\s*[）)\]】]""",
            RegexOption.IGNORE_CASE,
        )
        private val VERSION_TAG_PATTERNS = listOf(
            "live" to Regex("""(?:\blive\b|现场|演唱会|音乐会)""", RegexOption.IGNORE_CASE),
            "inst" to Regex("""(?:\binstrumental\b|\bkaraoke\b|伴奏|纯音乐|消音|卡拉ok)""", RegexOption.IGNORE_CASE),
            "remix" to Regex("""(?:\bremix\b|\bdj\b|混音版|电音版|热播版)""", RegexOption.IGNORE_CASE),
            "cover" to Regex("""(?:\bcover\b|翻唱)""", RegexOption.IGNORE_CASE),
            "acoustic" to Regex("""(?:\bacoustic\b|不插电|木吉他版)""", RegexOption.IGNORE_CASE),
            "piano" to Regex("""(?:\bpiano\b|钢琴版)""", RegexOption.IGNORE_CASE),
        )
        private val NON_ALNUM_REGEX = Regex("""[\s\p{Punct}（）【】《》「」『』·•—–~～、，。！？：；“”‘’]+""")
        private val ARTIST_SPLIT_REGEX = Regex("""\s*(?:[/／、&,，;；]|\bfeat\.?\b|\bft\.?\b|\bwith\b)\s*""", RegexOption.IGNORE_CASE)
        private val DASH_SPLIT_REGEX = Regex("""\s+[-—–]\s+""")

        private fun isUnknownArtist(normArtist: String): Boolean =
            normArtist.isEmpty() || normArtist in UNKNOWN_ARTIST_TOKENS

        internal fun normalizePrimaryArtist(artist: String): String {
            val simplified = SongInfoMatch.simplify(artist).lowercase().trim()
            val primary = simplified.split(ARTIST_SPLIT_REGEX).firstOrNull().orEmpty()
                .substringBefore('(').substringBefore('（')
            val cleaned = primary.replace(NON_ALNUM_REGEX, "")
            return if (cleaned in UNKNOWN_ARTIST_TOKENS) "" else cleaned
        }

        private fun extractVersionFlags(text: String): Set<String> {
            val s = SongInfoMatch.simplify(text)
            val flags = HashSet<String>()
            for ((tag, regex) in VERSION_TAG_PATTERNS) {
                if (regex.containsMatchIn(s)) flags += tag
            }
            return flags
        }

        internal fun normalizeCoreTitle(title: String, artist: String = ""): String {
            var s = SongInfoMatch.simplify(title).lowercase().trim()
            s = s.replace(Regex("""\.(?:mp3|flac|m4a|wav|aac|ogg|opus|wma)$""", RegexOption.IGNORE_CASE), "")
            s = s.replace(TRACK_NUM_PREFIX, "")
            // Strip repeated trailing copy suffixes & non-musical audio/quality/source tags
            var prev: String
            do {
                prev = s
                s = s.replace(COPY_SUFFIX_REGEX, "").trim()
                s = s.replace(NOISE_PAREN_REGEX, " ").trim()
            } while (s != prev && s.isNotBlank())
            // If filename-derived title contains "Artist - Title" or "Title - Artist", strip the artist half
            val normArt = normalizePrimaryArtist(artist)
            if (s.contains(" - ") || s.contains(" — ") || s.contains(" – ")) {
                val parts = s.split(DASH_SPLIT_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size == 2) {
                    val p0 = parts[0].replace(NON_ALNUM_REGEX, "")
                    val p1 = parts[1].replace(NON_ALNUM_REGEX, "")
                    if (normArt.isNotEmpty()) {
                        s = when {
                            p0 == normArt -> parts[1]
                            p1 == normArt -> parts[0]
                            else -> s
                        }
                    } else {
                        // When artist tag is missing, keep the second part of "Artist - Title"
                        s = parts[1]
                    }
                }
            }
            return s.replace(NON_ALNUM_REGEX, "")
        }

        private fun bigramDice(a: String, b: String): Double {
            if (a == b) return 1.0
            if (a.length < 2 || b.length < 2) return 0.0
            val ba = HashMap<String, Int>()
            for (i in 0 until a.length - 1) {
                val g = a.substring(i, i + 2)
                ba[g] = (ba[g] ?: 0) + 1
            }
            var inter = 0
            for (i in 0 until b.length - 1) {
                val g = b.substring(i, i + 2)
                val cnt = ba[g] ?: 0
                if (cnt > 0) {
                    inter++
                    ba[g] = cnt - 1
                }
            }
            return (2.0 * inter) / ((a.length - 1) + (b.length - 1))
        }

        fun duplicateKey(song: Song): String {
            val t = normalizeCoreTitle(song.title, song.artist)
            val a = normalizePrimaryArtist(song.artist)
            return "$t|$a"
        }

        private fun areLikelyDuplicates(
            aTitle: String,
            aArtist: String,
            aFlags: Set<String>,
            aDurMs: Long,
            bTitle: String,
            bArtist: String,
            bFlags: Set<String>,
            bDurMs: Long,
        ): Boolean {
            // Never merge distinct musical versions (e.g. studio vs Live / Instrumental / Remix / Cover)
            if (aFlags != bFlags) return false
            val bothValidDur = aDurMs >= 20_000L && bDurMs >= 20_000L
            val durDiffMs = if (bothValidDur) kotlin.math.abs(aDurMs - bDurMs) else Long.MAX_VALUE
            val artistMatch = aArtist.isNotEmpty() && bArtist.isNotEmpty() &&
                (aArtist == bArtist || aArtist.contains(bArtist) || bArtist.contains(aArtist))
            val oneArtistUnknown = isUnknownArtist(aArtist) || isUnknownArtist(bArtist)

            // Rule 1: Exact core title match with same artist (or missing artist + matching/unknown duration)
            if (aTitle.isNotEmpty() && aTitle == bTitle) {
                if (artistMatch) return true
                if (oneArtistUnknown && (!bothValidDur || durDiffMs <= 3_500L)) return true
            }
            // Rule 2: Different filenames / slightly different titles with nearly identical duration
            if (bothValidDur && durDiffMs <= 1_500L && (artistMatch || (oneArtistUnknown && aTitle.isNotEmpty() && bTitle.isNotEmpty()))) {
                val minLen = minOf(aTitle.length, bTitle.length)
                if (minLen >= 2 && (aTitle.contains(bTitle) || bTitle.contains(aTitle))) return true
                if (minLen >= 3 && bigramDice(aTitle, bTitle) >= 0.65) return true
                // Same artist + exact same duration within 500ms + shared prefix/char overlap (e.g., translated/renamed file)
                if (artistMatch && durDiffMs <= 500L && aTitle.isNotEmpty() && bTitle.isNotEmpty()) {
                    val dice = bigramDice(aTitle, bTitle)
                    if (dice >= 0.35) return true
                }
            }
            return false
        }

        /**
         * Returns redundant duplicate Song entries grouped by smart normalized title, artist,
         * version tags and audio duration (Union-Find clustering), always preserving the single
         * best copy (preferring NETEASE_DOWNLOAD > LOCAL > WATCH_NETEASE, tagged artist, longer duration).
         */
        fun findDuplicateSongs(songs: List<Song>): List<Song> {
            val n = songs.size
            if (n <= 1) return emptyList()

            val coreTitles = Array(n) { normalizeCoreTitle(songs[it].title, songs[it].artist) }
            val primaryArtists = Array(n) { normalizePrimaryArtist(songs[it].artist) }
            val versionFlags = Array(n) { extractVersionFlags(songs[it].title) }
            val durations = LongArray(n) { songs[it].durationMs }

            val parent = IntArray(n) { it }
            fun find(x: Int): Int {
                var r = x
                while (parent[r] != r) r = parent[r]
                var cur = x
                while (parent[cur] != r) {
                    val next = parent[cur]
                    parent[cur] = r
                    cur = next
                }
                return r
            }
            fun union(x: Int, y: Int) {
                val rx = find(x)
                val ry = find(y)
                if (rx != ry) parent[ry] = rx
            }

            // Fast pass: group by exact coreTitle first (O(n))
            val byTitle = HashMap<String, MutableList<Int>>()
            for (i in 0 until n) {
                val ct = coreTitles[i]
                if (ct.isNotEmpty()) byTitle.getOrPut(ct) { mutableListOf() }.add(i)
            }
            for (indices in byTitle.values) {
                if (indices.size <= 1) continue
                for (a in 0 until indices.size) {
                    val i = indices[a]
                    for (b in a + 1 until indices.size) {
                        val j = indices[b]
                        if (areLikelyDuplicates(
                                coreTitles[i], primaryArtists[i], versionFlags[i], durations[i],
                                coreTitles[j], primaryArtists[j], versionFlags[j], durations[j],
                            )
                        ) {
                            union(i, j)
                        }
                    }
                }
            }

            // Duration-bucket pass: catches same song with completely different filenames/titles (O(n log n))
            val validDurIdx = (0 until n).filter { durations[it] >= 20_000L }.sortedBy { durations[it] }
            for (p in validDurIdx.indices) {
                val i = validDurIdx[p]
                for (q in p + 1 until validDurIdx.size) {
                    val j = validDurIdx[q]
                    if (durations[j] - durations[i] > 1_500L) break
                    if (find(i) == find(j)) continue
                    if (areLikelyDuplicates(
                            coreTitles[i], primaryArtists[i], versionFlags[i], durations[i],
                            coreTitles[j], primaryArtists[j], versionFlags[j], durations[j],
                        )
                    ) {
                        union(i, j)
                    }
                }
            }

            val clusters = HashMap<Int, MutableList<Song>>()
            for (i in 0 until n) {
                clusters.getOrPut(find(i)) { mutableListOf() }.add(songs[i])
            }
            val duplicates = mutableListOf<Song>()
            for (list in clusters.values) {
                if (list.size <= 1) continue
                val sorted = list.sortedWith(
                    compareByDescending<Song> {
                        when (it.origin) {
                            SongOrigin.NETEASE_DOWNLOAD -> 3
                            SongOrigin.LOCAL -> 2
                            SongOrigin.WATCH_NETEASE -> 1
                        }
                    }.thenByDescending { normalizePrimaryArtist(it.artist).isNotEmpty() }
                        .thenByDescending { it.durationMs }
                        .thenBy { it.title.length },
                )
                duplicates += sorted.drop(1)
            }
            return duplicates
        }
    }
}
