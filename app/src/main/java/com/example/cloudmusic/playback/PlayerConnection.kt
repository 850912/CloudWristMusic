package com.cloudwrist.music.playback

import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.cloudwrist.music.data.ExternalTrack
import com.cloudwrist.music.data.NetEaseTrack
import com.cloudwrist.music.data.Song
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

@androidx.compose.runtime.Immutable
data class PlayerUiState(
    val connected: Boolean = false,
    val playing: Boolean = false,
    val title: String = "选择一首歌",
    val artist: String = "本地音乐",
    val album: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val mediaId: String? = null,
    val artworkUri: String? = null,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
) {
    val isNetEaseDirect: Boolean get() = mediaId?.startsWith(NETEASE_MEDIA_PREFIX) == true
    val isExternalDirect: Boolean get() = mediaId?.startsWith(ExternalTrack.EXTERNAL_MEDIA_PREFIX) == true
    val netEaseSongId: Long? get() = mediaId?.takeIf { it.startsWith(NETEASE_MEDIA_PREFIX) }
        ?.removePrefix(NETEASE_MEDIA_PREFIX)?.toLongOrNull()

    companion object {
        const val NETEASE_MEDIA_PREFIX = "netease:"
    }
}

class PlayerConnection(context: Context) : Player.Listener {
    private val appContext = context.applicationContext
    private val directExecutor = Executor { it.run() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controllerFuture: ListenableFuture<MediaController> = MediaController.Builder(
        appContext,
        SessionToken(appContext, ComponentName(appContext, MusicService::class.java)),
    ).buildAsync()

    private var controller: MediaController? = null
    private var queueBuildJob: Job? = null
    private var pendingPlayMediaId: String? = null
    private var pendingPlayDeadlineMs: Long = 0L
    @Volatile private var released = false
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    val currentNetEaseTrack: StateFlow<NetEaseTrack?> = NetEasePlaybackHost.currentTrack
    val currentExternalTrack: StateFlow<ExternalTrack?> = ExternalPlaybackHost.currentTrack

    init {
        controllerFuture.addListener({
            if (released) return@addListener
            runCatching { controllerFuture.get() }.onSuccess {
                if (released) {
                    it.release()
                    return@onSuccess
                }
                controller = it
                it.addListener(this)
                publishState()
            }
        }, directExecutor)

        scope.launch {
            combine(NetEasePlaybackHost.loadingTrack, NetEasePlaybackHost.error) { loading, err ->
                loading to err
            }.collect { (loading, err) ->
                if (loading != null) {
                    pendingPlayMediaId = "${PlayerUiState.NETEASE_MEDIA_PREFIX}${loading.id}"
                    pendingPlayDeadlineMs = SystemClock.elapsedRealtime() + 3_000L
                    _state.value = _state.value.copy(
                        connected = true,
                        title = loading.title,
                        artist = loading.artist,
                        album = loading.album,
                        durationMs = loading.durationMs,
                        positionMs = 0L,
                        mediaId = "${PlayerUiState.NETEASE_MEDIA_PREFIX}${loading.id}",
                        artworkUri = loading.coverUrl.ifBlank { null },
                        error = null,
                    )
                } else if (err != null) {
                    _state.value = _state.value.copy(error = err)
                }
            }
        }

        scope.launch {
            combine(ExternalPlaybackHost.loadingTrack, ExternalPlaybackHost.error) { loading, err ->
                loading to err
            }.collect { (loading, err) ->
                if (loading != null) {
                    pendingPlayMediaId = loading.mediaId
                    pendingPlayDeadlineMs = SystemClock.elapsedRealtime() + 3_000L
                    _state.value = _state.value.copy(
                        connected = true,
                        title = loading.title,
                        artist = loading.artist,
                        album = loading.album,
                        durationMs = loading.durationMs,
                        positionMs = 0L,
                        mediaId = loading.mediaId,
                        artworkUri = loading.coverUrl.ifBlank { null },
                        error = null,
                    )
                } else if (err != null) {
                    _state.value = _state.value.copy(error = err)
                }
            }
        }
    }

    private fun buildMediaItem(item: Song): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artist)
            .setAlbumTitle(item.album)
            .apply {
                if (!item.artworkUri.isNullOrBlank()) setArtworkUri(Uri.parse(item.artworkUri))
                if (item.cloudId != null && item.cloudId > 0L) {
                    setExtras(android.os.Bundle().apply { putLong("cloud_id", item.cloudId) })
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(item.id.toString())
            .setUri(Uri.parse(item.contentUri))
            .setMediaMetadata(meta)
            .build()
    }

    fun play(song: Song, queue: List<Song>) {
        if (released) return
        queueBuildJob?.cancel()
        NetEasePlaybackHost.clear()
        ExternalPlaybackHost.clear()
        val player = controller ?: return

        // Start playback of the tapped song immediately (<2ms) instead of blocking the main thread
        // serializing hundreds of MediaItems over Binder IPC.
        pendingPlayMediaId = song.id.toString()
        pendingPlayDeadlineMs = SystemClock.elapsedRealtime() + 1_200L
        val firstItem = buildMediaItem(song)
        localPlaybackError = null
        _state.value = _state.value.copy(
            connected = true,
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs,
            positionMs = 0L,
            mediaId = song.id.toString(),
            artworkUri = song.artworkUri,
            error = null,
        )
        player.setMediaItem(firstItem, 0L)
        player.prepare()
        player.play()

        if (queue.size <= 1) return
        val tappedId = song.id
        val snapshot = queue.toList()
        queueBuildJob = scope.launch {
            val (beforeItems, afterItems) = withContext(Dispatchers.Default) {
                val idx = snapshot.indexOfFirst { it.id == tappedId }.coerceAtLeast(0)
                // Keep a responsive 80-track window around the tapped track so Binder IPC stays light
                val start = (idx - 30).coerceAtLeast(0)
                val end = (idx + 50).coerceAtMost(snapshot.size)
                val before = (start until idx).map { buildMediaItem(snapshot[it]) }
                val after = ((idx + 1) until end).map { buildMediaItem(snapshot[it]) }
                before to after
            }
            if (released) return@launch
            val currentCtrl = controller ?: return@launch
            if (currentCtrl.currentMediaItem?.mediaId != tappedId.toString()) return@launch
            if (beforeItems.isNotEmpty()) currentCtrl.addMediaItems(0, beforeItems)
            if (afterItems.isNotEmpty()) currentCtrl.addMediaItems(afterItems)
        }
    }

    val isHeartbeatActive: StateFlow<Boolean> = NetEasePlaybackHost.heartbeatActive
    val sleepTimerState: StateFlow<SleepTimerState> = PlaybackExtrasHost.sleepTimer
    val eqPreset: StateFlow<EqPreset> = PlaybackExtrasHost.eqPreset
    val customEqBands: StateFlow<List<Float>> = PlaybackExtrasHost.customEqBands
    val playbackSpeed: StateFlow<Float> = PlaybackExtrasHost.playbackSpeed

    fun playNetEase(track: NetEaseTrack, queue: List<NetEaseTrack>, heartbeatMode: Boolean = false) {
        if (released) return
        localPlaybackError = null
        pendingPlayMediaId = null
        ExternalPlaybackHost.clear()
        NetEasePlaybackHost.play(track, queue, heartbeatMode)
    }

    fun playNextNetEase(track: NetEaseTrack): Boolean {
        if (released) return false
        return NetEasePlaybackHost.playNext(track)
    }

    fun playNextExternal(track: ExternalTrack): Boolean {
        if (released) return false
        return ExternalPlaybackHost.playNext(track)
    }

    fun playExternalUri(uri: android.net.Uri, title: String) {
        if (released) return
        val uriStr = uri.toString()
        if (uriStr.isBlank()) return
        localPlaybackError = null
        NetEasePlaybackHost.clear()
        ExternalPlaybackHost.clear()
        val metadata = MediaMetadata.Builder()
            .setTitle(title.ifBlank { "外部音频" })
            .setDisplayTitle(title.ifBlank { "外部音频" })
            .setArtist("外部文件")
            .build()
        val item = MediaItem.Builder()
            .setMediaId(uriStr)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
        val player = controller
        if (player != null) {
            player.setMediaItem(item)
            player.prepare()
            player.play()
        } else {
            scope.launch {
                val deadline = SystemClock.elapsedRealtime() + 4_000L
                while (controller == null && !released && SystemClock.elapsedRealtime() < deadline) {
                    kotlinx.coroutines.delay(80L)
                }
                val ready = controller ?: return@launch
                ready.setMediaItem(item)
                ready.prepare()
                ready.play()
            }
        }
    }

    fun playNextLocal(song: Song): Boolean {
        if (released) return false
        val player = controller ?: return false
        if (NetEasePlaybackHost.hasQueue() || ExternalPlaybackHost.hasQueue() || player.mediaItemCount == 0) {
            play(song, listOf(song))
            return true
        }
        val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
        player.addMediaItem(insertAt, buildMediaItem(song))
        return true
    }

    fun getQueueSnapshot(): List<QueueEntry> {
        if (NetEasePlaybackHost.hasQueue()) {
            val (list, idx) = NetEasePlaybackHost.queueSnapshot.value
            return list.mapIndexed { i, t ->
                QueueEntry(
                    id = "ne_${t.id}_$i",
                    title = t.title,
                    artist = t.artist,
                    coverUrl = t.coverUrl,
                    isCurrent = i == idx,
                )
            }
        }
        if (ExternalPlaybackHost.hasQueue()) {
            val (list, idx) = ExternalPlaybackHost.getQueue()
            return list.mapIndexed { i, t ->
                QueueEntry(
                    id = "ext_${t.mediaId}_$i",
                    title = t.title,
                    artist = t.artist,
                    coverUrl = t.coverUrl,
                    isCurrent = i == idx,
                )
            }
        }
        val player = controller ?: return emptyList()
        val count = player.mediaItemCount
        val currentIdx = player.currentMediaItemIndex
        return (0 until count).map { i ->
            val item = player.getMediaItemAt(i)
            QueueEntry(
                id = "loc_${item.mediaId}_$i",
                title = item.mediaMetadata.title?.toString().orEmpty().ifBlank { "未知曲目" },
                artist = item.mediaMetadata.artist?.toString().orEmpty().ifBlank { "未知音乐人" },
                coverUrl = item.mediaMetadata.artworkUri?.toString().orEmpty(),
                isCurrent = i == currentIdx,
            )
        }
    }

    fun jumpToQueueIndex(index: Int) {
        if (released) return
        pendingPlayMediaId = null
        when {
            NetEasePlaybackHost.hasQueue() -> NetEasePlaybackHost.jumpTo(index)
            ExternalPlaybackHost.hasQueue() -> ExternalPlaybackHost.jumpTo(index)
            else -> controller?.let { p ->
                if (index in 0 until p.mediaItemCount) {
                    p.seekToDefaultPosition(index)
                    p.play()
                }
            }
        }
    }

    fun removeFromQueue(index: Int): Boolean {
        if (released) return false
        return when {
            NetEasePlaybackHost.hasQueue() -> NetEasePlaybackHost.removeAt(index)
            ExternalPlaybackHost.hasQueue() -> ExternalPlaybackHost.removeAt(index)
            else -> {
                val p = controller ?: return false
                if (index in 0 until p.mediaItemCount && p.mediaItemCount > 1 && index != p.currentMediaItemIndex) {
                    p.removeMediaItem(index)
                    true
                } else false
            }
        }
    }

    fun moveQueueItemToNext(index: Int): Boolean {
        if (released) return false
        return when {
            NetEasePlaybackHost.hasQueue() -> PlaybackExtrasHost.moveNetEaseToNext(index)
            ExternalPlaybackHost.hasQueue() -> false
            else -> {
                val p = controller ?: return false
                val cur = p.currentMediaItemIndex
                if (index in 0 until p.mediaItemCount && index != cur) {
                    val target = if (index < cur) cur else (cur + 1).coerceAtMost(p.mediaItemCount - 1)
                    if (target != index) {
                        p.moveMediaItem(index, target)
                        true
                    } else false
                } else false
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int): Boolean {
        if (released || fromIndex == toIndex) return false
        return when {
            NetEasePlaybackHost.hasQueue() -> PlaybackExtrasHost.moveNetEaseItem(fromIndex, toIndex)
            ExternalPlaybackHost.hasQueue() -> false
            else -> {
                val p = controller ?: return false
                if (fromIndex in 0 until p.mediaItemCount && toIndex in 0 until p.mediaItemCount) {
                    p.moveMediaItem(fromIndex, toIndex)
                    true
                } else false
            }
        }
    }

    fun clearQueue() {
        if (released) return
        PlaybackExtrasHost.clearActiveQueue()
    }

    fun setSleepTimerMinutes(minutes: Int) = PlaybackExtrasHost.setSleepTimerMinutes(minutes)
    fun setSleepTimerEndOfTrack() = PlaybackExtrasHost.setSleepTimerEndOfTrack()
    fun cancelSleepTimer() = PlaybackExtrasHost.cancelSleepTimer()
    fun setEqPreset(preset: EqPreset) = PlaybackExtrasHost.setEqPreset(preset)
    fun setCustomEqBand(bandIndex: Int, gainDb: Float) = PlaybackExtrasHost.setCustomEqBand(bandIndex, gainDb)
    fun setPlaybackSpeed(speed: Float) = PlaybackExtrasHost.setPlaybackSpeed(speed)
    fun switchTrackQuality(quality: com.cloudwrist.music.data.NetEaseQuality) = ExternalPlaybackHost.switchQuality(quality)

    fun playExternal(track: ExternalTrack, queue: List<ExternalTrack>) {
        if (released) return
        pendingPlayMediaId = null
        NetEasePlaybackHost.clear()
        ExternalPlaybackHost.play(track, queue)
    }

    fun clearError() {
        NetEasePlaybackHost.clearError()
        ExternalPlaybackHost.clearError()
        if (_state.value.error != null) _state.value = _state.value.copy(error = null)
    }

    fun toggle() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun next() {
        pendingPlayMediaId = null
        if (NetEasePlaybackHost.hasQueue()) {
            NetEasePlaybackHost.step(1)
        } else if (ExternalPlaybackHost.hasQueue()) {
            ExternalPlaybackHost.step(1)
        } else {
            controller?.seekToNextMediaItem()
        }
    }

    fun previous() {
        pendingPlayMediaId = null
        if (NetEasePlaybackHost.hasQueue()) {
            NetEasePlaybackHost.step(-1)
        } else if (ExternalPlaybackHost.hasQueue()) {
            ExternalPlaybackHost.step(-1)
        } else {
            controller?.seekToPreviousMediaItem()
        }
    }
    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs) ?: Unit
    fun setShuffle(enabled: Boolean) { controller?.shuffleModeEnabled = enabled; publishState() }
    fun cycleRepeatMode() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        publishState()
    }

    /**
     * Unified 3-state playback mode cycle (List Loop -> Single Loop -> Shuffle -> List Loop).
     */
    fun cycleUnifiedPlaybackMode() {
        val player = controller ?: return
        when {
            player.shuffleModeEnabled -> {
                player.shuffleModeEnabled = false
                player.repeatMode = Player.REPEAT_MODE_ALL
            }
            player.repeatMode == Player.REPEAT_MODE_ALL -> {
                player.shuffleModeEnabled = false
                player.repeatMode = Player.REPEAT_MODE_ONE
            }
            player.repeatMode == Player.REPEAT_MODE_ONE -> {
                player.shuffleModeEnabled = true
                player.repeatMode = Player.REPEAT_MODE_ALL
            }
            else -> {
                player.shuffleModeEnabled = false
                player.repeatMode = Player.REPEAT_MODE_ALL
            }
        }
        publishState()
    }

    fun refresh() {
        val player = controller ?: return
        val position = player.currentPosition.coerceAtLeast(0L)
        val current = _state.value
        if (position != current.positionMs) _state.value = current.copy(positionMs = position)
    }

    fun release() {
        released = true
        scope.cancel()
        controller?.removeListener(this)
        MediaController.releaseFuture(controllerFuture)
        controller = null
    }

    @Volatile private var localPlaybackError: String? = null

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
            (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState == Player.STATE_READY)
        ) {
            localPlaybackError = null
        }
        publishState()
    }

    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
        localPlaybackError = "无法播放此音频，请检查网络或文件格式。"
        _state.value = _state.value.copy(error = localPlaybackError)
    }

    private fun publishState() {
        val player = controller ?: return
        if (NetEasePlaybackHost.loadingTrack.value != null || ExternalPlaybackHost.loadingTrack.value != null) return
        val currentItem = player.currentMediaItem
        val currentId = currentItem?.mediaId
        val pendingId = pendingPlayMediaId
        if (pendingId != null) {
            if (currentId == pendingId || SystemClock.elapsedRealtime() >= pendingPlayDeadlineMs) {
                pendingPlayMediaId = null
            } else {
                // Ignore stale in-flight Binder events from the previous track before setMediaItem settles
                return
            }
        }
        val itemMeta = currentItem?.mediaMetadata
        val metadata = player.mediaMetadata
        // Prefer displayTitle when AVRCP lyric broadcast temporarily projects lyric text into title
        val resolvedTitle = if (currentItem != null) {
            itemMeta?.displayTitle?.toString()?.takeIf { it.isNotBlank() }
                ?: itemMeta?.title?.toString().orEmpty().ifBlank { "选择一首歌" }
        } else {
            metadata.displayTitle?.toString()?.takeIf { it.isNotBlank() }
                ?: metadata.title?.toString().orEmpty().ifBlank { "选择一首歌" }
        }
        val resolvedArtist = if (currentItem != null) {
            itemMeta?.artist?.toString().orEmpty().ifBlank { "本地音乐" }
        } else {
            metadata.artist?.toString().orEmpty().ifBlank { "本地音乐" }
        }
        val resolvedAlbum = if (currentItem != null) {
            itemMeta?.albumTitle?.toString().orEmpty()
        } else {
            metadata.albumTitle?.toString().orEmpty()
        }
        // Never fall back to player.mediaMetadata.artworkUri when currentItem is present (prevents 1-track cover lag)
        val resolvedArtworkUri = if (currentItem != null) {
            itemMeta?.artworkUri?.toString()?.takeIf { it.isNotBlank() }
        } else {
            metadata.artworkUri?.toString()?.takeIf { it.isNotBlank() }
        }
        _state.value = PlayerUiState(
            connected = true,
            playing = player.isPlaying,
            title = resolvedTitle,
            artist = resolvedArtist,
            album = resolvedAlbum,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.coerceAtLeast(0L),
            mediaId = currentId,
            artworkUri = resolvedArtworkUri,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            error = NetEasePlaybackHost.error.value ?: ExternalPlaybackHost.error.value ?: localPlaybackError,
        )
    }
}
