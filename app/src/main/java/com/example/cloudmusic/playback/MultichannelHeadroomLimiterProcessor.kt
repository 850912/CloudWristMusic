package com.cloudwrist.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Dual-mode multichannel Dolby Atmos (5.1 / 7.1 E-AC-3 JOC) AudioProcessor:
 *
 * - Completely bypassed (bit-exact passthrough) for mono/stereo (<= 2 channels).
 * - Supports PCM_16BIT, PCM_24BIT, PCM_32BIT, and PCM_FLOAT inputs (always outputting clean
 *   PCM_16BIT) so hardware Dolby decoders can never silently bypass headroom protection.
 * - Mode 1 (System Spatializer / Samsung Buds3 Pro 360 Audio ON):
 *   Preserves discrete multichannel output with -10.5 dB Dolby reference headroom (-18 LKFS
 *   equivalent), 115 Hz LFE low-pass cleanup, and a fast linked soft-knee peak limiter (-3.0 dBFS)
 *   so Buds 360 Audio HRTF resonance never clips or muddies dense vocal/chorus climaxes.
 * - Mode 2 (Spatializer / 360 Audio OFF — standard headphones & earbuds):
 *   Renders Apple-Music-style 5.1/7.1 -> 2.0 Acoustic Binaural Spatial Audio from the discrete
 *   channels using genuine ITD delay lines, ILD + contralateral head-shadow filtering, crisp
 *   center-front vocal focus, tight 115 Hz LFE, and subtle out-of-head early surround reflections
 *   (< 20 ms, zero audible echo) followed by a linked soft-knee limiter (-1.5 dBFS).
 */
@UnstableApi
internal class MultichannelHeadroomLimiterProcessor(
    private val isSpatializerActive: () -> Boolean = { false },
) : BaseAudioProcessor() {

    private var spatializerPassthrough: Boolean = false
    private var inputEncoding: Int = C.ENCODING_PCM_16BIT
    private var inputChannels: Int = 0
    private var bytesPerSample: Int = 2

    // Linked soft-knee peak limiter state
    private var envelopeGain: Float = 1.0f
    private var attackCoeff: Float = 0.25f
    private var releaseCoeff: Float = 0.002f

    // 1-pole filter coefficients
    private var lfeLpCoeff: Float = 0.015f
    private var frontShadowLpCoeff: Float = 0.34f
    private var rearShadowLpCoeff: Float = 0.21f
    private var earlyDampLpCoeff: Float = 0.42f
    private var pinnaAirHpCoeff: Float = 0.25f

    // Filter states
    private var lfeLpState: Float = 0f
    private var flShadowState: Float = 0f
    private var frShadowState: Float = 0f
    private var slShadowState: Float = 0f
    private var srShadowState: Float = 0f
    private var earlyLState: Float = 0f
    private var earlyRState: Float = 0f
    private var slAirLpState: Float = 0f
    private var srAirLpState: Float = 0f

    // Circular delay buffers for ITD & out-of-head early surround reflections
    private var flDelayBuf: FloatArray = FloatArray(1)
    private var frDelayBuf: FloatArray = FloatArray(1)
    private var slDelayBuf: FloatArray = FloatArray(1)
    private var srDelayBuf: FloatArray = FloatArray(1)
    private var delayMask: Int = 0
    private var delayWriteIdx: Int = 0

    // Tap offsets in samples
    private var frontItdSamples: Int = 11
    private var rearItdSamples: Int = 26
    private var earlyCrossLSamples: Int = 552
    private var earlyCrossRSamples: Int = 600
    private var earlySameLSamples: Int = 888
    private var earlySameRSamples: Int = 936

    // Reusable per-frame scratch buffer (avoids GC in audio thread)
    private var frameScratch: FloatArray = FloatArray(8)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.channelCount <= 2) {
            return AudioFormat.NOT_SET
        }
        val bps = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT -> 4
            C.ENCODING_PCM_FLOAT -> 4
            else -> return AudioFormat.NOT_SET
        }
        inputEncoding = inputAudioFormat.encoding
        inputChannels = inputAudioFormat.channelCount
        bytesPerSample = bps
        if (frameScratch.size < inputChannels) {
            frameScratch = FloatArray(inputChannels)
        }

        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8_000).toDouble()
        spatializerPassthrough = runCatching { isSpatializerActive() }.getOrDefault(false)

        // Limiter time constants: fast 0.25 ms attack, musical 85 ms release
        attackCoeff = (1.0 - exp(-1.0 / (sr * 0.00025))).toFloat().coerceIn(0.05f, 0.95f)
        releaseCoeff = (1.0 - exp(-1.0 / (sr * 0.085))).toFloat().coerceIn(0.0001f, 0.05f)

        // Acoustic 1-pole filter coefficients
        lfeLpCoeff = onePoleCoeff(115.0, sr)
        frontShadowLpCoeff = onePoleCoeff(3200.0, sr)
        rearShadowLpCoeff = onePoleCoeff(1750.0, sr)
        earlyDampLpCoeff = onePoleCoeff(4200.0, sr)
        pinnaAirHpCoeff = onePoleCoeff(2400.0, sr)

        // Delay line sizing (power-of-two ring buffer covering >= 25 ms)
        frontItdSamples = (sr * 0.00023).roundToInt().coerceAtLeast(1)
        rearItdSamples = (sr * 0.00054).roundToInt().coerceAtLeast(2)
        earlyCrossLSamples = (sr * 0.0115).roundToInt().coerceAtLeast(16)
        earlyCrossRSamples = (sr * 0.0125).roundToInt().coerceAtLeast(18)
        earlySameLSamples = (sr * 0.0185).roundToInt().coerceAtLeast(24)
        earlySameRSamples = (sr * 0.0195).roundToInt().coerceAtLeast(26)

        val minBufSize = (earlySameRSamples + 16).coerceAtLeast(64)
        var ringSize = 64
        while (ringSize < minBufSize) ringSize = ringSize shl 1
        delayMask = ringSize - 1
        if (!spatializerPassthrough) {
            flDelayBuf = FloatArray(ringSize)
            frDelayBuf = FloatArray(ringSize)
            slDelayBuf = FloatArray(ringSize)
            srDelayBuf = FloatArray(ringSize)
        }
        resetDspState()

        val outChannels = if (spatializerPassthrough) inputChannels else 2
        return AudioFormat(inputAudioFormat.sampleRate, outChannels, C.ENCODING_PCM_16BIT)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return
        val channels = inputChannels
        val inBytesPerFrame = channels * bytesPerSample
        if (inBytesPerFrame <= 0) return
        val frameCount = remaining / inBytesPerFrame
        if (frameCount <= 0) return

        val outChannels = if (spatializerPassthrough) channels else 2
        val outputBuffer = replaceOutputBuffer(frameCount * outChannels * 2)
        var pos = inputBuffer.position()

        if (spatializerPassthrough) {
            processSpatializerPassthrough(inputBuffer, outputBuffer, pos, frameCount, channels, inBytesPerFrame)
        } else {
            processBinauralSpatializer(inputBuffer, outputBuffer, pos, frameCount, channels, inBytesPerFrame)
        }

        inputBuffer.position(pos + frameCount * inBytesPerFrame)
        outputBuffer.flip()
    }

    private fun processSpatializerPassthrough(
        inputBuffer: ByteBuffer,
        outputBuffer: ByteBuffer,
        startPos: Int,
        frameCount: Int,
        channels: Int,
        inBytesPerFrame: Int,
    ) {
        var pos = startPos
        var gain = envelopeGain
        var lfeLp = lfeLpState
        val lfeA = lfeLpCoeff
        val scratch = frameScratch

        for (f in 0 until frameCount) {
            var maxAbs = 0f
            for (c in 0 until channels) {
                var s = readNormalizedSample(inputBuffer, pos + c * bytesPerSample)
                if (c == 3 && channels >= 6) {
                    // Tight 115 Hz low-pass + -3 dB trim on LFE prevents Buds 360 Audio climax muddiness
                    lfeLp += (s - lfeLp) * lfeA
                    s = lfeLp * LFE_SPATIAL_TRIM
                }
                scratch[c] = s
                val a = abs(s)
                if (a > maxAbs) maxAbs = a
            }
            val scaledPeak = maxAbs * HEADROOM_SPATIAL_ON
            val targetGain = computeSoftKneeGain(scaledPeak, KNEE_START_SPATIAL_ON, CEILING_SPATIAL_ON)
            gain += if (targetGain < gain) {
                (targetGain - gain) * attackCoeff
            } else {
                (targetGain - gain) * releaseCoeff
            }
            val totalGain = HEADROOM_SPATIAL_ON * gain
            for (c in 0 until channels) {
                outputBuffer.putShort(floatToPcm16(scratch[c] * totalGain))
            }
            pos += inBytesPerFrame
        }

        envelopeGain = gain
        lfeLpState = lfeLp
    }

    private fun processBinauralSpatializer(
        inputBuffer: ByteBuffer,
        outputBuffer: ByteBuffer,
        startPos: Int,
        frameCount: Int,
        channels: Int,
        inBytesPerFrame: Int,
    ) {
        var pos = startPos
        var gain = envelopeGain
        var wIdx = delayWriteIdx
        val mask = delayMask

        val flBuf = flDelayBuf
        val frBuf = frDelayBuf
        val slBuf = slDelayBuf
        val srBuf = srDelayBuf

        var lfeLp = lfeLpState
        var flSh = flShadowState
        var frSh = frShadowState
        var slSh = slShadowState
        var srSh = srShadowState
        var earlyL = earlyLState
        var earlyR = earlyRState
        var slAirLp = slAirLpState
        var srAirLp = srAirLpState

        val lfeA = lfeLpCoeff
        val fShA = frontShadowLpCoeff
        val rShA = rearShadowLpCoeff
        val eDampA = earlyDampLpCoeff
        val airA = pinnaAirHpCoeff

        for (f in 0 until frameCount) {
            val fl = readNormalizedSample(inputBuffer, pos)
            val fr = readNormalizedSample(inputBuffer, pos + bytesPerSample)
            val fc = if (channels >= 3) readNormalizedSample(inputBuffer, pos + 2 * bytesPerSample) else 0f
            val lfeRaw = if (channels >= 4) readNormalizedSample(inputBuffer, pos + 3 * bytesPerSample) else 0f
            val sl = when {
                channels >= 8 -> {
                    val bl = readNormalizedSample(inputBuffer, pos + 4 * bytesPerSample)
                    val sideL = readNormalizedSample(inputBuffer, pos + 6 * bytesPerSample)
                    sideL + bl * 0.75f
                }
                channels >= 5 -> readNormalizedSample(inputBuffer, pos + 4 * bytesPerSample)
                else -> 0f
            }
            val sr = when {
                channels >= 8 -> {
                    val br = readNormalizedSample(inputBuffer, pos + 5 * bytesPerSample)
                    val sideR = readNormalizedSample(inputBuffer, pos + 7 * bytesPerSample)
                    sideR + br * 0.75f
                }
                channels >= 6 -> readNormalizedSample(inputBuffer, pos + 5 * bytesPerSample)
                else -> 0f
            }

            // Write current frame into ITD / early-reflection delay rings
            flBuf[wIdx] = fl
            frBuf[wIdx] = fr
            slBuf[wIdx] = sl
            srBuf[wIdx] = sr

            // 1. Tight sub-bass LFE (115 Hz low-pass)
            lfeLp += (lfeRaw - lfeLp) * lfeA

            // 2. Front L/R (±30°): ipsilateral direct + contralateral ITD (0.23 ms) & head-shadow LP (3.2 kHz)
            val flCrossRaw = flBuf[(wIdx - frontItdSamples) and mask]
            val frCrossRaw = frBuf[(wIdx - frontItdSamples) and mask]
            flSh += (flCrossRaw - flSh) * fShA
            frSh += (frCrossRaw - frSh) * fShA

            // 3. Surround L/R (±110°): ipsilateral wrap-around with subtle pinna air + contralateral ITD (0.54 ms) & deeper head-shadow (1.75 kHz)
            slAirLp += (sl - slAirLp) * airA
            srAirLp += (sr - srAirLp) * airA
            val slPresence = sl + (sl - slAirLp) * 0.16f
            val srPresence = sr + (sr - srAirLp) * 0.16f

            val slCrossRaw = slBuf[(wIdx - rearItdSamples) and mask]
            val srCrossRaw = srBuf[(wIdx - rearItdSamples) and mask]
            slSh += (slCrossRaw - slSh) * rShA
            srSh += (srCrossRaw - srSh) * rShA

            // 4. Out-of-head early spatial reflections (Haas window < 20 ms, zero echo)
            val reflInL = srBuf[(wIdx - earlyCrossRSamples) and mask] * 0.13f -
                slBuf[(wIdx - earlySameLSamples) and mask] * 0.09f +
                frBuf[(wIdx - earlyCrossRSamples) and mask] * 0.03f
            val reflInR = slBuf[(wIdx - earlyCrossLSamples) and mask] * 0.13f -
                srBuf[(wIdx - earlySameRSamples) and mask] * 0.09f +
                flBuf[(wIdx - earlyCrossLSamples) and mask] * 0.03f
            earlyL += (reflInL - earlyL) * eDampA
            earlyR += (reflInR - earlyR) * eDampA

            // 5. Sum binaural ears: crisp center-front vocals + wide front + wrap-around surround
            val outL = fl * 0.86f + frSh * 0.26f + fc * 0.74f + lfeLp * 0.38f + slPresence * 0.96f + srSh * 0.22f + earlyL
            val outR = fr * 0.86f + flSh * 0.26f + fc * 0.74f + lfeLp * 0.38f + srPresence * 0.96f + slSh * 0.22f + earlyR

            // 6. Calibrated headroom + linked soft-knee true-peak limiter (-1.5 dBFS ceiling)
            val peak = maxOf(abs(outL), abs(outR)) * BINAURAL_OUTPUT_GAIN
            val targetGain = computeSoftKneeGain(peak, KNEE_START_BINAURAL, CEILING_BINAURAL)
            gain += if (targetGain < gain) {
                (targetGain - gain) * attackCoeff
            } else {
                (targetGain - gain) * releaseCoeff
            }
            val totalGain = BINAURAL_OUTPUT_GAIN * gain
            outputBuffer.putShort(floatToPcm16(outL * totalGain))
            outputBuffer.putShort(floatToPcm16(outR * totalGain))

            wIdx = (wIdx + 1) and mask
            pos += inBytesPerFrame
        }

        envelopeGain = gain
        delayWriteIdx = wIdx
        lfeLpState = lfeLp
        flShadowState = flSh
        frShadowState = frSh
        slShadowState = slSh
        srShadowState = srSh
        earlyLState = earlyL
        earlyRState = earlyR
        slAirLpState = slAirLp
        srAirLpState = srAirLp
    }

    private fun readNormalizedSample(buffer: ByteBuffer, byteOffset: Int): Float = when (inputEncoding) {
        C.ENCODING_PCM_16BIT -> buffer.getShort(byteOffset).toFloat() * INV_PCM16
        C.ENCODING_PCM_24BIT -> {
            val b0 = buffer.get(byteOffset).toInt() and 0xFF
            val b1 = buffer.get(byteOffset + 1).toInt() and 0xFF
            val b2 = buffer.get(byteOffset + 2).toInt() // sign-extended MSB
            val sample24 = (b2 shl 16) or (b1 shl 8) or b0
            sample24.toFloat() * INV_PCM24
        }
        C.ENCODING_PCM_32BIT -> buffer.getInt(byteOffset).toFloat() * INV_PCM32
        C.ENCODING_PCM_FLOAT -> buffer.getFloat(byteOffset).coerceIn(-4f, 4f)
        else -> 0f
    }

    private fun computeSoftKneeGain(peak: Float, kneeStart: Float, ceiling: Float): Float {
        if (peak <= kneeStart) return 1.0f
        if (peak <= ceiling) {
            val excess = (peak - kneeStart) / (ceiling - kneeStart).coerceAtLeast(1e-4f)
            val compressedPeak = kneeStart + (ceiling - kneeStart) * (excess - 0.35f * excess * excess)
            return (compressedPeak / peak).coerceIn(0.1f, 1.0f)
        }
        return (ceiling / peak).coerceIn(0.05f, 1.0f)
    }

    private fun floatToPcm16(sample: Float): Short =
        (sample * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    private fun onePoleCoeff(cutoffHz: Double, sampleRate: Double): Float =
        (1.0 - exp(-2.0 * PI * cutoffHz / sampleRate)).toFloat().coerceIn(0.001f, 0.99f)

    private fun resetDspState() {
        envelopeGain = 1.0f
        lfeLpState = 0f
        flShadowState = 0f
        frShadowState = 0f
        slShadowState = 0f
        srShadowState = 0f
        earlyLState = 0f
        earlyRState = 0f
        slAirLpState = 0f
        srAirLpState = 0f
        delayWriteIdx = 0
        flDelayBuf.fill(0f)
        frDelayBuf.fill(0f)
        slDelayBuf.fill(0f)
        srDelayBuf.fill(0f)
    }

    override fun onFlush() {
        resetDspState()
    }

    override fun onReset() {
        resetDspState()
    }

    private companion object {
        const val INV_PCM16 = 1f / 32768f
        const val INV_PCM24 = 1f / 8388608f
        const val INV_PCM32 = 1f / 2147483648f

        // Spatializer / Buds 360 Audio ON: -10.5 dB Dolby reference headroom (-18 LKFS equivalent)
        const val HEADROOM_SPATIAL_ON = 0.29853826f
        const val KNEE_START_SPATIAL_ON = 0.5623413f // -5.0 dBFS soft-knee onset
        const val CEILING_SPATIAL_ON = 0.7079458f    // -3.0 dBFS ceiling
        const val LFE_SPATIAL_TRIM = 0.70710677f     // -3.0 dB LFE trim

        // Built-in 5.1 -> 2.0 Binaural Spatializer (Spatializer OFF): calibrated loudness + -1.5 dBFS ceiling
        const val BINAURAL_OUTPUT_GAIN = 0.58f
        const val KNEE_START_BINAURAL = 0.7079458f   // -3.0 dBFS soft-knee onset
        const val CEILING_BINAURAL = 0.8413951f      // -1.5 dBFS ceiling
    }
}
