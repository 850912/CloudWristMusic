package com.cloudwrist.music.remote

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.os.Bundle
import com.cloudwrist.music.data.LyricsResult
import com.cloudwrist.music.data.LyricsSource
import com.cloudwrist.music.data.LyricTimeline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.*
import android.content.Intent
import com.cloudwrist.music.data.ArtworkRepository

enum class RemoteSource(
    val displayName: String,
    val shortName: String,
    val packages: List<String>,
    val waitingTitle: String,
    val waitingArtist: String,
) {
    NETEASE(
        displayName = "网易云音乐",
        shortName = "网易云",
        packages = listOf("com.netease.cloudmusic.watch", "com.netease.cloudmusic"),
        waitingTitle = "等待网易云音乐播放",
        waitingArtist = "打开网易云音乐并开始播放",
    );

    fun matchesPackage(packageName: String?): Boolean = packageName != null && packageName in packages

    fun launchIntent(context: Context): Intent? = packages.firstNotNullOfOrNull { pkg ->
        context.packageManager.getLaunchIntentForPackage(pkg)
    }

    companion object {
        fun fromPackage(packageName: String?): RemoteSource? = entries.firstOrNull { it.matchesPackage(packageName) }
    }
}

data class RemoteQueueSong(val queueId: Long, val mediaId: String?, val title: String,
    val artist: String, val artwork: Bitmap?, val artworkUri: String?)

@androidx.compose.runtime.Immutable
data class RemotePlayerState(
    val source: RemoteSource = RemoteSource.NETEASE,
    val activePackage: String? = null,
    val availableSources: Set<RemoteSource> = emptySet(),
    val accessGranted: Boolean = false,
    val connected: Boolean = false,
    val title: String = source.waitingTitle,
    val artist: String = source.waitingArtist,
    val album: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val playing: Boolean = false,
    val canSeek: Boolean = false,
    val queue: List<RemoteQueueSong> = emptyList(),
    val activeQueueId: Long = -1L,
    val canPlayQueue: Boolean = false,
    val artwork: Bitmap? = null,
    val lyrics: LyricsResult? = null,
    val songId: Long? = null,
)

object CloudSessionBridge {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private fun dispatchToMain(action: () -> Unit): Boolean {
        if (android.os.Looper.myLooper() == mainHandler.looper) return false
        mainHandler.post(action)
        return true
    }
    private const val SESSION_MISS_GRACE_MS = 8_000L
    private val _state = MutableStateFlow(RemotePlayerState())
    val state: StateFlow<RemotePlayerState> = _state
    private var selectedSource: RemoteSource = RemoteSource.NETEASE
    private var availableSources: Set<RemoteSource> = emptySet()
    private var controller: MediaController? = null
    private val notificationLyrics = mutableMapOf<RemoteSource, Pair<String, LyricsResult>>()
    private var lastSessionSeenAt = 0L
    private var appContext: Context? = null
    private val artworkScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var artworkJob: Job? = null
    private var artworkRequest: Pair<String, String>? = null
    private val notificationArtwork = mutableMapOf<RemoteSource, Pair<String, Bitmap>>()
    private var artworkIdentity: String? = null
    private var directArtworkJob: Job? = null
    private var directArtworkSource: Bitmap? = null

    fun selectSource(context: Context, source: RemoteSource) {
        if (dispatchToMain { selectSource(context, source) }) return
        if (selectedSource == source && controller != null) {
            refresh(context)
            return
        }
        selectedSource = source
        if (controller != null && !source.matchesPackage(controller?.packageName)) {
            controller?.unregisterCallback(callback)
            controller = null
            lastSessionSeenAt = 0L
            artworkIdentity = null
            directArtworkJob?.cancel(); directArtworkJob = null; directArtworkSource = null
            artworkJob?.cancel(); artworkJob = null; artworkRequest = null
            _state.value = RemotePlayerState(
                source = selectedSource,
                availableSources = availableSources,
                accessGranted = hasNotificationAccess(context),
            )
        }
        refresh(context)
    }

    fun detach() {
        if (dispatchToMain { detach() }) return
        controller?.unregisterCallback(callback)
        controller = null
        artworkIdentity = null
        directArtworkJob?.cancel(); directArtworkJob = null; directArtworkSource = null
        artworkJob?.cancel(); artworkJob = null; artworkRequest = null
        _state.value = RemotePlayerState(
            source = selectedSource,
            availableSources = availableSources,
            accessGranted = _state.value.accessGranted,
        )
    }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishPlayback(state)
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onQueueChanged(queue: MutableList<android.media.session.MediaSession.QueueItem>?) = publish()
        override fun onExtrasChanged(extras: Bundle?) = publish()
        override fun onSessionDestroyed() {
            detach()
        }
    }

    fun attach(context: Context, sessions: List<MediaController>) {
        if (dispatchToMain { attach(context, sessions) }) return
        appContext = context.applicationContext
        availableSources = sessions.mapNotNull { RemoteSource.fromPackage(it.packageName) }.toSet()
        val next = sessions.firstOrNull { selectedSource.matchesPackage(it.packageName) }
        val access = hasNotificationAccess(context)
        if (next == null) {
            // Samsung Wear OS occasionally reports an empty active-session list
            // between two metadata updates. Keeping the last valid controller for
            // a short grace period prevents the whole CLOUD route from replacing
            // the pager with the connection screen (and flashing its artwork).
            if (controller != null && selectedSource.matchesPackage(controller?.packageName) &&
                SystemClock.elapsedRealtime() - lastSessionSeenAt < SESSION_MISS_GRACE_MS) {
                publish(access)
            } else {
                detach()
                _state.value = RemotePlayerState(
                    source = selectedSource,
                    availableSources = availableSources,
                    accessGranted = access,
                )
            }
            return
        }
        lastSessionSeenAt = SystemClock.elapsedRealtime()
        if (next.sessionToken != controller?.sessionToken) {
            artworkJob?.cancel(); artworkRequest = null
            directArtworkJob?.cancel(); directArtworkSource = null
            controller?.unregisterCallback(callback)
            controller = next
            next.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        }
        publish(access)
    }

    fun refresh(context: Context) {
        if (dispatchToMain { refresh(context) }) return
        if (_state.value.artwork == null && artworkJob?.isActive != true) {
            artworkRequest?.second?.let { ArtworkRepository.invalidate(null, it) }
            artworkRequest = null
        }
        val access = hasNotificationAccess(context)
        if (access && controller == null) {
            runCatching { NotificationListenerService.requestRebind(ComponentName(context, CloudSessionListenerService::class.java)) }
        }
        val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val component = ComponentName(context, CloudSessionListenerService::class.java)
        val sessions = runCatching { manager.getActiveSessions(component) }.getOrDefault(emptyList())
        attach(context, sessions)
    }

    fun toggle() {
        if (dispatchToMain { toggle() }) return
        controller?.let {
            if (it.playbackState?.state == PlaybackState.STATE_PLAYING) it.transportControls.pause()
            else it.transportControls.play()
        }
    }

    fun previous() { if (!dispatchToMain { previous() }) controller?.transportControls?.skipToPrevious() }
    fun next() { if (!dispatchToMain { next() }) controller?.transportControls?.skipToNext() }
    fun seekTo(positionMs: Long) { if (!dispatchToMain { seekTo(positionMs) }) controller?.transportControls?.seekTo(positionMs) }

    fun playQueue(song: RemoteQueueSong): Boolean {
        if (android.os.Looper.myLooper() != mainHandler.looper) return false
        val current = controller ?: return false
        if (_state.value.queue.none { it.queueId == song.queueId && it.mediaId == song.mediaId }) return false
        val actions = current.playbackState?.actions ?: 0L
        return runCatching {
            when {
                actions and PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM != 0L -> current.transportControls.skipToQueueItem(song.queueId)
                actions and PlaybackState.ACTION_PLAY_FROM_MEDIA_ID != 0L && !song.mediaId.isNullOrBlank() ->
                    current.transportControls.playFromMediaId(song.mediaId, null)
                else -> return false
            }
            true
        }.getOrDefault(false)
    }

    fun refreshPosition() {
        if (dispatchToMain { refreshPosition() }) return
        val playback = controller?.playbackState ?: return
        val current = _state.value
        val elapsed = if (playback.state == PlaybackState.STATE_PLAYING)
            (SystemClock.elapsedRealtime() - playback.lastPositionUpdateTime).coerceAtLeast(0L) else 0L
        val position = (playback.position + elapsed * playback.playbackSpeed).toLong()
            .coerceIn(0L, current.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
        if (position != current.positionMs) _state.value = current.copy(positionMs = position)
    }

    private fun publishPlayback(playback: PlaybackState?) {
        val previous = _state.value
        if (!previous.connected) { publish(); return }
        val elapsed = if (playback?.state == PlaybackState.STATE_PLAYING)
            (SystemClock.elapsedRealtime() - playback.lastPositionUpdateTime).coerceAtLeast(0L) else 0L
        val actions = playback?.actions ?: 0L
        _state.value = previous.copy(
            playing = playback?.state == PlaybackState.STATE_PLAYING,
            positionMs = playback?.let { (it.position + elapsed * it.playbackSpeed).toLong()
                .coerceIn(0L, previous.durationMs.takeIf { duration -> duration > 0 } ?: Long.MAX_VALUE) } ?: previous.positionMs,
            canSeek = actions and PlaybackState.ACTION_SEEK_TO != 0L,
            activeQueueId = playback?.activeQueueItemId ?: -1L,
            canPlayQueue = actions and (PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM or PlaybackState.ACTION_PLAY_FROM_MEDIA_ID) != 0L,
        )
    }

    fun readNotification(notification: StatusBarNotification) {
        if (dispatchToMain { readNotification(notification) }) return
        val source = RemoteSource.fromPackage(notification.packageName) ?: return
        val extras = notification.notification.extras
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val cover = notification.notification.getLargeIcon()?.let { icon ->
            appContext?.let { context ->
                runCatching { (icon.loadDrawable(context) as? android.graphics.drawable.BitmapDrawable)?.bitmap }.getOrNull()
            }
        }
        if (title.isNotBlank()) {
            if (cover != null) notificationArtwork[source] = title to cover
            else notificationArtwork.remove(source)
            extractLyrics(extras)?.let { notificationLyrics[source] = title to it }
            if (source == selectedSource) publish()
        }
    }

    fun removeNotification(notification: StatusBarNotification) {
        if (dispatchToMain { removeNotification(notification) }) return
        val source = RemoteSource.fromPackage(notification.packageName) ?: return
        notificationLyrics.remove(source)
        notificationArtwork.remove(source)
        if (source == selectedSource) publish()
    }

    private fun extractLyrics(bundle: Bundle?): LyricsResult? {
        if (bundle == null) return null
        return bundle.keySet().asSequence().filter { it.contains("lyric", true) || it.equals("lrc", true) }
            .mapNotNull { key ->
                val text = runCatching { bundle.getCharSequence(key)?.toString() }.getOrNull() ?: return@mapNotNull null
                // Only a complete timestamped lyric is accepted; ordinary notification text is never guessed.
                if (LyricTimeline.parse(text).isEmpty()) null else LyricsResult(text, true, LyricsSource.CLOUD_APP)
            }.firstOrNull()
    }

    private fun publish(accessGranted: Boolean = _state.value.accessGranted) {
        val current = controller ?: return
        val source = RemoteSource.fromPackage(current.packageName) ?: selectedSource
        val metadata = current.metadata
        val playback = current.playbackState
        if (metadata == null && _state.value.connected && _state.value.source == source) { publishPlayback(playback); return }
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().ifBlank { source.displayName }
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
            .ifBlank { metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty() }
            .ifBlank { metadata?.getString(MediaMetadata.METADATA_KEY_COMPOSER).orEmpty() }
            .ifBlank { "未知音乐人" }
        val metadataLyrics = metadata?.keySet()?.asSequence()?.filter { it.contains("lyric", true) || it.equals("lrc", true) }
            ?.mapNotNull { key -> runCatching { metadata.getText(key)?.toString() }.getOrNull() }
            ?.firstOrNull { LyricTimeline.parse(it).isNotEmpty() }?.let { LyricsResult(it, true, LyricsSource.CLOUD_APP) }
        val lyrics = metadataLyrics ?: extractLyrics(current.extras)
            ?: notificationLyrics[source]?.takeIf { it.first == title }?.second
        val mediaId = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
        // Only NetEase MediaSession mediaIds correspond to NetEase Cloud Music song IDs.
        val songId = if (source == RemoteSource.NETEASE) mediaId?.toLongOrNull()?.takeIf { it > 0 } else null
        val identity = "${source.name}|$mediaId|$title|$artist"
        val directArtwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: notificationArtwork[source]?.takeIf { it.first == title }?.second
        val artworkUri = metadata?.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        val request = artworkUri?.let { identity to it }
        val retainedArtwork = if (artworkIdentity == identity) _state.value.artwork else null
        val sameTrack = artworkIdentity == identity
        artworkIdentity = identity
        _state.value = RemotePlayerState(
            source = source,
            activePackage = current.packageName,
            availableSources = availableSources,
            accessGranted = accessGranted,
            connected = true,
            title = title,
            artist = artist,
            album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L,
            positionMs = playback?.let {
                val elapsed = if (it.state == PlaybackState.STATE_PLAYING) {
                    (SystemClock.elapsedRealtime() - it.lastPositionUpdateTime).coerceAtLeast(0L)
                } else 0L
                (it.position + elapsed * it.playbackSpeed).toLong().coerceIn(
                    0L,
                    metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { value -> value > 0L }
                        ?: Long.MAX_VALUE,
                )
            } ?: 0L,
            playing = playback?.state == PlaybackState.STATE_PLAYING,
            canSeek = (playback?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO != 0L,
            queue = current.queue?.map { item ->
                val description = item.description
                RemoteQueueSong(item.queueId, description.mediaId, description.title?.toString().orEmpty().ifBlank { "未命名歌曲" },
                    description.subtitle?.toString().orEmpty(), description.iconBitmap, description.iconUri?.toString())
            }.orEmpty(),
            activeQueueId = playback?.activeQueueItemId ?: -1L,
            canPlayQueue = (playback?.actions ?: 0L) and
                (PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM or PlaybackState.ACTION_PLAY_FROM_MEDIA_ID) != 0L,
            artwork = retainedArtwork,
            lyrics = lyrics,
            songId = songId,
        )
        if (!sameTrack || directArtwork !== directArtworkSource) {
            directArtworkJob?.cancel()
            directArtworkSource = directArtwork
            if (directArtwork != null) directArtworkJob = artworkScope.launch {
                try {
                val previous = retainedArtwork
                val bitmap = withContext(Dispatchers.Default) {
                    val source = if (directArtwork.config == Bitmap.Config.HARDWARE)
                        directArtwork.copy(Bitmap.Config.ARGB_8888, false) else directArtwork
                    try {
                    val factor = 384f / maxOf(source.width, source.height).coerceAtLeast(384)
                        val bounded = Bitmap.createScaledBitmap(source, (source.width * factor).toInt().coerceAtLeast(1),
                            (source.height * factor).toInt().coerceAtLeast(1), true)
                        if (previous != null && !previous.isRecycled && previous.sameAs(bounded)) {
                            if (bounded !== source) bounded.recycle()
                            previous
                        } else if (bounded === source && source !== directArtwork) source.copy(Bitmap.Config.ARGB_8888, false)
                        else bounded
                    } finally { if (source !== directArtwork) source.recycle() }
                }
                if (artworkIdentity == identity && controller?.sessionToken == current.sessionToken)
                    _state.value = _state.value.copy(artwork = bitmap)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    if (artworkIdentity == identity) directArtworkSource = null
                }
            }
        }
        if (request != artworkRequest) {
            artworkJob?.cancel()
            artworkRequest = request
            val context = appContext
            if (request != null && directArtwork == null && context != null) artworkJob = artworkScope.launch {
                val bitmap = ArtworkRepository.load(context, null, request.second)
                if (artworkRequest == request && controller?.sessionToken == current.sessionToken && bitmap != null)
                    _state.value = _state.value.copy(artwork = bitmap)
            }
        }
    }

    fun hasNotificationAccess(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        return flat.split(':').any {
            ComponentName.unflattenFromString(it)?.packageName == context.packageName
        }
    }
}

class CloudSessionListenerService : NotificationListenerService(),
    MediaSessionManager.OnActiveSessionsChangedListener {
    private lateinit var sessionManager: MediaSessionManager
    private val component by lazy { ComponentName(this, CloudSessionListenerService::class.java) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        sessionManager = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
        sessionManager.addOnActiveSessionsChangedListener(this, component)
        onActiveSessionsChanged(sessionManager.getActiveSessions(component))
        activeNotifications?.forEach(CloudSessionBridge::readNotification)
    }

    override fun onActiveSessionsChanged(controllers: MutableList<MediaController>?) {
        CloudSessionBridge.attach(this, controllers.orEmpty())
    }
    override fun onNotificationPosted(sbn: StatusBarNotification) = CloudSessionBridge.readNotification(sbn)
    override fun onNotificationRemoved(sbn: StatusBarNotification) = CloudSessionBridge.removeNotification(sbn)

    override fun onListenerDisconnected() {
        if (::sessionManager.isInitialized) sessionManager.removeOnActiveSessionsChangedListener(this)
        CloudSessionBridge.detach()
        super.onListenerDisconnected()
    }
}
