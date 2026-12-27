package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Beta77NetEasePersistenceAndScrobbleTest {
    @Test
    fun likeOverrideGraceWindowIsFiveMinutesAndPreservesFreshLikes() {
        assertEquals(24 * 60 * 60_000L, NetEaseDirectRepository.LIKE_OVERRIDE_GRACE_MS)
        val now = 1_000_000L
        val staleServer = setOf(101L, 102L)
        val overrides = mapOf(
            201L to (true to now + NetEaseDirectRepository.LIKE_OVERRIDE_GRACE_MS),
            102L to (false to now + NetEaseDirectRepository.LIKE_OVERRIDE_GRACE_MS),
            301L to (true to now - 1L),
        )
        val merged = NetEaseDirectRepository.mergeLikedSongIds(staleServer, overrides, now)
        assertTrue(201L in merged)
        assertFalse(102L in merged)
        assertFalse(301L in merged)
        assertEquals(setOf(101L, 201L), merged)
    }

    @Test
    fun clientLogPayloadsMatchVerifiedOsxEapiContract() {
        val startJson = NetEaseDirectRepository.buildStartPlayLogsJson(songId = 42L, sourceId = 999L)
        assertTrue(startJson.contains("\"action\":\"startplay\""))
        assertTrue(startJson.contains("\"id\":42"))
        assertTrue(startJson.contains("\"content\":\"id=999\""))

        val playJson = NetEaseDirectRepository.buildScrobbleLogsJson(
            songId = 42L,
            playedSeconds = 185L,
            sourceId = 999L,
            completed = true,
            source = "list",
        )
        assertTrue(playJson.contains("\"action\":\"play\""))
        assertTrue(playJson.contains("\"end\":\"playend\""))
        assertTrue(playJson.contains("\"sourceId\":\"999\""))
        assertTrue(playJson.contains("\"time\":185"))
        assertTrue(playJson.contains("\"mainsite\":\"1\""))
        assertTrue(playJson.contains("\"mainsiteWeb\":\"1\""))
    }
}
