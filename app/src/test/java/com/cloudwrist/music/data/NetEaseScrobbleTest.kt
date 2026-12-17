package com.cloudwrist.music.data

import com.cloudwrist.music.playback.ScrobbleSessionTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetEaseScrobbleTest {
    @Test
    fun buildStartPlayAndScrobbleLogsJsonProduceValidClientLogPayloads() {
        val startRaw = NetEaseDirectRepository.buildStartPlayLogsJson(
            songId = 186016L,
            sourceId = 3778678L,
        )
        assertEquals(
            "[{\"action\":\"startplay\",\"json\":{\"id\":186016,\"type\":\"song\",\"mainsite\":\"1\",\"mainsiteWeb\":\"1\",\"content\":\"id=3778678\"}}]",
            startRaw,
        )
        val raw = NetEaseDirectRepository.buildScrobbleLogsJson(
            songId = 186016L,
            playedSeconds = 215L,
            sourceId = 3778678L,
            completed = true,
        )
        assertEquals(
            "[{\"action\":\"play\",\"json\":{\"type\":\"song\",\"wifi\":0,\"download\":0,\"id\":186016,\"time\":215,\"end\":\"playend\",\"source\":\"list\",\"sourceId\":\"3778678\",\"mainsite\":\"1\",\"mainsiteWeb\":\"1\",\"content\":\"id=3778678\"}}]",
            raw,
        )
        val partialRaw = NetEaseDirectRepository.buildScrobbleLogsJson(
            songId = 186016L,
            playedSeconds = 95L,
            sourceId = 3778678L,
            completed = false,
        )
        assertTrue(partialRaw.contains("\"end\":\"playend\""))
        assertTrue(partialRaw.contains("\"sourceId\":\"3778678\""))
    }

    @Test
    fun buildCookieHeaderPreservesMacOsClientLogProfileAndExcludesAnonymousOnAuth() {
        val header = NetEaseDirectRepository.buildCookieHeader(
            profileCookies = linkedMapOf(
                "os" to "osx",
                "appver" to "3.1.10.5100",
                "versioncode" to "5100",
                "osver" to "15.5",
                "channel" to "netease",
                "NMTID" to "fresh-nmtid",
            ),
            sessionCookies = linkedMapOf(
                "os" to "android",
                "appver" to "9.1.20",
                "channel" to "xiaomi",
                "osver" to "14",
                "NMTID" to "old-nmtid",
                "MUSIC_U" to "stale-token",
                "MUSIC_A" to "anon-token",
                "JSESSIONID-WYYY" to "sess-123",
            ),
            authCookies = linkedMapOf(
                "MUSIC_U" to "active-token",
                "__csrf" to "csrf-xyz",
            ),
            includeAnonymousCookie = false,
        )
        val pairs = header.split("; ").associate {
            val idx = it.indexOf('=')
            it.substring(0, idx) to it.substring(idx + 1)
        }
        assertEquals("osx", pairs["os"])
        assertEquals("3.1.10.5100", pairs["appver"])
        assertEquals("15.5", pairs["osver"])
        assertEquals("netease", pairs["channel"])
        assertEquals("fresh-nmtid", pairs["NMTID"])
        assertEquals("active-token", pairs["MUSIC_U"])
        assertEquals("csrf-xyz", pairs["__csrf"])
        assertNull(pairs["MUSIC_A"])
        assertEquals("sess-123", pairs["JSESSIONID-WYYY"])
        assertEquals(1, header.split("; ").count { it.startsWith("os=") })
        assertFalse(header.contains("os=android"))
    }

    @Test
    fun dolbyAtmosDetectionRecognizesLevelEncodeTypeAndMimeHints() {
        assertTrue(NetEaseDirectRepository.isDolbyAudio("dolby", "mp4"))
        assertTrue(NetEaseDirectRepository.isDolbyAudio("lossless", "eac3"))
        assertTrue(NetEaseDirectRepository.isDolbyAudio("exhigh", "ec-3"))
        assertFalse(NetEaseDirectRepository.isDolbyAudio("lossless", "flac", "https://cdn.example/song.flac"))
        assertEquals(NetEaseQuality.DOLBY, NetEaseQuality.LOSSLESS.next())
        assertEquals(NetEaseQuality.STANDARD, NetEaseQuality.DOLBY.next())
    }

    @Test
    fun dolbyQualityCycleAndResolvedAudioMetadata() {
        assertEquals("dolby", NetEaseQuality.DOLBY.level)
        assertEquals("杜比全景声", NetEaseQuality.DOLBY.label)
        assertEquals(NetEaseQuality.DOLBY, NetEaseQuality.LOSSLESS.next())
        assertEquals(NetEaseQuality.STANDARD, NetEaseQuality.DOLBY.next())
        assertTrue(NetEaseDirectRepository.isDolbyAudio("dolby", "mp4"))
        assertTrue(NetEaseDirectRepository.isDolbyAudio("exhigh", "eac3-joc"))
        assertTrue(NetEaseDirectRepository.isDolbyAudio("lossless", "ac-4"))
        assertFalse(NetEaseDirectRepository.isDolbyAudio("lossless", "flac"))
        assertTrue(ExternalMusicRepository.isExternalDolby("杜比全景声", "https://ws.stream.qqmusic.qq.com/D001003t4TGX46UGp7.mp4"))
        assertTrue(ExternalMusicRepository.isExternalDolby("臻品全景声", "https://ws.stream.qqmusic.qq.com/Q000123.m4a"))
        assertTrue(ExternalMusicRepository.isExternalDolby("", "https://ws.stream.qqmusic.qq.com/D00100abc.mp4"))
        assertFalse(ExternalMusicRepository.isExternalDolby("SQ无损音质", "https://ws.stream.qqmusic.qq.com/F000123.flac"))
        assertTrue(ExternalMusicRepository.isExternalLossless("SQ无损音质", "https://ws.stream.qqmusic.qq.com/F000123.flac"))
        assertFalse(ExternalMusicRepository.isExternalLossless("杜比全景声", "https://ws.stream.qqmusic.qq.com/D001003t4TGX46UGp7.mp4"))
    }

    @Test
    fun mergeLikedSongIdsPreservesRecentMutationsAndExpiresStaleOverrides() {
        val now = 100_000L
        val serverStale = setOf(1L, 2L, 3L)
        val overrides = mapOf(
            4L to (true to now + 30_000L),   // freshly liked, not yet in CDN cache
            2L to (false to now + 30_000L),  // freshly unliked, still in CDN cache
            5L to (true to now - 1_000L),    // expired override, should be ignored
        )
        val merged = NetEaseDirectRepository.mergeLikedSongIds(serverStale, overrides, nowMs = now)
        assertTrue(4L in merged)
        assertFalse(2L in merged)
        assertFalse(5L in merged)
        assertEquals(setOf(1L, 3L, 4L), merged)
    }

    @Test
    fun buildAvailableQualityOptionsReturnsOnlyPresentTiersAndRespectsDeviceFlag() {
        val phoneOpts = NetEaseDirectRepository.buildAvailableQualityOptions(
            dolby = Triple(768_000, 38_000_000L, 48_000),
            lossless = Triple(999_000, 31_000_000L, 44_100),
            exhigh = Triple(320_000, 9_500_000L, 0),
            standard = null,
            includeDolby = true,
        )
        assertEquals(3, phoneOpts.size)
        assertEquals(NetEaseQuality.DOLBY, phoneOpts[0].quality)
        assertTrue(phoneOpts[0].detail.contains("48 kHz"))
        assertEquals(NetEaseQuality.LOSSLESS, phoneOpts[1].quality)
        assertEquals(NetEaseQuality.EXHIGH, phoneOpts[2].quality)

        val watchOpts = NetEaseDirectRepository.buildAvailableQualityOptions(
            dolby = Triple(768_000, 38_000_000L, 48_000),
            lossless = Triple(999_000, 31_000_000L, 44_100),
            exhigh = Triple(320_000, 9_500_000L, 0),
            standard = Triple(128_000, 3_800_000L, 0),
            includeDolby = false,
        )
        assertEquals(3, watchOpts.size)
        assertFalse(watchOpts.any { it.quality == NetEaseQuality.DOLBY })
    }

    @Test
    fun trackerCountsOnlyPlayingTimeIgnoresShortSkipsAndPreventsDuplicates() {
        var now = 1_000L
        val tracker = ScrobbleSessionTracker { now }

        assertNull(tracker.onTrackChanged(songId = 1001L, durationMs = 180_000L, isPlaying = true))
        now += 15_000L
        tracker.onIsPlayingChanged(false)
        now += 60_000L
        tracker.onIsPlayingChanged(true)
        now += 10_000L

        assertNull(tracker.onTrackChanged(songId = 1002L, durationMs = 200_000L, isPlaying = true))

        now += 75_000L
        val skipped = tracker.onTrackChanged(songId = 1003L, durationMs = 240_000L, isPlaying = true)
        assertNotNull(skipped)
        assertEquals(1002L, skipped!!.songId)
        assertEquals(75L, skipped.playedSeconds)
        assertEquals(false, skipped.completed)

        now += 240_000L
        val finished = tracker.onTrackCompleted(willRepeatSameTrack = false)
        assertNotNull(finished)
        assertEquals(1003L, finished!!.songId)
        assertEquals(240L, finished.playedSeconds)
        assertTrue(finished.completed)

        assertNull(tracker.flush(completed = false))
    }
}
