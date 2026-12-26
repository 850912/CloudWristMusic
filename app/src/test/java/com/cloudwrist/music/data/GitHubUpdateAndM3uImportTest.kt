package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateAndM3uImportTest {

    @Test
    fun compareVersionsHandlesReleaseAndBetaCorrectly() {
        assertTrue(GitHubUpdateChecker.compareVersions("1.2.0.0", "v1.2.1.0") > 0)
        assertEquals(0, GitHubUpdateChecker.compareVersions("1.2.0.0", "v1.2.0.0"))
        assertTrue(GitHubUpdateChecker.compareVersions("1.2.0.0-beta77", "v1.2.0.0") > 0)
        assertTrue(GitHubUpdateChecker.compareVersions("1.3.0.0", "v1.2.0.0") < 0)
    }

    @Test
    fun parseReleaseJsonDetectsNewerBuildAndApkAsset() {
        val sample = """
            {
              "tag_name": "v1.2.0.0",
              "name": "v1.2.0.0 (b215)",
              "body": "新版本更新说明",
              "html_url": "https://github.com/850912/CloudWristMusic/releases/tag/v1.2.0.0",
              "assets": [
                {
                  "name": "CloudWristMusic-v1.2.0.0-b215-release.apk",
                  "browser_download_url": "https://github.com/850912/CloudWristMusic/releases/download/v1.2.0.0/CloudWristMusic-v1.2.0.0-b215-release.apk"
                }
              ]
            }
        """.trimIndent()
        val resNewer = GitHubUpdateChecker.parseReleaseJson(sample, "1.2.0.0", 210L)
        assertTrue(resNewer.hasUpdate)
        assertEquals("v1.2.0.0", resNewer.latestTag)
        assertTrue(resNewer.apkDownloadUrl?.endsWith(".apk") == true)

        val resSame = GitHubUpdateChecker.parseReleaseJson(sample, "1.2.0.0", 215L)
        assertFalse(resSame.hasUpdate)
    }

    @Test
    fun matchM3uEntriesMatchesByPathFileNameAndTitle() {
        val songs = listOf(
            Song(id = 1L, title = "晴天", artist = "周杰伦", album = "叶惠美", durationMs = 269_000L, contentUri = "content://media/1", filePath = "/storage/Music/qingtian.flac", artworkUri = null),
            Song(id = 2L, title = "七里香", artist = "周杰伦", album = "七里香", durationMs = 299_000L, contentUri = "content://media/2", filePath = "/storage/Music/qilixiang.mp3", artworkUri = null),
        )
        val raw = """
            #EXTM3U
            #PLAYLIST:经典收藏
            #EXTINF:269,周杰伦 - 晴天
            /other/device/qingtian.flac
            #EXTINF:299,周杰伦 - 七里香
            content://unknown/999
        """.trimIndent()
        val (title, entries) = PlaylistAndLyricExporter.parseM3u8(raw)
        assertEquals("经典收藏", title)
        val matched = PlaylistAndLyricExporter.matchM3uEntriesToSongs(entries, songs)
        assertEquals(2, matched.size)
        assertEquals(listOf(1L, 2L), matched.map { it.id })
    }

    @Test
    fun compareVersionsHandlesBetaProgressionAndStablePrecedence() {
        assertTrue(GitHubUpdateChecker.compareVersions("1.3.0.0beta3", "v1.3.0.0beta5") > 0)
        assertTrue(GitHubUpdateChecker.compareVersions("1.3.0.0beta4", "v1.3.0.0") > 0)
        assertTrue(GitHubUpdateChecker.compareVersions("1.3.0.0", "v1.3.0.0beta4") < 0)
        assertEquals(0, GitHubUpdateChecker.compareVersions("1.3.0.0beta5", "v1.3.0.0beta5"))
    }

    @Test
    fun parseStaticManifestSelectsPrereleaseForBetaUsersAndStableForStableUsers() {
        val manifest = """
            {
              "stable": {
                "tag_name": "v1.2.0.0",
                "version_code": 210,
                "name": "v1.2.0.0 (b210)",
                "body": "稳定版",
                "html_url": "https://github.com/850912/CloudWristMusic/releases/tag/v1.2.0.0",
                "apk_url": "https://example.com/stable.apk"
              },
              "prerelease": {
                "tag_name": "v1.3.0.0beta5",
                "version_code": 215,
                "name": "v1.3.0.0beta5 (b215)",
                "body": "预发行版",
                "html_url": "https://github.com/850912/CloudWristMusic/releases/tag/v1.3.0.0beta5",
                "apk_url": "https://example.com/beta5.apk"
              }
            }
        """.trimIndent()
        val betaRes = GitHubUpdateChecker.parseStaticManifestJson(manifest, "1.3.0.0beta3", 213L)!!
        assertTrue(betaRes.hasUpdate)
        assertEquals("v1.3.0.0beta5", betaRes.latestTag)
        assertEquals("https://example.com/beta5.apk", betaRes.apkDownloadUrl)

        val stableRes = GitHubUpdateChecker.parseStaticManifestJson(manifest, "1.2.0.0", 210L)!!
        assertFalse(stableRes.hasUpdate)
        assertEquals("v1.2.0.0", stableRes.latestTag)
    }
}
