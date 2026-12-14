package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedFavoritesRepositoryTest {
    @Test
    fun mapsLocalNetEaseAndExternalTracksAcrossPlatforms() {
        val local = UnifiedFavoriteTrack.fromLocal(
            Song(
                id = 101L,
                title = "晴天",
                artist = "周杰伦",
                album = "叶惠美",
                durationMs = 269_000L,
                contentUri = "content://media/external/audio/media/101",
                artworkUri = null,
            ),
        )
        val netEase = UnifiedFavoriteTrack.fromNetEase(
            NetEaseTrack(
                id = 186016L,
                title = "七里香",
                artist = "周杰伦",
                album = "七里香",
                durationMs = 299_000L,
                coverUrl = "https://p1.music.126.net/example.jpg",
            ),
        )
        val qq = UnifiedFavoriteTrack.fromExternal(
            ExternalTrack(
                id = "0039MnYb0qxYhV",
                source = ExternalMusicSource.QQ,
                title = "稻香",
                artist = "周杰伦",
                album = "魔杰座",
                coverUrl = "https://y.gtimg.cn/example.jpg",
                durationMs = 223_000L,
            ),
        )
        val kugou = UnifiedFavoriteTrack.fromExternal(
            ExternalTrack(
                id = "kg-hash-123",
                source = ExternalMusicSource.KUGOU,
                title = "夜曲",
                artist = "周杰伦",
                durationMs = 226_000L,
            ),
        )

        assertEquals(FavoritePlatform.LOCAL, local.platform)
        assertEquals(FavoritePlatform.NETEASE, netEase.platform)
        assertEquals(FavoritePlatform.QQ, qq.platform)
        assertEquals(FavoritePlatform.KUGOU, kugou.platform)

        // Verify conversion back to playable models
        assertNull(local.toNetEaseTrack())
        assertNull(local.toExternalTrack())
        assertEquals(186016L, netEase.toNetEaseTrack()?.id)
        assertEquals("七里香", netEase.toNetEaseTrack()?.title)
        assertEquals(ExternalMusicSource.QQ, qq.toExternalTrack()?.source)
        assertEquals("0039MnYb0qxYhV", qq.toExternalTrack()?.id)
        assertEquals(ExternalMusicSource.KUGOU, kugou.toExternalTrack()?.source)

        // Verify platform lookup & unique keys
        assertEquals(FavoritePlatform.MIGU, FavoritePlatform.fromId("migu"))
        assertEquals(FavoritePlatform.KUWO, FavoritePlatform.fromExternalSource(ExternalMusicSource.KUWO))
        assertFalse(local.key == netEase.key)
        assertTrue(qq.key.startsWith("ext:qq:"))
    }
}
