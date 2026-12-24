package com.cloudwrist.music.data

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.Inflater
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

enum class LyricsSource(val label: String) {
    LOCAL("本地歌词"),
    CLOUD_APP("联动同步"),
    APPLE_MUSIC("Apple Music"),
    AMLL("AMLL 逐字库"),
    CLOUD_ONLINE("网易云音乐"),
    KUGOU("酷狗音乐"),
    QQ_MUSIC("QQ 音乐"),
    LRCAPI("LrcApi"),
    LRCLIB("LRCLIB"),
}

@Immutable
data class LyricSourceCandidate(
    val source: LyricsSource,
    val result: LyricsResult?,
    val hasWordSynced: Boolean,
)

@Immutable
data class LyricsResult(
    val text: String,
    val synced: Boolean,
    val source: LyricsSource = LyricsSource.LRCLIB,
    val translatedText: String = "",
    val wordSyncedText: String = "",
    val ttmlText: String = "",
    val romanizationText: String = "",
)

internal object KrcDecoder {
    private val KRC_XOR_KEY = intArrayOf(
        64, 71, 97, 119, 94, 50, 116, 71,
        81, 54, 49, 45, 206, 210, 110, 105,
    )
    private const val MAX_DECOMPRESSED_BYTES = 1_048_576

    fun decodeBytes(raw: ByteArray): String? {
        if (raw.size <= 4) return null
        // Kugou KRC payload starts with the 4-byte ASCII header "krc1"
        if (raw[0] != 'k'.code.toByte() || raw[1] != 'r'.code.toByte() ||
            raw[2] != 'c'.code.toByte() || raw[3] != '1'.code.toByte()
        ) {
            return null
        }
        val bodyLen = raw.size - 4
        val decrypted = ByteArray(bodyLen)
        for (i in 0 until bodyLen) {
            decrypted[i] = (raw[i + 4].toInt() xor KRC_XOR_KEY[i % KRC_XOR_KEY.size]).toByte()
        }
        val inflater = Inflater()
        return try {
            inflater.setInput(decrypted)
            val output = ByteArrayOutputStream(bodyLen * 2)
            val buffer = ByteArray(4096)
            var total = 0
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count <= 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    total += count
                    if (total > MAX_DECOMPRESSED_BYTES) return null
                    output.write(buffer, 0, count)
                }
            }
            output.toString(Charsets.UTF_8.name()).trimStart('\uFEFF').trim().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }
}

/**
 * Full AMLL TTML parser supporting:
 * - Word-by-word timed `<span>` syllables (with inter-span whitespace preservation)
 * - Duet vocals (`ttm:agent="v2"` or secondary vocal agent)
 * - Background vocals (`<span ttm:role="x-bg">...</span>`, including nested word spans)
 * - Line translations (`<span ttm:role="x-translation">`) and romanizations (`<span ttm:role="x-roman">`)
 * - Exact `<p end="...">` timestamps for AMLL interlude dot detection
 */
internal object TtmlParser {
    private val P_TAG = Regex("<p\\b([^>]*)>(.*?)</p>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val BG_SPAN_TAG = Regex(
        "<span\\b([^>]*\\b(?:ttm:)?role\\s*=\\s*\"x-bg\"[^>]*)>(.*?)</span>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val SPAN_TAG = Regex("<span\\b([^>]*)>(.*?)</span>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val ATTR_BEGIN = Regex("\\bbegin\\s*=\\s*\"([^\"]+)\"")
    private val ATTR_END = Regex("\\bend\\s*=\\s*\"([^\"]+)\"")
    private val ATTR_ROLE = Regex("\\b(?:ttm:)?role\\s*=\\s*\"([^\"]+)\"")
    private val ATTR_AGENT = Regex("\\b(?:ttm:)?agent\\s*=\\s*\"([^\"]+)\"")
    private val ATTR_ITUNES_KEY = Regex("\\b(?:itunes:)?key\\s*=\\s*\"([^\"]+)\"")
    private val ATTR_LANG = Regex("\\b(?:xml:)?lang\\s*=\\s*\"([^\"]+)\"")
    private val ATTR_FOR = Regex("\\bfor\\s*=\\s*\"([^\"]+)\"")
    private val TRANSLATION_BLOCK = Regex(
        "<translation\\b([^>]*)>(.*?)</translation>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val TRANSLITERATION_BLOCK = Regex(
        "<transliteration\\b([^>]*)>(.*?)</transliteration>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val TEXT_FOR_TAG = Regex(
        "<text\\b([^>]*)>(.*?)</text>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val HTML_TAG = Regex("<[^>]+>")

    private fun extractHeadKeyedMap(ttml: String, blockRegex: Regex, preferChinese: Boolean): Map<String, String> {
        val candidates = mutableListOf<Pair<Int, Map<String, String>>>()
        for (block in blockRegex.findAll(ttml)) {
            val lang = ATTR_LANG.find(block.groupValues[1])?.groupValues?.get(1).orEmpty().lowercase()
            val priority = when {
                !preferChinese -> 1
                lang.startsWith("zh-hans") || lang == "zh-cn" || lang == "zh" -> 4
                lang.startsWith("zh") -> 3
                lang.isBlank() -> 2
                else -> 1
            }
            val map = LinkedHashMap<String, String>()
            for (tMatch in TEXT_FOR_TAG.findAll(block.groupValues[2])) {
                val key = ATTR_FOR.find(tMatch.groupValues[1])?.groupValues?.get(1)?.trim().orEmpty()
                if (key.isEmpty()) continue
                val txt = unescapeXml(HTML_TAG.replace(tMatch.groupValues[2], "")).trim()
                if (txt.isNotBlank()) map[key] = txt
            }
            if (map.isNotEmpty()) candidates += priority to map
        }
        return candidates.maxByOrNull { it.first }?.second.orEmpty()
    }

    fun parseClockMs(raw: String): Long? {
        val s = raw.trim().removeSuffix("s")
        if (s.isEmpty()) return null
        val parts = s.split(':')
        return runCatching {
            when (parts.size) {
                1 -> (parts[0].toDouble() * 1000.0).toLong()
                2 -> parts[0].toLong() * 60_000L + (parts[1].toDouble() * 1000.0).toLong()
                3 -> parts[0].toLong() * 3_600_000L + parts[1].toLong() * 60_000L + (parts[2].toDouble() * 1000.0).toLong()
                else -> null
            }
        }.getOrNull()?.coerceAtLeast(0L)
    }

    private fun unescapeXml(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")

    private fun extractWordSpans(body: String): Triple<List<LyricWord>, String, String> {
        val words = mutableListOf<LyricWord>()
        var translation = ""
        var romanization = ""
        val spanMatches = SPAN_TAG.findAll(body).toList()

        for (i in spanMatches.indices) {
            val sMatch = spanMatches[i]
            val sAttrs = sMatch.groupValues[1]
            val sContent = unescapeXml(HTML_TAG.replace(sMatch.groupValues[2], ""))
            val role = ATTR_ROLE.find(sAttrs)?.groupValues?.get(1).orEmpty()
            if (role.equals("x-translation", ignoreCase = true)) {
                if (sContent.isNotBlank()) translation = sContent.trim()
                continue
            }
            if (role.equals("x-roman", ignoreCase = true)) {
                if (sContent.isNotBlank()) romanization = sContent.trim()
                continue
            }
            val wStart = ATTR_BEGIN.find(sAttrs)?.groupValues?.get(1)?.let(::parseClockMs) ?: continue
            val wEnd = ATTR_END.find(sAttrs)?.groupValues?.get(1)?.let(::parseClockMs) ?: (wStart + 200L)
            val wDur = (wEnd - wStart).coerceAtLeast(1L)
            if (sContent.isNotEmpty()) {
                // Preserve single ASCII space between English/Latin word spans if present in raw TTML.
                val nextMatch = spanMatches.getOrNull(i + 1)
                val trailingGap = if (nextMatch != null && nextMatch.range.first > sMatch.range.last + 1) {
                    val between = body.substring(sMatch.range.last + 1, nextMatch.range.first)
                    if (!between.contains('\n') && !between.contains('\r') && between.contains(' ') && !sContent.endsWith(' ')) " " else ""
                } else ""
                words += LyricWord(wStart, wDur, sContent + trailingGap)
            }
        }
        return Triple(words, translation, romanization)
    }

    fun parseLines(ttml: String): List<LyricLine> {
        if (ttml.isBlank() || !ttml.contains("<p", ignoreCase = true)) return emptyList()
        val headTranslations = extractHeadKeyedMap(ttml, TRANSLATION_BLOCK, preferChinese = true)
        val headTransliterations = extractHeadKeyedMap(ttml, TRANSLITERATION_BLOCK, preferChinese = false)
        val result = mutableListOf<LyricLine>()
        var primaryAgent: String? = null

        for (pMatch in P_TAG.findAll(ttml)) {
            val pAttrs = pMatch.groupValues[1]
            val rawBody = pMatch.groupValues[2]
            val pStart = ATTR_BEGIN.find(pAttrs)?.groupValues?.get(1)?.let(::parseClockMs) ?: continue
            val pEnd = ATTR_END.find(pAttrs)?.groupValues?.get(1)?.let(::parseClockMs) ?: (pStart + 3_000L)
            val agent = ATTR_AGENT.find(pAttrs)?.groupValues?.get(1)?.trim().orEmpty()
            if (agent.isNotEmpty() && primaryAgent == null) {
                primaryAgent = agent
            }
            val isDuet = agent.isNotEmpty() && (
                agent.equals("v2", ignoreCase = true) ||
                    (primaryAgent != null && !agent.equals(primaryAgent, ignoreCase = true))
            )

            // Extract any background vocal spans (`ttm:role="x-bg"`) before parsing main vocal spans
            val bgLines = mutableListOf<LyricLine>()
            val mainBody = BG_SPAN_TAG.replace(rawBody) { bgMatch ->
                val bgAttrs = bgMatch.groupValues[1]
                val bgInner = bgMatch.groupValues[2]
                val bgStart = ATTR_BEGIN.find(bgAttrs)?.groupValues?.get(1)?.let(::parseClockMs) ?: pStart
                val bgEnd = ATTR_END.find(bgAttrs)?.groupValues?.get(1)?.let(::parseClockMs) ?: pEnd
                val (bgWords, bgTrans, bgRoman) = extractWordSpans(bgInner)
                val bgText = if (bgWords.isNotEmpty()) {
                    bgWords.joinToString("") { it.text }.trim()
                } else {
                    unescapeXml(HTML_TAG.replace(bgInner, "")).trim()
                }
                if (bgText.isNotBlank()) {
                    val effectiveStart = bgWords.firstOrNull()?.startMs ?: bgStart
                    val effectiveEnd = bgWords.lastOrNull()?.let { it.startMs + it.durationMs } ?: bgEnd
                    bgLines += LyricLine(
                        timeMs = effectiveStart,
                        text = bgText,
                        translation = bgTrans,
                        words = bgWords,
                        endTimeMs = effectiveEnd,
                        isDuet = isDuet,
                        isBg = true,
                        romanization = bgRoman,
                    )
                }
                ""
            }

            val pKey = ATTR_ITUNES_KEY.find(pAttrs)?.groupValues?.get(1)?.trim().orEmpty()
            val (words, inlineTranslation, inlineRomanization) = extractWordSpans(mainBody)
            val translation = inlineTranslation.ifBlank { if (pKey.isNotEmpty()) headTranslations[pKey].orEmpty() else "" }
            val romanization = inlineRomanization.ifBlank { if (pKey.isNotEmpty()) headTransliterations[pKey].orEmpty() else "" }
            val cleanWords = if (words.isNotEmpty() && words.last().text.endsWith(" ")) {
                words.dropLast(1) + words.last().copy(text = words.last().text.trimEnd())
            } else words

            val lineText = if (cleanWords.isNotEmpty()) {
                cleanWords.joinToString("") { it.text }
            } else {
                unescapeXml(HTML_TAG.replace(mainBody, "")).trim()
            }

            if (lineText.isNotBlank()) {
                result += LyricLine(
                    timeMs = pStart,
                    text = lineText,
                    translation = translation,
                    words = cleanWords,
                    endTimeMs = pEnd,
                    isDuet = isDuet,
                    isBg = false,
                    romanization = romanization,
                )
            }
            result += bgLines
        }

        return result.sortedWith(compareBy<LyricLine> { it.timeMs }.thenBy { if (it.isBg) 1 else 0 })
    }

    fun toLyricsResult(ttml: String): LyricsResult? {
        val lines = parseLines(ttml)
        if (lines.isEmpty()) return null
        val yrcLines = mutableListOf<String>()
        val lrcLines = mutableListOf<String>()
        val transLines = mutableListOf<String>()

        for (line in lines) {
            if (line.isBg) continue
            val min = line.timeMs / 60_000L
            val sec = (line.timeMs % 60_000L) / 1_000L
            val ms = line.timeMs % 1_000L
            val ts = "[%02d:%02d.%03d]".format(min, sec, ms)
            lrcLines += "$ts${line.text}"
            if (line.words.isNotEmpty()) {
                val dur = (line.endTimeMs - line.timeMs).coerceAtLeast(1L)
                val tokens = buildString {
                    for (w in line.words) {
                        append('(').append(w.startMs).append(',').append(w.durationMs).append(",0)").append(w.text)
                    }
                }
                yrcLines += "[${line.timeMs},$dur]$tokens"
            }
            if (line.translation.isNotBlank()) {
                transLines += "$ts${line.translation}"
            }
        }

        if (lrcLines.isEmpty()) return null
        return LyricsResult(
            text = lrcLines.joinToString("\n"),
            synced = true,
            source = LyricsSource.AMLL,
            translatedText = transLines.joinToString("\n"),
            wordSyncedText = yrcLines.joinToString("\n"),
            ttmlText = ttml,
        )
    }
}

internal object LyricsMatcher {
    private val TITLE_DECORATION = Regex(
        "\\s*[(\\[（【](?:feat\\.?|ft\\.?|live|remix|remaster(?:ed)?|explicit|official|hq|flac|mp3|ver\\.?|version|edit|single|album|ost|伴奏|纯音乐|翻自|原唱|完整版|现场版|电影|电视剧|影视|主题曲|片尾曲|插曲)[^)\\]）】]*[)\\]）】]",
        RegexOption.IGNORE_CASE,
    )
    private val UNKNOWN_ARTISTS = setOf("", "未知音乐人", "<unknown>", "unknown", "unknown artist", "various artists")
    private val ARTIST_SPLIT = Regex("[/,&、;；]|\\s+(?:feat\\.?|ft\\.?|x|&)\\s+", RegexOption.IGNORE_CASE)
    private val VARIANT_MARKERS = listOf(
        "dj", "live", "现场", "remix", "剪辑", "加速", "降调", "变速", "sped up", "slowed",
        "伴奏", "纯音乐", "instrumental", "翻唱", "翻自", "cover", "tv size", "short ver",
        "radio edit", "acoustic", "demo", "抖音", "片段", "铃声", "夜店", "串烧",
    )

    private fun variantTags(raw: String): Set<String> {
        val lower = raw.lowercase()
        return VARIANT_MARKERS.filterTo(HashSet()) { marker ->
            if (marker.all { it in 'a'..'z' || it == ' ' }) {
                Regex("(^|[^a-z])" + Regex.escape(marker) + "($|[^a-z])").containsMatchIn(lower)
            } else {
                marker in lower
            }
        }
    }

    private val TRAILING_PARENS = Regex("""\s*(?:\([^()]*\)|\[[^\[\]]*\]|（[^（）]*）|【[^【】]*】)\s*$""")

    fun cleanTitle(raw: String): String =
        raw.replace(TITLE_DECORATION, "").trim().ifBlank { raw.trim() }

    private fun stripAllTrailingParens(raw: String): String {
        var cur = cleanTitle(raw)
        repeat(3) {
            val next = cur.replace(TRAILING_PARENS, "").trim()
            if (next.isBlank() || next == cur) return cur
            cur = next
        }
        return cur
    }

    fun cleanArtist(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.lowercase() in UNKNOWN_ARTISTS) "" else trimmed
    }

    private fun splitArtists(raw: String): List<String> =
        raw.split(ARTIST_SPLIT).map { SongInfoMatch.normalize(it) }.filter { it.isNotBlank() }

    /**
     * Practical yet accurate lyrics candidate matcher:
     * - Strips OST/drama/anime/subtitle parentheticals when comparing base titles (e.g. "孤勇者 (《双城之战》主题曲)" <-> "孤勇者").
     * - Supports multi-artist aliases (e.g. "G.E.M. 邓紫棋" <-> "邓紫棋") and Traditional/Simplified Chinese equivalence.
     * - Tolerates realistic cross-platform duration differences (up to 35s) while still rejecting short clips or DJ/Remix variants.
     */
    fun choose(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        candidates: List<SongCandidate>,
    ): SongCandidate? {
        if (candidates.isEmpty()) return null
        val targetTitle = SongInfoMatch.normalize(cleanTitle(title))
        val targetBaseTitle = SongInfoMatch.normalize(stripAllTrailingParens(title))
        if (targetTitle.isBlank() && targetBaseTitle.isBlank()) return null

        val cleanedArtist = cleanArtist(artist)
        val targetArtistFull = SongInfoMatch.normalize(cleanedArtist)
        val targetArtistTokens = splitArtists(cleanedArtist)
        val targetAlbum = SongInfoMatch.normalize(album)

        var best: SongCandidate? = null
        var bestScore = Int.MIN_VALUE

        for (candidate in candidates) {
            if (candidate.id <= 0L) continue
            val candTitle = SongInfoMatch.normalize(cleanTitle(candidate.title))
            val candBaseTitle = SongInfoMatch.normalize(stripAllTrailingParens(candidate.title))
            if (candTitle.isBlank()) continue

            val titleExact = candTitle == targetTitle ||
                (targetBaseTitle.isNotBlank() && candBaseTitle == targetBaseTitle)
            val titleNear = if (!titleExact) {
                val a = targetBaseTitle.ifBlank { targetTitle }
                val b = candBaseTitle.ifBlank { candTitle }
                val minLen = minOf(a.length, b.length)
                val maxLen = maxOf(a.length, b.length)
                minLen >= 2 && (minLen.toFloat() / maxLen.toFloat()) >= 0.55f &&
                    (b.startsWith(a) || a.startsWith(b))
            } else false

            if (!titleExact && !titleNear) continue

            val candArtistsJoined = SongInfoMatch.normalize(candidate.artists.joinToString("/"))
            val candArtistTokens = candidate.artists.flatMap { splitArtists(it) }

            val artistScore: Int
            if (targetArtistFull.isNotBlank()) {
                val exactArtist = candArtistsJoined == targetArtistFull ||
                    candArtistTokens.any { it == targetArtistFull } ||
                    (targetArtistTokens.isNotEmpty() && targetArtistTokens.any { t -> candArtistTokens.any { it == t } })
                val partialArtist = !exactArtist && (
                    (targetArtistFull.length >= 2 && candArtistTokens.any { c ->
                        c.length >= 2 && (c.contains(targetArtistFull) || targetArtistFull.contains(c))
                    }) ||
                    targetArtistTokens.any { t ->
                        t.length >= 2 && candArtistTokens.any { c ->
                            c.length >= 2 && (c.contains(t) || t.contains(c))
                        }
                    }
                )
                if (!exactArtist && !partialArtist) continue
                artistScore = if (exactArtist) 80 else 50
            } else {
                // Unknown artist: strictly require exact title AND tight duration match to avoid mismatches.
                if (!titleExact) continue
                if (durationMs <= 0L || candidate.durationMs <= 0L || abs(candidate.durationMs - durationMs) > 5_000L) continue
                artistScore = 20
            }

            val durationScore = if (durationMs > 0L && candidate.durationMs > 0L) {
                val diff = abs(candidate.durationMs - durationMs)
                when {
                    diff <= 2_000L -> 80
                    diff <= 5_000L -> 55
                    diff <= 12_000L -> 35
                    diff <= 25_000L -> 15
                    diff <= 38_000L && titleExact -> 0
                    else -> continue // Reject cut/edited/live/remix versions with large duration mismatch
                }
            } else 10

            val targetVariants = variantTags(title)
            val candVariants = variantTags(candidate.title)
            val variantScore = when {
                targetVariants.isEmpty() && candVariants.isNotEmpty() -> -120 // Strongly reject DJ/Live/Remix/Cut when target is original!
                targetVariants.isNotEmpty() && candVariants.any { it in targetVariants } -> 30
                targetVariants.isNotEmpty() && candVariants.isEmpty() -> -40
                else -> 0
            }

            val titleScore = if (titleExact) 100 else 65
            val albumScore = if (targetAlbum.isNotBlank() && SongInfoMatch.normalize(candidate.album) == targetAlbum) 20 else 0
            val total = titleScore + artistScore + durationScore + albumScore + variantScore
            if (total < 115) continue
            if (total > bestScore) {
                bestScore = total
                best = candidate
            }
        }
        return best
    }
}

class LyricsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val lyricsDir = File(appContext.filesDir, "lyrics")
    private val legacyStorage = appContext.getSharedPreferences("saved_lyrics", Context.MODE_PRIVATE)
    private val cache = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, SavedRecord>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SavedRecord>?) = size > 64
    })
    private val failedUntil = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 64
    })

    suspend fun saved(title: String, artist: String, duration: Long, album: String = "", id: Long? = null): LyricsResult? = withContext(Dispatchers.IO) {
        readSavedByKeys(LyricsIdentity.lookupKeys(title, artist, album, duration, id))?.result
    }

    fun hasCachedLyrics(title: String, artist: String, album: String, duration: Long, id: Long? = null): Boolean {
        val rec = readSavedByKeys(LyricsIdentity.lookupKeys(title, artist, album, duration, id)) ?: return false
        return rec.manualOverride || LyricTimeline.hasSyncedTimeline(rec.result)
    }

    fun exportRawCachedLyricJson(
        title: String,
        artist: String,
        album: String = "",
        duration: Long = 0L,
        id: Long? = null,
    ): String? = runCatching {
        val keys = LyricsIdentity.lookupKeys(title, artist, album, duration, id)
        for (k in keys) {
            val f = lyricFile(k)
            if (f.isFile && f.length() in 1L..512_000L) {
                return@runCatching String(AtomicFile(f).readFully(), Charsets.UTF_8)
            }
        }
        null
    }.getOrNull()

    fun importRawCachedLyricJson(
        title: String,
        artist: String,
        album: String = "",
        duration: Long = 0L,
        id: Long? = null,
        rawJson: String,
    ): Boolean = runCatching {
        if (rawJson.isBlank() || rawJson.length > 512_000) return@runCatching false
        val parsed = parseSavedJson(rawJson) ?: return@runCatching false
        lyricsDir.mkdirs()
        val keys = LyricsIdentity.lookupKeys(title, artist, album, duration, id).distinct().take(3)
        if (keys.isEmpty()) return@runCatching false
        val bytes = rawJson.toByteArray(Charsets.UTF_8)
        for (k in keys) {
            cache[k] = parsed
            val atomic = AtomicFile(lyricFile(k))
            val fos = atomic.startWrite()
            try {
                fos.write(bytes)
                atomic.finishWrite(fos)
            } catch (t: Throwable) {
                atomic.failWrite(fos)
                throw t
            }
        }
        true
    }.getOrDefault(false)

    fun cachedCount(): Int =
        lyricsDir.listFiles()?.count { it.isFile && it.name.endsWith(".json") } ?: 0

    fun diskCacheBytes(): Long =
        lyricsDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    fun clearCache() {
        cache.clear()
        failedUntil.clear()
        lyricsDir.listFiles()?.forEach { runCatching { it.delete() } }
        legacyStorage.edit().clear().apply()
    }

    companion object {
        // Bumped to 9 so cached entries cleanly store native AMLL TTML (duets, x-bg, exact endTimeMs).
        private const val CACHE_SCHEMA_VERSION = 13
        private val AMLL_TTML_MIRRORS = listOf(
            "https://amll-ttml-db.gbclstudio.cn/ncm-lyrics/%d.ttml",
            "https://amlldb.bikonoo.com/ncm-lyrics/%d.ttml",
            "https://amll.mirror.dimeta.top/api/db/ncm-lyrics/%d.ttml",
            "https://cdn.jsdelivr.net/gh/amll-dev/amll-ttml-db@main/ncm-lyrics/%d.ttml",
            "https://raw.githubusercontent.com/amll-dev/amll-ttml-db/refs/heads/main/ncm-lyrics/%d.ttml",
        )
    }

    private fun lyricFile(key: String): File = File(lyricsDir, "$key.json")

    private data class SavedRecord(
        val result: LyricsResult,
        val version: Int,
        val manualOverride: Boolean = false,
        val wordLookupDone: Boolean = false,
    )

    private fun parseSavedJson(raw: String): SavedRecord? = runCatching {
        val json = JSONObject(raw)
        val source = runCatching { LyricsSource.valueOf(json.getString("source")) }.getOrDefault(LyricsSource.LRCLIB)
        val result = LyricsResult(
            text = json.getString("text"),
            synced = json.getBoolean("synced"),
            source = source,
            translatedText = json.optString("translatedText"),
            wordSyncedText = json.optString("wordSyncedText"),
            ttmlText = json.optString("ttmlText"),
            romanizationText = json.optString("romanizationText"),
        )
        SavedRecord(
            result = result,
            version = json.optInt("v", 1),
            manualOverride = json.optBoolean("manual", false),
            wordLookupDone = json.optBoolean("wordChecked", false),
        )
    }.getOrNull()

    private fun readSavedRecord(key: String): SavedRecord? {
        cache[key]?.let { return it }
        val file = lyricFile(key)
        val fromFile = if (file.isFile) {
            runCatching { parseSavedJson(String(AtomicFile(file).readFully(), Charsets.UTF_8)) }.getOrNull()
        } else null
        if (fromFile != null) {
            if (fromFile.version >= CACHE_SCHEMA_VERSION || fromFile.manualOverride) {
                cache[key] = fromFile
                return fromFile
            }
            // Outdated schema: ignore stale disk record so it gets accurately re-matched / upgraded.
            return null
        }
        val fromLegacy = legacyStorage.getString(key, null)?.let(::parseSavedJson)
        if (fromLegacy != null) {
            save(key, fromLegacy.result, fromLegacy.manualOverride)
            legacyStorage.edit().remove(key).apply()
            return fromLegacy
        }
        return null
    }

    private fun readSavedByKeys(keys: List<String>): SavedRecord? {
        for (k in keys) {
            readSavedRecord(k)?.let { return it }
        }
        return null
    }

    private fun readSaved(key: String): LyricsResult? = readSavedRecord(key)?.result

    suspend fun findLyrics(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        cloudSongId: Long? = null,
        official: LyricsResult? = null,
        forceRefresh: Boolean = false,
        preferWordSynced: Boolean = true,
        localFilePath: String? = null,
        localContentUri: String? = null,
        bypassLocalForWordUpgrade: Boolean = false,
    ): LyricsResult? = withContext(Dispatchers.IO) {
        val allKeys = LyricsIdentity.lookupKeys(title, artist, album, durationMs, cloudSongId)
        val key = allKeys.first()
        val record = readSavedByKeys(allKeys)
        if (!forceRefresh && record != null && record.manualOverride) {
            return@withContext record.result
        }

        // Check local sidecar / embedded lyrics first (instant disk read, ~1ms)
        val localLyrics = if (!localFilePath.isNullOrBlank() || !localContentUri.isNullOrBlank()) {
            LocalLyricsReader.read(appContext, localFilePath, localContentUri)
        } else null
        val localHasWords = LyricTimeline.hasWordSyncedContent(localLyrics)

        val localHasTimeline = LyricTimeline.hasSyncedTimeline(localLyrics)
        // Use local lyrics immediately ONLY if they actually have a synced timeline AND:
        // - already have word-by-word timings, OR
        // - user does NOT prefer word-synced lyrics (and isn't explicitly upgrading)
        if (localLyrics != null && localHasTimeline && !bypassLocalForWordUpgrade && (localHasWords || !preferWordSynced)) {
            if (record == null || record.result != localLyrics) {
                saveAllKeys(allKeys, localLyrics, manualOverride = false, wordLookupDone = localHasWords)
            }
            return@withContext localLyrics
        }

        if (official != null && official.text.isNotBlank()) {
            val officialHasWords = LyricTimeline.hasWordSyncedContent(official)
            if (!preferWordSynced || officialHasWords) {
                save(key, official, manualOverride = false)
                return@withContext official
            }
        }

        val saved = record?.result ?: localLyrics ?: official
        val savedHasTimeline = LyricTimeline.hasSyncedTimeline(saved)
        if (!forceRefresh) {
            if (failedUntil[key]?.let { it > System.currentTimeMillis() } == true) return@withContext saved
            if (saved != null && savedHasTimeline) {
                val hasWords = LyricTimeline.hasWordSyncedContent(saved)
                val alreadyCheckedWords = record?.wordLookupDone == true
                if (!preferWordSynced || hasWords || alreadyCheckedWords) {
                    return@withContext saved
                }
            }
        } else {
            failedUntil.remove(key)
        }

        val (effTitle, effArtist) = TitleArtistParser.split(title, artist)
        val searchTitle = effTitle.ifBlank { title }
        val searchArtist = effArtist.ifBlank { artist }

        // Fast parallel multi-source race: starts ALL domestic & global word-synced sources immediately
        // and returns early once a valid word-synced result arrives (instead of blocking on slow mirrors).
        val fetched = coroutineScope {
            val ch = kotlinx.coroutines.channels.Channel<Pair<Int, LyricsResult?>>(capacity = 8)
            var pending = 0
            val jobs = ArrayList<kotlinx.coroutines.Job>()
            fun launchSource(priority: Int, timeoutMs: Long, block: suspend () -> LyricsResult?) {
                pending++
                jobs += launch {
                    val res = withTimeoutOrNull(timeoutMs) { runCatching { block() }.getOrNull() }
                    ch.send(priority to res)
                }
            }

            // Priority 0=Apple, 1=AMLL, 2=QQ(vkeys YRC), 3=NetEase(YRC), 4=Kugou(KRC), 5=vkeys WY
            launchSource(0, 3_600L) { appleMusicLyricsPlus(searchTitle, searchArtist, album, durationMs) }
            launchSource(2, 3_800L) { vkeysQqLyrics(searchTitle, searchArtist) }
            launchSource(4, 3_800L) { kugouLyrics(searchTitle, searchArtist, album, durationMs, preferWordSynced) }
            launchSource(3, 4_200L) {
                val cid = cloudSongId?.takeIf { it > 0L } ?: withTimeoutOrNull(2_400L) {
                    matchCloudSong(searchTitle, searchArtist, album, durationMs)
                }
                if (cid != null && cid > 0L) {
                    if (preferWordSynced) {
                        val amll = withTimeoutOrNull(1_800L) { amllTtmlLyricsParallel(cid) }
                        if (amll != null && LyricTimeline.hasWordSyncedContent(amll)) {
                            ch.send(1 to amll)
                        }
                    }
                    cloudLyrics(cid, preferWordSynced)
                } else null
            }

            val collected = ArrayList<Pair<Int, LyricsResult>>()
            var bestWordPriority = Int.MAX_VALUE
            var bestWord: LyricsResult? = null
            var received = 0
            var earlyDeadlineMs = Long.MAX_VALUE

            while (received < pending) {
                val remainingMs = if (bestWord != null) (earlyDeadlineMs - System.currentTimeMillis()).coerceAtLeast(1L) else 4_500L
                val pair = withTimeoutOrNull(remainingMs) { ch.receive() } ?: break
                received++
                val (prio, res) = pair
                if (res != null) {
                    collected.add(prio to res)
                    if (preferWordSynced && LyricTimeline.hasWordSyncedContent(res) && prio < bestWordPriority) {
                        bestWordPriority = prio
                        bestWord = res
                        // Give higher-priority fast sources a short 380ms window, then finish!
                        earlyDeadlineMs = minOf(earlyDeadlineMs, System.currentTimeMillis() + 380L)
                    }
                }
            }
            // Also drain any already-sent items (e.g. extra AMLL emission) without blocking
            while (true) {
                val pair = ch.tryReceive().getOrNull() ?: break
                val (prio, res) = pair
                if (res != null) {
                    collected.add(prio to res)
                    if (preferWordSynced && LyricTimeline.hasWordSyncedContent(res) && prio < bestWordPriority) {
                        bestWordPriority = prio
                        bestWord = res
                    }
                }
            }
            jobs.forEach { it.cancel() }
            ch.close()

            val ordered = collected.sortedBy { it.first }.map { it.second }
            val syncedLocal = localLyrics?.takeIf { localHasTimeline && !bypassLocalForWordUpgrade }
            val syncedPrimary = ordered.firstOrNull { LyricTimeline.hasSyncedTimeline(it) }
            var winner: LyricsResult? = when {
                bestWord != null -> {
                    if (bestWord.translatedText.isBlank()) {
                        val transDonor = ordered.firstOrNull { it.translatedText.isNotBlank() }
                        if (transDonor != null) mergeLyrics(bestWord, transDonor) else bestWord
                    } else bestWord
                }
                syncedLocal != null -> syncedLocal
                syncedPrimary != null -> {
                    if (syncedPrimary.translatedText.isBlank()) {
                        val transDonor = ordered.firstOrNull { it.translatedText.isNotBlank() }
                        if (transDonor != null) mergeLyrics(syncedPrimary, transDonor) else syncedPrimary
                    } else syncedPrimary
                }
                else -> null
            }

            // Supplement missing translations from QQ Music for non-Chinese songs when primary sources lacked tlyric
            if (winner != null && winner.translatedText.isBlank()) {
                val sample = winner.text.ifBlank { winner.wordSyncedText }
                val hasForeign = sample.any { ch2 ->
                    ch2 in 'A'..'Z' || ch2 in 'a'..'z' || ch2 in '぀'..'ヿ' || ch2 in '가'..'힯'
                }
                if (hasForeign) {
                    val qqTrans = withTimeoutOrNull(2_400L) { qqMusicLyrics(searchTitle, searchArtist, album, durationMs) }
                    if (qqTrans != null && qqTrans.translatedText.isNotBlank()) {
                        winner = mergeLyrics(winner, qqTrans)
                    }
                }
            }

            // Fast parallel fallback to QQ Music / VKeys NetEase / GD Studio / LrcApi / LRCLIB
            if (winner == null || !LyricTimeline.hasSyncedTimeline(winner)) {
                val qqJob = async { withTimeoutOrNull(3_800L) { qqMusicLyrics(searchTitle, searchArtist, album, durationMs) } }
                val vkeysWyJob = async { withTimeoutOrNull(3_800L) { vkeysNetEaseLyrics(searchTitle, searchArtist, cloudSongId) } }
                val gdJob = async { withTimeoutOrNull(3_800L) { gdStudioLyrics(searchTitle, searchArtist) } }
                val lrcApiJob = async { withTimeoutOrNull(3_500L) { lrcApiLyrics(searchTitle, searchArtist, album) } }
                val lrclibJob = async { withTimeoutOrNull(3_500L) { otherLyrics(searchTitle, searchArtist, album, durationMs) } }
                val cands = listOfNotNull(qqJob.await(), vkeysWyJob.await(), gdJob.await(), lrcApiJob.await(), lrclibJob.await())
                winner = cands.firstOrNull { LyricTimeline.hasSyncedTimeline(it) }
                    ?: winner
                    ?: cands.firstOrNull()
                    ?: ordered.firstOrNull()
            }
            winner
        }

        val fetchedHasTimeline = LyricTimeline.hasSyncedTimeline(fetched)
        val result = when {
            preferWordSynced && fetched != null && LyricTimeline.hasWordSyncedContent(fetched) -> fetched
            fetchedHasTimeline && !savedHasTimeline -> fetched
            savedHasTimeline && !fetchedHasTimeline -> saved
            fetched != null && saved != null && !LyricTimeline.hasWordSyncedContent(fetched) && LyricTimeline.hasWordSyncedContent(saved) -> saved
            else -> mergeLyrics(fetched, saved)
        }
        coroutineContext.ensureActive()
        if (result != null) {
            val resultHasTimeline = LyricTimeline.hasSyncedTimeline(result)
            val normalized = if (result.synced != resultHasTimeline) result.copy(synced = resultHasTimeline) else result
            val needPersist = normalized != saved || (preferWordSynced && record?.wordLookupDone != true)
            if (needPersist && resultHasTimeline) {
                // Only permanently lock disk cache when the lyric actually has a valid synced timeline!
                saveAllKeys(allKeys, normalized, manualOverride = false, wordLookupDone = preferWordSynced)
            }
            return@withContext normalized
        } else {
            failedUntil[key] = System.currentTimeMillis() + 5_000L
        }
        result
    }

    suspend fun saveManualOverride(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        cloudSongId: Long? = null,
        result: LyricsResult,
    ) = withContext(Dispatchers.IO) {
        val allKeys = LyricsIdentity.lookupKeys(title, artist, album, durationMs, cloudSongId)
        allKeys.forEach { failedUntil.remove(it) }
        saveAllKeys(allKeys, result, manualOverride = true, wordLookupDone = true)
    }

    suspend fun clearManualOverride(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        cloudSongId: Long? = null,
    ) = withContext(Dispatchers.IO) {
        val allKeys = LyricsIdentity.lookupKeys(title, artist, album, durationMs, cloudSongId)
        for (k in allKeys) {
            cache.remove(k)
            failedUntil.remove(k)
            runCatching { lyricFile(k).delete() }
        }
    }

    /**
     * Probes local lyrics plus all online lyric providers in parallel so the user can inspect each source
     * along with whether it provides word-by-word (逐字) or line-by-line (逐行) lyrics.
     */
    /**
     * Fetches Apple Music syllable-synced TTML lyrics (and built-in translations/duets)
     * from multi-mirror open-source LyricsPlus (KPOE) endpoints without requiring API keys.
     */
    private suspend fun appleMusicLyricsPlus(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
    ): LyricsResult? {
        if (title.isBlank()) return null
        val qTitle = URLEncoder.encode(title.trim(), "UTF-8")
        val qArtist = URLEncoder.encode(artist.trim(), "UTF-8")
        val qAlbum = URLEncoder.encode(album.trim(), "UTF-8")
        val durSec = (durationMs / 1_000L).takeIf { it > 0L }
        val durParam = if (durSec != null) "&duration=$durSec" else ""
        val query = "/v1/ttml/get?title=$qTitle&artist=$qArtist&album=$qAlbum$durParam&source=apple,lyricsplus"
        val mirrors = listOf(
            "https://lyricsplus.binimum.org",
            "https://lyricsplus.atomix.one",
            "https://lyricsplus.prjktla.workers.dev",
            "https://lyricsplus-seven.vercel.app",
        )
        return coroutineScope {
            val ch = kotlinx.coroutines.channels.Channel<LyricsResult?>(capacity = mirrors.size)
            val jobs = mirrors.map { base ->
                launch {
                    val res = runCatching {
                        val raw = getText("$base$query", connectMs = 1_800, readMs = 2_400) ?: return@runCatching null
                        val ttml = when {
                            raw.trimStart().startsWith("<") -> raw
                            raw.trimStart().startsWith("{") -> {
                                val obj = JSONObject(raw)
                                obj.optString("ttml").ifBlank { obj.optString("lyrics") }
                            }
                            else -> ""
                        }
                        if (ttml.isNotBlank() && ttml.contains("<p", ignoreCase = true)) {
                            TtmlParser.toLyricsResult(ttml)?.copy(source = LyricsSource.APPLE_MUSIC)
                        } else null
                    }.getOrNull()
                    ch.send(res)
                }
            }
            var winner: LyricsResult? = null
            repeat(mirrors.size) {
                val res = ch.receive()
                if (res != null && winner == null) {
                    winner = res
                    jobs.forEach { it.cancel() }
                    ch.close()
                    return@coroutineScope winner
                }
            }
            ch.close()
            winner
        }
    }

    private suspend fun getText(urlStr: String, connectMs: Int = 3_000, readMs: Int = 4_000): String? {
        coroutineContext.ensureActive()
        val conn = runCatching { URL(urlStr).openConnection() as HttpURLConnection }.getOrNull() ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = connectMs
            conn.readTimeout = readMs
            conn.setRequestProperty("User-Agent", "CloudWristMusic/1.0")
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { String(it.readBounded(1_048_576), Charsets.UTF_8) }
        } catch (_: Exception) {
            coroutineContext.ensureActive()
            null
        } finally {
            conn.disconnect()
        }
    }

    suspend fun probeAllSources(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        cloudSongId: Long? = null,
        official: LyricsResult? = null,
        localFilePath: String? = null,
        localContentUri: String? = null,
    ): List<LyricSourceCandidate> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        coroutineScope {
            val localJob = async {
                if (!localFilePath.isNullOrBlank() || !localContentUri.isNullOrBlank()) {
                    LocalLyricsReader.read(appContext, localFilePath, localContentUri)
                } else null
            }
            val resolvedCloudId = cloudSongId ?: matchCloudSong(title, artist, album, durationMs)
            val appleJob = async {
                withTimeoutOrNull(3_200L) { appleMusicLyricsPlus(title, artist, album, durationMs) }
            }
            val amllJob = async {
                if (resolvedCloudId != null && resolvedCloudId > 0L) amllTtmlLyrics(resolvedCloudId) else null
            }
            val cloudJob = async {
                (if (resolvedCloudId != null && resolvedCloudId > 0L) cloudLyrics(resolvedCloudId, preferWordSynced = true) else null) ?: vkeysNetEaseLyrics(title, artist, resolvedCloudId) ?: gdStudioLyrics(title, artist)
            }
            val kugouJob = async { kugouLyrics(title, artist, album, durationMs, preferWordSynced = true) }
            val qqJob = async { vkeysQqLyrics(title, artist) ?: qqMusicLyrics(title, artist, album, durationMs) }
            val lrcApiJob = async { lrcApiLyrics(title, artist, album) }
            val lrclibJob = async { otherLyrics(title, artist, album, durationMs) }

            val localRes = localJob.await()
            val appleRes = appleJob.await()
            val amllRes = amllJob.await()
            val cloudRes = cloudJob.await()
            val kugouRes = kugouJob.await()
            val qqRes = qqJob.await()
            val lrcApiRes = lrcApiJob.await()
            val lrclibRes = lrclibJob.await()

            buildList {
                if (localRes != null) {
                    add(LyricSourceCandidate(LyricsSource.LOCAL, localRes, LyricTimeline.hasWordSyncedContent(localRes)))
                }
                if (official != null && official.text.isNotBlank()) {
                    add(LyricSourceCandidate(LyricsSource.CLOUD_APP, official, LyricTimeline.hasWordSyncedContent(official)))
                }
                val probeTransDonor = listOfNotNull(amllRes, cloudRes, qqRes, kugouRes)
                    .firstOrNull { it.translatedText.isNotBlank() }
                val enrichedApple = if (appleRes != null && appleRes.translatedText.isBlank() && probeTransDonor != null) {
                    mergeLyrics(appleRes, probeTransDonor)?.copy(source = LyricsSource.APPLE_MUSIC) ?: appleRes
                } else appleRes
                val enrichedAmll = if (amllRes != null && amllRes.translatedText.isBlank() && probeTransDonor != null) {
                    mergeLyrics(amllRes, probeTransDonor)?.copy(source = LyricsSource.AMLL) ?: amllRes
                } else amllRes
                add(LyricSourceCandidate(LyricsSource.APPLE_MUSIC, enrichedApple, LyricTimeline.hasWordSyncedContent(enrichedApple)))
                add(LyricSourceCandidate(LyricsSource.AMLL, enrichedAmll, LyricTimeline.hasWordSyncedContent(enrichedAmll)))
                add(LyricSourceCandidate(LyricsSource.CLOUD_ONLINE, cloudRes, LyricTimeline.hasWordSyncedContent(cloudRes)))
                add(LyricSourceCandidate(LyricsSource.KUGOU, kugouRes, LyricTimeline.hasWordSyncedContent(kugouRes)))
                add(LyricSourceCandidate(LyricsSource.QQ_MUSIC, qqRes, LyricTimeline.hasWordSyncedContent(qqRes)))
                add(LyricSourceCandidate(LyricsSource.LRCAPI, lrcApiRes, LyricTimeline.hasWordSyncedContent(lrcApiRes)))
                add(LyricSourceCandidate(LyricsSource.LRCLIB, lrclibRes, LyricTimeline.hasWordSyncedContent(lrclibRes)))
            }
        }
    }

    private fun mergeLyrics(primary: LyricsResult?, secondary: LyricsResult?): LyricsResult? {
        if (primary == null) return secondary
        if (secondary == null) return primary
        val bestTtml = primary.ttmlText.ifBlank { secondary.ttmlText }
        val bestWords = primary.wordSyncedText.ifBlank { secondary.wordSyncedText }
        val primaryTransCount = LyricTimeline.parseTranslations(primary.translatedText).size
        val secondaryTransCount = LyricTimeline.parseTranslations(secondary.translatedText).size
        val bestTranslation = when {
            primaryTransCount >= secondaryTransCount && primaryTransCount > 0 -> primary.translatedText
            secondaryTransCount > 0 -> secondary.translatedText
            else -> primary.translatedText.ifBlank { secondary.translatedText }
        }
        val bestRomanization = primary.romanizationText.ifBlank { secondary.romanizationText }
        val bestText = primary.text.ifBlank { secondary.text }
        val bestSource = when {
            primary.source == LyricsSource.APPLE_MUSIC -> LyricsSource.APPLE_MUSIC
            bestTtml.isNotBlank() && secondary.source == LyricsSource.APPLE_MUSIC && primary.ttmlText.isBlank() -> LyricsSource.APPLE_MUSIC
            bestTtml.isNotBlank() -> LyricsSource.AMLL
            else -> primary.source
        }
        return primary.copy(
            text = bestText,
            synced = primary.synced || secondary.synced,
            source = bestSource,
            translatedText = bestTranslation,
            wordSyncedText = bestWords,
            ttmlText = bestTtml,
            romanizationText = bestRomanization,
        )
    }

    private val savePruneCounter = java.util.concurrent.atomic.AtomicInteger(0)

    private fun saveAllKeys(
        keys: List<String>,
        result: LyricsResult,
        manualOverride: Boolean = false,
        wordLookupDone: Boolean = false,
    ) {
        val primary = keys.firstOrNull() ?: return
        save(primary, result, manualOverride = manualOverride, wordLookupDone = wordLookupDone, allowPrune = false)
        // Also persist under recording/title-artist alias so local <-> cloudId lookups always hit disk cache instantly
        for (i in 1 until keys.size) {
            save(keys[i], result, manualOverride = manualOverride, wordLookupDone = wordLookupDone, allowPrune = false)
        }
        if (savePruneCounter.incrementAndGet() % 16 == 0) {
            pruneLyricsDiskCache()
        }
    }

    private fun save(
        key: String,
        result: LyricsResult,
        manualOverride: Boolean = false,
        wordLookupDone: Boolean = false,
        allowPrune: Boolean = true,
    ) {
        cache[key] = SavedRecord(result, CACHE_SCHEMA_VERSION, manualOverride, wordLookupDone)
        runCatching {
            lyricsDir.mkdirs()
            val payload = JSONObject()
                .put("v", CACHE_SCHEMA_VERSION)
                .put("manual", manualOverride)
                .put("wordChecked", wordLookupDone)
                .put("text", result.text)
                .put("synced", result.synced)
                .put("source", result.source.name)
                .put("translatedText", result.translatedText)
                .put("wordSyncedText", result.wordSyncedText)
                .put("ttmlText", result.ttmlText)
                .put("romanizationText", result.romanizationText)
                .toString()
            val atomic = AtomicFile(lyricFile(key))
            val out = atomic.startWrite()
            try {
                out.write(payload.toByteArray(Charsets.UTF_8))
                atomic.finishWrite(out)
            } catch (error: Exception) {
                atomic.failWrite(out)
                throw error
            }
            if (allowPrune && savePruneCounter.incrementAndGet() % 16 == 0) {
                pruneLyricsDiskCache()
            }
        }
    }

    private fun pruneLyricsDiskCache(maxFiles: Int = 2400) {
        val files = lyricsDir.listFiles { file -> file.isFile && file.name.endsWith(".json") } ?: return
        if (files.size <= maxFiles) return
        files.sortedBy { it.lastModified() }.take(files.size - maxFiles).forEach { runCatching { it.delete() } }
    }

    private suspend fun cloudLyrics(id: Long?, preferWordSynced: Boolean = true): LyricsResult? {
        if (id == null || id <= 0L) return null
        return coroutineScope {
            val apiJob = async {
                get("https://music.163.com/api/song/lyric/v1?id=$id&cp=false&lv=-1&kv=-1&tv=-1&rv=-1&yv=-1&ytv=-1&yrv=-1")
                    ?.let(::parseCloudLyricJson)
            }
            val eapiJob = async {
                if (preferWordSynced) postEapiLyric(id)?.let(::parseCloudLyricJson) else null
            }
            val apiV1 = apiJob.await()
            val eapiV1 = eapiJob.await()
            val primary = mergeLyrics(eapiV1, apiV1)
            val hasWords = primary?.wordSyncedText?.isNotBlank() == true
            val hasTrans = primary?.translatedText?.let { LyricTimeline.parseTranslations(it).isNotEmpty() } == true
            if (primary != null && (!preferWordSynced || hasWords) && (hasTrans || primary.synced)) {
                return@coroutineScope primary
            }

            val weapi = postWeapiLyric(id, versionFlag = -1)?.let(::parseCloudLyricJson)
            val merged = mergeLyrics(primary, weapi)
            if (merged != null && (!preferWordSynced || merged.wordSyncedText.isNotBlank())) {
                return@coroutineScope merged
            }
            val legacy = if (merged == null || LyricTimeline.parseTranslations(merged.translatedText).isEmpty()) {
                get("https://music.163.com/api/song/lyric?id=$id&lv=-1&kv=-1&tv=-1")?.let(::parseCloudLyricJson)
            } else null
            mergeLyrics(merged, legacy)
        }
    }

    private suspend fun postEapiLyric(id: Long): JSONObject? {
        coroutineContext.ensureActive()
        val apiPath = "/api/song/lyric/v1"
        val nowMs = System.currentTimeMillis()
        val headerObj = JSONObject()
            .put("os", "pc")
            .put("appver", "3.1.17.204416")
            .put("versioncode", "140")
            .put("channel", "netease")
            .put("requestId", "${nowMs}_${(1000..9999).random()}")
        val payload = JSONObject()
            .put("id", id)
            .put("cp", false)
            .put("tv", 0)
            .put("lv", 0)
            .put("rv", 0)
            .put("kv", 0)
            .put("yv", 0)
            .put("ytv", 0)
            .put("yrv", 0)
            .put("header", headerObj.toString())
            .put("e_r", false)
        val paramsHex = NetEaseCrypto.encryptEapi(apiPath, payload.toString())
        val connection = URL("https://interface.music.163.com/eapi/song/lyric/v1").openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 3_500
            connection.readTimeout = 4_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            connection.setRequestProperty("Referer", "https://music.163.com/")
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Cookie", "os=pc; appver=3.1.17.204416")
            connection.outputStream.use { it.write("params=$paramsHex".toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return null
            val text = connection.inputStream.use { String(it.readBounded(1_048_576), Charsets.UTF_8) }
            runCatching { JSONObject(text) }.getOrNull()
        } catch (_: Exception) {
            coroutineContext.ensureActive()
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCloudLyricJson(json: JSONObject): LyricsResult? {
        val original = json.optJSONObject("lrc")?.optString("lyric").orEmpty().takeUnless { it == "null" }.orEmpty()
        val words = json.optJSONObject("yrc")?.optString("lyric").orEmpty().takeUnless { it == "null" }.orEmpty()
        val yrcTranslated = json.optJSONObject("ytlrc")?.optString("lyric").orEmpty().takeUnless { it == "null" }.orEmpty()
        val lrcTranslated = json.optJSONObject("tlyric")?.optString("lyric").orEmpty().takeUnless { it == "null" }.orEmpty()
        val yrcRoman = json.optJSONObject("yromalrc")?.optString("lyric").orEmpty().takeUnless { it == "null" }.orEmpty()
        val lrcRoman = json.optJSONObject("romalrc")?.optString("lyric").orEmpty().takeUnless { it == "null" }.orEmpty()
        val hasValidYrc = words.isNotBlank() && LyricTimeline.parse(LyricsResult("", false, wordSyncedText = words)).any { it.words.isNotEmpty() }
        val cleanWords = if (hasValidYrc) words else ""
        val yrcTransCount = LyricTimeline.parseTranslations(yrcTranslated).size
        val lrcTransCount = LyricTimeline.parseTranslations(lrcTranslated).size
        val translated = when {
            hasValidYrc && yrcTransCount > 0 && yrcTransCount >= lrcTransCount -> yrcTranslated
            lrcTransCount > 0 -> lrcTranslated
            yrcTransCount > 0 -> yrcTranslated
            else -> ""
        }
        val yrcRomanCount = LyricTimeline.parseTranslations(yrcRoman).size
        val lrcRomanCount = LyricTimeline.parseTranslations(lrcRoman).size
        val romanized = when {
            hasValidYrc && yrcRomanCount > 0 && yrcRomanCount >= lrcRomanCount -> yrcRoman
            lrcRomanCount > 0 -> lrcRoman
            yrcRomanCount > 0 -> yrcRoman
            else -> ""
        }
        if (original.isBlank() && cleanWords.isBlank()) return null
        val display = original.ifBlank { cleanWords }
        val isSynced = hasValidYrc || LyricTimeline.parse(original).any { it.timeMs >= 0L }
        return LyricsResult(display, isSynced, LyricsSource.CLOUD_ONLINE, translated, cleanWords, romanizationText = romanized)
    }

    private suspend fun postWeapiLyric(id: Long, versionFlag: Int): JSONObject? {
        val payload = JSONObject()
            .put("id", id)
            .put("cp", false)
            .put("tv", versionFlag)
            .put("lv", versionFlag)
            .put("rv", versionFlag)
            .put("kv", versionFlag)
            .put("yv", versionFlag)
            .put("ytv", versionFlag)
            .put("yrv", versionFlag)
            .put("csrf_token", "")
        return postWeapi("https://music.163.com/weapi/song/lyric/v1", payload)
    }

    private suspend fun postWeapi(address: String, payload: JSONObject): JSONObject? {
        coroutineContext.ensureActive()
        val encrypted = NetEaseCrypto.encryptWeapi(payload.toString())
        val body = "params=${encode(encrypted.params)}&encSecKey=${encode(encrypted.encSecKey)}"
        val connection = URL(address).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 3_500
            connection.readTimeout = 4_500
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Referer", "https://music.163.com/")
            connection.setRequestProperty("Origin", "https://music.163.com")
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Cookie", "os=pc; appver=2.9.7")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return null
            val text = connection.inputStream.use { input -> String(input.readBounded(1_048_576), Charsets.UTF_8) }
            runCatching { JSONObject(text) }.getOrNull()
        } catch (_: java.io.IOException) {
            coroutineContext.ensureActive()
            null
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun matchCloudSong(title: String, artist: String, album: String, duration: Long): Long? {
        if (title.isBlank()) return null
        val cTitle = LyricsMatcher.cleanTitle(title)
        val cArtist = LyricsMatcher.cleanArtist(artist)
        val queries = linkedSetOf<String>().apply {
            if (cArtist.isNotBlank()) {
                add("$cTitle $cArtist")
                val simp = SongInfoMatch.simplify("$cTitle $cArtist")
                if (simp.isNotBlank()) add(simp)
            } else {
                add(cTitle)
            }
        }
        for (query in queries) {
            val matchedId = coroutineScope {
                val weapiJob = async {
                    postWeapi(
                        "https://music.163.com/weapi/cloudsearch/get/web",
                        JSONObject().put("s", query).put("type", 1).put("limit", 15).put("offset", 0).put("total", true).put("csrf_token", ""),
                    )?.optJSONObject("result")?.optJSONArray("songs")
                        ?.let { LyricsMatcher.choose(cTitle, cArtist, album, duration, parseSearchCandidates(it))?.id }
                }
                val apiJob = async {
                    get("https://music.163.com/api/search/get?s=${encode(query)}&type=1&limit=15")
                        ?.optJSONObject("result")?.optJSONArray("songs")
                        ?.let { LyricsMatcher.choose(cTitle, cArtist, album, duration, parseSearchCandidates(it))?.id }
                }
                weapiJob.await() ?: apiJob.await()
            }
            if (matchedId != null) return matchedId
        }
        return null
    }

    private fun parseSearchCandidates(songs: JSONArray): List<SongCandidate> =
        (0 until songs.length()).mapNotNull { index ->
            val song = songs.optJSONObject(index) ?: return@mapNotNull null
            val artists = song.optJSONArray("artists") ?: song.optJSONArray("ar") ?: return@mapNotNull null
            val albumObj = song.optJSONObject("album") ?: song.optJSONObject("al")
            val durationMs = song.optLong("duration", song.optLong("dt", 0L))
            SongCandidate(
                song.optLong("id"),
                song.optString("name"),
                (0 until artists.length()).map { artists.optJSONObject(it)?.optString("name").orEmpty() },
                albumObj?.optString("name").orEmpty(),
                durationMs,
            )
        }

    private suspend fun kugouLyrics(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        preferWordSynced: Boolean = true,
    ): LyricsResult? {
        val cTitle = LyricsMatcher.cleanTitle(title)
        val cArtist = LyricsMatcher.cleanArtist(artist)
        if (cTitle.isBlank()) return null
        val keywords = linkedSetOf<String>().apply {
            for ((vt, va) in TitleArtistParser.queryVariants(title, artist)) {
                val ct = LyricsMatcher.cleanTitle(vt)
                val ca = LyricsMatcher.cleanArtist(va)
                if (ca.isNotBlank()) {
                    add("$ca - $ct")
                    add("$ct $ca")
                }
                if (ct.isNotBlank()) add(ct)
            }
            if (cArtist.isNotBlank()) {
                add("$cArtist - $cTitle")
                add("$cTitle $cArtist")
            }
            add(cTitle)
        }
        val durParam = if (durationMs > 0L) "&duration=$durationMs" else ""
        var matchedTriple: Triple<SongCandidate, String, String>? = null
        for (keyword in keywords) {
            val searchJson = get("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${encode(keyword)}$durParam")
                ?: continue
            val rawCandidates = searchJson.optJSONArray("candidates") ?: continue
            if (rawCandidates.length() == 0) continue
            val items = (0 until rawCandidates.length()).mapNotNull { idx ->
                val obj = rawCandidates.optJSONObject(idx) ?: return@mapNotNull null
                val idStr = obj.optString("id")
                val accessKey = obj.optString("accesskey")
                if (idStr.isBlank() || accessKey.isBlank()) return@mapNotNull null
                val syntheticId = (idx + 1).toLong()
                val candidate = SongCandidate(
                    id = syntheticId,
                    title = obj.optString("song"),
                    artists = listOf(obj.optString("singer")),
                    album = "",
                    durationMs = obj.optLong("duration", 0L),
                )
                Triple(candidate, idStr, accessKey)
            }
            val matched = LyricsMatcher.choose(cTitle, cArtist, album, durationMs, items.map { it.first })
            if (matched != null) {
                matchedTriple = items.firstOrNull { it.first.id == matched.id }
                if (matchedTriple != null) break
            }
        }
        val (_, id, accessKey) = matchedTriple ?: return null

        // When preferring word-synced lyrics, request Kugou KRC (verbatim word-level timestamps) first!
        if (preferWordSynced) {
            val krcJson = get("https://lyrics.kugou.com/download?ver=1&client=pc&id=${encode(id)}&accesskey=${encode(accessKey)}&fmt=krc&charset=utf8")
            val krcB64 = krcJson?.optString("content").orEmpty()
            if (krcB64.isNotBlank()) {
                val decodedKrc = runCatching {
                    KrcDecoder.decodeBytes(Base64.decode(krcB64, Base64.DEFAULT))
                }.getOrNull().orEmpty()
                if (decodedKrc.isNotBlank()) {
                    val parsedKrc = LyricTimeline.parse(LyricsResult("", false, wordSyncedText = decodedKrc), preferWordSynced = true)
                    if (parsedKrc.any { it.words.isNotEmpty() }) {
                        val plainLrc = parsedKrc.joinToString("\n") { line ->
                            val min = line.timeMs / 60_000
                            val sec = (line.timeMs % 60_000) / 1_000
                            val ms = line.timeMs % 1_000
                            "[%02d:%02d.%03d]%s".format(min, sec, ms, line.text)
                        }
                        return LyricsResult(
                            text = plainLrc,
                            synced = true,
                            source = LyricsSource.KUGOU,
                            translatedText = "",
                            wordSyncedText = decodedKrc,
                        )
                    }
                }
            }
        }

        val downloadJson = get("https://lyrics.kugou.com/download?ver=1&client=pc&id=${encode(id)}&accesskey=${encode(accessKey)}&fmt=lrc&charset=utf8")
            ?: return null
        val contentB64 = downloadJson.optString("content")
        if (contentB64.isBlank()) return null
        val decoded = runCatching {
            String(Base64.decode(contentB64, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull()?.trim().orEmpty()
        if (decoded.isBlank()) return null
        val isSynced = LyricTimeline.parse(decoded).isNotEmpty()
        return LyricsResult(decoded, isSynced, LyricsSource.KUGOU)
    }

    private fun otherCandidate(json: JSONObject) = SongCandidate(
        json.optLong("id"),
        json.optString("trackName"),
        listOf(json.optString("artistName")),
        json.optString("albumName"),
        (json.optDouble("duration") * 1000).toLong(),
    )

    /**
     * Fetches hand-timed TTML word-synced lyrics from open-source AMLL TTML DataBase
     * using domestic & global mirrors with fast fail-over.
     */
    private suspend fun amllTtmlLyricsParallel(ncmSongId: Long): LyricsResult? = coroutineScope {
        val fastMirrors = AMLL_TTML_MIRRORS.take(3)
        val ch = kotlinx.coroutines.channels.Channel<LyricsResult?>(capacity = fastMirrors.size)
        val jobs = fastMirrors.map { template ->
            launch {
                val res = runCatching {
                    val raw = getText(template.format(ncmSongId), timeoutMs = 1_800) ?: return@runCatching null
                    TtmlParser.toLyricsResult(raw)
                }.getOrNull()
                ch.send(res)
            }
        }
        repeat(fastMirrors.size) {
            val res = ch.receive()
            if (res != null) {
                jobs.forEach { it.cancel() }
                ch.close()
                return@coroutineScope res
            }
        }
        ch.close()
        null
    }

    private suspend fun amllTtmlLyrics(ncmSongId: Long): LyricsResult? = amllTtmlLyricsParallel(ncmSongId)

    private suspend fun qqMusicLyrics(title: String, artist: String, album: String, durationMs: Long): LyricsResult? {
        val cTitle = LyricsMatcher.cleanTitle(title)
        val cArtist = LyricsMatcher.cleanArtist(artist)
        if (cTitle.isBlank()) return null
        val keyword = listOf(cTitle, cArtist).filter { it.isNotBlank() }.joinToString(" ")
        val reqBody = JSONObject()
            .put("comm", JSONObject().put("ct", 24).put("cv", 0))
            .put(
                "req",
                JSONObject()
                    .put("module", "music.search.SearchCgiService")
                    .put("method", "DoSearchForQQMusicDesktop")
                    .put(
                        "param",
                        JSONObject()
                            .put("query", keyword)
                            .put("search_type", 0)
                            .put("num_per_page", 12)
                            .put("page_num", 1),
                    ),
            )
            .toString()

        val searchJson = postJson(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            body = reqBody,
            referer = "https://y.qq.com/",
        ) ?: return null
        val list = searchJson.optJSONObject("req")
            ?.optJSONObject("data")
            ?.optJSONObject("body")
            ?.optJSONObject("song")
            ?.optJSONArray("list") ?: return null

        val items = mutableListOf<Pair<SongCandidate, String>>()
        for (i in 0 until list.length()) {
            val s = list.optJSONObject(i) ?: continue
            val mid = s.optString("mid").ifBlank { continue }
            val id = s.optLong("id").takeIf { it > 0L } ?: (i + 1L)
            val singers = s.optJSONArray("singer")
            val artists = buildList {
                if (singers != null) {
                    for (j in 0 until singers.length()) {
                        singers.optJSONObject(j)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            }
            val durMs = s.optLong("interval", 0L).coerceAtLeast(0L) * 1_000L
            items += SongCandidate(
                id = id,
                title = s.optString("name"),
                artists = artists,
                album = s.optJSONObject("album")?.optString("name").orEmpty(),
                durationMs = durMs,
            ) to mid
        }
        val matched = LyricsMatcher.choose(cTitle, cArtist, album, durationMs, items.map { it.first }) ?: return null
        val songMid = items.firstOrNull { it.first.id == matched.id }?.second ?: return null

        val lyricJson = getWithReferer(
            url = "https://i.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${encode(songMid)}&format=json&nobase64=1",
            referer = "https://y.qq.com/",
        ) ?: return null
        val lrc = lyricJson.optString("lyric").trim()
        if (lrc.isBlank()) return null
        val trans = lyricJson.optString("trans").trim()
        val parsed = LyricTimeline.parse(LyricsResult(lrc, false))
        if (parsed.isEmpty()) return null
        return LyricsResult(
            text = lrc,
            synced = parsed.any { it.timeMs >= 0L },
            source = LyricsSource.QQ_MUSIC,
            translatedText = trans,
            wordSyncedText = "",
        )
    }

    /**
     * Fallback timed-lyric fetcher via open-source GD Studio API (`music-api.gdstudio.xyz`)
     * supporting JOOX (Tencent/QQ overseas) & NetEase full catalog.
     */
    /**
     * Fetches official QQ Music timed/word-synced (`yrc`) + translated lyrics via open-source VKeys API.
     */
    private suspend fun vkeysQqLyrics(title: String, artist: String): LyricsResult? {
        val cTitle = LyricsMatcher.cleanTitle(title)
        val cArtist = LyricsMatcher.cleanArtist(artist)
        if (cTitle.isBlank()) return null
        val q = encode(listOf(cTitle, cArtist).filter { it.isNotBlank() }.joinToString(" "))
        val searchRaw = getText("https://api.vkeys.cn/v2/music/tencent?word=$q&num=6", connectMs = 2_800, readMs = 3_400) ?: return null
        val searchObj = runCatching { JSONObject(searchRaw.trim()) }.getOrNull() ?: return null
        if (searchObj.optInt("code", -1) != 200) return null
        val arr = searchObj.optJSONArray("data") ?: return null
        val candidates = (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = obj.optLong("id", 0L).takeIf { it > 0L } ?: return@mapNotNull null
            val name = obj.optString("song").trim()
            val singer = obj.optString("singer").trim()
            val albumName = obj.optString("album").trim()
            SongCandidate(id, name, if (singer.isNotBlank()) listOf(singer) else emptyList(), albumName, 0L)
        }
        val matched = LyricsMatcher.choose(cTitle, cArtist, "", 0L, candidates) ?: return null
        val lrcRaw = getText("https://api.vkeys.cn/v2/music/tencent/lyric?id=${matched.id}", connectMs = 2_800, readMs = 3_400) ?: return null
        val data = runCatching { JSONObject(lrcRaw.trim()).optJSONObject("data") }.getOrNull() ?: return null
        val lrc = data.optString("lrc").takeUnless { it == "null" }.orEmpty().trim()
        val yrc = data.optString("yrc").takeUnless { it == "null" }.orEmpty().trim()
        val trans = data.optString("trans").takeUnless { it == "null" }.orEmpty().trim()
        if (lrc.isBlank() && yrc.isBlank()) return null
        val validYrc = if (yrc.isNotBlank() && LyricTimeline.parse(LyricsResult("", false, wordSyncedText = yrc)).any { it.words.isNotEmpty() }) yrc else ""
        val display = lrc.ifBlank { validYrc }
        val res = LyricsResult(
            text = display,
            synced = LyricTimeline.parse(display).any { it.timeMs >= 0L } || validYrc.isNotBlank(),
            source = LyricsSource.QQ_MUSIC,
            translatedText = trans,
            wordSyncedText = validYrc,
        )
        return res.takeIf { LyricTimeline.hasSyncedTimeline(it) }
    }

    private suspend fun vkeysNetEaseLyrics(title: String, artist: String, knownId: Long?): LyricsResult? {
        val targetId = knownId?.takeIf { it > 0L } ?: run {
            val cTitle = LyricsMatcher.cleanTitle(title)
            val cArtist = LyricsMatcher.cleanArtist(artist)
            if (cTitle.isBlank()) return null
            val q = encode(listOf(cTitle, cArtist).filter { it.isNotBlank() }.joinToString(" "))
            val raw = getText("https://api.vkeys.cn/v2/music/netease?word=$q&num=6", connectMs = 2_800, readMs = 3_400) ?: return null
            val obj = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return null
            if (obj.optInt("code", -1) != 200) return null
            val arr = obj.optJSONArray("data") ?: return null
            val candidates = (0 until arr.length()).mapNotNull { i ->
                val item = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = item.optLong("id", 0L).takeIf { it > 0L } ?: return@mapNotNull null
                SongCandidate(id, item.optString("song"), listOf(item.optString("singer")), item.optString("album"), 0L)
            }
            LyricsMatcher.choose(cTitle, cArtist, "", 0L, candidates)?.id
        } ?: return null
        val lrcRaw = getText("https://api.vkeys.cn/v2/music/netease/lyric?id=$targetId", connectMs = 2_800, readMs = 3_400) ?: return null
        val data = runCatching { JSONObject(lrcRaw.trim()).optJSONObject("data") }.getOrNull() ?: return null
        val lrc = data.optString("lrc").takeUnless { it == "null" }.orEmpty().trim()
        val yrc = data.optString("yrc").takeUnless { it == "null" }.orEmpty().trim()
        val trans = data.optString("trans").takeUnless { it == "null" }.orEmpty().trim()
        if (lrc.isBlank() && yrc.isBlank()) return null
        val validYrc = if (yrc.isNotBlank() && LyricTimeline.parse(LyricsResult("", false, wordSyncedText = yrc)).any { it.words.isNotEmpty() }) yrc else ""
        val display = lrc.ifBlank { validYrc }
        val res = LyricsResult(
            text = display,
            synced = LyricTimeline.parse(display).any { it.timeMs >= 0L } || validYrc.isNotBlank(),
            source = LyricsSource.CLOUD_ONLINE,
            translatedText = trans,
            wordSyncedText = validYrc,
        )
        return res.takeIf { LyricTimeline.hasSyncedTimeline(it) }
    }

    private suspend fun gdStudioLyrics(title: String, artist: String): LyricsResult? {
        val cTitle = LyricsMatcher.cleanTitle(title)
        val cArtist = LyricsMatcher.cleanArtist(artist)
        if (cTitle.isBlank()) return null
        val q = encode(listOf(cTitle, cArtist).filter { it.isNotBlank() }.joinToString(" "))
        for (src in listOf("joox", "netease")) {
            val rawSearch = getText(
                "https://music-api.gdstudio.xyz/api.php?types=search&source=$src&name=$q&count=5&pages=1",
                connectMs = 2_600,
                readMs = 3_200,
            ) ?: continue
            val arr = runCatching { JSONArray(rawSearch.trim()) }.getOrNull() ?: continue
            val candidates = (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val lrcId = obj.optString("lyric_id").ifBlank { obj.optString("id") }.trim()
                if (lrcId.isBlank()) return@mapNotNull null
                val artistsArr = obj.optJSONArray("artist")
                val artists = if (artistsArr != null) {
                    (0 until artistsArr.length()).mapNotNull { artistsArr.optString(it).takeIf { a -> a.isNotBlank() } }
                } else listOf(obj.optString("artist")).filter { it.isNotBlank() }
                SongCandidate(idx + 1L, obj.optString("name"), artists, obj.optString("album"), 0L) to lrcId
            }
            val matched = LyricsMatcher.choose(cTitle, cArtist, "", 0L, candidates.map { it.first }) ?: continue
            val lyricId = candidates.firstOrNull { it.first.id == matched.id }?.second ?: continue
            val rawLrc = getText(
                "https://music-api.gdstudio.xyz/api.php?types=lyric&source=$src&id=${encode(lyricId)}",
                connectMs = 2_600,
                readMs = 3_200,
            ) ?: continue
            val lrcObj = runCatching { JSONObject(rawLrc.trim()) }.getOrNull() ?: continue
            val lyric = lrcObj.optString("lyric").trim()
            if (lyric.isBlank()) continue
            val tlyric = lrcObj.optString("tlyric").trim()
            val candidate = LyricsResult(
                text = lyric,
                synced = LyricTimeline.parse(lyric).any { it.timeMs >= 0L },
                source = if (src == "joox") LyricsSource.QQ_MUSIC else LyricsSource.CLOUD_ONLINE,
                translatedText = tlyric,
            )
            if (LyricTimeline.hasSyncedTimeline(candidate)) return candidate
        }
        return null
    }

    private suspend fun lrcApiLyrics(title: String, artist: String, album: String): LyricsResult? {
        val cTitle = LyricsMatcher.cleanTitle(title)
        val cArtist = LyricsMatcher.cleanArtist(artist)
        if (cTitle.isBlank()) return null
        val params = buildList {
            add("title=${encode(cTitle)}")
            if (cArtist.isNotBlank()) add("artist=${encode(cArtist)}")
            if (album.isNotBlank()) add("album=${encode(album)}")
        }.joinToString("&")
        val raw = getText("https://api.lrc.cx/lyrics?$params", timeoutMs = 4_500)?.trim().orEmpty()
        if (raw.isBlank() || !raw.contains("[")) return null
        val parsed = LyricTimeline.parse(LyricsResult(raw, false))
        if (parsed.isEmpty() || parsed.none { it.timeMs >= 0L }) return null
        return LyricsResult(
            text = raw,
            synced = true,
            source = LyricsSource.LRCAPI,
        )
    }

    private suspend fun getText(url: String, timeoutMs: Int = 5_000): String? {
        coroutineContext.ensureActive()
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CloudWristMusic/1.0")
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { String(it.readBounded(1_048_576), Charsets.UTF_8) }
        } catch (_: Exception) {
            coroutineContext.ensureActive()
            null
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun getWithReferer(url: String, referer: String): JSONObject? {
        coroutineContext.ensureActive()
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 6_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            connection.setRequestProperty("Referer", referer)
            if (connection.responseCode !in 200..299) return null
            val text = connection.inputStream.use { String(it.readBounded(1_048_576), Charsets.UTF_8) }
            JSONObject(text)
        } catch (_: Exception) {
            coroutineContext.ensureActive()
            null
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun postJson(url: String, body: String, referer: String): JSONObject? {
        coroutineContext.ensureActive()
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 5_000
            connection.readTimeout = 6_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            connection.setRequestProperty("Referer", referer)
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return null
            val text = connection.inputStream.use { String(it.readBounded(1_048_576), Charsets.UTF_8) }
            JSONObject(text)
        } catch (_: Exception) {
            coroutineContext.ensureActive()
            null
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun otherLyrics(title: String, artist: String, album: String, duration: Long): LyricsResult? {
        val cTitle = LyricsMatcher.cleanTitle(title)
        val cArtist = LyricsMatcher.cleanArtist(artist)
        if (cTitle.isBlank()) return null

        if (cArtist.isNotBlank()) {
            val query = linkedMapOf("track_name" to cTitle, "artist_name" to cArtist, "album_name" to album)
                .filterValues { it.isNotBlank() }
                .entries.joinToString("&") { "${it.key}=${encode(it.value)}" }
            get("https://lrclib.net/api/get?$query${if (duration > 0) "&duration=${duration / 1000}" else ""}")?.let {
                if (LyricsMatcher.choose(cTitle, cArtist, album, duration, listOf(otherCandidate(it))) != null) {
                    readOther(it)?.let { result -> return result }
                }
            }
        }

        val searchUrl = if (cArtist.isNotBlank()) {
            "https://lrclib.net/api/search?track_name=${encode(cTitle)}&artist_name=${encode(cArtist)}"
        } else {
            "https://lrclib.net/api/search?q=${encode(cTitle)}"
        }
        val search = (fetch(searchUrl)?.let { runCatching { JSONArray(it) }.getOrNull() }
            ?: if (cArtist.isNotBlank()) {
                fetch("https://lrclib.net/api/search?q=${encode("$cTitle $cArtist")}")?.let { runCatching { JSONArray(it) }.getOrNull() }
            } else null)
            ?: return null

        val items = (0 until search.length()).mapNotNull { search.optJSONObject(it) }
            .filter { readOther(it) != null }
        if (items.isEmpty()) return null
        val syncedItems = items.filter { readOther(it)?.synced == true }.ifEmpty { items }
        // Strictly verified match — NEVER falls back to arbitrary unrelated firstOrNull()!
        val match = LyricsMatcher.choose(cTitle, cArtist, album, duration, syncedItems.map(::otherCandidate))
            ?: return null
        return syncedItems.firstOrNull { it.optLong("id") == match.id }?.let(::readOther)
    }

    private fun readOther(json: JSONObject): LyricsResult? {
        val synced = json.optString("syncedLyrics").takeUnless { it == "null" }.orEmpty()
        val plain = json.optString("plainLyrics").takeUnless { it == "null" }.orEmpty()
        return when {
            LyricTimeline.parse(synced).isNotEmpty() -> LyricsResult(synced, true)
            plain.isNotBlank() -> LyricsResult(plain, false)
            else -> null
        }
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    private suspend fun get(url: String) = fetch(url)?.let { runCatching { JSONObject(it) }.getOrNull() }
    private suspend fun fetch(url: String): String? {
        coroutineContext.ensureActive()
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 3_500; connection.readTimeout = 4_500
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
            connection.setRequestProperty("Accept", "application/json")
            if (url.contains("music.163.com")) {
                connection.setRequestProperty("Referer", "https://music.163.com/")
                connection.setRequestProperty("Cookie", "os=pc; appver=2.9.7")
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { input ->
                String(input.readBounded(1_048_576), Charsets.UTF_8)
            }
        } catch (_: java.io.IOException) { coroutineContext.ensureActive(); null } finally { connection.disconnect() }
    }
}
