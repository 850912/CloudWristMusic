package com.cloudwrist.music

import com.cloudwrist.music.data.LyricLine
import com.cloudwrist.music.data.Song
import com.cloudwrist.music.playback.PlaybackExtrasHost
import com.cloudwrist.music.ui.LocalLibraryGroupTab
import com.cloudwrist.music.ui.PosterAspectRatio
import com.cloudwrist.music.ui.buildLocalSongGroups
import com.cloudwrist.music.ui.computeLyricLoopBoundsMs
import com.cloudwrist.music.ui.filterShortLocalSongs
import com.cloudwrist.music.ui.resolvePosterCanonical1080Height
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Beta32FeaturesTest {

    @Test
    fun posterAspectRatioRespectsPresetsAndExpandsForTallContent() {
        assertEquals(960, resolvePosterCanonical1080Height(950, PosterAspectRatio.AUTO))
        assertEquals(1440, resolvePosterCanonical1080Height(950, PosterAspectRatio.PORTRAIT_3_4))
        assertEquals(1920, resolvePosterCanonical1080Height(950, PosterAspectRatio.STORY_9_16))
        // Tall content exceeds 3:4 preset -> expands naturally without clipping
        assertEquals(1680, resolvePosterCanonical1080Height(1675, PosterAspectRatio.PORTRAIT_3_4))
        // Upper bound clamp
        assertEquals(2592, resolvePosterCanonical1080Height(3200, PosterAspectRatio.STORY_9_16))
    }

    @Test
    fun crossfadeSecondsClampsCleanlyBetweenZeroAndFive() {
        assertEquals(0, PlaybackExtrasHost.clampCrossfadeSeconds(-3))
        assertEquals(0, PlaybackExtrasHost.clampCrossfadeSeconds(0))
        assertEquals(3, PlaybackExtrasHost.clampCrossfadeSeconds(3))
        assertEquals(5, PlaybackExtrasHost.clampCrossfadeSeconds(5))
        assertEquals(5, PlaybackExtrasHost.clampCrossfadeSeconds(12))
    }

    @Test
    fun lyricLoopBoundsHandleSingleLineAndAbInterval() {
        val lines = listOf(
            LyricLine(10_000L, "Line A"),
            LyricLine(15_000L, "Line B"),
            LyricLine(21_000L, "Line C", endTimeMs = 25_000L),
        )
        val single = computeLyricLoopBoundsMs(lines, 0, 0, 180_000L)
        assertEquals(10_000L to 15_000L, single)

        val range = computeLyricLoopBoundsMs(lines, 0, 1, 180_000L)
        assertEquals(10_000L to 21_000L, range)

        val lastLine = computeLyricLoopBoundsMs(lines, 2, 2, 180_000L)
        assertEquals(21_000L to 25_000L, lastLine)

        val unsynced = computeLyricLoopBoundsMs(listOf(LyricLine(-1L, "Plain")), 0, 0, 180_000L)
        assertNull(unsynced)
    }

    @Test
    fun shortAudioFilterAndLocalGroupingWorkAsExpected() {
        val s1 = Song(1L, "Ringtone", "Sys", "Alerts", 12_000L, "", artworkUri = null, filePath = "/storage/emulated/0/Ringtones/r.mp3")
        val s2 = Song(2L, "Track 1", "Artist A", "Album X", 210_000L, "", artworkUri = null, filePath = "/storage/emulated/0/Music/t1.mp3")
        val s3 = Song(3L, "Track 2", "Artist A", "Album Y", 185_000L, "", artworkUri = null, filePath = "/storage/emulated/0/Music/t2.mp3")
        val s4 = Song(4L, "Track 3", "Artist B", "Album X", 0L, "", artworkUri = null, filePath = "/storage/emulated/0/Download/t3.flac")
        val all = listOf(s1, s2, s3, s4)

        assertEquals(4, filterShortLocalSongs(all, hideShortAudio = false).size)
        val filtered = filterShortLocalSongs(all, hideShortAudio = true)
        assertEquals(3, filtered.size)
        assertTrue(filtered.none { it.id == 1L })

        val byArtist = buildLocalSongGroups(filtered, LocalLibraryGroupTab.ARTIST)
        assertEquals(2, byArtist.size)
        assertEquals("Artist A", byArtist.first().title)
        assertEquals(2, byArtist.first().songs.size)

        val byFolder = buildLocalSongGroups(filtered, LocalLibraryGroupTab.FOLDER)
        assertEquals(2, byFolder.size)
        assertNotNull(byFolder.firstOrNull { it.title == "Music" && it.songs.size == 2 })
    }
}
