package com.cloudwrist.music.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("song_info_prefs", Context.MODE_PRIVATE)
    private val directory = File(appContext.filesDir, "song_info")
    private val catalogFile = AtomicFile(File(directory, "catalog.json"))
    private val lock = Mutex()
    private val mutableCatalog = MutableStateFlow(SongInfoCatalog())
    val catalog = mutableCatalog.asStateFlow()

    fun isEmbedToAudioEnabled(): Boolean = prefs.getBoolean("embed_to_audio_file", true)

    fun setEmbedToAudioEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("embed_to_audio_file", enabled).apply()
    }

    suspend fun embedSongInfo(
        song: Song,
        info: SongInfo,
        lyricsText: String? = null,
    ): EmbedResult = withContext(Dispatchers.IO) {
        val coverBytes = info.coverFile.takeIf { it.isNotBlank() }
            ?.let { File(directory, it) }
            ?.takeIf { it.isFile && it.length() in 1L..(4 * 1024 * 1024L) }
            ?.let { runCatching { it.readBytes() }.getOrNull() }
        AudioTagEmbedder.embedIntoSong(
            context = appContext,
            song = song,
            payload = EmbedMetadataPayload(
                title = info.title.takeIf { it.isNotBlank() },
                artist = info.artist.takeIf { it.isNotBlank() },
                album = info.album.takeIf { it.isNotBlank() },
                coverJpeg = coverBytes,
                lyricsText = lyricsText?.takeIf { it.isNotBlank() },
            ),
        )
    }

    suspend fun embedAllSaved(
        songs: List<Song>,
        lyricsRepository: LyricsRepository? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        load()
        val entries = lock.withLock { mutableCatalog.value.entries }
        val targets = songs.mapNotNull { song ->
            val info = entries[SongInfoMatch.key(song)] ?: return@mapNotNull null
            song to info
        }
        var embedded = 0
        for ((idx, pair) in targets.withIndex()) {
            coroutineContext.ensureActive()
            val (song, info) = pair
            val lyricText = lyricsRepository?.saved(
                title = info.title.ifBlank { song.title },
                artist = info.artist.ifBlank { song.artist },
                duration = song.durationMs,
                album = info.album.ifBlank { song.album },
                id = info.cloudId.takeIf { it > 0L } ?: song.cloudId,
            )?.let { it.wordSyncedText.ifBlank { it.text } }
            if (embedSongInfo(song, info, lyricText) == EmbedResult.EMBEDDED) {
                embedded++
            }
            onProgress(idx + 1, targets.size)
        }
        embedded to targets.size
    }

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
                    key to SongInfo(
                        key, record.getString("trackUri"), record.getString("title"), record.getString("artist"),
                        record.optString("album"), record.optLong("cloudId"), cover, record.optLong("savedAt"),
                        record.optString("source", "网易云音乐"),
                    )
                }.getOrNull()
            }.toMap()
            val exclusions = saved?.optJSONArray("excluded") ?: JSONArray()
            mutableCatalog.value = SongInfoCatalog(
                entries,
                (0 until exclusions.length()).map { exclusions.optString(it) }.toSet(),
                true,
            )
        }
    }

    fun decorate(song: Song, info: SongInfo? = mutableCatalog.value.entries[SongInfoMatch.key(song)]): Song =
        if (info == null && song.cloudId == null && song.title == song.sourceTitle && song.artist == song.sourceArtist && song.album == song.sourceAlbum) song
        else if (info == null) song.copy(title = song.sourceTitle, artist = song.sourceArtist, album = song.sourceAlbum, cloudId = null)
        else song.copy(title = info.title, artist = info.artist, album = info.album, cloudId = info.cloudId.takeIf { it > 0 })

    fun coverUri(info: SongInfo?): String? = info?.coverFile?.takeIf { it.isNotEmpty() }
        ?.let { android.net.Uri.fromFile(File(directory, it)).toString() }

    /**
     * Multi-source concurrent candidate search (MusicTag style):
     * NetEase Cloud + QQ Music + Kugou + Apple Music (iTunes), ranked by similarity.
     * Supports messy filenames like "歌曲名+歌手" or "歌手 - 歌曲名" even when artist tag is blank.
     */
    suspend fun searchCandidates(
        song: Song,
        customQuery: String? = null,
        limitPerSource: Int = 10,
    ): List<SongCandidate> = withContext(Dispatchers.IO) {
        val rawQuery = if (!customQuery.isNullOrBlank()) {
            customQuery.trim()
        } else {
            val (parsedTitle, parsedArtist) = TitleArtistParser.split(song.sourceTitle, song.sourceArtist)
            listOf(parsedTitle, parsedArtist).filter { it.isNotBlank() }.joinToString(" ")
        }
        if (rawQuery.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(rawQuery, "UTF-8")

        val all = coroutineScope {
            val cloudJob = async { withTimeoutOrNull(4_000L) { searchCloud(encoded, limitPerSource) }.orEmpty() }
            val qqJob = async { withTimeoutOrNull(4_000L) { searchQq(encoded, limitPerSource) }.orEmpty() }
            val kugouJob = async { withTimeoutOrNull(4_000L) { searchKugou(encoded, limitPerSource) }.orEmpty() }
            val appleJob = async { withTimeoutOrNull(4_200L) { searchAppleMusic(encoded, limitPerSource) }.orEmpty() }
            listOf(cloudJob, qqJob, kugouJob, appleJob).awaitAll().flatten()
        }
        SongInfoMatch.rank(song, all, customQuery).take(20)
    }

    /**
     * Applies a user-chosen [SongCandidate] with selective field toggles (just like MusicTag).
     * Unchecked fields keep the song's existing saved value or original tag.
     */
    suspend fun applyCandidate(
        song: Song,
        candidate: SongCandidate,
        applyTitle: Boolean = true,
        applyArtist: Boolean = true,
        applyAlbum: Boolean = true,
        applyCover: Boolean = true,
    ): SongInfo? = withContext(Dispatchers.IO) {
        load()
        val key = SongInfoMatch.key(song)
        val existing = lock.withLock { mutableCatalog.value.entries[key] }

        val resolvedTitle = if (applyTitle && candidate.title.isNotBlank()) {
            SongInfoMatch.simplify(candidate.title.trim())
        } else {
            existing?.title?.ifBlank { song.sourceTitle } ?: song.sourceTitle
        }
        val resolvedArtist = if (applyArtist && candidate.artists.isNotEmpty()) {
            SongInfoMatch.simplify(candidate.artists.filter { it.isNotBlank() }.joinToString(" / "))
        } else {
            existing?.artist?.ifBlank { song.sourceArtist } ?: song.sourceArtist
        }
        val resolvedAlbum = if (applyAlbum && candidate.album.isNotBlank()) {
            SongInfoMatch.simplify(candidate.album.trim())
        } else {
            existing?.album?.ifBlank { song.sourceAlbum } ?: song.sourceAlbum
        }

        val resolvedCoverUrl = candidate.coverUrl.ifBlank {
            if (candidate.source == "网易云音乐" && candidate.id > 0L) {
                runCatching {
                    requestJson("https://music.163.com/api/song/detail/?id=${candidate.id}&ids=%5B${candidate.id}%5D")
                        .optJSONArray("songs")?.optJSONObject(0)?.let(::readCloudCandidate)?.coverUrl
                }.getOrNull().orEmpty()
            } else ""
        }

        val coverName = if (applyCover && resolvedCoverUrl.isNotBlank()) {
            if (saveCover(key, candidate.id.coerceAtLeast(1L), resolvedCoverUrl)) "$key-${candidate.id.coerceAtLeast(1L)}.jpg"
            else existing?.coverFile.orEmpty()
        } else {
            existing?.coverFile.orEmpty()
        }

        val info = SongInfo(
            key = key,
            trackUri = song.contentUri,
            title = resolvedTitle,
            artist = resolvedArtist,
            album = resolvedAlbum,
            cloudId = if (candidate.source == "网易云音乐") candidate.id else (existing?.cloudId ?: 0L),
            coverFile = coverName,
            savedAt = System.currentTimeMillis(),
            source = candidate.source,
        )
        lock.withLock {
            val current = mutableCatalog.value
            val next = current.copy(entries = current.entries + (key to info), excluded = current.excluded - key)
            persist(next)
            ArtworkRepository.invalidate(song.contentUri, song.artworkUri)
            mutableCatalog.value = next
            current.entries[key]?.coverFile?.takeIf { it.isNotEmpty() && it != coverName }?.let {
                AtomicFile(File(directory, it)).delete()
            }
        }
        if (isEmbedToAudioEnabled()) {
            runCatching { embedSongInfo(song, info) }
        }
        info
    }

    suspend fun fetch(song: Song, skipExisting: Boolean, automatic: Boolean = false): InfoFetchResult = withContext(Dispatchers.IO) {
        load()
        val key = SongInfoMatch.key(song)
        val shouldSkip = lock.withLock {
            val current = mutableCatalog.value
            (skipExisting && current.entries.containsKey(key)) || (automatic && key in current.excluded)
        }
        if (shouldSkip) return@withContext InfoFetchResult.SKIPPED
        try {
            val candidate = find(song) ?: return@withContext InfoFetchResult.NO_MATCH
            coroutineContext.ensureActive()
            val saved = applyCandidate(song, candidate, applyTitle = true, applyArtist = true, applyAlbum = true, applyCover = true)
            if (saved != null) InfoFetchResult.SAVED else InfoFetchResult.FAILED
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            InfoFetchResult.FAILED
        } catch (_: org.json.JSONException) {
            InfoFetchResult.FAILED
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

    /**
     * Multi-threaded force refresh of all local library covers & metadata.
     */
    suspend fun forceRefreshAllCovers(
        localSongs: List<Song> = emptyList(),
        priorityTrackUri: String? = null,
        concurrency: Int = 4,
    ): Int = withContext(Dispatchers.IO) {
        load()
        val seenKeys = HashSet<String>()
        val queue = ArrayList<Song>()

        if (!priorityTrackUri.isNullOrBlank()) {
            localSongs.firstOrNull { it.contentUri == priorityTrackUri }?.let { current ->
                if (seenKeys.add(SongInfoMatch.key(current))) queue.add(current)
            }
        }
        for (song in localSongs) {
            if (seenKeys.add(SongInfoMatch.key(song))) queue.add(song)
        }
        val snapshot = lock.withLock { mutableCatalog.value.entries.values.toList() }
        for (info in snapshot) {
            val pseudoSong = Song(
                id = 0L, title = info.title, artist = info.artist, album = info.album,
                durationMs = 0L, contentUri = info.trackUri, artworkUri = null,
                sourceTitle = info.title, sourceArtist = info.artist, sourceAlbum = info.album,
                cloudId = info.cloudId.takeIf { it > 0L },
            )
            if (seenKeys.add(SongInfoMatch.key(pseudoSong))) queue.add(pseudoSong)
        }

        val sem = Semaphore(concurrency.coerceIn(1, 6))
        val results = coroutineScope {
            queue.map { song ->
                async {
                    sem.withPermit {
                        coroutineContext.ensureActive()
                        if (fetch(song, skipExisting = false, automatic = false) == InfoFetchResult.SAVED) 1 else 0
                    }
                }
            }.awaitAll()
        }
        results.sum()
    }

    /**
     * Exports a single song's saved metadata + cover (JPEG) + cached lyric JSON for Phone → Watch LAN sync.
     */
    suspend fun exportMetadataPacket(
        song: Song,
        lyricsRepository: LyricsRepository? = null,
        includeCover: Boolean = true,
    ): JSONObject? = withContext(Dispatchers.IO) {
        load()
        val key = SongInfoMatch.key(song)
        val info = lock.withLock { mutableCatalog.value.entries[key] }
        val effTitle = info?.title?.ifBlank { song.title } ?: song.title
        val effArtist = info?.artist?.ifBlank { song.artist } ?: song.artist
        val effAlbum = info?.album?.ifBlank { song.album } ?: song.album
        val effCloudId = info?.cloudId?.takeIf { it > 0L } ?: song.cloudId

        val lyricJson = lyricsRepository?.exportRawCachedLyricJson(
            title = effTitle,
            artist = effArtist,
            album = effAlbum,
            duration = song.durationMs,
            id = effCloudId,
        ).orEmpty()

        if (info == null && lyricJson.isBlank()) return@withContext null

        val coverB64 = if (includeCover && info != null && info.coverFile.isNotBlank()) {
            runCatching {
                val f = File(directory, info.coverFile)
                if (!f.isFile) ""
                else {
                    val raw = f.readBytes()
                    // Keep LAN payload compact for Watch storage/transfer (< 256 KB JPEG)
                    val outBytes = if (raw.size > 260_000) {
                        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                        if (bmp != null) {
                            val scale = 512f / maxOf(bmp.width, bmp.height).coerceAtLeast(512)
                            val scaled = Bitmap.createScaledBitmap(
                                bmp,
                                (bmp.width * scale).toInt().coerceAtLeast(1),
                                (bmp.height * scale).toInt().coerceAtLeast(1),
                                true,
                            )
                            val baos = java.io.ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 86, baos)
                            if (scaled !== bmp) scaled.recycle()
                            bmp.recycle()
                            baos.toByteArray()
                        } else raw
                    } else raw
                    Base64.encodeToString(outBytes, Base64.NO_WRAP)
                }
            }.getOrDefault("")
        } else ""

        JSONObject()
            .put("key", key)
            .put("sourceTitle", song.sourceTitle)
            .put("sourceArtist", song.sourceArtist)
            .put("sourceAlbum", song.sourceAlbum)
            .put("durationMs", song.durationMs)
            .put("trackUri", song.contentUri)
            .put("title", effTitle)
            .put("artist", effArtist)
            .put("album", effAlbum)
            .put("cloudId", effCloudId ?: 0L)
            .put("source", info?.source ?: "")
            .put("savedAt", info?.savedAt ?: System.currentTimeMillis())
            .put("coverBase64", coverB64)
            .put("lyricJson", lyricJson)
    }

    /**
     * Imports a metadata + cover + lyrics packet pushed from Phone over LAN into the Watch catalog.
     * Matches local songs by normalized `(sourceTitle, sourceArtist, duration)` when URIs differ across devices.
     */
    suspend fun importMetadataPacket(
        obj: JSONObject,
        localSongs: List<Song>,
        lyricsRepository: LyricsRepository? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        load()
        val srcTitle = obj.optString("sourceTitle").ifBlank { obj.optString("title") }
        val srcArtist = obj.optString("sourceArtist").ifBlank { obj.optString("artist") }
        val dur = obj.optLong("durationMs", 0L)
        val newTitle = obj.optString("title").ifBlank { srcTitle }
        val newArtist = obj.optString("artist").ifBlank { srcArtist }
        val newAlbum = obj.optString("album")
        val cloudId = obj.optLong("cloudId", 0L)
        val source = obj.optString("source").ifBlank { "手机同步" }
        val coverB64 = obj.optString("coverBase64")
        val lyricJson = obj.optString("lyricJson")

        val normTitle = SongInfoMatch.normalize(srcTitle)
        val normNewTitle = SongInfoMatch.normalize(newTitle)
        val matchedSong = localSongs.firstOrNull { song ->
            val st = SongInfoMatch.normalize(song.sourceTitle)
            val titleMatch = st == normTitle || st == normNewTitle || SongInfoMatch.normalize(song.title) == normNewTitle
            val durMatch = dur <= 0L || song.durationMs <= 0L || kotlin.math.abs(song.durationMs - dur) <= 4_000L
            titleMatch && durMatch
        }

        val targetKey = matchedSong?.let { SongInfoMatch.key(it) }
            ?: obj.optString("key").takeIf { it.matches(Regex("[a-f0-9]{64}")) }
            ?: return@withContext false
        val targetUri = matchedSong?.contentUri ?: obj.optString("trackUri")

        var coverFileName = ""
        if (coverB64.isNotBlank()) {
            runCatching {
                val bytes = Base64.decode(coverB64, Base64.DEFAULT)
                if (bytes.isNotEmpty()) {
                    directory.mkdirs()
                    val name = "$targetKey-${cloudId.coerceAtLeast(1L)}.jpg"
                    val file = AtomicFile(File(directory, name))
                    val out = file.startWrite()
                    try {
                        out.write(bytes)
                        file.finishWrite(out)
                        coverFileName = name
                    } catch (e: Exception) {
                        file.failWrite(out)
                        throw e
                    }
                }
            }
        }

        if (newTitle.isNotBlank()) {
            lock.withLock {
                val current = mutableCatalog.value
                val prev = current.entries[targetKey]
                val finalCover = coverFileName.ifBlank { prev?.coverFile.orEmpty() }
                val info = SongInfo(
                    key = targetKey,
                    trackUri = targetUri,
                    title = newTitle,
                    artist = newArtist,
                    album = newAlbum,
                    cloudId = if (cloudId > 0L) cloudId else (prev?.cloudId ?: 0L),
                    coverFile = finalCover,
                    savedAt = obj.optLong("savedAt", System.currentTimeMillis()),
                    source = source,
                )
                val next = current.copy(entries = current.entries + (targetKey to info), excluded = current.excluded - targetKey)
                persist(next)
                if (matchedSong != null) ArtworkRepository.invalidate(matchedSong.contentUri, matchedSong.artworkUri)
                mutableCatalog.value = next
            }
        }

        if (lyricJson.isNotBlank() && lyricsRepository != null) {
            val lTitle = matchedSong?.sourceTitle ?: newTitle
            val lArtist = matchedSong?.sourceArtist ?: newArtist
            val lAlbum = matchedSong?.sourceAlbum ?: newAlbum
            val lDur = matchedSong?.durationMs ?: dur
            lyricsRepository.importRawCachedLyricJson(title = lTitle, artist = lArtist, album = lAlbum, duration = lDur, id = cloudId.takeIf { it > 0L }, rawJson = lyricJson)
            if (newTitle != lTitle || newArtist != lArtist) {
                lyricsRepository.importRawCachedLyricJson(title = newTitle, artist = newArtist, album = newAlbum, duration = lDur, id = cloudId.takeIf { it > 0L }, rawJson = lyricJson)
            }
        }
        true
    }

    private fun persist(value: SongInfoCatalog) {
        directory.mkdirs()
        val entries = JSONArray()
        value.entries.values.forEach { info ->
            entries.put(
                JSONObject()
                    .put("key", info.key).put("trackUri", info.trackUri).put("title", info.title).put("artist", info.artist)
                    .put("album", info.album).put("cloudId", info.cloudId).put("cover", info.coverFile)
                    .put("savedAt", info.savedAt).put("source", info.source),
            )
        }
        val data = JSONObject().put("entries", entries).put("excluded", JSONArray(value.excluded.toList())).toString()
        val output = catalogFile.startWrite()
        try {
            output.write(data.toByteArray(Charsets.UTF_8))
            catalogFile.finishWrite(output)
        } catch (error: Exception) {
            catalogFile.failWrite(output)
            throw error
        }
    }

    private suspend fun find(song: Song): SongCandidate? {
        val candidates = searchCandidates(song, limitPerSource = 10)
        if (candidates.isEmpty()) return null
        val chosen = SongInfoMatch.choose(song, candidates) ?: return null
        // Fetch high-res cover from NetEase detail endpoint if search result didn't include picUrl
        if (chosen.source == "网易云音乐" && chosen.coverUrl.isBlank() && chosen.id > 0L) {
            val detail = runCatching {
                requestJson("https://music.163.com/api/song/detail/?id=${chosen.id}&ids=%5B${chosen.id}%5D")
                    .optJSONArray("songs")?.optJSONObject(0)?.let(::readCloudCandidate)
            }.getOrNull()
            if (detail != null && detail.coverUrl.isNotBlank()) return detail.copy(matchScore = chosen.matchScore)
        }
        return chosen
    }

    private suspend fun searchCloud(encodedQuery: String, limit: Int): List<SongCandidate> = runCatching {
        val json = requestJson("https://music.163.com/api/search/get?s=$encodedQuery&type=1&limit=$limit")
        val songs = json.optJSONObject("result")?.optJSONArray("songs") ?: return@runCatching emptyList()
        (0 until songs.length()).mapNotNull { index -> songs.optJSONObject(index)?.let(::readCloudCandidate) }
    }.getOrDefault(emptyList())

    private suspend fun searchQq(encodedQuery: String, limit: Int): List<SongCandidate> = runCatching {
        val json = requestJson("https://api.vkeys.cn/v2/music/tencent?word=$encodedQuery&num=$limit")
        if (json.optInt("code", -1) != 200) return@runCatching emptyList()
        val arr = json.optJSONArray("data") ?: return@runCatching emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = obj.optLong("id", 0L).takeIf { it > 0L } ?: return@mapNotNull null
            val name = obj.optString("song").trim()
            if (name.isBlank()) return@mapNotNull null
            val singer = obj.optString("singer").trim()
            val album = obj.optString("album").trim()
            val cover = obj.optString("cover").trim()
            val durSec = obj.optString("interval").takeIf { it.contains(":") }?.let { raw ->
                val parts = raw.split(":")
                val m = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                val s = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                (m * 60L + s) * 1_000L
            } ?: (obj.optLong("duration", 0L).let { if (it in 1..1_800) it * 1_000L else it })
            SongCandidate(
                id = id,
                title = name,
                artists = if (singer.isNotBlank()) singer.split("/", "&", "、").map { it.trim() }.filter { it.isNotBlank() } else emptyList(),
                album = album,
                durationMs = durSec,
                coverUrl = cover,
                source = "QQ音乐",
                externalId = obj.optString("mid").ifBlank { id.toString() },
            )
        }
    }.getOrDefault(emptyList())

    private suspend fun searchKugou(encodedQuery: String, limit: Int): List<SongCandidate> = runCatching {
        val json = requestJson("https://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=$encodedQuery&page=1&pagesize=$limit")
        val arr = json.optJSONObject("data")?.optJSONArray("info") ?: return@runCatching emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = obj.optString("songname").ifBlank { obj.optString("filename") }.trim()
            if (name.isBlank()) return@mapNotNull null
            val hash = obj.optString("hash").trim()
            val singer = obj.optString("singername").trim()
            val album = obj.optString("album_name").trim()
            val durMs = obj.optLong("duration", 0L) * 1_000L
            val syntheticId = obj.optLong("audio_id", 0L).takeIf { it > 0L } ?: (hash.hashCode().toLong() and 0x7FFF_FFFFL).coerceAtLeast(1L)
            SongCandidate(
                id = syntheticId,
                title = name,
                artists = if (singer.isNotBlank()) singer.split("、", "/", "&").map { it.trim() }.filter { it.isNotBlank() } else emptyList(),
                album = album,
                durationMs = durMs,
                coverUrl = "",
                source = "酷狗音乐",
                externalId = hash,
            )
        }
    }.getOrDefault(emptyList())

    private suspend fun searchAppleMusic(encodedQuery: String, limit: Int): List<SongCandidate> = runCatching {
        for (country in listOf("cn", "hk")) {
            val json = try {
                requestJson("https://itunes.apple.com/search?term=$encodedQuery&entity=song&country=$country&limit=$limit")
            } catch (_: IOException) { continue }
            val results = json.optJSONArray("results") ?: continue
            val list = (0 until results.length()).mapNotNull { index ->
                results.optJSONObject(index)?.let { item ->
                    SongCandidate(
                        item.optLong("trackId"),
                        item.optString("trackName"),
                        listOf(item.optString("artistName")),
                        item.optString("collectionName"),
                        item.optLong("trackTimeMillis"),
                        item.optString("artworkUrl100").replace("100x100bb", "1000x1000bb"),
                        "Apple Music",
                    )
                }
            }
            if (list.isNotEmpty()) return@runCatching list
        }
        emptyList()
    }.getOrDefault(emptyList())

    private fun readCloudCandidate(json: JSONObject): SongCandidate {
        val artists = json.optJSONArray("artists") ?: json.optJSONArray("ar") ?: JSONArray()
        val album = json.optJSONObject("album") ?: json.optJSONObject("al") ?: JSONObject()
        return SongCandidate(
            json.optLong("id"),
            json.optString("name"),
            (0 until artists.length()).mapNotNull { artists.optJSONObject(it)?.optString("name") },
            album.optString("name"),
            json.optLong("duration", json.optLong("dt")),
            album.optString("picUrl"),
            "网易云音乐",
        )
    }

    private suspend fun requestJson(address: String): JSONObject = JSONObject(String(request(address, 1_048_576), Charsets.UTF_8))

    private suspend fun request(address: String, limit: Int): ByteArray {
        coroutineContext.ensureActive()
        val connection = URL(address).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 2_800
            connection.readTimeout = 3_400
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) CloudWristMusic/1.2")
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
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun saveCover(key: String, id: Long, address: String): Boolean {
        val secure = if (address.startsWith("http://")) "https://${address.removePrefix("http://")}" else address
        val url = runCatching { URL(secure) }.getOrNull() ?: return false
        val allowedHost = url.host.endsWith(".music.126.net") ||
            url.host.endsWith(".mzstatic.com") ||
            url.host == "music.163.com" ||
            url.host.endsWith(".gtimg.cn") ||
            url.host.endsWith(".qq.com") ||
            url.host.endsWith(".kugou.com")
        if (url.protocol != "https" || !allowedHost) return false
        val cleanSecure = secure.substringBefore("?param=").substringBefore("&param=")
        val imageUrl = if (url.host.endsWith(".music.126.net")) "$cleanSecure${if ('?' in cleanSecure) '&' else '?'}param=1000y1000" else secure
        val bytes = try {
            request(imageUrl, 4_194_304)
        } catch (_: IOException) {
            return false
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || maxOf(bounds.outWidth, bounds.outHeight) > 8192) return false
        val options = BitmapFactory.Options().apply {
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize.coerceAtLeast(1) > 2048) inSampleSize = inSampleSize.coerceAtLeast(1) * 2
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
        val scale = 1024f / maxOf(decoded.width, decoded.height).coerceAtLeast(1024)
        val bitmap = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        directory.mkdirs()
        val file = AtomicFile(File(directory, "$key-$id.jpg"))
        val output = file.startWrite()
        try {
            coroutineContext.ensureActive()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, output)) throw IOException("Image encoding failed")
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        } finally {
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
        }
        return true
    }
}
