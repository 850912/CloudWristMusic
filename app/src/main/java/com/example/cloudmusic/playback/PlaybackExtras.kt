package com.cloudwrist.music.playback

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.io.File
import java.io.FileOutputStream
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.cloudwrist.music.widget.CloudMusicTileService
import com.cloudwrist.music.widget.CloudMusicWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SleepTimerState(
    val active: Boolean = false,
    val endOfTrack: Boolean = false,
    val remainingMs: Long = 0L,
) {
    fun summaryLabel(): String = when {
        !active -> "未开启"
        endOfTrack -> "播完本首后停止"
        else -> {
            val totalSec = ((remainingMs + 999L) / 1_000L).coerceAtLeast(0L)
            val mins = totalSec / 60L
            val secs = totalSec % 60L
            "剩余 %02d:%02d".format(mins, secs)
        }
    }
}

enum class EqPreset(
    val label: String,
    val subtitle: String,
    val bandGainsDb: FloatArray,
    val bandGains10Db: FloatArray = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    val bassStrength: Short = 0,
    val makeupGainMb: Int = 0,
) {
    OFF("原声直出（关闭）", "不做任何音效染色，100% 还原歌曲原声", floatArrayOf(0f, 0f, 0f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    POP("流行", "人声清晰、节奏明快，适合大多数流行歌曲", floatArrayOf(1.0f, 0.5f, 1.5f, 1.8f, 1.2f), floatArrayOf(1.0f, 1.2f, 0.5f, 0.2f, 0.8f, 1.4f, 1.8f, 1.8f, 1.2f, 0.8f)),
    DJ_EDM("电音 / DJ", "强化低频弹性与节奏冲击，自带防爆音保护", floatArrayOf(3.0f, 1.0f, -0.5f, 1.5f, 2.0f), floatArrayOf(3.2f, 2.8f, 1.2f, -0.6f, -0.4f, 0.4f, 1.2f, 1.8f, 1.6f, 1.8f)),
    BASS("重低音", "扎实低频下潜，收紧中低频不轰头不破音", floatArrayOf(3.5f, 1.0f, 0.0f, 0.5f, 0.8f), floatArrayOf(4.0f, 3.5f, 1.8f, -0.6f, 0.0f, 0.2f, 0.5f, 0.6f, 0.6f, 0.8f)),
    VOCAL("人声增强", "突出中频人声密度与清晰度，减少背景浑浊", floatArrayOf(0.0f, -0.5f, 2.0f, 1.6f, 0.6f), floatArrayOf(0.0f, 0.0f, -0.4f, -0.8f, 1.4f, 2.2f, 2.0f, 1.2f, 0.4f, 0.6f)),
    ROCK("摇滚", "强化鼓点力量与电吉他张力", floatArrayOf(2.4f, 0.8f, -0.4f, 1.8f, 2.2f), floatArrayOf(2.8f, 2.2f, 1.2f, -0.4f, -0.4f, 0.4f, 1.4f, 2.2f, 1.8f, 1.8f)),
    ACOUSTIC("民谣 / 原声", "突出木吉他与原声乐器质感，自然耐听", floatArrayOf(0.8f, 1.0f, 1.0f, 1.4f, 1.6f), floatArrayOf(1.0f, 1.0f, 0.8f, 0.2f, 0.8f, 1.0f, 1.4f, 1.4f, 1.6f, 1.6f)),
    CLASSICAL("古典", "声场宽广自然，保留乐器细节与高频延伸", floatArrayOf(1.2f, 0.4f, 0.0f, 1.0f, 2.0f), floatArrayOf(1.5f, 1.2f, 0.4f, 0.0f, 0.0f, 0.4f, 0.8f, 1.2f, 1.8f, 2.0f)),
    HARMAN_BALANCED("哈曼均衡", "参考 Harman 目标曲线，三频均衡耐听", floatArrayOf(1.8f, 0.4f, 0.0f, 1.2f, 0.8f), floatArrayOf(2.2f, 1.8f, 0.4f, 0.0f, 0.0f, 0.4f, 1.2f, 1.2f, 0.8f, 0.8f)),
    NIGHT_SOFT("深夜柔和", "柔化高频刺激，适合低音量睡前聆听", floatArrayOf(0.8f, 0.8f, 0.0f, -1.5f, -2.5f), floatArrayOf(1.2f, 1.0f, 0.6f, 0.2f, 0.0f, -0.5f, -1.0f, -1.5f, -2.2f, -2.8f)),
    CUSTOM("自定义 10 段", "31Hz – 16kHz 十段标准均衡自由调节", floatArrayOf(0f, 0f, 0f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
}

data class QueueEntry(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String = "",
    val isCurrent: Boolean = false,
)

internal object PlaybackExtrasHost {
    private var service: MusicService? = null

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    private val _eqPreset = MutableStateFlow(EqPreset.OFF)
    val eqPreset: StateFlow<EqPreset> = _eqPreset.asStateFlow()

    private val _customEqBands = MutableStateFlow(listOf(2.0f, 1.0f, 1.0f, 1.5f, 2.5f))
    val customEqBands: StateFlow<List<Float>> = _customEqBands.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _btAutoResume = MutableStateFlow(false)
    val btAutoResume: StateFlow<Boolean> = _btAutoResume.asStateFlow()

    private val _loudnessNorm = MutableStateFlow(false)
    val loudnessNorm: StateFlow<Boolean> = _loudnessNorm.asStateFlow()

    private val _smoothFade = MutableStateFlow(true)
    val smoothFade: StateFlow<Boolean> = _smoothFade.asStateFlow()

    private val _carLyricBroadcast = MutableStateFlow(false)
    val carLyricBroadcast: StateFlow<Boolean> = _carLyricBroadcast.asStateFlow()

    private val _spatialAudio = MutableStateFlow(false)
    val spatialAudio: StateFlow<Boolean> = _spatialAudio.asStateFlow()

    private val _crossfadeSeconds = MutableStateFlow(0)
    val crossfadeSeconds: StateFlow<Int> = _crossfadeSeconds.asStateFlow()

    private val _customEq10Bands = MutableStateFlow(List(10) { 0f })
    val customEq10Bands: StateFlow<List<Float>> = _customEq10Bands.asStateFlow()

    private val _vocalAttenuation = MutableStateFlow(0f)
    val vocalAttenuation: StateFlow<Float> = _vocalAttenuation.asStateFlow()

    private val _crossfeedLevel = MutableStateFlow(0f)
    val crossfeedLevel: StateFlow<Float> = _crossfeedLevel.asStateFlow()

    private val _tubeWarmth = MutableStateFlow(0f)
    val tubeWarmth: StateFlow<Float> = _tubeWarmth.asStateFlow()

    private val _monoDownmix = MutableStateFlow(false)
    val monoDownmix: StateFlow<Boolean> = _monoDownmix.asStateFlow()

    private val _lrBalance = MutableStateFlow(0f)
    val lrBalance: StateFlow<Float> = _lrBalance.asStateFlow()

    private val _skipSilence = MutableStateFlow(false)
    val skipSilence: StateFlow<Boolean> = _skipSilence.asStateFlow()

    private val _audioPathInfo = MutableStateFlow("原声直出（无染色）")
    val audioPathInfo: StateFlow<String> = _audioPathInfo.asStateFlow()

    private val _detectedReplayGainDb = MutableStateFlow(0f)
    val detectedReplayGainDb: StateFlow<Float> = _detectedReplayGainDb.asStateFlow()

    fun clampCrossfadeSeconds(seconds: Int): Int = seconds.coerceIn(0, 5)

    fun attach(target: MusicService) {
        service = target
    }

    fun detach(target: MusicService) {
        if (service === target) service = null
    }

    fun setSleepTimerMinutes(minutes: Int) {
        service?.startSleepTimerMinutes(minutes)
    }

    fun extendSleepTimerMinutes(extraMinutes: Int) {
        val cur = _sleepTimer.value
        if (cur.active && !cur.endOfTrack) {
            val nextMins = ((cur.remainingMs + extraMinutes * 60_000L + 59_999L) / 60_000L).toInt().coerceIn(1, 240)
            service?.startSleepTimerMinutes(nextMins)
        } else {
            service?.startSleepTimerMinutes(extraMinutes)
        }
    }

    fun setSleepTimerEndOfTrack() {
        service?.startSleepTimerEndOfTrack()
    }

    fun cancelSleepTimer() {
        service?.cancelSleepTimer()
    }

    fun setEqPreset(preset: EqPreset) {
        _eqPreset.value = preset
        service?.applyEqPreset(preset)
    }

    fun setCustomEqBand(bandIndex: Int, gainDb: Float) {
        if (bandIndex !in 0..4) return
        val next = _customEqBands.value.toMutableList()
        next[bandIndex] = gainDb.coerceIn(-6.0f, 8.0f)
        _customEqBands.value = next
        _eqPreset.value = EqPreset.CUSTOM
        service?.applyCustomEqBands(next)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = clamped
        service?.applyPlaybackSpeed(clamped)
    }

    fun setBtAutoResume(enabled: Boolean) {
        _btAutoResume.value = enabled
        service?.applyBtAutoResume(enabled)
    }

    fun setLoudnessNorm(enabled: Boolean) {
        _loudnessNorm.value = enabled
        service?.applyLoudnessNorm(enabled)
    }

    fun setSmoothFade(enabled: Boolean) {
        _smoothFade.value = enabled
        service?.applySmoothFade(enabled)
    }

    fun setCarLyricBroadcast(enabled: Boolean) {
        _carLyricBroadcast.value = enabled
        service?.applyCarLyricBroadcast(enabled)
    }

    fun setSpatialAudio(enabled: Boolean) {
        _spatialAudio.value = enabled
        service?.applySpatialAudio(enabled)
    }

    fun setCrossfadeSeconds(seconds: Int) {
        val clamped = clampCrossfadeSeconds(seconds)
        _crossfadeSeconds.value = clamped
        service?.applyCrossfadeSeconds(clamped)
    }

    fun setCustomEq10Band(bandIndex: Int, gainDb: Float) {
        if (bandIndex !in 0..9) return
        val next = _customEq10Bands.value.toMutableList()
        next[bandIndex] = gainDb.coerceIn(-12.0f, 12.0f)
        _customEq10Bands.value = next
        _eqPreset.value = EqPreset.CUSTOM
        service?.applyCustomEq10Bands(next)
    }

    fun resetCustomEq10Bands() {
        val flat = List(10) { 0f }
        _customEq10Bands.value = flat
        service?.applyCustomEq10Bands(flat)
    }

    fun setVocalAttenuation(amount: Float) {
        val clamped = amount.coerceIn(0f, 1f)
        _vocalAttenuation.value = clamped
        MasterAudioDspProcessor.setVocalAttenuation(clamped)
    }

    fun setCrossfeedLevel(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        _crossfeedLevel.value = clamped
        service?.applyCrossfeedLevel(clamped)
    }

    fun setTubeWarmth(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        _tubeWarmth.value = clamped
        service?.applyTubeWarmth(clamped)
    }

    fun setMonoDownmix(enabled: Boolean) {
        _monoDownmix.value = enabled
        service?.applyMonoDownmix(enabled)
    }

    fun setLrBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f)
        _lrBalance.value = clamped
        service?.applyLrBalance(clamped)
    }

    fun setSkipSilence(enabled: Boolean) {
        _skipSilence.value = enabled
        service?.applySkipSilence(enabled)
    }

    private val _autoEqAutoMatch = MutableStateFlow(false)
    val autoEqAutoMatch: StateFlow<Boolean> = _autoEqAutoMatch.asStateFlow()

    private val _autoEqProfileId = MutableStateFlow<String?>(null)
    val autoEqProfileId: StateFlow<String?> = _autoEqProfileId.asStateFlow()

    private val _detectedBtDeviceName = MutableStateFlow<String?>(null)
    val detectedBtDeviceName: StateFlow<String?> = _detectedBtDeviceName.asStateFlow()

    private val _bitPerfectHiRes = MutableStateFlow(false)
    val bitPerfectHiRes: StateFlow<Boolean> = _bitPerfectHiRes.asStateFlow()

    private val _autoplaySimilar = MutableStateFlow(true)
    val autoplaySimilar: StateFlow<Boolean> = _autoplaySimilar.asStateFlow()

    fun setAutoEqAutoMatch(enabled: Boolean) {
        _autoEqAutoMatch.value = enabled
        service?.applyAutoEqAutoMatch(enabled)
    }

    fun setAutoEqProfileId(profileId: String?) {
        _autoEqProfileId.value = profileId
        service?.applyAutoEqProfileId(profileId)
    }

    fun onBluetoothDeviceChanged(deviceName: String?) {
        _detectedBtDeviceName.value = deviceName
        service?.applyDetectedBluetoothDevice(deviceName)
    }

    fun setBitPerfectHiRes(enabled: Boolean) {
        _bitPerfectHiRes.value = enabled
        service?.applyBitPerfectHiRes(enabled)
    }

    fun setAutoplaySimilar(enabled: Boolean) {
        _autoplaySimilar.value = enabled
        service?.applyAutoplaySimilar(enabled)
    }

    fun handleEarbudWearChange(inEar: Boolean) {
        service?.handleEarbudWearChange(inEar)
    }

    internal fun updateAudioPathInfo(summary: String) {
        _audioPathInfo.value = summary
    }

    fun updateAvrcpLyric(lyricLine: String) {
        if (_carLyricBroadcast.value) {
            service?.pushAvrcpLyricMetadata(lyricLine)
        }
    }

    fun moveNetEaseToNext(index: Int): Boolean = service?.moveNetEaseToNext(index) == true

    fun moveNetEaseItem(fromIndex: Int, toIndex: Int): Boolean = service?.moveNetEaseItem(fromIndex, toIndex) == true

    internal fun updateDetectedReplayGainDb(db: Float) {
        _detectedReplayGainDb.value = if (db.isFinite()) db.coerceIn(-12f, 12f) else 0f
    }

    fun clearActiveQueue() {
        service?.clearActiveQueue()
    }

    internal fun updateSleepTimer(state: SleepTimerState) {
        _sleepTimer.value = state
    }

    internal fun syncInitial(
        preset: EqPreset,
        speed: Float,
        customBands: List<Float>,
        btAutoResume: Boolean,
        loudnessNorm: Boolean = false,
        smoothFade: Boolean = true,
        carLyricBroadcast: Boolean = false,
        spatialAudio: Boolean = false,
        crossfadeSeconds: Int = 0,
        custom10Bands: List<Float> = List(10) { 0f },
        crossfeedLevel: Float = 0f,
        tubeWarmth: Float = 0f,
        monoDownmix: Boolean = false,
        lrBalance: Float = 0f,
        skipSilence: Boolean = false,
        autoEqAutoMatch: Boolean = false,
        autoEqProfileId: String? = null,
        bitPerfectHiRes: Boolean = false,
        autoplaySimilar: Boolean = true,
    ) {
        _eqPreset.value = preset
        _playbackSpeed.value = speed
        _customEqBands.value = customBands
        _customEq10Bands.value = custom10Bands
        _btAutoResume.value = btAutoResume
        _loudnessNorm.value = loudnessNorm
        _smoothFade.value = smoothFade
        _carLyricBroadcast.value = carLyricBroadcast
        _spatialAudio.value = spatialAudio
        _crossfadeSeconds.value = clampCrossfadeSeconds(crossfadeSeconds)
        _crossfeedLevel.value = crossfeedLevel.coerceIn(0f, 1f)
        _tubeWarmth.value = tubeWarmth.coerceIn(0f, 1f)
        _monoDownmix.value = monoDownmix
        _lrBalance.value = lrBalance.coerceIn(-1f, 1f)
        _skipSilence.value = skipSilence
        _autoEqAutoMatch.value = autoEqAutoMatch
        _autoEqProfileId.value = autoEqProfileId
        _bitPerfectHiRes.value = bitPerfectHiRes
        _autoplaySimilar.value = autoplaySimilar
    }
}

@Suppress("DEPRECATION")
internal class AudioEffectsManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("audio_effects", Context.MODE_PRIVATE)
    private val nativeEqEngine = NativeDynamicsEqEngine()
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var virtualizer: Virtualizer? = null
    private var boundSessionId: Int = 0
    private var broadcastedSystemSessionId: Int = 0
    private var trackReplayGainDb: Float = 0f

    private fun getSafeFloat(key: String, default: Float): Float {
        val raw = runCatching { prefs.all[key] }.getOrNull() ?: return default
        return when (raw) {
            is Float -> raw
            is Number -> raw.toFloat().also {
                runCatching { prefs.edit().putFloat(key, it).apply() }
            }
            is String -> raw.toFloatOrNull()?.also {
                runCatching { prefs.edit().putFloat(key, it).apply() }
            } ?: default
            else -> default
        }
    }

    private fun getSafeInt(key: String, default: Int): Int {
        val raw = runCatching { prefs.all[key] }.getOrNull() ?: return default
        return when (raw) {
            is Int -> raw
            is Number -> raw.toInt().also {
                runCatching { prefs.edit().putInt(key, it).apply() }
            }
            is String -> raw.toIntOrNull()?.also {
                runCatching { prefs.edit().putInt(key, it).apply() }
            } ?: default
            else -> default
        }
    }

    private fun getSafeBoolean(key: String, default: Boolean): Boolean {
        val raw = runCatching { prefs.all[key] }.getOrNull() ?: return default
        return when (raw) {
            is Boolean -> raw
            is String -> raw.toBooleanStrictOrNull()?.also {
                runCatching { prefs.edit().putBoolean(key, it).apply() }
            } ?: default
            else -> default
        }
    }

    var currentPreset: EqPreset = loadPreset()
        private set

    var currentSpeed: Float = getSafeFloat("playback_speed", 1.0f).coerceIn(0.5f, 2.0f)
        private set

    var btAutoResume: Boolean = getSafeBoolean("bt_auto_resume", false)
        private set

    var loudnessNorm: Boolean = getSafeBoolean("loudness_norm", false)
        private set

    var smoothFade: Boolean = getSafeBoolean("smooth_fade", true)
        private set

    var carLyricBroadcast: Boolean = getSafeBoolean("car_lyric_broadcast", false)
        private set

    var spatialAudio: Boolean = getSafeBoolean("spatial_audio", false)
        private set

    var crossfadeSeconds: Int = getSafeInt("crossfade_seconds", 0).coerceIn(0, 5)
        private set

    var crossfeedLevel: Float = getSafeFloat("crossfeed_level", 0f).coerceIn(0f, 1f)
        private set

    var tubeWarmth: Float = getSafeFloat("tube_warmth", 0f).coerceIn(0f, 1f)
        private set

    var monoDownmix: Boolean = getSafeBoolean("mono_downmix", false)
        private set

    var lrBalance: Float = getSafeFloat("lr_balance", 0f).coerceIn(-1f, 1f)
        private set

    var skipSilence: Boolean = getSafeBoolean("skip_silence", false)
        private set

    // Opt-in by default (v2) so connecting Bluetooth earbuds never silently alters bass without user consent
    var autoEqAutoMatch: Boolean = getSafeBoolean("autoeq_auto_match_v2", false)
        private set

    var manualAutoEqId: String? = prefs.getString("autoeq_profile_id", null)?.takeIf { it.isNotBlank() }
        private set

    var autoMatchedAutoEqId: String? = null
        private set

    var bitPerfectHiRes: Boolean = getSafeBoolean("bit_perfect_hires", false)
        private set

    var autoplaySimilar: Boolean = getSafeBoolean("autoplay_similar", true)
        private set

    fun activeAutoEqProfile(): AutoEqProfile? {
        val manual = AutoEqDatabase.findById(manualAutoEqId)
        if (manual != null) return manual
        if (autoEqAutoMatch) return AutoEqDatabase.findById(autoMatchedAutoEqId)
        return null
    }

    fun setAutoEqAutoMatch(enabled: Boolean) {
        autoEqAutoMatch = enabled
        prefs.edit().putBoolean("autoeq_auto_match_v2", enabled).apply()
        syncDspProcessor()
    }

    fun setAutoEqProfileId(profileId: String?) {
        manualAutoEqId = profileId?.takeIf { it.isNotBlank() }
        prefs.edit().putString("autoeq_profile_id", manualAutoEqId ?: "").apply()
        syncDspProcessor()
    }

    fun setDetectedBluetoothDevice(deviceName: String?) {
        autoMatchedAutoEqId = AutoEqDatabase.matchByDeviceName(deviceName)?.id
        if (autoEqAutoMatch) {
            syncDspProcessor()
        }
    }

    fun setBitPerfectHiRes(enabled: Boolean) {
        bitPerfectHiRes = enabled
        prefs.edit().putBoolean("bit_perfect_hires", enabled).apply()
        syncDspProcessor()
        syncSystemAudioEffectBroadcast(lastKnownSessionId)
    }

    fun setAutoplaySimilar(enabled: Boolean) {
        autoplaySimilar = enabled
        prefs.edit().putBoolean("autoplay_similar", enabled).apply()
    }

    fun setBtAutoResume(enabled: Boolean) {
        btAutoResume = enabled
        prefs.edit().putBoolean("bt_auto_resume", enabled).apply()
    }

    fun setLoudnessNorm(enabled: Boolean) {
        loudnessNorm = enabled
        prefs.edit().putBoolean("loudness_norm", enabled).apply()
        syncDspProcessor()
    }

    fun setTrackReplayGainDb(gainDb: Float) {
        trackReplayGainDb = gainDb.coerceIn(-12f, 12f)
        PlaybackExtrasHost.updateDetectedReplayGainDb(trackReplayGainDb)
        syncDspProcessor()
    }

    fun effectiveReplayGainDb(): Float = Companion.resolveEffectiveReplayGainDb(
        trackReplayGainDb = trackReplayGainDb,
        loudnessNorm = loudnessNorm,
        bypassDsp = dolbyBypassActive || bitPerfectHiRes,
    )

    fun setSmoothFade(enabled: Boolean) {
        smoothFade = enabled
        prefs.edit().putBoolean("smooth_fade", enabled).apply()
    }

    fun setCarLyricBroadcast(enabled: Boolean) {
        carLyricBroadcast = enabled
        prefs.edit().putBoolean("car_lyric_broadcast", enabled).apply()
    }

    fun setSpatialAudio(enabled: Boolean) {
        spatialAudio = enabled
        prefs.edit().putBoolean("spatial_audio", enabled).apply()
        syncDspProcessor()
    }

    fun setCrossfadeSeconds(seconds: Int) {
        crossfadeSeconds = seconds.coerceIn(0, 5)
        prefs.edit().putInt("crossfade_seconds", crossfadeSeconds).apply()
    }

    fun setCrossfeedLevel(level: Float) {
        crossfeedLevel = level.coerceIn(0f, 1f)
        prefs.edit().putFloat("crossfeed_level", crossfeedLevel).apply()
        syncDspProcessor()
    }

    fun setTubeWarmth(level: Float) {
        tubeWarmth = level.coerceIn(0f, 1f)
        prefs.edit().putFloat("tube_warmth", tubeWarmth).apply()
        syncDspProcessor()
    }

    fun setMonoDownmix(enabled: Boolean) {
        monoDownmix = enabled
        prefs.edit().putBoolean("mono_downmix", enabled).apply()
        syncDspProcessor()
    }

    fun setLrBalance(balance: Float) {
        lrBalance = balance.coerceIn(-1f, 1f)
        prefs.edit().putFloat("lr_balance", lrBalance).apply()
        syncDspProcessor()
    }

    fun setSkipSilence(enabled: Boolean) {
        skipSilence = enabled
        prefs.edit().putBoolean("skip_silence", enabled).apply()
    }

    var customBands: List<Float> = (0..4).map { idx ->
        val def = EqPreset.CUSTOM.bandGainsDb[idx]
        getSafeFloat("custom_band_$idx", def).coerceIn(-6.0f, 8.0f)
    }
        private set

    var custom10Bands: List<Float> = (0..9).map { idx ->
        getSafeFloat("custom10_band_$idx", 0f).coerceIn(-12.0f, 12.0f)
    }
        private set

    init {
        syncDspProcessor()
    }

    private fun syncDspProcessor() {
        val bypassDsp = dolbyBypassActive || bitPerfectHiRes
        val autoEq = activeAutoEqProfile()
        val baseGains = when {
            currentPreset == EqPreset.CUSTOM -> custom10Bands.toFloatArray()
            currentPreset != EqPreset.OFF -> currentPreset.bandGains10Db
            else -> FloatArray(10)
        }
        val combinedGains = FloatArray(10) { i ->
            val a = baseGains.getOrElse(i) { 0f }
            val b = autoEq?.gains10Db?.getOrElse(i) { 0f } ?: 0f
            (a + b).coerceIn(-12f, 12f)
        }
        val eqShouldEnable = !bypassDsp && (currentPreset != EqPreset.OFF || autoEq != null)
        val handledByNativeEq = if (nativeEqEngine.isReady) {
            nativeEqEngine.applyEq(enabled = eqShouldEnable, gainsDb = combinedGains)
        } else {
            false
        }
        MasterAudioDspProcessor.setDolbyBypass(bypassDsp)
        // Always keep naturalVoicing OFF so original audio plays 100% pure & uncolored
        MasterAudioDspProcessor.setNaturalVoicing(false)
        MasterAudioDspProcessor.setEq10Bands(
            enabled = eqShouldEnable && !handledByNativeEq,
            gainsDb = combinedGains,
        )
        MasterAudioDspProcessor.setLoudnessNormalization(!bypassDsp && loudnessNorm)
        MasterAudioDspProcessor.setReplayGainDb(effectiveReplayGainDb())
        MasterAudioDspProcessor.setSpatialSoundstage(!bypassDsp && spatialAudio)
        MasterAudioDspProcessor.setCrossfeedLevel(0f)
        MasterAudioDspProcessor.setTubeWarmth(0f)
        MasterAudioDspProcessor.setMonoDownmix(!bypassDsp && monoDownmix)
        MasterAudioDspProcessor.setLrBalance(if (bypassDsp) 0f else lrBalance)
        PlaybackExtrasHost.updateAudioPathInfo(
            when {
                bypassDsp -> "系统音频直通"
                eqShouldEnable && handledByNativeEq -> "Android 原生 DynamicsProcessing 10 段均衡 + 防爆音限幅"
                eqShouldEnable -> "内置 10 段均衡 + 自动前级防爆音限幅"
                else -> "原声直出（无染色）"
            },
        )
    }

    private fun syncSystemAudioEffectBroadcast(sessionId: Int) {
        val wantOpen = sessionId > 0 && !bitPerfectHiRes
        if (!wantOpen) {
            if (broadcastedSystemSessionId > 0) {
                val closingId = broadcastedSystemSessionId
                broadcastedSystemSessionId = 0
                runCatching {
                    appContext.sendBroadcast(
                        Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, closingId)
                            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
                            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                        },
                    )
                }
            }
            return
        }
        if (broadcastedSystemSessionId == sessionId) return
        if (broadcastedSystemSessionId > 0) {
            val prevId = broadcastedSystemSessionId
            broadcastedSystemSessionId = 0
            runCatching {
                appContext.sendBroadcast(
                    Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, prevId)
                        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
                        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                    },
                )
            }
        }
        broadcastedSystemSessionId = sessionId
        runCatching {
            appContext.sendBroadcast(
                Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                },
            )
        }
    }

    private fun loadPreset(): EqPreset = runCatching {
        EqPreset.valueOf(prefs.getString("eq_preset", EqPreset.OFF.name) ?: EqPreset.OFF.name)
    }.getOrDefault(EqPreset.OFF)

    private var dolbyBypassActive: Boolean = false
    private var lastKnownSessionId: Int = 0

    fun setDolbyBypass(bypass: Boolean) {
        if (dolbyBypassActive == bypass) return
        dolbyBypassActive = bypass
        syncDspProcessor()
        val savedSession = boundSessionId.takeIf { it > 0 } ?: lastKnownSessionId
        releaseLegacyJavaEffects()
        lastKnownSessionId = savedSession
    }

    fun bindSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        lastKnownSessionId = audioSessionId
        // In-app DSP runs in 64-bit MasterAudioDspProcessor (never attach legacy 16-bit Java Equalizer/BassBoost),
        // while standard ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION lets system Dolby Atmos / SoundAlive / Adapt Sound attach cleanly.
        releaseLegacyJavaEffects()
        boundSessionId = audioSessionId
        nativeEqEngine.attach(audioSessionId)
        syncDspProcessor()
        syncSystemAudioEffectBroadcast(audioSessionId)
    }

    fun setPreset(preset: EqPreset) {
        currentPreset = preset
        prefs.edit().putString("eq_preset", preset.name).apply()
        syncDspProcessor()
    }

    fun setCustomBands(bands: List<Float>) {
        val safe = (0..4).map { i -> bands.getOrElse(i) { 0f }.coerceIn(-6.0f, 8.0f) }
        customBands = safe
        // Map legacy 5-band adjustments cleanly onto the 10-band engine so both UIs stay synchronized
        val mapped10 = listOf(
            safe[0], safe[0],
            safe[1], safe[1],
            safe[2], safe[2],
            safe[3], safe[3],
            safe[4], safe[4],
        )
        custom10Bands = mapped10
        currentPreset = EqPreset.CUSTOM
        prefs.edit().apply {
            putString("eq_preset", EqPreset.CUSTOM.name)
            safe.forEachIndexed { idx, v -> putFloat("custom_band_$idx", v) }
            mapped10.forEachIndexed { idx, v -> putFloat("custom10_band_$idx", v) }
        }.apply()
        syncDspProcessor()
    }

    fun setCustom10Bands(bands: List<Float>) {
        val safe = (0..9).map { i -> bands.getOrElse(i) { 0f }.coerceIn(-12.0f, 12.0f) }
        custom10Bands = safe
        currentPreset = EqPreset.CUSTOM
        prefs.edit().apply {
            putString("eq_preset", EqPreset.CUSTOM.name)
            safe.forEachIndexed { idx, v -> putFloat("custom10_band_$idx", v) }
        }.apply()
        syncDspProcessor()
    }

    fun setVocalAttenuation(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        MasterAudioDspProcessor.setVocalAttenuation(clamped)
    }

    fun setSpeed(speed: Float) {
        currentSpeed = speed.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat("playback_speed", currentSpeed).apply()
    }

    private fun releaseLegacyJavaEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        virtualizer = null
    }

    fun releaseEffects() {
        nativeEqEngine.release()
        releaseLegacyJavaEffects()
        syncSystemAudioEffectBroadcast(0)
        boundSessionId = 0
        lastKnownSessionId = 0
    }

    companion object {
        /**
         * Only apply embedded negative ReplayGain / R128 track tags when Loudness Normalization is enabled;
         * otherwise preserve full 0 dBFS dynamic master loudness matching official NetEase Cloud Music.
         */
        internal fun resolveEffectiveReplayGainDb(
            trackReplayGainDb: Float,
            loudnessNorm: Boolean,
            bypassDsp: Boolean,
        ): Float = if (!bypassDsp && loudnessNorm) trackReplayGainDb.coerceIn(-12f, 12f) else 0f
    }
}

internal data class LastPlaybackResume(
    val mediaId: String,
    val title: String,
    val artist: String,
    val positionMs: Long,
    val isNetEase: Boolean,
    val netEaseSongId: Long = 0L,
    val coverUrl: String = "",
)

internal object PlaybackResumeStore {
    private const val PREFS = "cloudwrist_playback_resume"

    fun save(
        context: Context,
        mediaId: String,
        title: String,
        artist: String,
        positionMs: Long,
        isNetEase: Boolean,
        netEaseSongId: Long = 0L,
        coverUrl: String = "",
    ) {
        if (mediaId.isBlank() || title.isBlank()) return
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("media_id", mediaId)
            .putString("title", title)
            .putString("artist", artist)
            .putLong("position_ms", positionMs.coerceAtLeast(0L))
            .putBoolean("is_netease", isNetEase)
            .putLong("netease_song_id", netEaseSongId)
            .putString("cover_url", coverUrl)
            .putLong("saved_at", System.currentTimeMillis())
            .apply()
    }

    fun load(context: Context): LastPlaybackResume? {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mediaId = p.getString("media_id", null)?.takeIf { it.isNotBlank() } ?: return null
        val title = p.getString("title", null)?.takeIf { it.isNotBlank() } ?: return null
        return LastPlaybackResume(
            mediaId = mediaId,
            title = title,
            artist = p.getString("artist", "").orEmpty(),
            positionMs = p.getLong("position_ms", 0L).coerceAtLeast(0L),
            isNetEase = p.getBoolean("is_netease", false),
            netEaseSongId = p.getLong("netease_song_id", 0L),
            coverUrl = p.getString("cover_url", "").orEmpty(),
        )
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

internal data class WidgetPlaybackSnapshot(
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val isNetEase: Boolean,
    val bgTopColor: Int = AndroidColor.rgb(26, 26, 34),
    val bgBottomColor: Int = AndroidColor.rgb(16, 16, 22),
    val currentLyric: String = "",
)

internal object WidgetStateStore {
    private const val PREFS_NAME = "cloudwrist_widget_state"
    private const val COVER_FILE = "widget_cover.png"

    fun saveAndNotify(
        context: Context,
        title: String,
        artist: String,
        isPlaying: Boolean,
        isNetEase: Boolean,
    ) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("title", title.ifBlank { "云腕音乐" })
            .putString("artist", artist.ifBlank { "点击打开播放" })
            .putBoolean("playing", isPlaying)
            .putBoolean("netease", isNetEase)
            .apply()
        runCatching { CloudMusicWidgetProvider.requestUpdate(app) }
        runCatching { CloudMusicTileService.requestTileUpdate(app) }
        runCatching { com.cloudwrist.music.widget.CloudMusicQsTileService.requestListeningState(app) }
        runCatching { com.cloudwrist.music.widget.CloudMusicComplicationService.requestUpdate(app) }
    }

    fun saveCoverAndNotify(context: Context, cover: Bitmap?) {
        val app = context.applicationContext
        val file = File(app.cacheDir, COVER_FILE)
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (cover == null) {
            runCatching { if (file.exists()) file.delete() }
            prefs.edit()
                .putInt("bg_top", AndroidColor.rgb(26, 26, 34))
                .putInt("bg_bottom", AndroidColor.rgb(16, 16, 22))
                .apply()
        } else {
            runCatching {
                val softCover = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && cover.config == Bitmap.Config.HARDWARE) {
                    cover.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    cover
                }
                val thumb = Bitmap.createScaledBitmap(softCover, 160, 160, true)
                val rounded = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
                val tiny = Bitmap.createScaledBitmap(thumb, 8, 8, true)
                try {
                    val c = Canvas(rounded)
                    val path = Path().apply { addRoundRect(RectF(0f, 0f, 160f, 160f), 28f, 28f, Path.Direction.CW) }
                    c.clipPath(path)
                    c.drawBitmap(thumb, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    val tmpFile = File(app.cacheDir, "$COVER_FILE.tmp")
                    FileOutputStream(tmpFile).use { out -> rounded.compress(Bitmap.CompressFormat.PNG, 92, out) }
                    if (!tmpFile.renameTo(file)) {
                        tmpFile.copyTo(file, overwrite = true)
                        tmpFile.delete()
                    }

                    // Extract soft dark tinted gradient from cover
                    var r = 0L; var g = 0L; var b = 0L; var n = 0L
                    for (y in 0 until tiny.height) {
                        for (x in 0 until tiny.width) {
                            val px = tiny.getPixel(x, y)
                            r += AndroidColor.red(px); g += AndroidColor.green(px); b += AndroidColor.blue(px); n++
                        }
                    }
                    val hsv = FloatArray(3)
                    AndroidColor.RGBToHSV((r / n.coerceAtLeast(1L)).toInt(), (g / n.coerceAtLeast(1L)).toInt(), (b / n.coerceAtLeast(1L)).toInt(), hsv)
                    val (top, bottom) = if (hsv[1] < 0.14f) {
                        AndroidColor.rgb(34, 40, 51) to AndroidColor.rgb(18, 21, 28)
                    } else {
                        AndroidColor.HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceIn(0.28f, 0.64f), 0.30f)) to
                            AndroidColor.HSVToColor(floatArrayOf((hsv[0] + 20f) % 360f, hsv[1].coerceIn(0.20f, 0.52f), 0.13f))
                    }
                    prefs.edit().putInt("bg_top", top).putInt("bg_bottom", bottom).apply()
                } finally {
                    if (tiny !== thumb && !tiny.isRecycled) tiny.recycle()
                    if (!rounded.isRecycled) rounded.recycle()
                    if (thumb !== softCover && !thumb.isRecycled) thumb.recycle()
                    if (softCover !== cover && !softCover.isRecycled) softCover.recycle()
                }
            }
        }
        runCatching { CloudMusicWidgetProvider.requestUpdate(app) }
    }

    fun loadCoverBitmap(context: Context): Bitmap? {
        val file = File(context.applicationContext.cacheDir, COVER_FILE)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    @Volatile private var lastSavedLyric: String = ""

    fun saveCurrentLyricAndNotify(context: Context, lyricLine: String) {
        val clean = lyricLine.trim().take(80)
        if (clean == lastSavedLyric) return
        lastSavedLyric = clean
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("current_lyric", clean)
            .apply()
        runCatching { CloudMusicWidgetProvider.requestUpdate(app) }
    }

    fun load(context: Context): WidgetPlaybackSnapshot {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetPlaybackSnapshot(
            title = prefs.getString("title", "云腕音乐").orEmpty().ifBlank { "云腕音乐" },
            artist = prefs.getString("artist", "云起指尖，声落腕间").orEmpty().ifBlank { "云起指尖，声落腕间" },
            isPlaying = prefs.getBoolean("playing", false),
            isNetEase = prefs.getBoolean("netease", false),
            bgTopColor = prefs.getInt("bg_top", AndroidColor.rgb(26, 26, 34)),
            bgBottomColor = prefs.getInt("bg_bottom", AndroidColor.rgb(16, 16, 22)),
            currentLyric = prefs.getString("current_lyric", "").orEmpty(),
        )
    }
}
