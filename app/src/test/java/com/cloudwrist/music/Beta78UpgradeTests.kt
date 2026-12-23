package com.cloudwrist.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.cloudwrist.music.data.NetEaseDirectRepository
import com.cloudwrist.music.data.SelfHostedMusicRepository
import com.cloudwrist.music.data.SelfHostedProtocol
import com.cloudwrist.music.data.SelfHostedServer
import com.cloudwrist.music.playback.MasterAudioDspProcessor
import com.cloudwrist.music.playback.MultichannelHeadroomLimiterProcessor
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin

@UnstableApi
class Beta78UpgradeTests {

    @Before
    fun resetDsp() {
        MasterAudioDspProcessor.resetAllForTests()
    }

    @Test
    fun masterDspSupportsHiResFloat24And32BitWithFloatOutput() {
        MasterAudioDspProcessor.setEq10Bands(true, floatArrayOf(3f, 2f, 0f, 0f, 0f, 1f, 1f, 0f, 0f, 0f))
        for (enc in listOf(C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)) {
            val proc = MasterAudioDspProcessor(preferFloatOutput = true)
            val outFmt = proc.configure(AudioFormat(96_000, 2, enc))
            proc.flush()
            assertTrue("Expected DSP active for Hi-Res encoding $enc", proc.isActive)
            assertEquals("Hi-Res must preserve 32-bit PCM_FLOAT output", C.ENCODING_PCM_FLOAT, outFmt.encoding)
            assertEquals(96_000, outFmt.sampleRate)
        }
    }

    @Test
    fun masterDspCrossfeedWarmthMonoBalanceAndNanSafety() {
        MasterAudioDspProcessor.setCrossfeedLevel(0.65f)
        MasterAudioDspProcessor.setTubeWarmth(0.5f)
        MasterAudioDspProcessor.setReplayGainDb(-2.0f)
        val proc = MasterAudioDspProcessor(preferFloatOutput = true)
        val outFmt = proc.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        proc.flush()
        assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)

        val frames = 1024
        val input = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            if (i == 10) {
                input.putFloat(Float.NaN)
                input.putFloat(Float.POSITIVE_INFINITY)
            } else {
                // Hard-panned left-only 440 Hz tone to verify BS2B crossfeed bleeds smoothly to right channel
                val s = (sin(2.0 * Math.PI * 440.0 * i / 48_000.0) * 0.5).toFloat()
                input.putFloat(s)
                input.putFloat(0f)
            }
        }
        input.flip()
        proc.queueInput(input)
        val out = proc.output
        assertEquals(frames * 2 * 4, out.remaining())

        var leftPeak = 0f
        var rightPeak = 0f
        var allFinite = true
        for (i in 0 until frames) {
            val l = out.float
            val r = out.float
            if (!l.isFinite() || !r.isFinite()) allFinite = false
            if (i > 256) {
                leftPeak = maxOf(leftPeak, abs(l))
                rightPeak = maxOf(rightPeak, abs(r))
            }
        }
        assertTrue("All DSP output samples must stay finite even on NaN/Inf input", allFinite)
        assertTrue("Left signal should remain strong, got $leftPeak", leftPeak > 0.20f)
        assertTrue("BS2B crossfeed should bleed natural low-freq staging into right ear, got $rightPeak", rightPeak > 0.03f)
    }

    @Test
    fun masterDspMonoDownmixBalancesBothChannels() {
        MasterAudioDspProcessor.setMonoDownmix(true)
        val proc = MasterAudioDspProcessor(preferFloatOutput = true)
        proc.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        proc.flush()

        val frames = 256
        val input = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            input.putFloat(0.6f)
            input.putFloat(0.0f)
        }
        input.flip()
        proc.queueInput(input)
        val out = proc.output
        val l = out.float
        val r = out.float
        assertEquals(l, r, 1e-4f)
        assertEquals(0.3f, l, 1e-2f)
    }

    @Test
    fun multichannelSoftKneeGainIsMonotonicallyContinuousAndNanSafe() {
        val processor = MultichannelHeadroomLimiterProcessor({ false })
        val kneeStart = 0.72f
        val ceiling = 0.87f
        var prevGain = 1.0f
        var p = 0.70f
        while (p <= 2.5f) {
            val g = processor.computeSoftKneeGain(p, kneeStart, ceiling)
            assertTrue("Gain must be finite at peak=$p", g.isFinite())
            assertTrue("Soft-knee gain must never jump upward at peak=$p (prev=$prevGain, now=$g)", g <= prevGain + 1e-5f)
            assertTrue("Compressed output peak*gain must not exceed ceiling at peak=$p", p * g <= ceiling + 1e-4f)
            prevGain = g
            p += 0.01f
        }
        assertEquals(1.0f, processor.computeSoftKneeGain(Float.NaN, kneeStart, ceiling), 1e-6f)

        // Verify 44.1 kHz and 96 kHz HRIR dynamic resampling + NaN input stability
        for (sr in listOf(44_100, 96_000)) {
            val outFmt = processor.configure(AudioFormat(sr, 6, C.ENCODING_PCM_FLOAT))
            processor.flush()
            assertEquals(2, outFmt.channelCount)
            val input = ByteBuffer.allocateDirect(64 * 6 * 4).order(ByteOrder.nativeOrder())
            for (f in 0 until 64) {
                for (c in 0 until 6) {
                    input.putFloat(if (f == 4 && c == 0) Float.NaN else 0.25f)
                }
            }
            input.flip()
            processor.queueInput(input)
            assertEquals(64 * 2 * 2, processor.output.remaining())
        }
    }

    @Test
    fun selfHostedWebDavAndSubsonicParsersWork() {
        val davServer = SelfHostedServer(
            name = "MyNAS",
            protocol = SelfHostedProtocol.WEBDAV,
            baseUrl = "https://nas.local/music",
            username = "alice",
            password = "secret",
        )
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response><D:href>/music/</D:href></D:response>
              <D:response><D:href>/music/Jay%20Chou%20-%20QiLiXiang.flac</D:href></D:response>
              <D:response><D:href>/music/cover.jpg</D:href></D:response>
            </D:multistatus>
        """.trimIndent()
        val davTracks = SelfHostedMusicRepository.parseWebDavPropfindXml(xml, davServer)
        assertEquals(1, davTracks.size)
        assertEquals("QiLiXiang", davTracks[0].title)
        assertEquals("Jay Chou", davTracks[0].artist)
        assertTrue(davTracks[0].directStreamUrl.contains("alice:secret@nas.local/music/Jay%20Chou%20-%20QiLiXiang.flac"))

        val subServer = SelfHostedServer(
            name = "Navidrome",
            protocol = SelfHostedProtocol.SUBSONIC,
            baseUrl = "https://nav.local/",
            username = "bob",
            password = "pw",
        )
        val streamUrl = SelfHostedMusicRepository.buildSubsonicUrl(
            server = subServer,
            endpoint = "stream.view",
            extraParams = mapOf("id" to "tr-1"),
            saltOverride = "salt1234",
        )
        val expectedToken = SelfHostedMusicRepository.md5Hex("pwsalt1234")
        assertTrue(streamUrl.startsWith("https://nav.local/rest/stream.view?"))
        assertTrue(streamUrl.contains("u=bob"))
        assertTrue(streamUrl.contains("s=salt1234"))
        assertTrue(streamUrl.contains("t=$expectedToken"))
        assertTrue(streamUrl.contains("v=1.16.1"))
        assertTrue(streamUrl.contains("id=tr-1"))
    }

    @Test
    fun netEaseScrobbleSourceEscapesQuotesAndCloudDriveHandlesNull() {
        val escaped = NetEaseDirectRepository.buildScrobbleLogsJson(
            songId = 42L,
            playedSeconds = 60L,
            sourceId = 99L,
            source = "list\",\"evil\":1",
        )
        assertTrue(escaped.contains("""\"evil\":1"""))
        assertFalse(escaped.contains("""","evil":1"""))
        assertEquals(0, NetEaseDirectRepository.parseCloudDriveJson(null).size)
    }

    @Test
    fun samsungBuds3ProWearStateAndExtendedOffsetsMatchOfficialProtocol() {
        // MSG_STATUS_UPDATED (0x60): [0]=Rev, [1]=BatL, [2]=BatR, [3]=Coupled, [4]=MainConn(1), [5]=Placement(0x13: L=1 Wearing, R=3 InOpenCase), [6]=Case, [7]=Charging(0x04: R charging)
        val statusPayload = byteArrayOf(0x05, 88, 92, 0x01, 0x01, 0x13, 70, 0x04)
        val statusFrame = com.cloudwrist.music.bluetooth.SamsungFrame(
            com.cloudwrist.music.bluetooth.SamsungBudsCodec.MSG_STATUS_UPDATED,
            statusPayload,
        )
        val statusSnap = com.cloudwrist.music.bluetooth.SamsungBudsCodec.parseStatusSnapshot(
            statusFrame,
            com.cloudwrist.music.bluetooth.SamsungModelFamily.BUDS3_SERIES,
        )
        assertEquals(true, statusSnap?.battery?.leftInEar)
        assertEquals(false, statusSnap?.battery?.rightInEar)
        assertEquals(false, statusSnap?.battery?.leftCharging)
        assertEquals(true, statusSnap?.battery?.rightCharging)

        // MSG_EXTENDED_STATUS_UPDATED (0x61): [6]=Placement(0x11 both wearing), [9]=EQ(3=Dynamic), [12]=ANC(3=Adaptive), [35]=Spatial(1), [42]=Charging(0), [45]=WearPause(1), [49]=AdaptiveVol(1), [53]=Siren(1)
        val extPayload = ByteArray(56)
        extPayload[0] = 0x05
        extPayload[2] = 80
        extPayload[3] = 82
        extPayload[5] = 0x00 // MainConn=0 (must NOT be misread as placement!)
        extPayload[6] = 0x11 // L=Wearing, R=Wearing
        extPayload[7] = 65
        extPayload[9] = 3    // Dynamic EQ
        extPayload[12] = 3   // Adaptive ANC
        extPayload[35] = 1   // Spatial Audio ON
        extPayload[42] = 0   // Not charging
        extPayload[45] = 1   // WearPause ON
        extPayload[49] = 1   // AdaptiveVol ON
        extPayload[53] = 1   // SirenDetect ON
        val extFrame = com.cloudwrist.music.bluetooth.SamsungFrame(
            com.cloudwrist.music.bluetooth.SamsungBudsCodec.MSG_EXTENDED_STATUS_UPDATED,
            extPayload,
        )
        val extSnap = com.cloudwrist.music.bluetooth.SamsungBudsCodec.parseStatusSnapshot(
            extFrame,
            com.cloudwrist.music.bluetooth.SamsungModelFamily.BUDS3_SERIES,
        )
        assertEquals(true, extSnap?.battery?.leftInEar)
        assertEquals(true, extSnap?.battery?.rightInEar)
        assertEquals(com.cloudwrist.music.bluetooth.EarbudAncMode.ADAPTIVE, extSnap?.ancMode)
        assertEquals(com.cloudwrist.music.bluetooth.SamsungEqPreset.DYNAMIC, extSnap?.eqPreset)
        assertEquals(true, extSnap?.spatialAudio)
        assertEquals(true, extSnap?.wearPause)
        assertEquals(true, extSnap?.adaptiveVolume)
        assertEquals(true, extSnap?.sirenDetect)
    }

    @Test
    fun spatial360ExternalizerEmitsPcm16AndCreatesHaasTail() {
        MasterAudioDspProcessor.setEq10Bands(false, FloatArray(10))
        MasterAudioDspProcessor.setSpatialSoundstage(true)
        val dsp = MasterAudioDspProcessor(preferFloatOutput = false)
        val outFmt = dsp.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        dsp.flush()
        assertEquals(C.ENCODING_PCM_16BIT, outFmt.encoding)

        // Feed a 200-frame pulse followed by 800 frames of silence; Haas delay (~7.4ms = 355 frames) should produce tail energy
        val frames = 1000
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = if (i < 200) (sin(2.0 * Math.PI * 1000.0 * i / 48_000.0) * 16000.0).toInt().toShort() else 0
            input.putShort(s)
            input.putShort(0)
        }
        input.flip()
        dsp.queueInput(input)
        val out = dsp.output
        var tailRightEnergy = 0L
        for (i in 0 until frames) {
            out.short
            val r = out.short.toInt()
            if (i in 340..700) tailRightEnergy += abs(r)
        }
        assertTrue("Expected audible 360 Haas reflection tail on right ear, got $tailRightEnergy", tailRightEnergy > 5_000L)
        MasterAudioDspProcessor.setSpatialSoundstage(false)
    }
}
