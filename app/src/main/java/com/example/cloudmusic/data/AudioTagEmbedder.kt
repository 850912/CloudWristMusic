package com.cloudwrist.music.data

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal enum class EmbedResult {
    EMBEDDED,
    UNSUPPORTED_FORMAT,
    PERMISSION_DENIED,
    FAILED,
}

internal data class EmbedMetadataPayload(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val coverJpeg: ByteArray? = null,
    val lyricsText: String? = null,
)

/**
 * Pure-Kotlin audio metadata embedder supporting MP3 (ID3v2.3) and FLAC (Vorbis Comment + Picture).
 * Writes title, artist, album, cover artwork, and lyrics directly into local audio files so metadata
 * survives cache clears and stays readable by other players and MediaStore.
 */
internal object AudioTagEmbedder {
    private const val MAX_DIRECT_EMBED_BYTES = 180L * 1024L * 1024L

    fun embedIntoSong(
        context: Context,
        song: Song,
        payload: EmbedMetadataPayload,
    ): EmbedResult {
        val file = resolveWritableFile(song.filePath, song.contentUri)
        if (file != null) {
            val res = embedIntoFile(file, payload)
            if (res == EmbedResult.EMBEDDED) {
                runCatching {
                    MediaScannerConnection.scanFile(
                        context.applicationContext,
                        arrayOf(file.absolutePath),
                        null,
                        null,
                    )
                }
            }
            return res
        }
        val uriStr = song.contentUri
        if (uriStr.startsWith("content://")) {
            return embedViaContentUri(context, Uri.parse(uriStr), song.filePath, payload)
        }
        return EmbedResult.PERMISSION_DENIED
    }

    internal fun embedIntoFile(file: File, payload: EmbedMetadataPayload): EmbedResult {
        if (!file.isFile || !file.canRead()) return EmbedResult.FAILED
        if (!file.canWrite()) return EmbedResult.PERMISSION_DENIED
        if (file.length() <= 0L || file.length() > MAX_DIRECT_EMBED_BYTES) return EmbedResult.FAILED
        val ext = file.extension.lowercase()
        if (ext != "mp3" && ext != "flac") return EmbedResult.UNSUPPORTED_FORMAT
        return try {
            val original = file.readBytes()
            val updated = when (ext) {
                "mp3" -> embedMp3Bytes(original, payload)
                "flac" -> embedFlacBytes(original, payload)
                else -> null
            } ?: return EmbedResult.UNSUPPORTED_FORMAT

            val parent = file.parentFile
            val tempFile = if (parent != null && parent.canWrite()) {
                File(parent, ".${file.name}.cwtmp")
            } else {
                null
            }
            if (tempFile != null) {
                try {
                    FileOutputStream(tempFile).use { out ->
                        out.write(updated)
                        out.fd.sync()
                    }
                    if (!tempFile.renameTo(file)) {
                        FileOutputStream(file, false).use { out ->
                            out.write(updated)
                            out.fd.sync()
                        }
                        tempFile.delete()
                    }
                } catch (e: Exception) {
                    tempFile.delete()
                    throw e
                }
            } else {
                FileOutputStream(file, false).use { out ->
                    out.write(updated)
                    out.fd.sync()
                }
            }
            EmbedResult.EMBEDDED
        } catch (_: SecurityException) {
            EmbedResult.PERMISSION_DENIED
        } catch (_: Exception) {
            EmbedResult.FAILED
        }
    }

    private fun embedViaContentUri(
        context: Context,
        uri: Uri,
        filePathHint: String?,
        payload: EmbedMetadataPayload,
    ): EmbedResult {
        val resolver = context.applicationContext.contentResolver
        return try {
            val original = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return EmbedResult.FAILED
            if (original.isEmpty() || original.size.toLong() > MAX_DIRECT_EMBED_BYTES) return EmbedResult.FAILED
            val ext = detectFormat(original, filePathHint) ?: return EmbedResult.UNSUPPORTED_FORMAT
            val updated = when (ext) {
                "mp3" -> embedMp3Bytes(original, payload)
                "flac" -> embedFlacBytes(original, payload)
                else -> null
            } ?: return EmbedResult.UNSUPPORTED_FORMAT

            val out = resolver.openOutputStream(uri, "rwt")
                ?: resolver.openOutputStream(uri, "wt")
                ?: return EmbedResult.PERMISSION_DENIED
            out.use {
                it.write(updated)
                it.flush()
            }
            EmbedResult.EMBEDDED
        } catch (_: SecurityException) {
            EmbedResult.PERMISSION_DENIED
        } catch (_: Exception) {
            EmbedResult.FAILED
        }
    }

    private fun resolveWritableFile(filePath: String?, contentUri: String?): File? {
        if (!filePath.isNullOrBlank()) {
            val f = File(filePath)
            if (f.isFile && f.canRead() && f.canWrite()) return f
        }
        if (!contentUri.isNullOrBlank() && contentUri.startsWith("file://")) {
            val path = Uri.parse(contentUri).path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.isFile && f.canRead() && f.canWrite()) return f
            }
        }
        return null
    }

    private fun detectFormat(bytes: ByteArray, filePathHint: String?): String? {
        if (bytes.size >= 4 &&
            bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte()
        ) {
            return "flac"
        }
        if (bytes.size >= 3 &&
            bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
        ) {
            return "mp3"
        }
        val ext = filePathHint?.substringAfterLast('.', "")?.lowercase()
        return when (ext) {
            "mp3", "flac" -> ext
            else -> if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0) "mp3" else null
        }
    }

    // -------------------------------------------------------------------------
    // MP3 ID3v2.3 Embedder
    // -------------------------------------------------------------------------
    internal fun embedMp3Bytes(bytes: ByteArray, payload: EmbedMetadataPayload): ByteArray? {
        if (bytes.size < 4) return null
        val replacedIds = HashSet<String>()
        if (!payload.title.isNullOrBlank()) replacedIds += "TIT2"
        if (!payload.artist.isNullOrBlank()) replacedIds += "TPE1"
        if (!payload.album.isNullOrBlank()) replacedIds += "TALB"
        if (!payload.lyricsText.isNullOrBlank()) replacedIds += "USLT"
        if (payload.coverJpeg != null && payload.coverJpeg.isNotEmpty()) replacedIds += "APIC"

        val preservedFrames = ByteArrayOutputStream()
        var audioOffset = 0

        if (bytes.size >= 10 &&
            bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
        ) {
            val major = bytes[3].toInt() and 0xFF
            val flags = bytes[5].toInt() and 0xFF
            val tagSize = syncSafeToInt(bytes, 6)
            val footerSize = if (major == 4 && (flags and 0x10) != 0) 10 else 0
            audioOffset = (10 + tagSize + footerSize).coerceAtMost(bytes.size)

            // Preserve existing non-replaced ID3v2.3 frames when no unsynchronisation flag is set
            if (major == 3 && (flags and 0x80) == 0) {
                var pos = 10
                val tagEnd = (10 + tagSize).coerceAtMost(bytes.size)
                if ((flags and 0x40) != 0 && pos + 4 <= tagEnd) {
                    val extSize = bigEndianToInt(bytes, pos)
                    pos += extSize + 4
                }
                while (pos + 10 <= tagEnd) {
                    if (bytes[pos] == 0.toByte()) break
                    val frameId = String(bytes, pos, 4, Charsets.ISO_8859_1)
                    val frameSize = bigEndianToInt(bytes, pos + 4)
                    if (frameSize <= 0 || pos + 10 + frameSize > tagEnd) break
                    if (frameId !in replacedIds && frameId.all { it in 'A'..'Z' || it in '0'..'9' }) {
                        preservedFrames.write(bytes, pos, 10 + frameSize)
                    }
                    pos += 10 + frameSize
                }
            }
        }

        val framesOut = ByteArrayOutputStream()
        val preserved = preservedFrames.toByteArray()
        if (preserved.isNotEmpty()) framesOut.write(preserved)

        payload.title?.takeIf { it.isNotBlank() }?.let { writeId3v23TextFrame(framesOut, "TIT2", it) }
        payload.artist?.takeIf { it.isNotBlank() }?.let { writeId3v23TextFrame(framesOut, "TPE1", it) }
        payload.album?.takeIf { it.isNotBlank() }?.let { writeId3v23TextFrame(framesOut, "TALB", it) }
        payload.lyricsText?.takeIf { it.isNotBlank() }?.let { writeId3v23UsltFrame(framesOut, it) }
        payload.coverJpeg?.takeIf { it.isNotEmpty() }?.let { writeId3v23ApicFrame(framesOut, it) }

        val frameBytes = framesOut.toByteArray()
        val out = ByteArrayOutputStream(10 + frameBytes.size + (bytes.size - audioOffset))
        out.write('I'.code)
        out.write('D'.code)
        out.write('3'.code)
        out.write(3) // ID3v2.3
        out.write(0)
        out.write(0) // flags
        writeSyncSafeInt(out, frameBytes.size)
        out.write(frameBytes)
        out.write(bytes, audioOffset, bytes.size - audioOffset)
        return out.toByteArray()
    }

    private fun writeId3v23TextFrame(out: ByteArrayOutputStream, frameId: String, text: String) {
        val textBytes = text.toByteArray(Charsets.UTF_16LE)
        val payloadSize = 1 + 2 + textBytes.size // encoding(1) + BOM(2) + UTF-16LE
        out.write(frameId.toByteArray(Charsets.ISO_8859_1))
        writeBigEndianInt(out, payloadSize)
        out.write(0)
        out.write(0)
        out.write(0x01) // UTF-16 with BOM
        out.write(0xFF)
        out.write(0xFE)
        out.write(textBytes)
    }

    private fun writeId3v23UsltFrame(out: ByteArrayOutputStream, lyrics: String) {
        val textBytes = lyrics.toByteArray(Charsets.UTF_16LE)
        // encoding(1) + lang(3:"und") + desc BOM+NUL(4) + text BOM(2) + UTF-16LE text
        val payloadSize = 1 + 3 + 4 + 2 + textBytes.size
        out.write("USLT".toByteArray(Charsets.ISO_8859_1))
        writeBigEndianInt(out, payloadSize)
        out.write(0)
        out.write(0)
        out.write(0x01) // UTF-16 with BOM
        out.write('u'.code)
        out.write('n'.code)
        out.write('d'.code)
        out.write(0xFF)
        out.write(0xFE)
        out.write(0x00)
        out.write(0x00)
        out.write(0xFF)
        out.write(0xFE)
        out.write(textBytes)
    }

    private fun writeId3v23ApicFrame(out: ByteArrayOutputStream, jpegBytes: ByteArray) {
        val mime = "image/jpeg".toByteArray(Charsets.ISO_8859_1)
        // encoding(1) + mime + NUL(1) + pictureType(1: 0x03 Front Cover) + desc NUL(1) + imageData
        val payloadSize = 1 + mime.size + 1 + 1 + 1 + jpegBytes.size
        out.write("APIC".toByteArray(Charsets.ISO_8859_1))
        writeBigEndianInt(out, payloadSize)
        out.write(0)
        out.write(0)
        out.write(0x00) // ISO-8859-1
        out.write(mime)
        out.write(0x00)
        out.write(0x03) // Cover (front)
        out.write(0x00) // Empty description
        out.write(jpegBytes)
    }

    // -------------------------------------------------------------------------
    // FLAC Vorbis Comment + Picture Embedder
    // -------------------------------------------------------------------------
    internal fun embedFlacBytes(bytes: ByteArray, payload: EmbedMetadataPayload): ByteArray? {
        if (bytes.size < 8 ||
            bytes[0] != 'f'.code.toByte() || bytes[1] != 'L'.code.toByte() ||
            bytes[2] != 'a'.code.toByte() || bytes[3] != 'C'.code.toByte()
        ) {
            return null
        }

        val otherBlocks = ArrayList<Pair<Int, ByteArray>>()
        var vendor = "CloudWristMusic"
        val existingComments = ArrayList<Pair<String, String>>()
        var existingPicture: ByteArray? = null

        var pos = 4
        var foundLast = false
        while (pos + 4 <= bytes.size) {
            val header = bytes[pos].toInt() and 0xFF
            val isLast = (header and 0x80) != 0
            val blockType = header and 0x7F
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            pos += 4
            if (pos + length > bytes.size) return null
            val blockData = bytes.copyOfRange(pos, pos + length)
            pos += length

            when (blockType) {
                4 -> { // VORBIS_COMMENT
                    parseVorbisComments(blockData)?.let { (v, list) ->
                        if (v.isNotBlank()) vendor = v
                        existingComments.addAll(list)
                    }
                }
                6 -> { // PICTURE
                    if (existingPicture == null) existingPicture = blockData
                }
                1 -> { // PADDING — drop old padding so file stays lean
                }
                else -> otherBlocks += (blockType to blockData)
            }
            if (isLast) {
                foundLast = true
                break
            }
        }
        if (!foundLast || otherBlocks.isEmpty()) return null

        val audioStart = pos
        val replaceKeys = HashSet<String>()
        if (!payload.title.isNullOrBlank()) replaceKeys += "TITLE"
        if (!payload.artist.isNullOrBlank()) replaceKeys += "ARTIST"
        if (!payload.album.isNullOrBlank()) replaceKeys += "ALBUM"
        if (!payload.lyricsText.isNullOrBlank()) {
            replaceKeys += "LYRICS"
            replaceKeys += "UNSYNCEDLYRICS"
        }

        val finalComments = ArrayList<Pair<String, String>>()
        for ((k, v) in existingComments) {
            if (k.uppercase() !in replaceKeys) {
                finalComments += (k to v)
            }
        }
        payload.title?.takeIf { it.isNotBlank() }?.let { finalComments += ("TITLE" to it) }
        payload.artist?.takeIf { it.isNotBlank() }?.let { finalComments += ("ARTIST" to it) }
        payload.album?.takeIf { it.isNotBlank() }?.let { finalComments += ("ALBUM" to it) }
        payload.lyricsText?.takeIf { it.isNotBlank() }?.let { finalComments += ("LYRICS" to it) }

        val finalBlocks = ArrayList<Pair<Int, ByteArray>>()
        // STREAMINFO (block type 0) must remain first per FLAC specification
        otherBlocks.filter { it.first == 0 }.forEach { finalBlocks += it }
        otherBlocks.filter { it.first != 0 }.forEach { finalBlocks += it }
        finalBlocks += (4 to buildVorbisCommentBlock(vendor, finalComments))
        val picBlock = payload.coverJpeg?.takeIf { it.isNotEmpty() }?.let(::buildFlacPictureBlock) ?: existingPicture
        if (picBlock != null && picBlock.size <= 0x00FF_FFFF) {
            finalBlocks += (6 to picBlock)
        }

        val out = ByteArrayOutputStream(bytes.size + 64 * 1024)
        out.write('f'.code)
        out.write('L'.code)
        out.write('a'.code)
        out.write('C'.code)
        for ((idx, pair) in finalBlocks.withIndex()) {
            val (type, data) = pair
            val isLast = idx == finalBlocks.lastIndex
            val headerByte = (type and 0x7F) or (if (isLast) 0x80 else 0)
            out.write(headerByte)
            out.write((data.size ushr 16) and 0xFF)
            out.write((data.size ushr 8) and 0xFF)
            out.write(data.size and 0xFF)
            out.write(data)
        }
        out.write(bytes, audioStart, bytes.size - audioStart)
        return out.toByteArray()
    }

    private fun parseVorbisComments(data: ByteArray): Pair<String, List<Pair<String, String>>>? {
        if (data.size < 8) return null
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val vendorLen = buf.int
        if (vendorLen < 0 || vendorLen + 8 > data.size) return null
        val vendorBytes = ByteArray(vendorLen)
        buf.get(vendorBytes)
        val vendor = String(vendorBytes, Charsets.UTF_8)
        val count = buf.int.coerceIn(0, 1024)
        val comments = ArrayList<Pair<String, String>>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 4) break
            val len = buf.int
            if (len <= 0 || len > buf.remaining()) break
            val raw = ByteArray(len)
            buf.get(raw)
            val str = String(raw, Charsets.UTF_8)
            val eq = str.indexOf('=')
            if (eq > 0) {
                comments += (str.substring(0, eq) to str.substring(eq + 1))
            }
        }
        return vendor to comments
    }

    private fun buildVorbisCommentBlock(vendor: String, comments: List<Pair<String, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        val vendorBytes = vendor.toByteArray(Charsets.UTF_8)
        writeLittleEndianInt(out, vendorBytes.size)
        out.write(vendorBytes)
        writeLittleEndianInt(out, comments.size)
        for ((k, v) in comments) {
            val entry = "$k=$v".toByteArray(Charsets.UTF_8)
            writeLittleEndianInt(out, entry.size)
            out.write(entry)
        }
        return out.toByteArray()
    }

    private fun buildFlacPictureBlock(jpegBytes: ByteArray): ByteArray {
        val mime = "image/jpeg".toByteArray(Charsets.US_ASCII)
        val out = ByteArrayOutputStream(32 + mime.size + jpegBytes.size)
        writeBigEndianInt(out, 3) // Picture type: Cover (front)
        writeBigEndianInt(out, mime.size)
        out.write(mime)
        writeBigEndianInt(out, 0) // Description length
        writeBigEndianInt(out, 0) // Width (optional 0)
        writeBigEndianInt(out, 0) // Height (optional 0)
        writeBigEndianInt(out, 24) // Color depth
        writeBigEndianInt(out, 0) // Indexed colors
        writeBigEndianInt(out, jpegBytes.size)
        out.write(jpegBytes)
        return out.toByteArray()
    }

    private fun syncSafeToInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun writeSyncSafeInt(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 21) and 0x7F)
        out.write((value ushr 14) and 0x7F)
        out.write((value ushr 7) and 0x7F)
        out.write(value and 0x7F)
    }

    private fun bigEndianToInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun writeBigEndianInt(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeLittleEndianInt(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }
}
