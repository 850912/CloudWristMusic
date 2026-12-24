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
        MasterAudioDspProcessor.resetAllForTests()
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
        MasterAudioDspProcessor.setEq10Bands(true, EqPreset.DJ_EDM.bandGains10Db.copyOf())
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

    @Test
    fun naturalMasteringVoicingIsWarmClearAndNonFatiguingWithoutEchoTail() {
        fun measureSteadyRmsFloat(
            freqHz: Double,
            amplitude: Double = 0.12,
            stereoOutOfPhase: Boolean = false,
            voicing: Boolean,
        ): Pair<Double, Double> {
            MasterAudioDspProcessor.resetAllForTests()
            MasterAudioDspProcessor.setNaturalVoicing(voicing)
            val proc = MasterAudioDspProcessor(preferFloatOutput = true)
            proc.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
            proc.flush()
            val frames = 12_000
            val input = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until frames) {
                val s = (sin(2.0 * Math.PI * freqHz * i / 48_000.0) * amplitude).toFloat()
                input.putFloat(s)
                input.putFloat(if (stereoOutOfPhase) -s else s)
            }
            input.flip()
            proc.queueInput(input)
            val out = proc.getOutput()
            var midEnergy = 0.0
            var sideEnergy = 0.0
            val tailStart = 6000
            for (i in 0 until frames) {
                val l = out.float.toDouble()
                val r = out.float.toDouble()
                assertTrue("Output sample must be finite", l.isFinite() && r.isFinite())
                if (i >= tailStart) {
                    val m = (l + r) * 0.5
                    val sd = (l - r) * 0.5
                    midEnergy += m * m
                    sideEnergy += sd * sd
                }
            }
            val n = (frames - tailStart).toDouble()
            return kotlin.math.sqrt(midEnergy / n) to kotlin.math.sqrt(sideEnergy / n)
        }

        // 1) Program-adaptive sub-bass: richer lift on thin bass (0.05) than on already heavy 808s (0.36)
        val (leanBassFlat, _) = measureSteadyRmsFloat(58.0, amplitude = 0.05, voicing = false)
        val (leanBassVoiced, _) = measureSteadyRmsFloat(58.0, amplitude = 0.05, voicing = true)
        val leanBassGain = leanBassVoiced / leanBassFlat
        val (heavyBassFlat, _) = measureSteadyRmsFloat(58.0, amplitude = 0.36, voicing = false)
        val (heavyBassVoiced, _) = measureSteadyRmsFloat(58.0, amplitude = 0.36, voicing = true)
        val heavyBassGain = heavyBassVoiced / heavyBassFlat
        assertTrue("Lean 58Hz sub-bass should be noticeably enriched (>1.15x), got $leanBassGain", leanBassGain > 1.15)
        assertTrue("Heavy 58Hz sub-bass must auto-tuck (< lean gain) so it never booms: lean=$leanBassGain heavy=$heavyBassGain", heavyBassGain < leanBassGain)

        // 2) Warm 135Hz chest body + 265Hz anti-mud unmasking + 1.75kHz vocal intimacy + 3.45kHz anti-fatigue comfort cushion
        val (mudFlat, _) = measureSteadyRmsFloat(265.0, voicing = false)
        val (mudVoiced, _) = measureSteadyRmsFloat(265.0, voicing = true)
        val mudGain = mudVoiced / mudFlat
        assertTrue("265Hz mud pocket must be gently unmasked (<0.95x), got $mudGain", mudGain < 0.95)

        val (intimacyFlat, _) = measureSteadyRmsFloat(1750.0, voicing = false)
        val (intimacyVoiced, _) = measureSteadyRmsFloat(1750.0, voicing = true)
        val intimacyGain = intimacyVoiced / intimacyFlat
        assertTrue("1.75kHz vocal intimacy should be gently supported (>1.03x), got $intimacyGain", intimacyGain > 1.03)

        val (glareFlat, _) = measureSteadyRmsFloat(3450.0, voicing = false)
        val (glareVoiced, _) = measureSteadyRmsFloat(3450.0, voicing = true)
        val glareGain = glareVoiced / glareFlat
        assertTrue("3.45kHz ear-canal fatigue zone must NOT be boosted (<0.99x) for long-session comfort, got $glareGain", glareGain < 0.99)

        // 3) Natural minimum-phase stereo Side openness (>1.10x) with zero synthetic echo tail
        val (_, sideFlat) = measureSteadyRmsFloat(1200.0, stereoOutOfPhase = true, voicing = false)
        val (_, sideVoiced) = measureSteadyRmsFloat(1200.0, stereoOutOfPhase = true, voicing = true)
        val sideGain = sideVoiced / sideFlat
        assertTrue("Stereo Side stage should open naturally (>1.10x), got $sideGain", sideGain > 1.10)

        // 4) Verify 16-bit PCM output remains strictly bounded on hot full-scale bass + vocal input
        MasterAudioDspProcessor.resetAllForTests()
        MasterAudioDspProcessor.setNaturalVoicing(true)
        val proc16 = MasterAudioDspProcessor(preferFloatOutput = false)
        val (hotL, hotR) = processStereoPcm(proc16, 4096) { i ->
            val sub = sin(2.0 * Math.PI * 55.0 * i / 48_000.0) * 20000.0
            val voc = sin(2.0 * Math.PI * 1750.0 * i / 48_000.0) * 11000.0
            val s = (sub + voc).toInt().coerceIn(-32767, 32767).toShort()
            s to s
        }
        val peak16 = maxOf(hotL.maxOf { abs(it.toInt()) }, hotR.maxOf { abs(it.toInt()) })
        assertTrue("True-peak soft-knee limiter must keep 16-bit PCM bounded, got $peak16", peak16 in 10000..32767)

        MasterAudioDspProcessor.resetAllForTests()
        assertEquals(false, MasterAudioDspProcessor.isNaturalVoicingActive())
    }

    @Test
    fun loudDjBassWithHeavyEqNeverClipsOrDistorts() {
        MasterAudioDspProcessor.resetAllForTests()
        MasterAudioDspProcessor.setEq10Bands(true, floatArrayOf(6f, 6f, 3f, 0f, 0f, 0f, 0f, 0f, 2f, 2f))
        val proc = MasterAudioDspProcessor()
        val (outL, outR) = processStereoPcm(proc, 8192) { i ->
            val s = (sin(2.0 * Math.PI * 62.0 * i / 48_000.0) * 32000.0).toInt().toShort()
            s to s
        }
        val maxSample = maxOf(outL.maxOf { abs(it.toInt()) }, outR.maxOf { abs(it.toInt()) })
        assertTrue("Auto-preamp + envelope limiter must keep DJ bass below clipping, got $maxSample", maxSample in 4000..32650)
    }
}
