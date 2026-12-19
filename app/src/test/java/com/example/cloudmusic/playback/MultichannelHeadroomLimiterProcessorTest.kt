package com.cloudwrist.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@UnstableApi
class MultichannelHeadroomLimiterProcessorTest {

    @Test
    fun stereoInputIsBypassedCompletely() {
        val processor = MultichannelHeadroomLimiterProcessor { true }
        processor.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        assertFalse(processor.isActive)
    }

    @Test
    fun spatializerOnPreserves6chWithReferenceHeadroomAndNoClipping() {
        val processor = MultichannelHeadroomLimiterProcessor { true }
        val outFmt = processor.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        processor.flush()
        assertTrue(processor.isActive)
        assertEquals(6, outFmt.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, outFmt.encoding)

        val frames = 128
        val input = ByteBuffer.allocateDirect(frames * 6 * 2).order(ByteOrder.nativeOrder())
        for (f in 0 until frames) {
            input.putShort(32767)
            input.putShort(-32767)
            input.putShort(32767)
            input.putShort(32767)
            input.putShort(32767)
            input.putShort(-32767)
        }
        input.flip()
        processor.queueInput(input)
        val out = processor.output
        assertEquals(frames * 6 * 2, out.remaining())
        var maxObserved = 0
        while (out.hasRemaining()) {
            val a = abs(out.short.toInt())
            if (a > maxObserved) maxObserved = a
        }
        // -9.5 dB headroom + 1.14x surround polish keeps full-scale 6ch peaks cleanly around ~12500 (< 14500)
        assertTrue("Expected Spatializer-ON peak in 8000..14500, got $maxObserved", maxObserved in 8000..14500)
    }

    @Test
    fun spatializerOffRendersAppleStyleBinauralStereoWithSurroundLateralizationAndExternalization() {
        val processor = MultichannelHeadroomLimiterProcessor { false }
        val outFmt = processor.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_FLOAT))
        processor.flush()
        assertTrue(processor.isActive)
        assertEquals(2, outFmt.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, outFmt.encoding)

        // Feed 1024 frames of Surround-Left (ch 4) tone + 512 frames of silence to verify both lateralization & diffused room tail
        val toneFrames = 1024
        val tailFrames = 512
        val totalFrames = toneFrames + tailFrames
        val input = ByteBuffer.allocateDirect(totalFrames * 6 * 4).order(ByteOrder.nativeOrder())
        for (f in 0 until totalFrames) {
            val tone = if (f < toneFrames) {
                kotlin.math.sin(2.0 * Math.PI * 1000.0 * f / 48_000.0).toFloat() * 0.75f
            } else 0f
            input.putFloat(0f)   // FL
            input.putFloat(0f)   // FR
            input.putFloat(0f)   // FC
            input.putFloat(0f)   // LFE
            input.putFloat(tone) // SL
            input.putFloat(0f)   // SR
        }
        input.flip()
        processor.queueInput(input)
        val out = processor.output
        assertEquals(totalFrames * 2 * 2, out.remaining())
        var leftEnergy = 0.0
        var rightEnergy = 0.0
        var tailPeak = 0
        var peak = 0
        for (f in 0 until totalFrames) {
            val l = out.short.toInt()
            val r = out.short.toInt()
            if (f < toneFrames) {
                leftEnergy += l.toDouble() * l.toDouble()
                rightEnergy += r.toDouble() * r.toDouble()
            } else {
                tailPeak = maxOf(tailPeak, abs(l), abs(r))
            }
            peak = maxOf(peak, abs(l), abs(r))
        }
        assertTrue("Expected audible clip-free binaural output, peak=$peak", peak in 8000..30000)
        assertTrue(
            "Expected strong Surround-Left lateralization (leftEnergy > 4x rightEnergy), got L=$leftEnergy R=$rightEnergy",
            leftEnergy > rightEnergy * 4.0,
        )
        assertTrue("Expected subtle diffused room externalization tail, got tailPeak=$tailPeak", tailPeak > 200)
    }
}
