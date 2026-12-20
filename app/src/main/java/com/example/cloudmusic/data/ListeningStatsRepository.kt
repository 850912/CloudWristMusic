package com.cloudwrist.music.data

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class PlaySessionRecord(
    val sessionId: String,
    val trackKey: String,
    val title: String,
    val artist: String,
    val source: String,
    val playedSeconds: Long,
    val playedAtMs: Long,
    val deviceName: String = "",
)

data class RankedTrackStat(
    val trackKey: String,
    val title: String,
    val artist: String,
    val playCount: Int,
    val totalSeconds: Long,
)

data class RankedArtistStat(
    val artist: String,
    val playCount: Int,
    val totalSeconds: Long,
)

data class ListeningStatsSummary(
    val totalSeconds: Long = 0L,
    val totalPlays: Int = 0,
    val uniqueSongs: Int = 0,
    val uniqueArtists: Int = 0,
    val topSongs: List<RankedTrackStat> = emptyList(),
    val topArtists: List<RankedArtistStat> = emptyList(),
    val sourceSeconds: Map<String, Long> = emptyMap(),
    val recentSessions: List<PlaySessionRecord> = emptyList(),
)

/**
 * In-app listening statistics repository backed by an atomic JSON file.
 * Uses unique [PlaySessionRecord.sessionId] entries so bidirectional Phone <-> Watch sync
 * is mathematically idempotent (syncing multiple times never double-counts).
 */
class ListeningStatsRepository(context: Context) {
    private val file = File(context.applicationContext.filesDir, "listening_stats_v1.json")
    private val lock = Any()
    private val sessions = LinkedHashMap<String, PlaySessionRecord>()
    private val _summary = MutableStateFlow(ListeningStatsSummary())
    val summary: StateFlow<ListeningStatsSummary> = _summary.asStateFlow()

    init {
        loadFromDisk()
    }

    fun recordPlay(
        title: String,
        artist: String,
        source: String,
        playedSeconds: Long,
        playedAtMs: Long = System.currentTimeMillis(),
        deviceName: String = defaultDeviceLabel(),
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank() || cleanTitle == "选择一首歌" || playedSeconds < 10L) return
        val cleanArtist = artist.trim().ifBlank { "未知歌手" }
        val key = "${cleanTitle.lowercase()}|${cleanArtist.lowercase()}"
        val record = PlaySessionRecord(
            sessionId = UUID.randomUUID().toString(),
            trackKey = key,
            title = cleanTitle,
            artist = cleanArtist,
            source = source.ifBlank { "本地音乐" },
            playedSeconds = playedSeconds.coerceIn(10L, 7_200L),
            playedAtMs = playedAtMs,
            deviceName = deviceName,
        )
        synchronized(lock) {
            sessions[record.sessionId] = record
            trimOverflowLocked()
            persistLocked()
            _summary.value = computeSummary(sessions.values.toList())
        }
    }

    fun reload() {
        loadFromDisk()
    }

    fun exportJson(): String = synchronized(lock) {
        serializeSessions(sessions.values.toList())
    }

    /**
     * Merges remote sessions from a Phone/Watch peer into local storage without duplicating
     * any sessionId. Returns the number of newly added sessions.
     */
    fun mergeFromJson(rawJson: String): Int {
        val incoming = deserializeSessions(rawJson)
        if (incoming.isEmpty()) return 0
        var added = 0
        synchronized(lock) {
            for (rec in incoming) {
                if (!sessions.containsKey(rec.sessionId)) {
                    sessions[rec.sessionId] = rec
                    added++
                }
            }
            if (added > 0) {
                trimOverflowLocked()
                persistLocked()
                _summary.value = computeSummary(sessions.values.toList())
            }
        }
        return added
    }

    private fun trimOverflowLocked() {
        if (sessions.size <= MAX_SESSIONS) return
        val keep = sessions.values.sortedByDescending { it.playedAtMs }.take(MAX_SESSIONS)
        sessions.clear()
        for (item in keep) sessions[item.sessionId] = item
    }

    private fun loadFromDisk() {
        val raw = runCatching {
            if (!file.isFile) return@runCatching null
            String(AtomicFile(file).readFully(), Charsets.UTF_8)
        }.getOrNull() ?: return
        val loaded = deserializeSessions(raw)
        synchronized(lock) {
            sessions.clear()
            for (rec in loaded) sessions[rec.sessionId] = rec
            _summary.value = computeSummary(sessions.values.toList())
        }
    }

    private fun persistLocked() {
        runCatching {
            file.parentFile?.mkdirs()
            val atomic = AtomicFile(file)
            val out = atomic.startWrite()
            try {
                out.write(serializeSessions(sessions.values.toList()).toByteArray(Charsets.UTF_8))
                atomic.finishWrite(out)
            } catch (e: Exception) {
                atomic.failWrite(out)
                throw e
            }
        }
    }

    companion object {
        private const val MAX_SESSIONS = 4_000

        @Volatile
        private var sharedInstance: ListeningStatsRepository? = null

        fun getInstance(context: Context): ListeningStatsRepository {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: ListeningStatsRepository(context.applicationContext).also {
                    sharedInstance = it
                }
            }
        }

        private fun defaultDeviceLabel(): String =
            runCatching { "${Build.MANUFACTURER} ${Build.MODEL}".trim() }.getOrDefault("Device")

        internal fun computeSummary(records: List<PlaySessionRecord>): ListeningStatsSummary {
            if (records.isEmpty()) return ListeningStatsSummary()
            var totalSec = 0L
            val songAgg = HashMap<String, MutableList<PlaySessionRecord>>()
            val artistAgg = HashMap<String, Pair<Int, Long>>()
            val sourceSec = LinkedHashMap<String, Long>()

            for (r in records) {
                totalSec += r.playedSeconds
                songAgg.getOrPut(r.trackKey) { mutableListOf() }.add(r)
                val primaryArtist = r.artist.substringBefore('/').substringBefore('、').trim().ifBlank { r.artist }
                val prevA = artistAgg[primaryArtist] ?: (0 to 0L)
                artistAgg[primaryArtist] = (prevA.first + 1) to (prevA.second + r.playedSeconds)
                sourceSec[r.source] = (sourceSec[r.source] ?: 0L) + r.playedSeconds
            }

            val topSongs = songAgg.entries.map { (key, list) ->
                val latest = list.maxBy { it.playedAtMs }
                RankedTrackStat(
                    trackKey = key,
                    title = latest.title,
                    artist = latest.artist,
                    playCount = list.size,
                    totalSeconds = list.sumOf { it.playedSeconds },
                )
            }.sortedWith(compareByDescending<RankedTrackStat> { it.playCount }.thenByDescending { it.totalSeconds })
                .take(12)

            val topArtists = artistAgg.entries.map { (artist, pair) ->
                RankedArtistStat(artist = artist, playCount = pair.first, totalSeconds = pair.second)
            }.sortedWith(compareByDescending<RankedArtistStat> { it.totalSeconds }.thenByDescending { it.playCount })
                .take(10)

            val recent = records.sortedByDescending { it.playedAtMs }.take(20)
            return ListeningStatsSummary(
                totalSeconds = totalSec,
                totalPlays = records.size,
                uniqueSongs = songAgg.size,
                uniqueArtists = artistAgg.size,
                topSongs = topSongs,
                topArtists = topArtists,
                sourceSeconds = sourceSec,
                recentSessions = recent,
            )
        }

        internal fun serializeSessions(records: List<PlaySessionRecord>): String {
            val arr = JSONArray()
            for (r in records) {
                arr.put(
                    JSONObject()
                        .put("id", r.sessionId)
                        .put("k", r.trackKey)
                        .put("t", r.title)
                        .put("a", r.artist)
                        .put("s", r.source)
                        .put("d", r.playedSeconds)
                        .put("ts", r.playedAtMs)
                        .put("dev", r.deviceName),
                )
            }
            return JSONObject().put("v", 1).put("sessions", arr).toString()
        }

        internal fun deserializeSessions(raw: String): List<PlaySessionRecord> {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return emptyList()
            val arr = runCatching {
                if (trimmed.startsWith("{")) JSONObject(trimmed).optJSONArray("sessions")
                else JSONArray(trimmed)
            }.getOrNull() ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").trim()
                val title = o.optString("t").trim()
                val sec = o.optLong("d", 0L)
                if (id.isBlank() || title.isBlank() || sec <= 0L) return@mapNotNull null
                val artist = o.optString("a").trim().ifBlank { "未知歌手" }
                val key = o.optString("k").ifBlank { "${title.lowercase()}|${artist.lowercase()}" }
                PlaySessionRecord(
                    sessionId = id,
                    trackKey = key,
                    title = title,
                    artist = artist,
                    source = o.optString("s").ifBlank { "本地音乐" },
                    playedSeconds = sec,
                    playedAtMs = o.optLong("ts", 0L),
                    deviceName = o.optString("dev"),
                )
            }
        }
    }
}
