package com.cloudwrist.music.playback

import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Bundle
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.cloudwrist.music.data.FavoritePlatform
import com.cloudwrist.music.data.UnifiedFavoriteTrack
import com.cloudwrist.music.data.UnifiedFavoritesRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.cloudwrist.music.MainActivity
import com.cloudwrist.music.data.NetEaseDirectRepository
import com.cloudwrist.music.data.NetEaseDownloadRepository
import com.cloudwrist.music.data.ExternalMusicRepository
import com.cloudwrist.music.data.ExternalTrack
import com.cloudwrist.music.data.ExternalMusicSource
import com.cloudwrist.music.data.NetEaseQuality
import com.cloudwrist.music.data.ResolvedExternalAudio
import com.cloudwrist.music.data.ListeningStatsRepository
import com.cloudwrist.music.data.NetEaseTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class ScrobblePayload(
    val songId: Long,
    val playedSeconds: Long,
    val completed: Boolean,
    val totalSeconds: Long = 0L,
)

/**
 * Tracks actual elapsed playing time (ignoring paused intervals) for the active song
 * and emits a single verified [ScrobblePayload] once the track finishes or is skipped after >= 30s.
 */
internal class ScrobbleSessionTracker(
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private var activeSongId: Long = 0L
    private var activeDurationMs: Long = 0L
    private var accumulatedPlayMs: Long = 0L
    private var playingSinceMs: Long? = null
    private var reported: Boolean = false

    fun onTrackChanged(songId: Long, durationMs: Long, isPlaying: Boolean): ScrobblePayload? {
        val pending = flush(completed = false)
        activeSongId = songId.coerceAtLeast(0L)
        activeDurationMs = durationMs.coerceAtLeast(0L)
        accumulatedPlayMs = 0L
        playingSinceMs = if (isPlaying && activeSongId > 0L) nowMs() else null
        reported = false
        return pending
    }

    fun updateDuration(durationMs: Long) {
        if (durationMs > 0L) activeDurationMs = durationMs
    }

    fun onIsPlayingChanged(isPlaying: Boolean) {
        if (activeSongId <= 0L) return
        val now = nowMs()
        if (isPlaying) {
            if (playingSinceMs == null) playingSinceMs = now
        } else {
            val started = playingSinceMs
            if (started != null && now > started) {
                accumulatedPlayMs += (now - started)
            }
            playingSinceMs = null
        }
    }

    fun onTrackCompleted(willRepeatSameTrack: Boolean): ScrobblePayload? {
        val payload = flush(completed = true)
        if (willRepeatSameTrack && activeSongId > 0L) {
            accumulatedPlayMs = 0L
            playingSinceMs = nowMs()
            reported = false
        }
        return payload
    }

    fun flush(completed: Boolean): ScrobblePayload? {
        if (reported || activeSongId <= 0L) return null
        val now = nowMs()
        val started = playingSinceMs
        if (started != null && now > started) {
            accumulatedPlayMs += (now - started)
            playingSinceMs = null
        }
        val minRequiredMs = when {
            activeDurationMs in 1L..59_999L -> (activeDurationMs / 2L).coerceAtLeast(10_000L)
            else -> 30_000L
        }
        if (accumulatedPlayMs < minRequiredMs) return null
        reported = true
        val maxSec = if (activeDurationMs > 0L) (activeDurationMs / 1_000L).coerceAtLeast(1L) else 3_600L
        val playedSec = (accumulatedPlayMs / 1_000L).coerceIn(1L, maxSec)
        return ScrobblePayload(
            songId = activeSongId,
            playedSeconds = playedSec,
            completed = completed,
            totalSeconds = (activeDurationMs / 1_000L).coerceAtLeast(playedSec),
        )
    }
}

internal enum class AudioQualityBadge {
    NONE,
    STANDARD,
    EXHIGH,
    LOSSLESS,
    DOLBY_ATMOS,
}

internal object NetEasePlaybackHost {
    private var service: MusicService? = null
    private var pending: QuadPendingNetEase? = null
    private data class QuadPendingNetEase(val track: NetEaseTrack, val queue: List<NetEaseTrack>, val heartbeatMode: Boolean, val personalFmMode: Boolean)

    private val _loadingTrack = MutableStateFlow<NetEaseTrack?>(null)
    val loadingTrack: StateFlow<NetEaseTrack?> = _loadingTrack.asStateFlow()

    private val _currentTrack = MutableStateFlow<NetEaseTrack?>(null)
    val currentTrack: StateFlow<NetEaseTrack?> = _currentTrack.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _heartbeatActive = MutableStateFlow(false)
    val heartbeatActive: StateFlow<Boolean> = _heartbeatActive.asStateFlow()

    private val _queueSnapshot = MutableStateFlow<Pair<List<NetEaseTrack>, Int>>(emptyList<NetEaseTrack>() to -1)
    val queueSnapshot: StateFlow<Pair<List<NetEaseTrack>, Int>> = _queueSnapshot.asStateFlow()

    private val _audioBadge = MutableStateFlow(AudioQualityBadge.NONE)
    val audioBadge: StateFlow<AudioQualityBadge> = _audioBadge.asStateFlow()

    internal fun updateAudioBadge(badge: AudioQualityBadge) {
        _audioBadge.value = badge
    }

    fun attach(target: MusicService) {
        service = target
        pending?.let { p ->
            pending = null
            target.playNetEaseQueue(p.track, p.queue, p.heartbeatMode, p.personalFmMode)
        }
    }

    fun detach(target: MusicService) {
        if (service === target) service = null
    }

    fun play(
        track: NetEaseTrack,
        queue: List<NetEaseTrack>,
        heartbeatMode: Boolean = false,
        personalFmMode: Boolean = false,
    ) {
        _error.value = null
        _currentTrack.value = track
        _heartbeatActive.value = heartbeatMode
        val target = service
        if (target != null) {
            target.playNetEaseQueue(track, queue, heartbeatMode, personalFmMode)
        } else {
            pending = QuadPendingNetEase(track, queue, heartbeatMode, personalFmMode)
            _loadingTrack.value = track
        }
    }

    fun hasQueue(): Boolean = service?.hasNetEaseQueue() == true

    fun step(delta: Int): Boolean = service?.stepNetEase(delta) == true

    fun jumpTo(index: Int): Boolean = service?.jumpToNetEaseIndex(index) == true

    fun removeAt(index: Int): Boolean = service?.removeNetEaseAt(index) == true

    fun playNext(track: NetEaseTrack): Boolean = service?.insertNetEaseNext(track) == true

    fun clear() {
        pending = null
        _loadingTrack.value = null
        _currentTrack.value = null
        _error.value = null
        _heartbeatActive.value = false
        _queueSnapshot.value = emptyList<NetEaseTrack>() to -1
        service?.clearNetEaseQueue()
    }

    internal fun updateQueue(queue: List<NetEaseTrack>, index: Int) {
        _queueSnapshot.value = queue to index
    }

    internal fun updateHeartbeatActive(active: Boolean) {
        _heartbeatActive.value = active
    }

    fun clearError() {
        _error.value = null
    }

    internal fun updateLoading(track: NetEaseTrack?) {
        _loadingTrack.value = track
    }

    internal fun updateCurrent(track: NetEaseTrack?) {
        _currentTrack.value = track
    }

    internal fun updateError(message: String?) {
        _error.value = message
    }
}

internal data class AppStatsPayload(
    val title: String,
    val artist: String,
    val source: String,
    val playedSeconds: Long,
)

/**
 * Tracks actual elapsed play time for ALL songs played inside the app (Local, NetEase, External)
 * for the in-app ListeningStatsRepository (distinct from NetEase ScrobbleSessionTracker).
 */
internal class AppStatsSessionTracker(
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private var activeTitle: String = ""
    private var activeArtist: String = ""
    private var activeSource: String = ""
    private var accumulatedPlayMs: Long = 0L
    private var playingSinceMs: Long? = null
    private var reported: Boolean = false

    fun onTrackChanged(title: String, artist: String, source: String, isPlaying: Boolean): AppStatsPayload? {
        val pending = flush()
        activeTitle = title.trim()
        activeArtist = artist.trim()
        activeSource = source
        accumulatedPlayMs = 0L
        playingSinceMs = if (isPlaying && activeTitle.isNotBlank()) nowMs() else null
        reported = false
        return pending
    }

    fun onIsPlayingChanged(isPlaying: Boolean) {
        if (activeTitle.isBlank()) return
        val now = nowMs()
        if (isPlaying) {
            if (playingSinceMs == null) playingSinceMs = now
        } else {
            val started = playingSinceMs
            if (started != null && now > started) accumulatedPlayMs += (now - started)
            playingSinceMs = null
        }
    }

    fun onTrackCompleted(willRepeatSameTrack: Boolean): AppStatsPayload? {
        val payload = flush()
        if (willRepeatSameTrack && activeTitle.isNotBlank()) {
            accumulatedPlayMs = 0L
            playingSinceMs = nowMs()
            reported = false
        }
        return payload
    }

    fun flush(): AppStatsPayload? {
        if (reported || activeTitle.isBlank()) return null
        val now = nowMs()
        val started = playingSinceMs
        if (started != null && now > started) {
            accumulatedPlayMs += (now - started)
            playingSinceMs = null
        }
        if (accumulatedPlayMs < 15_000L) return null
        reported = true
        return AppStatsPayload(
            title = activeTitle,
            artist = activeArtist,
            source = activeSource,
            playedSeconds = (accumulatedPlayMs / 1_000L).coerceAtLeast(15L),
        )
    }
}

internal object ExternalPlaybackHost {
    private var service: MusicService? = null
    private var pending: Pair<ExternalTrack, List<ExternalTrack>>? = null

    private val _loadingTrack = MutableStateFlow<ExternalTrack?>(null)
    val loadingTrack: StateFlow<ExternalTrack?> = _loadingTrack.asStateFlow()

    private val _currentTrack = MutableStateFlow<ExternalTrack?>(null)
    val currentTrack: StateFlow<ExternalTrack?> = _currentTrack.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun attach(target: MusicService) {
        service = target
        pending?.let { (track, queue) ->
            pending = null
            target.playExternalQueue(track, queue)
        }
    }

    fun detach(target: MusicService) {
        if (service === target) service = null
    }

    fun play(track: ExternalTrack, queue: List<ExternalTrack>) {
        _error.value = null
        _currentTrack.value = track
        val target = service
        if (target != null) {
            target.playExternalQueue(track, queue)
        } else {
            pending = track to queue
            _loadingTrack.value = track
        }
    }

    fun playNext(track: ExternalTrack): Boolean {
        val target = service ?: return false
        return target.insertExternalNext(track)
    }

    fun hasQueue(): Boolean = service?.hasExternalQueue() == true
    fun step(delta: Int): Boolean = service?.stepExternal(delta) == true
    fun getQueue(): Pair<List<ExternalTrack>, Int> = service?.getExternalQueueSnapshot() ?: (emptyList<ExternalTrack>() to -1)
    fun jumpTo(index: Int): Boolean = service?.jumpToExternalIndex(index) == true
    fun removeAt(index: Int): Boolean = service?.removeExternalAt(index) == true

    fun clear() {
        pending = null
        _loadingTrack.value = null
        _currentTrack.value = null
        _error.value = null
        service?.clearExternalQueue()
    }

    fun clearError() { _error.value = null }
    fun switchQuality(quality: NetEaseQuality) {
        service?.switchCurrentTrackQuality(quality)
    }
    internal fun updateLoading(track: ExternalTrack?) { _loadingTrack.value = track }
    internal fun updateCurrent(track: ExternalTrack?) { _currentTrack.value = track }
    internal fun updateError(message: String?) { _error.value = message }
}

@OptIn(UnstableApi::class)
class MusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var spatializerStateCleanup: (() -> Unit)? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var netEaseRepository: NetEaseDirectRepository
    private lateinit var kugouDirectRepository: com.cloudwrist.music.data.KugouDirectRepository
    private lateinit var qqMusicDirectRepository: com.cloudwrist.music.data.QqMusicDirectRepository
    private lateinit var netEaseDownloadRepository: NetEaseDownloadRepository
    private lateinit var statsRepository: ListeningStatsRepository
    private lateinit var favoritesRepository: UnifiedFavoritesRepository
    private val externalRepository = ExternalMusicRepository()

    private var netEaseQueue: List<NetEaseTrack> = emptyList()
    private var netEaseIndex: Int = -1
    private var heartbeatModeActive: Boolean = false
    private var personalFmModeActive: Boolean = false
    private var heartbeatAppendJob: Job? = null
    private var externalQueue: List<ExternalTrack> = emptyList()
    private var externalIndex: Int = -1
    private var resolveJob: Job? = null
    private var prefetchNextJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var crossfadeMonitorJob: Job? = null
    private var crossfadeRampJob: Job? = null
    private var sleepStopAtTrackEnd: Boolean = false
    private lateinit var audioEffects: AudioEffectsManager
    private val scrobbleTracker = ScrobbleSessionTracker()
    @Volatile
    private var startPlayReportedSongId: Long = 0L
    private val appStatsTracker = AppStatsSessionTracker()
    private val scrobbleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var errorRetryTrackKey: String = ""
    private var errorRetryCount: Int = 0
    private var consecutiveErrorSkips: Int = 0
    private var gaplessQueuedSongId: Long = 0L
    private var gaplessQueuedIndex: Int = -1
    private var pausedByWearDetection: Boolean = false
    private var pausedByWearAtMs: Long = 0L
    private var btReceiver: BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        com.cloudwrist.music.util.CrashLogManager.install(this)
        netEaseRepository = NetEaseDirectRepository.getInstance(this)
        kugouDirectRepository = com.cloudwrist.music.data.KugouDirectRepository(this)
        qqMusicDirectRepository = com.cloudwrist.music.data.QqMusicDirectRepository(this)
        netEaseDownloadRepository = NetEaseDownloadRepository.getInstance(this)
        statsRepository = ListeningStatsRepository.getInstance(this)
        favoritesRepository = UnifiedFavoritesRepository.getInstance(this)
        audioEffects = AudioEffectsManager(this)
        PlaybackExtrasHost.syncInitial(
            preset = audioEffects.currentPreset,
            speed = audioEffects.currentSpeed,
            customBands = audioEffects.customBands,
            btAutoResume = audioEffects.btAutoResume,
            loudnessNorm = audioEffects.loudnessNorm,
            smoothFade = audioEffects.smoothFade,
            carLyricBroadcast = audioEffects.carLyricBroadcast,
            spatialAudio = audioEffects.spatialAudio,
            crossfadeSeconds = audioEffects.crossfadeSeconds,
            custom10Bands = audioEffects.custom10Bands,
            crossfeedLevel = audioEffects.crossfeedLevel,
            tubeWarmth = audioEffects.tubeWarmth,
            monoDownmix = audioEffects.monoDownmix,
            lrBalance = audioEffects.lrBalance,
            skipSilence = audioEffects.skipSilence,
            autoEqAutoMatch = audioEffects.autoEqAutoMatch,
            autoEqProfileId = audioEffects.manualAutoEqId,
            bitPerfectHiRes = audioEffects.bitPerfectHiRes,
            autoplaySimilar = audioEffects.autoplaySimilar,
        )
        restoreQueueSnapshotIfNeeded()
        registerBtAutoResumeReceiver()
        val audioMgr = getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        val isSpatializerActive: () -> Boolean = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && audioMgr != null) {
                runCatching {
                    val sp = audioMgr.spatializer
                    sp.isAvailable && sp.isEnabled &&
                        sp.immersiveAudioLevel != android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
                }.getOrDefault(false)
            } else {
                false
            }
        }
        // Default (bitPerfectHiRes=false): ALL formats pass through 64-bit DSP + TPDF + 360° Spatial + AutoEQ.
        // Optional USB DAC mode (bitPerfectHiRes=true): 24-bit/32-bit Hi-Res FLAC routes straight to 32-bit Float
        // AudioTrack (Bit-Perfect bypass), while 16-bit MP3/AAC stays 100% crash-free via PCM_16BIT processor chain.
        val allowFloatDirect = audioEffects.bitPerfectHiRes
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(allowFloatDirect)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(
                    arrayOf(
                        MultichannelHeadroomLimiterProcessor(isSpatializerActive, preferFloatOutput = false),
                        MasterAudioDspProcessor(preferFloatOutput = false),
                    ),
                )
                .build()
        }
            .setEnableAudioFloatOutput(allowFloatDirect)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        val offloadEnabled = AudioOffloadPrefs.isEnabled(this) && !allowFloatDirect
        val trackSelector = DefaultTrackSelector(this).apply {
            val builder = buildUponParameters()
                .setConstrainAudioChannelCountToDeviceCapabilities(false)
            if (offloadEnabled) {
                builder.setAudioOffloadPreferences(
                    androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.Builder()
                        .setAudioOffloadMode(androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
                        .setIsGaplessSupportRequired(false)
                        .setIsSpeedChangeSupportRequired(false)
                        .build(),
                )
            }
            parameters = builder.build()
        }
        val cacheDataSourceFactory = MediaCacheManager.createDataSourceFactory(this)
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheDataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exoPlayer = player
        player.setPlaybackSpeed(audioEffects.currentSpeed)
        player.skipSilenceEnabled = audioEffects.skipSilence
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && audioMgr != null) {
            runCatching {
                val sp = audioMgr.spatializer
                val mainExec = ContextCompat.getMainExecutor(this)
                val listener = object : android.media.Spatializer.OnSpatializerStateChangedListener {
                    override fun onSpatializerEnabledChanged(spatializer: android.media.Spatializer, enabled: Boolean) {
                        if (NetEasePlaybackHost.audioBadge.value == AudioQualityBadge.DOLBY_ATMOS) {
                            val pos = player.currentPosition.coerceAtLeast(0L)
                            player.prepare()
                            player.seekTo(pos)
                        }
                    }

                    override fun onSpatializerAvailableChanged(spatializer: android.media.Spatializer, available: Boolean) {
                        if (NetEasePlaybackHost.audioBadge.value == AudioQualityBadge.DOLBY_ATMOS) {
                            val pos = player.currentPosition.coerceAtLeast(0L)
                            player.prepare()
                            player.seekTo(pos)
                        }
                    }
                }
                sp.addOnSpatializerStateChangedListener(mainExec, listener)
                spatializerStateCleanup = {
                    runCatching { sp.removeOnSpatializerStateChangedListener(listener) }
                }
            }
        }

        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                var detected = AudioQualityBadge.NONE
                var sampleRate = 0
                var channelCount = 0
                var codecLabel = ""
                var replayGainDb: Float? = null
                for (group in tracks.groups) {
                    if (group.type != C.TRACK_TYPE_AUDIO || !group.isSelected) continue
                    for (i in 0 until group.length) {
                        if (!group.isTrackSelected(i)) continue
                        val fmt = group.getTrackFormat(i)
                        val mime = fmt.sampleMimeType.orEmpty().lowercase()
                        val codecs = fmt.codecs.orEmpty().lowercase()
                        if (fmt.sampleRate > 0) sampleRate = fmt.sampleRate
                        if (fmt.channelCount > 0) channelCount = fmt.channelCount
                        codecLabel = when {
                            mime == MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos (E-AC-3 JOC)"
                            mime == MimeTypes.AUDIO_AC4 -> "Dolby Atmos (AC-4)"
                            mime == MimeTypes.AUDIO_E_AC3 -> "Dolby Digital+"
                            mime == MimeTypes.AUDIO_FLAC -> "FLAC 无损"
                            mime == MimeTypes.AUDIO_ALAC -> "ALAC 无损"
                            mime == MimeTypes.AUDIO_AAC -> "AAC"
                            mime == MimeTypes.AUDIO_MPEG -> "MP3"
                            mime == MimeTypes.AUDIO_OPUS -> "Opus"
                            mime == MimeTypes.AUDIO_VORBIS -> "Ogg Vorbis"
                            else -> mime.substringAfter("audio/").uppercase().ifBlank { "PCM" }
                        }
                        if (replayGainDb == null) {
                            replayGainDb = extractReplayGainDb(fmt.metadata)
                        }
                        detected = when {
                            mime == MimeTypes.AUDIO_E_AC3_JOC ||
                                mime == MimeTypes.AUDIO_E_AC3 ||
                                mime == MimeTypes.AUDIO_AC4 ||
                                codecs.contains("ec-3") || codecs.contains("ac-4") ||
                                fmt.channelCount >= 6 -> AudioQualityBadge.DOLBY_ATMOS
                            mime == MimeTypes.AUDIO_FLAC || mime == MimeTypes.AUDIO_ALAC -> AudioQualityBadge.LOSSLESS
                            else -> detected
                        }
                    }
                }
                val isDolbyTrack = detected == AudioQualityBadge.DOLBY_ATMOS
                audioEffects.setDolbyBypass(isDolbyTrack)
                audioEffects.setTrackReplayGainDb(replayGainDb ?: 0f)
                NetEasePlaybackHost.updateAudioBadge(detected)
                val neLevel = player.currentMediaItem?.mediaMetadata?.extras?.getString("netease_level").orEmpty().lowercase()
                val tierPrefix = when (neLevel) {
                    "jymaster" -> "超清母带 "
                    "hires" -> "Hi-Res "
                    "jyeffect" -> "高清臻音 "
                    else -> ""
                }
                val srStr = if (sampleRate > 0) "%.1f kHz".format(sampleRate / 1000.0) else "48.0 kHz"
                val chStr = if (channelCount >= 6) "${channelCount}ch 空间音频" else if (channelCount == 1) "单声道" else "立体声"
                val effRg = audioEffects.effectiveReplayGainDb()
                val rgStr = if (kotlin.math.abs(effRg) >= 0.05f) " · RG %+.1fdB".format(effRg) else ""
                val modeStr = if (audioEffects.bitPerfectHiRes) "32-bit Float 直出" else "64-bit 母带直驱"
                val spatialStr = if (!isDolbyTrack && !audioEffects.bitPerfectHiRes && audioEffects.spatialAudio) " · 360°" else ""
                PlaybackExtrasHost.updateAudioPathInfo("$tierPrefix$codecLabel · $srStr · $chStr · $modeStr$spatialStr$rgStr")
            }

            override fun onMetadata(metadata: androidx.media3.common.Metadata) {
                extractReplayGainDb(metadata)?.let { audioEffects.setTrackReplayGainDb(it) }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                audioEffects.bindSession(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                scrobbleTracker.onIsPlayingChanged(isPlaying)
                appStatsTracker.onIsPlayingChanged(isPlaying)
                publishWidgetSnapshot(player)
                updateWearOngoingActivity(
                    isPlaying = isPlaying,
                    title = player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty(),
                )
                if (isPlaying) {
                    startCrossfadeMonitorIfNeeded(player)
                    if (audioEffects.smoothFade && sleepTimerJob?.isActive != true && crossfadeRampJob?.isActive != true) {
                        crossfadeRampJob?.cancel()
                        crossfadeRampJob = serviceScope.launch {
                            val steps = 8
                            for (i in 1..steps) {
                                if (!player.isPlaying) break
                                player.volume = (i.toFloat() / steps.toFloat()).coerceIn(0.12f, 1f)
                                delay(30L)
                            }
                            if (sleepTimerJob?.isActive != true) player.volume = 1f
                        }
                    }
                } else {
                    crossfadeMonitorJob?.cancel()
                    crossfadeRampJob?.cancel()
                    saveQueueSnapshot()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = netEaseQueue.getOrNull(netEaseIndex)
                val extTrack = externalQueue.getOrNull(externalIndex)
                val resumePos = player.currentPosition.coerceAtLeast(0L)
                if (track != null) {
                    val key = "ne:${track.id}"
                    if (errorRetryTrackKey != key) {
                        errorRetryTrackKey = key
                        errorRetryCount = 0
                    }
                    if (errorRetryCount < 2) {
                        errorRetryCount++
                        netEaseRepository.invalidateTrackUrl(track.id)
                        NetEasePlaybackHost.updateError("链接已刷新，正在断点续播…")
                        resolveAndPlayCurrent(seekToMs = resumePos)
                        return
                    }
                    consecutiveErrorSkips++
                    if (consecutiveErrorSkips >= 4 || netEaseQueue.size <= 1) {
                        consecutiveErrorSkips = 0
                        NetEasePlaybackHost.updateError("连续播放失败（${error.errorCodeName}），已停止自动跳歌")
                        return
                    }
                    NetEasePlaybackHost.updateError("「${track.title}」播放失败，已跳过")
                    stepNetEase(1)
                } else if (extTrack != null) {
                    val key = "ext:${extTrack.id}"
                    if (errorRetryTrackKey != key) {
                        errorRetryTrackKey = key
                        errorRetryCount = 0
                    }
                    if (errorRetryCount < 1) {
                        errorRetryCount++
                        resolveAndPlayCurrentExternal(seekToMs = resumePos)
                        return
                    }
                    consecutiveErrorSkips++
                    if (consecutiveErrorSkips >= 4 || externalQueue.size <= 1) {
                        consecutiveErrorSkips = 0
                        ExternalPlaybackHost.updateError("连续播放失败，已停止自动跳歌")
                        return
                    }
                    ExternalPlaybackHost.updateError("「${extTrack.title}」音源异常，已跳过")
                    stepExternal(1)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                audioEffects.setTrackReplayGainDb(0f)
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && sleepStopAtTrackEnd) {
                    sleepStopAtTrackEnd = false
                    PlaybackExtrasHost.updateSleepTimer(SleepTimerState())
                    player.pause()
                }
                val songId = extractCloudSongId(mediaItem)
                // Handle true 0ms gapless transition when next NetEase item was pre-appended to ExoPlayer
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                    gaplessQueuedSongId > 0L &&
                    songId == gaplessQueuedSongId &&
                    gaplessQueuedIndex in netEaseQueue.indices
                ) {
                    netEaseIndex = gaplessQueuedIndex
                    gaplessQueuedSongId = 0L
                    gaplessQueuedIndex = -1
                    val nextTrack = netEaseQueue[netEaseIndex]
                    NetEasePlaybackHost.updateCurrent(nextTrack)
                    saveQueueSnapshot()
                    scheduleNextNetEasePrefetch(nextTrack.durationMs)
                }
                val cfSec = audioEffects.crossfadeSeconds
                if (cfSec > 0 && player.isPlaying && sleepTimerJob?.isActive != true) {
                    crossfadeRampJob?.cancel()
                    crossfadeRampJob = serviceScope.launch {
                        val totalMs = (cfSec * 1000L).coerceIn(500L, 4_000L)
                        val steps = 16
                        val stepDelay = (totalMs / steps).coerceAtLeast(30L)
                        for (i in 1..steps) {
                            if (!player.isPlaying) break
                            val frac = i.toFloat() / steps.toFloat()
                            player.volume = (0.08f + 0.92f * frac).coerceIn(0.08f, 1f)
                            delay(stepDelay)
                        }
                        if (sleepTimerJob?.isActive != true) player.volume = 1f
                    }
                }
                val dur = player.duration.takeIf { it > 0L } ?: (mediaItem?.mediaMetadata?.extras?.getLong("track_duration_ms", 0L) ?: 0L)
                val completedPrev = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                if (completedPrev) {
                    dispatchScrobble(scrobbleTracker.onTrackCompleted(willRepeatSameTrack = false))
                    dispatchAppStats(appStatsTracker.onTrackCompleted(willRepeatSameTrack = false))
                }
                val skippedPrev = scrobbleTracker.onTrackChanged(songId, dur, player.isPlaying)
                if (!completedPrev) dispatchScrobble(skippedPrev)
                if (songId > 0L) dispatchStartPlay(songId, (dur / 1_000L).coerceAtLeast(0L))

                val mTitle = mediaItem?.mediaMetadata?.title?.toString().orEmpty()
                val mArtist = mediaItem?.mediaMetadata?.artist?.toString().orEmpty()
                val mSource = classifyTrackSource(mediaItem)
                val skippedStats = appStatsTracker.onTrackChanged(mTitle, mArtist, mSource, player.isPlaying)
                if (!completedPrev) dispatchAppStats(skippedStats)
                refreshNotificationFavoriteButton()
                publishWidgetSnapshot(player)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    errorRetryCount = 0
                    consecutiveErrorSkips = 0
                    scrobbleTracker.updateDuration(player.duration.coerceAtLeast(0L))
                    if (player.isPlaying) {
                        scrobbleTracker.onIsPlayingChanged(true)
                        appStatsTracker.onIsPlayingChanged(true)
                    }
                    audioEffects.bindSession(player.audioSessionId)
                }
                if (playbackState == Player.STATE_ENDED) {
                    val repeatOne = player.repeatMode == Player.REPEAT_MODE_ONE
                    dispatchScrobble(scrobbleTracker.onTrackCompleted(willRepeatSameTrack = repeatOne))
                    dispatchAppStats(appStatsTracker.onTrackCompleted(willRepeatSameTrack = repeatOne))
                    if (sleepStopAtTrackEnd) {
                        sleepStopAtTrackEnd = false
                        PlaybackExtrasHost.updateSleepTimer(SleepTimerState())
                        player.pause()
                        publishWidgetSnapshot(player)
                        return
                    }
                    if (netEaseQueue.isNotEmpty()) {
                        when {
                            repeatOne -> {
                                startPlayReportedSongId = 0L
                                val repeatSongId = extractCloudSongId(player.currentMediaItem)
                                if (repeatSongId > 0L) dispatchStartPlay(repeatSongId, (player.duration / 1_000L).coerceAtLeast(0L))
                                player.seekTo(0L)
                                player.play()
                            }
                            player.shuffleModeEnabled || player.repeatMode == Player.REPEAT_MODE_ALL || netEaseIndex < netEaseQueue.lastIndex -> {
                                stepNetEase(1)
                            }
                            audioEffects.autoplaySimilar -> {
                                val seedId = netEaseQueue.getOrNull(netEaseIndex)?.id ?: 0L
                                serviceScope.launch {
                                    val existingIds = netEaseQueue.mapTo(HashSet()) { it.id }
                                    val recs = runCatching {
                                        if (seedId > 0L) netEaseRepository.fetchSimilarTracks(seedId) else emptyList()
                                    }.getOrDefault(emptyList()).ifEmpty {
                                        runCatching { netEaseRepository.fetchPersonalFmTracks() }.getOrDefault(emptyList())
                                    }.filter { it.id > 0L && it.id !in existingIds }
                                    if (recs.isNotEmpty() && netEaseQueue.isNotEmpty()) {
                                        val nextIdx = netEaseQueue.size
                                        netEaseQueue = netEaseQueue + recs
                                        netEaseIndex = nextIdx
                                        resolveAndPlayCurrent()
                                    }
                                }
                            }
                        }
                    } else if (externalQueue.isNotEmpty()) {
                        when {
                            repeatOne -> {
                                player.seekTo(0L)
                                player.play()
                            }
                            player.shuffleModeEnabled || player.repeatMode == Player.REPEAT_MODE_ALL || externalIndex < externalQueue.lastIndex -> {
                                stepExternal(1)
                            }
                        }
                    }
                }
            }
        })

        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands()
                if (netEaseQueue.size <= 1 && externalQueue.size <= 1) return base
                return base.buildUpon()
                    .addAll(
                        COMMAND_SEEK_TO_NEXT,
                        COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        COMMAND_SEEK_TO_PREVIOUS,
                        COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    )
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                if ((netEaseQueue.size > 1 || externalQueue.size > 1) && command in setOf(
                        COMMAND_SEEK_TO_NEXT,
                        COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        COMMAND_SEEK_TO_PREVIOUS,
                        COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    )
                ) return true
                return super.isCommandAvailable(command)
            }

            override fun hasNextMediaItem(): Boolean =
                if (netEaseQueue.size > 1 || externalQueue.size > 1) true else super.hasNextMediaItem()

            override fun hasPreviousMediaItem(): Boolean =
                if (netEaseQueue.size > 1 || externalQueue.size > 1) true else super.hasPreviousMediaItem()

            override fun seekToNext() {
                if (!stepNetEase(1) && !stepExternal(1)) super.seekToNext()
            }

            override fun seekToNextMediaItem() {
                if (!stepNetEase(1) && !stepExternal(1)) super.seekToNextMediaItem()
            }

            override fun seekToPrevious() {
                if (!stepNetEase(-1) && !stepExternal(-1)) super.seekToPrevious()
            }

            override fun seekToPreviousMediaItem() {
                if (!stepNetEase(-1) && !stepExternal(-1)) super.seekToPreviousMediaItem()
            }
        }

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val sessionCallback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val base = super.onConnect(session, controller)
                val sessionCommands = base.availableSessionCommands.buildUpon()
                    .add(COMMAND_TOGGLE_FAVORITE)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(base.availablePlayerCommands)
                    .setCustomLayout(listOf(buildFavoriteCommandButton(isCurrentTrackFavorited())))
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_TOGGLE_FAVORITE) {
                    toggleCurrentTrackFavorite()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }

            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val future = com.google.common.util.concurrent.SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                serviceScope.launch {
                    val resumed = runCatching { buildResumptionMediaItems() }.getOrNull()
                    if (resumed != null && resumed.mediaItems.isNotEmpty()) {
                        future.set(resumed)
                    } else {
                        future.setException(UnsupportedOperationException("No resumable media"))
                    }
                }
                return future
            }
        }
        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(sessionCallback)
            .setCustomLayout(listOf(buildFavoriteCommandButton(false)))
            .build()
        NetEasePlaybackHost.attach(this)
        ExternalPlaybackHost.attach(this)
        PlaybackExtrasHost.attach(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (intent?.getBooleanExtra(EXTRA_STARTED_AS_FGS, false) == true) {
            promoteLightweightForegroundIfNeeded()
        }
        when (action) {
            ACTION_WIDGET_TOGGLE -> {
                exoPlayer?.let { p ->
                    when {
                        p.isPlaying -> p.pause()
                        p.mediaItemCount > 0 -> p.play()
                        netEaseQueue.isNotEmpty() -> resolveAndPlayCurrent(seekToMs = restoredSnapshotPositionMs)
                        externalQueue.isNotEmpty() -> resolveAndPlayCurrentExternal()
                        else -> resumeFromSavedStore(p)
                    }
                    publishWidgetSnapshot(p)
                }
            }
            ACTION_WIDGET_NEXT -> {
                if (!stepNetEase(1) && !stepExternal(1)) {
                    exoPlayer?.seekToNextMediaItem()
                }
            }
            ACTION_WIDGET_PREV -> {
                if (!stepNetEase(-1) && !stepExternal(-1)) {
                    exoPlayer?.seekToPreviousMediaItem()
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun updateWearOngoingActivity(isPlaying: Boolean, title: String) {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) return
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val notifId = 41088
            if (!isPlaying) {
                nm.cancel(notifId)
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val channelId = "wear_ongoing_playback"
            if (nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(channelId, "手表正在播放", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                        enableVibration(false)
                        setSound(null, null)
                    },
                )
            }
            val launchIntent = Intent(this, com.cloudwrist.music.MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val touchPi = PendingIntent.getActivity(
                this,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val statusText = if (title.isNotBlank()) "正在播放 $title" else "云腕音乐正在播放"
            val builder = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(com.cloudwrist.music.R.mipmap.ic_launcher_round)
                .setContentTitle("云腕音乐")
                .setContentText(statusText)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(touchPi)
            val ongoingStatus = Status.Builder().addTemplate(statusText).build()
            OngoingActivity.Builder(applicationContext, notifId, builder)
                .setStaticIcon(com.cloudwrist.music.R.mipmap.ic_launcher_round)
                .setTouchIntent(touchPi)
                .setStatus(ongoingStatus)
                .build()
                .apply(applicationContext)
            nm.notify(notifId, builder.build())
        }
    }

    private fun publishWidgetSnapshot(player: ExoPlayer) {
        val item = player.currentMediaItem
        val title = item?.mediaMetadata?.title?.toString().orEmpty()
            .ifBlank { NetEasePlaybackHost.currentTrack.value?.title.orEmpty() }
            .ifBlank { "云腕音乐" }
        val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
            .ifBlank { NetEasePlaybackHost.currentTrack.value?.artist.orEmpty() }
            .ifBlank { "点击打开播放" }
        val isNetEase = item?.mediaId?.startsWith(PlayerUiState.NETEASE_MEDIA_PREFIX) == true || netEaseQueue.isNotEmpty()
        WidgetStateStore.saveAndNotify(this, title, artist, player.isPlaying, isNetEase)
        val mediaId = item?.mediaId.orEmpty()
        if (mediaId.isNotBlank() && title != "云腕音乐") {
            val neTrack = NetEasePlaybackHost.currentTrack.value
            PlaybackResumeStore.save(
                context = this,
                mediaId = mediaId,
                title = title,
                artist = artist,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                isNetEase = isNetEase,
                netEaseSongId = neTrack?.id ?: 0L,
                coverUrl = neTrack?.coverUrl.orEmpty(),
            )
        }
    }

    internal fun playNetEaseQueue(
        track: NetEaseTrack,
        queue: List<NetEaseTrack>,
        heartbeatMode: Boolean = false,
        personalFmMode: Boolean = false,
    ) {
        dispatchScrobble(scrobbleTracker.flush(completed = false))
        dispatchAppStats(appStatsTracker.flush())
        clearExternalQueue()
        heartbeatAppendJob?.cancel()
        heartbeatModeActive = heartbeatMode
        personalFmModeActive = personalFmMode
        NetEasePlaybackHost.updateHeartbeatActive(heartbeatMode)
        netEaseQueue = queue.ifEmpty { listOf(track) }
        netEaseIndex = netEaseQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
        resolveAndPlayCurrent()
        maybeAppendHeartbeatTracks()
    }

    internal fun clearNetEaseQueue() {
        dispatchScrobble(scrobbleTracker.flush(completed = false))
        dispatchAppStats(appStatsTracker.flush())
        resolveJob?.cancel()
        prefetchNextJob?.cancel()
        resolveJob = null
        heartbeatAppendJob?.cancel()
        heartbeatAppendJob = null
        heartbeatModeActive = false
        personalFmModeActive = false
        NetEasePlaybackHost.updateHeartbeatActive(false)
        netEaseQueue = emptyList()
        netEaseIndex = -1
        NetEasePlaybackHost.updateQueue(emptyList(), -1)
    }

    internal fun hasNetEaseQueue(): Boolean = netEaseQueue.isNotEmpty()

    internal fun stepNetEase(delta: Int): Boolean {
        if (netEaseQueue.isEmpty()) return false
        val player = exoPlayer ?: return false
        dispatchScrobble(scrobbleTracker.flush(completed = false))
        dispatchAppStats(appStatsTracker.flush())
        netEaseIndex = if (player.shuffleModeEnabled && netEaseQueue.size > 1) {
            netEaseQueue.indices.filter { it != netEaseIndex }.random()
        } else {
            val raw = netEaseIndex + delta
            when {
                raw in netEaseQueue.indices -> raw
                raw >= netEaseQueue.size -> 0
                else -> netEaseQueue.lastIndex
            }
        }
        NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
        resolveAndPlayCurrent()
        maybeAppendHeartbeatTracks()
        return true
    }

    internal fun jumpToNetEaseIndex(index: Int): Boolean {
        if (index !in netEaseQueue.indices) return false
        dispatchScrobble(scrobbleTracker.flush(completed = false))
        netEaseIndex = index
        NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
        resolveAndPlayCurrent()
        maybeAppendHeartbeatTracks()
        return true
    }

    internal fun removeNetEaseAt(index: Int): Boolean {
        if (index !in netEaseQueue.indices || netEaseQueue.size <= 1) return false
        val mutable = netEaseQueue.toMutableList()
        mutable.removeAt(index)
        netEaseQueue = mutable
        if (index < netEaseIndex) {
            netEaseIndex -= 1
        } else if (index == netEaseIndex) {
            netEaseIndex = netEaseIndex.coerceAtMost(netEaseQueue.lastIndex)
            resolveAndPlayCurrent()
        }
        NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
        return true
    }

    internal fun insertNetEaseNext(track: NetEaseTrack): Boolean {
        if (netEaseQueue.isEmpty()) {
            playNetEaseQueue(track, listOf(track), heartbeatMode = false)
            return true
        }
        val mutable = netEaseQueue.toMutableList()
        val insertAt = (netEaseIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, track)
        netEaseQueue = mutable
        NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
        return true
    }

    private fun maybeAppendHeartbeatTracks() {
        if ((!heartbeatModeActive && !personalFmModeActive) || netEaseQueue.isEmpty()) return
        if (netEaseIndex < netEaseQueue.size - 3) return
        if (heartbeatAppendJob?.isActive == true) return
        val isFm = personalFmModeActive
        val existingIds = netEaseQueue.mapTo(HashSet()) { it.id }
        heartbeatAppendJob = serviceScope.launch {
            if (isFm) {
                val fresh = runCatching {
                    netEaseRepository.fetchPersonalFmBatch(targetCount = 9, excludeIds = existingIds)
                }.getOrDefault(emptyList())
                if (!personalFmModeActive || fresh.isEmpty()) return@launch
                val currentIds = netEaseQueue.mapTo(HashSet()) { it.id }
                val deduped = fresh.filter { it.id !in currentIds }
                if (deduped.isNotEmpty()) {
                    netEaseQueue = netEaseQueue + deduped
                    NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
                }
            } else {
                // Pass seedSongId = null so repository rotates across fresh unvisited liked seeds
                val batch = runCatching {
                    netEaseRepository.fetchHeartbeatTracks(seedSongId = null, excludeIds = existingIds)
                }.getOrNull() ?: return@launch
                if (!heartbeatModeActive || batch.tracks.isEmpty()) return@launch
                val currentIds = netEaseQueue.mapTo(HashSet()) { it.id }
                val fresh = batch.tracks.filter { it.id !in currentIds }
                if (fresh.isNotEmpty()) {
                    netEaseQueue = netEaseQueue + fresh
                    NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
                }
            }
        }
    }

    internal fun startSleepTimerMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceIn(1, 240)
        sleepTimerJob?.cancel()
        sleepStopAtTrackEnd = false
        val totalMs = safeMinutes * 60_000L
        val endElapsed = SystemClock.elapsedRealtime() + totalMs
        PlaybackExtrasHost.updateSleepTimer(SleepTimerState(active = true, endOfTrack = false, remainingMs = totalMs))
        sleepTimerJob = serviceScope.launch {
            while (true) {
                val rem = (endElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                PlaybackExtrasHost.updateSleepTimer(SleepTimerState(active = true, endOfTrack = false, remainingMs = rem))
                if (rem <= 10_000L && rem > 0L) {
                    // Perceptual smooth 100ms fade-out ramp (100 steps, zero audible stair-stepping)
                    val linear = (rem.toFloat() / 10_000f).coerceIn(0f, 1f)
                    val perceptual = Math.pow(linear.toDouble(), 1.6).toFloat().coerceIn(0.01f, 1f)
                    exoPlayer?.volume = perceptual
                }
                if (rem <= 0L) {
                    exoPlayer?.let { p ->
                        p.pause()
                        p.volume = 1f
                        publishWidgetSnapshot(p)
                    }
                    PlaybackExtrasHost.updateSleepTimer(SleepTimerState())
                    break
                }
                delay(if (rem <= 10_500L) 100L else 1_000L)
            }
        }
    }

    internal fun startSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepStopAtTrackEnd = true
        exoPlayer?.volume = 1f
        PlaybackExtrasHost.updateSleepTimer(SleepTimerState(active = true, endOfTrack = true, remainingMs = 0L))
    }

    internal fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepStopAtTrackEnd = false
        exoPlayer?.volume = 1f
        PlaybackExtrasHost.updateSleepTimer(SleepTimerState())
    }

    internal fun moveNetEaseToNext(index: Int): Boolean {
        if (index !in netEaseQueue.indices || index == netEaseIndex || netEaseQueue.size <= 1) return false
        val mutable = netEaseQueue.toMutableList()
        val item = mutable.removeAt(index)
        val adjustedCurrent = if (index < netEaseIndex) netEaseIndex - 1 else netEaseIndex
        val insertAt = (adjustedCurrent + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, item)
        netEaseQueue = mutable
        netEaseIndex = adjustedCurrent
        NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
        return true
    }

    internal fun moveNetEaseItem(fromIndex: Int, toIndex: Int): Boolean {
        if (fromIndex !in netEaseQueue.indices || toIndex !in netEaseQueue.indices || fromIndex == toIndex) return false
        val mutable = netEaseQueue.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        netEaseIndex = when {
            netEaseIndex == fromIndex -> toIndex
            fromIndex < netEaseIndex && toIndex >= netEaseIndex -> netEaseIndex - 1
            fromIndex > netEaseIndex && toIndex <= netEaseIndex -> netEaseIndex + 1
            else -> netEaseIndex
        }
        netEaseQueue = mutable
        NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
        return true
    }

    internal fun clearActiveQueue() {
        clearNetEaseQueue()
        clearExternalQueue()
        exoPlayer?.let { p ->
            p.stop()
            p.clearMediaItems()
            publishWidgetSnapshot(p)
        }
    }

    internal fun applyLoudnessNorm(enabled: Boolean) {
        audioEffects.setLoudnessNorm(enabled)
        exoPlayer?.audioSessionId?.let { audioEffects.bindSession(it) }
    }

    internal fun applySpatialAudio(enabled: Boolean) {
        audioEffects.setSpatialAudio(enabled)
        exoPlayer?.audioSessionId?.let { audioEffects.bindSession(it) }
    }

    internal fun applySmoothFade(enabled: Boolean) {
        audioEffects.setSmoothFade(enabled)
    }

    internal fun applyCrossfadeSeconds(seconds: Int) {
        audioEffects.setCrossfadeSeconds(seconds)
        val player = exoPlayer ?: return
        if (seconds <= 0) {
            crossfadeMonitorJob?.cancel()
            crossfadeRampJob?.cancel()
            if (sleepTimerJob?.isActive != true) player.volume = 1f
        } else if (player.isPlaying) {
            startCrossfadeMonitorIfNeeded(player)
        }
    }

    private fun startCrossfadeMonitorIfNeeded(player: ExoPlayer) {
        crossfadeMonitorJob?.cancel()
        if (audioEffects.crossfadeSeconds <= 0) return
        crossfadeMonitorJob = serviceScope.launch {
            try {
                while (player.isPlaying && audioEffects.crossfadeSeconds > 0) {
                    val dur = player.duration
                    val pos = player.currentPosition
                    val cfMs = audioEffects.crossfadeSeconds * 1000L
                    if (dur > cfMs + 4_000L && pos > 0L && sleepTimerJob?.isActive != true && crossfadeRampJob?.isActive != true) {
                        val remaining = dur - pos
                        if (remaining in 120L..cfMs) {
                            val frac = (remaining.toFloat() / cfMs.toFloat()).coerceIn(0f, 1f)
                            player.volume = (0.08f + 0.92f * frac).coerceIn(0.08f, 1f)
                            delay(120L)
                            continue
                        } else if (player.volume < 0.99f && remaining > cfMs) {
                            player.volume = 1f
                        }
                    }
                    delay(450L)
                }
            } finally {
                if (sleepTimerJob?.isActive != true && crossfadeRampJob?.isActive != true && !player.isPlaying) {
                    player.volume = 1f
                }
            }
        }
    }

    internal fun applyCarLyricBroadcast(enabled: Boolean) {
        audioEffects.setCarLyricBroadcast(enabled)
        if (!enabled) {
            exoPlayer?.let { p ->
                val cur = p.currentMediaItem ?: return@let
                val idx = p.currentMediaItemIndex
                if (idx in 0 until p.mediaItemCount) {
                    // Restore original title if lyric was temporarily projected
                    val origTitle = netEaseQueue.getOrNull(netEaseIndex)?.title
                        ?: externalQueue.getOrNull(externalIndex)?.title
                        ?: cur.mediaMetadata.displayTitle?.toString()
                    if (!origTitle.isNullOrBlank() && origTitle != cur.mediaMetadata.title?.toString()) {
                        val restored = cur.buildUpon()
                            .setMediaMetadata(cur.mediaMetadata.buildUpon().setTitle(origTitle).build())
                            .build()
                        p.replaceMediaItem(idx, restored)
                    }
                }
            }
        }
    }

    internal fun pushAvrcpLyricMetadata(lyricLine: String) {
        if (!audioEffects.carLyricBroadcast) return
        val clean = lyricLine.trim().take(64)
        if (clean.isEmpty()) return
        val p = exoPlayer ?: return
        if (!p.isPlaying) return
        val idx = p.currentMediaItemIndex
        if (idx !in 0 until p.mediaItemCount) return
        val cur = p.getMediaItemAt(idx)
        if (cur.mediaMetadata.title?.toString() == clean) return
        val origDisplay = cur.mediaMetadata.displayTitle ?: cur.mediaMetadata.title
        val updatedMeta = cur.mediaMetadata.buildUpon()
            .setTitle(clean)
            .setDisplayTitle(origDisplay)
            .build()
        val updatedItem = cur.buildUpon().setMediaMetadata(updatedMeta).build()
        runCatching { p.replaceMediaItem(idx, updatedItem) }
    }

    internal fun applyEqPreset(preset: EqPreset) {
        audioEffects.setPreset(preset)
        exoPlayer?.audioSessionId?.let { audioEffects.bindSession(it) }
    }

    internal fun applyCustomEqBands(bands: List<Float>) {
        audioEffects.setCustomBands(bands)
        exoPlayer?.audioSessionId?.let { audioEffects.bindSession(it) }
    }

    internal fun applyCustomEq10Bands(bands: List<Float>) {
        audioEffects.setCustom10Bands(bands)
        exoPlayer?.audioSessionId?.let { audioEffects.bindSession(it) }
    }

    internal fun applyVocalAttenuation(level: Float) {
        audioEffects.setVocalAttenuation(level)
    }

    internal fun applyCrossfeedLevel(level: Float) {
        audioEffects.setCrossfeedLevel(level)
    }

    internal fun applyTubeWarmth(level: Float) {
        audioEffects.setTubeWarmth(level)
    }

    internal fun applyMonoDownmix(enabled: Boolean) {
        audioEffects.setMonoDownmix(enabled)
    }

    internal fun applyLrBalance(balance: Float) {
        audioEffects.setLrBalance(balance)
    }

    internal fun applySkipSilence(enabled: Boolean) {
        audioEffects.setSkipSilence(enabled)
        exoPlayer?.skipSilenceEnabled = enabled
    }

    internal fun applyPlaybackSpeed(speed: Float) {
        val safe = speed.coerceIn(0.5f, 2.0f)
        audioEffects.setSpeed(safe)
        exoPlayer?.setPlaybackSpeed(safe)
    }

    private fun extractReplayGainDb(metadata: androidx.media3.common.Metadata?): Float? {
        if (metadata == null) return null
        val rgRegex = Regex("""([+-]?\d+(?:\.\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
        val q78Regex = Regex("""value\s*=\s*([+-]?\d+)""", RegexOption.IGNORE_CASE)
        var albumFallback: Float? = null
        for (i in 0 until metadata.length()) {
            val raw = metadata.get(i).toString()
            val upper = raw.uppercase()
            val isTrack = "REPLAYGAIN_TRACK_GAIN" in upper || "R128_TRACK_GAIN" in upper
            val isAlbum = "REPLAYGAIN_ALBUM_GAIN" in upper || "R128_ALBUM_GAIN" in upper
            if (isTrack || isAlbum) {
                val parsed = rgRegex.find(raw)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                    ?.takeIf { it.isFinite() }
                    ?.coerceIn(-12f, 12f)
                    ?: if ("R128_" in upper) {
                        q78Regex.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                            ?.let { (it / 256f).coerceIn(-12f, 12f) }
                    } else null
                if (parsed != null) {
                    if (isTrack) return parsed
                    if (albumFallback == null) albumFallback = parsed
                }
            }
        }
        return albumFallback
    }

    private fun promoteLightweightForegroundIfNeeded() {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelId = "cloudwrist_playback_ctrl"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(channelId, "云腕音乐后台控制", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                    },
                )
            }
            val snap = WidgetStateStore.load(this)
            val openApp = PendingIntent.getActivity(
                this,
                41099,
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notif = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(com.cloudwrist.music.R.drawable.ic_widget_play)
                .setContentTitle(snap.title.ifBlank { "云腕音乐" })
                .setContentText(snap.artist.ifBlank { "正在恢复播放…" })
                .setContentIntent(openApp)
                .setOngoing(true)
                .setSilent(true)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(41099, notif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(41099, notif)
            }
        }
    }

    private suspend fun buildResumptionMediaItems(): MediaSession.MediaItemsWithStartPosition? {
        if (netEaseQueue.isNotEmpty()) {
            val track = netEaseQueue.getOrNull(netEaseIndex.coerceIn(0, netEaseQueue.lastIndex)) ?: return null
            val localFile = netEaseDownloadRepository.findDownloadedFile(track.id)
            val resolvedUri = localFile?.let { android.net.Uri.fromFile(it) }
                ?: netEaseRepository.resolveTrackUrl(track.id)?.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) }
                ?: return null
            val meta = androidx.media3.common.MediaMetadata.Builder()
                .setTitle(track.title)
                .setDisplayTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .apply {
                    if (track.coverUrl.isNotBlank()) setArtworkUri(android.net.Uri.parse(track.coverUrl))
                }
                .build()
            val item = MediaItem.Builder()
                .setMediaId("${PlayerUiState.NETEASE_MEDIA_PREFIX}${track.id}")
                .setUri(resolvedUri)
                .setMediaMetadata(meta)
                .build()
            return MediaSession.MediaItemsWithStartPosition(listOf(item), 0, restoredSnapshotPositionMs.coerceAtLeast(0L))
        }
        val saved = PlaybackResumeStore.load(this) ?: return null
        if (saved.isNetEase && saved.netEaseSongId > 0L) {
            val localFile = netEaseDownloadRepository.findDownloadedFile(saved.netEaseSongId)
            val resolvedUri = localFile?.let { android.net.Uri.fromFile(it) }
                ?: netEaseRepository.resolveTrackUrl(saved.netEaseSongId)?.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) }
                ?: return null
            val meta = androidx.media3.common.MediaMetadata.Builder()
                .setTitle(saved.title)
                .setDisplayTitle(saved.title)
                .setArtist(saved.artist)
                .apply {
                    if (saved.coverUrl.isNotBlank()) setArtworkUri(android.net.Uri.parse(saved.coverUrl))
                }
                .build()
            val item = MediaItem.Builder()
                .setMediaId(saved.mediaId)
                .setUri(resolvedUri)
                .setMediaMetadata(meta)
                .build()
            return MediaSession.MediaItemsWithStartPosition(listOf(item), 0, saved.positionMs.coerceAtLeast(0L))
        }
        if (saved.mediaId.startsWith("content://") || saved.mediaId.startsWith("file://")) {
            val meta = androidx.media3.common.MediaMetadata.Builder()
                .setTitle(saved.title)
                .setDisplayTitle(saved.title)
                .setArtist(saved.artist)
                .build()
            val item = MediaItem.Builder()
                .setMediaId(saved.mediaId)
                .setUri(android.net.Uri.parse(saved.mediaId))
                .setMediaMetadata(meta)
                .build()
            return MediaSession.MediaItemsWithStartPosition(listOf(item), 0, saved.positionMs.coerceAtLeast(0L))
        }
        return null
    }

    private fun resumeFromSavedStore(player: ExoPlayer) {
        serviceScope.launch {
            val resumed = runCatching { buildResumptionMediaItems() }.getOrNull() ?: return@launch
            if (resumed.mediaItems.isEmpty()) return@launch
            player.setMediaItems(resumed.mediaItems, resumed.startIndex, resumed.startPositionMs)
            player.prepare()
            player.play()
        }
    }

    private var restoredSnapshotPositionMs: Long = 0L

    internal fun applyBtAutoResume(enabled: Boolean) {
        audioEffects.setBtAutoResume(enabled)
    }

    internal fun applyAutoEqAutoMatch(enabled: Boolean) {
        audioEffects.setAutoEqAutoMatch(enabled)
    }

    internal fun applyAutoEqProfileId(profileId: String?) {
        audioEffects.setAutoEqProfileId(profileId)
    }

    internal fun applyDetectedBluetoothDevice(deviceName: String?) {
        audioEffects.setDetectedBluetoothDevice(deviceName)
    }

    internal fun applyBitPerfectHiRes(enabled: Boolean) {
        audioEffects.setBitPerfectHiRes(enabled)
    }

    internal fun applyAutoplaySimilar(enabled: Boolean) {
        audioEffects.setAutoplaySimilar(enabled)
    }

    internal fun handleEarbudWearChange(inEar: Boolean) {
        serviceScope.launch {
            val p = exoPlayer ?: return@launch
            if (!inEar) {
                if (p.isPlaying) {
                    pausedByWearDetection = true
                    pausedByWearAtMs = System.currentTimeMillis()
                    p.pause()
                }
            } else {
                val withinWindow = (System.currentTimeMillis() - pausedByWearAtMs) <= 10 * 60_000L
                if (pausedByWearDetection && withinWindow && !p.isPlaying && p.mediaItemCount > 0) {
                    pausedByWearDetection = false
                    p.play()
                }
            }
        }
    }

    private fun registerBtAutoResumeReceiver() {
        if (btReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) return
                val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE, android.bluetooth.BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE)
                }
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    val devName = runCatching { device?.name }.getOrNull()
                    if (!devName.isNullOrBlank()) {
                        PlaybackExtrasHost.onBluetoothDeviceChanged(devName)
                    }
                    if (audioEffects.btAutoResume) {
                        val p = exoPlayer ?: return
                        if (!p.isPlaying) {
                            when {
                                p.mediaItemCount > 0 -> p.play()
                                netEaseQueue.isNotEmpty() -> resolveAndPlayCurrent(seekToMs = restoredSnapshotPositionMs)
                                else -> resumeFromSavedStore(p)
                            }
                        }
                    }
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    PlaybackExtrasHost.onBluetoothDeviceChanged(null)
                }
            }
        }
        btReceiver = receiver
        runCatching {
            registerReceiver(receiver, IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED))
        }
    }

    private fun saveQueueSnapshot() {
        val queue = netEaseQueue
        if (queue.isEmpty()) return
        val idx = netEaseIndex.coerceIn(0, queue.lastIndex)
        val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val windowSize = 60
        val start = if (queue.size <= windowSize) 0 else (idx - 20).coerceIn(0, queue.size - windowSize)
        val end = (start + windowSize).coerceAtMost(queue.size)
        val snapshotTracks = queue.subList(start, end).toList()
        val relativeIdx = (idx - start).coerceIn(0, (snapshotTracks.size - 1).coerceAtLeast(0))
        scrobbleScope.launch {
            runCatching {
                val arr = JSONArray()
                for (t in snapshotTracks) {
                    arr.put(
                        JSONObject()
                            .put("id", t.id)
                            .put("title", t.title)
                            .put("artist", t.artist)
                            .put("album", t.album)
                            .put("durationMs", t.durationMs)
                            .put("coverUrl", t.coverUrl),
                    )
                }
                val root = JSONObject()
                    .put("index", relativeIdx)
                    .put("positionMs", pos)
                    .put("heartbeat", NetEasePlaybackHost.heartbeatActive.value)
                    .put("tracks", arr)
                File(filesDir, "playback_queue_snapshot.json").writeText(root.toString())
            }
        }
    }

    private fun restoreQueueSnapshotIfNeeded() {
        if (netEaseQueue.isNotEmpty()) return
        runCatching {
            val file = File(filesDir, "playback_queue_snapshot.json")
            if (!file.exists()) return
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("tracks") ?: return
            val restored = mutableListOf<NetEaseTrack>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                val title = o.optString("title")
                if (id <= 0L || title.isBlank()) continue
                restored += NetEaseTrack(
                    id = id,
                    title = title,
                    artist = o.optString("artist"),
                    album = o.optString("album"),
                    durationMs = o.optLong("durationMs", 0L),
                    coverUrl = o.optString("coverUrl"),
                )
            }
            if (restored.isNotEmpty()) {
                netEaseQueue = restored
                netEaseIndex = root.optInt("index", 0).coerceIn(0, restored.lastIndex)
                restoredSnapshotPositionMs = root.optLong("positionMs", 0L).coerceAtLeast(0L)
                val hb = root.optBoolean("heartbeat", false)
                NetEasePlaybackHost.updateQueue(netEaseQueue, netEaseIndex)
                NetEasePlaybackHost.updateCurrent(netEaseQueue[netEaseIndex])
                NetEasePlaybackHost.updateHeartbeatActive(hb)
            }
        }
    }

    private fun resolveAndPlayCurrent(
        seekToMs: Long = 0L,
        explicitQuality: NetEaseQuality? = null,
        bypassLocalFile: Boolean = false,
    ) {
        val player = exoPlayer ?: return
        val track = netEaseQueue.getOrNull(netEaseIndex) ?: return
        resolveJob?.cancel()
        prefetchNextJob?.cancel()
        NetEasePlaybackHost.updateError(null)
        NetEasePlaybackHost.updateCurrent(track)
        NetEasePlaybackHost.updateLoading(track)
        resolveJob = serviceScope.launch {
            netEaseDownloadRepository.reload()
            val localFile = if (bypassLocalFile) null else netEaseDownloadRepository.findDownloadedFile(track.id)
            var resolvedLevel = ""
            val playbackUri = if (localFile != null) {
                val extLower = localFile.extension.lowercase()
                NetEasePlaybackHost.updateAudioBadge(
                    when {
                        extLower == "flac" -> AudioQualityBadge.LOSSLESS
                        extLower == "eac3" || extLower == "ec3" -> AudioQualityBadge.DOLBY_ATMOS
                        else -> AudioQualityBadge.NONE
                    },
                )
                Uri.fromFile(localFile)
            } else {
                val requestedQuality = explicitQuality ?: netEaseRepository.quality.value
                val resolvedDirect = netEaseRepository.resolveTrackAudio(
                    songId = track.id,
                    preferred = requestedQuality,
                    expectedDurationMs = track.durationMs,
                    ignoreCellularDowngrade = explicitQuality != null,
                )
                val vkeysDolby = if (
                    requestedQuality == NetEaseQuality.DOLBY &&
                    (resolvedDirect == null || !resolvedDirect.isDolbyAtmos)
                ) {
                    runCatching { externalRepository.resolveDolbyNetEaseFallback(track.id) }
                        .getOrNull()
                        ?.takeIf { it.isDolbyAtmos && it.url.isNotBlank() }
                } else null

                if (vkeysDolby != null) {
                    resolvedLevel = "dolby"
                    audioEffects.setDolbyBypass(true)
                    NetEasePlaybackHost.updateAudioBadge(AudioQualityBadge.DOLBY_ATMOS)
                    Uri.parse(vkeysDolby.url)
                } else {
                    if (resolvedDirect == null || resolvedDirect.url.isBlank()) {
                        NetEasePlaybackHost.updateLoading(null)
                        NetEasePlaybackHost.updateError("「${track.title}」暂无可用音源（需 VIP 或受版权限制）")
                        return@launch
                    }
                    if (explicitQuality == NetEaseQuality.DOLBY && !resolvedDirect.isDolbyAtmos) {
                        android.widget.Toast.makeText(
                            applicationContext,
                            "当前账号暂无法获取该曲目杜比全景声（需黑胶 SVIP），已自动回退至可用最高音质",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                    resolvedLevel = resolvedDirect.level
                    NetEasePlaybackHost.updateAudioBadge(
                        when {
                            resolvedDirect.isDolbyAtmos -> AudioQualityBadge.DOLBY_ATMOS
                            NetEaseDirectRepository.isLosslessOrMasterLevel(resolvedDirect.level) -> AudioQualityBadge.LOSSLESS
                            resolvedDirect.level.equals("exhigh", true) -> AudioQualityBadge.EXHIGH
                            else -> AudioQualityBadge.STANDARD
                        },
                    )
                    Uri.parse(resolvedDirect.url)
                }
            }
            val metaExtras = android.os.Bundle().apply {
                putLong("cloud_id", track.id)
                putLong("track_duration_ms", track.durationMs.coerceAtLeast(0L))
                putBoolean("is_offline_download", localFile != null)
                if (resolvedLevel.isNotBlank()) {
                    putString("netease_level", resolvedLevel)
                }
            }
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .setExtras(metaExtras)
                .apply {
                    if (track.coverUrl.isNotBlank()) setArtworkUri(Uri.parse(track.coverUrl))
                }
                .build()
            val item = MediaItem.Builder()
                .setMediaId("${PlayerUiState.NETEASE_MEDIA_PREFIX}${track.id}")
                .setUri(playbackUri)
                .setMediaMetadata(metadata)
                .build()
            gaplessQueuedSongId = 0L
            gaplessQueuedIndex = -1
            player.setMediaItem(item)
            if (seekToMs > 0L) player.seekTo(seekToMs)
            NetEasePlaybackHost.updateLoading(null)
            player.prepare()
            player.play()
            saveQueueSnapshot()
            scheduleNextNetEasePrefetch(track.durationMs)
        }
    }

    private fun scheduleNextNetEasePrefetch(currentDurationMs: Long) {
        prefetchNextJob?.cancel()
        val nextIdx = when {
            netEaseIndex + 1 in netEaseQueue.indices -> netEaseIndex + 1
            netEaseQueue.size > 1 && exoPlayer?.repeatMode == Player.REPEAT_MODE_ALL -> 0
            else -> -1
        }
        val nextTrack = netEaseQueue.getOrNull(nextIdx) ?: return
        prefetchNextJob = serviceScope.launch {
            val waitMs = if (currentDurationMs > 25_000L) (currentDurationMs - 18_000L).coerceAtLeast(2_500L) else 2_000L
            delay(waitMs)
            val player = exoPlayer ?: return@launch
            val onWifi = MediaCacheManager.isOnWifi(applicationContext)
            val allowWifiPrefetch = MediaCacheManager.loadWifiAutoCache(applicationContext) && onWifi

            // 1. Resolve next track URI (local offline file first, then direct URL) for 0ms Gapless splice
            val localFile = netEaseDownloadRepository.findDownloadedFile(nextTrack.id)
            val nextUrl = if (localFile == null) {
                runCatching { netEaseRepository.resolveTrackUrl(nextTrack.id) }.getOrNull()
            } else null
            val nextUri = localFile?.let { Uri.fromFile(it) }
                ?: nextUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }

            // Pre-append to ExoPlayer's native playlist when playing sequentially for true 0ms gapless playback
            if (nextUri != null &&
                player.repeatMode != Player.REPEAT_MODE_ONE &&
                !player.shuffleModeEnabled &&
                player.currentMediaItemIndex == player.mediaItemCount - 1 &&
                gaplessQueuedSongId != nextTrack.id
            ) {
                val metaExtras = android.os.Bundle().apply {
                    putLong("cloud_id", nextTrack.id)
                    putLong("track_duration_ms", nextTrack.durationMs.coerceAtLeast(0L))
                    putBoolean("is_offline_download", localFile != null)
                }
                val nextMeta = MediaMetadata.Builder()
                    .setTitle(nextTrack.title)
                    .setDisplayTitle(nextTrack.title)
                    .setArtist(nextTrack.artist)
                    .setAlbumTitle(nextTrack.album)
                    .setExtras(metaExtras)
                    .apply {
                        if (nextTrack.coverUrl.isNotBlank()) setArtworkUri(Uri.parse(nextTrack.coverUrl))
                    }
                    .build()
                val nextItem = MediaItem.Builder()
                    .setMediaId("${PlayerUiState.NETEASE_MEDIA_PREFIX}${nextTrack.id}")
                    .setUri(nextUri)
                    .setMediaMetadata(nextMeta)
                    .build()
                gaplessQueuedSongId = nextTrack.id
                gaplessQueuedIndex = nextIdx
                player.addMediaItem(nextItem)
            }

            if (!allowWifiPrefetch) return@launch
            // 2. Pre-warm next track audio stream head on Wi-Fi
            if (localFile == null && !nextUrl.isNullOrBlank()) {
                runCatching { MediaCacheManager.prefetchStreamHead(applicationContext, nextUrl) }
            }
            // 3. Pre-warm next track lyrics & cover art into disk cache for zero-wait transition
            runCatching {
                com.cloudwrist.music.data.LyricsRepository(applicationContext).findLyrics(
                    title = nextTrack.title,
                    artist = nextTrack.artist,
                    durationMs = nextTrack.durationMs,
                    album = nextTrack.album,
                    cloudSongId = nextTrack.id,
                )
            }
            if (nextTrack.coverUrl.isNotBlank()) {
                runCatching {
                    com.cloudwrist.music.data.ArtworkRepository.load(
                        context = applicationContext,
                        trackUri = "${PlayerUiState.NETEASE_MEDIA_PREFIX}${nextTrack.id}",
                        albumUri = nextTrack.coverUrl,
                    )
                }
            }
        }
    }

    internal fun playExternalQueue(track: ExternalTrack, queue: List<ExternalTrack>) {
        clearNetEaseQueue()
        externalQueue = queue.ifEmpty { listOf(track) }
        externalIndex = externalQueue.indexOfFirst { it.id == track.id && it.source == track.source }.coerceAtLeast(0)
        resolveAndPlayCurrentExternal()
    }

    internal fun insertExternalNext(track: ExternalTrack): Boolean {
        if (externalQueue.isEmpty()) {
            playExternalQueue(track, listOf(track))
            return true
        }
        val mutable = externalQueue.toMutableList()
        val insertAt = (externalIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, track)
        externalQueue = mutable
        return true
    }

    internal fun clearExternalQueue() {
        dispatchAppStats(appStatsTracker.flush())
        if (externalQueue.isNotEmpty()) {
            resolveJob?.cancel()
        prefetchNextJob?.cancel()
            resolveJob = null
        }
        externalQueue = emptyList()
        externalIndex = -1
    }

    internal fun hasExternalQueue(): Boolean = externalQueue.isNotEmpty()

    internal fun getExternalQueueSnapshot(): Pair<List<ExternalTrack>, Int> = externalQueue to externalIndex

    internal fun jumpToExternalIndex(index: Int): Boolean {
        if (index !in externalQueue.indices) return false
        dispatchAppStats(appStatsTracker.flush())
        externalIndex = index
        resolveAndPlayCurrentExternal()
        return true
    }

    internal fun removeExternalAt(index: Int): Boolean {
        if (index !in externalQueue.indices || externalQueue.size <= 1) return false
        val mutable = externalQueue.toMutableList()
        mutable.removeAt(index)
        externalQueue = mutable
        if (index < externalIndex) {
            externalIndex -= 1
        } else if (index == externalIndex) {
            externalIndex = externalIndex.coerceAtMost(externalQueue.lastIndex)
            resolveAndPlayCurrentExternal()
        }
        return true
    }

    internal fun stepExternal(delta: Int): Boolean {
        if (externalQueue.isEmpty()) return false
        val player = exoPlayer ?: return false
        dispatchAppStats(appStatsTracker.flush())
        externalIndex = if (player.shuffleModeEnabled && externalQueue.size > 1) {
            externalQueue.indices.filter { it != externalIndex }.random()
        } else {
            val raw = externalIndex + delta
            when {
                raw in externalQueue.indices -> raw
                raw >= externalQueue.size -> 0
                else -> externalQueue.lastIndex
            }
        }
        resolveAndPlayCurrentExternal()
        return true
    }

    internal fun switchCurrentTrackQuality(quality: NetEaseQuality) {
        netEaseRepository.setQuality(quality)
        val resumePos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val currentNe = netEaseQueue.getOrNull(netEaseIndex)
        if (currentNe != null) {
            netEaseRepository.invalidateTrackUrl(currentNe.id)
            resolveAndPlayCurrent(
                seekToMs = resumePos,
                explicitQuality = quality,
                bypassLocalFile = true,
            )
            return
        }
        val currentExt = externalQueue.getOrNull(externalIndex)
        if (currentExt != null) {
            resolveAndPlayCurrentExternal(
                seekToMs = resumePos,
                explicitQuality = quality,
            )
        }
    }

    private fun resolveAndPlayCurrentExternal(
        seekToMs: Long = 0L,
        explicitQuality: NetEaseQuality? = null,
    ) {
        val player = exoPlayer ?: return
        val track = externalQueue.getOrNull(externalIndex) ?: return
        resolveJob?.cancel()
        prefetchNextJob?.cancel()
        ExternalPlaybackHost.updateError(null)
        ExternalPlaybackHost.updateCurrent(track)
        ExternalPlaybackHost.updateLoading(track)
        resolveJob = serviceScope.launch {
            val coverUrl = externalRepository.resolveCoverUrl(track)
            val resolvedTrack = if (coverUrl.isNotBlank()) track.copy(coverUrl = coverUrl) else track
            if (coverUrl.isNotBlank()) ExternalPlaybackHost.updateCurrent(resolvedTrack)
            val targetQuality = explicitQuality ?: netEaseRepository.effectiveQuality()
            val directNetEaseDolby = if (
                targetQuality == NetEaseQuality.DOLBY &&
                resolvedTrack.source == ExternalMusicSource.NETEASE
            ) {
                val sid = resolvedTrack.id.toLongOrNull() ?: 0L
                if (sid > 0L) {
                    runCatching { netEaseRepository.resolveTrackAudio(sid, NetEaseQuality.DOLBY, ignoreCellularDowngrade = explicitQuality != null) }
                        .getOrNull()
                        ?.takeIf { it.isDolbyAtmos && it.url.isNotBlank() }
                } else null
            } else null

            val directAuthenticated = when (resolvedTrack.source) {
                ExternalMusicSource.KUGOU -> runCatching {
                    kugouDirectRepository.resolveTrackAudio(resolvedTrack, targetQuality)
                }.getOrNull()
                ExternalMusicSource.QQ -> runCatching {
                    qqMusicDirectRepository.resolveTrackAudio(resolvedTrack, targetQuality)
                }.getOrNull()
                else -> null
            }
            val resolvedAudio = when {
                directNetEaseDolby != null -> ResolvedExternalAudio(
                    url = directNetEaseDolby.url,
                    qualityLabel = "杜比全景声",
                    isDolbyAtmos = true,
                    isLossless = false,
                )
                directAuthenticated != null && directAuthenticated.url.isNotBlank() -> directAuthenticated
                else -> externalRepository.resolveStreamAudio(resolvedTrack, targetQuality)
            }
            val streamUrl = resolvedAudio?.url
            if (streamUrl.isNullOrBlank()) {
                ExternalPlaybackHost.updateLoading(null)
                ExternalPlaybackHost.updateError("「${track.title}」在${track.source.label}暂无可用音源，可切换其他音源试试")
                return@launch
            }
            NetEasePlaybackHost.updateAudioBadge(
                when {
                    resolvedAudio.isDolbyAtmos -> AudioQualityBadge.DOLBY_ATMOS
                    resolvedAudio.isLossless -> AudioQualityBadge.LOSSLESS
                    targetQuality == NetEaseQuality.EXHIGH -> AudioQualityBadge.EXHIGH
                    else -> AudioQualityBadge.STANDARD
                },
            )
            val metadata = MediaMetadata.Builder()
                .setTitle(resolvedTrack.title)
                .setArtist(resolvedTrack.artist)
                .setAlbumTitle(resolvedTrack.album)
                .apply {
                    if (resolvedTrack.coverUrl.isNotBlank()) setArtworkUri(Uri.parse(resolvedTrack.coverUrl))
                }
                .build()
            val item = MediaItem.Builder()
                .setMediaId(resolvedTrack.mediaId)
                .setUri(Uri.parse(streamUrl))
                .setMediaMetadata(metadata)
                .build()
            player.setMediaItem(item)
            if (seekToMs > 0L) player.seekTo(seekToMs)
            ExternalPlaybackHost.updateLoading(null)
            player.prepare()
            player.play()
        }
    }

    private fun classifyTrackSource(item: MediaItem?): String {
        val id = item?.mediaId.orEmpty()
        return when {
            id.startsWith(PlayerUiState.NETEASE_MEDIA_PREFIX) -> "网易云音乐"
            id.startsWith(ExternalTrack.EXTERNAL_MEDIA_PREFIX) -> "全网聚合"
            (item?.mediaMetadata?.extras?.getLong("cloud_id", 0L) ?: 0L) > 0L -> "网易云离线"
            else -> "本地音乐"
        }
    }

    private fun dispatchAppStats(payload: AppStatsPayload?) {
        if (payload == null) return
        scrobbleScope.launch {
            runCatching {
                statsRepository.recordPlay(
                    title = payload.title,
                    artist = payload.artist,
                    source = payload.source,
                    playedSeconds = payload.playedSeconds,
                )
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun extractCloudSongId(item: MediaItem?): Long {
        if (item == null) return 0L
        val mediaId = item.mediaId
        if (mediaId.startsWith(PlayerUiState.NETEASE_MEDIA_PREFIX)) {
            mediaId.removePrefix(PlayerUiState.NETEASE_MEDIA_PREFIX).toLongOrNull()?.let {
                if (it > 0L) return it
            }
        }
        item.mediaMetadata.extras?.getLong("cloud_id", 0L)?.takeIf { it > 0L }?.let { return it }
        // Match downloaded NetEase tracks even when played from local/watch downloaded list
        val title = item.mediaMetadata.title?.toString()?.trim().orEmpty()
        val artist = item.mediaMetadata.artist?.toString()?.trim().orEmpty()
        if (title.isNotBlank()) {
            netEaseDownloadRepository.tracks.value.firstOrNull { dl ->
                dl.id > 0L && dl.title.equals(title, ignoreCase = true) &&
                    (artist.isBlank() || dl.artist.equals(artist, ignoreCase = true))
            }?.let { return it.id }
        }
        return 0L
    }

    private fun dispatchStartPlay(songId: Long, totalSeconds: Long = 0L) {
        if (songId <= 0L) return
        startPlayReportedSongId = 0L
        scrobbleScope.launch {
            runCatching {
                val ok = netEaseRepository.reportStartPlay(
                    songId = songId,
                    totalSeconds = totalSeconds,
                )
                if (ok) startPlayReportedSongId = songId
            }
        }
    }

    private fun dispatchScrobble(payload: ScrobblePayload?) {
        if (payload == null) return
        val needStartPlay = startPlayReportedSongId != payload.songId
        if (!needStartPlay) startPlayReportedSongId = 0L
        scrobbleScope.launch {
            val ok = runCatching {
                netEaseRepository.scrobbleTrack(
                    songId = payload.songId,
                    playedSeconds = payload.playedSeconds,
                    completed = payload.completed,
                    sendStartPlay = needStartPlay,
                    totalSeconds = payload.totalSeconds,
                )
            }.getOrDefault(false)
            if (ok) {
                flushPendingOfflineScrobbles()
            } else {
                enqueueOfflineScrobble(payload)
            }
        }
    }

    private val offlineScrobbleLock = Any()

    private fun enqueueOfflineScrobble(payload: ScrobblePayload) {
        synchronized(offlineScrobbleLock) {
            val prefs = getSharedPreferences("netease_offline_scrobbles", Context.MODE_PRIVATE)
            val arr = runCatching { org.json.JSONArray(prefs.getString("queue", "[]") ?: "[]") }.getOrElse { org.json.JSONArray() }
            arr.put(
                org.json.JSONObject()
                    .put("songId", payload.songId)
                    .put("playedSeconds", payload.playedSeconds)
                    .put("completed", payload.completed),
            )
            // Keep last 60 offline scrobbles
            val trimmed = org.json.JSONArray()
            val start = (arr.length() - 60).coerceAtLeast(0)
            for (i in start until arr.length()) trimmed.put(arr.get(i))
            prefs.edit().putString("queue", trimmed.toString()).apply()
        }
    }

    private suspend fun flushPendingOfflineScrobbles() {
        val snapshot = synchronized(offlineScrobbleLock) {
            val prefs = getSharedPreferences("netease_offline_scrobbles", Context.MODE_PRIVATE)
            val raw = prefs.getString("queue", null) ?: return
            val arr = runCatching { org.json.JSONArray(raw) }.getOrNull() ?: return
            if (arr.length() == 0) return
            prefs.edit().putString("queue", "[]").apply()
            arr
        }
        val failed = mutableListOf<org.json.JSONObject>()
        for (i in 0 until snapshot.length()) {
            val obj = snapshot.optJSONObject(i) ?: continue
            val sid = obj.optLong("songId", 0L)
            val sec = obj.optLong("playedSeconds", 0L)
            val comp = obj.optBoolean("completed", true)
            if (sid <= 0L || sec < 10L) continue
            val sent = runCatching {
                netEaseRepository.scrobbleTrack(songId = sid, playedSeconds = sec, completed = comp, sendStartPlay = true)
            }.getOrDefault(false)
            if (!sent) failed += obj
        }
        if (failed.isNotEmpty()) {
            synchronized(offlineScrobbleLock) {
                val prefs = getSharedPreferences("netease_offline_scrobbles", Context.MODE_PRIVATE)
                val cur = runCatching { org.json.JSONArray(prefs.getString("queue", "[]") ?: "[]") }.getOrElse { org.json.JSONArray() }
                val merged = org.json.JSONArray()
                for (f in failed) merged.put(f)
                for (i in 0 until cur.length()) merged.put(cur.get(i))
                val trimmed = org.json.JSONArray()
                val start = (merged.length() - 60).coerceAtLeast(0)
                for (i in start until merged.length()) trimmed.put(merged.get(i))
                prefs.edit().putString("queue", trimmed.toString()).apply()
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (exoPlayer?.isPlaying != true) {
            dispatchScrobble(scrobbleTracker.flush(completed = false))
            dispatchAppStats(appStatsTracker.flush())
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        updateWearOngoingActivity(isPlaying = false, title = "")
        exoPlayer?.let { p -> runCatching { publishWidgetSnapshot(p) } }
        saveQueueSnapshot()
        spatializerStateCleanup?.invoke()
        spatializerStateCleanup = null
        btReceiver?.let { runCatching { unregisterReceiver(it) } }
        btReceiver = null
        dispatchScrobble(scrobbleTracker.flush(completed = false))
        dispatchAppStats(appStatsTracker.flush())
        NetEasePlaybackHost.detach(this)
        ExternalPlaybackHost.detach(this)
        PlaybackExtrasHost.detach(this)
        sleepTimerJob?.cancel()
        crossfadeMonitorJob?.cancel()
        crossfadeRampJob?.cancel()
        heartbeatAppendJob?.cancel()
        resolveJob?.cancel()
        prefetchNextJob?.cancel()
        serviceScope.cancel()
        scrobbleScope.cancel()
        audioEffects.releaseEffects()
        mediaSession?.run {
            exoPlayer?.release()
            release()
        }
        exoPlayer = null
        mediaSession = null
        super.onDestroy()
    }

    private fun buildFavoriteCommandButton(favorited: Boolean): CommandButton =
        CommandButton.Builder(
            if (favorited) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
        )
            .setDisplayName(if (favorited) "取消喜欢" else "喜欢")
            .setSessionCommand(COMMAND_TOGGLE_FAVORITE)
            .build()

    private fun currentTrackFavoriteKey(): String? {
        val item = exoPlayer?.currentMediaItem ?: return null
        val mediaId = item.mediaId
        if (mediaId.startsWith(PlayerUiState.NETEASE_MEDIA_PREFIX)) {
            val id = mediaId.removePrefix(PlayerUiState.NETEASE_MEDIA_PREFIX).toLongOrNull()
            if (id != null && id > 0L) return UnifiedFavoriteTrack.keyForNetEase(id)
        }
        val extTrack = externalQueue.getOrNull(externalIndex)
        if (extTrack != null && mediaId == extTrack.mediaId) {
            return UnifiedFavoriteTrack.keyForExternal(extTrack.source, extTrack.id)
        }
        val uri = item.localConfiguration?.uri?.toString().orEmpty()
        return if (uri.isNotBlank()) UnifiedFavoriteTrack.keyForLocal(uri) else null
    }

    private fun isCurrentTrackFavorited(): Boolean {
        val key = currentTrackFavoriteKey() ?: return false
        return favoritesRepository.isFavorite(key)
    }

    private fun refreshNotificationFavoriteButton() {
        val session = mediaSession ?: return
        val fav = isCurrentTrackFavorited()
        runCatching { session.setCustomLayout(listOf(buildFavoriteCommandButton(fav))) }
    }

    private fun toggleCurrentTrackFavorite() {
        val item = exoPlayer?.currentMediaItem ?: return
        val neTrack = netEaseQueue.getOrNull(netEaseIndex)
        val extTrack = externalQueue.getOrNull(externalIndex)
        val cloudId = extractCloudSongId(item)
        val cleanTitle = item.mediaMetadata.displayTitle?.toString()?.takeIf { it.isNotBlank() }
            ?: item.mediaMetadata.title?.toString().orEmpty().ifBlank { "未知曲目" }
        val entry = when {
            neTrack != null && cloudId == neTrack.id -> UnifiedFavoriteTrack.fromNetEase(neTrack)
            extTrack != null && item.mediaId == extTrack.mediaId -> UnifiedFavoriteTrack.fromExternal(extTrack)
            cloudId > 0L -> UnifiedFavoriteTrack(
                key = UnifiedFavoriteTrack.keyForNetEase(cloudId),
                platform = FavoritePlatform.NETEASE,
                title = cleanTitle,
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
                netEaseId = cloudId,
            )
            else -> {
                val uri = item.localConfiguration?.uri?.toString().orEmpty()
                if (uri.isBlank()) return
                UnifiedFavoriteTrack(
                    key = UnifiedFavoriteTrack.keyForLocal(uri),
                    platform = FavoritePlatform.LOCAL,
                    title = cleanTitle,
                    artist = item.mediaMetadata.artist?.toString().orEmpty(),
                    album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
                    localContentUri = uri,
                )
            }
        }
        val added = favoritesRepository.toggle(entry)
        refreshNotificationFavoriteButton()
        if (cloudId > 0L) {
            scrobbleScope.launch {
                runCatching { netEaseRepository.toggleLikeSong(cloudId, like = added) }
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_FAVORITE = "com.cloudwrist.music.TOGGLE_FAVORITE"
        private val COMMAND_TOGGLE_FAVORITE = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)
        const val ACTION_WIDGET_TOGGLE = "com.cloudwrist.music.action.WIDGET_TOGGLE"
        const val ACTION_WIDGET_PREV = "com.cloudwrist.music.action.WIDGET_PREV"
        const val ACTION_WIDGET_NEXT = "com.cloudwrist.music.action.WIDGET_NEXT"
        private const val EXTRA_STARTED_AS_FGS = "started_as_fgs"

        fun dispatchControlAction(context: Context, action: String) {
            val app = context.applicationContext
            val intent = Intent(app, MusicService::class.java).setAction(action)
            runCatching {
                app.startService(intent)
            }.onFailure {
                // On Android 12+ cold-start from Widget/Tile/QS, startService throws BackgroundServiceStartNotAllowedException.
                // Promote via startForegroundService and immediately call startForeground() inside onStartCommand.
                runCatching {
                    intent.putExtra(EXTRA_STARTED_AS_FGS, true)
                    ContextCompat.startForegroundService(app, intent)
                }
            }
        }
    }
}


/**
 * Wear OS & mobile battery-saving Audio Offload preference.
 * When enabled (and DSP/Hi-Res bit-perfect is off), ExoPlayer delegates audio decoding
 * to the low-power hardware DSP to significantly extend watch battery life.
 */
object AudioOffloadPrefs {
    private const val PREF_NAME = "cloudwrist_audio_offload_prefs"
    private const val KEY_ENABLED = "audio_offload_enabled"

    fun isEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }
}
