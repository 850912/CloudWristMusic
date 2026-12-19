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
 * streams decoded via Android's native hardware Dolby decoder (preserving full JOC spatial objects).
 *
 * - Completely bypassed (bit-exact passthrough) for mono/stereo (<= 2 channels).
 * - For multichannel PCM (> 2 channels):
 *   - When system Spatializer / Samsung Buds 360 Audio is active, applies -6.0 dB headroom +
 *     linked soft-knee peak limiting (-1.5 dBFS) to absorb HRTF resonance boosts (+4~6 dB)
 *     without hard clipping on vocal/chorus climaxes.
 *   - When Spatializer is off, applies gentle -2.0 dB headroom + linked peak limiting (-1.0 dBFS).
 */
@UnstableApi
internal class MultichannelHeadroomLimiterProcessor(
    private val isSpatializerActive: () -> Boolean = { false },
) : BaseAudioProcessor() {

    private var envelopeGain: Float = 1.0f
    private var attackCoeff: Float = 0.25f
    private var releaseCoeff: Float = 0.002f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.channelCount <= 2) {
            return AudioFormat.NOT_SET
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET
        }
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8_000).toDouble()
        attackCoeff = (1.0 - exp(-1.0 / (sr * 0.0004))).toFloat().coerceIn(0.05f, 0.95f)
        releaseCoeff = (1.0 - exp(-1.0 / (sr * 0.095))).toFloat().coerceIn(0.0001f, 0.05f)
        envelopeGain = 1.0f
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return
        val channels = inputAudioFormat.channelCount
        val bytesPerFrame = channels * 2
        if (bytesPerFrame <= 0) return

        val spatialActive = runCatching { isSpatializerActive() }.getOrDefault(false)
        val headroomGain = if (spatialActive) HEADROOM_SPATIAL_ON else HEADROOM_SPATIAL_OFF
        val ceilingLinear = if (spatialActive) CEILING_SPATIAL_ON else CEILING_SPATIAL_OFF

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
            val scaledPeak = (maxAbs * headroomGain) / 32768f
            val targetGain = if (scaledPeak > ceilingLinear) {
                ceilingLinear / scaledPeak
            } else {
                1.0f
            }
            gain += if (targetGain < gain) {
                (targetGain - gain) * attackCoeff
            } else {
                (targetGain - gain) * releaseCoeff
            }
            val totalGain = headroomGain * gain
            for (c in 0 until channels) {
                val sample = inputBuffer.getShort(pos + c * 2).toFloat() * totalGain
                val clamped = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                outputBuffer.putShort(clamped)
            }
            pos += bytesPerFrame
        }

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
        // -6.0 dB headroom when Buds 360 Audio / Android Spatializer HRTF is active
        const val HEADROOM_SPATIAL_ON = 0.5011872f
        const val CEILING_SPATIAL_ON = 0.8413951f
        // -2.0 dB gentle headroom when Spatializer is off
        const val HEADROOM_SPATIAL_OFF = 0.7943282f
        const val CEILING_SPATIAL_OFF = 0.8912509f
    }
}
