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
        // -10.5 dB headroom keeps full-scale 6ch input around ~9780 (< 11500), never clipping 360 Audio
        assertTrue("Expected Spatializer-ON (-10.5 dB) peak in 7000..11500, got $maxObserved", maxObserved in 7000..11500)
    }

    @Test
    fun spatializerOffRendersBinauralStereoWithSurroundSeparation() {
        val processor = MultichannelHeadroomLimiterProcessor { false }
        val outFmt = processor.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_FLOAT))
        processor.flush()
        assertTrue(processor.isActive)
        assertEquals(2, outFmt.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, outFmt.encoding)

        // Feed a pure Surround-Left (ch 4) impulse/tone to verify binaural ILD/ITD lateralization
        val frames = 256
        val input = ByteBuffer.allocateDirect(frames * 6 * 4).order(ByteOrder.nativeOrder())
        for (f in 0 until frames) {
            val tone = kotlin.math.sin(2.0 * Math.PI * 1000.0 * f / 48_000.0).toFloat() * 0.8f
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
        assertEquals(frames * 2 * 2, out.remaining())
        var leftEnergy = 0.0
        var rightEnergy = 0.0
        var peak = 0
        while (out.hasRemaining()) {
            val l = out.short.toInt()
            val r = out.short.toInt()
            leftEnergy += l.toDouble() * l.toDouble()
            rightEnergy += r.toDouble() * r.toDouble()
            peak = maxOf(peak, abs(l), abs(r))
        }
        assertTrue("Expected audible binaural output, peak=$peak", peak in 4000..29000)
        assertTrue(
            "Expected strong Surround-Left lateralization (leftEnergy > 4x rightEnergy), got L=$leftEnergy R=$rightEnergy",
            leftEnergy > rightEnergy * 4.0,
        )
    }
}
