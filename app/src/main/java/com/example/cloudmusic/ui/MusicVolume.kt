package com.cloudwrist.music.ui

import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs

internal fun isSamsungWatchDevice(isPhone: Boolean): Boolean =
    !isPhone && Build.MANUFACTURER.equals("samsung", ignoreCase = true)

internal class MusicVolume(private val audio: AudioManager) {
    var current by mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        private set
    var maximum by mutableIntStateOf(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
        private set
    val fixed get() = audio.isVolumeFixed
    private var lastAudible = current.coerceAtLeast(1)

    fun refresh() {
        maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        current = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maximum)
        if (current > 0) lastAudible = current
    }

    fun set(value: Int, showSystemUi: Boolean = false) {
        if (fixed) return
        val flags = if (showSystemUi) AudioManager.FLAG_SHOW_UI else 0
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, value.coerceIn(0, maximum), flags) }
        refresh()
    }

    fun adjust(steps: Int, showSystemUi: Boolean = false) {
        if (fixed || steps == 0) return
        if (showSystemUi) {
            val direction = if (steps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            val count = abs(steps).coerceIn(1, 4)
            runCatching {
                repeat(count) {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
                }
            }
            refresh()
            return
        }
        refresh()
        set(current + steps, showSystemUi = false)
    }

    fun toggleMute(showSystemUi: Boolean = false) {
        refresh()
        set(if (current == 0) lastAudible else 0, showSystemUi = showSystemUi)
    }
}

@Composable
internal fun rememberMusicVolume(): MusicVolume {
    val context = LocalContext.current.applicationContext
    val state = remember(context) { MusicVolume(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.refresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return state
}
