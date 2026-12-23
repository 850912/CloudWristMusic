package com.cloudwrist.music

import com.cloudwrist.music.data.M3uEntry
import com.cloudwrist.music.data.NetEaseDirectRepository
import com.cloudwrist.music.data.NetEaseQuality
import com.cloudwrist.music.data.PlaylistAndLyricExporter
import com.cloudwrist.music.data.SelfHostedMusicRepository
import com.cloudwrist.music.data.SelfHostedProtocol
import com.cloudwrist.music.data.SelfHostedServer
import com.cloudwrist.music.playback.AudioEffectsManager
import com.cloudwrist.music.playback.AutoEqDatabase
import com.cloudwrist.music.util.CrashLogManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Release120UpgradeTests {

    @Test
    fun autoEqDatabaseHasValidTenBandCurvesAndMatchesBluetoothNames() {
        assertTrue(AutoEqDatabase.profiles.size >= 12)
        for (p in AutoEqDatabase.profiles) {
            assertEquals("Profile ${p.id} must have 10 bands", 10, p.gains10Db.size)
            assertNotNull("findById(${p.id}) should succeed", AutoEqDatabase.findById(p.id))
        }
        assertEquals("samsung_buds3_pro", AutoEqDatabase.matchByDeviceName("Galaxy Buds3 Pro")?.id)
        assertEquals("samsung_buds3", AutoEqDatabase.matchByDeviceName("Samsung Galaxy Buds3")?.id)
        assertEquals("apple_airpods_pro_2", AutoEqDatabase.matchByDeviceName("我的 AirPods Pro 2")?.id)
        assertEquals("sony_wf_1000xm5", AutoEqDatabase.matchByDeviceName("WF-1000XM5")?.id)
        assertEquals("huawei_freebuds_pro3", AutoEqDatabase.matchByDeviceName("HUAWEI FreeBuds Pro 3")?.id)
        assertNull(AutoEqDatabase.matchByDeviceName("Generic Bluetooth Speaker"))
        assertNull(AutoEqDatabase.matchByDeviceName(null))

        val buds3Pro = AutoEqDatabase.findById("samsung_buds3_pro")!!
        assertTrue("Warm-Musical Buds3 Pro 31Hz sub-bass must not be cut", buds3Pro.gains10Db[0] >= 0f)
        assertTrue("Warm-Musical Buds3 Pro 250Hz mud pocket must be cut", buds3Pro.gains10Db[3] < 0f)
    }

    @Test
    fun replayGainOnlyAppliesWhenLoudnessNormalizationIsEnabled() {
        assertEquals(
            0f,
            AudioEffectsManager.resolveEffectiveReplayGainDb(-7.5f, loudnessNorm = false, bypassDsp = false),
            1e-4f,
        )
        assertEquals(
            -7.5f,
            AudioEffectsManager.resolveEffectiveReplayGainDb(-7.5f, loudnessNorm = true, bypassDsp = false),
            1e-4f,
        )
        assertEquals(
            0f,
            AudioEffectsManager.resolveEffectiveReplayGainDb(-7.5f, loudnessNorm = true, bypassDsp = true),
            1e-4f,
        )
        assertEquals(
            -12.0f,
            AudioEffectsManager.resolveEffectiveReplayGainDb(-18.0f, loudnessNorm = true, bypassDsp = false),
            1e-4f,
        )
    }

    @Test
    fun losslessAudioResolutionPrioritizes24BitMasterWhenSignedInAndSkipsExtraCallsForGuest() {
        val losslessAttempts = NetEaseDirectRepository.buildAudioResolveAttempts(NetEaseQuality.LOSSLESS, hasAuth = true)
        assertTrue(losslessAttempts.size >= 3)
        assertEquals("jymaster", losslessAttempts[0].first)
        assertEquals("hires", losslessAttempts[1].first)
        assertEquals("lossless", losslessAttempts[2].first)

        val guestAttempts = NetEaseDirectRepository.buildAudioResolveAttempts(NetEaseQuality.LOSSLESS, hasAuth = false)
        assertEquals(listOf("lossless", "exhigh", "standard"), guestAttempts.map { it.first })

        val dolbyAttempts = NetEaseDirectRepository.buildAudioResolveAttempts(NetEaseQuality.DOLBY, hasAuth = true)
        val fallbackLevels = dolbyAttempts.map { it.first }
        assertTrue(fallbackLevels.indexOf("jymaster") in 1 until fallbackLevels.indexOf("hires"))
        assertTrue(fallbackLevels.indexOf("hires") < fallbackLevels.indexOf("lossless"))

        assertTrue(NetEaseDirectRepository.isLosslessOrMasterLevel("jymaster"))
        assertTrue(NetEaseDirectRepository.isLosslessOrMasterLevel("hires"))
        assertTrue(NetEaseDirectRepository.isLosslessOrMasterLevel("jyeffect"))
        assertTrue(NetEaseDirectRepository.isLosslessOrMasterLevel("lossless"))
        assertFalse(NetEaseDirectRepository.isLosslessOrMasterLevel("exhigh"))
    }

    @Test
    fun playlistM3u8FormatAndParseRoundTrip() {
        val entries = listOf(
            M3uEntry("夜曲", "周杰伦", 226, "/storage/emulated/0/Music/夜曲.flac"),
            M3uEntry("晴天", "周杰伦", 269, "/storage/emulated/0/Music/晴天.mp3"),
        )
        val m3u = PlaylistAndLyricExporter.formatM3u8("通勤歌单", entries)
        assertTrue(m3u.startsWith("#EXTM3U"))
        assertTrue(m3u.contains("#PLAYLIST:通勤歌单"))

        val (title, parsed) = PlaylistAndLyricExporter.parseM3u8(m3u)
        assertEquals("通勤歌单", title)
        assertEquals(2, parsed.size)
        assertEquals("夜曲", parsed[0].title)
        assertEquals("周杰伦", parsed[0].artist)
        assertEquals(226, parsed[0].durationSec)
        assertEquals("/storage/emulated/0/Music/夜曲.flac", parsed[0].pathOrUri)
        assertEquals("晴天", parsed[1].title)
    }

    @Test
    fun webDavEntriesSeparateSubfoldersAndAudioFilesWithoutSelfLoop() {
        val server = SelfHostedServer(
            id = "dav1",
            name = "家庭NAS",
            protocol = SelfHostedProtocol.WEBDAV,
            baseUrl = "https://nas.example.com/dav/music",
            username = "u",
            password = "p",
        )
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/dav/music/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/music/LiveAlbums/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/music/%E5%91%A8%E6%9D%B0%E4%BC%A6%20-%20%E7%A8%BB%E9%A6%99.flac</D:href>
                <D:propstat><D:prop><D:resourcetype/></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/music/cover.jpg</D:href>
                <D:propstat><D:prop><D:resourcetype/></D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val result = SelfHostedMusicRepository.parseWebDavEntries(xml, server)
        assertEquals(1, result.folders.size)
        assertEquals("LiveAlbums", result.folders[0].name)
        assertEquals("https://nas.example.com/dav/music/LiveAlbums/", result.folders[0].url)

        assertEquals(1, result.tracks.size)
        assertEquals("稻香", result.tracks[0].title)
        assertEquals("周杰伦", result.tracks[0].artist)
        assertTrue(result.tracks[0].directStreamUrl.contains("u:p@nas.example.com"))
    }

    @Test
    fun crashLogManagerFormatsAndPrunesOldReports() {
        val text = CrashLogManager.formatCrashText(
            threadName = "main",
            throwable = IllegalStateException("DSP test fault"),
            versionLabel = "1.2.0.0 (210)",
            deviceInfo = "UnitTestDevice",
            breadcrumbs = listOf("[10:00:00][Playback] Started FLAC"),
        )
        assertTrue(text.contains("1.2.0.0 (210)"))
        assertTrue(text.contains("IllegalStateException: DSP test fault"))
        assertTrue(text.contains("Started FLAC"))

        val tempDir = Files.createTempDirectory("crash_prune_test").toFile()
        try {
            for (i in 1..10) {
                val f = File(tempDir, "crash_$i.log")
                f.writeText("log $i")
                f.setLastModified(1_000_000L + i * 1_000L)
            }
            CrashLogManager.pruneOldLogs(tempDir, maxKeep = 4)
            val remaining = tempDir.listFiles()?.map { it.name }?.toSet().orEmpty()
            assertEquals(4, remaining.size)
            assertTrue("crash_10.log" in remaining)
            assertTrue("crash_7.log" in remaining)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
