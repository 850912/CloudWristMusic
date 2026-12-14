package com.cloudwrist.music.data

import com.cloudwrist.music.playback.ScrobbleSessionTracker
import org.junit.Assert.assertEquals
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
            "[{\"action\":\"play\",\"json\":{\"download\":0,\"end\":\"playend\",\"id\":186016,\"sourceId\":3778678,\"time\":215,\"type\":\"song\",\"wifi\":0,\"source\":\"list\",\"mainsite\":\"1\",\"mainsiteWeb\":\"1\",\"content\":\"id=3778678\"}}]",
            raw,
        )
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
