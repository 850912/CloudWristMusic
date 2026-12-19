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
    fun multichannelFullScalePeakIsAttenuatedWithoutClipping() {
        val processorOff = MultichannelHeadroomLimiterProcessor { false }
        processorOff.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        processorOff.flush()
        assertTrue(processorOff.isActive)

        val processorOn = MultichannelHeadroomLimiterProcessor { true }
        processorOn.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        processorOn.flush()
        assertTrue(processorOn.isActive)

        fun runPeak(proc: MultichannelHeadroomLimiterProcessor): Int {
            val frames = 128
            val input = ByteBuffer.allocateDirect(frames * 6 * 2).order(ByteOrder.nativeOrder())
            for (f in 0 until frames) {
                input.putShort(32767)
                input.putShort(-32767)
                input.putShort(32767)
                input.putShort(16384)
                input.putShort(32767)
                input.putShort(-16384)
            }
            input.flip()
            proc.queueInput(input)
            val out = proc.output
            assertEquals(frames * 6 * 2, out.remaining())
            var maxObserved = 0
            while (out.hasRemaining()) {
                val a = abs(out.short.toInt())
                if (a > maxObserved) maxObserved = a
            }
            return maxObserved
        }

        val maxOff = runPeak(processorOff)
        val maxOn = runPeak(processorOn)
        assertTrue("Expected Spatializer-OFF peak < 28000, got $maxOff", maxOff in 20000..28000)
        assertTrue("Expected Spatializer-ON (-6dB) peak < 18000, got $maxOn", maxOn in 12000..18000)
    }
}
