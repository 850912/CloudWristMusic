package com.cloudwrist.music.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.R
import com.cloudwrist.music.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

internal val LocalSongInfo = compositionLocalOf<SongInfoRepository?> { null }

internal data class InfoScanState(
    val running: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val saved: Int = 0,
    val skipped: Int = 0,
    val missing: Int = 0,
    val failed: Int = 0,
    val current: String = "",
    val cancelled: Boolean = false,
    val threads: Int = 4,
)

internal class SongInfoScanner(
    private val repository: SongInfoRepository,
    private val scope: CoroutineScope,
    private val lyricsRepository: LyricsRepository? = null,
) {
    var state by mutableStateOf(InfoScanState())
        private set
    private var job: Job? = null

    fun start(
        songs: List<Song>,
        skipExisting: Boolean,
        preferWordSynced: Boolean = true,
        concurrency: Int = 4,
    ) {
        if (job?.isActive == true || songs.isEmpty()) return
        val threadCount = concurrency.coerceIn(1, 6)
        state = InfoScanState(running = true, total = songs.size, threads = threadCount)
        job = scope.launch {
            val completed = AtomicInteger(0)
            val saved = AtomicInteger(0)
            val skipped = AtomicInteger(0)
            val missing = AtomicInteger(0)
            val failed = AtomicInteger(0)
            val sem = Semaphore(threadCount)
            try {
                coroutineScope {
                    songs.map { song ->
                        launch(Dispatchers.IO) {
                            sem.withPermit {
                                ensureActive()
                                withContext(Dispatchers.Main) {
                                    state = state.copy(current = song.title)
                                }
                                val result = repository.fetch(song, skipExisting)
                                if (lyricsRepository != null) {
                                    val updatedInfo = repository.catalog.value.entries[SongInfoMatch.key(song)]
                                    val effectiveCloudId = updatedInfo?.cloudId?.takeIf { it > 0L } ?: song.cloudId
                                    val fetchedLyric = runCatching {
                                        lyricsRepository.findLyrics(
                                            title = updatedInfo?.title?.ifBlank { song.title } ?: song.title,
                                            artist = updatedInfo?.artist?.ifBlank { song.artist } ?: song.artist,
                                            album = updatedInfo?.album?.ifBlank { song.album } ?: song.album,
                                            durationMs = song.durationMs,
                                            cloudSongId = effectiveCloudId,
                                            forceRefresh = !skipExisting,
                                            preferWordSynced = preferWordSynced,
                                            localFilePath = song.filePath,
                                            localContentUri = song.contentUri,
                                        )
                                    }.getOrNull()
                                    if (updatedInfo != null && fetchedLyric != null && repository.isEmbedToAudioEnabled()) {
                                        val lyricBody = fetchedLyric.wordSyncedText.ifBlank { fetchedLyric.text }
                                        runCatching { repository.embedSongInfo(song, updatedInfo, lyricBody) }
                                    }
                                }
                                val c = completed.incrementAndGet()
                                val s = if (result == InfoFetchResult.SAVED) saved.incrementAndGet() else saved.get()
                                val sk = if (result == InfoFetchResult.SKIPPED) skipped.incrementAndGet() else skipped.get()
                                val m = if (result == InfoFetchResult.NO_MATCH) missing.incrementAndGet() else missing.get()
                                val f = if (result == InfoFetchResult.FAILED) failed.incrementAndGet() else failed.get()
                                withContext(Dispatchers.Main) {
                                    state = state.copy(
                                        completed = c,
                                        saved = s,
                                        skipped = sk,
                                        missing = m,
                                        failed = f,
                                    )
                                }
                            }
                        }
                    }.joinAll()
                }
            } catch (cancelled: CancellationException) {
                state = state.copy(cancelled = true)
                throw cancelled
            } finally {
                state = state.copy(running = false, current = "")
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

@Composable
internal fun SongInformationPage(
    songs: List<Song>,
    repository: SongInfoRepository,
    scanner: SongInfoScanner,
    automatic: Boolean,
    setAutomatic: (Boolean) -> Unit,
    skipExisting: Boolean,
    setSkipExisting: (Boolean) -> Unit,
    permissionGranted: Boolean,
    requestPermission: () -> Unit,
    onOpenSongDetail: (String) -> Unit,
    lyricsRepository: LyricsRepository? = null,
) {
    val isPhone = LocalIsPhone.current
    val catalog by repository.catalog.collectAsStateWithLifecycle()
    val state = scanner.state
    val scope = rememberCoroutineScope()
    val savedCount = remember(songs, catalog) { songs.count { SongInfoMatch.key(it) in catalog.entries } }
    var threadCount by remember { mutableStateOf(if (isPhone) 4 else 2) }
    var embedToAudio by remember { mutableStateOf(repository.isEmbedToAudioEnabled()) }
    var embedBusy by remember { mutableStateOf(false) }
    var embedStatus by remember { mutableStateOf("") }
    var syncBusy by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf("") }

    WatchList { spec ->
        item { WatchPageHeader("歌曲信息与歌词", SurfaceTransformation(spec)) }
        item {
            Text(
                "$savedCount / ${songs.size} 首已匹配 · 多源并发刮削（网易云/QQ/酷狗/Apple）",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        item {
            ToggleRow(
                "自动补全",
                "播放本地歌曲时自动获取缺失信息与逐字歌词",
                automatic,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            ) { setAutomatic(!automatic) }
        }
        item {
            ToggleRow(
                "跳过已有信息",
                "批量扫描时保留已匹配资料，关闭则全量刷新",
                skipExisting,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            ) { setSkipExisting(!skipExisting) }
        }
        item {
            ToggleRow(
                "内嵌写入歌曲文件",
                "将标题/歌手/专辑/封面/歌词写入 MP3/FLAC 文件，清理缓存不丢失",
                embedToAudio,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            ) {
                embedToAudio = !embedToAudio
                repository.setEmbedToAudioEnabled(embedToAudio)
            }
        }
        if (isPhone) {
            item {
                MenuRow(
                    icon = Icons.Rounded.Speed,
                    title = "并发线程数：$threadCount",
                    subtitle = "点击切换 2 / 4 / 6 线程并发获取",
                    click = { threadCount = when (threadCount) { 2 -> 4; 4 -> 6; else -> 2 } },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
        if (!permissionGranted) {
            item {
                MenuRow(
                    Icons.Rounded.LibraryMusic,
                    "允许读取音乐",
                    "",
                    requestPermission,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        } else if (!state.running) {
            item {
                MenuRow(
                    Icons.Rounded.CloudDownload,
                    if (songs.isEmpty()) "暂无本地音乐" else if (isPhone) "多线程获取全部（$threadCount 线程）" else "获取全部",
                    "同步匹配信息、1024px 封面与逐字歌词",
                    { scanner.start(songs, skipExisting, preferWordSynced = true, concurrency = threadCount) },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            if (savedCount > 0) {
                item {
                    MenuRow(
                        icon = Icons.Rounded.Save,
                        title = if (embedBusy) "正在内嵌写入音频文件…" else "将已匹配信息批量内嵌到歌曲",
                        subtitle = embedStatus.ifBlank { "把已保存的封面、标签与歌词写入本地 MP3/FLAC 文件" },
                        click = {
                            if (embedBusy) return@MenuRow
                            embedBusy = true
                            embedStatus = "准备写入…"
                            scope.launch {
                                val (okCount, total) = repository.embedAllSaved(
                                    songs = songs,
                                    lyricsRepository = lyricsRepository,
                                    onProgress = { done, all -> embedStatus = "正在内嵌 $done / $all…" },
                                )
                                embedStatus = "已内嵌 $okCount / $total 首（仅支持本地可写 MP3/FLAC）"
                                embedBusy = false
                            }
                        },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            if (isPhone && songs.isNotEmpty()) {
                item {
                    MenuRow(
                        icon = Icons.Rounded.Watch,
                        title = if (syncBusy) "正在局域网同步到手表…" else "局域网同步到手表",
                        subtitle = syncStatus.ifBlank { "将手机已获取的信息、封面与歌词极速推送至手表" },
                        click = {
                            if (syncBusy) return@MenuRow
                            syncBusy = true
                            syncStatus = "正在发现手表…"
                            scope.launch {
                                val (_, msg) = DeviceSyncScheduler.syncMetadataToWatch(
                                    songs = songs,
                                    songInfoRepository = repository,
                                    lyricsRepository = lyricsRepository,
                                    onProgress = { sent, total -> syncStatus = "正在同步 $sent / $total…" },
                                )
                                syncStatus = msg
                                syncBusy = false
                            }
                        },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
        }
        if (state.running || state.total > 0) {
            item {
                Text(
                    when {
                        state.running -> "${state.completed} / ${state.total}（${state.threads} 线程）"
                        state.cancelled -> "扫描已取消"
                        else -> "扫描完成"
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
            if (state.current.isNotEmpty()) {
                item {
                    Text(
                        state.current,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            item {
                Text(
                    "保存 ${state.saved} · 跳过 ${state.skipped} · 未匹配 ${state.missing} · 失败 ${state.failed}",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
            }
            if (state.running) {
                item {
                    MenuRow(
                        Icons.Rounded.Stop,
                        "取消扫描",
                        "已完成的资料会保留",
                        scanner::cancel,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
        }
        if (songs.isNotEmpty()) {
            item {
                Text(
                    "点击任意歌曲手动搜索并自由选择",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
        items(songs, key = { it.id }) { song ->
            val info = catalog.entries[SongInfoMatch.key(song)]
            val sub = if (info != null) {
                "${info.artist} · ${info.source}"
            } else {
                "${song.artist.ifBlank { "未知歌手" }} · 未刮削"
            }
            MenuRow(
                if (info != null) Icons.Rounded.CheckCircle else Icons.Rounded.AudioFile,
                info?.title ?: song.title,
                sub,
                { onOpenSongDetail(SongInfoMatch.key(song)) },
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
            )
        }
    }
}

@Composable
internal fun SingleSongInfoPage(
    songs: List<Song>,
    selectedKey: String,
    repository: SongInfoRepository,
    scanner: SongInfoScanner,
    lyricsRepository: LyricsRepository? = null,
) {
    val isPhone = LocalIsPhone.current
    val catalog by repository.catalog.collectAsStateWithLifecycle()
    val state = scanner.state
    val selected = remember(songs, selectedKey) { songs.firstOrNull { SongInfoMatch.key(it) == selectedKey } }
    val defaultQuery = remember(selected) {
        if (selected == null) "" else {
            val (pt, pa) = TitleArtistParser.split(selected.sourceTitle, selected.sourceArtist)
            listOf(pt, pa).filter { it.isNotBlank() }.joinToString(" ")
        }
    }
    var queryText by remember(selectedKey) { mutableStateOf(defaultQuery) }
    var candidates by remember(selectedKey) { mutableStateOf<List<SongCandidate>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<SongCandidate?>(null) }
    var applyTitle by remember { mutableStateOf(true) }
    var applyArtist by remember { mutableStateOf(true) }
    var applyAlbum by remember { mutableStateOf(true) }
    var applyCover by remember { mutableStateOf(true) }
    var applyLyric by remember { mutableStateOf(true) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun runSearch(custom: String? = null) {
        val song = selected ?: return
        searching = true
        picked = null
        message = ""
        scope.launch {
            try {
                val res = repository.searchCandidates(song, customQuery = custom?.ifBlank { null })
                candidates = res
                if (res.isEmpty()) message = "未找到匹配候选，可尝试调整关键词"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "搜索失败，请检查网络"
            } finally {
                searching = false
            }
        }
    }

    WatchList { spec ->
        item { WatchPageHeader("单曲信息匹配", SurfaceTransformation(spec)) }
        if (selected == null) {
            item { Text("未找到该歌曲资料", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        } else {
            val entry = catalog.entries[SongInfoMatch.key(selected)]
            item { Text(entry?.title ?: selected.title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
            item { Text(entry?.artist ?: selected.artist.ifBlank { "未知歌手" }, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
            if (entry != null) {
                val metaText = listOfNotNull(
                    entry.album.takeIf { it.isNotBlank() },
                    if (entry.coverFile.isNotEmpty()) "已存封面" else "无封面",
                    "来源：${entry.source}",
                ).joinToString(" · ")
                item { Text(metaText, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
            }
            if (message.isNotBlank()) {
                item { Text(message, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center) }
            }

            // MusicTag-style selective field application panel when user taps a candidate
            val chosen = picked
            if (chosen != null) {
                item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "已选：${chosen.title}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${chosen.artists.joinToString("/")} · ${chosen.source}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item {
                    ToggleRow("应用标题", chosen.title, applyTitle, modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        applyTitle = !applyTitle
                    }
                }
                item {
                    ToggleRow("应用歌手", chosen.artists.joinToString(" / "), applyArtist, modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        applyArtist = !applyArtist
                    }
                }
                item {
                    ToggleRow("应用专辑", chosen.album.ifBlank { "无" }, applyAlbum, modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        applyAlbum = !applyAlbum
                    }
                }
                item {
                    ToggleRow("应用封面", if (chosen.coverUrl.isNotBlank()) "高清封面可用" else "该候选暂无封面", applyCover, modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        applyCover = !applyCover
                    }
                }
                if (lyricsRepository != null) {
                    item {
                        ToggleRow("同时刷新逐字歌词", "使用所选信息重新匹配歌词", applyLyric, modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                            applyLyric = !applyLyric
                        }
                    }
                }
                item {
                    MenuRow(
                        Icons.Rounded.Check,
                        if (busy) "正在应用…" else "确认应用所选字段",
                        "未勾选的字段保持原样",
                        {
                            if (busy) return@MenuRow
                            busy = true
                            scope.launch {
                                try {
                                    val saved = repository.applyCandidate(
                                        song = selected,
                                        candidate = chosen,
                                        applyTitle = applyTitle,
                                        applyArtist = applyArtist,
                                        applyAlbum = applyAlbum,
                                        applyCover = applyCover,
                                    )
                                    var embeddedResult: EmbedResult? = null
                                    if (saved != null) {
                                        var lyricBody: String? = null
                                        if (applyLyric && lyricsRepository != null) {
                                            val lyr = lyricsRepository.findLyrics(
                                                title = saved.title,
                                                artist = saved.artist,
                                                album = saved.album,
                                                durationMs = selected.durationMs,
                                                cloudSongId = saved.cloudId.takeIf { it > 0L },
                                                forceRefresh = true,
                                                preferWordSynced = true,
                                                localFilePath = selected.filePath,
                                                localContentUri = selected.contentUri,
                                            )
                                            lyricBody = lyr?.let { it.wordSyncedText.ifBlank { it.text } }
                                        }
                                        if (repository.isEmbedToAudioEnabled()) {
                                            embeddedResult = repository.embedSongInfo(selected, saved, lyricBody)
                                        }
                                    }
                                    message = when {
                                        saved == null -> "应用失败"
                                        embeddedResult == EmbedResult.EMBEDDED -> "已应用并内嵌到音频文件（${chosen.source}）"
                                        else -> "已应用所选字段（${chosen.source}）"
                                    }
                                    picked = null
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    message = "应用失败，请重试"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                item {
                    MenuRow(
                        Icons.Rounded.Close,
                        "返回候选列表",
                        "",
                        { picked = null },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            } else {
                // Search bar (editable on Phone, quick preset buttons on Watch)
                if (isPhone) {
                    item {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text("自定义搜索关键词", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            BasicTextField(
                                value = queryText,
                                onValueChange = { queryText = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                if (!busy && !state.running) {
                    item {
                        MenuRow(
                            Icons.Rounded.Search,
                            if (searching) "正在多源搜索…" else "搜索候选并自由选择",
                            "并发检索网易云 / QQ / 酷狗 / Apple Music",
                            { if (!searching) runSearch(if (isPhone) queryText else null) },
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                    if (!isPhone) {
                        val (pt, _) = TitleArtistParser.split(selected.sourceTitle, selected.sourceArtist)
                        if (pt.isNotBlank()) {
                            item {
                                MenuRow(
                                    Icons.Rounded.ShortText,
                                    "仅用歌名搜「$pt」",
                                    "适合文件名带歌手或杂项时",
                                    { if (!searching) runSearch(pt) },
                                    modifier = Modifier.transformedHeight(this, spec),
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                        }
                    }
                    item {
                        MenuRow(
                            Icons.Rounded.Refresh,
                            "自动重新匹配",
                            "按最佳相似度自动覆盖",
                            {
                                busy = true; confirmDelete = false
                                scope.launch {
                                    try {
                                        message = when (repository.fetch(selected, false)) {
                                            InfoFetchResult.SAVED -> "已自动匹配并保存"
                                            InfoFetchResult.NO_MATCH -> "没有可靠匹配，建议上方手动搜索"
                                            InfoFetchResult.FAILED -> "获取失败，请检查网络"
                                            InfoFetchResult.SKIPPED -> "已有资料"
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        message = "获取失败，请重试"
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                }

                if (candidates.isNotEmpty()) {
                    item {
                        Text(
                            "找到 ${candidates.size} 个候选（点击挑选字段）",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(candidates, key = { "${it.source}:${if (it.externalId.isNotBlank()) it.externalId else it.id}" }) { cand ->
                        val durStr = if (cand.durationMs > 0L) {
                            val sec = cand.durationMs / 1000L
                            " · %d:%02d".format(sec / 60, sec % 60)
                        } else ""
                        val subtitle = listOf(
                            cand.artists.joinToString("/").ifBlank { "未知歌手" },
                            cand.album.takeIf { it.isNotBlank() }.orEmpty(),
                        ).filter { it.isNotBlank() }.joinToString(" · ") + " [${cand.source}]$durStr"
                        MenuRow(
                            Icons.Rounded.MusicNote,
                            cand.title,
                            subtitle,
                            {
                                picked = cand
                                applyTitle = true
                                applyArtist = true
                                applyAlbum = cand.album.isNotBlank()
                                applyCover = cand.coverUrl.isNotBlank()
                            },
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                }

                if (entry != null && !confirmDelete && !busy && !state.running) {
                    item {
                        MenuRow(
                            Icons.Rounded.DeleteOutline,
                            "删除获取的资料",
                            "保留音频文件",
                            { confirmDelete = true },
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                }
                if (confirmDelete) {
                    item { Text("移除这首歌的联网信息与封面？", fontSize = 12.sp, textAlign = TextAlign.Center) }
                    item {
                        MenuRow(
                            Icons.Rounded.Delete,
                            "确认删除",
                            "",
                            {
                                busy = true
                                scope.launch {
                                    try {
                                        repository.delete(selected)
                                        message = "已删除，自动补全将跳过此曲"
                                        confirmDelete = false
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        message = "删除失败，请重试"
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                    item {
                        MenuRow(
                            Icons.Rounded.Close,
                            "取消",
                            "",
                            { confirmDelete = false },
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AboutPage(openDeveloperCode: () -> Unit, openLicenses: () -> Unit = {}, onPreviewFestivalGreeting: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    WatchList { spec ->
        item { WatchPageHeader("关于", SurfaceTransformation(spec)) }
        item {
            Image(
                ImageBitmap.imageResource(R.drawable.ic_about_app_icon),
                "云腕音乐图标",
                Modifier
                    .size(64.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
            )
        }
        item { Text("云腕音乐", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
        item {
            var devEnabled by remember { mutableStateOf(com.cloudwrist.music.data.DeveloperModePrefs.isDeveloperMode(context)) }
            var tapCount by remember { mutableIntStateOf(0) }
            var lastTapMs by remember { mutableLongStateOf(0L) }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .clickable {
                        val now = System.currentTimeMillis()
                        if (now - lastTapMs > 2_000L) tapCount = 0
                        lastTapMs = now
                        tapCount++
                        when {
                            tapCount >= 7 -> {
                                tapCount = 0
                                val next = !devEnabled
                                devEnabled = next
                                com.cloudwrist.music.data.DeveloperModePrefs.setDeveloperMode(context, next)
                                android.widget.Toast.makeText(
                                    context,
                                    if (next) "已进入开发者模式（歌词海报可随时预览全部节日限定）" else "已退出开发者模式",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                            tapCount >= 3 -> {
                                val remain = 7 - tapCount
                                android.widget.Toast.makeText(
                                    context,
                                    "再点击 $remain 次${if (devEnabled) "退出" else "进入"}开发者模式",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(version, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (devEnabled) {
                    Text(
                        "开发者模式已开启",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f))
                            .clickable { onPreviewFestivalGreeting() }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "预览节日启动祝福卡",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
        }
        item {
            Text(
                "手机与 Wear OS 手表通用的 Material 3 Expressive 音乐播放器。支持本地曲库、网易云直连与多平台完整版无损检索，带来逐字扫光歌词与莫奈动态色体验。",
                fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            )
        }
        item {
            Text(
                "开发人员", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        item {
            SurfaceButton(
                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                click = openDeveloperCode,
                transformation = SurfaceTransformation(spec),
            ) {
                Image(
                    ImageBitmap.imageResource(R.drawable.developer_avatar), "黑白君头像",
                    Modifier.size(42.dp).clip(CircleShape), contentScale = ContentScale.Crop,
                )
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text("黑白君", fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "抖音号\nheibaijunbenjun", fontSize = 10.sp, lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Rounded.QrCode, "查看抖音码", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        item {
            SurfaceButton(
                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                click = openLicenses,
                transformation = SurfaceTransformation(spec),
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("开源声明与致谢", fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "查看所有使用的开源库、参考协议与字体声明", fontSize = 10.sp, lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Rounded.Info, "查看开源声明", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun DeveloperCodePage() {
    val code = ImageBitmap.imageResource(R.drawable.developer_douyin)
    val isPhone = LocalIsPhone.current
    val phoneBack = LocalPhoneBack.current
    BoxWithConstraints(
        Modifier.fillMaxSize().then(if (isPhone) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (isPhone && phoneBack != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 10.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                    .clickable(onClick = phoneBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(20.dp), tint = Color.White)
            }
        }
        val imageSize = minOf(maxWidth, maxHeight) * if (isPhone) 0.72f else 0.76f
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(
                code,
                "黑白君抖音码",
                Modifier.size(imageSize).clip(RoundedCornerShape(18.dp)),
                contentScale = ContentScale.Fit,
            )
            Text("抖音号：heibaijunbenjun", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal const val FEEDBACK_WEB_URL = "https://850912.github.io/CloudWristMusic/"

@Composable
internal fun FeedbackQrPage() {
    val code = ImageBitmap.imageResource(R.drawable.feedback_qr_code)
    val isPhone = LocalIsPhone.current
    val phoneBack = LocalPhoneBack.current
    BoxWithConstraints(
        Modifier.fillMaxSize().then(if (isPhone) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (isPhone && phoneBack != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 10.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                    .clickable(onClick = phoneBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", Modifier.size(20.dp), tint = Color.White)
            }
        }
        Text(
            "问题反馈",
            fontSize = if (isPhone) 18.sp else 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (isPhone) 18.dp else 14.dp),
        )
        Image(
            code,
            "云腕音乐反馈二维码",
            Modifier
                .size(minOf(minOf(maxWidth, maxHeight) * 0.56f, 240.dp))
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .background(Color.White)
                .padding(6.dp),
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.None,
        )
        Text(
            "手机扫码进入反馈页",
            fontSize = if (isPhone) 13.sp else 11.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (isPhone) 24.dp else 16.dp),
        )
    }
}
