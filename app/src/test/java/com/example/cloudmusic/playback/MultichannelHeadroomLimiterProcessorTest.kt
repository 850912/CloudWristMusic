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
        val processor = MultichannelHeadroomLimiterProcessor()
        processor.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        assertFalse(processor.isActive)
    }

    @Test
    fun multichannelFullScalePeakIsAttenuatedWithoutClipping() {
        val processor = MultichannelHeadroomLimiterProcessor()
        processor.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        processor.flush()
        assertTrue(processor.isActive)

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

        processor.queueInput(input)
        val out = processor.output
        assertEquals(frames * 6 * 2, out.remaining())

        var maxObserved = 0
        while (out.hasRemaining()) {
            val s = out.short.toInt()
            val a = abs(s)
            if (a > maxObserved) maxObserved = a
        }
        // Must stay comfortably below 0 dBFS (32767) with headroom applied (~21900)
        assertTrue("Expected attenuated peak < 26000, got $maxObserved", maxObserved in 15000..26000)
    }
}
