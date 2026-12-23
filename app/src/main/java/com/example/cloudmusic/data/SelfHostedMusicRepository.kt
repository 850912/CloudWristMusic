package com.cloudwrist.music.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID

enum class SelfHostedProtocol(val label: String) {
    SUBSONIC("Subsonic / Navidrome"),
    WEBDAV("WebDAV 网盘 / NAS"),
}

data class SelfHostedServer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: SelfHostedProtocol,
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("protocol", protocol.name)
        .put("baseUrl", baseUrl)
        .put("username", username)
        .put("password", password)

    companion object {
        fun fromJson(obj: JSONObject): SelfHostedServer? {
            val url = obj.optString("baseUrl").trim()
            if (url.isBlank()) return null
            val proto = runCatching { SelfHostedProtocol.valueOf(obj.optString("protocol")) }
                .getOrDefault(SelfHostedProtocol.SUBSONIC)
            return SelfHostedServer(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = obj.optString("name").ifBlank { url },
                protocol = proto,
                baseUrl = url,
                username = obj.optString("username"),
                password = obj.optString("password"),
            )
        }
    }
}

/**
 * Self-hosted music library client supporting:
 * 1. Subsonic / OpenSubsonic / Navidrome REST API (v1.16.1 salted MD5 auth, ping, search3, random songs, streaming)
 * 2. WebDAV (PROPFIND XML directory listing with Basic Auth for NAS / Alist / Nextcloud / Jianguoyun)
 */
class SelfHostedMusicRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("self_hosted_music_prefs", Context.MODE_PRIVATE)
    private val _servers = MutableStateFlow<List<SelfHostedServer>>(loadServers())
    val servers: StateFlow<List<SelfHostedServer>> = _servers.asStateFlow()

    private fun loadServers(): List<SelfHostedServer> {
        val raw = prefs.getString("servers_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let(SelfHostedServer::fromJson)?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveServers(list: List<SelfHostedServer>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("servers_json", arr.toString()).apply()
        _servers.value = list
    }

    fun upsertServer(server: SelfHostedServer) {
        val clean = server.copy(baseUrl = server.baseUrl.trim().trimEnd('/'))
        val updated = listOf(clean) + _servers.value.filterNot { it.id == clean.id }
        saveServers(updated)
    }

    fun removeServer(serverId: String) {
        saveServers(_servers.value.filterNot { it.id == serverId })
    }

    suspend fun testConnection(server: SelfHostedServer): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        when (server.protocol) {
            SelfHostedProtocol.SUBSONIC -> {
                val url = buildSubsonicUrl(server, "ping.view")
                val raw = SharedHttpClient.getText(url, connectTimeoutMs = 5_000L, readTimeoutMs = 6_000L)
                    ?: return@withContext false to "无法连接到服务器，请检查地址与网络"
                val ok = runCatching {
                    JSONObject(raw).optJSONObject("subsonic-response")?.optString("status") == "ok"
                }.getOrDefault(false)
                if (ok) true to "连接成功（Subsonic / Navidrome 正常）" else false to "鉴权失败，请检查用户名与密码"
            }
            SelfHostedProtocol.WEBDAV -> {
                val tracks = runCatching { listWebDavTracks(server, maxResults = 5) }.getOrNull()
                if (tracks != null) {
                    true to "WebDAV 连接成功（当前目录发现 ${tracks.size} 首音频）"
                } else {
                    false to "WebDAV 访问失败，请检查地址与凭据"
                }
            }
        }
    }

    suspend fun browseOrSearch(
        server: SelfHostedServer,
        query: String = "",
        limit: Int = 50,
    ): List<ExternalTrack> = withContext(Dispatchers.IO) {
        when (server.protocol) {
            SelfHostedProtocol.SUBSONIC -> {
                if (query.isBlank()) {
                    val url = buildSubsonicUrl(server, "getRandomSongs.view", mapOf("size" to limit.coerceIn(1, 100).toString()))
                    val raw = SharedHttpClient.getText(url) ?: return@withContext emptyList()
                    parseSubsonicSongs(raw, server, arrayPath = "randomSongs")
                } else {
                    val url = buildSubsonicUrl(
                        server,
                        "search3.view",
                        mapOf("query" to query.trim(), "songCount" to limit.coerceIn(1, 100).toString(), "artistCount" to "0", "albumCount" to "0"),
                    )
                    val raw = SharedHttpClient.getText(url) ?: return@withContext emptyList()
                    parseSubsonicSongs(raw, server, arrayPath = "searchResult3")
                }
            }
            SelfHostedProtocol.WEBDAV -> {
                val all = listWebDavTracks(server, maxResults = limit * 2) ?: emptyList()
                val q = query.trim().lowercase()
                val filtered = if (q.isBlank()) all else all.filter {
                    q in it.title.lowercase() || q in it.artist.lowercase() || q in it.album.lowercase()
                }
                filtered.take(limit)
            }
        }
    }

    suspend fun fetchSubsonicAlbums(
        server: SelfHostedServer,
        type: String = "newest",
        size: Int = 40,
    ): List<SelfHostedAlbum> = withContext(Dispatchers.IO) {
        if (server.protocol != SelfHostedProtocol.SUBSONIC) return@withContext emptyList()
        val url = buildSubsonicUrl(server, "getAlbumList2.view", mapOf("type" to type, "size" to size.coerceIn(1, 100).toString()))
        val raw = SharedHttpClient.getText(url) ?: return@withContext emptyList()
        parseSubsonicAlbums(raw, server)
    }

    suspend fun fetchSubsonicAlbumTracks(
        server: SelfHostedServer,
        albumId: String,
    ): List<ExternalTrack> = withContext(Dispatchers.IO) {
        if (server.protocol != SelfHostedProtocol.SUBSONIC) return@withContext emptyList()
        val url = buildSubsonicUrl(server, "getAlbum.view", mapOf("id" to albumId))
        val raw = SharedHttpClient.getText(url) ?: return@withContext emptyList()
        parseSubsonicSongs(raw, server, arrayPath = "album")
    }

    suspend fun fetchSubsonicPlaylists(server: SelfHostedServer): List<SelfHostedPlaylist> = withContext(Dispatchers.IO) {
        if (server.protocol != SelfHostedProtocol.SUBSONIC) return@withContext emptyList()
        val url = buildSubsonicUrl(server, "getPlaylists.view")
        val raw = SharedHttpClient.getText(url) ?: return@withContext emptyList()
        parseSubsonicPlaylists(raw)
    }

    suspend fun fetchSubsonicPlaylistTracks(
        server: SelfHostedServer,
        playlistId: String,
    ): List<ExternalTrack> = withContext(Dispatchers.IO) {
        if (server.protocol != SelfHostedProtocol.SUBSONIC) return@withContext emptyList()
        val url = buildSubsonicUrl(server, "getPlaylist.view", mapOf("id" to playlistId))
        val raw = SharedHttpClient.getText(url) ?: return@withContext emptyList()
        parseSubsonicSongs(raw, server, arrayPath = "playlist", songArrayKey = "entry")
    }

    suspend fun browseWebDavDirectory(
        server: SelfHostedServer,
        directoryUrl: String? = null,
        maxResults: Int = 200,
    ): WebDavBrowseResult = withContext(Dispatchers.IO) {
        val targetUrl = (directoryUrl?.takeIf { it.isNotBlank() } ?: (server.baseUrl.trim().trimEnd('/') + "/"))
            .let { if (it.endsWith("/")) it else "$it/" }
        val xml = executeWebDavPropfind(server, targetUrl) ?: return@withContext WebDavBrowseResult()
        parseWebDavEntries(xml, server, targetUrl, maxResults)
    }

    private fun executeWebDavPropfind(server: SelfHostedServer, targetUrl: String): String? {
        val body = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:displayname/><d:getcontentlength/><d:resourcetype/></d:prop></d:propfind>"""
            .toRequestBody("application/xml; charset=utf-8".toMediaType())
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .method("PROPFIND", body)
            .header("Depth", "1")
        if (server.username.isNotBlank()) {
            reqBuilder.header("Authorization", Credentials.basic(server.username, server.password))
        }
        return runCatching {
            SharedHttpClient.client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 207) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    private fun listWebDavTracks(server: SelfHostedServer, maxResults: Int = 120): List<ExternalTrack>? {
        val cleanBase = server.baseUrl.trim().trimEnd('/') + "/"
        val xml = executeWebDavPropfind(server, cleanBase) ?: return null
        return parseWebDavPropfindXml(xml, server, maxResults)
    }

    companion object {
        @Volatile
        private var instance: SelfHostedMusicRepository? = null

        fun getInstance(context: Context): SelfHostedMusicRepository =
            instance ?: synchronized(this) {
                instance ?: SelfHostedMusicRepository(context.applicationContext).also { instance = it }
            }

        private val AUDIO_EXTS = setOf("flac", "mp3", "m4a", "aac", "ogg", "opus", "wav", "alac", "ape", "wma", "dsf", "dff")

        internal fun md5Hex(input: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                sb.append(Character.forDigit(v ushr 4, 16))
                sb.append(Character.forDigit(v and 0x0F, 16))
            }
            return sb.toString()
        }

        internal fun buildSubsonicUrl(
            server: SelfHostedServer,
            endpoint: String,
            extraParams: Map<String, String> = emptyMap(),
            saltOverride: String? = null,
        ): String {
            val base = server.baseUrl.trim().trimEnd('/')
            val salt = saltOverride ?: UUID.randomUUID().toString().replace("-", "").take(10)
            val token = md5Hex(server.password + salt)
            val params = LinkedHashMap<String, String>()
            params["u"] = server.username
            params["t"] = token
            params["s"] = salt
            params["v"] = "1.16.1"
            params["c"] = "CloudWristMusic"
            params["f"] = "json"
            params.putAll(extraParams)
            val query = params.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }
            return "$base/rest/$endpoint?$query"
        }

        internal fun parseSubsonicAlbums(
            rawJson: String,
            server: SelfHostedServer,
        ): List<SelfHostedAlbum> = runCatching {
            val root = JSONObject(rawJson).optJSONObject("subsonic-response") ?: return@runCatching emptyList()
            val container = root.optJSONObject("albumList2") ?: return@runCatching emptyList()
            val arr = container.optJSONArray("album") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val name = o.optString("name").ifBlank { o.optString("title") }.trim()
                    if (id.isBlank() || name.isBlank()) continue
                    val coverArtId = o.optString("coverArt")
                    add(
                        SelfHostedAlbum(
                            id = id,
                            name = name,
                            artist = o.optString("artist").ifBlank { server.name },
                            songCount = o.optInt("songCount", 0).coerceAtLeast(0),
                            coverUrl = if (coverArtId.isNotBlank()) {
                                buildSubsonicUrl(server, "getCoverArt.view", mapOf("id" to coverArtId, "size" to "300"))
                            } else "",
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())

        internal fun parseSubsonicPlaylists(rawJson: String): List<SelfHostedPlaylist> = runCatching {
            val root = JSONObject(rawJson).optJSONObject("subsonic-response") ?: return@runCatching emptyList()
            val container = root.optJSONObject("playlists") ?: return@runCatching emptyList()
            val arr = container.optJSONArray("playlist") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val name = o.optString("name").trim()
                    if (id.isBlank() || name.isBlank()) continue
                    add(
                        SelfHostedPlaylist(
                            id = id,
                            name = name,
                            songCount = o.optInt("songCount", 0).coerceAtLeast(0),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())

        internal fun parseSubsonicSongs(
            rawJson: String,
            server: SelfHostedServer,
            arrayPath: String,
            songArrayKey: String = "song",
        ): List<ExternalTrack> = runCatching {
            val root = JSONObject(rawJson).optJSONObject("subsonic-response") ?: return@runCatching emptyList()
            val container = root.optJSONObject(arrayPath) ?: return@runCatching emptyList()
            val arr = container.optJSONArray(songArrayKey) ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val title = o.optString("title").trim()
                    if (id.isBlank() || title.isBlank()) continue
                    val artist = o.optString("artist").ifBlank { server.name }
                    val album = o.optString("album").ifBlank { server.name }
                    val durationMs = o.optLong("duration", 0L).coerceAtLeast(0L) * 1_000L
                    val coverArtId = o.optString("coverArt")
                    val coverUrl = if (coverArtId.isNotBlank()) {
                        buildSubsonicUrl(server, "getCoverArt.view", mapOf("id" to coverArtId, "size" to "600"))
                    } else ""
                    val streamUrl = buildSubsonicUrl(server, "stream.view", mapOf("id" to id))
                    add(
                        ExternalTrack(
                            id = "sub_${server.id.take(8)}_$id",
                            source = ExternalMusicSource.KUWO, // Direct stream URL bypasses source resolver
                            title = title,
                            artist = artist,
                            album = album,
                            coverUrl = coverUrl,
                            durationMs = durationMs,
                            directStreamUrl = streamUrl,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())

        internal fun parseWebDavEntries(
            xml: String,
            server: SelfHostedServer,
            currentDirUrl: String = server.baseUrl.trim().trimEnd('/') + "/",
            maxResults: Int = 200,
        ): WebDavBrowseResult {
            val responseRegex = Regex(
                """<(?:[a-zA-Z0-9_-]+:)?response\b[^>]*>(.*?)</(?:[a-zA-Z0-9_-]+:)?response>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
            val hrefRegex = Regex("""<(?:[a-zA-Z0-9_-]+:)?href[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?href>""", RegexOption.IGNORE_CASE)
            val collectionRegex = Regex("""<(?:[a-zA-Z0-9_-]+:)?collection\b""", RegexOption.IGNORE_CASE)

            val normalizedCurrent = currentDirUrl.trim().trimEnd('/') + "/"
            val baseUri = runCatching { URI(normalizedCurrent) }.getOrNull() ?: return WebDavBrowseResult()
            val currentPathNormalized = runCatching { URLDecoder.decode(baseUri.rawPath.orEmpty(), "UTF-8") }
                .getOrDefault(baseUri.path.orEmpty()).trimEnd('/')

            val authPrefix = if (server.username.isNotBlank()) {
                val u = URLEncoder.encode(server.username, "UTF-8").replace("+", "%20")
                val p = URLEncoder.encode(server.password, "UTF-8").replace("+", "%20")
                "$u:$p@"
            } else ""

            val folders = mutableListOf<WebDavFolder>()
            val tracks = mutableListOf<ExternalTrack>()
            val seenFolders = HashSet<String>()
            val seenTracks = HashSet<String>()

            val blocks = responseRegex.findAll(xml).map { it.groupValues[1] }.toList()
            if (blocks.isEmpty()) {
                // Fallback for minimal XML snippets without <response> wrapper
                return WebDavBrowseResult(tracks = parseWebDavPropfindXml(xml, server, maxResults))
            }

            for (block in blocks) {
                val rawHref = hrefRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                if (rawHref.isBlank()) continue
                val resolved = runCatching { baseUri.resolve(rawHref).toString() }.getOrNull() ?: continue
                val resolvedUri = runCatching { URI(resolved) }.getOrNull()
                val resolvedPath = runCatching { URLDecoder.decode(resolvedUri?.rawPath.orEmpty(), "UTF-8") }
                    .getOrDefault(resolvedUri?.path.orEmpty()).trimEnd('/')
                if (resolvedPath == currentPathNormalized) continue // skip self entry

                val isCollection = rawHref.endsWith("/") || collectionRegex.containsMatchIn(block)
                val decoded = runCatching { URLDecoder.decode(rawHref.trimEnd('/'), "UTF-8") }.getOrDefault(rawHref.trimEnd('/'))
                val entryName = decoded.substringAfterLast('/').trim()
                if (entryName.isBlank()) continue

                if (isCollection) {
                    val dirUrl = resolved.trimEnd('/') + "/"
                    if (seenFolders.add(dirUrl)) {
                        folders += WebDavFolder(name = entryName, url = dirUrl)
                    }
                    continue
                }

                if (tracks.size >= maxResults) continue
                val ext = entryName.substringAfterLast('.', "").lowercase()
                if (ext !in AUDIO_EXTS) continue
                if (!seenTracks.add(resolved)) continue

                val streamUrl = if (authPrefix.isNotBlank() && "://" in resolved && "@" !in resolved.substringAfter("://").substringBefore('/')) {
                    val scheme = resolved.substringBefore("://")
                    val rest = resolved.substringAfter("://")
                    "$scheme://$authPrefix$rest"
                } else {
                    resolved
                }
                val stem = entryName.substringBeforeLast('.')
                val parts = stem.split(" - ", limit = 2)
                val artist = if (parts.size == 2) parts[0].trim() else server.name
                val title = if (parts.size == 2) parts[1].trim() else stem
                tracks += ExternalTrack(
                    id = "dav_${md5Hex(resolved).take(16)}",
                    source = ExternalMusicSource.KUWO,
                    title = title.ifBlank { stem },
                    artist = artist.ifBlank { server.name },
                    album = server.name,
                    durationMs = 0L,
                    directStreamUrl = streamUrl,
                )
            }
            return WebDavBrowseResult(
                folders = folders.sortedBy { it.name.lowercase() },
                tracks = tracks,
            )
        }

        internal fun parseWebDavPropfindXml(
            xml: String,
            server: SelfHostedServer,
            maxResults: Int = 120,
        ): List<ExternalTrack> {
            val hrefRegex = Regex("""<(?:[a-zA-Z0-9_-]+:)?href[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?href>""", RegexOption.IGNORE_CASE)
            val baseUri = runCatching { URI(server.baseUrl.trim().trimEnd('/') + "/") }.getOrNull() ?: return emptyList()
            val authPrefix = if (server.username.isNotBlank()) {
                val u = URLEncoder.encode(server.username, "UTF-8").replace("+", "%20")
                val p = URLEncoder.encode(server.password, "UTF-8").replace("+", "%20")
                "$u:$p@"
            } else ""
            val tracks = mutableListOf<ExternalTrack>()
            val seen = HashSet<String>()
            for (match in hrefRegex.findAll(xml)) {
                if (tracks.size >= maxResults) break
                val rawHref = match.groupValues.getOrNull(1)?.trim().orEmpty()
                if (rawHref.isBlank() || rawHref.endsWith("/")) continue
                val decoded = runCatching { URLDecoder.decode(rawHref, "UTF-8") }.getOrDefault(rawHref)
                val fileName = decoded.substringAfterLast('/').trim()
                val ext = fileName.substringAfterLast('.', "").lowercase()
                if (ext !in AUDIO_EXTS) continue
                val resolved = runCatching { baseUri.resolve(rawHref).toString() }.getOrNull() ?: continue
                if (!seen.add(resolved)) continue
                val streamUrl = if (authPrefix.isNotBlank() && "://" in resolved && "@" !in resolved.substringAfter("://").substringBefore('/')) {
                    val scheme = resolved.substringBefore("://")
                    val rest = resolved.substringAfter("://")
                    "$scheme://$authPrefix$rest"
                } else {
                    resolved
                }
                val stem = fileName.substringBeforeLast('.')
                val parts = stem.split(" - ", limit = 2)
                val artist = if (parts.size == 2) parts[0].trim() else server.name
                val title = if (parts.size == 2) parts[1].trim() else stem
                tracks += ExternalTrack(
                    id = "dav_${md5Hex(resolved).take(16)}",
                    source = ExternalMusicSource.KUWO,
                    title = title.ifBlank { stem },
                    artist = artist.ifBlank { server.name },
                    album = server.name,
                    durationMs = 0L,
                    directStreamUrl = streamUrl,
                )
            }
            return tracks
        }
    }
}

data class SelfHostedAlbum(
    val id: String,
    val name: String,
    val artist: String,
    val songCount: Int = 0,
    val coverUrl: String = "",
)

data class SelfHostedPlaylist(
    val id: String,
    val name: String,
    val songCount: Int = 0,
)

data class WebDavFolder(
    val name: String,
    val url: String,
)

data class WebDavBrowseResult(
    val folders: List<WebDavFolder> = emptyList(),
    val tracks: List<ExternalTrack> = emptyList(),
)
