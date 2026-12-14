package com.cloudwrist.music.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

/**
 * Reads local lyrics for on-device audio tracks:
 * 1. Sidecar lyric files next to the audio file (or in a sibling `Lyrics/` / `lyrics/` folder):
 *    `.ttml` (AMLL word-synced), `.yrc`, `.krc`, `.lrc` (auto-detecting UTF-8 / UTF-16 / GBK).
 * 2. Embedded audio tags: MP3 ID3v2 `USLT`, FLAC Vorbis Comment `LYRICS`/`UNSYNCEDLYRICS`,
 *    and M4A/MP4 `©lyr` atom.
 */
internal object LocalLyricsReader {
    private val SIDECAR_EXTENSIONS = listOf("ttml", "yrc", "krc", "lrc")
    private const val MAX_LYRIC_FILE_BYTES = 1_048_576L
    private const val MAX_EMBEDDED_SCAN_BYTES = 2_097_152

    fun read(context: Context, filePath: String?, contentUri: String?): LyricsResult? {
        val resolvedFile = resolveLocalFile(filePath, contentUri)
        if (resolvedFile != null) {
            readSidecar(resolvedFile)?.let { return it }
            runCatching {
                resolvedFile.inputStream().use { readEmbeddedLyrics(it, resolvedFile.extension.lowercase()) }
            }.getOrNull()?.let { return it }
        }
        if (!contentUri.isNullOrBlank() && contentUri.startsWith("content://")) {
            val ext = filePath?.substringAfterLast('.', "")?.lowercase().orEmpty()
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(contentUri))?.use {
                    readEmbeddedLyrics(it, ext)
                }
            }.getOrNull()?.let { return it }
        }
        return null
    }

    private fun resolveLocalFile(filePath: String?, contentUri: String?): File? {
        if (!filePath.isNullOrBlank()) {
            val f = File(filePath)
            if (f.isFile) return f
        }
        if (!contentUri.isNullOrBlank() && contentUri.startsWith("file://")) {
            val path = Uri.parse(contentUri).path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.isFile) return f
            }
        }
        return null
    }

    internal fun readSidecar(audioFile: File): LyricsResult? {
        val dir = audioFile.parentFile ?: return null
        val stem = audioFile.nameWithoutExtension
        if (stem.isBlank()) return null

        val candidateDirs = listOf(dir, File(dir, "Lyrics"), File(dir, "lyrics"), File(dir, "Lyric"))
        for (ext in SIDECAR_EXTENSIONS) {
            for (folder in candidateDirs) {
                if (!folder.isDirectory) continue
                val file = File(folder, "$stem.$ext")
                if (!file.isFile || file.length() <= 0L || file.length() > MAX_LYRIC_FILE_BYTES) continue
                val bytes = runCatching { file.readBytes() }.getOrNull() ?: continue
                parseRawBytes(bytes, ext)?.let { return it }
            }
        }
        return null
    }

    internal fun parseRawBytes(bytes: ByteArray, ext: String): LyricsResult? {
        if (bytes.isEmpty()) return null
        if (ext == "krc") {
            val decoded = KrcDecoder.decodeBytes(bytes) ?: decodeText(bytes)
            return buildLocalResult(decoded, ext)
        }
        return buildLocalResult(decodeText(bytes), ext)
    }

    internal fun buildLocalResult(raw: String, ext: String = "lrc"): LyricsResult? {
        val text = raw.trimStart('\uFEFF').trim()
        if (text.isBlank()) return null
        if (ext == "ttml" || text.contains("<tt", ignoreCase = true) && text.contains("<p", ignoreCase = true)) {
            return TtmlParser.toLyricsResult(text)?.copy(source = LyricsSource.LOCAL)
        }
        val probe = LyricsResult(
            text = if (ext == "yrc" || ext == "krc") "" else text,
            synced = false,
            source = LyricsSource.LOCAL,
            wordSyncedText = if (ext == "yrc" || ext == "krc") text else "",
        )
        val parsedWords = LyricTimeline.parse(probe, preferWordSynced = true)
        if (ext == "yrc" || ext == "krc") {
            if (parsedWords.isEmpty()) return null
            val plainLrc = parsedWords.joinToString("\n") { line ->
                val min = line.timeMs / 60_000L
                val sec = (line.timeMs % 60_000L) / 1_000L
                val ms = line.timeMs % 1_000L
                "[%02d:%02d.%03d]%s".format(min, sec, ms, line.text)
            }
            return LyricsResult(
                text = plainLrc,
                synced = true,
                source = LyricsSource.LOCAL,
                wordSyncedText = text,
            )
        }
        val parsedLrc = LyricTimeline.parse(text)
        val isSynced = parsedLrc.any { it.timeMs >= 0L }
        val hasEnhancedWords = parsedLrc.any { it.words.isNotEmpty() }
        return LyricsResult(
            text = text,
            synced = isSynced,
            source = LyricsSource.LOCAL,
            wordSyncedText = if (hasEnhancedWords) text else "",
        )
    }

    internal fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return runCatching { String(bytes, Charset.forName("GB18030")) }.getOrDefault(utf8)
    }

    internal fun readEmbeddedLyrics(input: InputStream, ext: String): LyricsResult? {
        val header = readUpTo(input, MAX_EMBEDDED_SCAN_BYTES)
        if (header.size < 16) return null
        val text = when {
            header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte() ->
                extractId3v2Uslt(header)
            header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte() ->
                extractFlacVorbisLyrics(header)
            ext == "m4a" || ext == "mp4" || hasFtypHeader(header) ->
                extractMp4Lyrics(header)
            else -> null
        } ?: return null
        return buildLocalResult(text, "lrc")
    }

    private fun readUpTo(input: InputStream, maxBytes: Int): ByteArray {
        val buf = ByteArray(16_384)
        val out = java.io.ByteArrayOutputStream()
        while (out.size() < maxBytes) {
            val toRead = minOf(buf.size, maxBytes - out.size())
            val n = input.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun hasFtypHeader(bytes: ByteArray): Boolean =
        bytes.size >= 8 &&
            bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()

    internal fun extractId3v2Uslt(bytes: ByteArray): String? {
        if (bytes.size < 10) return null
        val majorVersion = bytes[3].toInt() and 0xFF
        if (majorVersion !in 3..4) return null
        val flags = bytes[5].toInt() and 0xFF
        val tagSize = syncSafeInt(bytes, 6)
        val endOffset = minOf(bytes.size, 10 + tagSize)
        var pos = 10
        if ((flags and 0x40) != 0 && pos + 4 <= endOffset) {
            val extSize = if (majorVersion == 4) syncSafeInt(bytes, pos) else bigEndianInt(bytes, pos)
            pos += if (majorVersion == 4) extSize else (extSize + 4)
        }
        while (pos + 10 <= endOffset) {
            if (bytes[pos] == 0.toByte()) break
            val frameId = String(bytes, pos, 4, Charsets.ISO_8859_1)
            val frameSize = if (majorVersion == 4) syncSafeInt(bytes, pos + 4) else bigEndianInt(bytes, pos + 4)
            pos += 10
            if (frameSize <= 0 || pos + frameSize > endOffset) break
            if (frameId == "USLT" && frameSize > 4) {
                val encoding = bytes[pos].toInt() and 0xFF
                var textStart = pos + 4 // skip encoding (1) + language (3)
                val frameEnd = pos + frameSize
                // Skip null-terminated content descriptor
                if (encoding == 1 || encoding == 2) {
                    while (textStart + 1 < frameEnd) {
                        if (bytes[textStart] == 0.toByte() && bytes[textStart + 1] == 0.toByte()) {
                            textStart += 2
                            break
                        }
                        textStart += 2
                    }
                } else {
                    while (textStart < frameEnd) {
                        if (bytes[textStart] == 0.toByte()) {
                            textStart += 1
                            break
                        }
                        textStart += 1
                    }
                }
                if (textStart < frameEnd) {
                    val payload = bytes.copyOfRange(textStart, frameEnd)
                    val decoded = when (encoding) {
                        1 -> decodeText(payload)
                        2 -> String(payload, Charsets.UTF_16BE)
                        3 -> String(payload, Charsets.UTF_8)
                        else -> decodeText(payload)
                    }.trim()
                    if (decoded.isNotBlank()) return decoded
                }
            }
            pos += frameSize
        }
        return null
    }

    internal fun extractFlacVorbisLyrics(bytes: ByteArray): String? {
        var pos = 4
        while (pos + 4 <= bytes.size) {
            val header = bytes[pos].toInt() and 0xFF
            val isLast = (header and 0x80) != 0
            val blockType = header and 0x7F
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            pos += 4
            if (pos + length > bytes.size) break
            if (blockType == 4 && length > 8) { // VORBIS_COMMENT
                val buf = ByteBuffer.wrap(bytes, pos, length).order(ByteOrder.LITTLE_ENDIAN)
                val vendorLen = buf.int
                if (vendorLen < 0 || vendorLen + 8 > length) return null
                buf.position(pos + 4 + vendorLen)
                val commentCount = buf.int
                for (i in 0 until commentCount.coerceAtMost(512)) {
                    if (buf.remaining() < 4) break
                    val len = buf.int
                    if (len <= 0 || len > buf.remaining()) break
                    val raw = ByteArray(len)
                    buf.get(raw)
                    val comment = String(raw, Charsets.UTF_8)
                    val eq = comment.indexOf('=')
                    if (eq > 0) {
                        val key = comment.substring(0, eq).uppercase()
                        if (key == "LYRICS" || key == "UNSYNCEDLYRICS") {
                            val value = comment.substring(eq + 1).trim()
                            if (value.isNotBlank()) return value
                        }
                    }
                }
            }
            pos += length
            if (isLast) break
        }
        return null
    }

    internal fun extractMp4Lyrics(bytes: ByteArray): String? {
        // Locate "©lyr" (0xA9 'l' 'y' 'r') atom followed by "data" sub-atom
        val limit = bytes.size - 24
        for (i in 0 until limit) {
            if (bytes[i] == 0xA9.toByte() &&
                bytes[i + 1] == 'l'.code.toByte() &&
                bytes[i + 2] == 'y'.code.toByte() &&
                bytes[i + 3] == 'r'.code.toByte()
            ) {
                val dataAtomStart = i + 4
                if (dataAtomStart + 16 <= bytes.size &&
                    bytes[dataAtomStart + 4] == 'd'.code.toByte() &&
                    bytes[dataAtomStart + 5] == 'a'.code.toByte() &&
                    bytes[dataAtomStart + 6] == 't'.code.toByte() &&
                    bytes[dataAtomStart + 7] == 'a'.code.toByte()
                ) {
                    val dataSize = bigEndianInt(bytes, dataAtomStart)
                    val payloadStart = dataAtomStart + 16
                    val payloadEnd = minOf(bytes.size, dataAtomStart + dataSize)
                    if (payloadEnd > payloadStart) {
                        val value = String(bytes, payloadStart, payloadEnd - payloadStart, Charsets.UTF_8).trim()
                        if (value.isNotBlank()) return value
                    }
                }
            }
        }
        return null
    }

    private fun syncSafeInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun bigEndianInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
}
