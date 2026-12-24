package com.cloudwrist.music.playback

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.annotation.RequiresApi
import kotlin.math.abs

/**
 * Modern Android native C++ 32-bit float equalizer & peak limiter backed by
 * [android.media.audiofx.DynamicsProcessing] (API 28+, AOSP standard used by
 * open-source Android EQs such as Wavelet, Pegel, Eigentone, and Lune).
 *
 * Key audio-quality guarantees:
 * - 100% disabled (bypassed) when EQ is OFF so original music plays bit-clean with zero coloration.
 * - Automatic input-gain headroom (-maxBoostDb) whenever any band is boosted so loud 0 dBFS
 *   DJ/EDM tracks never clip inside AudioFlinger.
 * - Built-in native C++ envelope limiter (-1.0 dBFS threshold, 1 ms attack, 80 ms release)
 *   for transparent transient protection without waveshaper distortion.
 */
internal class NativeDynamicsEqEngine {
    companion object {
        // Upper cutoff frequencies for standard ISO 10-band octave centers (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz)
        private val BAND_CUTOFF_HZ = floatArrayOf(
            45f, 90f, 180f, 355f, 710f, 1_420f, 2_840f, 5_680f, 11_360f, 20_000f,
        )
    }

    private var dp: DynamicsProcessing? = null
    private var attachedSessionId: Int = 0
    private var active: Boolean = false

    val isReady: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dp != null

    val isHandlingEq: Boolean
        get() = isReady && active

    fun attach(audioSessionId: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || audioSessionId <= 0) {
            release()
            return false
        }
        if (attachedSessionId == audioSessionId && dp != null) {
            return true
        }
        release()
        return try {
            val engine = createDynamicsProcessing(audioSessionId)
            dp = engine
            attachedSessionId = audioSessionId
            true
        } catch (_: Throwable) {
            release()
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun createDynamicsProcessing(audioSessionId: Int): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            /* channelCount = */ 2,
            /* preEqInUse = */ false,
            /* preEqBandCount = */ 0,
            /* mbcInUse = */ false,
            /* mbcBandCount = */ 0,
            /* postEqInUse = */ true,
            /* postEqBandCount = */ BAND_CUTOFF_HZ.size,
            /* limiterInUse = */ true,
        ).build()
        return DynamicsProcessing(0, audioSessionId, config).apply {
            enabled = false
        }
    }

    /**
     * Applies 10-band gains in dB. When [enabled] is false or all bands are 0 dB,
     * disables the native effect completely so audio passes through untouched.
     * Returns true if applied via native DynamicsProcessing.
     */
    fun applyEq(enabled: Boolean, gainsDb: FloatArray): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val engine = dp ?: return false
        val hasNonZero = enabled && gainsDb.any { abs(it) >= 0.05f }
        return try {
            if (!hasNonZero) {
                engine.enabled = false
                active = false
                return true
            }
            var maxBoostDb = 0f
            val postEq = DynamicsProcessing.Eq(true, true, BAND_CUTOFF_HZ.size)
            for (i in BAND_CUTOFF_HZ.indices) {
                val g = gainsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
                if (g > maxBoostDb) maxBoostDb = g
                postEq.setBand(i, DynamicsProcessing.EqBand(true, BAND_CUTOFF_HZ[i], g))
            }
            // Full auto-preamp headroom prevents internal clipping on loud 0 dBFS DJ/EDM tracks
            val preampDb = if (maxBoostDb > 0f) -maxBoostDb.coerceAtMost(12f) else 0f
            val limiter = DynamicsProcessing.Limiter(
                /* inUse = */ true,
                /* enabled = */ true,
                /* linkGroup = */ 0,
                /* attackTime = */ 1.0f,
                /* releaseTime = */ 80.0f,
                /* ratio = */ 10.0f,
                /* threshold = */ -1.0f,
                /* postGain = */ 0.0f,
            )
            engine.setInputGainAllChannelsTo(preampDb)
            engine.setPostEqAllChannelsTo(postEq)
            engine.setLimiterAllChannelsTo(limiter)
            engine.enabled = true
            active = true
            true
        } catch (_: Throwable) {
            runCatching { engine.enabled = false }
            active = false
            false
        }
    }

    fun release() {
        runCatching { dp?.enabled = false }
        runCatching { dp?.release() }
        dp = null
        attachedSessionId = 0
        active = false
    }
}
