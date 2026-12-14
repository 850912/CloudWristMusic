package com.cloudwrist.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.data.FavoritePlatform
import com.cloudwrist.music.data.UnifiedFavoriteTrack
import com.cloudwrist.music.data.UnifiedFavoritesRepository

private fun platformBadgeColor(platform: FavoritePlatform): Color = when (platform) {
    FavoritePlatform.LOCAL -> Color(0xFF4CAF50)
    FavoritePlatform.NETEASE -> Color(0xFFE63946)
    FavoritePlatform.QQ -> Color(0xFF1DB954)
    FavoritePlatform.KUGOU -> Color(0xFF2196F3)
    FavoritePlatform.KUWO -> Color(0xFFFF9800)
    FavoritePlatform.MIGU -> Color(0xFFE91E63)
}

@Composable
internal fun UnifiedFavoritesPage(
    repository: UnifiedFavoritesRepository,
    activeFavoriteKey: String?,
    onPlayFavorite: (UnifiedFavoriteTrack, List<UnifiedFavoriteTrack>) -> Unit,
) {
    val allItems by repository.items.collectAsStateWithLifecycle()
    val isPhone = LocalIsPhone.current
    val haptics = rememberWatchHaptics()
    var selectedPlatform by remember { mutableStateOf<FavoritePlatform?>(null) }

    val availablePlatforms = remember(allItems) {
        FavoritePlatform.entries.filter { p -> allItems.any { it.platform == p } }
    }
    val effectivePlatform = if (selectedPlatform != null && selectedPlatform in availablePlatforms) {
        selectedPlatform
    } else {
        null
    }
    val filtered = remember(allItems, effectivePlatform) {
        if (effectivePlatform == null) allItems else allItems.filter { it.platform == effectivePlatform }
    }

    WatchList(compact = !isPhone) { spec ->
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                horizontalAlignment = if (isPhone) Alignment.Start else Alignment.CenterHorizontally,
            ) {
                WatchPageHeader("聚合收藏", SurfaceTransformation(spec))
                Text(
                    text = if (allItems.isEmpty()) "跨平台统一收藏 · 本地 / 网易云 / QQ / 酷狗 / 酷我 / 咪咕"
                    else "共 ${allItems.size} 首 · 覆盖 ${availablePlatforms.size} 个平台",
                    fontSize = if (isPhone) 12.sp else 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (isPhone) TextAlign.Start else TextAlign.Center,
                )
            }
        }

        if (availablePlatforms.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FavoriteFilterChip(
                        label = "全部 ${allItems.size}",
                        selected = effectivePlatform == null,
                        onClick = {
                            haptics.tap()
                            selectedPlatform = null
                        },
                    )
                    for (platform in availablePlatforms) {
                        val count = allItems.count { it.platform == platform }
                        FavoriteFilterChip(
                            label = "${platform.label} $count",
                            selected = effectivePlatform == platform,
                            accent = platformBadgeColor(platform),
                            onClick = {
                                haptics.tap()
                                selectedPlatform = if (effectivePlatform == platform) null else platform
                            },
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(if (isPhone) 40.dp else 28.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "暂无聚合收藏",
                            fontSize = if (isPhone) 16.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "在播放页「更多选项」中点击收藏，即可把本地、网易云、QQ、酷狗、酷我、咪咕的歌曲统一收进这里",
                            fontSize = if (isPhone) 12.sp else 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = if (isPhone) 18.sp else 14.sp,
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.key }) { item ->
                val isPlayingThis = item.key == activeFavoriteKey
                val badgeColor = platformBadgeColor(item.platform)
                val cover = rememberArtwork(
                    uri = item.coverUrl.ifBlank { null },
                    trackUri = item.localContentUri.ifBlank { null },
                    preferFastAlbumArt = true,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .clip(RoundedCornerShape(if (isPhone) 18.dp else 20.dp))
                        .background(
                            if (isPlayingThis) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                        )
                        .clickable {
                            haptics.tap()
                            onPlayFavorite(item, filtered)
                        }
                        .padding(horizontal = if (isPhone) 12.dp else 10.dp, vertical = if (isPhone) 10.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(
                        artwork = cover,
                        modifier = Modifier.size(if (isPhone) 44.dp else 34.dp),
                        title = item.title,
                        artist = item.artist,
                    )
                    Spacer(Modifier.width(if (isPhone) 12.dp else 8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            fontSize = if (isPhone) 14.sp else 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPlayingThis) MaterialTheme.colorScheme.primary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(badgeColor.copy(alpha = 0.22f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = item.platform.label,
                                    fontSize = if (isPhone) 10.sp else 8.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = badgeColor,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                text = item.artist.ifBlank { "未知歌手" },
                                fontSize = if (isPhone) 11.sp else 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(if (isPhone) 36.dp else 28.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                haptics.tap()
                                repository.remove(item.key)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "取消收藏",
                            tint = Color(0xFFFF4D6D),
                            modifier = Modifier.size(if (isPhone) 18.dp else 15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteFilterChip(
    label: String,
    selected: Boolean,
    accent: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) accent.copy(alpha = 0.28f)
                else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
