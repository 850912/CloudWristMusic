package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Beta76DedupAndLyricsTest {
    private fun song(id: Long, title: String, artist: String, durationMs: Long, origin: SongOrigin = SongOrigin.LOCAL) =
        Song(
            id = id,
            title = title,
            artist = artist,
            album = "",
            durationMs = durationMs,
            contentUri = "content://media/$id",
            artworkUri = null,
            origin = origin,
        )

    @Test
    fun findsDuplicatesWithDifferentFilenamesAndTags() {
        val songs = listOf(
            song(1, "晴天", "周杰伦", 269_500L, SongOrigin.NETEASE_DOWNLOAD),
            song(2, "01. 周杰伦 - 晴天 [FLAC] (1)", "", 269_600L, SongOrigin.LOCAL),
            song(3, "晴天 (无损)", "周杰伦 / Jay Chou", 269_400L, SongOrigin.LOCAL),
            song(4, "晴天 (Live)", "周杰伦", 269_500L, SongOrigin.LOCAL),
        )
        val dups = LocalMusicRepository.findDuplicateSongs(songs).map { it.id }.toSet()
        assertEquals(setOf(2L, 3L), dups)
    }

    @Test
    fun findsDuplicatesByArtistAndExactDurationWhenTitleRenamed() {
        val songs = listOf(
            song(10, "七里香", "周杰伦", 299_000L, SongOrigin.NETEASE_DOWNLOAD),
            song(11, "七里香-官方高清版", "周杰伦", 299_200L, SongOrigin.LOCAL),
            song(12, "稻香", "周杰伦", 223_000L, SongOrigin.LOCAL),
        )
        val dups = LocalMusicRepository.findDuplicateSongs(songs).map { it.id }.toSet()
        assertEquals(setOf(11L), dups)
    }

    @Test
    fun stripsLeadingSongTitleProviderAndArtistCredits() {
        val lines = listOf(
            LyricLine(0L, "《晴天》"),
            LyricLine(500L, "歌词提供：某网友"),
            LyricLine(1000L, "歌曲家：周杰伦"),
            LyricLine(1500L, "词作家：周杰伦"),
            LyricLine(2000L, "感谢张三提供歌词"),
            LyricLine(4000L, "故事的小黄花"),
            LyricLine(7000L, "从出生那年就飘着"),
        )
        val cleaned = LyricTimeline.stripLeadingMetadata(lines, songTitle = "晴天", songArtist = "周杰伦")
        assertTrue(cleaned.first().text == "故事的小黄花")
        assertEquals(2, cleaned.size)
    }
}
