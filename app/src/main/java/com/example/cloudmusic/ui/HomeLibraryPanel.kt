package com.cloudwrist.music.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.data.LocalCustomPlaylist
import com.cloudwrist.music.data.LocalMusicRepository
import com.cloudwrist.music.data.LocalPlaylistRepository
import com.cloudwrist.music.data.PlaylistAndLyricExporter
import com.cloudwrist.music.data.Song
import com.cloudwrist.music.data.SongInfoMatch
import com.cloudwrist.music.playback.LastPlaybackResume
import com.cloudwrist.music.playback.PlaybackResumeStore
import com.cloudwrist.music.remote.CloudSessionBridge
import com.cloudwrist.music.remote.RemotePlayerState
import com.cloudwrist.music.remote.RemoteSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun LibraryActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val haptics = rememberWatchHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val activePress = pressed && !reduced && LocalUiCustomization.current.animationsEnabled
    val scale by animateFloatAsState(
        if (activePress) 0.92f else 1f,
        if (reduced) snap() else spring(dampingRatio = 0.54f, stiffness = 560f),
        label = "lib-action-scale",
    )
    val corner by animateDpAsState(
        if (activePress) 13.dp else 22.dp,
        if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "lib-action-corner",
    )
    val bg by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primaryContainer else optionFill(false),
        if (reduced) snap() else tween(180, easing = FastOutSlowInEasing),
        label = "lib-action-bg",
    )
    val fg by animateColorAsState(
        if (active) MaterialTheme.colorScheme.onPrimaryContainer else Foreground,
        if (reduced) snap() else tween(180, easing = FastOutSlowInEasing),
        label = "lib-action-fg",
    )
    val isPhone = LocalIsPhone.current
    if (isPhone) {
        Row(
            modifier = modifier
                .height(46.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                ) {
                    haptics.tap()
                    onClick()
                }
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (active) fg else Accent)
            Spacer(Modifier.width(7.dp))
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
        }
        return
    }
    FilledTonalButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier.height(42.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(corner),
        interactionSource = interaction,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = bg, contentColor = fg),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (active) fg else Accent)
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
internal fun HomeLibraryPanel(
    songs: List<Song>,
    loading: Boolean,
    error: String?,
    active: String?,
    isPlaying: Boolean,
    granted: Boolean,
    openCloud: () -> Unit,
    openSettings: () -> Unit,
    reload: () -> Unit,
    permission: () -> Unit,
    play: (Song) -> Unit,
    remotePlayback: Boolean,
    remote: RemotePlayerState,
    onToggleSource: () -> Unit,
    netEaseLoggedIn: Boolean,
    pageVisible: Boolean = true,
    openExternalSearch: () -> Unit = {},
    openStats: () -> Unit = {},
    openFavorites: () -> Unit = {},
    onDeleteSongs: (List<Song>) -> Unit = {},
    onResumeLastPlayback: ((LastPlaybackResume) -> Unit)? = null,
) {
    val cloud = remotePlayback
    val queue = remote.queue
    val androidContext = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchFocusRequestNonce by remember { mutableIntStateOf(0) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedSongIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    // Local custom playlists state
    val localPlaylistRepo = remember(androidContext) { LocalPlaylistRepository.getInstance(androidContext) }
    val customPlaylists by localPlaylistRepo.playlists.collectAsStateWithLifecycle()
    var showPlaylistsPanel by rememberSaveable { mutableStateOf(false) }
    var activePlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var newPlaylistName by rememberSaveable { mutableStateOf("") }
    var showAddToPlaylistPicker by remember { mutableStateOf(false) }

    val activeCustomPlaylist: LocalCustomPlaylist? = remember(customPlaylists, activePlaylistId) {
        customPlaylists.firstOrNull { it.id == activePlaylistId }
    }

    val duplicateSongs = remember(songs) { LocalMusicRepository.findDuplicateSongs(songs) }
    LaunchedEffect(songs) {
        if (selectionMode) {
            val validIds = songs.mapTo(HashSet()) { it.id }
            selectedSongIds = selectedSongIds.intersect(validIds)
            if (selectedSongIds.isEmpty()) selectionMode = false
        }
    }
    LaunchedEffect(pageVisible) {
        if (!pageVisible) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            if (query.isBlank()) searching = false
        }
    }
    LaunchedEffect(cloud, remote.source) { if (cloud) CloudSessionBridge.refresh(androidContext) }
    val libPrefs = remember(androidContext) { androidContext.getSharedPreferences("local_library_prefs", Context.MODE_PRIVATE) }
    var hideShortAudio by remember { mutableStateOf(libPrefs.getBoolean("hide_short_audio", false)) }
    val visibleLocalSongs = remember(songs, hideShortAudio) { filterShortLocalSongs(songs, hideShortAudio) }
    val filtered = remember(visibleLocalSongs, query) {
        visibleLocalSongs.filter { query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) }
    }
    var groupTab by rememberSaveable { mutableStateOf(LocalLibraryGroupTab.ALL) }
    var selectedGroupName by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = !cloud && (activePlaylistId != null || showAddToPlaylistPicker || selectedGroupName != null)) {
        when {
            showAddToPlaylistPicker -> showAddToPlaylistPicker = false
            activePlaylistId != null -> activePlaylistId = null
            selectedGroupName != null -> selectedGroupName = null
        }
    }
    var selectedInitial by rememberSaveable { mutableStateOf<String?>(null) }
    val localGroups = remember(visibleLocalSongs, groupTab) { buildLocalSongGroups(visibleLocalSongs, groupTab) }
    val availableInitials = remember(filtered) {
        filtered.map { songInitialLetter(it.title) }.distinct().sortedWith(
            compareBy<String> { if (it == "#") 1 else 0 }.thenBy { it },
        )
    }
    LaunchedEffect(availableInitials) {
        if (selectedInitial != null && selectedInitial !in availableInitials) {
            selectedInitial = null
        }
    }
    val groupedFiltered = remember(filtered, groupTab, selectedGroupName, localGroups, selectedInitial) {
        val base = if (groupTab == LocalLibraryGroupTab.ALL || selectedGroupName == null) filtered
        else localGroups.firstOrNull { it.title == selectedGroupName }?.songs ?: filtered
        val init = selectedInitial
        if (groupTab == LocalLibraryGroupTab.ALL && init != null) {
            base.filter { songInitialLetter(it.title) == init }
        } else {
            base
        }
    }
    val headerTitle = if (cloud) remote.source.displayName else "资料库"
    val countText = if (cloud) "${remote.queue.size} 首队列" else "${songs.size} 首曲目"

    val emptyEdgeButton: (@Composable BoxScope.() -> Unit)? = when {
        !cloud && !granted && songs.isEmpty() -> {
            {
                EdgeButton(onClick = permission) {
                    Text("授权读取", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        !cloud && granted && !loading && songs.isEmpty() -> {
            {
                EdgeButton(onClick = onToggleSource) {
                    Text("去网易云", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        else -> null
    }
    val isPhone = LocalIsPhone.current
    val savedResume = remember(active, cloud) {
        if (!cloud && active == null) PlaybackResumeStore.load(androidContext) else null
    }
    BackHandler(enabled = !cloud && selectionMode) {
        selectionMode = false
        selectedSongIds = emptySet()
        showAddToPlaylistPicker = false
    }

    Box(Modifier.fillMaxSize()) {
        WatchList(
            compact = !isPhone,
            edgeButton = emptyEdgeButton,
            scrollToTopKey = searchFocusRequestNonce,
            scrollToItemIndex = if (isPhone) 0 else 4,
            rotaryActive = pageVisible && !searching,
        ) { spec ->
            if (isPhone) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Text(
                                headerTitle,
                                fontSize = 26.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                            )
                            Text(
                                countText,
                                fontSize = 12.sp,
                                color = Secondary,
                                maxLines = 1,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (searching) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                                    )
                                    .clickable(role = Role.Button) {
                                        val next = !searching
                                        searching = next
                                        if (next) {
                                            searchFocusRequestNonce++
                                        } else {
                                            query = ""
                                            focusManager.clearFocus(force = true)
                                            keyboardController?.hide()
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                                    if (searching) "关闭搜索" else "搜索",
                                    Modifier.size(20.dp),
                                    tint = if (searching) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .onboardingTarget("library_settings")
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                                    .clickable(role = Role.Button, onClick = openSettings),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Settings, "设置", Modifier.size(20.dp), tint = Color.White)
                            }
                        }
                    }
                }
                item {
                    PhoneSourceSegmentedBar(
                        isNetEase = cloud,
                        onSelectLocal = { if (cloud) onToggleSource() },
                        onSelectNetEase = { if (!cloud) onToggleSource() },
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 2.dp).onboardingTarget("library_quick_actions"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LibraryActionPill(
                            icon = Icons.Rounded.Bookmarks,
                            label = "聚合收藏",
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = openFavorites,
                        )
                        LibraryActionPill(
                            icon = Icons.Rounded.TravelExplore,
                            label = "全网搜歌",
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = openExternalSearch,
                        )
                        LibraryActionPill(
                            icon = Icons.Rounded.BarChart,
                            label = "听歌统计",
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = openStats,
                        )
                    }
                }
            } else {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        WatchPageHeader(headerTitle, SurfaceTransformation(spec))
                        Text(
                            countText,
                            fontSize = 10.sp,
                            color = Secondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
                item {
                    val activePlatform = LocalActiveStreamingPlatform.current
                    SourceModeTogglePill(
                        isNetEase = cloud,
                        label = if (cloud) "${activePlatform.shortLabel} · 联动" else "本地音乐",
                        subtitle = if (cloud) "点击切到本地音乐" else "点击切到${activePlatform.libraryTabLabel()}",
                        liveDot = netEaseLoggedIn || RemoteSource.NETEASE in remote.availableSources,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        onClick = onToggleSource,
                    )
                }
                // Clean Watch action bar: strictly max 2 buttons per row so text is never clipped
                item {
                    var showMoreLibTools by remember { mutableStateOf(false) }
                    val reducedLib = LocalReducedMotion.current
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LibraryActionPill(
                                icon = if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                                label = if (searching) "关闭" else "搜索",
                                active = searching,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val next = !searching
                                    searching = next
                                    if (next) {
                                        searchFocusRequestNonce++
                                    } else {
                                        query = ""
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                    }
                                },
                            )
                            LibraryActionPill(
                                icon = Icons.Rounded.Settings,
                                label = "设置",
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = openSettings,
                            )
                        }
                        LibraryActionPill(
                            icon = if (showMoreLibTools) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            label = if (showMoreLibTools) "收起工具" else "更多工具",
                            active = showMoreLibTools,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showMoreLibTools = !showMoreLibTools },
                        )
                        AnimatedVisibility(
                            visible = showMoreLibTools,
                            enter = fadeIn(tween(if (reducedLib) 0 else 200)) +
                                expandVertically(if (reducedLib) snap() else spring(dampingRatio = 0.86f, stiffness = 360f)),
                            exit = fadeOut(tween(if (reducedLib) 0 else 160)) +
                                shrinkVertically(if (reducedLib) snap() else spring(dampingRatio = 0.90f, stiffness = 400f)),
                        ) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LibraryActionPill(
                                        icon = Icons.Rounded.Bookmarks,
                                        label = "聚合收藏",
                                        active = false,
                                        modifier = Modifier.weight(1f),
                                        onClick = openFavorites,
                                    )
                                    LibraryActionPill(
                                        icon = Icons.Rounded.TravelExplore,
                                        label = "全网搜歌",
                                        active = false,
                                        modifier = Modifier.weight(1f),
                                        onClick = openExternalSearch,
                                    )
                                }
                                LibraryActionPill(
                                    icon = Icons.Rounded.BarChart,
                                    label = "听歌统计",
                                    active = false,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = openStats,
                                )
                            }
                        }
                    }
                }
            }

            // Cross-restart breakpoint resume pill when nothing is actively playing
            if (savedResume != null && onResumeLastPlayback != null) {
                item(key = "resume-last-playback") {
                    val mins = (savedResume.positionMs / 60_000L).toInt()
                    val secs = ((savedResume.positionMs / 1_000L) % 60L).toInt()
                    val timeTag = if (savedResume.positionMs >= 1_000L) " (%02d:%02d)".format(mins, secs) else ""
                    LibraryActionPill(
                        icon = Icons.Rounded.PlayArrow,
                        label = "继续：${savedResume.title}$timeTag",
                        active = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onResumeLastPlayback(savedResume) },
                    )
                }
            }

            // Local custom playlists pill & collapsible manager (local library mode)
            if (!cloud && !selectionMode) {
                item(key = "local-custom-playlists") {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LibraryActionPill(
                            icon = Icons.Rounded.QueueMusic,
                            label = if (showPlaylistsPanel) "收起本地自建歌单 (${customPlaylists.size})" else "本地自建歌单 (${customPlaylists.size})",
                            active = showPlaylistsPanel || activeCustomPlaylist != null,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showPlaylistsPanel = !showPlaylistsPanel
                                if (!showPlaylistsPanel) activePlaylistId = null
                            },
                        )
                        if (showPlaylistsPanel) {
                            LocalCustomPlaylistsPanel(
                                playlists = customPlaylists,
                                activePlaylist = activeCustomPlaylist,
                                allSongs = songs,
                                newName = newPlaylistName,
                                onNewNameChange = { newPlaylistName = it },
                                onCreate = {
                                    val pl = localPlaylistRepo.createPlaylist(newPlaylistName)
                                    newPlaylistName = ""
                                    Toast.makeText(androidContext, "已新建歌单「${pl.name}」", Toast.LENGTH_SHORT).show()
                                },
                                onSelectPlaylist = { activePlaylistId = it?.id },
                                onPlaySong = { song -> play(song) },
                                onRemoveSongFromPlaylist = { plId, uri ->
                                    localPlaylistRepo.removeSong(plId, uri)
                                },
                                onDeletePlaylist = { pl ->
                                    if (activePlaylistId == pl.id) activePlaylistId = null
                                    localPlaylistRepo.deletePlaylist(pl.id)
                                    Toast.makeText(androidContext, "已删除歌单「${pl.name}」", Toast.LENGTH_SHORT).show()
                                },
                                onExportM3u8 = { pl, resolved ->
                                    scope.launch {
                                        val exportedPath = PlaylistAndLyricExporter.exportSongsToM3u8(androidContext, pl.name, resolved)
                                        val msg = if (!exportedPath.isNullOrBlank()) "已导出：$exportedPath" else "导出失败"
                                        Toast.makeText(androidContext, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                repo = localPlaylistRepo,
                            )
                        }
                    }
                }
            }

            // Full-width expandable search bar right below when searching is active
            item {
                val reduced = LocalReducedMotion.current
                val searchFocus = remember { FocusRequester() }
                LaunchedEffect(searchFocusRequestNonce) {
                    if (searchFocusRequestNonce > 0 && searching && pageVisible) {
                        delay(220)
                        if (searching && pageVisible) {
                            runCatching {
                                searchFocus.requestFocus()
                                keyboardController?.show()
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = searching,
                    enter = fadeIn(tween(if (reduced) 0 else 200, easing = FastOutSlowInEasing)) +
                        expandVertically(if (reduced) snap() else spring(dampingRatio = 0.86f, stiffness = 340f)),
                    exit = fadeOut(tween(if (reduced) 0 else 160, easing = FastOutSlowInEasing)) +
                        shrinkVertically(if (reduced) snap() else spring(dampingRatio = 0.90f, stiffness = 380f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f))
                            .border(1.2.dp, Accent.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(16.dp), tint = Accent)
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.weight(1f)) {
                            if (pageVisible) {
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                                    textStyle = TextStyle(color = Foreground, fontSize = 13.sp),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                    }),
                                    cursorBrush = SolidColor(Accent),
                                    decorationBox = { field ->
                                        if (query.isBlank()) Text("输入歌名或歌手", fontSize = 11.sp, color = Secondary)
                                        field()
                                    },
                                )
                            } else {
                                Text(
                                    query.ifBlank { "输入歌名或歌手" },
                                    fontSize = if (query.isBlank()) 11.sp else 13.sp,
                                    color = if (query.isBlank()) Secondary else Foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (query.isNotEmpty()) {
                            Box(
                                Modifier.size(24.dp).clip(CircleShape).clickable { query = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Clear, "清空", Modifier.size(14.dp), tint = Secondary)
                            }
                        }
                    }
                }
            }
            if (!cloud && !selectionMode && duplicateSongs.isNotEmpty()) {
                item(key = "dedup-banner") {
                    LibraryActionPill(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = "一键去重（清理 ${duplicateSongs.size} 首重复）",
                        active = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onDeleteSongs(duplicateSongs) },
                    )
                }
            }
            when {
                cloud -> {
                    item {
                        MenuRow(
                            Icons.Rounded.Refresh,
                            "刷新播放列表",
                            "",
                            { CloudSessionBridge.refresh(androidContext) },
                            modifier = Modifier.transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                    if (queue.isEmpty()) item {
                        Status(
                            Icons.AutoMirrored.Rounded.QueueMusic,
                            "暂无播放列表",
                            if (remote.connected) "${remote.source.displayName}未公开当前播放队列" else "请先在${remote.source.displayName}开始播放",
                            "打开${remote.source.shortName}",
                            { openRemoteApp(androidContext, remote.source) },
                        )
                    } else {
                        if (!remote.canPlayQueue) item { Text("${remote.source.displayName}未提供队列切歌控制", fontSize = 11.sp, color = Secondary) }
                        val filteredQueue = queue.filter { query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) }
                        if (filteredQueue.isEmpty()) item { Status(Icons.Rounded.SearchOff, "没有匹配歌曲", "") }
                        itemsIndexed(filteredQueue, key = { index, song -> "$index:${song.queueId}:${song.mediaId}" }) { _, song ->
                            val currentSong = remote.activeQueueId != -1L && song.queueId == remote.activeQueueId
                            SurfaceButton(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).transformedHeight(this, spec),
                                selected = currentSong,
                                click = { if (CloudSessionBridge.playQueue(song)) openCloud() },
                                enabled = remote.canPlayQueue,
                                songRow = true,
                                transformation = SurfaceTransformation(spec),
                            ) {
                                val cover = song.artwork ?: rememberArtwork(song.artworkUri, preferFastAlbumArt = true)
                                Cover(cover, Modifier.size(38.dp), song.title, song.artist)
                                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                    Text(song.title, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (song.artist.isNotBlank()) Text(song.artist, fontSize = 10.sp, color = Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (currentSong) NowPlayingEqualizer(playing = remote.playing, color = Accent)
                            }
                        }
                    }
                }
                !granted && songs.isEmpty() -> item { Status(Icons.Rounded.LibraryMusic, "允许读取音乐", "读取手表本地与手表网易云下载曲目", "授权", permission) }
                error != null -> item { Status(Icons.Rounded.ErrorOutline, "读取失败", error, "重试", reload) }
                loading && songs.isEmpty() -> item { Status(Icons.Rounded.Refresh, "正在整理音乐", "") }
                filtered.isEmpty() -> item { Status(Icons.Rounded.MusicNote, "没有匹配歌曲", "可点击上方切换网易云下载") }
                else -> {
                    if (!searching && !selectionMode && songs.isNotEmpty()) {
                        item(key = "local-group-tabs") {
                            LocalLibraryGroupTabRow(
                                selectedTab = groupTab,
                                selectedGroupName = selectedGroupName,
                                onSelectTab = { next ->
                                    groupTab = next
                                    selectedGroupName = null
                                },
                                onClearGroup = { selectedGroupName = null },
                                hideShortAudio = hideShortAudio,
                                onToggleHideShortAudio = {
                                    val nextVal = !hideShortAudio
                                    hideShortAudio = nextVal
                                    libPrefs.edit().putBoolean("hide_short_audio", nextVal).apply()
                                },
                            )
                        }
                        if (groupTab == LocalLibraryGroupTab.ALL && availableInitials.size >= 3) {
                            item(key = "local-pinyin-index") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val allSel = selectedInitial == null
                                    Box(
                                        modifier = Modifier
                                            .height(26.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(
                                                if (allSel) MaterialTheme.colorScheme.primaryContainer
                                                else Color.White.copy(alpha = 0.08f),
                                            )
                                            .clickable { selectedInitial = null }
                                            .padding(horizontal = 9.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "全",
                                            fontSize = 11.sp,
                                            fontWeight = if (allSel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (allSel) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.85f),
                                        )
                                    }
                                    availableInitials.forEach { letter ->
                                        val isSel = selectedInitial == letter
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isSel) MaterialTheme.colorScheme.primaryContainer
                                                    else Color.White.copy(alpha = 0.08f),
                                                )
                                                .clickable { selectedInitial = if (isSel) null else letter },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                letter,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.85f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (groupTab != LocalLibraryGroupTab.ALL && selectedGroupName == null && !searching && !selectionMode) {
                        items(localGroups, key = { it.key }) { grp ->
                            SurfaceButton(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).transformedHeight(this, spec),
                                selected = false,
                                click = { selectedGroupName = grp.title },
                                transformation = SurfaceTransformation(spec),
                            ) {
                                Icon(
                                    imageVector = when (groupTab) {
                                        LocalLibraryGroupTab.ARTIST -> Icons.Rounded.Person
                                        LocalLibraryGroupTab.ALBUM -> Icons.Rounded.Album
                                        else -> Icons.Rounded.Folder
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = Accent,
                                )
                                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                    Text(grp.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${grp.songs.size} 首歌曲", fontSize = 10.sp, color = Secondary, maxLines = 1)
                                }
                            }
                        }
                    } else {
                        items(groupedFiltered, key = { it.id }) { song ->
                            val isChecked = song.id in selectedSongIds
                            SongRow(
                                song = song,
                                selected = if (selectionMode) isChecked else song.id.toString() == active,
                                isPlaying = !selectionMode && isPlaying,
                                selectionMode = selectionMode,
                                checked = isChecked,
                                modifier = Modifier.transformedHeight(this, spec),
                                transformation = SurfaceTransformation(spec),
                                onLongPress = {
                                    selectionMode = true
                                    selectedSongIds = selectedSongIds + song.id
                                },
                            ) {
                                if (selectionMode) {
                                    selectedSongIds = if (isChecked) selectedSongIds - song.id else selectedSongIds + song.id
                                    if (selectedSongIds.isEmpty()) {
                                        selectionMode = false
                                        showAddToPlaylistPicker = false
                                    }
                                } else {
                                    play(song)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating bottom multi-select bar (Select All / Add to Playlist / Delete / Cancel)
        if (!cloud && selectionMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = if (isPhone) 16.dp else 20.dp,
                        end = if (isPhone) 16.dp else 20.dp,
                        bottom = if (isPhone) 96.dp else 18.dp,
                    )
                    .widthIn(max = 440.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (showAddToPlaylistPicker) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.98f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "加入本地自建歌单（已选 ${selectedSongIds.size} 首）",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Accent,
                        )
                        customPlaylists.forEach { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable {
                                        val targets = songs.filter { it.id in selectedSongIds }
                                        targets.forEach { localPlaylistRepo.addSong(pl.id, it.contentUri) }
                                        Toast.makeText(androidContext, "已加入「${pl.name}」(${targets.size} 首)", Toast.LENGTH_SHORT).show()
                                        showAddToPlaylistPicker = false
                                        selectionMode = false
                                        selectedSongIds = emptySet()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(pl.name, fontSize = 12.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${pl.songUris.size} 首", fontSize = 10.sp, color = Secondary)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                                .clickable {
                                    val targets = songs.filter { it.id in selectedSongIds }
                                    val pl = localPlaylistRepo.createPlaylist(
                                        "精选歌单 ${customPlaylists.size + 1}",
                                        targets.map { it.contentUri },
                                    )
                                    Toast.makeText(androidContext, "已新建「${pl.name}」并加入 ${targets.size} 首", Toast.LENGTH_SHORT).show()
                                    showAddToPlaylistPicker = false
                                    selectionMode = false
                                    selectedSongIds = emptySet()
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+ 新建歌单并加入", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
                if (isPhone) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(0.95f)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable {
                                    selectedSongIds = if (selectedSongIds.size == filtered.size) emptySet()
                                    else filtered.mapTo(HashSet()) { it.id }
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (selectedSongIds.size == filtered.size) "全不选" else "全选",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1.1f)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f))
                                .clickable(enabled = selectedSongIds.isNotEmpty()) {
                                    showAddToPlaylistPicker = !showAddToPlaylistPicker
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "入歌单",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1.25f)
                                .clip(CircleShape)
                                .background(if (selectedSongIds.isNotEmpty()) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.08f))
                                .clickable(enabled = selectedSongIds.isNotEmpty()) {
                                    val targets = songs.filter { it.id in selectedSongIds }
                                    selectionMode = false
                                    showAddToPlaylistPicker = false
                                    selectedSongIds = emptySet()
                                    onDeleteSongs(targets)
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "删除(${selectedSongIds.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(0.85f)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable {
                                    selectionMode = false
                                    showAddToPlaylistPicker = false
                                    selectedSongIds = emptySet()
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("取消", fontSize = 12.sp, color = Color.White)
                        }
                    }
                } else {
                    // Watch circular screen: spacious 2x2 grid so buttons never cramp on a single line
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable {
                                        selectedSongIds = if (selectedSongIds.size == filtered.size) emptySet()
                                        else filtered.mapTo(HashSet()) { it.id }
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (selectedSongIds.size == filtered.size) "全不选" else "全选",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f))
                                    .clickable(enabled = selectedSongIds.isNotEmpty()) {
                                        showAddToPlaylistPicker = !showAddToPlaylistPicker
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "加入歌单",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selectedSongIds.isNotEmpty()) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.08f))
                                    .clickable(enabled = selectedSongIds.isNotEmpty()) {
                                        val targets = songs.filter { it.id in selectedSongIds }
                                        selectionMode = false
                                        showAddToPlaylistPicker = false
                                        selectedSongIds = emptySet()
                                        onDeleteSongs(targets)
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "删除 (${selectedSongIds.size})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable {
                                        selectionMode = false
                                        showAddToPlaylistPicker = false
                                        selectedSongIds = emptySet()
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "取消",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalCustomPlaylistsPanel(
    playlists: List<LocalCustomPlaylist>,
    activePlaylist: LocalCustomPlaylist?,
    allSongs: List<Song>,
    newName: String,
    onNewNameChange: (String) -> Unit,
    onCreate: () -> Unit,
    onSelectPlaylist: (LocalCustomPlaylist?) -> Unit,
    onPlaySong: (Song) -> Unit,
    onRemoveSongFromPlaylist: (String, String) -> Unit,
    onDeletePlaylist: (LocalCustomPlaylist) -> Unit,
    onExportM3u8: (LocalCustomPlaylist, List<Song>) -> Unit,
    repo: LocalPlaylistRepository,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (activePlaylist != null) {
            val resolved = remember(activePlaylist, allSongs) { repo.resolveSongs(activePlaylist, allSongs) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回歌单列表",
                    modifier = Modifier.size(18.dp).clickable { onSelectPlaylist(null) },
                    tint = Accent,
                )
                Text(
                    "${activePlaylist.name} (${resolved.size}首)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (resolved.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.FileDownload,
                        contentDescription = "导出 .m3u8",
                        modifier = Modifier.size(18.dp).clickable { onExportM3u8(activePlaylist, resolved) },
                        tint = Accent,
                    )
                }
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "删除歌单",
                    modifier = Modifier.size(18.dp).clickable { onDeletePlaylist(activePlaylist) },
                    tint = MaterialTheme.colorScheme.error,
                )
            }
            if (resolved.isEmpty()) {
                Text(
                    "歌单为空，长按任意本地歌曲即可批量加入此歌单",
                    fontSize = 11.sp,
                    color = Secondary,
                )
            } else {
                resolved.forEach { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable { onPlaySong(s) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(16.dp), tint = Accent)
                        Column(Modifier.weight(1f)) {
                            Text(s.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, fontSize = 10.sp, color = Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "移出歌单",
                            modifier = Modifier.size(15.dp).clickable { onRemoveSongFromPlaylist(activePlaylist.id, s.contentUri) },
                            tint = Secondary,
                        )
                    }
                }
            }
        } else {
            val ctx = LocalContext.current
            val isPhonePanel = LocalIsPhone.current
            val importRawM3u: (String, String) -> Unit = { rawText, fallbackTitle ->
                val (parsedTitle, entries) = PlaylistAndLyricExporter.parseM3u8(rawText)
                val matched = PlaylistAndLyricExporter.matchM3uEntriesToSongs(entries, allSongs)
                if (matched.isEmpty()) {
                    Toast.makeText(ctx, "未在本地曲库匹配到歌单中的曲目（共解析 ${entries.size} 首）", Toast.LENGTH_SHORT).show()
                } else {
                    val plName = (parsedTitle ?: fallbackTitle).ifBlank { "导入歌单 ${playlists.size + 1}" }
                    repo.createPlaylist(plName, matched.map { it.contentUri })
                    Toast.makeText(ctx, "已导入「$plName」（匹配 ${matched.size}/${entries.size} 首）", Toast.LENGTH_SHORT).show()
                }
            }
            val m3uPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    runCatching {
                        val raw = ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        val fallback = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty()
                        importRawM3u(raw, fallback)
                    }.onFailure {
                        Toast.makeText(ctx, "读取 M3U 文件失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicTextField(
                    value = newName,
                    onValueChange = onNewNameChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (newName.isBlank()) Text("新建歌单名称…", fontSize = 11.sp, color = Secondary)
                        inner()
                    },
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable(onClick = onCreate)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("+ 新建", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .clickable {
                        if (isPhonePanel) {
                            runCatching { m3uPicker.launch(arrayOf("audio/x-mpegurl", "application/vnd.apple.mpegurl", "text/*", "*/*")) }
                                .onFailure { Toast.makeText(ctx, "当前设备不支持文件选择器", Toast.LENGTH_SHORT).show() }
                        } else {
                            val files = PlaylistAndLyricExporter.scanSavedM3u8Files(ctx)
                            if (files.isEmpty()) {
                                Toast.makeText(ctx, "未在 Music/CloudWristMusic/Playlists 发现 .m3u8 文件", Toast.LENGTH_SHORT).show()
                            } else {
                                val latest = files.first()
                                runCatching {
                                    importRawM3u(latest.readText(Charsets.UTF_8), latest.nameWithoutExtension)
                                }.onFailure {
                                    Toast.makeText(ctx, "导入 ${latest.name} 失败", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.FileDownload, null, Modifier.size(15.dp), tint = Accent)
                Text(
                    if (isPhonePanel) "导入 .m3u / .m3u8 本地歌单" else "导入已保存的 .m3u8 歌单",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                )
            }
            if (playlists.isEmpty()) {
                Text(
                    "暂无本地歌单。新建后长按歌曲选择「入歌单」，支持一键导出标准 .m3u8。",
                    fontSize = 11.sp,
                    color = Secondary,
                )
            } else {
                playlists.forEach { pl ->
                    val count = repo.resolveSongs(pl, allSongs).size
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable { onSelectPlaylist(pl) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(17.dp), tint = Accent)
                        Text(pl.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$count 首", fontSize = 10.sp, color = Secondary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SongRow(
    song: Song,
    selected: Boolean,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
    selectionMode: Boolean = false,
    checked: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    play: () -> Unit,
) {
    val haptics = rememberWatchHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val activePress = pressed && !reduced && LocalUiCustomization.current.animationsEnabled
    val pressSpring = if (reduced) snap<Float>() else spring(dampingRatio = 0.56f, stiffness = 560f)
    val scale = animateFloatAsState(if (activePress) 0.945f else 1f, pressSpring, label = "song-press")
    val baseFill = optionFill(selected)
    val targetFill = if (activePress) lerp(baseFill, MaterialTheme.colorScheme.primary, 0.16f) else baseFill
    val fillState = animateColorAsState(targetFill, if (reduced) snap() else tween(120), label = "song-selection")
    val infoKey = remember(song) { SongInfoMatch.key(song) }
    val cover = rememberArtwork(song.artworkUri, song.contentUri, informationKey = infoKey, preferFastAlbumArt = true)
    val isPhone = LocalIsPhone.current
    if (isPhone) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .clip(RoundedCornerShape(20.dp))
                .drawBehind { drawRect(fillState.value) }
                .combinedClickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = {
                        haptics.tap()
                        play()
                    },
                    onLongClick = onLongPress?.let { lp ->
                        {
                            haptics.step()
                            lp()
                        }
                    },
                )
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .semantics { this.selected = selected },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Icon(
                    if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    null,
                    Modifier.size(22.dp),
                    tint = if (checked) Accent else Secondary,
                )
                Spacer(Modifier.width(10.dp))
            }
            Cover(cover, Modifier.size(46.dp), song.title, song.artist)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    song.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) Accent else Foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    val badge = song.origin.badge
                    if (badge != null) {
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text(
                                badge,
                                fontSize = 9.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        song.artist,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(Modifier.width(38.dp), contentAlignment = Alignment.CenterEnd) {
                if (selected) NowPlayingEqualizer(playing = isPlaying, color = Accent)
                else Text(clock(song.durationMs), fontSize = 11.sp, color = Secondary, maxLines = 1)
            }
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(SongCorner))
            .drawBehind { drawRect(fillState.value) }
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = {
                    haptics.tap()
                    play()
                },
                onLongClick = onLongPress?.let { lp ->
                    {
                        haptics.step()
                        lp()
                    }
                },
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Icon(
                if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                null,
                Modifier.size(18.dp),
                tint = if (checked) Accent else Secondary,
            )
            Spacer(Modifier.width(8.dp))
        } else {
            Cover(cover, Modifier.size(36.dp), song.title, song.artist)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) Accent else Foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artist,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                color = Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected && !selectionMode) {
            Spacer(Modifier.width(4.dp))
            NowPlayingEqualizer(playing = isPlaying, color = Accent)
        }
    }
}


private val GB2312_PINYIN_BOUNDS = intArrayOf(
    1601, 1637, 1833, 2078, 2274, 2302, 2433, 2594, 2787,
    3106, 3212, 3472, 3635, 3722, 3730, 3858, 4027, 4086,
    4390, 4558, 4684, 4925, 5249, 5590,
)
private val GB2312_PINYIN_LETTERS = charArrayOf(
    'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'J',
    'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R', 'S',
    'T', 'W', 'X', 'Y', 'Z',
)

internal fun songInitialLetter(title: String): String {
    val trimmed = title.trim()
    if (trimmed.isEmpty()) return "#"
    val ch = trimmed[0]
    if (ch in 'a'..'z') return ch.uppercaseChar().toString()
    if (ch in 'A'..'Z') return ch.toString()
    return runCatching {
        val bytes = ch.toString().toByteArray(java.nio.charset.Charset.forName("GB2312"))
        if (bytes.size >= 2) {
            val b0 = (bytes[0].toInt() and 0xFF) - 160
            val b1 = (bytes[1].toInt() and 0xFF) - 160
            val code = b0 * 100 + b1
            if (code in 1601..5589) {
                for (i in GB2312_PINYIN_LETTERS.indices) {
                    if (code >= GB2312_PINYIN_BOUNDS[i] && code < GB2312_PINYIN_BOUNDS[i + 1]) {
                        return@runCatching GB2312_PINYIN_LETTERS[i].toString()
                    }
                }
            }
        }
        "#"
    }.getOrDefault("#")
}
