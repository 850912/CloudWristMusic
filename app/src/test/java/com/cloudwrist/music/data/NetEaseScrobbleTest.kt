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
            "[{\"action\":\"startplay\",\"json\":{\"id\":186016,\"type\":\"song\",\"source\":\"list\",\"sourceId\":\"3778678\",\"mainsite\":\"1\",\"mainsiteWeb\":\"1\",\"content\":\"id=3778678\"}}]",
            startRaw,
        )
        val raw = NetEaseDirectRepository.buildScrobbleLogsJson(
            songId = 186016L,
            playedSeconds = 215L,
            sourceId = 3778678L,
            completed = true,
        )
        assertEquals(
            "[{\"action\":\"play\",\"json\":{\"download\":0,\"end\":\"playend\",\"id\":186016,\"sourceId\":\"3778678\",\"time\":215,\"type\":\"song\",\"wifi\":0,\"source\":\"list\",\"mainsite\":\"1\",\"mainsiteWeb\":\"1\",\"content\":\"id=3778678\"}}]",
            raw,
        )
        // Partial listens that already passed the 30s tracker gate must still send end="playend" and string sourceId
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
    fun buildCookieHeaderPreservesMacOsClientLogProfileOverSessionCookies() {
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
            includeAnonymousCookie = true,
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
        assertEquals("sess-123", pairs["JSESSIONID-WYYY"])
        assertEquals(1, header.split("; ").count { it.startsWith("os=") })
        assertFalse(header.contains("os=android"))
    }

    @Test
    fun trackerCountsOnlyPlayingTimeIgnoresShortSkipsAndPreventsDuplicates() {
        var now = 1_000L
        val tracker = ScrobbleSessionTracker { now }

        // Start track 1 (3 minutes)
        assertNull(tracker.onTrackChanged(songId = 1001L, durationMs = 180_000L, isPlaying = true))
        now += 15_000L // 15s played
        tracker.onIsPlayingChanged(false)
        now += 60_000L // 60s paused (must NOT count!)
        tracker.onIsPlayingChanged(true)
        now += 10_000L // total 25s played (< 30s threshold)

        // Switching early at 25s should NOT scrobble
        assertNull(tracker.onTrackChanged(songId = 1002L, durationMs = 200_000L, isPlaying = true))

        // Play track 2 for 75s, then skip -> should scrobble 75s with completed = false
        now += 75_000L
        val skipped = tracker.onTrackChanged(songId = 1003L, durationMs = 240_000L, isPlaying = true)
        assertNotNull(skipped)
        assertEquals(1002L, skipped!!.songId)
        assertEquals(75L, skipped.playedSeconds)
        assertEquals(false, skipped.completed)

        // Play track 3 to completion (240s) -> should scrobble once with completed = true
        now += 240_000L
        val finished = tracker.onTrackCompleted(willRepeatSameTrack = false)
        assertNotNull(finished)
        assertEquals(1003L, finished!!.songId)
        assertEquals(240L, finished.playedSeconds)
        assertTrue(finished.completed)

        // Flushing again must NOT double-report
        assertNull(tracker.flush(completed = false))
    }
}
