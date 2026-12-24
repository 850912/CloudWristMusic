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
    val id: Long,
    val title: String,
    val artists: List<String>,
    val album: String,
    val durationMs: Long,
    val coverUrl: String = "",
    val source: String = "网易云音乐",
    val matchScore: Int = 0,
    val externalId: String = "",
)

/**
 * Parses messy local filenames/titles such as:
 *   "晴天+周杰伦"
 *   "周杰伦 - 晴天 (Live)"
 *   "晴天_周杰伦 [FLAC]"
 *   "Taylor Swift - Love Story (Taylor's Version)"
 * into clean (title, artist) pairs so both metadata scraping and lyric lookup succeed
 * even when the audio file's embedded artist tag is missing or set to "未知音乐人".
 */
internal object TitleArtistParser {
    private val UNKNOWN_ARTISTS = setOf(
        "", "未知音乐人", "未知歌手", "<unknown>", "unknown", "unknown artist", "various artists",
        "群星", "none", "null",
    )
    private val FILE_EXT = Regex("""\.(?:mp3|flac|wav|m4a|aac|ogg|opus|wma|ape|dsf|dff)$""", RegexOption.IGNORE_CASE)
    private val NOISE_TAG = Regex(
        """\s*[\[\(（【](?:flac|hq|sq|hr|hi-?res|lossless|无损|母带|高品|标准|极高|320k|128k|192k|24bit|16bit|48k|96k|official|mv|audio|lyric(?:s)?|视频|完整版|高清|副本|\d+)[^\]\)）】]*[\]\)）】]""",
        RegexOption.IGNORE_CASE,
    )
    private val COPY_SUFFIX = Regex("""\s*\(\d+\)\s*$""")
    private val TRACK_PREFIX = Regex("""^\s*(?:\d{1,3}[\.\-\s_、]+)+(?=\S)""")
    private val SPLIT_PATTERNS = listOf(
        Regex("""\s*\+\s*"""),
        Regex("""\s+[-–—]\s+"""),
        Regex("""[-–—]"""),
        Regex("""\s*_\s*"""),
        Regex("""\s*[｜|]\s*"""),
    )

    fun isUnknownArtist(raw: String): Boolean =
        raw.trim().lowercase(Locale.ROOT) in UNKNOWN_ARTISTS

    fun cleanNoise(raw: String): String {
        var cur = raw.trim().replace(FILE_EXT, "")
        cur = cur.replace(COPY_SUFFIX, "")
        cur = cur.replace(NOISE_TAG, " ")
        cur = cur.replace(TRACK_PREFIX, "")
        return cur.replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * Returns `(cleanTitle, cleanArtist)`. If `rawArtist` is already meaningful, keeps it
     * and only cleans `rawTitle` (also stripping duplicate `"Artist - "` prefix when present).
     * If `rawArtist` is empty/unknown, splits `rawTitle` on `+`, `-`, `_`, or `|`.
     */
    fun split(rawTitle: String, rawArtist: String): Pair<String, String> {
        val cleanedTitle = cleanNoise(rawTitle)
        val cleanedArtist = if (isUnknownArtist(rawArtist)) "" else rawArtist.trim()
        if (cleanedArtist.isNotEmpty()) {
            // Strip redundant leading/trailing artist tag embedded inside the title itself
            for (sep in listOf(" - ", " – ", " — ", "+", " + ", "_")) {
                if (cleanedTitle.contains(sep)) {
                    val parts = cleanedTitle.split(sep, limit = 2).map { it.trim() }
                    if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                        val normArtist = SongInfoMatch.normalize(cleanedArtist)
                        if (SongInfoMatch.normalize(parts[0]) == normArtist) return parts[1] to cleanedArtist
                        if (SongInfoMatch.normalize(parts[1]) == normArtist) return parts[0] to cleanedArtist
                    }
                }
            }
            return cleanedTitle to cleanedArtist
        }

        for (pattern in SPLIT_PATTERNS) {
            val parts = cleanedTitle.split(pattern, limit = 2).map { it.trim() }
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                // Most Chinese filenames with "+" are "歌曲名+歌手"; with " - " either order is common.
                return parts[0] to parts[1]
            }
        }
        return cleanedTitle to ""
    }

    /**
     * Returns candidate `(title, artist)` search pairs ordered by likelihood,
     * including a swapped pair when the title was split from an ambiguous separator.
     */
    fun queryVariants(rawTitle: String, rawArtist: String): List<Pair<String, String>> {
        val (primaryTitle, primaryArtist) = split(rawTitle, rawArtist)
        val result = LinkedHashSet<Pair<String, String>>()
        if (primaryTitle.isNotBlank()) result.add(primaryTitle to primaryArtist)
        val hadEmbeddedSplit = isUnknownArtist(rawArtist) && primaryArtist.isNotBlank()
        if (hadEmbeddedSplit) {
            result.add(primaryArtist to primaryTitle)
            result.add("$primaryTitle $primaryArtist" to "")
        }
        val cleanOrig = cleanNoise(rawTitle)
        if (cleanOrig.isNotBlank() && cleanOrig != primaryTitle) {
            result.add(cleanOrig to primaryArtist)
        }
        return result.toList()
    }
}

internal object SongInfoMatch {
    private val separators = Regex("[\\s\\p{Punct}\\p{P}]+")
    private val VARIANT_MARKERS = listOf(
        "live", "现场", "remix", "伴奏", "instrumental", "纯音乐", "翻唱", "cover", "dj", "acoustic", "piano", "demo",
    )
    private val TRAILING_PARENS = Regex("""\s*(?:\([^()]*\)|\[[^\[\]]*\]|（[^（）]*）|【[^【】]*】)\s*$""")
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

    private fun stripTrailingParens(raw: String): String {
        var cur = raw.trim()
        repeat(2) {
            val next = cur.replace(TRAILING_PARENS, "").trim()
            if (next.isBlank() || next == cur) return cur
            cur = next
        }
        return cur
    }

    private fun variantTags(raw: String): Set<String> {
        val lower = raw.lowercase(Locale.ROOT)
        return VARIANT_MARKERS.filterTo(HashSet()) { marker ->
            if (marker.all { it in 'a'..'z' }) {
                Regex("(^|[^a-z])" + Regex.escape(marker) + "($|[^a-z])").containsMatchIn(lower)
            } else marker in lower
        }
    }

    fun key(song: Song): String = song.informationKey

    internal fun computeKey(song: Song): String = MessageDigest.getInstance("SHA-256")
        .digest("${song.contentUri}|${song.sourceTitle}|${song.sourceArtist}|${song.durationMs}".toByteArray(Charsets.UTF_8))
        .toHexString()

    /**
     * Scores a candidate against a target `(title, artist, album, durationMs)` just like MusicTag.
     * Works smoothly even when `artist` was parsed out of `"歌曲名+歌手"` or is unknown.
     */
    fun scoreCandidate(
        targetTitleRaw: String,
        targetArtistRaw: String,
        targetAlbumRaw: String,
        targetDurationMs: Long,
        candidate: SongCandidate,
    ): Int {
        val targetTitle = normalize(targetTitleRaw)
        val targetBase = normalize(stripTrailingParens(targetTitleRaw))
        val candTitle = normalize(candidate.title)
        val candBase = normalize(stripTrailingParens(candidate.title))
        if (candTitle.isBlank()) return -100

        var score = 0
        when {
            targetTitle.isNotBlank() && candTitle == targetTitle -> score += 60
            targetBase.isNotBlank() && candBase == targetBase -> score += 52
            targetBase.length >= 2 && candBase.length >= 2 &&
                (candBase.contains(targetBase) || targetBase.contains(candBase)) -> score += 32
            else -> return -50
        }

        val targetArtist = normalize(targetArtistRaw)
        if (targetArtist.isNotBlank()) {
            val artistExact = candidate.artists.any { normalize(it) == targetArtist } ||
                normalize(candidate.artists.joinToString("/")) == targetArtist
            val artistOverlap = candidate.artists.any {
                val n = normalize(it)
                n.isNotBlank() && (n.contains(targetArtist) || targetArtist.contains(n))
            }
            score += when {
                artistExact -> 40
                artistOverlap -> 28
                else -> -25
            }
        }

        val targetAlbum = normalize(targetAlbumRaw)
        val candAlbum = normalize(candidate.album)
        if (targetAlbum.isNotBlank() && candAlbum.isNotBlank()) {
            if (candAlbum == targetAlbum) score += 15
            else if (candAlbum.contains(targetAlbum) || targetAlbum.contains(candAlbum)) score += 8
        }

        if (targetDurationMs > 0L && candidate.durationMs > 0L) {
            val diff = abs(candidate.durationMs - targetDurationMs)
            score += when {
                diff <= 2_000L -> 25
                diff <= 5_000L -> 18
                diff <= 10_000L -> 10
                diff <= 20_000L -> 4
                diff <= 35_000L -> 0
                else -> -25
            }
        }

        val targetVariants = variantTags(targetTitleRaw)
        val candVariants = variantTags(candidate.title)
        if (targetVariants != candVariants && (targetVariants.isNotEmpty() || candVariants.isNotEmpty())) {
            score -= 35
        }
        if (candidate.coverUrl.isNotBlank()) score += 4
        return score
    }

    /**
     * Ranks candidates from multiple sources (NetEase, QQ Music, Kugou, Apple Music) by similarity.
     * Supports swapped `(title, artist)` pairs when the local filename had an ambiguous separator.
     */
    fun rank(
        song: Song,
        candidates: List<SongCandidate>,
        customQuery: String? = null,
    ): List<SongCandidate> {
        if (candidates.isEmpty()) return emptyList()
        val variants = if (!customQuery.isNullOrBlank()) {
            TitleArtistParser.queryVariants(customQuery, "")
        } else {
            TitleArtistParser.queryVariants(song.sourceTitle, song.sourceArtist)
        }
        return candidates
            .distinctBy { "${it.source}:${if (it.externalId.isNotBlank()) it.externalId else it.id}" }
            .map { cand ->
                val bestScore = variants.maxOfOrNull { (t, a) ->
                    scoreCandidate(t, a, song.sourceAlbum, song.durationMs, cand)
                } ?: scoreCandidate(song.sourceTitle, song.sourceArtist, song.sourceAlbum, song.durationMs, cand)
                cand.copy(matchScore = bestScore)
            }
            .sortedWith(
                compareByDescending<SongCandidate> { it.matchScore }
                    .thenBy { if (song.durationMs > 0 && it.durationMs > 0) abs(it.durationMs - song.durationMs) else Long.MAX_VALUE }
            )
    }

    fun choose(song: Song, candidates: List<SongCandidate>): SongCandidate? {
        if (candidates.isEmpty()) return null
        val variants = TitleArtistParser.queryVariants(song.sourceTitle, song.sourceArtist)
        for ((t, a) in variants) {
            val title = normalize(t)
            val artist = normalize(a)
            if (title.isBlank() || artist.isBlank() || TitleArtistParser.isUnknownArtist(a)) continue
            val eligible = candidates.filter { candidate ->
                candidate.id > 0 && normalize(candidate.title) == title &&
                    (candidate.artists.any { normalize(it) == artist } ||
                        normalize(candidate.artists.joinToString("/")) == artist) &&
                    candidate.durationMs > 0 && abs(candidate.durationMs - song.durationMs) <= 8_000
            }
            val album = normalize(song.sourceAlbum)
            val preferred = eligible.filter { album.isNotBlank() && normalize(it.album) == album }.ifEmpty { eligible }
            val ordered = preferred.distinctBy { it.id }.sortedBy { abs(it.durationMs - song.durationMs) }
            val best = ordered.firstOrNull()
            if (best != null) {
                val runnerUp = ordered.getOrNull(1)
                if (runnerUp != null && normalize(runnerUp.album) != normalize(best.album) &&
                    abs(abs(runnerUp.durationMs - song.durationMs) - abs(best.durationMs - song.durationMs)) < 1_000
                ) {
                    return null
                }
                return best
            }
        }
        return null
    }
}
