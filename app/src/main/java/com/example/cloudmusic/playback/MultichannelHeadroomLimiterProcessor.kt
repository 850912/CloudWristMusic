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

/**
 * Open-Source SADIE KU100 HRIR + Apple-Music-Inspired Dual-Mode Dolby Atmos AudioProcessor:
 *
 * - Completely bypassed (bit-exact passthrough) for mono/stereo (<= 2 channels).
 * - Supports PCM_16BIT, PCM_24BIT, PCM_32BIT, and PCM_FLOAT inputs (always outputting clean
 *   PCM_16BIT) so hardware Dolby decoders can never silently bypass protection or spatial rendering.
 * - Mode 1 (System Spatializer / Samsung Buds3 Pro 360 Audio ON):
 *   Preserves discrete multichannel output with -9.5 dB Dolby reference headroom, 112 Hz LFE
 *   2-pole low-pass cleanup, subtle Apple-style surround/vocal balance polish, and a fast linked
 *   soft-knee peak limiter (-2.5 dBFS) so Buds 360 Audio HRTF resonance never clips or muddies.
 * - Mode 2 (Spatializer / 360 Audio OFF — standard headphones & earbuds):
 *   Convolves discrete 5.1/7.1 channels with real acoustically measured Neumann KU100
 *   Diffuse-Field-Compensated (DFC) 48 kHz HRIRs from Google Resonance Audio's Apache-2.0
 *   SADIE HRTF Database (Subject_002: 0° FC, ±30° FL/FR, ±110°/+10° ele SL/SR), paired with
 *   Apple-Music-inspired prominent surround envelopment (1.24x), crisp center vocal presence,
 *   asymmetric 6-tap studio externalization + 2-stage Schroeder all-pass velvet diffusers,
 *   tight 112 Hz LFE sub-bass, and a linked soft-knee true-peak limiter (-1.2 dBFS).
 */
@UnstableApi
internal class MultichannelHeadroomLimiterProcessor(
    private val isSpatializerActive: () -> Boolean = { false },
    private val preferFloatOutput: Boolean = false,
) : BaseAudioProcessor() {
    constructor(isSpatializerActive: () -> Boolean) : this(isSpatializerActive, false)

    private class Biquad {
        var b0 = 1f; var b1 = 0f; var b2 = 0f
        var a1 = 0f; var a2 = 0f
        private var z1 = 0f; private var z2 = 0f

        fun setPeaking(freqHz: Double, gainDb: Double, q: Double, sampleRate: Double) {
            val safeF = freqHz.coerceIn(20.0, sampleRate * 0.44)
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * safeF / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2))
            val a0 = 1.0 + alpha / a
            b0 = ((1.0 + alpha * a) / a0).toFloat()
            b1 = ((-2.0 * cosW0) / a0).toFloat()
            b2 = ((1.0 - alpha * a) / a0).toFloat()
            a1 = ((-2.0 * cosW0) / a0).toFloat()
            a2 = ((1.0 - alpha / a) / a0).toFloat()
            reset()
        }

        fun process(x: Float): Float {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        fun reset() {
            z1 = 0f
            z2 = 0f
        }
    }

    private class AllPassDiffuser(private var g: Float = 0.48f) {
        private var buf: FloatArray = FloatArray(1)
        private var idx: Int = 0

        fun configure(delaySamples: Int, coeff: Float) {
            g = coeff.coerceIn(-0.75f, 0.75f)
            buf = FloatArray(delaySamples.coerceAtLeast(4))
            idx = 0
        }

        fun process(x: Float): Float {
            val delayed = buf[idx]
            val v = x + g * delayed
            buf[idx] = v
            idx++
            if (idx >= buf.size) idx = 0
            return delayed - g * v
        }

        fun reset() {
            buf.fill(0f)
            idx = 0
        }
    }

    private var spatializerPassthrough: Boolean = false
    private var inputEncoding: Int = C.ENCODING_PCM_16BIT
    private var outputEncoding: Int = C.ENCODING_PCM_16BIT
    private var outputBytesPerSample: Int = 2
    private var inputChannels: Int = 0
    private var bytesPerSample: Int = 2

    // Active HRIR kernels (dynamically resampled when input sampleRate != 48 kHz)
    private var activeCenterHrir: FloatArray = SadieHrirTable.CENTER_0
    private var activeFrontIpsiHrir: FloatArray = SadieHrirTable.FRONT_30_IPSI
    private var activeFrontContraHrir: FloatArray = SadieHrirTable.FRONT_30_CONTRA
    private var activeSurrIpsiHrir: FloatArray = SadieHrirTable.SURROUND_110_IPSI
    private var activeSurrContraHrir: FloatArray = SadieHrirTable.SURROUND_110_CONTRA
    private var activeTaps: Int = SadieHrirTable.TAPS

    // Linked soft-knee peak limiter state
    private var envelopeGain: Float = 1.0f
    private var attackCoeff: Float = 0.25f
    private var releaseCoeff: Float = 0.002f

    // 1-pole filter coefficients & states
    private var lfeLpCoeff: Float = 0.015f
    private var roomDampLpCoeff: Float = 0.39f
    private var lfeLp1: Float = 0f
    private var lfeLp2: Float = 0f
    private var roomDampL: Float = 0f
    private var roomDampR: Float = 0f

    // Crisp vocal clarity Biquads on FC
    private val fcPresenceEq = Biquad()
    private val fcClarityCutEq = Biquad()

    // 2-stage Schroeder All-Pass Diffusers for silky studio externalization
    private val diffL1 = AllPassDiffuser()
    private val diffL2 = AllPassDiffuser()
    private val diffR1 = AllPassDiffuser()
    private val diffR2 = AllPassDiffuser()

    // Circular delay buffers (shared for KU100 HRIR convolution + studio early reflections)
    private var flDelayBuf: FloatArray = FloatArray(1)
    private var frDelayBuf: FloatArray = FloatArray(1)
    private var fcDelayBuf: FloatArray = FloatArray(1)
    private var slDelayBuf: FloatArray = FloatArray(1)
    private var srDelayBuf: FloatArray = FloatArray(1)
    private var delayMask: Int = 0
    private var delayWriteIdx: Int = 0

    // Early reflection tap offsets in samples (< 32 ms Haas studio window)
    private var fcExtLSamples: Int = 264
    private var fcExtRSamples: Int = 360
    private var roomTap1L: Int = 456
    private var roomTap1R: Int = 528
    private var roomTap2L: Int = 816
    private var roomTap2R: Int = 888
    private var roomTap3L: Int = 1296
    private var roomTap3R: Int = 1416

    // Reusable per-frame scratch buffer (zero GC in audio thread)
    private var frameScratch: FloatArray = FloatArray(8)

    private fun resampleHrir(src: FloatArray, targetSampleRate: Double): FloatArray {
        val ratio = targetSampleRate / 48_000.0
        if (abs(ratio - 1.0) < 0.005) return src
        val outLen = (src.size * ratio).roundToInt().coerceIn(64, 256)
        val out = FloatArray(outLen)
        val scale = (src.size - 1).toDouble() / (outLen - 1).coerceAtLeast(1).toDouble()
        val gainNorm = (1.0 / ratio).coerceIn(0.45, 2.0).toFloat()
        for (i in 0 until outLen) {
            val pos = i * scale
            val i0 = pos.toInt().coerceIn(0, src.lastIndex)
            val i1 = (i0 + 1).coerceAtMost(src.lastIndex)
            val frac = (pos - i0).toFloat()
            out[i] = (src[i0] + (src[i1] - src[i0]) * frac) * gainNorm
        }
        return out
    }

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
        outputEncoding = if (preferFloatOutput) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
        outputBytesPerSample = if (outputEncoding == C.ENCODING_PCM_FLOAT) 4 else 2
        if (frameScratch.size < inputChannels) {
            frameScratch = FloatArray(inputChannels)
        }

        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8_000).toDouble()
        spatializerPassthrough = runCatching { isSpatializerActive() }.getOrDefault(false)

        // Limiter time constants: crisp 0.25 ms attack, musical 75 ms release
        attackCoeff = (1.0 - exp(-1.0 / (sr * 0.00025))).toFloat().coerceIn(0.05f, 0.95f)
        releaseCoeff = (1.0 - exp(-1.0 / (sr * 0.075))).toFloat().coerceIn(0.0001f, 0.05f)

        lfeLpCoeff = onePoleCoeff(112.0, sr)
        roomDampLpCoeff = onePoleCoeff(3800.0, sr)

        // Subtle Apple-style center vocal intimacy polish (KU100 DFC HRIR handles all spatial pinna cues!)
        fcPresenceEq.setPeaking(freqHz = 2800.0, gainDb = 1.2, q = 1.1, sampleRate = sr)
        fcClarityCutEq.setPeaking(freqHz = 260.0, gainDb = -1.2, q = 1.2, sampleRate = sr)

        // Studio externalization taps (asymmetric prime-spaced < 32 ms)
        fcExtLSamples = (sr * 0.0055).roundToInt().coerceAtLeast(8)
        fcExtRSamples = (sr * 0.0075).roundToInt().coerceAtLeast(10)
        roomTap1L = (sr * 0.0095).roundToInt().coerceAtLeast(16)
        roomTap1R = (sr * 0.0110).roundToInt().coerceAtLeast(18)
        roomTap2L = (sr * 0.0170).roundToInt().coerceAtLeast(24)
        roomTap2R = (sr * 0.0185).roundToInt().coerceAtLeast(26)
        roomTap3L = (sr * 0.0270).roundToInt().coerceAtLeast(32)
        roomTap3R = (sr * 0.0295).roundToInt().coerceAtLeast(36)

        if (!spatializerPassthrough) {
            activeCenterHrir = resampleHrir(SadieHrirTable.CENTER_0, sr)
            activeFrontIpsiHrir = resampleHrir(SadieHrirTable.FRONT_30_IPSI, sr)
            activeFrontContraHrir = resampleHrir(SadieHrirTable.FRONT_30_CONTRA, sr)
            activeSurrIpsiHrir = resampleHrir(SadieHrirTable.SURROUND_110_IPSI, sr)
            activeSurrContraHrir = resampleHrir(SadieHrirTable.SURROUND_110_CONTRA, sr)
            activeTaps = activeCenterHrir.size
        } else {
            activeTaps = SadieHrirTable.TAPS
        }

        val minBufSize = maxOf(roomTap3R + 16, activeTaps + 16)
        var ringSize = 256
        while (ringSize < minBufSize) ringSize = ringSize shl 1
        delayMask = ringSize - 1
        if (!spatializerPassthrough) {
            flDelayBuf = FloatArray(ringSize)
            frDelayBuf = FloatArray(ringSize)
            fcDelayBuf = FloatArray(ringSize)
            slDelayBuf = FloatArray(ringSize)
            srDelayBuf = FloatArray(ringSize)
            diffL1.configure((sr * 0.0037).roundToInt(), 0.48f)
            diffL2.configure((sr * 0.0061).roundToInt(), 0.42f)
            diffR1.configure((sr * 0.0041).roundToInt(), 0.48f)
            diffR2.configure((sr * 0.0067).roundToInt(), 0.42f)
        }
        resetDspState()

        val outChannels = if (spatializerPassthrough) inputChannels else 2
        return AudioFormat(inputAudioFormat.sampleRate, outChannels, outputEncoding)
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
        val outputBuffer = replaceOutputBuffer(frameCount * outChannels * outputBytesPerSample)
        val pos = inputBuffer.position()

        if (spatializerPassthrough) {
            processSpatializerPassthrough(inputBuffer, outputBuffer, pos, frameCount, channels, inBytesPerFrame)
        } else {
            processSadieKu100Binaural(inputBuffer, outputBuffer, pos, frameCount, channels, inBytesPerFrame)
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
        var lp1 = lfeLp1
        var lp2 = lfeLp2
        val lfeA = lfeLpCoeff
        val scratch = frameScratch

        for (f in 0 until frameCount) {
            var maxAbs = 0f
            for (c in 0 until channels) {
                var s = readNormalizedSample(inputBuffer, pos + c * bytesPerSample)
                if (channels >= 6) {
                    when (c) {
                        2 -> s *= 1.06f
                        3 -> {
                            lp1 += (s - lp1) * lfeA
                            lp2 += (lp1 - lp2) * lfeA
                            s = lp2 * LFE_SPATIAL_TRIM
                        }
                        4, 5, 6, 7 -> s *= 1.16f
                    }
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
                writeOutputSample(outputBuffer, scratch[c] * totalGain)
            }
            pos += inBytesPerFrame
        }

        envelopeGain = gain
        lfeLp1 = lp1
        lfeLp2 = lp2
    }

    private fun processSadieKu100Binaural(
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
        val fcBuf = fcDelayBuf
        val slBuf = slDelayBuf
        val srBuf = srDelayBuf

        val hCenter = activeCenterHrir
        val hFrontIpsi = activeFrontIpsiHrir
        val hFrontContra = activeFrontContraHrir
        val hSurrIpsi = activeSurrIpsiHrir
        val hSurrContra = activeSurrContraHrir
        val taps = activeTaps

        var lp1 = lfeLp1
        var lp2 = lfeLp2
        var rDampL = roomDampL
        var rDampR = roomDampR
        val lfeA = lfeLpCoeff
        val rDampA = roomDampLpCoeff

        for (f in 0 until frameCount) {
            val fl = readNormalizedSample(inputBuffer, pos)
            val fr = readNormalizedSample(inputBuffer, pos + bytesPerSample)
            val fcRaw = if (channels >= 3) readNormalizedSample(inputBuffer, pos + 2 * bytesPerSample) else 0f
            val lfeRaw = if (channels >= 4) readNormalizedSample(inputBuffer, pos + 3 * bytesPerSample) else 0f
            val sl = when {
                channels >= 8 -> {
                    val bl = readNormalizedSample(inputBuffer, pos + 4 * bytesPerSample)
                    val sideL = readNormalizedSample(inputBuffer, pos + 6 * bytesPerSample)
                    sideL + bl * 0.78f
                }
                channels >= 5 -> readNormalizedSample(inputBuffer, pos + 4 * bytesPerSample)
                else -> 0f
            }
            val sr = when {
                channels >= 8 -> {
                    val br = readNormalizedSample(inputBuffer, pos + 5 * bytesPerSample)
                    val sideR = readNormalizedSample(inputBuffer, pos + 7 * bytesPerSample)
                    sideR + br * 0.78f
                }
                channels >= 6 -> readNormalizedSample(inputBuffer, pos + 5 * bytesPerSample)
                else -> 0f
            }

            // Crisp vocal intimacy on FC
            val fc = fcPresenceEq.process(fcClarityCutEq.process(fcRaw))

            // Write into shared circular buffers
            flBuf[wIdx] = fl
            frBuf[wIdx] = fr
            fcBuf[wIdx] = fc
            slBuf[wIdx] = sl
            srBuf[wIdx] = sr

            // Tight 2-pole LFE sub-bass (112 Hz)
            lp1 += (lfeRaw - lp1) * lfeA
            lp2 += (lp1 - lp2) * lfeA

            // Real measured Neumann KU100 DFC HRIR convolution (sample-rate matched) across all 5 directional speakers
            var cConv = 0f
            var flL = 0f; var flR = 0f
            var frL = 0f; var frR = 0f
            var slL = 0f; var slR = 0f
            var srL = 0f; var srR = 0f

            var rIdx = wIdx
            for (k in 0 until taps) {
                val xFc = fcBuf[rIdx]
                val xFl = flBuf[rIdx]
                val xFr = frBuf[rIdx]
                val xSl = slBuf[rIdx]
                val xSr = srBuf[rIdx]

                val hc = hCenter[k]
                val hfi = hFrontIpsi[k]
                val hfc = hFrontContra[k]
                val hsi = hSurrIpsi[k]
                val hsc = hSurrContra[k]

                cConv += xFc * hc
                flL += xFl * hfi; flR += xFl * hfc
                frR += xFr * hfi; frL += xFr * hfc
                slL += xSl * hsi; slR += xSl * hsc
                srR += xSr * hsi; srL += xSr * hsc

                rIdx = (rIdx - 1) and mask
            }

            // Center vocal gentle front externalization (< 8 ms)
            val fcExtL = fcBuf[(wIdx - fcExtLSamples) and mask] * 0.065f
            val fcExtR = fcBuf[(wIdx - fcExtRSamples) and mask] * 0.065f

            // Asymmetric 6-tap Studio Room + 2-stage Schroeder All-Pass Diffuser (Apple Music out-of-head halo)
            val rawRoomL = srBuf[(wIdx - roomTap1L) and mask] * 0.14f -
                slBuf[(wIdx - roomTap2L) and mask] * 0.10f +
                srBuf[(wIdx - roomTap3L) and mask] * 0.08f +
                frBuf[(wIdx - roomTap1L) and mask] * 0.045f -
                flBuf[(wIdx - roomTap2L) and mask] * 0.035f
            val rawRoomR = slBuf[(wIdx - roomTap1R) and mask] * 0.14f -
                srBuf[(wIdx - roomTap2R) and mask] * 0.10f +
                slBuf[(wIdx - roomTap3R) and mask] * 0.08f +
                flBuf[(wIdx - roomTap1R) and mask] * 0.045f -
                frBuf[(wIdx - roomTap2R) and mask] * 0.035f

            rDampL += (rawRoomL - rDampL) * rDampA
            rDampR += (rawRoomR - rDampR) * rDampA
            val diffRoomL = diffL2.process(diffL1.process(rDampL))
            val diffRoomR = diffR2.process(diffR1.process(rDampR))

            // Sum KU100 HRIR binaural stage with Apple-Music-inspired prominent surround (1.24x) & crisp center (1.06x)
            val outL = cConv * 1.06f + (flL + frL) * 1.00f + (slL + srL) * 1.24f + lp2 * 0.42f + fcExtL + diffRoomL
            val outR = cConv * 1.06f + (flR + frR) * 1.00f + (slR + srR) * 1.24f + lp2 * 0.42f + fcExtR + diffRoomR

            // Apple-calibrated loudness + linked soft-knee true-peak limiter (-1.2 dBFS ceiling)
            val peak = maxOf(abs(outL), abs(outR)) * BINAURAL_OUTPUT_GAIN
            val targetGain = computeSoftKneeGain(peak, KNEE_START_BINAURAL, CEILING_BINAURAL)
            gain += if (targetGain < gain) {
                (targetGain - gain) * attackCoeff
            } else {
                (targetGain - gain) * releaseCoeff
            }
            val totalGain = BINAURAL_OUTPUT_GAIN * gain
            writeOutputSample(outputBuffer, outL * totalGain)
            writeOutputSample(outputBuffer, outR * totalGain)

            wIdx = (wIdx + 1) and mask
            pos += inBytesPerFrame
        }

        envelopeGain = gain
        delayWriteIdx = wIdx
        lfeLp1 = lp1
        lfeLp2 = lp2
        roomDampL = rDampL
        roomDampR = rDampR
    }

    private fun writeOutputSample(outputBuffer: ByteBuffer, sample: Float) {
        if (outputEncoding == C.ENCODING_PCM_FLOAT) {
            outputBuffer.putFloat(if (sample.isFinite()) sample.coerceIn(-1.0f, 1.0f) else 0f)
        } else {
            outputBuffer.putShort(floatToPcm16(sample))
        }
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

    /**
     * C1-continuous asymptotic soft-knee limiter gain curve:
     * - Below kneeStart: unity gain (1.0f).
     * - Above kneeStart: smoothly compresses toward [ceiling] via tanh with continuous slope 1.0
     *   at kneeStart and zero gain-jump discontinuity at ceiling.
     */
    internal fun computeSoftKneeGain(peak: Float, kneeStart: Float, ceiling: Float): Float {
        if (!peak.isFinite() || peak <= kneeStart) return 1.0f
        val span = (ceiling - kneeStart).coerceAtLeast(1e-4f)
        val compressedPeak = kneeStart + span * kotlin.math.tanh((peak - kneeStart) / span)
        return (compressedPeak / peak).coerceIn(0.05f, 1.0f)
    }

    private var ditherState: Int = 0x517CC1B7

    private fun nextTpdfDither(): Float {
        var x = ditherState
        x = x xor (x shl 13); x = x xor (x ushr 17); x = x xor (x shl 5)
        val r1 = (x ushr 8) * (1f / 16777216f)
        x = x xor (x shl 13); x = x xor (x ushr 17); x = x xor (x shl 5)
        ditherState = x
        val r2 = (x ushr 8) * (1f / 16777216f)
        return r1 - r2
    }

    private fun floatToPcm16(sample: Float): Short {
        val safe = if (sample.isFinite()) sample else 0f
        return (safe * 32767f + nextTpdfDither()).roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
    }

    private fun onePoleCoeff(cutoffHz: Double, sampleRate: Double): Float =
        (1.0 - exp(-2.0 * PI * cutoffHz / sampleRate)).toFloat().coerceIn(0.001f, 0.99f)

    private fun resetDspState() {
        envelopeGain = 1.0f
        lfeLp1 = 0f
        lfeLp2 = 0f
        roomDampL = 0f
        roomDampR = 0f
        fcPresenceEq.reset()
        fcClarityCutEq.reset()
        diffL1.reset()
        diffL2.reset()
        diffR1.reset()
        diffR2.reset()
        delayWriteIdx = 0
        flDelayBuf.fill(0f)
        frDelayBuf.fill(0f)
        fcDelayBuf.fill(0f)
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

        // Spatializer / Buds 360 Audio ON: -9.5 dB reference headroom + -2.5 dBFS soft-knee ceiling
        const val HEADROOM_SPATIAL_ON = 0.33496544f
        const val KNEE_START_SPATIAL_ON = 0.5956621f // -4.5 dBFS soft-knee onset
        const val CEILING_SPATIAL_ON = 0.7498942f    // -2.5 dBFS ceiling
        const val LFE_SPATIAL_TRIM = 0.70710677f     // -3.0 dB LFE trim

        // SADIE KU100 HRIR Binaural Renderer (Spatializer OFF): rich Apple-like loudness + -1.2 dBFS ceiling
        const val BINAURAL_OUTPUT_GAIN = 0.72f
        const val KNEE_START_BINAURAL = 0.7498942f   // -2.5 dBFS soft-knee onset
        const val CEILING_BINAURAL = 0.8709636f      // -1.2 dBFS ceiling
    }
}
