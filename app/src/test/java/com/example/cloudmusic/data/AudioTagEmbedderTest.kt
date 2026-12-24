package com.cloudwrist.music.data

import com.cloudwrist.music.ui.LyricClockAnchor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class AudioTagEmbedderTest {

    @Test
    fun mp3Embed_writesId3v23TagsCoverAndLyrics_andPreservesAudioBytes() {
        val fakeAudio = byteArrayOf(
            0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64.toByte(),
            0x11, 0x22, 0x33, 0x44, 0x55, 0x66,
        )
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 0xFF.toByte(), 0xD9.toByte())
        val lrc = "[00:01.00]晴天\n[00:05.50]故事的小黄花"

        val embedded = AudioTagEmbedder.embedMp3Bytes(
            fakeAudio,
            EmbedMetadataPayload(
                title = "晴天",
                artist = "周杰伦",
                album = "叶惠美",
                coverJpeg = fakeJpeg,
                lyricsText = lrc,
            ),
        )
        assertNotNull(embedded)
        embedded!!

        // Verify ID3v2.3 magic header
        assertEquals('I'.code.toByte(), embedded[0])
        assertEquals('D'.code.toByte(), embedded[1])
        assertEquals('3'.code.toByte(), embedded[2])
        assertEquals(3.toByte(), embedded[3])

        // Verify LocalLyricsReader reads the embedded USLT lyrics back cleanly
        val extractedLyrics = LocalLyricsReader.extractId3v2Uslt(embedded)
        assertEquals(lrc, extractedLyrics)

        // Verify original MPEG audio bytes remain completely untouched at the tail
        val tail = embedded.copyOfRange(embedded.size - fakeAudio.size, embedded.size)
        assertArrayEquals(fakeAudio, tail)

        // Re-embedding title only preserves existing APIC/USLT/TPE1 frames
        val reEmbedded = AudioTagEmbedder.embedMp3Bytes(
            embedded,
            EmbedMetadataPayload(title = "晴天 (Remastered)"),
        )!!
        assertEquals(lrc, LocalLyricsReader.extractId3v2Uslt(reEmbedded))
        val reTail = reEmbedded.copyOfRange(reEmbedded.size - fakeAudio.size, reEmbedded.size)
        assertArrayEquals(fakeAudio, reTail)
    }

    @Test
    fun flacEmbed_writesVorbisCommentAndPicture_andPreservesStreamInfoAndAudio() {
        val streamInfoData = ByteArray(34) { idx -> (idx + 1).toByte() }
        val fakeFlacAudio = byteArrayOf(0xFF.toByte(), 0xF8.toByte(), 0x69, 0x02, 0x77, 0x88.toByte())
        val originalFlac = ByteArrayOutputStream().apply {
            write("fLaC".toByteArray(Charsets.US_ASCII))
            // Last-metadata-block flag (0x80) | STREAMINFO (0)
            write(0x80)
            write(0)
            write(0)
            write(streamInfoData.size)
            write(streamInfoData)
            write(fakeFlacAudio)
        }.toByteArray()

        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDB.toByte(), 0x12, 0x34, 0xFF.toByte(), 0xD9.toByte())
        val lrc = "[00:12.34]海阔天空"

        val embedded = AudioTagEmbedder.embedFlacBytes(
            originalFlac,
            EmbedMetadataPayload(
                title = "海阔天空",
                artist = "Beyond",
                album = "乐与怒",
                coverJpeg = fakeJpeg,
                lyricsText = lrc,
            ),
        )
        assertNotNull(embedded)
        embedded!!

        // Verify fLaC header & STREAMINFO is still block 0 (with isLast cleared)
        assertEquals("fLaC", String(embedded, 0, 4, Charsets.US_ASCII))
        assertEquals(0, embedded[4].toInt() and 0x7F)
        assertEquals(0, embedded[4].toInt() and 0x80)

        // Verify LocalLyricsReader extracts Vorbis Comment LYRICS back cleanly
        val extracted = LocalLyricsReader.extractFlacVorbisLyrics(embedded)
        assertEquals(lrc, extracted)

        // Verify raw FLAC audio tail is untouched
        val tail = embedded.copyOfRange(embedded.size - fakeFlacAudio.size, embedded.size)
        assertArrayEquals(fakeFlacAudio, tail)

        // File round-trip test
        val tmp = File.createTempFile("cw_test_", ".flac")
        try {
            tmp.writeBytes(originalFlac)
            val res = AudioTagEmbedder.embedIntoFile(
                tmp,
                EmbedMetadataPayload(title = "海阔天空", artist = "Beyond", lyricsText = lrc),
            )
            assertEquals(EmbedResult.EMBEDDED, res)
            assertEquals(lrc, LocalLyricsReader.extractFlacVorbisLyrics(tmp.readBytes()))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun lyricClockAnchor_smoothPllNeverJumpsBackwardOrSnapsOnSmallJitter() {
        var nowNs = 1_000_000_000L
        val anchor = LyricClockAnchor(initialMs = 10_000L, wallClockNs = { nowNs })

        // Advance 100ms
        nowNs += 100_000_000L
        val t1 = anchor.sample(playing = true)
        assertEquals(10_100L, t1)

        // Media3 reports slight -120ms Bluetooth/buffer jitter: should NOT jump backward or snap
        val jumped1 = anchor.sync(reportedMs = 9_980L, playing = true)
        assertFalse(jumped1)
        nowNs += 16_000_000L // 1 frame (60Hz)
        val t2 = anchor.sample(playing = true)
        assertTrue("Clock must remain strictly monotonic: t2=$t2 < t1=$t1", t2 >= t1)
        assertTrue("Frame step must be smooth (~15ms), not a snap: t2=$t2", t2 - t1 in 12L..17L)

        // Large user seek (+5000ms) MUST snap immediately
        val jumped2 = anchor.sync(reportedMs = 15_200L, playing = true)
        assertTrue(jumped2)
        assertEquals(15_200L, anchor.sample(playing = true))
    }
}
