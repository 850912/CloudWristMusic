package com.cloudwrist.music.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.R
import com.cloudwrist.music.data.*
import kotlinx.coroutines.*

internal val LocalSongInfo = compositionLocalOf<SongInfoRepository?> { null }

internal data class InfoScanState(
    val running: Boolean = false, val completed: Int = 0, val total: Int = 0,
    val saved: Int = 0, val skipped: Int = 0, val missing: Int = 0, val failed: Int = 0,
    val current: String = "", val cancelled: Boolean = false,
)

internal class SongInfoScanner(
    private val repository: SongInfoRepository,
    private val scope: CoroutineScope,
    private val lyricsRepository: LyricsRepository? = null,
) {
    var state by mutableStateOf(InfoScanState())
        private set
    private var job: Job? = null

    fun start(songs: List<Song>, skipExisting: Boolean, preferWordSynced: Boolean = true) {
        if (job?.isActive == true || songs.isEmpty()) return
        state = InfoScanState(running = true, total = songs.size)
        job = scope.launch {
            try {
                for (song in songs) {
                    ensureActive()
                    state = state.copy(current = song.title)
                    val result = repository.fetch(song, skipExisting)
                    // Also pre-cache lyrics permanently to local disk so playback loads instantly
                    if (lyricsRepository != null) {
                        val updatedInfo = repository.catalog.value.entries[SongInfoMatch.key(song)]
                        val effectiveCloudId = updatedInfo?.cloudId?.takeIf { it > 0L } ?: song.cloudId
                        runCatching {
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
                        }
                    }
                    state = state.copy(completed = state.completed + 1,
                        saved = state.saved + if (result == InfoFetchResult.SAVED) 1 else 0,
                        skipped = state.skipped + if (result == InfoFetchResult.SKIPPED) 1 else 0,
                        missing = state.missing + if (result == InfoFetchResult.NO_MATCH) 1 else 0,
                        failed = state.failed + if (result == InfoFetchResult.FAILED) 1 else 0)
                    if (result != InfoFetchResult.SKIPPED) delay(280)
                }
            } catch (cancelled: CancellationException) {
                state = state.copy(cancelled = true)
                throw cancelled
            } finally { state = state.copy(running = false, current = "") }
        }
    }

    fun cancel() { job?.cancel() }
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
) {
    val catalog by repository.catalog.collectAsStateWithLifecycle()
    val state = scanner.state
    val savedSongs = remember(songs, catalog) { songs.filter { SongInfoMatch.key(it) in catalog.entries } }

    WatchList { spec ->
        item { WatchPageHeader("歌曲资料", SurfaceTransformation(spec)) }
        item {
            ToggleRow("自动补全", "播放本地歌曲时获取缺失资料", automatic,
                modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { setAutomatic(!automatic) }
        }
        item {
            ToggleRow("跳过已有信息", "扫描时保留已保存的匹配", skipExisting,
                modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { setSkipExisting(!skipExisting) }
        }
        item { Text("${savedSongs.size} / ${songs.size} 首已保存", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (!permissionGranted) item {
            MenuRow(Icons.Rounded.LibraryMusic, "允许读取音乐", "", requestPermission,
                modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
        }
        else if (!state.running) item {
            MenuRow(Icons.Rounded.CloudDownload,
                if (songs.isEmpty()) "暂无本地音乐" else "扫描全部音乐", "", { scanner.start(songs, skipExisting) },
                modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
        }
        if (state.running || state.total > 0) {
            item { Text(when { state.running -> "${state.completed} / ${state.total}"
                state.cancelled -> "扫描已取消"; else -> "扫描完成" }, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            if (state.current.isNotEmpty()) item { Text(state.current, fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center) }
            item { Text("保存 ${state.saved} · 跳过 ${state.skipped}\n未匹配 ${state.missing} · 失败 ${state.failed}",
                fontSize = 11.sp, lineHeight = 16.sp, textAlign = TextAlign.Center) }
            if (state.running) item {
                MenuRow(Icons.Rounded.Stop, "取消扫描", "已完成的资料会保留", scanner::cancel,
                    modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
            }
        }
        items(savedSongs, key = { it.id }) { song ->
            MenuRow(Icons.Rounded.AudioFile, song.title, song.artist, { onOpenSongDetail(SongInfoMatch.key(song)) },
                modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
        }
    }
}

@Composable
internal fun SingleSongInfoPage(
    songs: List<Song>,
    selectedKey: String,
    repository: SongInfoRepository,
    scanner: SongInfoScanner,
) {
    val catalog by repository.catalog.collectAsStateWithLifecycle()
    val state = scanner.state
    val selected = remember(songs, selectedKey) { songs.firstOrNull { SongInfoMatch.key(it) == selectedKey } }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    WatchList { spec ->
        item { WatchPageHeader("单曲资料", SurfaceTransformation(spec)) }
        if (selected == null) {
            item { Text("未找到该歌曲资料", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        } else {
            val entry = catalog.entries[SongInfoMatch.key(selected)]
            item { Text(selected.title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
            item { Text(selected.artist, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (entry != null) {
                item { Text(entry.album, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center) }
                item { Text(if (entry.coverFile.isNotEmpty()) "信息与封面已保存" else "信息已保存，未获取封面",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
                item { Text("来源：${entry.source}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (message.isNotBlank()) item { Text(message, fontSize = 12.sp, textAlign = TextAlign.Center) }
            if (!busy && !state.running) {
                item {
                    MenuRow(Icons.Rounded.Refresh, "重新获取", "", {
                        busy = true; confirmDelete = false
                        scope.launch {
                            try { message = when (repository.fetch(selected, false)) {
                                InfoFetchResult.SAVED -> "已保存"
                                InfoFetchResult.NO_MATCH -> "没有可靠匹配"
                                InfoFetchResult.FAILED -> "获取失败，请检查网络"
                                InfoFetchResult.SKIPPED -> "已有资料"
                            } }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { message = "获取失败，请重试" }
                            finally { busy = false }
                        }
                    }, modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                }
                if (entry != null && !confirmDelete) item {
                    MenuRow(Icons.Rounded.DeleteOutline, "删除获取的资料", "保留音频文件", { confirmDelete = true },
                        modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                }
                if (confirmDelete) {
                    item { Text("移除这首歌的联网信息与封面？", fontSize = 12.sp, textAlign = TextAlign.Center) }
                    item {
                        MenuRow(Icons.Rounded.Delete, "确认删除", "", {
                            busy = true
                            scope.launch {
                                try { repository.delete(selected); message = "已删除，自动补全将跳过此曲"; confirmDelete = false }
                                catch (cancelled: CancellationException) { throw cancelled }
                                catch (_: Exception) { message = "删除失败，请重试" }
                                finally { busy = false }
                            }
                        }, modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                    }
                    item {
                        MenuRow(Icons.Rounded.Close, "取消", "", { confirmDelete = false },
                            modifier = Modifier.transformedHeight(this, spec), transformation = SurfaceTransformation(spec))
                    }
                }
            } else item { Text(if (busy) "正在处理" else "扫描进行中", fontSize = 12.sp) }
        }
    }
}

@Composable
internal fun AboutPage(openDeveloperCode: () -> Unit, openLicenses: () -> Unit = {}) {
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
        item { Text(version, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { Text("手机与 Wear OS 手表通用的 Material 3 Expressive 音乐播放器。支持本地曲库、网易云直连与多平台完整版无损检索，带来逐字扫光歌词与莫奈动态色体验。",
            fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)) }
        item { Text("开发人员", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)) }
        item {
            SurfaceButton(
                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                click = openDeveloperCode,
                transformation = SurfaceTransformation(spec),
            ) {
                Image(ImageBitmap.imageResource(R.drawable.developer_avatar), "黑白君头像",
                    Modifier.size(42.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text("黑白君", fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("抖音号\nheibaijunbenjun", fontSize = 10.sp, lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Text("查看所有使用的开源库、参考协议与字体声明", fontSize = 10.sp, lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Text("抖音 · 黑白君", fontSize = if (isPhone) 18.sp else 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (isPhone) 18.dp else 14.dp))
        Image(
            code,
            "黑白君抖音码",
            Modifier
                .size(minOf(minOf(maxWidth, maxHeight) * 0.54f, 240.dp))
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .background(Color.White)
                .padding(5.dp),
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
        )
        Text("heibaijunbenjun", fontSize = if (isPhone) 13.sp else 11.sp, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (isPhone) 24.dp else 16.dp))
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
