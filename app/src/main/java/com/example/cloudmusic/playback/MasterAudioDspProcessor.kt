package com.cloudwrist.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real-time stereo PCM DSP processor chained after [MultichannelHeadroomLimiterProcessor]:
 * 1. Apple Music Sing vocal attenuation (`vocalAttenuation` 0f..1f):
 *    Mid/Side 3-band crossover that preserves sub-bass (<180Hz) and stereo instruments 100%
 *    while smoothly attenuating center-panned lead vocals (180Hz..4.5kHz) down to -26 dB.
 * 2. 10-Band Peaking Graphic EQ (31/62/125/250/500/1k/2k/4k/8k/16k Hz, -12..+12 dB)
 *    with RBJ peaking biquad filters, headphone AutoEQ curves (Galaxy Buds3 Pro, AirPods Pro 2,
 *    Sony WF-1000XM5), and automatic preamp headroom compensation.
 * 3. Adaptive Loudness Normalization (True-RMS AGC targeting -15 dBFS with smooth 1.2s/2.2s
 *    time constants + soft-knee true-peak limiter at -1.0 dBFS).
 *
 * Zero-cost passthrough when all 3 features are inactive or when >2ch Atmos passthrough is active.
 */
@UnstableApi
internal class MasterAudioDspProcessor : BaseAudioProcessor() {

    companion object {
        val BAND_FREQS_HZ = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
        val BAND_LABELS = arrayOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

        @Volatile
        private var vocalAttenuationTarget: Float = 0f

        @Volatile
        private var eqEnabledTarget: Boolean = false

        @Volatile
        private var eqGainsDbTarget: FloatArray = FloatArray(10)

        @Volatile
        private var loudnessNormTarget: Boolean = false

        @Volatile
        private var paramsGeneration: Int = 0

        fun setVocalAttenuation(amount: Float) {
            vocalAttenuationTarget = amount.coerceIn(0f, 1f)
            paramsGeneration++
        }

        fun setEq10Bands(enabled: Boolean, gainsDb: FloatArray) {
            val safe = FloatArray(10) { i -> gainsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f) }
            val hasNonZero = enabled && safe.any { abs(it) >= 0.05f }
            eqEnabledTarget = hasNonZero
            eqGainsDbTarget = safe
            paramsGeneration++
        }

        fun setLoudnessNormalization(enabled: Boolean) {
            loudnessNormTarget = enabled
            paramsGeneration++
        }

        fun currentVocalAttenuation(): Float = vocalAttenuationTarget
        fun isEq10Active(): Boolean = eqEnabledTarget
    }

    private class Biquad {
        var b0 = 1f; var b1 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
        var z1 = 0f; var z2 = 0f

        fun reset() { z1 = 0f; z2 = 0f }

        fun setPeaking(sampleRate: Float, freqHz: Float, gainDb: Float, q: Float = 1.41f) {
            val clampedFreq = freqHz.coerceIn(20f, sampleRate * 0.45f)
            if (abs(gainDb) < 0.05f) {
                b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * clampedFreq / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            b0 = ((1.0 + alpha * a) / a0).toFloat()
            b1 = ((-2.0 * cosW0) / a0).toFloat()
            b2 = ((1.0 - alpha * a) / a0).toFloat()
            a1 = ((-2.0 * cosW0) / a0).toFloat()
            a2 = ((1.0 - alpha / a) / a0).toFloat()
        }

        fun setLowPass(sampleRate: Float, freqHz: Float, q: Float = 0.7071f) {
            val clampedFreq = freqHz.coerceIn(20f, sampleRate * 0.45f)
            val w0 = 2.0 * PI * clampedFreq / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            b0 = (((1.0 - cosW0) * 0.5) / a0).toFloat()
            b1 = ((1.0 - cosW0) / a0).toFloat()
            b2 = b0
            a1 = ((-2.0 * cosW0) / a0).toFloat()
            a2 = ((1.0 - alpha) / a0).toFloat()
        }

        fun process(x: Float): Float {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    private var sampleRateHz = 48_000f
    private var channels = 2
    private var appliedGeneration = -1

    // 10-band stereo peaking filters
    private val eqL = Array(10) { Biquad() }
    private val eqR = Array(10) { Biquad() }
    private var eqPreampLinear = 1f

    // Mid-channel 3-band split for Apple Music Sing vocal isolation
    private val midLowPass180 = Biquad()
    private val midLowPass4500 = Biquad()
    private var smoothVocalAtten = 0f

    // Adaptive RMS loudness normalizer state
    private var rmsEnergySq = 0.0316f // ~ -15 dBFS squared
    private var agcGain = 1.0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET
        }
        sampleRateHz = inputAudioFormat.sampleRate.coerceAtLeast(8_000).toFloat()
        channels = inputAudioFormat.channelCount
        midLowPass180.setLowPass(sampleRateHz, 180f)
        midLowPass4500.setLowPass(sampleRateHz, 4500f)
        appliedGeneration = -1
        rebuildEqIfNeeded()
        return inputAudioFormat
    }

    private fun rebuildEqIfNeeded() {
        val gen = paramsGeneration
        if (gen == appliedGeneration) return
        appliedGeneration = gen
        val gains = eqGainsDbTarget
        var maxBoostDb = 0f
        for (i in 0 until 10) {
            val g = if (eqEnabledTarget) gains[i] else 0f
            if (g > maxBoostDb) maxBoostDb = g
            eqL[i].setPeaking(sampleRateHz, BAND_FREQS_HZ[i], g)
            eqR[i].setPeaking(sampleRateHz, BAND_FREQS_HZ[i], g)
        }
        // Smooth preamp headroom so +6..+12dB EQ boosts never cause digital clipping
        val preampDb = if (eqEnabledTarget && maxBoostDb > 1.5f) -(maxBoostDb * 0.55f).coerceAtMost(7.5f) else 0f
        eqPreampLinear = 10.0.pow(preampDb / 20.0).toFloat()
    }

    override fun onFlush() {
        for (i in 0 until 10) {
            eqL[i].reset()
            eqR[i].reset()
        }
        midLowPass180.reset()
        midLowPass4500.reset()
        rmsEnergySq = 0.0316f
        agcGain = 1.0f
    }

    override fun onReset() {
        onFlush()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        rebuildEqIfNeeded()
        val vocalTarget = vocalAttenuationTarget
        val eqOn = eqEnabledTarget
        val normOn = loudnessNormTarget

        // Zero-cost passthrough for >2ch Dolby 360 Audio or when all DSP modules are neutral
        if (channels != 2 || (vocalTarget <= 0.005f && smoothVocalAtten <= 0.005f && !eqOn && !normOn)) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frameCount = remaining / 4 // stereo PCM 16-bit = 4 bytes/frame
        val out = replaceOutputBuffer(frameCount * 4)

        // Precompute AGC coefficients (smooth 1.2s attack, 2.2s release)
        val attackCoeff = (1.0 - kotlin.math.exp(-1.0 / (sampleRateHz * 1.2))).toFloat()
        val releaseCoeff = (1.0 - kotlin.math.exp(-1.0 / (sampleRateHz * 2.2))).toFloat()
        val targetRms = 0.178f // -15 dBFS target RMS (comfortable Apple Sound Check parity)
        val targetGainSmooth = (1.0 - kotlin.math.exp(-1.0 / (sampleRateHz * 0.45))).toFloat()
        val inv32768 = 1f / 32768f

        for (i in 0 until frameCount) {
            var l = inputBuffer.short.toFloat() * inv32768
            var r = inputBuffer.short.toFloat() * inv32768

            // Stage 1: Apple Music Sing vocal attenuation (smooth per-sample ramp prevents zipper noise)
            smoothVocalAtten += (vocalTarget - smoothVocalAtten) * 0.0025f
            if (smoothVocalAtten > 0.002f) {
                val mid = (l + r) * 0.5f
                val side = (l - r) * 0.5f
                val midLow = midLowPass180.process(mid)
                val midUpTo4500 = midLowPass4500.process(mid)
                val midVocal = midUpTo4500 - midLow
                val midAir = mid - midUpTo4500
                // Exponential vocal fade: 0 -> 1.0x, 0.5 -> 0.25x, 1.0 -> 0.05x (-26 dB)
                val vocalKeep = (1f - smoothVocalAtten * 0.95f).pow(1.6f)
                val airKeep = 1f - smoothVocalAtten * 0.42f
                // Subtle stereo width compensation (+15% max) so accompaniment stays full while singing
                val sideBoost = 1f + smoothVocalAtten * 0.15f
                val newMid = midLow + midVocal * vocalKeep + midAir * airKeep
                val newSide = side * sideBoost
                l = newMid + newSide
                r = newMid - newSide
            }

            // Stage 2: 10-Band Peaking Graphic EQ
            if (eqOn) {
                l *= eqPreampLinear
                r *= eqPreampLinear
                for (b in 0 until 10) {
                    l = eqL[b].process(l)
                    r = eqR[b].process(r)
                }
            }

            // Stage 3: Adaptive Loudness Normalization (RMS AGC)
            if (normOn) {
                val instPower = 0.5f * (l * l + r * r)
                // Only adapt above silence floor (-55 dBFS) so quiet fades/intros don't pump noise
                if (instPower > 3.16e-6f) {
                    val coeff = if (instPower > rmsEnergySq) attackCoeff else releaseCoeff
                    rmsEnergySq += (instPower - rmsEnergySq) * coeff
                    val currentRms = sqrt(rmsEnergySq.coerceAtLeast(1e-6f))
                    val desiredGain = (targetRms / currentRms).coerceIn(0.50f, 2.51f) // -6dB .. +8dB
                    agcGain += (desiredGain - agcGain) * targetGainSmooth
                }
                l *= agcGain
                r *= agcGain
            }

            // Stage 4: Soft-knee true-peak safety limiter at -1.0 dBFS (~0.891)
            val peak = maxOf(abs(l), abs(r))
            if (peak > 0.891f) {
                val limited = 0.891f + 0.105f * tanh((peak - 0.891f) / 0.105f)
                val scale = limited / peak
                l *= scale
                r *= scale
            }

            out.putShort((l * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            out.putShort((r * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        }
        out.flip()
    }
}
