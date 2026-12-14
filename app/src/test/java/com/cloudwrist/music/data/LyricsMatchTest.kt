package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsMatchTest {

    @Test
    fun matchesHitSongAcrossOriginalAndCompilationAlbums() {
        val candidates = listOf(
            SongCandidate(101L, "晴天", listOf("周杰伦"), "叶惠美", 269_000L),
            SongCandidate(102L, "晴天", listOf("周杰伦"), "周杰伦精选集", 269_200L),
        )
        val matched = LyricsMatcher.choose("晴天", "周杰伦", "", 269_000L, candidates)
        assertEquals(101L, matched?.id)
    }

    @Test
    fun rejectsWrongArtistEvenWhenTitleAndDurationMatch() {
        val candidates = listOf(
            SongCandidate(201L, "晴天", listOf("翻唱歌手甲"), "翻唱合集", 269_000L),
        )
        val matched = LyricsMatcher.choose("晴天", "周杰伦", "", 269_000L, candidates)
        assertNull(matched)
    }

    @Test
    fun rejectsShortSubstringFalsePositive() {
        val candidates = listOf(
            SongCandidate(301L, "Love Story", listOf("Taylor Swift"), "Fearless", 235_000L),
        )
        val matched = LyricsMatcher.choose("Love", "Taylor Swift", "", 235_000L, candidates)
        assertNull(matched)
    }

    @Test
    fun handlesUnknownArtistOnlyWithExactTitleAndTightDuration() {
        val candidates = listOf(
            SongCandidate(401L, "夜曲", listOf("周杰伦"), "十一月的萧邦", 226_000L),
        )
        assertEquals(401L, LyricsMatcher.choose("夜曲", "未知音乐人", "", 227_500L, candidates)?.id)
        assertNull(LyricsMatcher.choose("夜曲", "未知音乐人", "", 250_000L, candidates))
    }

    @Test
    fun matchesOstSubtitleAndArtistAlias() {
        val cands = listOf(
            SongCandidate(101L, "孤勇者", listOf("陈奕迅"), "孤勇者", 256_000L),
            SongCandidate(102L, "光年之外", listOf("邓紫棋"), "新的心跳", 235_000L),
        )
        val ostHit = LyricsMatcher.choose(
            title = "孤勇者 (《英雄联盟：双城之战》动画剧集中文主题曲)",
            artist = "陈奕迅",
            album = "",
            durationMs = 256_000L,
            candidates = cands,
        )
        assertEquals(101L, ostHit?.id)

        val aliasHit = LyricsMatcher.choose(
            title = "光年之外",
            artist = "G.E.M. 邓紫棋",
            album = "",
            durationMs = 235_000L,
            candidates = cands,
        )
        assertEquals(102L, aliasHit?.id)
    }
}
