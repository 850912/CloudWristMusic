package com.cloudwrist.music.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class NetEaseDownloadAndScanTest {

    @Test
    fun infersAudioExtensionFromStreamUrl() {
        assertEquals("flac", NetEaseDownloadRepository.inferAudioExtension("https://m8.music.126.net/song.flac?auth=123"))
        assertEquals("m4a", NetEaseDownloadRepository.inferAudioExtension("https://m8.music.126.net/track.M4A"))
        assertEquals("mp3", NetEaseDownloadRepository.inferAudioExtension("https://m8.music.126.net/track.unknown"))
    }

    @Test
    fun generatesNegativeDeterministicSyntheticIds() {
        val id1 = NetEaseDownloadRepository.syntheticSongId(186016L)
        val id2 = NetEaseDownloadRepository.syntheticSongId(186016L)
        val id3 = NetEaseDownloadRepository.syntheticSongId(186017L)
        assertTrue(id1 < 0L)
        assertEquals(id1, id2)
        assertTrue(id1 != id3)
        val fileId = NetEaseLocalFileHelper.stableFileSongId("/sdcard/netease/cloudmusic/Music/a.mp3")
        assertTrue(fileId < 0L)
        assertTrue(fileId != id1)
    }

    @Test
    fun detectsWatchNetEaseFilesAndParsesNames() {
        assertTrue(NetEaseLocalFileHelper.isAudioFileName("周杰伦 - 晴天.flac"))
        assertTrue(NetEaseLocalFileHelper.isAudioFileName("song.MP3"))
        assertFalse(NetEaseLocalFileHelper.isAudioFileName("cover.jpg"))

        assertTrue(NetEaseLocalFileHelper.isNetEaseCacheFileName("186016-320000-abc.uc"))
        assertTrue(NetEaseLocalFileHelper.isNetEaseCacheFileName("186016-320000-abc.uc!"))
        assertEquals(186016L, NetEaseLocalFileHelper.parseCloudIdFromFilename("186016-320000-abc.uc"))

        assertTrue(NetEaseLocalFileHelper.isNetEasePath("/storage/emulated/0/netease/cloudmusic/Music/a.mp3"))
        assertTrue(NetEaseLocalFileHelper.isNetEasePath("/storage/emulated/0/Android/data/com.netease.cloudmusic.watch/files/Download/a.mp3"))

        val (title, artist) = NetEaseLocalFileHelper.parseTitleAndArtistFromFilename("周杰伦 - 晴天.mp3")
        assertEquals("晴天", title)
        assertEquals("周杰伦", artist)
    }

    @Test
    fun decodesNetEaseUcCacheXorA3() {
        val tempDir = Files.createTempDirectory("uc_test").toFile()
        try {
            val original = ByteArray(10_000) { i -> ((i * 17 + 5) and 0xFF).toByte() }
            val encoded = ByteArray(original.size) { i -> (original[i].toInt() xor 0xA3).toByte() }
            val ucFile = File(tempDir, "186016-320000-test.uc").apply { writeBytes(encoded) }
            val cacheDir = File(tempDir, "cache")

            val decoded = NetEaseLocalFileHelper.decodeUcCacheFile(ucFile, cacheDir)
            assertNotNull(decoded)
            assertArrayEquals(original, decoded!!.readBytes())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
