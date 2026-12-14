package com.cloudwrist.music.data

import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs

internal data class SongInfo(
    val key: String,
    val trackUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val cloudId: Long,
    val coverFile: String = "",
    val savedAt: Long = 0,
    val source: String = "网易云音乐",
)

internal data class SongCandidate(
    val id: Long, val title: String, val artists: List<String>, val album: String,
    val durationMs: Long, val coverUrl: String = "",
    val source: String = "网易云音乐",
)

internal object SongInfoMatch {
    private val separators = Regex("[\\s\\p{Punct}\\p{P}]+")
    private val simplifiedCharacters by lazy {
        SongInfoMatch::class.java.getResourceAsStream("/opencc/TSCharacters.txt")?.bufferedReader(Charsets.UTF_8)?.use { input ->
            input.lineSequence().filter { it.isNotBlank() && !it.startsWith('#') }.mapNotNull { line ->
                val columns = line.split('\t', limit = 2)
                if (columns.size != 2 || columns[0].length != 1) null else columns[0][0] to columns[1].substringBefore(' ')
            }.toMap()
        }.orEmpty()
    }
    fun simplify(text: String): String = buildString { text.forEach { append(simplifiedCharacters[it] ?: it) } }

    // Keep recording qualifiers such as live/remix rather than merging versions.
    fun normalize(text: String): String = simplify(text).lowercase(Locale.ROOT)
        .replace(separators, "")

    fun key(song: Song): String = song.informationKey

    internal fun computeKey(song: Song): String = MessageDigest.getInstance("SHA-256")
        .digest("${song.contentUri}|${song.sourceTitle}|${song.sourceArtist}|${song.durationMs}".toByteArray(Charsets.UTF_8))
        .toHexString()

    fun choose(song: Song, candidates: List<SongCandidate>): SongCandidate? {
        val title = normalize(song.sourceTitle)
        val artist = normalize(song.sourceArtist)
        if (title.isBlank() || artist.isBlank() || song.sourceArtist == "未知音乐人") return null
        val eligible = candidates.filter { candidate ->
            candidate.id > 0 && normalize(candidate.title) == title &&
                (candidate.artists.any { normalize(it) == artist } ||
                    normalize(candidate.artists.joinToString("/")) == artist) &&
                candidate.durationMs > 0 && abs(candidate.durationMs - song.durationMs) <= 8_000
        }
        val album = normalize(song.sourceAlbum)
        val preferred = eligible.filter { album.isNotBlank() && normalize(it.album) == album }.ifEmpty { eligible }
        val ordered = preferred.distinctBy { it.id }.sortedBy { abs(it.durationMs - song.durationMs) }
        val best = ordered.firstOrNull() ?: return null
        val runnerUp = ordered.getOrNull(1)
        if (runnerUp != null && normalize(runnerUp.album) != normalize(best.album) &&
            abs(abs(runnerUp.durationMs - song.durationMs) - abs(best.durationMs - song.durationMs)) < 1_000) return null
        return best
    }
}
