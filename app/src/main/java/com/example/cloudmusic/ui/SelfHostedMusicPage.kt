package com.cloudwrist.music.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.cloudwrist.music.data.DownloadStatus
import com.cloudwrist.music.data.ExternalMusicRepository
import com.cloudwrist.music.data.ExternalTrack
import com.cloudwrist.music.data.LyricsRepository
import com.cloudwrist.music.data.NetEaseDownloadRepository
import com.cloudwrist.music.data.SelfHostedAlbum
import com.cloudwrist.music.data.SelfHostedMusicRepository
import com.cloudwrist.music.data.SelfHostedPlaylist
import com.cloudwrist.music.data.SelfHostedProtocol
import com.cloudwrist.music.data.SelfHostedServer
import com.cloudwrist.music.data.WebDavFolder
import kotlinx.coroutines.launch

@Composable
internal fun SelfHostedLibraryPanel(
    onPlayTrack: (ExternalTrack, List<ExternalTrack>) -> Unit,
    externalRepository: ExternalMusicRepository? = null,
    downloadRepository: NetEaseDownloadRepository? = null,
    lyricsRepository: LyricsRepository? = null,
    onDownloaded: () -> Unit = {},
) {
    val context = LocalContext.current
    val repo = remember(context) { SelfHostedMusicRepository.getInstance(context) }
    val servers by repo.servers.collectAsStateWithLifecycle()
    val downloadStatuses by (downloadRepository?.statuses?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyMap<Long, DownloadStatus>()) })
    val dlQuality = LocalUiCustomization.current.downloadQuality
    val scope = rememberCoroutineScope()

    var selectedServerId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddForm by rememberSaveable { mutableStateOf(false) }
    var formProtocol by rememberSaveable { mutableStateOf(SelfHostedProtocol.SUBSONIC) }
    var formName by rememberSaveable { mutableStateOf("") }
    var formUrl by rememberSaveable { mutableStateOf("https://") }
    var formUser by rememberSaveable { mutableStateOf("") }
    var formPass by rememberSaveable { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var subsonicTab by rememberSaveable { mutableIntStateOf(0) } // 0=曲目, 1=专辑, 2=歌单
    var drillTitle by remember { mutableStateOf<String?>(null) }
    var albums by remember { mutableStateOf<List<SelfHostedAlbum>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<SelfHostedPlaylist>>(emptyList()) }
    var webDavStack by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) } // (label, url)
    var webDavFolders by remember { mutableStateOf<List<WebDavFolder>>(emptyList()) }
    var tracks by remember { mutableStateOf<List<ExternalTrack>>(emptyList()) }
    var loadingTracks by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    val activeServer = servers.firstOrNull { it.id == selectedServerId } ?: servers.firstOrNull()

    fun loadCurrentView(srv: SelfHostedServer) {
        scope.launch {
            loadingTracks = true
            statusMsg = null
            when (srv.protocol) {
                SelfHostedProtocol.SUBSONIC -> {
                    drillTitle = null
                    when (subsonicTab) {
                        0 -> {
                            tracks = runCatching { repo.browseOrSearch(srv, query = searchQuery) }.getOrDefault(emptyList())
                            if (tracks.isEmpty()) statusMsg = "未发现曲目，请检查路径或点击刷新"
                        }
                        1 -> {
                            albums = runCatching { repo.fetchSubsonicAlbums(srv) }.getOrDefault(emptyList())
                            if (albums.isEmpty()) statusMsg = "暂无专辑"
                        }
                        2 -> {
                            playlists = runCatching { repo.fetchSubsonicPlaylists(srv) }.getOrDefault(emptyList())
                            if (playlists.isEmpty()) statusMsg = "暂无歌单"
                        }
                    }
                }
                SelfHostedProtocol.WEBDAV -> {
                    val currentUrl = webDavStack.lastOrNull()?.second
                    val result = runCatching { repo.browseWebDavDirectory(srv, currentUrl) }.getOrDefault(com.cloudwrist.music.data.WebDavBrowseResult())
                    val q = searchQuery.trim().lowercase()
                    webDavFolders = if (q.isBlank()) result.folders else result.folders.filter { q in it.name.lowercase() }
                    tracks = if (q.isBlank()) result.tracks else result.tracks.filter {
                        q in it.title.lowercase() || q in it.artist.lowercase()
                    }
                    if (webDavFolders.isEmpty() && tracks.isEmpty()) {
                        statusMsg = "当前目录为空或未发现支持音频"
                    }
                }
            }
            loadingTracks = false
        }
    }

    LaunchedEffect(activeServer?.id, subsonicTab) {
        val srv = activeServer ?: return@LaunchedEffect
        webDavStack = emptyList()
        drillTitle = null
        loadCurrentView(srv)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "自建曲库 · Navidrome / WebDAV",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                    .clickable { showAddForm = !showAddForm }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    if (showAddForm) "收起" else "+ 添加服务器",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        if (showAddForm) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SelfHostedProtocol.entries.forEach { proto ->
                        val active = formProtocol == proto
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.08f))
                                .clickable { formProtocol = proto },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                proto.label,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
                SelfHostedInputField(label = "名称", value = formName, placeholder = "如：家庭 NAS", onChange = { formName = it })
                SelfHostedInputField(label = "地址", value = formUrl, placeholder = "https://music.example.com", onChange = { formUrl = it })
                SelfHostedInputField(label = "账号", value = formUser, placeholder = "用户名（可选）", onChange = { formUser = it })
                SelfHostedInputField(label = "密码", value = formPass, placeholder = "密码 / 应用口令", onChange = { formPass = it })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(enabled = !testing) {
                                val candidate = SelfHostedServer(
                                    name = formName.ifBlank { formProtocol.label },
                                    protocol = formProtocol,
                                    baseUrl = formUrl.trim(),
                                    username = formUser.trim(),
                                    password = formPass,
                                )
                                testing = true
                                scope.launch {
                                    val (_, msg) = repo.testConnection(candidate)
                                    testing = false
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (testing) "测试中…" else "测试连接", fontSize = 11.sp, color = Color.White)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable {
                                val cleanUrl = formUrl.trim()
                                if (cleanUrl.length < 8) {
                                    Toast.makeText(context, "请输入完整服务器地址", Toast.LENGTH_SHORT).show()
                                    return@clickable
                                }
                                val srv = SelfHostedServer(
                                    name = formName.ifBlank { formProtocol.label },
                                    protocol = formProtocol,
                                    baseUrl = cleanUrl,
                                    username = formUser.trim(),
                                    password = formPass,
                                )
                                repo.upsertServer(srv)
                                selectedServerId = srv.id
                                showAddForm = false
                                Toast.makeText(context, "已保存「${srv.name}」", Toast.LENGTH_SHORT).show()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("保存", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        }

        if (servers.isEmpty() && !showAddForm) {
            Text(
                "支持 Navidrome / Subsonic / OpenSubsonic（支持曲目/专辑/歌单分类）与 WebDAV（支持子目录层级浏览与一键离线缓存）。点击右上角「+ 添加服务器」开始直连无损串流。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }

        if (servers.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                servers.forEach { srv ->
                    val isSel = srv.id == activeServer?.id
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isSel) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.08f))
                            .clickable { selectedServerId = srv.id }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            srv.name,
                            fontSize = 11.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            maxLines = 1,
                        )
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "删除服务器",
                            modifier = Modifier
                                .size(13.dp)
                                .clickable { repo.removeServer(srv.id) },
                            tint = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (activeServer != null) {
            // Subsonic category tabs
            if (activeServer.protocol == SelfHostedProtocol.SUBSONIC) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("随机 / 搜索", "专辑", "歌单").forEachIndexed { idx, label ->
                        val active = subsonicTab == idx && drillTitle == null
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.08f))
                                .clickable {
                                    subsonicTab = idx
                                    drillTitle = null
                                    loadCurrentView(activeServer)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Drill-down header for Subsonic album/playlist or WebDAV subfolder
            if (drillTitle != null || webDavStack.isNotEmpty()) {
                val navLabel = drillTitle ?: webDavStack.joinToString(" / ") { it.first }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f))
                        .clickable {
                            if (drillTitle != null) {
                                drillTitle = null
                            } else if (webDavStack.isNotEmpty()) {
                                webDavStack = webDavStack.dropLast(1)
                                loadCurrentView(activeServer)
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回上级", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "返回 · $navLabel",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) {
                            Text(
                                if (activeServer.protocol == SelfHostedProtocol.WEBDAV) "筛选当前目录曲目或文件夹…" else "在 ${activeServer.name} 中搜索曲目…",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    },
                )
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = "搜索",
                    modifier = Modifier
                        .size(20.dp)
                        .clickable {
                            if (activeServer.protocol == SelfHostedProtocol.SUBSONIC) {
                                subsonicTab = 0
                                drillTitle = null
                            }
                            loadCurrentView(activeServer)
                        },
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            if (loadingTracks) {
                Text("正在加载曲库…", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (activeServer.protocol == SelfHostedProtocol.SUBSONIC && drillTitle == null && subsonicTab == 1) {
                if (albums.isEmpty()) {
                    Text(statusMsg ?: "暂无专辑", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    albums.forEach { album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f))
                                .clickable {
                                    loadingTracks = true
                                    drillTitle = album.name
                                    scope.launch {
                                        tracks = runCatching { repo.fetchSubsonicAlbumTracks(activeServer, album.id) }.getOrDefault(emptyList())
                                        loadingTracks = false
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Album, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(album.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${album.artist} · ${album.songCount} 首", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else if (activeServer.protocol == SelfHostedProtocol.SUBSONIC && drillTitle == null && subsonicTab == 2) {
                if (playlists.isEmpty()) {
                    Text(statusMsg ?: "暂无歌单", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    playlists.forEach { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f))
                                .clickable {
                                    loadingTracks = true
                                    drillTitle = pl.name
                                    scope.launch {
                                        tracks = runCatching { repo.fetchSubsonicPlaylistTracks(activeServer, pl.id) }.getOrDefault(emptyList())
                                        loadingTracks = false
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.QueueMusic, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(pl.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${pl.songCount} 首曲目", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                // WebDAV subfolders
                if (activeServer.protocol == SelfHostedProtocol.WEBDAV && webDavFolders.isNotEmpty()) {
                    webDavFolders.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f))
                                .clickable {
                                    webDavStack = webDavStack + (folder.name to folder.url)
                                    loadCurrentView(activeServer)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Folder, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                            Text(
                                folder.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                if (tracks.isEmpty() && webDavFolders.isEmpty()) {
                    Text(statusMsg ?: "暂无曲目", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    tracks.forEach { track ->
                        val trackDlId = NetEaseDownloadRepository.externalTrackId(track.mediaId)
                        val dlStatus = downloadStatuses[trackDlId] ?: DownloadStatus.NotDownloaded
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f))
                                .clickable { onPlayTrack(track, tracks) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.MusicNote, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(track.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    when (dlStatus) {
                                        is DownloadStatus.Downloading -> "离线缓存中 ${(dlStatus.progress * 100).toInt()}%"
                                        is DownloadStatus.Downloaded -> "${track.artist} · 已缓存本地"
                                        is DownloadStatus.Failed -> "缓存失败：${dlStatus.reason}"
                                        DownloadStatus.NotDownloaded -> track.artist
                                    },
                                    fontSize = 11.sp,
                                    color = if (dlStatus is DownloadStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (downloadRepository != null && externalRepository != null) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .clickable(enabled = dlStatus !is DownloadStatus.Downloading) {
                                            scope.launch {
                                                val res = downloadRepository.downloadExternalTrack(track, externalRepository, lyricsRepository, dlQuality)
                                                if (res.isSuccess) {
                                                    onDownloaded()
                                                    Toast.makeText(context, "已离线缓存：${track.title}", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "缓存失败，可重试", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = when (dlStatus) {
                                            is DownloadStatus.Downloaded -> Icons.Rounded.DownloadDone
                                            is DownloadStatus.Downloading -> Icons.Rounded.Downloading
                                            is DownloadStatus.Failed -> Icons.Rounded.Refresh
                                            DownloadStatus.NotDownloaded -> Icons.Rounded.Download
                                        },
                                        contentDescription = "离线缓存",
                                        modifier = Modifier.size(16.dp),
                                        tint = if (dlStatus is DownloadStatus.Downloaded) MaterialTheme.colorScheme.primary else Color.White,
                                    )
                                }
                            }
                            Icon(Icons.Rounded.PlayArrow, "播放", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelfHostedInputField(
    label: String,
    value: String,
    placeholder: String,
    onChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(32.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f))
                inner()
            },
        )
    }
}
