package com.cloudwrist.music.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

data class M3uEntry(
    val title: String,
    val artist: String,
    val durationSec: Int,
    val pathOrUri: String,
)

/**
 * Exports cached synced lyrics to standard `.lrc` files and exports/imports playlists
 * in standard UTF-8 `#EXTM3U` (`.m3u8`) format for effortless cross-device migration.
 */
object PlaylistAndLyricExporter {

    fun formatM3u8(playlistName: String, entries: List<M3uEntry>): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#PLAYLIST:${playlistName.replace("\n", " ").trim().ifBlank { "CloudWristMusic" }}")
        for (e in entries) {
            val dur = e.durationSec.coerceAtLeast(-1)
            val label = if (e.artist.isNotBlank()) "${e.artist} - ${e.title}" else e.title
            appendLine("#EXTINF:$dur,${label.replace("\n", " ").trim()}")
            appendLine(e.pathOrUri.trim())
        }
    }

    fun parseM3u8(raw: String): Pair<String?, List<M3uEntry>> {
        var playlistTitle: String? = null
        val entries = mutableListOf<M3uEntry>()
        var pendingDur = -1
        var pendingArtist = ""
        var pendingTitle = ""
        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#PLAYLIST:", ignoreCase = true) -> {
                    playlistTitle = line.substringAfter(':').trim().takeIf { it.isNotBlank() }
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val body = line.substringAfter(':')
                    val commaIdx = body.indexOf(',')
                    val durPart = if (commaIdx >= 0) body.substring(0, commaIdx) else body
                    pendingDur = durPart.trim().toIntOrNull() ?: -1
                    val namePart = if (commaIdx >= 0) body.substring(commaIdx + 1).trim() else ""
                    val sep = namePart.indexOf(" - ")
                    if (sep > 0) {
                        pendingArtist = namePart.substring(0, sep).trim()
                        pendingTitle = namePart.substring(sep + 3).trim()
                    } else {
                        pendingArtist = ""
                        pendingTitle = namePart
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    val fallbackName = line.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
                    entries += M3uEntry(
                        title = pendingTitle.ifBlank { fallbackName.ifBlank { "未知曲目" } },
                        artist = pendingArtist,
                        durationSec = pendingDur,
                        pathOrUri = line,
                    )
                    pendingDur = -1
                    pendingArtist = ""
                    pendingTitle = ""
                }
            }
        }
        return playlistTitle to entries
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().take(72).ifBlank { "track" }

    fun exportSongLyricToLrc(
        context: Context,
        title: String,
        artist: String,
        lyrics: LyricsResult,
    ): String? {
        val body = buildString {
            appendLine("[ti:$title]")
            if (artist.isNotBlank()) appendLine("[ar:$artist]")
            appendLine("[by:CloudWristMusic]")
            append(lyrics.text.ifBlank { lyrics.wordSyncedText })
            if (lyrics.translatedText.isNotBlank()) {
                appendLine()
                appendLine()
                append(lyrics.translatedText)
            }
        }
        if (body.isBlank()) return null
        val fileName = "${sanitizeFileName("$artist - $title")}.lrc"
        return writeTextToPublicMusic(context, "CloudWristMusic/Lyrics", fileName, "text/plain", body)
    }

    fun exportSongsToM3u8(
        context: Context,
        playlistName: String,
        songs: List<Song>,
    ): String? {
        if (songs.isEmpty()) return null
        val entries = songs.map { s ->
            M3uEntry(
                title = s.title,
                artist = s.artist,
                durationSec = (s.durationMs / 1_000L).toInt(),
                pathOrUri = s.filePath?.takeIf { it.isNotBlank() } ?: s.contentUri,
            )
        }
        val m3u = formatM3u8(playlistName, entries)
        val fileName = "${sanitizeFileName(playlistName)}.m3u8"
        return writeTextToPublicMusic(context, "CloudWristMusic/Playlists", fileName, "audio/x-mpegurl", m3u)
    }

    private fun writeTextToPublicMusic(
        context: Context,
        subDir: String,
        fileName: String,
        mimeType: String,
        content: String,
    ): String? = runCatching {
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = "${Environment.DIRECTORY_MUSIC}/$subDir/"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            }
            val resolver = context.applicationContext.contentResolver
            val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                return@runCatching "$relPath$fileName"
            }
        }
        val dir = File(
            context.applicationContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                ?: context.applicationContext.filesDir,
            subDir,
        ).apply { mkdirs() }
        val out = File(dir, fileName)
        out.writeBytes(bytes)
        out.absolutePath
    }.getOrNull()
}
