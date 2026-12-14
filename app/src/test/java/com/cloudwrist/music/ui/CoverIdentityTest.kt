package com.cloudwrist.music.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverIdentityTest {
    @Test
    fun sameSongHasStableIdentityAcrossScreensAndReloads() {
        val identity = CoverIdentity.forSong("晴天", "周杰伦")
        assertEquals(identity, CoverIdentity.forSong("晴天", "周杰伦"))
        assertEquals(identity, CoverIdentity.forSong(" 晴天 ", " 周杰伦 "))
        assertEquals("晴", identity.glyph)
        assertNotEquals(identity, CoverIdentity.forSong("晴天", "另一位歌手"))
    }

    @Test
    fun missingCoversHaveManyDistinctDesignsEvenWithSameInitial() {
        val identities = (1..100).map { CoverIdentity.forSong("Song $it", "Artist") }
        assertTrue(identities.toSet().size > 70)
        assertTrue(identities.map { it.colorIndex }.toSet().size >= 9)
        assertEquals(6, identities.map { it.pattern }.toSet().size)
        assertTrue(identities.all { it.colorIndex in 0..9 && it.pattern in 0..5 && it.variation in 0..7 })
    }

    @Test
    fun emptyNamesAndPunctuationRemainSafeToDisplay() {
        assertEquals("?", CoverIdentity.forSong("", "").glyph)
        assertEquals("?", CoverIdentity.forSong("!@#", "artist").glyph)
        assertEquals("A", CoverIdentity.forSong("  -alpha", "artist").glyph)
        assertEquals("夜", CoverIdentity.forSong("夜曲", "artist").glyph)
    }
}
