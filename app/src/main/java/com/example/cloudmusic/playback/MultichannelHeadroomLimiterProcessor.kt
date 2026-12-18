package com.cloudwrist.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Transparent multichannel headroom & linked soft-knee peak limiter for 5.1 / Dolby Atmos (E-AC-3 JOC)
 * streams decoded via Media3 / Jellyfin FFmpeg AudioRenderer.
 *
 * - Completely bypassed (bit-exact passthrough) for mono/stereo (<= 2 channels).
 * - For multichannel PCM (> 2 channels), applies -3.5 dB downmix headroom plus a fast-attack,
 *   gentle-release channel-linked peak limiter (-1.0 dBFS ceiling) so simultaneous climax peaks
 *   never hard-clip when rendered by Android Spatializer or AudioFlinger 5.1->2.0 downmixing.
 */
@UnstableApi
internal class MultichannelHeadroomLimiterProcessor : BaseAudioProcessor() {

    private var envelopeGain: Float = 1.0f
    private var attackCoeff: Float = 0.25f
    private var releaseCoeff: Float = 0.002f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        // Stereo and mono tracks bypass this processor completely for bit-exact output.
        if (inputAudioFormat.channelCount <= 2) {
            return AudioFormat.NOT_SET
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET
        }
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8_000).toDouble()
        // ~0.5 ms fast attack to catch vocal/drum transients before clipping; ~90 ms smooth release
        attackCoeff = (1.0 - exp(-1.0 / (sr * 0.0005))).toFloat().coerceIn(0.05f, 0.95f)
        releaseCoeff = (1.0 - exp(-1.0 / (sr * 0.090))).toFloat().coerceIn(0.0001f, 0.05f)
        envelopeGain = 1.0f
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return
        val channels = inputAudioFormat.channelCount
        val bytesPerFrame = channels * 2
        if (bytesPerFrame <= 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val frameCount = remaining / bytesPerFrame
        var pos = inputBuffer.position()
        var gain = envelopeGain

        for (f in 0 until frameCount) {
            var maxAbs = 0f
            for (c in 0 until channels) {
                val sample = inputBuffer.getShort(pos + c * 2).toFloat()
                val a = abs(sample)
                if (a > maxAbs) maxAbs = a
            }
            val scaledPeak = (maxAbs * HEADROOM_GAIN) / 32768f
            val targetGain = if (scaledPeak > CEILING_LINEAR) {
                CEILING_LINEAR / scaledPeak
            } else {
                1.0f
            }
            gain += if (targetGain < gain) {
                (targetGain - gain) * attackCoeff
            } else {
                (targetGain - gain) * releaseCoeff
            }
            val totalGain = HEADROOM_GAIN * gain
            for (c in 0 until channels) {
                val sample = inputBuffer.getShort(pos + c * 2).toFloat() * totalGain
                val clamped = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                outputBuffer.putShort(clamped)
            }
            pos += bytesPerFrame
        }

        // Copy any trailing partial bytes defensively (normally 0)
        val consumed = frameCount * bytesPerFrame
        if (consumed < remaining) {
            for (i in consumed until remaining) {
                outputBuffer.put(inputBuffer.get(inputBuffer.position() + i))
            }
        }
        inputBuffer.position(inputBuffer.limit())
        envelopeGain = gain
        outputBuffer.flip()
    }

    override fun onFlush() {
        envelopeGain = 1.0f
    }

    override fun onReset() {
        envelopeGain = 1.0f
    }

    private companion object {
        // -3.5 dB headroom so 5.1 -> 2.0 AudioFlinger/Dolby summation stays below 0 dBFS
        const val HEADROOM_GAIN = 0.6683439f
        // -1.0 dBFS linked peak ceiling
        const val CEILING_LINEAR = 0.8912509f
    }
}
