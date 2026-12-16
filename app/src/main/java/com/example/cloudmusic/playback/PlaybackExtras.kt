package com.cloudwrist.music.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.io.File
import java.io.FileOutputStream
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.cloudwrist.music.widget.CloudMusicComplicationService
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
    val bassStrength: Short = 0,
    val makeupGainMb: Int = 0,
) {
    OFF("原声直出", "保持原始母带输出，不做染色", floatArrayOf(0f, 0f, 0f, 0f, 0f), 0, 0),
    HARMAN_BALANCED("哈曼均衡（推荐）", "参考 Harman Target，低频紧实、人声自然、久听不累", floatArrayOf(2.0f, 0.5f, 0.0f, 1.5f, 1.0f), 0, 0),
    POP("流行清亮", "突出节奏层次与人声清晰度，高频顺滑不刺耳", floatArrayOf(1.0f, 0.5f, 1.5f, 2.0f, 1.5f), 0, 0),
    VOCAL("纯净人声", "轻收低频淤积，提升中频人声质感与通透度", floatArrayOf(-1.0f, 0.5f, 2.5f, 2.0f, 0.5f), 0, 0),
    BASS("澎湃低音", "下潜饱满有弹性，不轰头不遮盖人声", floatArrayOf(3.5f, 2.0f, -0.5f, 0.5f, 1.0f), 0, 0),
    ACOUSTIC("原声民谣 / 现场", "温暖木吉他与弦乐质感，自然空气感", floatArrayOf(1.0f, 1.5f, 1.0f, 1.5f, 2.0f), 0, 0),
    ROCK("摇滚现场", "强化鼓点冲击与电吉他高频张力", floatArrayOf(2.5f, 1.0f, -0.5f, 2.0f, 2.5f), 0, 0),
    CLASSICAL("古典厅堂", "宽广声场与细腻高频延伸", floatArrayOf(1.5f, 0.5f, 0.0f, 1.0f, 2.5f), 0, 0),
    NIGHT_SOFT("深夜舒缓", "柔化高频刺激，适合低音量睡前聆听", floatArrayOf(1.0f, 1.0f, 0.0f, -1.5f, -2.5f), 0, 0),
    CUSTOM("自定义 5 段", "60Hz / 230Hz / 910Hz / 3.6kHz / 14kHz 精细调节", floatArrayOf(0f, 0f, 0f, 0f, 0f), 0, 0),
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

    fun updateAvrcpLyric(lyricLine: String) {
        if (_carLyricBroadcast.value) {
            service?.pushAvrcpLyricMetadata(lyricLine)
        }
    }

    fun moveNetEaseToNext(index: Int): Boolean = service?.moveNetEaseToNext(index) == true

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
    ) {
        _eqPreset.value = preset
        _playbackSpeed.value = speed
        _customEqBands.value = customBands
        _btAutoResume.value = btAutoResume
        _loudnessNorm.value = loudnessNorm
        _smoothFade.value = smoothFade
        _carLyricBroadcast.value = carLyricBroadcast
        _spatialAudio.value = spatialAudio
        _crossfadeSeconds.value = clampCrossfadeSeconds(crossfadeSeconds)
    }
}

internal class AudioEffectsManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("audio_effects", Context.MODE_PRIVATE)
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var virtualizer: Virtualizer? = null
    private var boundSessionId: Int = 0

    var currentPreset: EqPreset = loadPreset()
        private set

    var currentSpeed: Float = prefs.getFloat("playback_speed", 1.0f).coerceIn(0.5f, 2.0f)
        private set

    var btAutoResume: Boolean = prefs.getBoolean("bt_auto_resume", false)
        private set

    var loudnessNorm: Boolean = prefs.getBoolean("loudness_norm", false)
        private set

    var smoothFade: Boolean = prefs.getBoolean("smooth_fade", true)
        private set

    var carLyricBroadcast: Boolean = prefs.getBoolean("car_lyric_broadcast", false)
        private set

    var spatialAudio: Boolean = prefs.getBoolean("spatial_audio", false)
        private set

    var crossfadeSeconds: Int = prefs.getInt("crossfade_seconds", 0).coerceIn(0, 5)
        private set

    fun setBtAutoResume(enabled: Boolean) {
        btAutoResume = enabled
        prefs.edit().putBoolean("bt_auto_resume", enabled).apply()
    }

    fun setLoudnessNorm(enabled: Boolean) {
        loudnessNorm = enabled
        prefs.edit().putBoolean("loudness_norm", enabled).apply()
        applyLoudnessInternal()
    }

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
        applySpatialAudioInternal()
    }

    fun setCrossfadeSeconds(seconds: Int) {
        crossfadeSeconds = seconds.coerceIn(0, 5)
        prefs.edit().putInt("crossfade_seconds", crossfadeSeconds).apply()
    }

    var customBands: List<Float> = (0..4).map { idx ->
        val def = EqPreset.CUSTOM.bandGainsDb[idx]
        prefs.getFloat("custom_band_$idx", def).coerceIn(-6.0f, 8.0f)
    }
        private set

    private fun loadPreset(): EqPreset = runCatching {
        EqPreset.valueOf(prefs.getString("eq_preset", EqPreset.OFF.name) ?: EqPreset.OFF.name)
    }.getOrDefault(EqPreset.OFF)

    fun bindSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == boundSessionId) return
        releaseEffects()
        boundSessionId = audioSessionId
        runCatching {
            equalizer = Equalizer(0, audioSessionId)
        }
        runCatching {
            bassBoost = BassBoost(0, audioSessionId)
        }
        runCatching {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId)
        }
        runCatching {
            virtualizer = Virtualizer(0, audioSessionId)
        }
        applyPresetInternal(currentPreset)
    }

    fun setPreset(preset: EqPreset) {
        currentPreset = preset
        prefs.edit().putString("eq_preset", preset.name).apply()
        applyPresetInternal(preset)
    }

    fun setCustomBands(bands: List<Float>) {
        val safe = (0..4).map { i -> bands.getOrElse(i) { 0f }.coerceIn(-6.0f, 8.0f) }
        customBands = safe
        currentPreset = EqPreset.CUSTOM
        prefs.edit().apply {
            putString("eq_preset", EqPreset.CUSTOM.name)
            safe.forEachIndexed { idx, v -> putFloat("custom_band_$idx", v) }
        }.apply()
        applyPresetInternal(EqPreset.CUSTOM)
    }

    fun setSpeed(speed: Float) {
        currentSpeed = speed.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat("playback_speed", currentSpeed).apply()
    }

    private fun applyPresetInternal(preset: EqPreset) {
        runCatching {
            val eq = equalizer ?: return@runCatching
            if (preset == EqPreset.OFF) {
                eq.enabled = false
            } else {
                eq.enabled = true
                val bands = eq.numberOfBands.toInt().coerceAtLeast(1)
                val range = eq.bandLevelRange
                val minLevel = range.getOrNull(0)?.toInt() ?: -1500
                val maxLevel = range.getOrNull(1)?.toInt() ?: 1500
                val curve = if (preset == EqPreset.CUSTOM) customBands.toFloatArray() else preset.bandGainsDb
                for (b in 0 until bands) {
                    val normPos = if (bands == 1) 0f else b.toFloat() / (bands - 1).toFloat()
                    val curveIdx = (normPos * (curve.size - 1)).toInt().coerceIn(0, curve.lastIndex)
                    val mb = (curve[curveIdx] * 100f).toInt().coerceIn(minLevel, maxLevel).toShort()
                    eq.setBandLevel(b.toShort(), mb)
                }
            }
        }
        runCatching {
            val bb = bassBoost ?: return@runCatching
            if (preset == EqPreset.OFF || preset.bassStrength <= 0) {
                bb.enabled = false
            } else {
                bb.enabled = true
                if (bb.strengthSupported) {
                    bb.setStrength(preset.bassStrength.coerceIn(0, 1000))
                }
            }
        }
        applyLoudnessInternal()
        applySpatialAudioInternal()
    }

    private fun applyLoudnessInternal() {
        runCatching {
            val le = loudnessEnhancer ?: return@runCatching
            if (loudnessNorm) {
                // Gentle +2.2 dB dynamic loudness normalization without clipping
                le.setTargetGain(220)
                le.enabled = true
            } else {
                le.enabled = false
            }
        }
    }

    private fun applySpatialAudioInternal() {
        runCatching {
            val v = virtualizer ?: return@runCatching
            if (spatialAudio) {
                if (v.strengthSupported) {
                    v.setStrength(750.toShort())
                }
                v.enabled = true
            } else {
                v.enabled = false
            }
        }
    }

    fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        virtualizer = null
        boundSessionId = 0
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
)

internal object WidgetStateStore {
    private const val PREFS_NAME = "cloudwrist_widget_state"
    private const val COVER_FILE = "widget_cover.png"
    private const val WATCHFACE_BG_FILE = "watchface_backdrop.png"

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
        runCatching { CloudMusicComplicationService.requestUpdate(app) }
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
                val thumb = Bitmap.createScaledBitmap(cover, 160, 160, true)
                val rounded = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
                val c = Canvas(rounded)
                val path = Path().apply { addRoundRect(RectF(0f, 0f, 160f, 160f), 28f, 28f, Path.Direction.CW) }
                c.clipPath(path)
                c.drawBitmap(thumb, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                FileOutputStream(file).use { out -> rounded.compress(Bitmap.CompressFormat.PNG, 92, out) }

                // Extract soft dark tinted gradient from cover
                val tiny = Bitmap.createScaledBitmap(thumb, 8, 8, true)
                var r = 0L; var g = 0L; var b = 0L; var n = 0L
                for (y in 0 until tiny.height) {
                    for (x in 0 until tiny.width) {
                        val px = tiny.getPixel(x, y)
                        r += AndroidColor.red(px); g += AndroidColor.green(px); b += AndroidColor.blue(px); n++
                    }
                }
                val hsv = FloatArray(3)
                AndroidColor.RGBToHSV((r / n).toInt(), (g / n).toInt(), (b / n).toInt(), hsv)
                val top = AndroidColor.HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceIn(0.30f, 0.68f), 0.34f))
                val bottom = AndroidColor.HSVToColor(floatArrayOf((hsv[0] + 20f) % 360f, hsv[1].coerceIn(0.22f, 0.55f), 0.14f))
                prefs.edit().putInt("bg_top", top).putInt("bg_bottom", bottom).apply()

                // Also pre-render a 450x450 watchface backdrop (COVER_BLUR or FLUID) for Wear OS 5/6 WFF complication
                renderWatchFaceBackdropFile(app, cover, top, bottom)
            }
        }
        if (cover == null) {
            runCatching {
                val bgFile = File(app.cacheDir, WATCHFACE_BG_FILE)
                if (bgFile.exists()) bgFile.delete()
            }
        }
        runCatching { CloudMusicWidgetProvider.requestUpdate(app) }
        runCatching { CloudMusicComplicationService.requestUpdate(app) }
    }

    fun renderWatchFaceBackdropFile(
        context: Context,
        cover: Bitmap?,
        topColor: Int = AndroidColor.rgb(36, 48, 82),
        bottomColor: Int = AndroidColor.rgb(12, 16, 28),
    ) {
        val app = context.applicationContext
        val style = app.getSharedPreferences("watch_cloud_music", Context.MODE_PRIVATE)
            .getString("watch_face_style", "COVER_BLUR") ?: "COVER_BLUR"
        // Keep Wear OS Complication PHOTO_IMAGE compact (240x240 RGB_565 ~= 115 KB)
        // so Binder IPC to the WFF watch face on Galaxy Watch 7 never drops frames.
        val size = 240
        val sizeF = size.toFloat()
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val c = Canvas(out)
        if (style == "COVER_BLUR" && cover != null) {
            // Fast multi-pass downsample + bilinear upsample gives creamy Gaussian-like blur on Wear OS
            val small = Bitmap.createScaledBitmap(cover, 24, 24, true)
            val mid = Bitmap.createScaledBitmap(small, 72, 72, true)
            val blurred = Bitmap.createScaledBitmap(mid, size, size, true)
            c.drawBitmap(blurred, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, sizeF,
                    intArrayOf(
                        AndroidColor.argb(115, 0, 0, 0),
                        AndroidColor.argb(85, 0, 0, 0),
                        AndroidColor.argb(195, 0, 0, 0),
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            c.drawRect(0f, 0f, sizeF, sizeF, scrim)
        } else {
            // Monet Fluid Gradient Mesh matching in-app Fluid backdrop
            c.drawColor(AndroidColor.rgb(7, 9, 15))
            val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    59f, 61f, 170f,
                    intArrayOf(AndroidColor.argb(215, AndroidColor.red(topColor), AndroidColor.green(topColor), AndroidColor.blue(topColor)), AndroidColor.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            c.drawCircle(59f, 61f, 170f, p1)
            val p2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    186f, 176f, 180f,
                    intArrayOf(AndroidColor.argb(200, (AndroidColor.red(bottomColor) + 32).coerceAtMost(255), (AndroidColor.green(bottomColor) + 32).coerceAtMost(255), (AndroidColor.blue(bottomColor) + 48).coerceAtMost(255)), AndroidColor.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            c.drawCircle(186f, 176f, 180f, p2)
            val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, sizeF,
                    intArrayOf(AndroidColor.argb(40, 0, 0, 0), AndroidColor.argb(150, 0, 0, 0)),
                    null,
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            c.drawRect(0f, 0f, sizeF, sizeF, scrim)
        }
        val file = File(app.cacheDir, WATCHFACE_BG_FILE)
        runCatching {
            FileOutputStream(file).use { fos -> out.compress(Bitmap.CompressFormat.JPEG, 82, fos) }
        }
    }

    fun loadWatchFaceBackdrop(context: Context): Bitmap {
        val app = context.applicationContext
        val file = File(app.cacheDir, WATCHFACE_BG_FILE)
        if (file.exists()) {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()?.let { return it }
        }
        // Fallback default deep-indigo fluid mesh (240x240 RGB_565 for safe Binder IPC)
        val fallback = Bitmap.createBitmap(240, 240, Bitmap.Config.RGB_565)
        val c = Canvas(fallback)
        c.drawColor(AndroidColor.rgb(8, 11, 20))
        val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                64f, 64f, 170f,
                intArrayOf(AndroidColor.argb(200, 62, 86, 152), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        c.drawCircle(64f, 64f, 170f, p1)
        val p2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                180f, 176f, 170f,
                intArrayOf(AndroidColor.argb(180, 96, 54, 134), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        c.drawCircle(180f, 176f, 170f, p2)
        return fallback
    }

    fun loadCoverBitmap(context: Context): Bitmap? {
        val file = File(context.applicationContext.cacheDir, COVER_FILE)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    fun load(context: Context): WidgetPlaybackSnapshot {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetPlaybackSnapshot(
            title = prefs.getString("title", "云腕音乐").orEmpty().ifBlank { "云腕音乐" },
            artist = prefs.getString("artist", "本地与网易云直连").orEmpty().ifBlank { "本地与网易云直连" },
            isPlaying = prefs.getBoolean("playing", false),
            isNetEase = prefs.getBoolean("netease", false),
            bgTopColor = prefs.getInt("bg_top", AndroidColor.rgb(26, 26, 34)),
            bgBottomColor = prefs.getInt("bg_bottom", AndroidColor.rgb(16, 16, 22)),
        )
    }
}
