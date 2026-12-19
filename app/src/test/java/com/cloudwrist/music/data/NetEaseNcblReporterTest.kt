package com.cloudwrist.music.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NetEaseNcblReporterTest {
    private fun hexDecode(s: String): ByteArray {
        val clean = s.filterNot { it.isWhitespace() }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun hexEncode(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    @Test
    fun chacha20MatchesRfc8439Section242Vector() {
        val key = hexDecode("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f")
        val nonce = hexDecode("000000000000004a00000000")
        val plaintext =
            "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it."
                .toByteArray(Charsets.US_ASCII)
        val expected = hexDecode(
            "6e2e359a2568f98041ba0728dd0d6981e97e7aec1d4360c20a27afccfd9fae0b" +
                "f91b65c5524733ab8f593dabcd62b3571639d624e65152ab8f530c359f0861d8" +
                "07ca0dbf500d6a6156a38e088a22b65e52bc514d16ccf806818ce91ab7793736" +
                "5af90bbf74a35be6b40b8eedf2785e42874d",
        )
        val actual = NetEaseNcblReporter.chacha20(key, 1, nonce, plaintext)
        assertArrayEquals(expected, actual)
    }

    @Test
    fun rsaWrapMatchesKnown256BitModPowVectors() {
        val keyA = ByteArray(32) { (it + 1).toByte() }
        assertEquals(
            "6bbe1d33edab42781e9413abedb5d845a16ac5cbd798efc8f4bf5c57d8a11719",
            hexEncode(NetEaseNcblReporter.rsaWrap(keyA)),
        )
        val two = ByteArray(32)
        two[31] = 2
        assertEquals(
            "93bb0659db4c41a39870a67a3ddf90454e595382c067cdd99cac559fffc1e4a7",
            hexEncode(NetEaseNcblReporter.rsaWrap(two)),
        )
    }

    @Test
    fun zstdRawFrameHandlesEmptySmallAndMultiBlock() {
        val f0 = NetEaseNcblReporter.zstdRawFrame(ByteArray(0))
        assertArrayEquals(byteArrayOf(0x28, 0xb5.toByte(), 0x2f, 0xfd.toByte(), 0xa0.toByte()), f0.copyOfRange(0, 5))
        assertEquals(0, ByteBuffer.wrap(f0, 5, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        assertArrayEquals(byteArrayOf(0x01, 0x00, 0x00), f0.copyOfRange(9, 12))

        val sample = "1700000000\u0001_plv\u0001{\"id\":\"186016\"}".toByteArray(Charsets.UTF_8)
        val f1 = NetEaseNcblReporter.zstdRawFrame(sample)
        assertEquals(sample.size, ByteBuffer.wrap(f1, 5, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        assertArrayEquals(sample, f1.copyOfRange(12, f1.size))

        val big = ByteArray(NetEaseNcblReporter.ZSTD_MAX_RAW_BLOCK + 5) { 0x42 }
        val f2 = NetEaseNcblReporter.zstdRawFrame(big)
        assertEquals(9 + 3 + NetEaseNcblReporter.ZSTD_MAX_RAW_BLOCK + 3 + 5, f2.size)
    }

    @Test
    fun ncblPacketHeaderAndPlvPldRecordsAreWellFormed() {
        val plv = NetEaseNcblReporter.PlaybackReport(
            songId = 186016L,
            sourceId = "98765",
            source = "album",
            event = NetEaseNcblReporter.PlaybackEvent.PLV,
            playedSec = 0L,
            totalSec = 245L,
            completed = false,
            bitrateKbps = 968,
            level = "lossless",
            fee = 8,
            vipType = "11",
        )
        val plvBytes = NetEaseNcblReporter.buildLogRecord(plv, 1_760_000_000L)
        val plvParts = String(plvBytes, Charsets.UTF_8).split("\u0001", limit = 3)
        assertEquals("1760000000", plvParts[0])
        assertEquals("_plv", plvParts[1])
        val plvJson = plvParts[2]
        assertTrue(plvJson.contains("\"id\":\"186016\""))
        assertTrue(plvJson.contains("\"source\":\"album\""))
        assertTrue(plvJson.contains("\"sourceId\":\"98765\""))
        assertTrue(plvJson.contains("\"resource_time\":245"))
        assertTrue(plvJson.contains("\"bitrate\":968"))
        assertTrue(plvJson.contains("\"bitrate_level\":\"lossless\""))
        assertTrue(plvJson.contains("\"app_mode\":2"))
        assertFalse(plvJson.contains("\"time\":"))

        val pld = plv.copy(
            event = NetEaseNcblReporter.PlaybackEvent.PLD,
            playedSec = 245L,
            completed = true,
        )
        val pldBytes = NetEaseNcblReporter.buildLogRecord(pld, 1_760_000_245L)
        val pldParts = String(pldBytes, Charsets.UTF_8).split("\u0001", limit = 3)
        assertEquals("_pld", pldParts[1])
        val pldJson = pldParts[2]
        assertTrue(pldJson.contains("\"time\":245"))
        assertTrue(pldJson.contains("\"realtime\":245"))
        assertTrue(pldJson.contains("\"end\":\"playend\""))
        assertTrue(pldJson.contains("\"app_mode\":1"))

        val pair = NetEaseNcblReporter.buildMetadataAndCookie(
            cookies = mapOf("MUSIC_U" to "test_token_123+abc", "__csrf" to "deadbeef"),
            fallbackDeviceId = "DEV123456",
        )
        assertNotNull(pair)
        val (metaJson, cookieHeader) = pair!!
        assertTrue(cookieHeader.contains("MUSIC_U=test_token_123+abc"))
        assertTrue(cookieHeader.contains("__remember_me=true"))
        assertTrue(cookieHeader.contains("os=pc"))

        val packet = NetEaseNcblReporter.encryptNcbl(metaJson.toByteArray(Charsets.UTF_8), plvBytes)
        assertEquals("NCBL", String(packet, 0, 4, Charsets.US_ASCII))
        assertEquals(3, ByteBuffer.wrap(packet, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        val headerLen = ByteBuffer.wrap(packet, 8, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        assertEquals(NetEaseNcblReporter.HEADER_FIXED_LEN + 4 + metaJson.toByteArray(Charsets.UTF_8).size, headerLen)
    }
}
