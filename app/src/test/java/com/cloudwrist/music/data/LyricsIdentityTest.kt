package com.cloudwrist.music.data

import org.junit.Assert.*
import org.junit.Test

class LyricsIdentityTest {
    @Test fun exactIdReplacesSearchIdentityAndSeparatesRecordings() {
        val searched = LyricsIdentity.key("Song", "Artist", "Album", 180000, null)
        val exact = LyricsIdentity.key("Song", "Artist", "Album", 180000, 42)
        assertNotEquals(searched, exact)
        assertNotEquals(exact, LyricsIdentity.key("Song", "Artist", "Album", 180000, 43))
        assertEquals(exact, LyricsIdentity.key("Changed metadata", "Artist", "", 0, 42))
    }

    @Test fun albumAndLiveQualifierRemainPartOfRecordingIdentity() {
        val studio = LyricsIdentity.key("Song", "Artist", "Album", 180000, null)
        assertNotEquals(studio, LyricsIdentity.key("Song (Live)", "Artist", "Album", 180000, null))
        assertNotEquals(studio, LyricsIdentity.key("Song", "Artist", "Other album", 180000, null))
    }

    @Test fun substringTitleIsNotAcceptedAsTheSameRecording() {
        val song = Song(1, "Song", "Artist", "Album", 180000, "", null)
        assertNull(SongInfoMatch.choose(song, listOf(SongCandidate(42, "Song Part Two", listOf("Artist"), "Album", 180000))))
    }
}
