package com.cloudwrist.music.ui

import com.cloudwrist.music.data.LyricLine
import com.cloudwrist.music.data.LyricWord
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricMotionPosterTest {

    @Test
    fun buildMotionPhotoBytes_injectsValidXmpAndAppendsMp4Payload() {
        // Minimal valid JPEG SOI + EOI bytes
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val fakeMp4 = "ftypisom_mock_mp4_payload_1234567890".toByteArray(Charsets.US_ASCII)

        val combined = LyricMotionPosterEncoder.buildMotionPhotoBytes(fakeJpeg, fakeMp4)

        // Starts with SOI + APP1 XMP marker
        assertEquals(0xFF.toByte(), combined[0])
        assertEquals(0xD8.toByte(), combined[1])
        assertEquals(0xFF.toByte(), combined[2])
        assertEquals(0xE1.toByte(), combined[3])

        val asText = combined.toString(Charsets.ISO_8859_1)
        assertTrue(asText.contains("GCamera:MotionPhoto=\"1\""))
        assertTrue(asText.contains("GCamera:MicroVideoOffset=\"${fakeMp4.size}\""))
        assertTrue(asText.contains("Item:Length=\"${fakeMp4.size}\""))

        // Trailing bytes must match MP4 payload byte-for-byte
        val tail = combined.copyOfRange(combined.size - fakeMp4.size, combined.size)
        assertArrayEquals(fakeMp4, tail)
    }

    @Test
    fun computeClipWindow_detectsWordSyncAndClampsDuration() {
        val lines = listOf(
            LyricLine(
                timeMs = 10_000L,
                text = "夜空中最亮的星",
                words = listOf(
                    LyricWord(10_000L, 600L, "夜空"),
                    LyricWord(10_600L, 900L, "中最亮的星"),
                ),
            ),
            LyricLine(
                timeMs = 13_000L,
                text = "能否听清",
                words = listOf(
                    LyricWord(13_000L, 1_500L, "能否听清"),
                ),
            ),
            LyricLine(
                timeMs = 16_000L,
                text = "下一句",
            ),
        )

        val window = LyricMotionPosterEncoder.computeClipWindow(lines, setOf(0, 1))
        assertTrue(window.hasWordSynced)
        assertEquals(9_750L, window.startMs)
        assertEquals(15_050L, window.endMs)
        assertEquals(5_300L, window.durationMs)

        // Line-only selection
        val lineOnlyWindow = LyricMotionPosterEncoder.computeClipWindow(lines, setOf(2))
        assertFalse(lineOnlyWindow.hasWordSynced)
        assertTrue(lineOnlyWindow.durationMs in 2_500L..25_000L)
    }

    @Test
    fun buildMotionPhotoBytes_includesExifApp1AndOplusMetadataWhenNeeded() {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDB.toByte(), 0x00, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val fakeMp4 = "ftypmp42_test_payload_987654321".toByteArray(Charsets.US_ASCII)

        val combined = LyricMotionPosterEncoder.buildMotionPhotoBytes(
            jpegBytes = fakeJpeg,
            mp4Bytes = fakeMp4,
            width = 1440,
            height = 2016,
            make = "OPPO",
            model = "Find X8",
        )
        val asText = combined.toString(Charsets.ISO_8859_1)
        assertTrue(asText.contains("Exif\u0000\u0000"))
        assertTrue(asText.contains("Oplus_8388608"))
        assertTrue(asText.contains("OpCamera:MotionPhotoOwner=\"oplus\""))
        assertTrue(asText.contains("OpCamera:OLivePhotoVersion=\"2\""))
        assertTrue(asText.contains("OpCamera:VideoLength=\"${fakeMp4.size}\""))
        assertTrue(asText.contains("Item:Semantic=\"MotionPhoto\""))
        // Android Motion Photo 1.0: secondary item must not have Item:Padding
        val motionItemIdx = asText.indexOf("Item:Semantic=\"MotionPhoto\"")
        val motionItemEnd = asText.indexOf("/>", motionItemIdx)
        val motionItemTag = asText.substring(motionItemIdx, motionItemEnd)
        assertFalse(motionItemTag.contains("Item:Padding"))
    }

    @Test
    fun buildMotionPhotoBytes_appendsSamsungSefMotionPhotoDataTrailerOnSamsung() {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDB.toByte(), 0x00, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val fakeMp4 = "ftypmp42_samsung_sef_payload_0123456789".toByteArray(Charsets.US_ASCII)

        val combined = LyricMotionPosterEncoder.buildMotionPhotoBytes(
            jpegBytes = fakeJpeg,
            mp4Bytes = fakeMp4,
            width = 1440,
            height = 2016,
            make = "samsung",
            model = "SM-S9280",
        )
        val asText = combined.toString(Charsets.ISO_8859_1)

        // Verify Samsung SEF markers (WeChat + Samsung Gallery) AND clean Motion Photo 1.0 Item:Length/Padding (Douyin)
        assertTrue(asText.contains("MotionPhoto_Data"))
        assertTrue(asText.contains("SEFH"))
        assertTrue(asText.endsWith("SEFT"))
        assertTrue(asText.contains("Item:Padding=\"24\""))
        assertTrue(asText.contains("Item:Length=\"${fakeMp4.size}\""))
        assertTrue(asText.contains("Item:Padding=\"32\""))
        assertFalse(asText.contains("GCamera:MicroVideoOffset"))

        // Verify backward-from-EOF (Length + Padding) lands on exact MP4 start byte 0 with pure MP4 length
        val mp4StartFromEof = combined.size - (fakeMp4.size + 32)
        val extractedFromEof = combined.copyOfRange(mp4StartFromEof, mp4StartFromEof + fakeMp4.size)
        assertArrayEquals(fakeMp4, extractedFromEof)

        // Verify SEF trailer points back to exact "MotionPhoto_Data" header and MP4 bytes
        val sefhOffset = combined.size - 32
        val bb = java.nio.ByteBuffer.wrap(combined.copyOfRange(sefhOffset, combined.size)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals("SEFH", String(combined, sefhOffset, 4, Charsets.US_ASCII))
        assertEquals(107, bb.getInt(4))
        assertEquals(1, bb.getInt(8))
        assertEquals(0x0A30.toShort(), bb.getShort(14))
        val fieldOffset = bb.getInt(16)
        val fieldSize = bb.getInt(20)
        assertEquals(24 + fakeMp4.size, fieldOffset)
        assertEquals(24 + fakeMp4.size, fieldSize)
        assertEquals(24, bb.getInt(24))
        assertEquals("SEFT", String(combined, combined.size - 4, 4, Charsets.US_ASCII))
        val fieldStart = sefhOffset - fieldOffset
        assertEquals("MotionPhoto_Data", String(combined, fieldStart + 8, 16, Charsets.US_ASCII))
        assertArrayEquals(fakeMp4, combined.copyOfRange(fieldStart + 24, fieldStart + 24 + fakeMp4.size))
    }

    @Test
    fun computeClipWindow_preservesLongLyricSelectionBeyond25Seconds() {
        val lines = listOf(
            LyricLine(
                timeMs = 10_000L,
                text = "第一句很长的歌词",
                words = listOf(LyricWord(10_000L, 4_000L, "第一句很长的歌词")),
            ),
            LyricLine(
                timeMs = 58_000L,
                text = "最后一句跨越五十秒的歌词",
                words = listOf(LyricWord(58_000L, 4_500L, "最后一句跨越五十秒的歌词")),
            ),
        )
        val window = LyricMotionPosterEncoder.computeClipWindow(lines, setOf(0, 1))
        assertEquals(9_750L, window.startMs)
        assertEquals(63_050L, window.endMs)
        assertEquals(53_300L, window.durationMs)
    }
}
