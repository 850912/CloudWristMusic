package com.cloudwrist.music.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

enum class ExternalMusicSource(val id: String, val label: String) {
    AUTO("auto", "智能完整版"),
    QQ("qq", "QQ 音乐"),
    NETEASE("netease", "网易云"),
    KUGOU("kugou", "酷狗音乐"),
    KUWO("kuwo", "酷我官方"),
    MIGU("migu", "咪咕官方"),
}

@androidx.compose.runtime.Immutable
data class ExternalTrack(
    val id: String,
    val source: ExternalMusicSource,
    val title: String,
    val artist: String,
    val album: String = "",
    val picId: String = "",
    val urlId: String = id,
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val copyrightId: String = "",
    val directStreamUrl: String = "",
) {
    val mediaId: String get() = "$EXTERNAL_MEDIA_PREFIX${source.id}:$id"

    companion object {
        const val EXTERNAL_MEDIA_PREFIX = "ext:"
    }
}

data class ResolvedExternalAudio(
    val url: String,
    val qualityLabel: String = "",
    val isDolbyAtmos: Boolean = false,
    val isLossless: Boolean = false,
)

/**
 * Full-track multi-source open-source music repository (QQ Music, NetEase, Kugou, Kuwo, Migu):
 * - QQ Music: open-source `api.vkeys.cn/v2/music/tencent` (official QQ catalog, 800px covers, 320k/FLAC)
 *   + GD Studio JOOX mirror (`music-api.gdstudio.xyz`).
 * - NetEase Full Catalog: `api.vkeys.cn/v2/music/netease` + GD Studio NetEase mirror (`ext:netease:<id>`, zero scrobble).
 * - Kugou Official: `mobilecdn.kugou.com/api/v3/search/song` + `trackercdn.kugou.com` / `wwwapi.kugou.com`.
 * - Kuwo Official & Migu Official (`guohuiyuan/music-lib`).
 * - AUTO ("智能完整版"): concurrent search across QQ + NetEase + Kugou + Kuwo + Migu with strict studio ranking
 *   and automatic cross-source full-track fallback (rejecting < 650 KB / < 45s preview clips).
 */
class ExternalMusicRepository {
    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<ExternalTrack>>>()

    suspend fun search(
        query: String,
        source: ExternalMusicSource = ExternalMusicSource.AUTO,
        limit: Int = 24,
    ): List<ExternalTrack> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val cacheKey = "${source.id}:${trimmed.lowercase()}:$limit"
        val now = System.currentTimeMillis()
        searchCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < 90_000L && cached.isNotEmpty()) return@withContext cached
        }
        val result = when (source) {
            ExternalMusicSource.AUTO -> coroutineScope {
                val jobs = listOf(
                    async { withTimeoutOrNull(2_800L) { searchVkeysQq(trimmed, 12) }.orEmpty() },
                    async { withTimeoutOrNull(2_800L) { searchGdStudio(trimmed, "joox", ExternalMusicSource.QQ, 10) }.orEmpty() },
                    async { withTimeoutOrNull(2_800L) { searchVkeysNetEase(trimmed, 10) }.orEmpty() },
                    async { withTimeoutOrNull(2_800L) { searchGdStudio(trimmed, "netease", ExternalMusicSource.NETEASE, 10) }.orEmpty() },
                    async { withTimeoutOrNull(2_800L) { searchKugouOfficial(trimmed, 10) }.orEmpty() },
                    async { withTimeoutOrNull(2_800L) { searchKuwoOfficial(trimmed, 12) }.orEmpty() },
                    async { withTimeoutOrNull(2_800L) { searchMiguOfficial(trimmed, 10) }.orEmpty() },
                )
                val merged = jobs.flatMap { runCatching { it.await() }.getOrDefault(emptyList()) }
                rankOfficialStudioTracks(merged, trimmed, strictSmart = true).take(limit)
            }
            ExternalMusicSource.QQ -> coroutineScope {
                val a = async { withTimeoutOrNull(3_200L) { searchVkeysQq(trimmed, limit) }.orEmpty() }
                val b = async { withTimeoutOrNull(3_200L) { searchGdStudio(trimmed, "joox", ExternalMusicSource.QQ, 12) }.orEmpty() }
                rankOfficialStudioTracks(a.await() + b.await(), trimmed, strictSmart = false).take(limit)
            }
            ExternalMusicSource.NETEASE -> coroutineScope {
                val a = async { withTimeoutOrNull(3_200L) { searchVkeysNetEase(trimmed, limit) }.orEmpty() }
                val b = async { withTimeoutOrNull(3_200L) { searchGdStudio(trimmed, "netease", ExternalMusicSource.NETEASE, 12) }.orEmpty() }
                rankOfficialStudioTracks(a.await() + b.await(), trimmed, strictSmart = false).take(limit)
            }
            ExternalMusicSource.KUGOU -> rankOfficialStudioTracks(
                withTimeoutOrNull(3_500L) { searchKugouOfficial(trimmed, limit) }.orEmpty(),
                trimmed,
                strictSmart = false,
            ).take(limit)
            ExternalMusicSource.KUWO -> rankOfficialStudioTracks(
                withTimeoutOrNull(3_500L) { searchKuwoOfficial(trimmed, limit) }.orEmpty(),
                trimmed,
                strictSmart = false,
            ).take(limit)
            ExternalMusicSource.MIGU -> rankOfficialStudioTracks(
                withTimeoutOrNull(3_500L) { searchMiguOfficial(trimmed, limit) }.orEmpty(),
                trimmed,
                strictSmart = false,
            ).take(limit)
        }
        if (result.isNotEmpty()) {
            searchCache[cacheKey] = now to result
        }
        result
    }

    /**
     * Probes available audio qualities for an external track and returns ONLY genuinely
     * available tiers (filtering out server-side silent downgrades).
     */
    suspend fun fetchAvailableQualities(
        track: ExternalTrack,
        includeDolby: Boolean = true,
        netEaseRepo: NetEaseDirectRepository? = null,
    ): List<TrackQualityOption> = withContext(Dispatchers.IO) {
        if (track.source == ExternalMusicSource.NETEASE) {
            val sid = track.id.toLongOrNull() ?: 0L
            if (sid > 0L && netEaseRepo != null) {
                val official = runCatching { netEaseRepo.fetchAvailableQualities(sid, includeDolby) }
                    .getOrDefault(emptyList())
                if (official.isNotEmpty()) return@withContext official
            }
        }

        coroutineScope {
            val dolbyJob = if (includeDolby) {
                async {
                    runCatching {
                        when (track.source) {
                            ExternalMusicSource.QQ -> if (!track.urlId.startsWith("joox:")) {
                                resolveVkeysQqStreamAudio(track.id, NetEaseQuality.DOLBY, dolbyOnly = true)
                            } else {
                                resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ)
                            }
                            ExternalMusicSource.NETEASE -> resolveVkeysNetEaseStreamAudio(track.id, NetEaseQuality.DOLBY, dolbyOnly = true)
                                ?: resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ)
                            else -> resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ)
                                ?: resolveCrossSourceDolbyOnly(track, ExternalMusicSource.NETEASE)
                        }
                    }.getOrNull()?.takeIf { it.isDolbyAtmos }
                }
            } else null

            val losslessJob = async {
                runCatching {
                    when (track.source) {
                        ExternalMusicSource.QQ -> if (track.urlId.startsWith("joox:")) {
                            resolveGdStudioStreamUrl("joox", track.urlId.removePrefix("joox:"), NetEaseQuality.LOSSLESS)?.let { wrapResolved(it) }
                        } else {
                            resolveVkeysQqStreamAudio(track.id, NetEaseQuality.LOSSLESS)
                        }
                        ExternalMusicSource.NETEASE -> resolveVkeysNetEaseStreamAudio(track.id, NetEaseQuality.LOSSLESS)
                        ExternalMusicSource.KUWO -> resolveKuwoStreamUrl(track.id, NetEaseQuality.LOSSLESS)?.let { wrapResolved(it) }
                        ExternalMusicSource.MIGU -> resolveMiguStreamUrl(track, NetEaseQuality.LOSSLESS)?.let { wrapResolved(it) }
                        ExternalMusicSource.KUGOU -> resolveKugouStreamUrl(track.id, track.copyrightId, NetEaseQuality.LOSSLESS)?.let { wrapResolved(it) }
                        ExternalMusicSource.AUTO -> resolveByCrossSourceSearchAudio(track, ExternalMusicSource.QQ, NetEaseQuality.LOSSLESS)
                    }
                }.getOrNull()?.takeIf { it.isLossless }
            }

            val exhighJob = async {
                runCatching {
                    resolveStreamAudio(track, NetEaseQuality.EXHIGH)
                }.getOrNull()
            }

            val standardJob = async {
                runCatching {
                    resolveStreamAudio(track, NetEaseQuality.STANDARD)
                }.getOrNull()
            }

            val dolby = dolbyJob?.await()
            val lossless = losslessJob.await()
            val exhigh = exhighJob.await()
            val standard = standardJob.await()

            buildList {
                if (dolby != null) {
                    add(
                        TrackQualityOption(
                            quality = NetEaseQuality.DOLBY,
                            label = "杜比全景声",
                            detail = dolby.qualityLabel.ifBlank { "Dolby Atmos" },
                        ),
                    )
                }
                if (lossless != null) {
                    add(
                        TrackQualityOption(
                            quality = NetEaseQuality.LOSSLESS,
                            label = "无损音质",
                            detail = lossless.qualityLabel.ifBlank { "FLAC 无损" },
                        ),
                    )
                }
                if (exhigh != null) {
                    add(
                        TrackQualityOption(
                            quality = NetEaseQuality.EXHIGH,
                            label = "极高音质",
                            detail = exhigh.qualityLabel.ifBlank { "320 kbps" },
                        ),
                    )
                }
                if (standard != null) {
                    add(
                        TrackQualityOption(
                            quality = NetEaseQuality.STANDARD,
                            label = "标准音质",
                            detail = standard.qualityLabel.ifBlank { "128 kbps" },
                        ),
                    )
                }
            }
        }
    }

    suspend fun resolveStreamUrl(
        track: ExternalTrack,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): String? = resolveStreamAudio(track, quality)?.url

    suspend fun resolveStreamAudio(
        track: ExternalTrack,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): ResolvedExternalAudio? = withContext(Dispatchers.IO) {
        if (track.directStreamUrl.startsWith("http") && quality != NetEaseQuality.LOSSLESS && quality != NetEaseQuality.DOLBY) {
            val u = normalizeHttps(track.directStreamUrl)
            return@withContext ResolvedExternalAudio(
                url = u,
                isDolbyAtmos = isExternalDolby("", u),
                isLossless = isExternalLossless("", u),
            )
        }
        val wantDolby = quality == NetEaseQuality.DOLBY
        when (track.source) {
            ExternalMusicSource.QQ -> {
                val direct = if (track.urlId.startsWith("joox:")) {
                    (if (wantDolby) resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ) else null)
                        ?: resolveGdStudioStreamUrl("joox", track.urlId.removePrefix("joox:"), quality)?.let { wrapResolved(it) }
                } else {
                    resolveVkeysQqStreamAudio(track.id, quality)
                }
                if (direct != null && (!wantDolby || direct.isDolbyAtmos)) return@withContext direct
                if (wantDolby) {
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.NETEASE)?.let { return@withContext it }
                }
                direct
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.QQ, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.KUWO, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.NETEASE, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.MIGU, quality)
            }
            ExternalMusicSource.NETEASE -> {
                val direct = if (track.urlId.startsWith("gd:")) {
                    (if (wantDolby) resolveVkeysNetEaseStreamAudio(track.id, quality)?.takeIf { it.isDolbyAtmos } else null)
                        ?: resolveGdStudioStreamUrl("netease", track.urlId.removePrefix("gd:"), quality)?.let { wrapResolved(it) }
                } else {
                    resolveVkeysNetEaseStreamAudio(track.id, quality)
                        ?: resolveGdStudioStreamUrl("netease", track.id, quality)?.let { wrapResolved(it) }
                }
                if (direct != null && (!wantDolby || direct.isDolbyAtmos)) return@withContext direct
                if (wantDolby) {
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ)?.let { return@withContext it }
                }
                direct
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.QQ, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.KUWO, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.MIGU, quality)
            }
            ExternalMusicSource.KUGOU -> {
                if (wantDolby) {
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ)?.let { return@withContext it }
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.NETEASE)?.let { return@withContext it }
                }
                resolveKugouStreamUrl(track.id, track.copyrightId, quality)?.let { wrapResolved(it) }
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.KUWO, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.QQ, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.MIGU, quality)
            }
            ExternalMusicSource.KUWO -> {
                if (wantDolby) {
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ)?.let { return@withContext it }
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.NETEASE)?.let { return@withContext it }
                }
                resolveKuwoStreamUrl(track.id, quality)?.let { wrapResolved(it) }
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.QQ, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.MIGU, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.NETEASE, quality)
            }
            ExternalMusicSource.MIGU -> {
                if (wantDolby) {
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ)?.let { return@withContext it }
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.NETEASE)?.let { return@withContext it }
                }
                resolveMiguStreamUrl(track, quality)?.let { wrapResolved(it) }
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.QQ, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.KUWO, quality)
            }
            ExternalMusicSource.AUTO -> {
                if (wantDolby) {
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.QQ)?.let { return@withContext it }
                    resolveCrossSourceDolbyOnly(track, ExternalMusicSource.NETEASE)?.let { return@withContext it }
                }
                resolveByCrossSourceSearchAudio(track, ExternalMusicSource.QQ, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.NETEASE, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.KUGOU, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.KUWO, quality)
                    ?: resolveByCrossSourceSearchAudio(track, ExternalMusicSource.MIGU, quality)
            }
        }
    }

    private fun wrapResolved(url: String, qualityLabel: String = ""): ResolvedExternalAudio {
        val dolby = isExternalDolby(qualityLabel, url)
        val lossless = !dolby && isExternalLossless(qualityLabel, url)
        return ResolvedExternalAudio(
            url = url,
            qualityLabel = qualityLabel,
            isDolbyAtmos = dolby,
            isLossless = lossless,
        )
    }

    private suspend fun resolveCrossSourceDolbyOnly(
        track: ExternalTrack,
        targetSource: ExternalMusicSource,
    ): ResolvedExternalAudio? {
        val q = "${track.title} ${track.artist.substringBefore('/').trim()}".trim()
        val candidates = when (targetSource) {
            ExternalMusicSource.QQ -> searchVkeysQq(q, 5)
            ExternalMusicSource.NETEASE -> searchVkeysNetEase(q, 5)
            else -> emptyList()
        }
        val ranked = rankOfficialStudioTracks(candidates, q)
        for (best in ranked.take(2)) {
            val resolved = when (targetSource) {
                ExternalMusicSource.QQ -> resolveVkeysQqStreamAudio(best.id, NetEaseQuality.DOLBY, dolbyOnly = true)
                ExternalMusicSource.NETEASE -> resolveVkeysNetEaseStreamAudio(best.id, NetEaseQuality.DOLBY, dolbyOnly = true)
                else -> null
            }
            if (resolved != null && resolved.isDolbyAtmos) return resolved
        }
        return null
    }

    private val coverUrlCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun resolveCoverUrl(track: ExternalTrack): String = withContext(Dispatchers.IO) {
        if (track.coverUrl.startsWith("http")) return@withContext normalizeHttps(track.coverUrl)
        coverUrlCache[track.mediaId]?.let { return@withContext it }
        if (track.picId.isNotBlank() && (track.source == ExternalMusicSource.QQ || track.source == ExternalMusicSource.NETEASE)) {
            val apiSource = if (track.urlId.startsWith("joox:")) "joox" else "netease"
            val url = "$GD_STUDIO_API?types=pic&source=$apiSource&id=${URLEncoder.encode(track.picId, "UTF-8")}&size=500"
            val raw = httpGet(url)
            val resolved = raw?.let { runCatching { JSONObject(it.trim()).optString("url").trim() }.getOrNull() }
            if (!resolved.isNullOrBlank() && resolved.startsWith("http")) {
                val clean = normalizeHttps(resolved)
                coverUrlCache[track.mediaId] = clean
                return@withContext clean
            }
        }
        // Fallback: query iTunes public artwork catalog by "title artist" so Kuwo/Kugou/Migu rows always display real album art
        val q = listOf(track.title, track.artist).filter { it.isNotBlank() && it != "未知歌手" }.joinToString(" ").trim()
        if (q.isNotBlank()) {
            val itunesUrl = "https://itunes.apple.com/search?term=${URLEncoder.encode(q, "UTF-8")}&entity=song&limit=1&country=CN"
            val raw = httpGet(itunesUrl, timeoutMs = 4_500)
            val art = raw?.let {
                runCatching {
                    val arr = JSONObject(it.trim()).optJSONArray("results")
                    val first = arr?.optJSONObject(0)
                    first?.optString("artworkUrl100")?.trim()?.replace("100x100bb", "300x300bb")
                }.getOrNull()
            }
            if (!art.isNullOrBlank() && art.startsWith("http")) {
                val clean = normalizeHttps(art)
                coverUrlCache[track.mediaId] = clean
                return@withContext clean
            }
        }
        coverUrlCache[track.mediaId] = ""
        ""
    }

    private suspend fun resolveByCrossSourceSearchAudio(
        track: ExternalTrack,
        fallbackSource: ExternalMusicSource,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): ResolvedExternalAudio? {
        val q = "${track.title} ${track.artist.substringBefore('/').trim()}".trim()
        val candidates = when (fallbackSource) {
            ExternalMusicSource.QQ -> searchVkeysQq(q, 6) + searchGdStudio(q, "joox", ExternalMusicSource.QQ, 6)
            ExternalMusicSource.NETEASE -> searchVkeysNetEase(q, 6) + searchGdStudio(q, "netease", ExternalMusicSource.NETEASE, 6)
            ExternalMusicSource.KUGOU -> searchKugouOfficial(q, 6)
            ExternalMusicSource.KUWO -> searchKuwoOfficial(q, 8)
            ExternalMusicSource.MIGU -> searchMiguOfficial(q, 8)
            ExternalMusicSource.AUTO -> emptyList()
        }
        val ranked = rankOfficialStudioTracks(candidates, q)
        for (best in ranked.take(2)) {
            val resolved = when (best.source) {
                ExternalMusicSource.QQ -> if (best.urlId.startsWith("joox:")) {
                    resolveGdStudioStreamUrl("joox", best.urlId.removePrefix("joox:"), quality)?.let { wrapResolved(it) }
                } else {
                    resolveVkeysQqStreamAudio(best.id, quality)
                }
                ExternalMusicSource.NETEASE -> if (best.urlId.startsWith("gd:")) {
                    resolveGdStudioStreamUrl("netease", best.urlId.removePrefix("gd:"), quality)?.let { wrapResolved(it) }
                } else {
                    resolveVkeysNetEaseStreamAudio(best.id, quality)
                }
                ExternalMusicSource.KUGOU -> resolveKugouStreamUrl(best.id, best.copyrightId, quality)?.let { wrapResolved(it) }
                ExternalMusicSource.KUWO -> resolveKuwoStreamUrl(best.id, quality)?.let { wrapResolved(it) }
                ExternalMusicSource.MIGU -> resolveMiguStreamUrl(best, quality)?.let { wrapResolved(it) }
                ExternalMusicSource.AUTO -> null
            }
            if (resolved != null && resolved.url.isNotBlank()) return resolved
        }
        return null
    }

    // -------------------------------------------------------------------------
    // VKeys Open-Source QQ Music & NetEase API (https://api.vkeys.cn)
    // -------------------------------------------------------------------------
    private suspend fun searchVkeysQq(query: String, limit: Int): List<ExternalTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val raw = httpGet("https://api.vkeys.cn/v2/music/tencent?word=$encoded&num=$limit") ?: return emptyList()
        return parseVkeysQqSearchJson(raw)
    }

    private suspend fun resolveVkeysQqStreamAudio(
        id: String,
        quality: NetEaseQuality,
        dolbyOnly: Boolean = false,
    ): ResolvedExternalAudio? {
        val cleanId = id.trim()
        if (cleanId.isBlank()) return null
        val qOrder = when {
            dolbyOnly -> listOf(12, 13)
            quality == NetEaseQuality.DOLBY -> listOf(12, 13, 11, 10, 8, 6, 4)
            quality == NetEaseQuality.LOSSLESS -> listOf(11, 10, 8, 6, 4)
            quality == NetEaseQuality.EXHIGH -> listOf(8, 6, 4)
            else -> listOf(4, 6, 8)
        }
        val paramName = if (cleanId.all { it.isDigit() }) "id" else "mid"
        var bestFallback: ResolvedExternalAudio? = null
        for (q in qOrder) {
            val raw = httpGet("https://api.vkeys.cn/v2/music/tencent?$paramName=${URLEncoder.encode(cleanId, "UTF-8")}&quality=$q")
                ?: continue
            val resolved = runCatching {
                val obj = JSONObject(raw.trim())
                if (obj.optInt("code", -1) != 200) return@runCatching null
                val data = obj.optJSONObject("data") ?: return@runCatching null
                val streamUrl = data.optString("url").trim()
                if (!streamUrl.startsWith("http") || streamUrl == "null") return@runCatching null
                val normalized = normalizeHttps(streamUrl)
                val qLabel = data.optString("quality").trim()
                wrapResolved(normalized, qLabel)
            }.getOrNull()
            if (resolved != null) {
                if (dolbyOnly) {
                    if (resolved.isDolbyAtmos) return resolved
                    continue
                }
                if (quality == NetEaseQuality.DOLBY && q in 12..13 && !resolved.isDolbyAtmos) {
                    if (bestFallback == null) bestFallback = resolved
                    continue
                }
                return resolved
            }
        }
        return if (dolbyOnly) null else bestFallback
    }

    private suspend fun searchVkeysNetEase(query: String, limit: Int): List<ExternalTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val raw = httpGet("https://api.vkeys.cn/v2/music/netease?word=$encoded&num=$limit") ?: return emptyList()
        return parseVkeysNetEaseSearchJson(raw)
    }

    internal suspend fun resolveDolbyNetEaseFallback(songId: Long): ResolvedExternalAudio? =
        resolveVkeysNetEaseStreamAudio(songId.toString(), NetEaseQuality.DOLBY, dolbyOnly = true)

    private suspend fun resolveVkeysNetEaseStreamAudio(
        id: String,
        quality: NetEaseQuality,
        dolbyOnly: Boolean = false,
    ): ResolvedExternalAudio? {
        val cleanId = id.trim()
        if (cleanId.isBlank()) return null
        val qOrder = when {
            dolbyOnly -> listOf(9, 7)
            quality == NetEaseQuality.DOLBY -> listOf(9, 7, 6, 5, 4, 3, 2)
            quality == NetEaseQuality.LOSSLESS -> listOf(5, 4, 3, 2)
            quality == NetEaseQuality.EXHIGH -> listOf(4, 3, 2)
            else -> listOf(2, 3, 4)
        }
        var bestFallback: ResolvedExternalAudio? = null
        for (q in qOrder) {
            val raw = httpGet("https://api.vkeys.cn/v2/music/netease?id=${URLEncoder.encode(cleanId, "UTF-8")}&quality=$q")
                ?: continue
            val resolved = runCatching {
                val obj = JSONObject(raw.trim())
                if (obj.optInt("code", -1) != 200) return@runCatching null
                val data = obj.optJSONObject("data") ?: return@runCatching null
                val streamUrl = data.optString("url").trim()
                if (!streamUrl.startsWith("http") || streamUrl == "null") return@runCatching null
                val normalized = normalizeHttps(streamUrl)
                val qLabel = data.optString("quality").ifBlank { data.optString("level") }.trim()
                wrapResolved(normalized, qLabel)
            }.getOrNull()
            if (resolved != null) {
                if (dolbyOnly) {
                    if (resolved.isDolbyAtmos) return resolved
                    continue
                }
                if (quality == NetEaseQuality.DOLBY && q in listOf(9, 7) && !resolved.isDolbyAtmos) {
                    if (bestFallback == null) bestFallback = resolved
                    continue
                }
                return resolved
            }
        }
        return if (dolbyOnly) null else bestFallback
    }

    // -------------------------------------------------------------------------
    // GD Studio Open-Source API (JOOX + Cloud Full Catalog)
    // -------------------------------------------------------------------------
    private suspend fun searchGdStudio(
        query: String,
        apiSource: String,
        mappedSource: ExternalMusicSource,
        limit: Int,
    ): List<ExternalTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$GD_STUDIO_API?types=search&source=$apiSource&name=$encoded&count=$limit&pages=1"
        val raw = httpGet(url, referer = "https://music.gdstudio.xyz/") ?: return emptyList()
        return parseGdStudioSearchJson(raw, apiSource, mappedSource)
    }

    private suspend fun resolveGdStudioStreamUrl(
        apiSource: String,
        urlId: String,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): String? {
        val cleanId = urlId.trim()
        if (cleanId.isBlank()) return null
        val brOrder = when (quality) {
            NetEaseQuality.DOLBY, NetEaseQuality.LOSSLESS -> listOf(999, 740, 320, 192, 128)
            NetEaseQuality.EXHIGH -> listOf(320, 192, 128)
            NetEaseQuality.STANDARD -> listOf(128, 192, 320)
        }
        val encodedId = URLEncoder.encode(cleanId, "UTF-8")
        for (br in brOrder) {
            val url = "$GD_STUDIO_API?types=url&source=$apiSource&id=$encodedId&br=$br"
            val raw = httpGet(url, referer = "https://music.gdstudio.xyz/") ?: continue
            val parsed = runCatching {
                val obj = JSONObject(raw.trim())
                val streamUrl = obj.optString("url").trim()
                val sizeBytes = obj.optLong("size", 0L)
                if (streamUrl.startsWith("http") && (sizeBytes <= 0L || sizeBytes >= MIN_FULL_TRACK_BYTES)) {
                    normalizeHttps(streamUrl)
                } else null
            }.getOrNull()
            if (!parsed.isNullOrBlank()) return parsed
        }
        return null
    }

    // -------------------------------------------------------------------------
    // Kugou Official Search + Play Endpoint
    // -------------------------------------------------------------------------
    private suspend fun searchKugouOfficial(query: String, limit: Int): List<ExternalTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=$encoded&page=1&pagesize=$limit&showtype=1"
        val raw = httpGet(url, referer = "https://www.kugou.com/") ?: return emptyList()
        return parseKugouSearchJson(raw)
    }

    private suspend fun resolveKugouStreamUrl(
        hash: String,
        albumId: String,
        quality: NetEaseQuality,
    ): String? {
        val cleanHash = hash.trim()
        if (cleanHash.isBlank()) return null
        val key = md5("${cleanHash}kgcloudv2")
        val cmd = if (quality == NetEaseQuality.LOSSLESS || quality == NetEaseQuality.DOLBY) 26 else 25
        val trackerUrl = "https://trackercdn.kugou.com/i/v2/?appid=1005&pid=2&cmd=$cmd&behavior=play&hash=$cleanHash&key=$key&version=9108"
        val trackerRaw = httpGet(trackerUrl, referer = "https://www.kugou.com/")
        val trackerStream = trackerRaw?.let {
            runCatching {
                val obj = JSONObject(it.trim())
                val arr = obj.optJSONArray("url")
                val u = arr?.optString(0)?.trim().orEmpty()
                if (u.startsWith("http")) normalizeHttps(u) else null
            }.getOrNull()
        }
        if (!trackerStream.isNullOrBlank()) return trackerStream

        val aidPart = if (albumId.isNotBlank()) "&album_id=${URLEncoder.encode(albumId, "UTF-8")}" else ""
        val webRaw = httpGet(
            "https://wwwapi.kugou.com/yy/index.php?r=play/getdata&hash=$cleanHash$aidPart&mid=1234567890abcdef1234567890abcdef&platid=4",
            referer = "https://www.kugou.com/",
            extraHeaders = mapOf("Cookie" to "kg_mid=1234567890abcdef1234567890abcdef"),
        )
        return webRaw?.let {
            runCatching {
                val data = JSONObject(it.trim()).optJSONObject("data") ?: return@runCatching null
                val u = data.optString("play_url").ifBlank { data.optString("play_backup_url") }.trim()
                if (u.startsWith("http")) normalizeHttps(u) else null
            }.getOrNull()
        }
    }

    // -------------------------------------------------------------------------
    // Kuwo Official (guohuiyuan/music-lib)
    // -------------------------------------------------------------------------
    private suspend fun searchKuwoOfficial(query: String, limit: Int): List<ExternalTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.kuwo.cn/search/searchMusicBykeyWord" +
            "?vipver=1&client=kt&ft=music&cluster=0&strategy=2012&encoding=utf8" +
            "&rformat=json&mobi=1&issubtitle=1&show_copyright_off=1&pn=0&rn=$limit&all=$encoded"
        val raw = httpGet(url, referer = "https://www.kuwo.cn/") ?: return emptyList()
        return parseKuwoOfficialSearchJson(raw)
    }

    private suspend fun resolveKuwoStreamUrl(
        rid: String,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): String? {
        val cleanId = rid.removePrefix("MUSIC_").trim()
        if (cleanId.isBlank()) return null
        val randomUser = "C_APK_guanwang_${System.nanoTime()}${Random.nextInt(100_000, 999_999)}"
        val brOrder = when (quality) {
            NetEaseQuality.DOLBY, NetEaseQuality.LOSSLESS -> listOf("2000kflac", "320kmp3", "192kmp3", "128kmp3")
            NetEaseQuality.EXHIGH -> listOf("320kmp3", "192kmp3", "128kmp3")
            NetEaseQuality.STANDARD -> listOf("128kmp3", "192kmp3", "320kmp3")
        }
        for (br in brOrder) {
            val mobiUrl = "https://mobi.kuwo.cn/mobi.s" +
                "?f=web&source=kwplayercar_ar_6.0.0.9_B_jiakong_vh.apk&from=PC" +
                "&type=convert_url_with_sign&br=$br&rid=$cleanId&user=$randomUser"
            val raw = httpGet(mobiUrl, referer = "https://www.kuwo.cn/")
            val resolved = raw?.let {
                runCatching {
                    val data = JSONObject(it).optJSONObject("data") ?: return@runCatching null
                    val u = data.optString("url").trim()
                    val dur = data.optLong("duration", 0L)
                    if (u.startsWith("http") && (dur <= 0L || dur >= 45L)) u else null
                }.getOrNull()
            }
            if (!resolved.isNullOrBlank()) {
                return normalizeHttps(resolved)
            }
        }
        val v1 = httpGet(
            "https://www.kuwo.cn/api/v1/www/music/playUrl?mid=$cleanId&type=music&httpsStatus=1",
            referer = "https://www.kuwo.cn/",
        )
        val v1Url = v1?.let {
            runCatching {
                JSONObject(it).optJSONObject("data")?.optString("url")
            }.getOrNull()
        }
        if (!v1Url.isNullOrBlank() && v1Url.startsWith("http")) return normalizeHttps(v1Url)

        val direct = httpGet(
            "https://antiserver.kuwo.cn/anti.s?type=convert_url&rid=MUSIC_$cleanId&format=mp3&response=url",
            referer = "https://www.kuwo.cn/",
        )?.trim()
        if (!direct.isNullOrBlank() && direct.startsWith("http")) return normalizeHttps(direct)
        return null
    }

    // -------------------------------------------------------------------------
    // Migu Official (guohuiyuan/music-lib)
    // -------------------------------------------------------------------------
    private suspend fun searchMiguOfficial(query: String, limit: Int): List<ExternalTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val switchJson = URLEncoder.encode(
            """{"song":1,"album":0,"singer":0,"tagSong":0,"mvSong":0,"songlist":0,"bestShow":1}""",
            "UTF-8",
        )
        val url = "https://pd.musicapp.migu.cn/MIGUM2.0/v1.0/content/search_all.do" +
            "?ua=Android_migu&version=5.0.1&text=$encoded&pageNo=1&pageSize=$limit&searchSwitch=$switchJson"
        val raw = httpGet(url, referer = "https://music.migu.cn/") ?: return emptyList()
        return parseMiguOfficialSearchJson(raw)
    }

    private suspend fun resolveMiguStreamUrl(
        track: ExternalTrack,
        quality: NetEaseQuality = NetEaseQuality.EXHIGH,
    ): String? {
        if (track.directStreamUrl.startsWith("http") && quality != NetEaseQuality.LOSSLESS) {
            return normalizeHttps(track.directStreamUrl)
        }
        val contentId = track.id.trim()
        if (contentId.isBlank()) return null
        val cpidPart = if (track.copyrightId.isNotBlank()) "&copyrightId=${URLEncoder.encode(track.copyrightId, "UTF-8")}" else ""
        val toneOrder = when (quality) {
            NetEaseQuality.DOLBY, NetEaseQuality.LOSSLESS -> listOf("ZQ", "SQ", "HQ", "PQ")
            NetEaseQuality.EXHIGH -> listOf("HQ", "PQ", "SQ")
            NetEaseQuality.STANDARD -> listOf("PQ", "HQ")
        }
        for (tone in toneOrder) {
            val url = "https://c.musicapp.migu.cn/MIGUM2.0/v2.1/content/listen-url" +
                "?netType=01&resourceType=2&contentId=${URLEncoder.encode(contentId, "UTF-8")}$cpidPart&toneFlag=$tone"
            val raw = httpGet(
                url,
                referer = "https://music.migu.cn/",
                extraHeaders = mapOf(
                    "User-Agent" to "Android_migu/7.41.13 okhttp/3.12.13",
                    "channel" to "0146921",
                    "version" to "7.41.13",
                ),
            ) ?: continue
            val resolved = runCatching {
                val data = JSONObject(raw).optJSONObject("data") ?: return@runCatching null
                val direct = data.optString("url").trim()
                if (direct.startsWith("http") || direct.startsWith("//")) return@runCatching direct
                val songItem = data.optJSONObject("songItem")
                val rates = songItem?.optJSONArray("newRateFormats") ?: songItem?.optJSONArray("rateFormats")
                if (rates != null) {
                    for (i in rates.length() - 1 downTo 0) {
                        val fmt = rates.optJSONObject(i) ?: continue
                        val cand = fmt.optString("androidUrl").ifBlank { fmt.optString("url") }.trim()
                        if (cand.isNotBlank()) return@runCatching cand
                    }
                }
                null
            }.getOrNull()
            if (!resolved.isNullOrBlank()) {
                val fixed = normalizeMiguUrl(resolved)
                if (fixed.startsWith("http")) return fixed
            }
        }
        return null
    }

    private suspend fun httpGet(
        urlStr: String,
        referer: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        timeoutMs: Int = 3_500,
    ): String? {
        coroutineContext.ensureActive()
        val conn = runCatching { URL(urlStr).openConnection() as HttpURLConnection }.getOrNull() ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = timeoutMs.coerceIn(1_500, 6_000)
            conn.readTimeout = (timeoutMs + 1_000).coerceIn(2_000, 8_000)
            conn.setRequestProperty(
                "User-Agent",
                extraHeaders["User-Agent"]
                    ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            if (referer != null) conn.setRequestProperty("Referer", referer)
            for ((k, v) in extraHeaders) {
                if (k != "User-Agent") conn.setRequestProperty(k, v)
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { String(it.readBounded(1_572_864), Charsets.UTF_8) }
        } catch (_: IOException) {
            coroutineContext.ensureActive()
            null
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val GD_STUDIO_API = "https://music-api.gdstudio.xyz/api.php"
        private const val MIN_FULL_TRACK_BYTES = 650_000L

        private val DERIVATIVE_KEYWORDS = listOf(
            "翻唱", "二创", "dj", "remix", "伴奏", "30秒", "试听", "片段", "高潮",
            "live", "现场", "演唱会", "音乐节", "颁奖典礼", "铃声", "彩铃", "纯音乐",
            "吉他版", "钢琴版", "古筝", "笛子", "萨克斯", "二胡", "唢呐", "口哨",
            "变速", "慢摇", "加快", "升调", "降调", "cover", "karaoke", "ktv", "消音",
            "instrumental", "bgm", "夜店", "完整版翻唱", "女生版", "男生版", "烟嗓",
            "戏腔", "合集", "串烧", "sped up", "slowed", "reverb", "nightcore", "8d",
            "环绕", "清唱", "弹唱", "翻奏", "热播", "抖音", "网红", "助眠", "胎教",
            "mashup", "bootleg", "电音版", "舞曲",
        )

        private val PAREN_SUFFIX_REGEX = Regex("[（(\\[【].*?[）)\\]】]")

        private fun md5(input: String): String =
            MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        private fun normalizeHttps(url: String): String =
            when {
                url.startsWith("//") -> "https:$url"
                url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
                else -> url
            }

        private fun normalizeMiguUrl(raw: String): String {
            val trimmed = raw.trim()
            return when {
                trimmed.startsWith("ftp://218.200.160.122:21/") ->
                    "https://freetyst.nf.migu.cn/" + trimmed.removePrefix("ftp://218.200.160.122:21/")
                else -> normalizeHttps(trimmed)
            }
        }

        private fun normalizeForMatch(s: String): String =
            SongInfoMatch.simplify(s).lowercase().replace(Regex("[\\s\\p{Punct}（）【】《》·—]+"), "")

        private fun stripDecorations(s: String): String =
            normalizeForMatch(s.replace(PAREN_SUFFIX_REGEX, ""))

        internal fun rankOfficialStudioTracks(
            tracks: List<ExternalTrack>,
            query: String,
            strictSmart: Boolean = false,
        ): List<ExternalTrack> {
            if (tracks.isEmpty()) return emptyList()
            val qLower = SongInfoMatch.simplify(query).trim().lowercase()
            val qCompact = normalizeForMatch(qLower)
            val tokens = qLower
                .split(Regex("[\\s\\-_,，/·]+"))
                .map { it.trim() }
                .filter { tok -> tok.length >= 2 || tok.any { it.code in 0x4E00..0x9FFF } }
                .distinct()
            val userAskedDerivative = DERIVATIVE_KEYWORDS.any { qLower.contains(it) }

            data class Scored(
                val track: ExternalTrack,
                val score: Int,
                val dedupeKey: String,
                val isDerivative: Boolean,
                val strongMatch: Boolean,
            )

            val scoredList = tracks.mapNotNull { track ->
                val titleSimp = SongInfoMatch.simplify(track.title)
                val artistSimp = SongInfoMatch.simplify(track.artist)
                val albumSimp = SongInfoMatch.simplify(track.album)
                val titleNorm = normalizeForMatch(titleSimp)
                val titleClean = stripDecorations(titleSimp).ifBlank { titleNorm }
                val artistNorm = normalizeForMatch(artistSimp)
                val combinedNorm = "$titleNorm$artistNorm"

                // Reject 30s preview clips / ringtones unless user explicitly asked
                if (!userAskedDerivative && track.durationMs in 1L..45_000L) return@mapNotNull null

                // Require match in title or artist (do NOT let unrelated album-only matches pollute results)
                val matchedTokens = if (tokens.isEmpty()) 1 else tokens.count { tok ->
                    val tn = normalizeForMatch(tok)
                    tn.isNotBlank() && (titleNorm.contains(tn) || artistNorm.contains(tn))
                }
                if (tokens.size >= 2 && matchedTokens < 2 && titleClean != qCompact && titleNorm != qCompact) {
                    return@mapNotNull null
                }
                if (tokens.size == 1 && matchedTokens == 0 && !combinedNorm.contains(qCompact)) {
                    return@mapNotNull null
                }

                val hasDeriv = !userAskedDerivative && DERIVATIVE_KEYWORDS.any { kw ->
                    titleSimp.lowercase().contains(kw) ||
                        artistSimp.lowercase().contains(kw) ||
                        albumSimp.lowercase().contains(kw)
                }

                var s = matchedTokens * 42
                val exactTitle = titleClean == qCompact || titleNorm == qCompact
                val exactArtist = artistNorm == qCompact
                val prefixTitle = qCompact.length >= 2 && (titleClean.startsWith(qCompact) || titleNorm.startsWith(qCompact))
                val artistContains = qCompact.length >= 2 && artistNorm.contains(qCompact)

                when {
                    exactTitle -> s += 110
                    exactArtist -> s += 90
                    tokens.isNotEmpty() && (titleClean == normalizeForMatch(tokens.first()) || titleNorm == normalizeForMatch(tokens.first())) -> s += 75
                    prefixTitle -> s += 55
                    artistContains -> s += 45
                }
                if (tokens.size >= 2 && matchedTokens == tokens.size) s += 75

                // Penalize overly verbose/unrelated titles that only accidentally contain a short query substring
                if (!exactTitle && !artistContains && qCompact.isNotEmpty() && titleClean.length > qCompact.length * 3 + 4) {
                    s -= 55
                }
                if (hasDeriv) s -= 130
                if (track.durationMs >= 120_000L) s += 18
                else if (track.durationMs in 46_000L..89_999L) s -= 25

                when (track.source) {
                    ExternalMusicSource.QQ -> s += 26
                    ExternalMusicSource.NETEASE -> s += 18
                    ExternalMusicSource.KUGOU -> s += 16
                    ExternalMusicSource.KUWO -> s += 8
                    ExternalMusicSource.MIGU -> s += 6
                    ExternalMusicSource.AUTO -> Unit
                }
                if (track.coverUrl.startsWith("http")) s += 6

                val strongMatch = exactTitle || exactArtist || prefixTitle || artistContains ||
                    (tokens.size >= 2 && matchedTokens == tokens.size)
                val primaryArtist = artistNorm.substringBefore("/").take(14)
                val dedupeKey = "$titleClean|$primaryArtist"
                Scored(track, s, dedupeKey, hasDeriv, strongMatch)
            }

            // If clean official studio tracks exist, drop noisy covers / DJ / remix / karaoke variants
            val cleanPool = if (!userAskedDerivative) {
                val nonDeriv = scoredList.filterNot { it.isDerivative }
                if (nonDeriv.size >= 2 || (strictSmart && nonDeriv.isNotEmpty())) nonDeriv else scoredList
            } else {
                scoredList
            }

            val deduped = LinkedHashMap<String, Scored>()
            for (item in cleanPool.sortedByDescending { it.score }) {
                val existing = deduped[item.dedupeKey]
                if (existing == null) {
                    deduped[item.dedupeKey] = item
                } else if (existing.track.coverUrl.isBlank() && item.track.coverUrl.startsWith("http")) {
                    deduped[item.dedupeKey] = existing.copy(track = existing.track.copy(coverUrl = item.track.coverUrl))
                }
            }

            val sorted = deduped.values.sortedByDescending { it.score }
            if (sorted.isEmpty()) return emptyList()

            // In smart aggregated mode, prune weak tangential items when strong matches exist
            val filtered = if (strictSmart) {
                val strongCount = sorted.count { it.strongMatch }
                val topScore = sorted.first().score
                if (strongCount >= 2) {
                    sorted.filter { it.strongMatch || it.score >= topScore - 70 }
                } else {
                    sorted.filter { it.score >= topScore - 95 }
                }
            } else {
                sorted
            }
            return filtered.map { it.track }
        }

        internal fun parseVkeysQqSearchJson(raw: String): List<ExternalTrack> {
            val root = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return emptyList()
            if (root.optInt("code", -1) != 200) return emptyList()
            val arr = root.optJSONArray("data") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString()
                    ?: obj.optString("mid").trim().takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val title = obj.optString("song").trim()
                if (title.isBlank()) return@mapNotNull null
                val artist = obj.optString("singer").trim().ifBlank { "未知歌手" }
                val album = obj.optString("album").trim()
                val cover = obj.optString("cover").trim().let { if (it.startsWith("http")) normalizeHttps(it) else "" }
                ExternalTrack(
                    id = id,
                    source = ExternalMusicSource.QQ,
                    title = title,
                    artist = artist,
                    album = album,
                    picId = obj.optString("mid").trim(),
                    urlId = id,
                    coverUrl = cover,
                )
            }
        }

        internal fun parseVkeysNetEaseSearchJson(raw: String): List<ExternalTrack> {
            val root = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return emptyList()
            if (root.optInt("code", -1) != 200) return emptyList()
            val arr = root.optJSONArray("data") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: return@mapNotNull null
                val title = obj.optString("song").trim()
                if (title.isBlank()) return@mapNotNull null
                val artist = obj.optString("singer").trim().ifBlank { "未知歌手" }
                val album = obj.optString("album").trim()
                val cover = obj.optString("cover").trim().let {
                    if (it.startsWith("http")) {
                        val sec = normalizeHttps(it)
                        if (sec.contains(".music.126.net") && !sec.contains("param=")) "$sec?param=800y800" else sec
                    } else ""
                }
                ExternalTrack(
                    id = id,
                    source = ExternalMusicSource.NETEASE,
                    title = title,
                    artist = artist,
                    album = album,
                    picId = id,
                    urlId = id,
                    coverUrl = cover,
                )
            }
        }

        internal fun parseKugouSearchJson(raw: String): List<ExternalTrack> {
            val root = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val hash = obj.optString("hash").trim()
                val title = obj.optString("songname").trim()
                if (hash.isBlank() || title.isBlank()) return@mapNotNull null
                val artist = obj.optString("singername").trim().ifBlank { "未知歌手" }
                val album = obj.optString("album_name").trim()
                val albumId = obj.optString("album_id").trim()
                val durSec = obj.optLong("duration", 0L).coerceAtLeast(0L)
                ExternalTrack(
                    id = hash,
                    source = ExternalMusicSource.KUGOU,
                    title = title,
                    artist = artist,
                    album = album,
                    picId = hash,
                    urlId = hash,
                    durationMs = durSec * 1_000L,
                    copyrightId = albumId,
                )
            }
        }

        internal fun parseGdStudioSearchJson(
            raw: String,
            apiSource: String,
            source: ExternalMusicSource,
        ): List<ExternalTrack> {
            val arr = runCatching { JSONArray(raw.trim()) }.getOrNull() ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id").trim()
                val title = obj.optString("name").trim()
                if (id.isBlank() || title.isBlank()) return@mapNotNull null
                val artistsArr = obj.optJSONArray("artist")
                val artist = if (artistsArr != null && artistsArr.length() > 0) {
                    (0 until artistsArr.length()).mapNotNull { idx ->
                        artistsArr.optString(idx).trim().takeIf { it.isNotBlank() }
                    }.joinToString(" / ")
                } else {
                    obj.optString("artist").trim().ifBlank { "未知歌手" }
                }
                val album = obj.optString("album").trim()
                val picId = obj.optString("pic_id").trim()
                val urlId = obj.optString("url_id").trim().ifBlank { id }
                val cover = when {
                    apiSource == "joox" && picId.isNotBlank() -> "https://image.joox.com/JOOXcover/0/$picId/500"
                    else -> ""
                }
                val prefix = if (apiSource == "joox") "joox:" else "gd:"
                ExternalTrack(
                    id = id,
                    source = source,
                    title = title,
                    artist = artist,
                    album = album,
                    picId = picId,
                    urlId = "$prefix$urlId",
                    coverUrl = cover,
                )
            }
        }

        internal fun parseKuwoOfficialSearchJson(raw: String): List<ExternalTrack> {
            val normalized = raw.trim().replace("'", "\"")
            val root = runCatching { JSONObject(normalized) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("abslist") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                if (obj.has("bitSwitch") && obj.optInt("bitSwitch", 1) == 0) return@mapNotNull null
                val rid = obj.optString("MUSICRID").removePrefix("MUSIC_").trim()
                val title = obj.optString("SONGNAME").ifBlank { obj.optString("NAME") }.trim()
                if (rid.isBlank() || title.isBlank()) return@mapNotNull null
                val artist = obj.optString("ARTIST").trim().ifBlank { "未知歌手" }
                val album = obj.optString("ALBUM").trim()
                val durSec = obj.optString("DURATION").toLongOrNull() ?: 0L
                val rawPic = obj.optString("hts_MVPIC").ifBlank { obj.optString("web_albumpic_short") }.trim()
                val cover = when {
                    rawPic.startsWith("http") -> normalizeHttps(rawPic)
                    rawPic.isNotBlank() -> "https://img4.kuwo.cn/star/albumcover/${rawPic.removePrefix("/")}"
                    else -> ""
                }
                ExternalTrack(
                    id = rid,
                    source = ExternalMusicSource.KUWO,
                    title = title,
                    artist = artist,
                    album = album,
                    picId = rid,
                    urlId = rid,
                    coverUrl = cover,
                    durationMs = durSec * 1_000L,
                )
            }
        }

        internal fun parseMiguOfficialSearchJson(raw: String): List<ExternalTrack> {
            val root = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONObject("songResultData")?.optJSONArray("result") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val contentId = obj.optString("contentId").ifBlank { obj.optString("id") }.trim()
                val copyrightId = obj.optString("copyrightId").trim()
                val title = obj.optString("name").trim()
                if (contentId.isBlank() || title.isBlank()) return@mapNotNull null
                val singers = obj.optJSONArray("singers")
                val artist = if (singers != null && singers.length() > 0) {
                    (0 until singers.length()).mapNotNull { idx ->
                        singers.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
                    }.joinToString(" / ")
                } else {
                    "未知歌手"
                }
                val albums = obj.optJSONArray("albums")
                val album = albums?.optJSONObject(0)?.optString("name").orEmpty().trim()
                val imgItems = obj.optJSONArray("imgItems")
                val coverRaw = imgItems?.optJSONObject(0)?.optString("img").orEmpty().trim()
                val cover = if (coverRaw.isNotBlank()) normalizeHttps(coverRaw) else ""
                ExternalTrack(
                    id = contentId,
                    source = ExternalMusicSource.MIGU,
                    title = title,
                    artist = artist,
                    album = album,
                    picId = contentId,
                    urlId = contentId,
                    coverUrl = cover,
                    copyrightId = copyrightId,
                )
            }
        }

        internal fun isExternalDolby(qualityLabel: String, url: String = ""): Boolean {
            val q = qualityLabel.lowercase()
            val u = url.lowercase()
            return q.contains("杜比") || q.contains("全景声") || q.contains("dolby") ||
                q.contains("atmos") || q.contains("空间音频") || q.contains("eac3") ||
                q.contains("ec-3") || q.contains("ac4") || q.contains("ac-4") ||
                u.contains("/d001") || u.contains("/d000") || u.contains("/q000") ||
                u.contains("dolby") || u.contains("atmos") || u.contains("eac3") || u.contains("joc")
        }

        internal fun isExternalLossless(qualityLabel: String, url: String = ""): Boolean {
            if (isExternalDolby(qualityLabel, url)) return false
            val q = qualityLabel.lowercase()
            val u = url.lowercase()
            return q.contains("无损") || q.contains("sq") || q.contains("flac") ||
                q.contains("hi-res") || q.contains("hires") || q.contains("母带") ||
                q.contains("master") || q.contains("臻品") ||
                u.contains(".flac") || u.contains("/f000") || u.contains("/rs01")
        }
    }
}
