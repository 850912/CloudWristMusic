package com.cloudwrist.music.data

import org.junit.Assert.*
import org.junit.Test

class SongInfoMatchTest {
    private fun song(title: String = "黑键", artist: String = "林俊杰", album: String = "新地球") =
        Song(1, title, artist, album, 328000, "content://media/external/audio/media/1", null)

    @Test fun matchingUsesRecordingAndAlbumRatherThanFirstSearchResult() {
        val alternate = SongCandidate(1, "黑键", listOf("林俊杰"), "现场", 328000)
        val exact = SongCandidate(2, "黑键", listOf("林俊杰"), "新地球", 328186)
        assertEquals(2L, SongInfoMatch.choose(song(), listOf(alternate, exact))?.id)
    }

    @Test fun differentSingerLiveRecordingAndWrongDurationAreRejected() {
        assertNull(SongInfoMatch.choose(song(), listOf(
            SongCandidate(1, "黑键", listOf("其他歌手"), "新地球", 328000),
            SongCandidate(2, "黑键 (Live)", listOf("林俊杰"), "新地球", 328000),
            SongCandidate(3, "黑键", listOf("林俊杰"), "新地球", 300000),
        )))
    }

    @Test fun ambiguousAlbumsWithoutExactMatchAreRejected() {
        assertNull(SongInfoMatch.choose(song(album = "未知"), listOf(
            SongCandidate(1, "黑键", listOf("林俊杰"), "第一版", 328000),
            SongCandidate(2, "黑键", listOf("林俊杰"), "第二版", 328000),
        )))
    }

    @Test fun cacheKeySurvivesDecorationButChangesWhenFileIdentityChanges() {
        val original = song()
        assertEquals(SongInfoMatch.key(original), SongInfoMatch.key(original.copy(title = "新标题", artist = "新歌手")))
        assertNotEquals(SongInfoMatch.key(original), SongInfoMatch.key(original.copy(contentUri = "content://media/external/audio/media/2")))
        assertNotEquals(SongInfoMatch.key(original), SongInfoMatch.key(original.copy(durationMs = 1000)))
    }

    @Test fun simplifiedAndTraditionalNamesMatchWithoutLosingLiveQualifier() {
        val track = song("龙卷风", "周杰伦", "Jay").copy(durationMs = 250500)
        val studio = SongCandidate(1, "龍捲風", listOf("周杰倫"), "杰倫", 250867)
        val live = studio.copy(id = 2, title = "龍捲風 (Live)")
        assertEquals(studio, SongInfoMatch.choose(track, listOf(live, studio)))
        assertEquals("龙卷风", SongInfoMatch.simplify("龍捲風"))
    }
}
