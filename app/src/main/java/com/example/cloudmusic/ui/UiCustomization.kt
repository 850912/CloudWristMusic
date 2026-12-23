package com.cloudwrist.music.ui

import android.content.SharedPreferences
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontWeight
import androidx.wear.compose.material3.MotionScheme
import com.cloudwrist.music.data.NetEaseQuality

internal enum class LyricAnimationStyle(
    val title: String,
    val subtitle: String,
    val dragDp: Float,
    val staggerMs: Long,
    val damping: Float,
    val stiffness: Float,
    val scrollDamping: Float,
    val scrollStiffness: Float,
    val exitFadeMs: Int,
    val sungFadeMs: Int,
    val enterXDriftDp: Float = 0f,
) {
    APPLE_SPRING(
        title = "Apple Music 弹簧瀑布",
        subtitle = "AMLL 过阻尼丝滑错峰拖动，支持自定义速度与错峰（推荐）",
        dragDp = 38f,
        staggerMs = 46L,
        damping = 1.04f,
        stiffness = 108f,
        scrollDamping = 1.04f,
        scrollStiffness = 115f,
        exitFadeMs = 520,
        sungFadeMs = 460,
    ),
    BETTER_WAVE(
        title = "波浪浮起 · BetterLyrics",
        subtitle = "舒缓波浪错峰与轻柔侧向聚焦，余光柔和退场",
        dragDp = 30f,
        staggerMs = 48L,
        damping = 1.04f,
        stiffness = 82f,
        scrollDamping = 1.04f,
        scrollStiffness = 86f,
        exitFadeMs = 580,
        sungFadeMs = 540,
        enterXDriftDp = 8f,
    ),
    CASCADE_ELASTIC(
        title = "果冻阶梯 · 柔弹瀑布",
        subtitle = "舒缓大幅度阶梯拖拽与温润果冻回弹",
        dragDp = 48f,
        staggerMs = 72L,
        damping = 0.78f,
        stiffness = 66f,
        scrollDamping = 0.96f,
        scrollStiffness = 80f,
        exitFadeMs = 600,
        sungFadeMs = 540,
    ),
    CINEMATIC_FLOAT(
        title = "电影浮现 · 柔缓漂浮",
        subtitle = "低刚度慢速漂浮与超长余辉，快节奏自适应跟手",
        dragDp = 28f,
        staggerMs = 38L,
        damping = 1.14f,
        stiffness = 56f,
        scrollDamping = 1.12f,
        scrollStiffness = 60f,
        exitFadeMs = 780,
        sungFadeMs = 720,
    ),
    MINIMAL_GLIDE(
        title = "极简平顺",
        subtitle = "经典同步滚动，无错峰延迟，平顺淡出",
        dragDp = 0f,
        staggerMs = 0L,
        damping = 1.0f,
        stiffness = 140f,
        scrollDamping = 1.0f,
        scrollStiffness = 135f,
        exitFadeMs = 460,
        sungFadeMs = 420,
    ),
}

internal enum class AnimationMode(val title: String) {
    EXPRESSIVE("灵动"), SOFT("柔和"), OFF("关闭")
}

internal enum class PowerSavingMode(val title: String) {
    SYSTEM("跟随系统"), ON("始终开启"), OFF("关闭");

    fun isEnabled(systemEnabled: Boolean): Boolean = when (this) {
        SYSTEM -> systemEnabled
        ON -> true
        OFF -> false
    }
}

internal enum class DockStyle(val title: String, val subtitle: String) {
    LIQUID_GLASS("液态玻璃", "光学折射与高光边缘，仅用于底部 Dock 栏"),
    SOLID_M3E("纯色胶囊", "Material 3 Expressive，最低功耗"),
}

internal enum class WatchInputMode(val title: String) {
    STANDARD("通用 Wear OS"), XIAOMI_WATCH5("小米 Watch 5");

    val rotaryStepDp get() = if (this == XIAOMI_WATCH5) 32f else 24f
    val maxSteps get() = if (this == XIAOMI_WATCH5) 1 else 4
}

internal enum class RotaryAction(val title: String) { VOLUME("调节音量"), PROGRESS("调节进度 (5秒)"), FINE_SEEK("快进微调 (2秒)") }

internal enum class UiFontWeight(val title: String, val weightValue: Int) {
    LIGHT("纤细", 300),
    NORMAL("标准", 400),
    MEDIUM("适中", 500),
    SEMI_BOLD("偏粗", 600),
    BOLD("粗体", 700),
    EXTRA_BOLD("特粗", 800);

    fun toFontWeight(): FontWeight = FontWeight(weightValue)
    fun shiftWeight(base: FontWeight?): FontWeight {
        val b = base?.weight ?: 400
        val delta = weightValue - 400
        return FontWeight((b + delta).coerceIn(200, 900))
    }
}

@androidx.compose.runtime.Immutable
internal data class UiCustomization(
    val animationMode: AnimationMode = AnimationMode.EXPRESSIVE,
    val lyricAnimationStyle: LyricAnimationStyle = LyricAnimationStyle.APPLE_SPRING,
    val lyricSpringSpeed: Int = 100,
    val lyricStaggerScale: Int = 100,
    val lyricSpacing: Int = 10,
    val lyricLetterSpacing: Int = 0,
    val backgroundStrength: Int = 60,
    val showTranslation: Boolean = true,
    val showRomanization: Boolean = true,
    val wordHighlight: Boolean = true,
    val preferWordSyncedLyrics: Boolean = true,
    val edgeFade: Boolean = true,
    val fluidDrift: Boolean = true,
    val keepLyricsScreenOn: Boolean = true,
    val powerSavingMode: PowerSavingMode = PowerSavingMode.SYSTEM,
    val coverDuration: Int = 220,
    val fadeDuration: Int = 140,
    val progressDuration: Int = 360,
    val pressShrink: Int = 6,
    val slideDistance: Int = 20,
    val fluidPeriod: Int = 18,
    val fluidAmplitude: Int = 5,
    val watchInputMode: WatchInputMode = WatchInputMode.STANDARD,
    val rotaryAction: RotaryAction = RotaryAction.VOLUME,
    val dockStyle: DockStyle = DockStyle.LIQUID_GLASS,
    val dockOpacity: Int = 18,
    val useSystemFont: Boolean = false,
    val globalFontWeight: UiFontWeight = UiFontWeight.MEDIUM,
    val lyricFontWeight: UiFontWeight = UiFontWeight.EXTRA_BOLD,
    val downloadQuality: NetEaseQuality = NetEaseQuality.EXHIGH,
    val watchAodEnabled: Boolean = true,
    val watchAodBurnInProtection: Boolean = true,
    val watchAodBlindGestures: Boolean = true,
) {
    val animationsEnabled get() = animationMode != AnimationMode.OFF
    fun duration(value: Int) = if (animationsEnabled) value else 0
    fun pressedScale(weight: Float = 1f) = 1f - pressShrink / 100f * weight

    fun applyPreset(mode: AnimationMode): UiCustomization = when (mode) {
        AnimationMode.EXPRESSIVE -> copy(
            animationMode = AnimationMode.EXPRESSIVE,
            coverDuration = 200,
            fadeDuration = 130,
            progressDuration = 320,
            pressShrink = 6,
            slideDistance = 18,
        )
        AnimationMode.SOFT -> copy(
            animationMode = AnimationMode.SOFT,
            coverDuration = 260,
            fadeDuration = 170,
            progressDuration = 400,
            pressShrink = 4,
            slideDistance = 12,
        )
        AnimationMode.OFF -> copy(animationMode = AnimationMode.OFF)
    }

    fun save(preferences: SharedPreferences) {
        preferences.edit()
            .putString("animation_mode", animationMode.name)
            .putString("lyric_animation_style", lyricAnimationStyle.name)
            .putInt("lyric_spring_speed", lyricSpringSpeed)
            .putInt("lyric_stagger_scale", lyricStaggerScale)
            .putInt("lyric_spacing", lyricSpacing)
            .putInt("lyric_letter_spacing", lyricLetterSpacing)
            .putInt("background_strength", backgroundStrength)
            .putBoolean("show_translation", showTranslation)
            .putBoolean("show_romanization", showRomanization)
            .putBoolean("word_highlight", wordHighlight)
            .putBoolean("prefer_word_synced_lyrics", preferWordSyncedLyrics)
            .putBoolean("lyric_edge_fade", edgeFade)
            .putBoolean("fluid_drift_v2", fluidDrift)
            .putBoolean("keep_lyrics_screen_on", keepLyricsScreenOn)
            .putString("power_saving_mode", powerSavingMode.name)
            .putInt("cover_duration", coverDuration)
            .putInt("fade_duration", fadeDuration)
            .putInt("progress_duration", progressDuration)
            .putInt("press_shrink", pressShrink)
            .putInt("slide_distance", slideDistance)
            .putInt("fluid_period", fluidPeriod)
            .putInt("fluid_amplitude", fluidAmplitude)
            .putString("watch_input_mode", watchInputMode.name)
            .putString("rotary_action", rotaryAction.name)
            .putString("dock_style", dockStyle.name)
            .putInt("dock_opacity", dockOpacity)
            .putBoolean("use_system_font", useSystemFont)
            .putString("global_font_weight", globalFontWeight.name)
            .putString("lyric_font_weight", lyricFontWeight.name)
            .putString("download_quality", downloadQuality.name)
            .putBoolean("watch_aod_enabled", watchAodEnabled)
            .putBoolean("watch_aod_burn_in_protection", watchAodBurnInProtection)
            .putBoolean("watch_aod_blind_gestures", watchAodBlindGestures)
            .apply()
    }

    companion object {
        fun load(preferences: SharedPreferences) = UiCustomization(
            animationMode = runCatching {
                AnimationMode.valueOf(preferences.getString("animation_mode", AnimationMode.EXPRESSIVE.name)!!)
            }.getOrDefault(AnimationMode.EXPRESSIVE),
            lyricAnimationStyle = runCatching {
                LyricAnimationStyle.valueOf(preferences.getString("lyric_animation_style", LyricAnimationStyle.APPLE_SPRING.name)!!)
            }.getOrDefault(LyricAnimationStyle.APPLE_SPRING),
            lyricSpringSpeed = preferences.getInt("lyric_spring_speed", 100).coerceIn(50, 220),
            lyricStaggerScale = preferences.getInt("lyric_stagger_scale", 100).coerceIn(0, 200),
            lyricSpacing = preferences.getInt("lyric_spacing", 10).coerceIn(0, 24),
            lyricLetterSpacing = preferences.getInt("lyric_letter_spacing", 0).coerceIn(-5, 20),
            backgroundStrength = preferences.getInt("background_strength", 60).coerceIn(0, 100),
            showTranslation = preferences.getBoolean("show_translation", true),
            showRomanization = preferences.getBoolean("show_romanization", true),
            wordHighlight = preferences.getBoolean("word_highlight", true),
            preferWordSyncedLyrics = preferences.getBoolean("prefer_word_synced_lyrics", true),
            edgeFade = preferences.getBoolean("lyric_edge_fade", true),
            fluidDrift = preferences.getBoolean("fluid_drift_v2", true),
            keepLyricsScreenOn = preferences.getBoolean("keep_lyrics_screen_on", true),
            powerSavingMode = runCatching {
                PowerSavingMode.valueOf(preferences.getString("power_saving_mode", "SYSTEM")!!)
            }.getOrDefault(PowerSavingMode.SYSTEM),
            coverDuration = preferences.getInt("cover_duration", 220).coerceIn(0, 800),
            fadeDuration = preferences.getInt("fade_duration", 140).coerceIn(0, 600),
            progressDuration = preferences.getInt("progress_duration", 360).coerceIn(0, 800),
            pressShrink = preferences.getInt("press_shrink", 6).coerceIn(0, 12),
            slideDistance = preferences.getInt("slide_distance", 20).coerceIn(0, 40),
            fluidPeriod = preferences.getInt("fluid_period", 18).coerceIn(8, 60),
            fluidAmplitude = preferences.getInt("fluid_amplitude", 5).coerceIn(0, 10),
            watchInputMode = runCatching {
                WatchInputMode.valueOf(preferences.getString("watch_input_mode", "STANDARD")!!)
            }.getOrDefault(WatchInputMode.STANDARD),
            rotaryAction = runCatching {
                RotaryAction.valueOf(preferences.getString("rotary_action", "VOLUME")!!)
            }.getOrDefault(RotaryAction.VOLUME),
            dockStyle = runCatching {
                DockStyle.valueOf(preferences.getString("dock_style", DockStyle.LIQUID_GLASS.name)!!)
            }.getOrDefault(DockStyle.LIQUID_GLASS),
            dockOpacity = preferences.getInt("dock_opacity", 18).coerceIn(0, 100),
            useSystemFont = preferences.getBoolean("use_system_font", false),
            globalFontWeight = runCatching {
                UiFontWeight.valueOf(preferences.getString("global_font_weight", UiFontWeight.MEDIUM.name)!!)
            }.getOrDefault(UiFontWeight.MEDIUM),
            lyricFontWeight = runCatching {
                UiFontWeight.valueOf(preferences.getString("lyric_font_weight", UiFontWeight.EXTRA_BOLD.name)!!)
            }.getOrDefault(UiFontWeight.EXTRA_BOLD),
            downloadQuality = runCatching {
                NetEaseQuality.valueOf(preferences.getString("download_quality", NetEaseQuality.EXHIGH.name)!!)
            }.getOrDefault(NetEaseQuality.EXHIGH),
            watchAodEnabled = preferences.getBoolean("watch_aod_enabled", true),
            watchAodBurnInProtection = preferences.getBoolean("watch_aod_burn_in_protection", true),
            watchAodBlindGestures = preferences.getBoolean("watch_aod_blind_gestures", true),
        )
    }
}

internal val LocalUiCustomization = staticCompositionLocalOf { UiCustomization() }

internal object DisabledMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}
