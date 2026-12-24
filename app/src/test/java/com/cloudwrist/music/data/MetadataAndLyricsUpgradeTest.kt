package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataAndLyricsUpgradeTest {
    @Test
    fun titleArtistParserSplitsPlusDashUnderscoreAndCleansNoise() {
        assertEquals("晴天" to "周杰伦", TitleArtistParser.split("晴天+周杰伦", ""))
        assertEquals("晴天" to "周杰伦", TitleArtistParser.split("晴天 + 周杰伦 [FLAC]", "未知音乐人"))
        assertEquals("稻香" to "周杰伦", TitleArtistParser.split("01. 稻香_周杰伦 (320k).mp3", "<unknown>"))
        assertEquals("晴天" to "周杰伦", TitleArtistParser.split("周杰伦 - 晴天", "周杰伦"))
        assertEquals("晴天" to "周杰伦", TitleArtistParser.split("晴天 - 周杰伦", "周杰伦"))
    }

    @Test
    fun queryVariantsIncludesSwappedOrderForAmbiguousEmbeddedArtist() {
        val variants = TitleArtistParser.queryVariants("晴天+周杰伦", "")
        assertTrue(variants.contains("晴天" to "周杰伦"))
        assertTrue(variants.contains("周杰伦" to "晴天"))
    }

    @Test
    fun songInfoMatchChooseHandlesTitlePlusArtistWithUnknownArtistTag() {
        val song = Song(
            id = 1L,
            title = "晴天+周杰伦",
            artist = "未知音乐人",
            album = "",
            durationMs = 269_000L,
            contentUri = "content://media/external/audio/media/1",
            artworkUri = null,
            sourceTitle = "晴天+周杰伦",
            sourceArtist = "未知音乐人",
            sourceAlbum = "",
        )
        val studio = SongCandidate(186016L, "晴天", listOf("周杰伦"), "叶惠美", 269_000L, "https://p1.music.126.net/a.jpg", "网易云音乐")
        val live = SongCandidate(186017L, "晴天 (Live)", listOf("周杰伦"), "地表最强演唱会", 275_000L, "", "QQ音乐")
        val other = SongCandidate(999L, "七里香", listOf("周杰伦"), "七里香", 299_000L, "", "酷狗音乐")

        val ranked = SongInfoMatch.rank(song, listOf(other, live, studio))
        assertEquals(studio.id, ranked.first().id)

        val chosen = SongInfoMatch.choose(song, listOf(other, live, studio))
        assertNotNull(chosen)
        assertEquals(studio.id, chosen!!.id)
    }
}
