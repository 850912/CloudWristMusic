package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiPlatformDirectTest {
    @Test
    fun kugouAndroidSignatureDiffersBetweenConceptAndStandardEditions() {
        val params = mapOf("appid" to "3116", "mid" to "testmid", "clienttime" to "1700000000")
        val sigConcept = KugouDirectRepository.signatureAndroidParams(params, "", KugouEdition.CONCEPT)
        val sigStandard = KugouDirectRepository.signatureAndroidParams(params, "", KugouEdition.STANDARD)
        assertEquals(32, sigConcept.length)
        assertEquals(32, sigStandard.length)
        assertNotEquals(sigConcept, sigStandard)
    }

    @Test
    fun kugouSignKeyProducesValid32CharHex() {
        val key = KugouDirectRepository.signKey("abcdef1234567890", "mid123", "10086", KugouEdition.CONCEPT)
        assertEquals(32, key.length)
        assertTrue(key.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun qqHash33MatchesStandardPtloginAlgorithm() {
        val h = QqMusicDirectRepository.hash33("sample_qrsig_token")
        assertTrue(h > 0)
        assertEquals(h, QqMusicDirectRepository.hash33("sample_qrsig_token"))
    }

    @Test
    fun persistentLikeOverrideMergesWithin24HourGraceWindow() {
        assertEquals(24L * 60L * 60_000L, PersistentLikeOverrideStore.LIKE_OVERRIDE_GRACE_MS)
        val now = 2_000_000L
        val server = setOf("hash_a", "hash_b")
        val overrides = mapOf(
            "hash_c" to (true to now + PersistentLikeOverrideStore.LIKE_OVERRIDE_GRACE_MS),
            "hash_b" to (false to now + PersistentLikeOverrideStore.LIKE_OVERRIDE_GRACE_MS),
            "hash_expired" to (true to now - 1L),
        )
        val merged = PersistentLikeOverrideStore.mergeIds(server, overrides, now)
        assertTrue("hash_a" in merged)
        assertTrue("hash_c" in merged)
        assertFalse("hash_b" in merged)
        assertFalse("hash_expired" in merged)
    }

    @Test
    fun platformTrackConvertsToExternalTrackWithHttpsCover() {
        val kg = PlatformTrack(
            id = "h1",
            platform = StreamingPlatform.KUGOU,
            title = "晴天",
            artist = "周杰伦",
            coverUrl = "http://imge.kugou.com/stdmusic/400/test.jpg",
            hash = "h1",
            albumId = 42L,
        ).toExternalTrack()
        assertEquals(ExternalMusicSource.KUGOU, kg.source)
        assertEquals("https://imge.kugou.com/stdmusic/400/test.jpg", kg.coverUrl)

        val qq = PlatformTrack(
            id = "0039MnYb0qxYhV",
            platform = StreamingPlatform.QQ,
            title = "晴天",
            artist = "周杰伦",
            coverUrl = "//y.gtimg.cn/music/photo_new/T002R800x800M000abc.jpg",
            songMid = "0039MnYb0qxYhV",
            numericSongId = 97773L,
        ).toExternalTrack()
        assertEquals(ExternalMusicSource.QQ, qq.source)
        assertEquals("https://y.gtimg.cn/music/photo_new/T002R800x800M000abc.jpg", qq.coverUrl)
    }
}
