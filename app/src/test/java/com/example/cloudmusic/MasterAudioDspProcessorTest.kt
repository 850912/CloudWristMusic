package com.cloudwrist.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin

class MasterAudioDspProcessorTest {

    @Before
    fun resetParams() {
        MasterAudioDspProcessor.setEq10Bands(false, FloatArray(10))
        MasterAudioDspProcessor.setVocalAttenuation(0f)
        MasterAudioDspProcessor.setLoudnessNormalization(false)
    }

    private fun processStereoPcm(proc: MasterAudioDspProcessor, frames: Int, gen: (Int) -> Pair<Short, Short>): Pair<ShortArray, ShortArray> {
        val fmt = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        proc.configure(fmt)
        proc.flush()
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val (l, r) = gen(i)
            input.putShort(l)
            input.putShort(r)
        }
        input.flip()
        proc.queueInput(input)
        val out = proc.getOutput()
        val outL = ShortArray(frames)
        val outR = ShortArray(frames)
        for (i in 0 until frames) {
            outL[i] = out.short
            outR[i] = out.short
        }
        return outL to outR
    }

    @Test
    fun vocalAttenuationRemovesCenterVocalWhilePreservingStereoSide() {
        MasterAudioDspProcessor.setVocalAttenuation(1.0f)
        val proc = MasterAudioDspProcessor()
        // 1 kHz pure mono center vocal (L == R)
        val (monoL, _) = processStereoPcm(proc, 4096) { i ->
            val s = (sin(2.0 * Math.PI * 1000.0 * i / 48_000.0) * 16000.0).toInt().toShort()
            s to s
        }
        // Measure steady-state tail amplitude
        val monoPeak = monoL.drop(2048).maxOf { abs(it.toInt()) }
        assertTrue("Expected 1kHz center vocal to be heavily attenuated, got peak=$monoPeak", monoPeak < 3000)

        // 1 kHz pure stereo side signal (L == -R) should remain strong
        val (sideL, _) = processStereoPcm(proc, 4096) { i ->
            val s = (sin(2.0 * Math.PI * 1000.0 * i / 48_000.0) * 16000.0).toInt()
            s.toShort() to (-s).toShort()
        }
        val sidePeak = sideL.drop(2048).maxOf { abs(it.toInt()) }
        assertTrue("Expected stereo side instrument to be preserved, got peak=$sidePeak", sidePeak > 11000)
    }

    @Test
    fun buds3ProAutoEqAndLoudnessLimiterStayBounded() {
        MasterAudioDspProcessor.setEq10Bands(true, EqPreset.BUDS3_PRO_BALANCED.bandGains10Db.copyOf())
        MasterAudioDspProcessor.setLoudnessNormalization(true)
        val proc = MasterAudioDspProcessor()
        val (outL, outR) = processStereoPcm(proc, 4096) { i ->
            val s = (sin(2.0 * Math.PI * 440.0 * i / 48_000.0) * 30000.0).toInt().toShort()
            s to s
        }
        val maxSample = maxOf(outL.maxOf { abs(it.toInt()) }, outR.maxOf { abs(it.toInt()) })
        assertTrue("Limiter must prevent full-scale clipping, got $maxSample", maxSample in 1000..32767)
    }

    @Test
    fun tenBandPresetsHaveExactTenBands() {
        for (preset in EqPreset.entries) {
            assertEquals("Preset ${preset.name} must have 10 bands", 10, preset.bandGains10Db.size)
        }
    }

    @Test
    fun chineseLineNeverReceivesAdjacentEnglishTranslation() {
        val raw = """
            [01:10.00]Now walk on water
            [01:11.60]曾被吓怕的
            [01:14.00]Together walk on water
            [01:15.50]曾被强迫的 曾被抢夺的
        """.trimIndent()
        val trans = """
            [01:10.00]一同漫步于水面
            [01:14.00]一同漫步于水面
        """.trimIndent()
        val parsed = com.cloudwrist.music.data.LyricTimeline.parse(
            com.cloudwrist.music.data.LyricsResult(text = raw, synced = true, translatedText = trans),
            preferWordSynced = false,
        )
        assertEquals("一同漫步于水面", parsed[0].translation)
        assertEquals("", parsed[1].translation)
        assertEquals("一同漫步于水面", parsed[2].translation)
        assertEquals("", parsed[3].translation)
    }
}
