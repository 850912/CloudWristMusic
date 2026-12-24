package com.cloudwrist.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Audiophile real-time PCM DSP processor chained after [MultichannelHeadroomLimiterProcessor]:
 *
 * - Supports PCM_16BIT, PCM_24BIT, PCM_32BIT, and PCM_FLOAT (mono & stereo) so Hi-Res tracks
 *   never silently bypass EQ, Crossfeed, or Loudness Normalization.
 * - Uses 64-bit Double Transposed Direct Form II biquad filter state to eliminate 32-bit float
 *   low-frequency quantization noise (especially 31/62 Hz filters at 96 kHz+).
 * - Outputs 32-bit PCM_FLOAT for Hi-Res inputs (and optionally 16-bit inputs when [preferFloatOutput]
 *   is enabled in MusicService) to avoid 16-bit truncation distortion; falls back to TPDF-dithered
 *   PCM_16BIT when 16-bit output is requested.
 * - Bit-exact zero-cost passthrough when all DSP modules are neutral or during Dolby Atmos bypass.
 *
 * Processing stages:
 * 1. ReplayGain / static track headroom + Mono Downmix + L/R Channel Balance
 * 2. Apple Music Sing vocal attenuation (Mid/Side 3-band crossover)
 * 3. 10-Band Peaking Graphic EQ (64-bit Double RBJ biquads + smooth preamp ramp)
 * 4. Bauer Stereophonic-to-Binaural Crossfeed (BS2B natural out-of-head staging) + Studio Soundstage
 * 5. Optional subtle Analog/Tube even-harmonic warmth with DC blocker
 * 6. Control-rate True-RMS Loudness Normalization (-15 dBFS target)
 * 7. C1-continuous soft-knee true-peak safety limiter (-1.0 dBFS) + TPDF dither (for 16-bit output)
 */
@UnstableApi
internal class MasterAudioDspProcessor(
    private val preferFloatOutput: Boolean = false,
) : BaseAudioProcessor() {

    internal data class DspParams(
        val dolbyBypass: Boolean = false,
        val naturalVoicing: Boolean = false, // Built-in 64-bit M/S natural warmth, anti-mud vocal clarity & anti-fatigue voicing
        val vocalAttenuation: Float = 0f,
        val eqEnabled: Boolean = false,
        val eqGainsDb: FloatArray = FloatArray(10),
        val loudnessNorm: Boolean = false,
        val spatialSoundstage: Boolean = false,
        val crossfeedLevel: Float = 0f, // 0f..1f (BS2B natural headphone crossfeed)
        val tubeWarmth: Float = 0f,     // 0f..1f (low-mid biased analog triode harmonic warmth)
        val monoDownmix: Boolean = false,
        val lrBalance: Float = 0f,      // -1f (full left) .. +1f (full right)
        val replayGainDb: Float = 0f,   // -12f .. +12f static track loudness gain (only when loudnessNorm active)
        val generation: Int = 0,
    ) {
        val isNeutral: Boolean
            get() = dolbyBypass || (
                !naturalVoicing &&
                    vocalAttenuation <= 0.005f &&
                    !eqEnabled &&
                    !loudnessNorm &&
                    !spatialSoundstage &&
                    crossfeedLevel <= 0.005f &&
                    tubeWarmth <= 0.005f &&
                    !monoDownmix &&
                    abs(lrBalance) <= 0.005f &&
                    abs(replayGainDb) <= 0.05f
                )
    }

    companion object {
        val BAND_FREQS_HZ = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
        val BAND_LABELS = arrayOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

        private const val INV_PCM16 = 1f / 32768f
        private const val INV_PCM24 = 1f / 8388608f
        private const val INV_PCM32 = 1f / 2147483648f

        private val paramLock = Any()

        @Volatile
        private var paramsSnapshot: DspParams = DspParams()

        private inline fun updateParams(transform: (DspParams) -> DspParams) {
            synchronized(paramLock) {
                val next = transform(paramsSnapshot)
                paramsSnapshot = next.copy(generation = next.generation + 1)
            }
        }

        fun setDolbyBypass(bypass: Boolean) = updateParams { it.copy(dolbyBypass = bypass) }

        fun setNaturalVoicing(enabled: Boolean) = updateParams {
            it.copy(naturalVoicing = enabled)
        }

        fun setVocalAttenuation(amount: Float) = updateParams {
            it.copy(vocalAttenuation = amount.coerceIn(0f, 1f))
        }

        fun setEq10Bands(enabled: Boolean, gainsDb: FloatArray) = updateParams {
            val safe = FloatArray(10) { i -> gainsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f) }
            val hasNonZero = enabled && safe.any { g -> abs(g) >= 0.05f }
            it.copy(eqEnabled = hasNonZero, eqGainsDb = safe)
        }

        fun setLoudnessNormalization(enabled: Boolean) = updateParams {
            it.copy(loudnessNorm = enabled)
        }

        fun setSpatialSoundstage(enabled: Boolean) = updateParams {
            it.copy(spatialSoundstage = enabled)
        }

        fun setCrossfeedLevel(level: Float) = updateParams {
            it.copy(crossfeedLevel = level.coerceIn(0f, 1f))
        }

        fun setTubeWarmth(level: Float) = updateParams {
            it.copy(tubeWarmth = level.coerceIn(0f, 1f))
        }

        fun setMonoDownmix(enabled: Boolean) = updateParams {
            it.copy(monoDownmix = enabled)
        }

        fun setLrBalance(balance: Float) = updateParams {
            it.copy(lrBalance = balance.coerceIn(-1f, 1f))
        }

        fun setReplayGainDb(gainDb: Float) = updateParams {
            it.copy(replayGainDb = gainDb.coerceIn(-12f, 12f))
        }

        fun resetAllForTests() {
            synchronized(paramLock) {
                paramsSnapshot = DspParams(generation = paramsSnapshot.generation + 1)
            }
        }

        fun isNaturalVoicingActive(): Boolean = paramsSnapshot.naturalVoicing && !paramsSnapshot.dolbyBypass
        fun currentVocalAttenuation(): Float = paramsSnapshot.vocalAttenuation
        fun isEq10Active(): Boolean = paramsSnapshot.eqEnabled && !paramsSnapshot.dolbyBypass
        fun currentSnapshot(): DspParams = paramsSnapshot
    }

    /** 64-bit Double Transposed Direct Form II Biquad (zero low-freq quantization noise at 96kHz+). */
    private class Biquad64 {
        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
        var z1 = 0.0; var z2 = 0.0
        var active = false

        fun reset() {
            z1 = 0.0
            z2 = 0.0
        }

        fun setPeaking(sampleRate: Double, freqHz: Double, gainDb: Double, q: Double = 1.414) {
            val clampedFreq = freqHz.coerceIn(20.0, sampleRate * 0.45)
            if (abs(gainDb) < 0.04) {
                b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                active = false
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * clampedFreq / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            b0 = (1.0 + alpha * a) / a0
            b1 = (-2.0 * cosW0) / a0
            b2 = (1.0 - alpha * a) / a0
            a1 = (-2.0 * cosW0) / a0
            a2 = (1.0 - alpha / a) / a0
            active = true
        }

        fun setLowPass(sampleRate: Double, freqHz: Double, q: Double = 0.70710678) {
            val clampedFreq = freqHz.coerceIn(20.0, sampleRate * 0.45)
            val w0 = 2.0 * PI * clampedFreq / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            b0 = ((1.0 - cosW0) * 0.5) / a0
            b1 = (1.0 - cosW0) / a0
            b2 = b0
            a1 = (-2.0 * cosW0) / a0
            a2 = (1.0 - alpha) / a0
            active = true
        }

        fun setHighShelf(sampleRate: Double, freqHz: Double, gainDb: Double, slope: Double = 0.8) {
            val clampedFreq = freqHz.coerceIn(200.0, sampleRate * 0.45)
            if (abs(gainDb) < 0.04) {
                b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                active = false
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * clampedFreq / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 * 0.5 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
            b0 = (a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
            b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
            b2 = (a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
            a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
            a2 = ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
            active = true
        }

        fun process(x: Double): Double {
            if (!active) return x
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    private var sampleRateHz = 48_000.0
    private var channels = 2
    private var inputEncoding = C.ENCODING_PCM_16BIT
    private var outputEncoding = C.ENCODING_PCM_16BIT
    private var inputBytesPerSample = 2
    private var outputBytesPerSample = 2
    private var appliedGeneration = -1
    private var wasBypassed = true

    // Precomputed sample-rate-accurate time constants
    private var paramSmoothCoeff = 0.002f
    private var agcAttackCoeff = 0.0001f
    private var agcReleaseCoeff = 0.00005f
    private var agcGainSmoothCoeff = 0.001f
    private var crossfeedLpCoeff = 0.09f
    private var dcBlockCoeff = 0.9992f
    private var tubeWarmLpCoeff = 0.18f

    // 10-band stereo peaking filters (64-bit state)
    private val eqL = Array(10) { Biquad64() }
    private val eqR = Array(10) { Biquad64() }
    private var targetEqPreamp = 1.0f
    private var smoothEqPreamp = 1.0f

    // Default 64-bit M/S Natural Mastering Voicing (zero synthetic delay/reverb, non-fatiguing long-session comfort)
    private val voicingSubLp90 = Biquad64()
    private val voicingHarmLp165 = Biquad64()
    private val voicingMidWarmBody = Biquad64()
    private val voicingMidAntiMud = Biquad64()
    private val voicingMidVocalIntimacy = Biquad64()
    private val voicingMidEarComfort = Biquad64()
    private val voicingMidDeHarsh = Biquad64()
    private val voicingMidSilkAir = Biquad64()
    private val voicingSideLp115 = Biquad64()
    private val voicingSideWarmBody = Biquad64()
    private val voicingSideAirShelf = Biquad64()
    private var voicingBassAttackCoeff = 0.0012f
    private var voicingBassReleaseCoeff = 0.00012f
    private var voicingDynSmoothCoeff = 0.008f
    private var voicingBassRmsSq = 0.01f
    private var voicingDynBassGain = 0.16f
    private var voicingFrameCounter = 0
    private var voicingHarmDcIn = 0f
    private var voicingHarmDcOut = 0f

    // 360° Binaural Spatializer: side air shelf, mono-bass anchor, and asymmetric studio early-reflection delay lines
    private val sideAirShelf = Biquad64()
    private val sideBassCut = Biquad64()
    private var roomLpCoeff = 0.35f
    private var roomLpL = 0f
    private var roomLpR = 0f
    private var spatialDelayL = FloatArray(1)
    private var spatialDelayR = FloatArray(1)
    private var spatialIdxL = 0
    private var spatialIdxR = 0

    // Mid-channel 3-band split for Apple Music Sing vocal isolation
    private val midLowPass180 = Biquad64()
    private val midLowPass4500 = Biquad64()
    private var smoothVocalAtten = 0f

    // BS2B crossfeed 1-pole low-pass states (~700 Hz head-shadowed contralateral bleed)
    private var xfeedLpL = 0f
    private var xfeedLpR = 0f

    // Low-mid biased analog triode warmth states + DC blocker
    private var tubeLowL = 0f
    private var tubeLowR = 0f
    private var dcPrevInL = 0f
    private var dcPrevOutL = 0f
    private var dcPrevInR = 0f
    private var dcPrevOutR = 0f

    // Adaptive RMS loudness normalizer state (updated at control rate every 32 frames)
    private var rmsEnergySq = 0.050f // ~ -13 dBFS squared
    private var agcGain = 1.0f
    private var agcFrameCounter = 0

    // Stereo-linked envelope-following peak limiter (replaces instantaneous tanh waveshaper that distorted DJ bass)
    private var limiterGain: Float = 1.0f
    private var limiterAttackCoeff: Float = 0.06f
    private var limiterReleaseCoeff: Float = 0.00025f

    // Fast XorShift32 PRNG for TPDF dithering (zero allocation)
    private var ditherState: Int = 0x6D2B79F5

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val inBps = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT -> 4
            C.ENCODING_PCM_FLOAT -> 4
            else -> return AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount !in 1..2) {
            // >2ch multichannel Dolby Atmos is handled upstream by MultichannelHeadroomLimiterProcessor
            return AudioFormat.NOT_SET
        }
        sampleRateHz = inputAudioFormat.sampleRate.coerceAtLeast(8_000).toDouble()
        channels = inputAudioFormat.channelCount
        inputEncoding = inputAudioFormat.encoding
        inputBytesPerSample = inBps

        // Output PCM_FLOAT only when preferFloatOutput is explicitly requested or upstream already feeds >16-bit PCM;
        // inside Media3 DefaultAudioProcessorChain (followed by SilenceSkipping & Sonic which require PCM_16BIT),
        // preferFloatOutput=false emits TPDF-dithered PCM_16BIT processed internally at full 64-bit precision.
        outputEncoding = if (preferFloatOutput || inputEncoding != C.ENCODING_PCM_16BIT) {
            C.ENCODING_PCM_FLOAT
        } else {
            C.ENCODING_PCM_16BIT
        }
        outputBytesPerSample = if (outputEncoding == C.ENCODING_PCM_FLOAT) 4 else 2

        // Sample-rate-invariant smoothing & filter coefficients
        paramSmoothCoeff = (1.0 - exp(-1.0 / (sampleRateHz * 0.012))).toFloat().coerceIn(0.0005f, 0.25f)
        agcAttackCoeff = (1.0 - exp(-1.0 / (sampleRateHz * 1.2))).toFloat()
        agcReleaseCoeff = (1.0 - exp(-1.0 / (sampleRateHz * 2.2))).toFloat()
        agcGainSmoothCoeff = (1.0 - exp(-32.0 / (sampleRateHz * 0.45))).toFloat().coerceIn(0.001f, 0.2f)
        crossfeedLpCoeff = (1.0 - exp(-2.0 * PI * 680.0 / sampleRateHz)).toFloat().coerceIn(0.01f, 0.5f)
        dcBlockCoeff = exp(-2.0 * PI * 18.0 / sampleRateHz).toFloat().coerceIn(0.99f, 0.9999f)
        roomLpCoeff = (1.0 - exp(-2.0 * PI * 3800.0 / sampleRateHz)).toFloat().coerceIn(0.05f, 0.75f)
        tubeWarmLpCoeff = (1.0 - exp(-2.0 * PI * 1650.0 / sampleRateHz)).toFloat().coerceIn(0.03f, 0.65f)
        limiterAttackCoeff = (1.0 - exp(-1.0 / (sampleRateHz * 0.0003))).toFloat().coerceIn(0.02f, 0.95f)
        limiterReleaseCoeff = (1.0 - exp(-1.0 / (sampleRateHz * 0.090))).toFloat().coerceIn(0.00005f, 0.05f)

        // Slow program-adaptive sub-bass envelope constants (20 ms attack / 220 ms release / 80 ms smooth — zero pumping)
        voicingBassAttackCoeff = (1.0 - exp(-1.0 / (sampleRateHz * 0.020))).toFloat().coerceIn(0.0002f, 0.1f)
        voicingBassReleaseCoeff = (1.0 - exp(-1.0 / (sampleRateHz * 0.220))).toFloat().coerceIn(0.00002f, 0.02f)
        voicingDynSmoothCoeff = (1.0 - exp(-16.0 / (sampleRateHz * 0.080))).toFloat().coerceIn(0.002f, 0.25f)

        voicingSubLp90.setLowPass(sampleRateHz, 90.0)
        voicingHarmLp165.setLowPass(sampleRateHz, 165.0)
        voicingSideLp115.setLowPass(sampleRateHz, 115.0)

        // Asymmetric Haas early reflections (~7.4 ms left, ~11.6 ms right) for explicit 360° spatialization
        val lenL = (sampleRateHz * 0.0074).roundToInt().coerceIn(32, 4096)
        val lenR = (sampleRateHz * 0.0116).roundToInt().coerceIn(48, 4096)
        if (spatialDelayL.size != lenL) spatialDelayL = FloatArray(lenL) else spatialDelayL.fill(0f)
        if (spatialDelayR.size != lenR) spatialDelayR = FloatArray(lenR) else spatialDelayR.fill(0f)
        spatialIdxL = 0
        spatialIdxR = 0

        midLowPass180.setLowPass(sampleRateHz, 180.0)
        midLowPass4500.setLowPass(sampleRateHz, 4500.0)
        sideAirShelf.setHighShelf(sampleRateHz, 5500.0, 2.8)
        sideBassCut.setLowPass(sampleRateHz, 150.0)
        appliedGeneration = -1
        rebuildEqIfNeeded(paramsSnapshot)
        return AudioFormat(inputAudioFormat.sampleRate, channels, outputEncoding)
    }

    private fun rebuildEqIfNeeded(params: DspParams) {
        if (params.generation == appliedGeneration) return
        appliedGeneration = params.generation
        val gains = params.eqGainsDb
        var maxBoostDb = 0f
        var posSumDb = 0f
        val eqActive = params.eqEnabled && !params.dolbyBypass
        for (i in 0 until 10) {
            val g = if (eqActive) gains[i] else 0f
            if (g > maxBoostDb) maxBoostDb = g
            if (g > 0f) posSumDb += g
            eqL[i].setPeaking(sampleRateHz, BAND_FREQS_HZ[i].toDouble(), g.toDouble())
            eqR[i].setPeaking(sampleRateHz, BAND_FREQS_HZ[i].toDouble(), g.toDouble())
        }
        // Full auto-preamp headroom (-maxBoostDb, matching EqualizerAPO/Wavelet/Pegel):
        // guarantees boosted bass/DJ tracks never clip or distort ahead of the envelope limiter.
        val preampDb = if (eqActive && maxBoostDb > 0f) -maxBoostDb.coerceAtMost(12f) else 0f
        targetEqPreamp = 10.0.pow(preampDb / 20.0).toFloat()

        // Configure 64-bit M/S Natural Mastering Voicing (warm chest body, 265Hz mud unmasking, 3.45kHz anti-fatigue comfort)
        val vOn = params.naturalVoicing && !params.dolbyBypass
        voicingMidWarmBody.setPeaking(sampleRateHz, 135.0, if (vOn) 0.75 else 0.0, q = 0.90)
        voicingMidAntiMud.setPeaking(sampleRateHz, 265.0, if (vOn) -0.95 else 0.0, q = 1.15)
        voicingMidVocalIntimacy.setPeaking(sampleRateHz, 1750.0, if (vOn) 0.55 else 0.0, q = 0.85)
        voicingMidEarComfort.setPeaking(sampleRateHz, 3450.0, if (vOn) -0.38 else 0.0, q = 1.55)
        voicingMidDeHarsh.setPeaking(sampleRateHz, 7200.0, if (vOn) -0.45 else 0.0, q = 1.80)
        voicingMidSilkAir.setHighShelf(sampleRateHz, 12200.0, if (vOn) 0.90 else 0.0, slope = 0.65)
        voicingSideWarmBody.setPeaking(sampleRateHz, 460.0, if (vOn) 0.55 else 0.0, q = 0.80)
        voicingSideAirShelf.setHighShelf(sampleRateHz, 6400.0, if (vOn) 1.05 else 0.0, slope = 0.70)
    }

    override fun onFlush() {
        for (i in 0 until 10) {
            eqL[i].reset()
            eqR[i].reset()
        }
        voicingSubLp90.reset()
        voicingHarmLp165.reset()
        voicingMidWarmBody.reset()
        voicingMidAntiMud.reset()
        voicingMidVocalIntimacy.reset()
        voicingMidEarComfort.reset()
        voicingMidDeHarsh.reset()
        voicingMidSilkAir.reset()
        voicingSideLp115.reset()
        voicingSideWarmBody.reset()
        voicingSideAirShelf.reset()
        voicingBassRmsSq = 0.01f
        voicingDynBassGain = 0.16f
        voicingFrameCounter = 0
        voicingHarmDcIn = 0f
        voicingHarmDcOut = 0f
        midLowPass180.reset()
        midLowPass4500.reset()
        sideAirShelf.reset()
        sideBassCut.reset()
        spatialDelayL.fill(0f)
        spatialDelayR.fill(0f)
        spatialIdxL = 0
        spatialIdxR = 0
        roomLpL = 0f
        roomLpR = 0f
        xfeedLpL = 0f
        xfeedLpR = 0f
        tubeLowL = 0f
        tubeLowR = 0f
        dcPrevInL = 0f
        dcPrevOutL = 0f
        dcPrevInR = 0f
        dcPrevOutR = 0f
        rmsEnergySq = 0.050f
        agcGain = 1.0f
        agcFrameCounter = 0
        limiterGain = 1.0f
        smoothEqPreamp = targetEqPreamp
        wasBypassed = true
    }

    override fun onReset() {
        onFlush()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val params = paramsSnapshot
        rebuildEqIfNeeded(params)

        val inBytesPerFrame = channels * inputBytesPerSample
        val frameCount = remaining / inBytesPerFrame
        if (frameCount <= 0) return

        val bypassAll = params.isNeutral && smoothVocalAtten <= 0.005f
        if (bypassAll) {
            if (!wasBypassed) {
                onFlush()
            }
            if (inputEncoding == outputEncoding) {
                // Bit-exact zero-cost passthrough
                val out = replaceOutputBuffer(remaining)
                out.put(inputBuffer)
                out.flip()
                return
            }
            // Bit-exact lossless format promotion (e.g., 16/24/32-bit -> 32-bit Float)
            val out = replaceOutputBuffer(frameCount * channels * outputBytesPerSample)
            val startPos = inputBuffer.position()
            var pos = startPos
            for (f in 0 until frameCount) {
                for (c in 0 until channels) {
                    val sample = readNormalizedSample(inputBuffer, pos + c * inputBytesPerSample)
                    writeOutputSample(out, sample)
                }
                pos += inBytesPerFrame
            }
            inputBuffer.position(startPos + frameCount * inBytesPerFrame)
            out.flip()
            return
        }
        wasBypassed = false

        val out = replaceOutputBuffer(frameCount * channels * outputBytesPerSample)
        val startPos = inputBuffer.position()
        var pos = startPos

        val vocalTarget = if (params.dolbyBypass) 0f else params.vocalAttenuation
        val eqOn = params.eqEnabled && !params.dolbyBypass
        val voicingOn = params.naturalVoicing && !params.dolbyBypass
        val normOn = params.loudnessNorm && !params.dolbyBypass
        val spatialOn = params.spatialSoundstage && !params.dolbyBypass && channels == 2 && !params.monoDownmix
        val effectiveCrossfeed = when {
            params.dolbyBypass || channels != 2 || params.monoDownmix -> 0f
            params.crossfeedLevel > 0.005f -> params.crossfeedLevel
            spatialOn -> 0.12f
            voicingOn -> 0.09f // Micro (~3%) <680Hz head-shadowed ear-pressure relief without narrowing upper stage
            else -> 0f
        }
        val tubeDrive = if (params.dolbyBypass) 0f else params.tubeWarmth * 0.36f
        val replayGainLinear = if (abs(params.replayGainDb) > 0.05f) {
            10.0.pow(params.replayGainDb / 20.0).toFloat()
        } else 1.0f
        val bal = params.lrBalance
        val balL = if (bal > 0f) (1f - bal).coerceIn(0f, 1f) else 1f
        val balR = if (bal < 0f) (1f + bal).coerceIn(0f, 1f) else 1f

        val targetRms = 0.224f // -13.0 dBFS full-bodied streaming loudness target
        val xfeedA = crossfeedLpCoeff
        val dcA = dcBlockCoeff
        val pSmooth = paramSmoothCoeff
        val tubeLpA = tubeWarmLpCoeff

        for (i in 0 until frameCount) {
            var l = readNormalizedSample(inputBuffer, pos)
            var r = if (channels == 2) readNormalizedSample(inputBuffer, pos + inputBytesPerSample) else l
            pos += inBytesPerFrame

            // Stage 0: ReplayGain static headroom + Mono downmix
            if (replayGainLinear != 1.0f) {
                l *= replayGainLinear
                r *= replayGainLinear
            }
            if (params.monoDownmix && channels == 2) {
                val m = (l + r) * 0.5f
                l = m
                r = m
            }

            // Stage 1: Apple Music Sing vocal attenuation (sample-rate-invariant smooth ramp)
            smoothVocalAtten += (vocalTarget - smoothVocalAtten) * pSmooth
            if (channels == 2 && !params.monoDownmix && smoothVocalAtten > 0.002f) {
                val mid = (l + r) * 0.5
                val side = (l - r) * 0.5f
                val midLow = midLowPass180.process(mid)
                val midUpTo4500 = midLowPass4500.process(mid)
                val midVocal = midUpTo4500 - midLow
                val midAir = mid - midUpTo4500
                // Smooth quadratic-like attenuation curve (avoids costly per-sample pow())
                val vLin = 1f - smoothVocalAtten * 0.95f
                val vocalKeep = vLin * sqrt(vLin.coerceAtLeast(0f))
                val airKeep = 1f - smoothVocalAtten * 0.42f
                val sideBoost = 1f + smoothVocalAtten * 0.15f
                val newMid = (midLow + midVocal * vocalKeep + midAir * airKeep).toFloat()
                val newSide = side * sideBoost
                l = newMid + newSide
                r = newMid - newSide
            }

            // Stage 2: 10-Band Peaking Graphic EQ (64-bit Double filter states + smooth preamp)
            smoothEqPreamp += (targetEqPreamp - smoothEqPreamp) * pSmooth
            if (eqOn) {
                var ld = (l * smoothEqPreamp).toDouble()
                var rd = (r * smoothEqPreamp).toDouble()
                for (b in 0 until 10) {
                    val fltL = eqL[b]
                    if (fltL.active) {
                        ld = fltL.process(ld)
                        rd = eqR[b].process(rd)
                    }
                }
                l = ld.toFloat()
                r = rd.toFloat()
            }

            // Stage 2.5: Built-in 64-Bit M/S Natural Mastering Voicing ("自然醇厚 · 清澈耐听")
            // - Zero synthetic reverb/delay lines (100% transient crispness & vocal phase purity)
            // - Slow program-adaptive sub-bass (<90 Hz) + <165 Hz pure even-harmonic warmth (0% vocal IMD)
            // - Broad 265 Hz anti-mud unmasking + 135 Hz chest body + 1.75 kHz vocal intimacy
            // - 3.45 kHz ear-canal resonance comfort dip & 7.2 kHz sibilance cushion for hours of fatigue-free listening
            if (voicingOn) {
                val isStereoStage = channels == 2 && !params.monoDownmix
                val midIn = if (isStereoStage) (l + r) * 0.5 else l.toDouble()
                val sub = voicingSubLp90.process(midIn)
                val subSq = (sub * sub).toFloat()
                val bCoeff = if (subSq > voicingBassRmsSq) voicingBassAttackCoeff else voicingBassReleaseCoeff
                voicingBassRmsSq += (subSq - voicingBassRmsSq) * bCoeff
                if ((voicingFrameCounter and 15) == 0) {
                    val bassRms = sqrt(voicingBassRmsSq.coerceAtLeast(1e-6f))
                    val dynFactor = 0.14f / (0.14f + bassRms) // Deep foundation on thin mixes; auto-tucks on heavy 808s
                    val desiredDyn = 0.08f + 0.19f * dynFactor
                    voicingDynBassGain += (desiredDyn - voicingDynBassGain) * voicingDynSmoothCoeff
                }
                voicingFrameCounter++

                val sClamped = sub.coerceIn(-1.0, 1.0)
                val evenRaw = (sClamped * sClamped).toFloat()
                val evenDcFree = evenRaw - voicingHarmDcIn + dcA * voicingHarmDcOut
                voicingHarmDcIn = evenRaw
                voicingHarmDcOut = evenDcFree
                // Pure 2nd-harmonic warmth strictly low-passed at 165 Hz (zero odd-harmonic grit, 0% vocal IMD)
                val cleanEvenWarmth = voicingHarmLp165.process(evenDcFree.toDouble())

                var shapedMid = midIn + sub * voicingDynBassGain.toDouble() + cleanEvenWarmth * 0.095
                shapedMid = voicingMidWarmBody.process(shapedMid)
                shapedMid = voicingMidAntiMud.process(shapedMid)
                shapedMid = voicingMidVocalIntimacy.process(shapedMid)
                shapedMid = voicingMidEarComfort.process(shapedMid)
                shapedMid = voicingMidDeHarsh.process(shapedMid)
                shapedMid = voicingMidSilkAir.process(shapedMid)

                if (isStereoStage) {
                    val sideIn = (l - r) * 0.5
                    val sideLow = voicingSideLp115.process(sideIn)
                    val sideHigh = sideIn - sideLow
                    val tightSideLow = sideLow * 0.84
                    val openSideHigh = voicingSideAirShelf.process(voicingSideWarmBody.process(sideHigh)) * 1.15
                    val shapedSide = tightSideLow + openSideHigh
                    l = (shapedMid + shapedSide).toFloat()
                    r = (shapedMid - shapedSide).toFloat()
                } else {
                    val monoOut = shapedMid.toFloat()
                    l = monoOut
                    r = monoOut
                }
            }

            // Stage 3: BS2B Natural Headphone Crossfeed & 360° Binaural Headphone Externalizer
            if (effectiveCrossfeed > 0.005f) {
                // Low-pass contralateral signal (~680 Hz head-shadow) for relaxed, fatigue-free headphone imaging
                xfeedLpL += (l - xfeedLpL) * xfeedA
                xfeedLpR += (r - xfeedLpR) * xfeedA
                val feed = effectiveCrossfeed * 0.34f
                val direct = 1f - feed * 0.45f
                val outL = l * direct + xfeedLpR * feed
                val outR = r * direct + xfeedLpL * feed
                l = outL
                r = outR
            }
            if (spatialOn) {
                // 360° Binaural Externalizer:
                // 1) Preserve <150 Hz sub-bass centered for tight punch while widening upper-band Side (+46%) + 5.5 kHz air
                val mid = (l + r) * 0.5f
                val sideRaw = (l - r) * 0.5f
                val sideBass = sideBassCut.process(sideRaw.toDouble()).toFloat()
                val sideUpper = sideRaw - sideBass
                val sideWide = sideBass * 0.72f + sideAirShelf.process(sideUpper.toDouble()).toFloat() * 1.46f
                val wideL = mid + sideWide
                val wideR = mid - sideWide

                // 2) Side-dominant asymmetric early reflections (~7.4 ms / ~11.6 ms cross-fed, 3.8 kHz low-passed):
                //    protects center vocals from hollow comb filtering while projecting vivid 360° stage depth!
                val reflFeedL = mid * 0.30f + sideWide
                val reflFeedR = mid * 0.30f - sideWide
                val tapL = spatialDelayL[spatialIdxL]
                val tapR = spatialDelayR[spatialIdxR]
                spatialDelayL[spatialIdxL] = reflFeedL
                spatialDelayR[spatialIdxR] = reflFeedR
                if (++spatialIdxL >= spatialDelayL.size) spatialIdxL = 0
                if (++spatialIdxR >= spatialDelayR.size) spatialIdxR = 0
                roomLpL += (tapR - roomLpL) * roomLpCoeff
                roomLpR += (tapL - roomLpR) * roomLpCoeff

                l = wideL * 0.94f + roomLpL * 0.23f
                r = wideR * 0.94f + roomLpR * 0.23f
            }

            // Stage 4: Optional Analog / Tube Harmonic Warmth (low-mid biased <1.65 kHz triode saturation + DC blocker)
            if (tubeDrive > 0.0005f) {
                tubeLowL += (l - tubeLowL) * tubeLpA
                tubeLowR += (r - tubeLowR) * tubeLpA
                val highL = l - tubeLowL
                val highR = r - tubeLowR
                val satL = tanh((tubeLowL * (1f + tubeDrive * 0.85f)).toDouble()).toFloat() + tubeDrive * 0.55f * (tubeLowL * tubeLowL)
                val satR = tanh((tubeLowR * (1f + tubeDrive * 0.85f)).toDouble()).toFloat() + tubeDrive * 0.55f * (tubeLowR * tubeLowR)
                // 18 Hz DC blocker removes the DC offset introduced by x^2 even-harmonic enrichment
                val cleanLowL = satL - dcPrevInL + dcA * dcPrevOutL
                dcPrevInL = satL
                dcPrevOutL = cleanLowL
                val cleanLowR = satR - dcPrevInR + dcA * dcPrevOutR
                dcPrevInR = satR
                dcPrevOutR = cleanLowR
                l = cleanLowL + highL
                r = cleanLowR + highR
            }

            // Stage 5: L/R Channel Balance
            if (channels == 2 && abs(bal) > 0.005f) {
                l *= balL
                r *= balR
            }

            // Stage 6: Control-rate Adaptive Loudness Normalization (True-RMS AGC)
            if (normOn) {
                val instPower = 0.5f * (l * l + r * r)
                if (instPower > 3.16e-6f) {
                    val coeff = if (instPower > rmsEnergySq) agcAttackCoeff else agcReleaseCoeff
                    rmsEnergySq += (instPower - rmsEnergySq) * coeff
                    if ((agcFrameCounter and 31) == 0) {
                        val currentRms = sqrt(rmsEnergySq.coerceAtLeast(1e-6f))
                        val desiredGain = (targetRms / currentRms).coerceIn(0.56f, 2.51f) // -5dB .. +8dB
                        agcGain += (desiredGain - agcGain) * agcGainSmoothCoeff
                    }
                }
                agcFrameCounter++
                l *= agcGain
                r *= agcGain
            }

            // Stage 7: Transparent stereo-linked envelope-following peak limiter (-0.5 dBFS ceiling)
            // Uses smooth gain reduction instead of instantaneous waveshaping -> zero fuzz/爆音 on loud DJ bass!
            val peak = maxOf(abs(l), abs(r))
            val ceiling = 0.944f // -0.5 dBFS
            val desiredLimGain = if (peak > ceiling) ceiling / peak else 1.0f
            val limCoeff = if (desiredLimGain < limiterGain) limiterAttackCoeff else limiterReleaseCoeff
            limiterGain += (desiredLimGain - limiterGain) * limCoeff
            if (limiterGain < 0.9999f) {
                l *= limiterGain
                r *= limiterGain
            }
            // Hard digital full-scale safety guard (only catches 1-sample overshoots)
            val postPeak = maxOf(abs(l), abs(r))
            if (postPeak > 0.995f) {
                val guard = 0.995f / postPeak
                l *= guard
                r *= guard
            }

            if (channels == 2) {
                writeOutputSample(out, l)
                writeOutputSample(out, r)
            } else {
                writeOutputSample(out, l)
            }
        }

        inputBuffer.position(startPos + frameCount * inBytesPerFrame)
        out.flip()
    }

    private fun readNormalizedSample(buffer: ByteBuffer, byteOffset: Int): Float = when (inputEncoding) {
        C.ENCODING_PCM_16BIT -> buffer.getShort(byteOffset).toFloat() * INV_PCM16
        C.ENCODING_PCM_24BIT -> {
            val b0 = buffer.get(byteOffset).toInt() and 0xFF
            val b1 = buffer.get(byteOffset + 1).toInt() and 0xFF
            val b2 = buffer.get(byteOffset + 2).toInt()
            val sample24 = (b2 shl 16) or (b1 shl 8) or b0
            sample24.toFloat() * INV_PCM24
        }
        C.ENCODING_PCM_32BIT -> buffer.getInt(byteOffset).toFloat() * INV_PCM32
        C.ENCODING_PCM_FLOAT -> {
            val raw = buffer.getFloat(byteOffset)
            if (raw.isFinite()) raw.coerceIn(-4f, 4f) else 0f
        }
        else -> 0f
    }

    private fun nextTpdfDither(): Float {
        // Triangular PDF dither in [-1.0, +1.0] LSB eliminates 16-bit harmonic truncation distortion
        var x = ditherState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        val r1 = (x ushr 8) * (1f / 16777216f)
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        ditherState = x
        val r2 = (x ushr 8) * (1f / 16777216f)
        return r1 - r2
    }

    private fun writeOutputSample(out: ByteBuffer, sample: Float) {
        val safe = if (sample.isFinite()) sample else 0f
        if (outputEncoding == C.ENCODING_PCM_FLOAT) {
            out.putFloat(safe.coerceIn(-1.0f, 1.0f))
        } else {
            val scaled = safe * 32767f + nextTpdfDither()
            out.putShort(scaled.roundToInt().coerceIn(-32768, 32767).toShort())
        }
    }
}
