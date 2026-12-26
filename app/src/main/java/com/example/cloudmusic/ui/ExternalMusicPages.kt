package com.cloudwrist.music.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.data.ExternalMusicRepository
import com.cloudwrist.music.data.ExternalMusicSource
import com.cloudwrist.music.data.DownloadStatus
import com.cloudwrist.music.data.ExternalTrack
import com.cloudwrist.music.data.LyricsRepository
import com.cloudwrist.music.data.NetEaseDownloadRepository
import com.cloudwrist.music.data.NetEaseQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ExternalMusicSearchPage(
    repository: ExternalMusicRepository,
    downloadRepository: NetEaseDownloadRepository,
    lyricsRepository: LyricsRepository,
    activeMediaId: String?,
    onPlayTrack: (ExternalTrack, List<ExternalTrack>) -> Unit,
    onPlayNextTrack: ((ExternalTrack) -> Unit)? = null,
    onDownloaded: () -> Unit = {},
) {
    val isPhone = LocalIsPhone.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    var selectedSource by rememberSaveable { mutableStateOf(ExternalMusicSource.AUTO) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ExternalTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val downloadStatuses by downloadRepository.statuses.collectAsStateWithLifecycle()
    val downloadQuality = LocalUiCustomization.current.downloadQuality

    fun runSearch(targetQuery: String = query, targetSource: ExternalMusicSource = selectedSource) {
        val clean = targetQuery.trim()
        if (clean.isBlank()) return
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        scope.launch {
            loading = true
            errorMsg = null
            try {
                val list = repository.search(clean, targetSource)
                results = list
                if (list.isEmpty()) errorMsg = "在${targetSource.label}未搜到结果，可切换上方其他音源"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                errorMsg = "搜索失败，请检查网络或切换音源"
            } finally {
                loading = false
            }
        }
    }

    var selfHostedMode by rememberSaveable { mutableStateOf(false) }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader(if (selfHostedMode) "自建曲库" else "全网聚合搜歌", SurfaceTransformation(spec)) }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(false to "全网聚合搜歌", true to "自建 NAS / WebDAV").forEach { (isSelf, label) ->
                    val active = selfHostedMode == isSelf
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(if (isPhone) 38.dp else 32.dp)
                            .clip(CircleShape)
                            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.08f))
                            .clickable { selfHostedMode = isSelf },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            fontSize = if (isPhone) 12.sp else 10.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        if (selfHostedMode) {
            item {
                SelfHostedLibraryPanel(
                    onPlayTrack = onPlayTrack,
                    externalRepository = repository,
                    downloadRepository = downloadRepository,
                    lyricsRepository = lyricsRepository,
                    onDownloaded = onDownloaded,
                )
            }
            return@WatchList
        }
        item {
            Text(
                "聚合酷我 / 咪咕 / Apple 官方曲库，多词强相关性过滤翻唱与试听片段（不计入网易云时长）",
                fontSize = if (isPhone) 12.sp else 10.sp,
                lineHeight = if (isPhone) 17.sp else 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        // Source selector chips
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (src in ExternalMusicSource.entries) {
                    val active = selectedSource == src
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(if (isPhone) 38.dp else 32.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
                            )
                            .clickable(role = Role.Tab) {
                                selectedSource = src
                                if (query.isNotBlank()) runSearch(query, src)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            src.label,
                            fontSize = if (isPhone) 12.sp else 10.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        // Search input row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 12.dp, vertical = if (isPhone) 10.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            "搜索歌曲、歌手或专辑",
                            fontSize = if (isPhone) 14.sp else 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it.take(64) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Color.White,
                            fontSize = if (isPhone) 14.sp else 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        "清空",
                        Modifier.size(18.dp).clickable { query = "" },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(role = Role.Button) { runSearch() }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("搜索", fontSize = if (isPhone) 12.sp else 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }



        if (loading) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("正在搜索${selectedSource.label}曲库…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else if (!errorMsg.isNullOrBlank()) {
            item {
                Text(
                    errorMsg.orEmpty(),
                    fontSize = if (isPhone) 13.sp else 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 10.dp),
                )
            }
        } else {
            items(results, key = { "${it.source.id}:${it.id}" }) { track ->
                val isPlayingThis = activeMediaId == track.mediaId
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    selected = isPlayingThis,
                    click = { onPlayTrack(track, results) },
                    songRow = true,
                    transformation = SurfaceTransformation(spec),
                ) {
                    val resolvedCoverUrl by produceState(
                        initialValue = track.coverUrl,
                        key1 = track.mediaId,
                        key2 = track.coverUrl,
                    ) {
                        if (track.coverUrl.startsWith("http")) {
                            value = track.coverUrl
                        } else {
                            val fetched = runCatching { repository.resolveCoverUrl(track) }.getOrDefault("")
                            if (fetched.startsWith("http")) value = fetched
                        }
                    }
                    val trackCoverBmp = rememberArtwork(
                        uri = resolvedCoverUrl.ifBlank { null },
                        highResCover = false,
                    )
                    Cover(
                        artwork = trackCoverBmp,
                        modifier = Modifier.size(if (isPhone) 44.dp else 34.dp),
                        title = track.title,
                        artist = track.artist,
                        cornerRadius = if (isPhone) 12.dp else 10.dp,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = if (isPhone) 12.dp else 8.dp)) {
                        Text(
                            track.title,
                            fontSize = if (isPhone) 15.sp else 13.sp,
                            lineHeight = if (isPhone) 20.sp else 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPlayingThis) MaterialTheme.colorScheme.primary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            buildString {
                                append(track.artist)
                                if (track.album.isNotBlank()) append(" · ${track.album}")
                            },
                            fontSize = if (isPhone) 12.sp else 10.sp,
                            lineHeight = if (isPhone) 16.sp else 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (onPlayNextTrack != null) {
                        Box(
                            modifier = Modifier
                                .size(if (isPhone) 34.dp else 28.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable(role = Role.Button) {
                                    onPlayNextTrack(track)
                                    Toast.makeText(context, "已添加到下一首播放：${track.title}", Toast.LENGTH_SHORT).show()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.QueuePlayNext,
                                "下一首播放",
                                Modifier.size(if (isPhone) 18.dp else 14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(5.dp))
                    }
                    val dlStatus = downloadStatuses[NetEaseDownloadRepository.externalTrackId(track.mediaId)]
                    Box(
                        modifier = Modifier
                            .size(if (isPhone) 34.dp else 28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable(role = Role.Button) {
                                scope.launch {
                                    val res = downloadRepository.downloadExternalTrack(track, repository, lyricsRepository, downloadQuality)
                                    if (res.isSuccess) onDownloaded()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (dlStatus) {
                            is DownloadStatus.Downloading -> CircularProgressIndicator(
                                progress = { dlStatus.progress.coerceIn(0.05f, 1f) },
                                modifier = Modifier.size(if (isPhone) 18.dp else 14.dp),
                                strokeWidth = 2.dp,
                            )
                            is DownloadStatus.Downloaded -> Icon(
                                Icons.Rounded.DownloadDone,
                                "已下载",
                                Modifier.size(if (isPhone) 18.dp else 14.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            else -> Icon(
                                Icons.Rounded.Download,
                                "下载到本地",
                                Modifier.size(if (isPhone) 18.dp else 14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            track.source.label,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
