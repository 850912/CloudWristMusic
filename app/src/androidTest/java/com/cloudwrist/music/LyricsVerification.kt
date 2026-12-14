package com.cloudwrist.music

import android.app.Instrumentation
import android.os.Bundle
import com.cloudwrist.music.data.*
import kotlinx.coroutines.runBlocking

class LyricsVerification : Instrumentation() {
    private var verifyOnlineInfo = false
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        verifyOnlineInfo = arguments?.getString("song_info") == "true"
        start()
    }
    override fun onStart() {
        val output = Bundle()
        try {
            val lines = LyricTimeline.parse("[offset:-100]\n[00:01.2][00:03.450]same\n[00:04.00]next\n[00:80.00]bad")
            check(lines.map { it.timeMs } == listOf(1100L, 3350L, 3900L))
            check(LyricTimeline.activeIndex(lines, 1000) == -1)
            check(LyricTimeline.activeIndex(lines, 3350) == 1)
            runBlocking {
                if (verifyOnlineInfo) {
                    val temporary = java.io.File(targetContext.cacheDir, "song-info-verification-${java.util.UUID.randomUUID()}")
                    val isolated = object : android.content.ContextWrapper(targetContext) {
                        override fun getApplicationContext(): android.content.Context = this
                        override fun getFilesDir(): java.io.File = temporary
                    }
                    try {
                        val track = Song(1, "黑键", "林俊杰", "新地球", 328186,
                            "content://verification/audio/1", null)
                        val repository = SongInfoRepository(isolated)
                        check(repository.fetch(track, true) == InfoFetchResult.SAVED)
                        val key = SongInfoMatch.key(track)
                        val entry = repository.catalog.value.entries.getValue(key)
                        check(entry.coverFile.isNotEmpty()) { "Cover download missing" }
                        val file = java.io.File(temporary, "song_info/${entry.coverFile}")
                        check(file.isFile && file.length() > 0)
                        val restarted = SongInfoRepository(isolated)
                        restarted.load()
                        check(restarted.catalog.value.entries[key] == entry) { "Offline catalog changed after restart" }
                        check(restarted.fetch(track, true) == InfoFetchResult.SKIPPED)
                        check(restarted.decorate(track).album == entry.album)
                        restarted.delete(track)
                        check(!file.exists())
                        check(key !in restarted.catalog.value.entries)
                        check(restarted.fetch(track, true, automatic = true) == InfoFetchResult.SKIPPED)
                        val deleted = SongInfoRepository(isolated)
                        deleted.load()
                        check(key in deleted.catalog.value.excluded)
                        check(deleted.decorate(track).title == track.sourceTitle)
                        val fallback = track.copy(title = "龙卷风", sourceTitle = "龙卷风", artist = "周杰伦",
                            sourceArtist = "周杰伦", sourceAlbum = "Jay", durationMs = 250867)
                        check(deleted.fetch(fallback, true) == InfoFetchResult.SAVED)
                        val fallbackEntry = deleted.catalog.value.entries.getValue(SongInfoMatch.key(fallback))
                        check(fallbackEntry.source == "Apple Music" && fallbackEntry.cloudId == 0L)
                        check(fallbackEntry.coverFile.isNotEmpty())
                    } finally { temporary.deleteRecursively() }
                }
                val official = LyricsResult("[00:01.00]saved\n[00:03.00]offline", true, LyricsSource.CLOUD_APP)
                val repository = LyricsRepository(targetContext)
                check(repository.findLyrics("__cache_verification__", "test", "", 5000, official = official) == official)
                val restarted = LyricsRepository(targetContext)
                // saved() only accesses disk, so no network permission or connectivity is involved.
                check(restarted.saved("__cache_verification__", "test", 5000) == official)
                check(restarted.saved("__cache_verification__", "different artist", 5000) == null)
                check(restarted.saved("__cache_verification__", "test", 9000) == null)
            }
            output.putString("stream", "PASS: lyric timestamps, offline persistence and recording separation" +
                if (verifyOnlineInfo) "; song info: matching, NetEase/Apple cover download, restart, skip, delete and exclusion" else "")
            finish(RESULT_OK, output)
        } catch (error: Throwable) {
            output.putString("stream", "FAIL: ${error.stackTraceToString()}")
            finish(RESULT_CANCELED, output)
        }
    }
    private companion object { const val RESULT_OK = -1; const val RESULT_CANCELED = 0 }
}
