package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningStatsAndExternalTest {
    @Test
    fun computesTopSongsFavoriteArtistsAndSourceBreakdown() {
        val records = listOf(
            PlaySessionRecord("s1", "moonride|hearts2hearts", "Moonride", "Hearts2Hearts", "全网聚合", 180L, 1_000L, "Phone"),
            PlaySessionRecord("s2", "moonride|hearts2hearts", "Moonride", "Hearts2Hearts", "全网聚合", 190L, 2_000L, "Watch"),
            PlaySessionRecord("s3", "with|rescene", "With", "RESCENE", "全网聚合", 210L, 3_000L, "Phone"),
            PlaySessionRecord("s4", "晴天|周杰伦", "晴天", "周杰伦", "本地音乐", 260L, 4_000L, "Watch"),
        )
        val summary = ListeningStatsRepository.computeSummary(records)
        assertEquals(840L, summary.totalSeconds)
        assertEquals(4, summary.totalPlays)
        assertEquals(3, summary.uniqueSongs)
        assertEquals(3, summary.uniqueArtists)
        assertEquals("Moonride", summary.topSongs.first().title)
        assertEquals(2, summary.topSongs.first().playCount)
        assertEquals("Hearts2Hearts", summary.topArtists.first().artist)
        assertEquals(370L, summary.topArtists.first().totalSeconds)
        assertEquals(580L, summary.sourceSeconds["全网聚合"])
        assertEquals(260L, summary.sourceSeconds["本地音乐"])
    }

    @Test
    fun externalTracksRankOfficialStudioAboveCoversAndNeverCarryNetEasePrefix() {
        val candidates = listOf(
            ExternalTrack("1", ExternalMusicSource.KUWO, "With (30秒试听版片段)", "RESCENE", "", durationMs = 30_000L),
            ExternalTrack("2", ExternalMusicSource.KUWO, "백화요란+With (2026 KGMA颁奖典礼现场)", "RESCENE", "", durationMs = 210_000L),
            ExternalTrack("3", ExternalMusicSource.KUWO, "With", "RESCENE (리센느)", "PULSE", durationMs = 198_000L),
            ExternalTrack("4", ExternalMusicSource.MIGU, "With (DJ版翻唱)", "某某翻唱", "", durationMs = 185_000L),
            ExternalTrack("5", ExternalMusicSource.MIGU, "Scene with Cranes", "Gidon Kremer", "Classical", durationMs = 220_000L),
        )
        val ranked = ExternalMusicRepository.rankOfficialStudioTracks(candidates, "With RESCENE")
        assertEquals("3", ranked.first().id)
        assertFalse(ranked.any { it.id == "5" })
        assertEquals("ext:kuwo:3", ranked.first().mediaId)
        assertTrue(ranked.first().mediaId.startsWith(ExternalTrack.EXTERNAL_MEDIA_PREFIX))
        assertFalse(ranked.first().mediaId.startsWith("netease:"))
        assertEquals(6, ExternalMusicSource.entries.size)
    }

    @Test
    fun amllShouldEmphasizeWordMatchesOfficialCjkAndLatinRules() {
        assertTrue(LyricTimeline.shouldEmphasizeWord("爱", 1_300L))
        assertFalse(LyricTimeline.shouldEmphasizeWord("爱", 950L))
        // Multi-character CJK phrase in one span is NOT a sustained single note
        assertFalse(LyricTimeline.shouldEmphasizeWord("在风中飘荡", 1_500L))
        assertTrue(LyricTimeline.shouldEmphasizeWord("stay", 1_350L))
        assertFalse(LyricTimeline.shouldEmphasizeWord("stay", 900L))
        assertFalse(LyricTimeline.shouldEmphasizeWord("I", 1_400L))
        assertFalse(LyricTimeline.shouldEmphasizeWord("extraordinary", 1_500L))
    }

    @Test
    fun stripsWordSyncedLeadingTitleArtistAndCreditHeaders() {
        val raw = listOf(
            LyricLine(0L, "锈 - h3R3/赵珂", words = listOf(LyricWord(0L, 500L, "锈 - h3R3/赵珂"))),
            LyricLine(1_000L, "词：h3R3/赵珂", words = listOf(LyricWord(1_000L, 500L, "词：h3R3/赵珂"))),
            LyricLine(2_000L, "曲：h3R3/赵珂", words = listOf(LyricWord(2_000L, 500L, "曲：h3R3/赵珂"))),
            LyricLine(3_000L, "编曲：DiESi", words = listOf(LyricWord(3_000L, 500L, "编曲：DiESi"))),
            LyricLine(4_000L, "制作人：h3R3/DiESi", words = listOf(LyricWord(4_000L, 500L, "制作人：h3R3/DiESi"))),
            LyricLine(16_000L, "让泪滴落在锈迹斑斑的琴弦", words = listOf(LyricWord(16_000L, 500L, "让"))),
        )
        val cleaned = LyricTimeline.stripLeadingMetadata(raw)
        assertEquals(1, cleaned.size)
        assertEquals(16_000L, cleaned.first().timeMs)
        assertEquals("让泪滴落在锈迹斑斑的琴弦", cleaned.first().text)
        assertTrue(LyricsSource.entries.contains(LyricsSource.APPLE_MUSIC))
    }

    @Test
    fun parsesAppleMusicHeadItunesKeyTranslations() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
              <head><metadata><iTunesMetadata>
                <translations>
                  <translation type="subtitle" xml:lang="en"><text for="L1">Moonride English</text></translation>
                  <translation type="subtitle" xml:lang="zh-Hans"><text for="L1">月光漫游</text></translation>
                </translations>
              </iTunesMetadata></metadata></head>
              <body><div>
                <p begin="00:05.000" end="00:08.000" itunes:key="L1"><span begin="00:05.000" end="00:08.000">Moonride</span></p>
              </div></body>
            </tt>
        """.trimIndent()
        val lines = TtmlParser.parseLines(ttml)
        assertEquals(1, lines.size)
        assertEquals("Moonride", lines.first().text)
        assertEquals("月光漫游", lines.first().translation)
    }

    @Test
    fun decodesHtmlAndPercentLyricEntitiesCleanly() {
        assertEquals("I'm \"here\" & you", LyricTimeline.decodeEntities("I&#39;m &quot;here&quot; &amp; you"))
        assertEquals("Don't stop", LyricTimeline.decodeEntities("Don%27t%20stop"))
    }

    @Test
    fun findsDuplicateLocalSongsPreservingHighestPriorityCopy() {
        val s1 = Song(1L, "晴天", "周杰伦", "叶惠美", 269_000L, "file:///a.mp3", null, origin = SongOrigin.NETEASE_DOWNLOAD)
        val s2 = Song(2L, "晴天", "周杰伦", "叶惠美", 269_000L, "content://b", null, origin = SongOrigin.LOCAL)
        val s3 = Song(3L, "Moonride", "Hearts2Hearts", "Moonride", 176_000L, "file:///c.mp3", null, origin = SongOrigin.LOCAL)
        val dups = LocalMusicRepository.findDuplicateSongs(listOf(s1, s2, s3))
        assertEquals(1, dups.size)
        assertEquals(2L, dups.first().id)
    }

    @Test
    fun upgradesLowResCoverUrlsForPhoneHd() {
        assertEquals(
            "https://p1.music.126.net/abc/123.jpg?param=1024y1024",
            ArtworkRepository.upgradeCoverUrl("http://p1.music.126.net/abc/123.jpg?param=200y200", highRes = true),
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/1000x1000bb.jpg",
            ArtworkRepository.upgradeCoverUrl("https://is1-ssl.mzstatic.com/image/thumb/Music/100x100bb.jpg", highRes = true),
        )
    }

    @Test
    fun lyricsLookupKeysBridgeLocalAndCloudIds() {
        val localKeys = LyricsIdentity.lookupKeys("晴天", "周杰伦", "叶惠美", 269_000L, null)
        val cloudKeys = LyricsIdentity.lookupKeys("晴天", "周杰伦", "叶惠美", 269_000L, 186016L)
        assertTrue(localKeys.any { it in cloudKeys })
    }

    @Test
    fun hasSyncedTimelineRejectsUnsyncedPlainTextLyrics() {
        val plain = LyricsResult("第一行没有时间轴\n第二行也没有时间轴", synced = false, source = LyricsSource.LOCAL)
        val timed = LyricsResult("[00:05.00]晴天\n[00:10.00]故事的小黄花", synced = true, source = LyricsSource.QQ_MUSIC)
        assertFalse(LyricTimeline.hasSyncedTimeline(plain))
        assertTrue(LyricTimeline.hasSyncedTimeline(timed))
    }

    @Test
    fun deviceSyncPolicy_enforcesWifiBluetoothAndRetryLimits() {
        assertEquals(60L * 60L * 1000L, DeviceSyncPolicy.AUTO_INTERVAL_MS)
        assertEquals(10L * 60L * 1000L, DeviceSyncPolicy.RETRY_DELAY_MS)
        assertEquals(3, DeviceSyncPolicy.MAX_RETRIES)

        assertTrue(DeviceSyncPolicy.shouldRunAutoSync(autoEnabled = true, wifiConnected = true, bluetoothConnected = true))
        assertFalse(DeviceSyncPolicy.shouldRunAutoSync(autoEnabled = true, wifiConnected = true, bluetoothConnected = false))
        assertFalse(DeviceSyncPolicy.shouldRunAutoSync(autoEnabled = true, wifiConnected = false, bluetoothConnected = true))
        assertFalse(DeviceSyncPolicy.shouldRunAutoSync(autoEnabled = false, wifiConnected = true, bluetoothConnected = true))

        assertEquals(DeviceSyncPolicy.AUTO_INTERVAL_MS, DeviceSyncPolicy.nextDelayMs(succeeded = true, failedRetryCount = 0))
        assertEquals(DeviceSyncPolicy.RETRY_DELAY_MS, DeviceSyncPolicy.nextDelayMs(succeeded = false, failedRetryCount = 1))
        assertEquals(DeviceSyncPolicy.RETRY_DELAY_MS, DeviceSyncPolicy.nextDelayMs(succeeded = false, failedRetryCount = 3))
        assertEquals(DeviceSyncPolicy.AUTO_INTERVAL_MS, DeviceSyncPolicy.nextDelayMs(succeeded = false, failedRetryCount = 4))
    }
}
