package com.cloudwrist.music.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaScannerConnection
import android.media.AudioFormat
import android.media.MediaFormat
import android.util.Log
import com.cloudwrist.music.data.FestivalThemeSpec
import com.cloudwrist.music.data.ZodiacYearTheme
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.animation.core.CubicBezierEasing
import androidx.core.content.FileProvider
import com.cloudwrist.music.data.LyricLine
import com.cloudwrist.music.data.LyricTimeline
import com.cloudwrist.music.data.LyricWord
import com.cloudwrist.music.data.ExternalMusicRepository
import com.cloudwrist.music.data.ExternalTrack
import com.cloudwrist.music.data.NetEaseDirectRepository
import com.cloudwrist.music.data.NetEaseQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

internal data class MotionClipWindow(
    val startMs: Long,
    val endMs: Long,
    val hasWordSynced: Boolean,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1L)
}

internal data class MotionPosterResult(
    val mp4File: File,
    val motionPhotoFile: File?,
    val hasAudio: Boolean,
    val hasWordSynced: Boolean,
    val durationMs: Long,
)

private data class EncodedAudioPacket(
    val data: ByteArray,
    val presentationTimeUs: Long,
    val flags: Int,
)

private data class PreparedAudioTrack(
    val format: MediaFormat,
    val packets: List<EncodedAudioPacket>,
)

private data class PosterSoloChar(
    val leftPx: Float,
    val rightPx: Float,
    val layout: StaticLayout,
)

private data class PosterWordSpan(
    val startMs: Long,
    val endMs: Long,
    val leftPx: Float,
    val rightPx: Float,
    val isLongSyllable: Boolean,
    val isLastInLine: Boolean,
    val soloChars: List<PosterSoloChar> = emptyList(),
)

private data class PosterVisualLineTrack(
    val topPx: Float,
    val bottomPx: Float,
    val lineLeftPx: Float,
    val lineRightPx: Float,
    val spans: List<PosterWordSpan>,
)

private data class AnimatedLineBlock(
    val line: LyricLine,
    val lineEndMs: Long,
    val yTop: Float,
    val mainLayout: StaticLayout,
    val visualTracks: List<PosterVisualLineTrack>,
    val transLayout: StaticLayout?,
    val transYOffset: Float,
)

internal object LyricMotionPosterEncoder {

    private const val VIDEO_WIDTH_2K = 1440
    private const val VIDEO_BITRATE_2K = 22_000_000
    private const val VIDEO_WIDTH_HD = 1080
    private const val VIDEO_BITRATE_HD = 16_000_000
    private const val VIDEO_WIDTH_FALLBACK = 720
    private const val VIDEO_BITRATE_FALLBACK = 9_000_000
    private const val MOTION_PHOTO_COVER_MIN_WIDTH = 2160
    private const val FPS = 30
    private const val MAX_CLIP_DURATION_MS = 180_000L
    private const val MIN_CLIP_DURATION_MS = 2_500L

    private val AmllEmpBezIn = CubicBezierEasing(0.2f, 0.4f, 0.58f, 1.0f)
    private val AmllEmpBezOut = CubicBezierEasing(0.3f, 0.0f, 0.58f, 1.0f)

    private fun amllEmpEasing(x: Float): Float {
        val cx = x.coerceIn(0f, 1f)
        return if (cx < 0.5f) {
            AmllEmpBezIn.transform(cx * 2f)
        } else {
            1f - AmllEmpBezOut.transform((cx - 0.5f) * 2f)
        }
    }

    private fun spanAnimDurationMs(span: PosterWordSpan): Long {
        val base = (span.endMs - span.startMs).coerceAtLeast(1_000L)
        return if (span.isLastInLine) (base * 1.12f).toLong() else base
    }

    /**
     * Computes the exact audio/animation time window [startMs, endMs] covering the selected lyric lines.
     */
    fun computeClipWindow(
        allLines: List<LyricLine>,
        selectedIndices: Set<Int>,
    ): MotionClipWindow {
        val sortedIdx = selectedIndices.sorted().filter { it in allLines.indices }
        if (sortedIdx.isEmpty()) {
            return MotionClipWindow(0L, 4_000L, false)
        }
        val firstLine = allLines[sortedIdx.first()]
        val lastIdx = sortedIdx.last()
        val lastLine = allLines[lastIdx]
        val nextLine = allLines.getOrNull(lastIdx + 1)

        val startMs = (firstLine.timeMs - 250L).coerceAtLeast(0L)
        val rawEndMs = when {
            lastLine.endTimeMs > lastLine.timeMs -> lastLine.endTimeMs
            lastLine.words.isNotEmpty() -> {
                val lastWord = lastLine.words.last()
                (lastWord.startMs + lastWord.durationMs).coerceAtLeast(lastLine.timeMs + 1_200L)
            }
            nextLine != null && nextLine.timeMs > lastLine.timeMs -> nextLine.timeMs
            else -> lastLine.timeMs + 3_600L
        } + 550L

        val clampedDuration = (rawEndMs - startMs).coerceIn(MIN_CLIP_DURATION_MS, MAX_CLIP_DURATION_MS)
        val hasWords = sortedIdx.any { allLines[it].words.isNotEmpty() }
        return MotionClipWindow(
            startMs = startMs,
            endMs = startMs + clampedDuration,
            hasWordSynced = hasWords,
        )
    }

    /**
     * Generates an animated lyric MP4 (with music audio + word-by-word or line-by-line glow)
     * and optionally packages it as a standard Android Motion Photo (.jpg with XMP + appended MP4).
     */
    suspend fun generate(
        context: Context,
        title: String,
        artist: String,
        artwork: Bitmap?,
        allLines: List<LyricLine>,
        selectedIndices: Set<Int>,
        style: PosterBackgroundStyle,
        festivalTheme: FestivalThemeSpec? = null,
        zodiacYear: ZodiacYearTheme? = null,
        includeTranslation: Boolean,
        includeRomanization: Boolean = false,
        aspectRatio: PosterAspectRatio = PosterAspectRatio.AUTO,
        includeQrCode: Boolean,
        qrFooterFeedbackHint: Boolean = true,
        fontStyle: PosterFontStyle = PosterFontStyle.MODERN_SANS,
        customStampText: String = "",
        posterQuote: PosterQuote? = null,
        cardShadow: Boolean,
        songShareUrl: String?,
        localTrackUri: String?,
        cloudSongId: Long?,
        repository: NetEaseDirectRepository?,
        externalTrack: ExternalTrack? = null,
        externalRepository: ExternalMusicRepository? = null,
        lyricOffsetMs: Long = 0L,
        packageAsMotionPhoto: Boolean,
        onProgress: (stage: String, fraction: Float) -> Unit = { _, _ -> },
    ): MotionPosterResult? = withContext(Dispatchers.Default) {
        val sortedIdx = selectedIndices.sorted().filter { it in allLines.indices }
        val selectedLines = sortedIdx.map { allLines[it] }
        if (selectedLines.isEmpty()) return@withContext null

        val window = computeClipWindow(allLines, selectedIndices)
        val posterDir = File(context.cacheDir, "posters").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val mp4File = File(posterDir, "lyric_motion_$stamp.mp4")

        // 1. Prepare trimmed music audio clip (local URI or NetEase direct URL)
        onProgress("正在准备原声音乐…", 0.08f)
        val preparedAudio = runCatching {
            prepareAudioTrack(
                context = context,
                localTrackUri = localTrackUri,
                cloudSongId = cloudSongId,
                repository = repository,
                externalTrack = externalTrack,
                externalRepository = externalRepository,
                clipStartMs = (window.startMs - lyricOffsetMs).coerceAtLeast(0L),
                clipEndMs = (window.endMs - lyricOffsetMs).coerceAtLeast(1_000L),
                posterDir = posterDir,
            )
        }.getOrNull()

        // 2. Build Full HD 1080p layout (fallback to 720p only if hardware encoder rejects 1080p dimensions)
        onProgress("正在排版高清动态歌词…", 0.16f)
        val activeFestival = if (style == PosterBackgroundStyle.FESTIVAL) festivalTheme else null
        val isLight = activeFestival?.isLight ?: style.isLight
        val primaryText = when {
            activeFestival != null -> FestivalPosterRenderer.parseColorSafe(
                activeFestival.primaryTextHex,
                if (isLight) AndroidColor.rgb(34, 30, 26) else AndroidColor.WHITE,
            )
            style == PosterBackgroundStyle.EASTERN_INK -> AndroidColor.rgb(34, 30, 26)
            isLight -> AndroidColor.rgb(24, 24, 28)
            else -> AndroidColor.WHITE
        }
        val secondaryText = when {
            activeFestival != null -> FestivalPosterRenderer.parseColorSafe(
                activeFestival.secondaryTextHex,
                if (isLight) AndroidColor.argb(185, 52, 45, 38) else AndroidColor.argb(198, 255, 255, 255),
            )
            style == PosterBackgroundStyle.EASTERN_INK -> AndroidColor.argb(190, 52, 45, 38)
            isLight -> AndroidColor.argb(175, 24, 24, 28)
            else -> AndroidColor.argb(192, 255, 255, 255)
        }
        val lyricBold = LyricSharePosterRenderer.resolveLyricTypeface(context, fontStyle, bold = true)
        val lyricRegular = LyricSharePosterRenderer.resolveLyricTypeface(context, fontStyle, bold = false)
        val crispFlags = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG

        data class WidthLayout(
            val targetHeight: Int,
            val blocks: List<AnimatedLineBlock>,
            val lyricPaint: TextPaint,
            val transPaint: TextPaint,
            val quote: MeasuredPosterQuote?,
            val quoteTopY: Float,
        )

        fun buildLayoutAtWidth(targetWidth: Int): WidthLayout {
            val scale = targetWidth.toFloat() / 1080f
            val padH = 92f * scale
            val contentWidth = (targetWidth - padH * 2).toInt()
            val lyricPaint = TextPaint(crispFlags).apply {
                color = primaryText
                textSize = 56f * scale
                typeface = lyricBold
                this.style = Paint.Style.FILL
                letterSpacing = if (fontStyle == PosterFontStyle.EASTERN_SERIF) 0.04f else 0.012f
            }
            val transPaint = TextPaint(crispFlags).apply {
                color = secondaryText
                textSize = 34f * scale
                typeface = lyricRegular
                this.style = Paint.Style.FILL
                letterSpacing = 0.008f
            }

            val topGap = 96f * scale
            val coverSize = 148f * scale
            val headerToLyricsGap = 72f * scale
            val lyricsGap = 40f * scale
            val transGap = 14f * scale
            val lyricsToFooterGap = (if (activeFestival != null) 148f else 80f) * scale
            val hasAnyFrame = (style.supportsCardShadow && cardShadow) || activeFestival != null || style == PosterBackgroundStyle.EASTERN_INK
            val footerHeight = if (hasAnyFrame) 216f * scale else 168f * scale

            var cursorY = topGap + coverSize + headerToLyricsGap
            val blocks = sortedIdx.mapIndexed { pos, lineIdx ->
                val line = allLines[lineIdx]
                val nextInAll = allLines.getOrNull(lineIdx + 1)
                val lineEndMs = when {
                    line.endTimeMs > line.timeMs -> line.endTimeMs
                    line.words.isNotEmpty() -> {
                        val lastW = line.words.last()
                        (lastW.startMs + lastW.durationMs).coerceAtLeast(line.timeMs + 800L)
                    }
                    nextInAll != null && nextInAll.timeMs > line.timeMs -> nextInAll.timeMs
                    else -> window.endMs
                }

                val yTop = cursorY
                val mainLayout = StaticLayout.Builder
                    .obtain(line.text, 0, line.text.length, lyricPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(12f * scale, 1.0f)
                    .build()
                val visualTracks = if (line.words.isNotEmpty() && line.words.joinToString("") { it.text } == line.text) {
                    buildVisualTracksFromStaticLayout(line, mainLayout, lyricPaint)
                } else emptyList()
                val mainH = mainLayout.height.toFloat()

                val subLines = buildList {
                    if (includeRomanization) {
                        val r = line.romanization.trim()
                        if (r.isNotEmpty()) add(r)
                    }
                    if (includeTranslation) {
                        val t = line.translation.trim()
                        if (t.isNotEmpty()) add(t)
                    }
                }
                val transText = subLines.joinToString("\n")
                val transLayout = if (transText.isNotEmpty()) {
                    StaticLayout.Builder
                        .obtain(transText, 0, transText.length, transPaint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(6f * scale, 1.0f)
                        .build()
                } else null

                val transYOffset = mainH + transGap
                val blockTotalH = mainH + (transLayout?.let { transGap + it.height } ?: 0f)
                cursorY += blockTotalH + if (pos < sortedIdx.lastIndex) lyricsGap else 0f

                AnimatedLineBlock(
                    line = line,
                    lineEndMs = lineEndMs,
                    yTop = yTop,
                    mainLayout = mainLayout,
                    visualTracks = visualTracks,
                    transLayout = transLayout,
                    transYOffset = transYOffset,
                )
            }

            val measuredQuote = LyricSharePosterRenderer.measureQuoteBlock(
                context = context,
                quote = posterQuote,
                contentWidth = contentWidth,
                scale = scale,
                isLight = isLight,
            )
            val quoteTopY = if (measuredQuote != null) cursorY + measuredQuote.gapBefore else cursorY
            val afterQuoteY = if (measuredQuote != null) quoteTopY + measuredQuote.blockHeight else cursorY
            val rawContentPx = afterQuoteY + lyricsToFooterGap + footerHeight
            val rawStaticHeight = (rawContentPx / scale).toInt()
            val canonicalStaticHeight = resolvePosterCanonical1080Height(rawStaticHeight, aspectRatio)
            val scaledH = ((canonicalStaticHeight * targetWidth) / 1080).coerceAtLeast(640)
            val targetHeight = (((scaledH + 8) / 16) * 16).coerceAtLeast(640)
            val extraShiftY = (targetHeight.toFloat() - rawContentPx).coerceAtLeast(0f) * 0.36f
            val shiftedBlocks = if (extraShiftY > 1f) {
                blocks.map { it.copy(yTop = it.yTop + extraShiftY) }
            } else blocks
            return WidthLayout(targetHeight, shiftedBlocks, lyricPaint, transPaint, measuredQuote, quoteTopY + extraShiftY)
        }

        // 3. Query device H.264 encoder capabilities so tall posters NEVER silently plunge to 720p!
        val probe1080 = buildLayoutAtWidth(VIDEO_WIDTH_HD)
        val canonicalH1080 = probe1080.targetHeight
        val candidates = buildVideoCandidates(canonicalH1080)

        fun tryEncode(w: Int, layout: WidthLayout, sc: Float, pH: Float, bitrate: Int): Boolean {
            val h = layout.targetHeight
            val baseBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val baseCanvas = Canvas(baseBitmap)
            LyricSharePosterRenderer.drawStaticChrome(
                canvas = baseCanvas,
                context = context,
                width = w,
                height = h,
                scale = sc,
                title = title,
                artist = artist,
                artwork = artwork,
                style = style,
                festivalTheme = activeFestival,
                zodiacYear = zodiacYear,
                customStampText = customStampText,
                includeQrCode = includeQrCode,
                qrFooterFeedbackHint = qrFooterFeedbackHint,
                cardShadow = cardShadow,
                songShareUrl = songShareUrl,
            )
            if (layout.quote != null) {
                LyricSharePosterRenderer.drawQuoteBlock(
                    canvas = baseCanvas,
                    measured = layout.quote,
                    padH = pH,
                    width = w,
                    topY = layout.quoteTopY,
                    scale = sc,
                    isLight = isLight,
                )
            }
            val encoded = encodeVideoAndMux(
                mp4File = mp4File,
                width = w,
                height = h,
                bitrate = bitrate,
                scale = sc,
                baseBitmap = baseBitmap,
                blocks = layout.blocks,
                window = window,
                isLight = isLight,
                lyricPaintBase = layout.lyricPaint,
                transPaintBase = layout.transPaint,
                padH = pH,
                preparedAudio = preparedAudio,
                onProgress = { frac ->
                    val label = if (window.hasWordSynced) "正在渲染超清逐字动画…" else "正在渲染超清歌词动画…"
                    onProgress(label, 0.20f + frac * 0.68f)
                },
            )
            baseBitmap.recycle()
            return encoded && mp4File.exists() && mp4File.length() >= 1024L
        }

        var usedWidth = VIDEO_WIDTH_HD
        var usedHeight = canonicalH1080
        var ok = false
        for ((candW, candBitrate) in candidates) {
            mp4File.delete()
            val layout = if (candW == VIDEO_WIDTH_HD) probe1080 else buildLayoutAtWidth(candW)
            val sc = candW.toFloat() / 1080f
            val pH = 92f * sc
            if (tryEncode(candW, layout, sc, pH, candBitrate)) {
                usedWidth = candW
                usedHeight = layout.targetHeight
                ok = true
                break
            }
        }

        if (!ok) {
            mp4File.delete()
            return@withContext null
        }

        // 4. Package as standards-compliant Motion Photo (.jpg) with independent 2K cover (1440px+),
        //    EXIF APP1 + multi-vendor XMP APP1 (Google/Xiaomi/OPPO/WeChat) + appended H.264 MP4
        val motionPhotoFile = if (packageAsMotionPhoto) {
            onProgress("正在封装 2K 实况动态图片…", 0.92f)
            val coverWidth = maxOf(MOTION_PHOTO_COVER_MIN_WIDTH, usedWidth)
            val coverLayout = buildLayoutAtWidth(coverWidth)
            val coverHeight = coverLayout.targetHeight
            val coverBlocks = coverLayout.blocks
            val coverScale = coverWidth.toFloat() / 1080f
            val coverPadH = 92f * coverScale
            val coverBitmap = Bitmap.createBitmap(coverWidth, coverHeight, Bitmap.Config.ARGB_8888)
            val coverCanvas = Canvas(coverBitmap)
            LyricSharePosterRenderer.drawStaticChrome(
                canvas = coverCanvas,
                context = context,
                width = coverWidth,
                height = coverHeight,
                scale = coverScale,
                title = title,
                artist = artist,
                artwork = artwork,
                style = style,
                festivalTheme = activeFestival,
                zodiacYear = zodiacYear,
                customStampText = customStampText,
                includeQrCode = includeQrCode,
                qrFooterFeedbackHint = qrFooterFeedbackHint,
                cardShadow = cardShadow,
                songShareUrl = songShareUrl,
            )
            if (coverLayout.quote != null) {
                LyricSharePosterRenderer.drawQuoteBlock(
                    canvas = coverCanvas,
                    measured = coverLayout.quote,
                    padH = coverPadH,
                    width = coverWidth,
                    topY = coverLayout.quoteTopY,
                    scale = coverScale,
                    isLight = isLight,
                )
            }
            for (block in coverBlocks) {
                block.mainLayout.paint.shader = null
                block.mainLayout.paint.clearShadowLayer()
                block.mainLayout.paint.color = primaryText
                coverCanvas.save()
                coverCanvas.translate(coverPadH, block.yTop)
                block.mainLayout.draw(coverCanvas)
                if (block.transLayout != null) {
                    block.transLayout.paint.color = secondaryText
                    coverCanvas.translate(0f, block.transYOffset)
                    block.transLayout.draw(coverCanvas)
                }
                coverCanvas.restore()
            }

            val tsName = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(stamp))
            val outJpg = File(posterDir, "MVIMG_${tsName}_MP.jpg")
            val jpegOut = ByteArrayOutputStream()
            coverBitmap.compress(Bitmap.CompressFormat.JPEG, 98, jpegOut)
            coverBitmap.recycle()
            packageMotionPhotoJpg(
                jpegBytes = jpegOut.toByteArray(),
                mp4File = mp4File,
                outFile = outJpg,
                width = coverWidth,
                height = coverHeight,
            )
            outJpg
        } else null

        onProgress("完成", 1.0f)
        MotionPosterResult(
            mp4File = mp4File,
            motionPhotoFile = motionPhotoFile,
            hasAudio = preparedAudio != null && preparedAudio.packets.isNotEmpty(),
            hasWordSynced = window.hasWordSynced,
            durationMs = window.durationMs,
        )
    }

    /**
     * Maps each LyricWord's character range directly onto StaticLayout's visual lines,
     * matching AppleMusicLyricsPage.kt's exact VisualLineTrack + LineWordSpan geometry.
     */
    private fun buildVisualTracksFromStaticLayout(
        line: LyricLine,
        layout: StaticLayout,
        lyricPaint: TextPaint,
    ): List<PosterVisualLineTrack> {
        val lineSpans = MutableList(layout.lineCount) { mutableListOf<PosterWordSpan>() }
        val text = line.text
        val lastWordIdx = line.words.indexOfLast { it.text.isNotBlank() }.coerceAtLeast(0)
        var offset = 0

        for ((wordIdx, word) in line.words.withIndex()) {
            val start = offset
            offset += word.text.length
            val safeEnd = offset.coerceAtMost(text.length)
            if (start >= safeEnd) continue

            val wordStartMs = word.startMs
            val wordDurMs = word.durationMs.coerceAtLeast(1L)
            val isLast = wordIdx == lastWordIdx
            val isLong = LyricTimeline.shouldEmphasizeWord(word.text, wordDurMs)

            val groups = (start until safeEnd).groupBy { layout.getLineForOffset(it) }
            val totalChars = (safeEnd - start).toFloat().coerceAtLeast(1f)
            var accChars = 0
            for ((visualLineIdx, chars) in groups) {
                if (visualLineIdx !in lineSpans.indices) continue
                val lineEndOffset = layout.getLineEnd(visualLineIdx)
                val firstChar = chars.first()
                val lastChar = chars.last()
                val leftPx = layout.getPrimaryHorizontal(firstChar)
                val rightPx = if (lastChar + 1 < lineEndOffset) {
                    layout.getPrimaryHorizontal(lastChar + 1)
                } else {
                    layout.getLineRight(visualLineIdx)
                }
                val segStartFrac = accChars / totalChars
                accChars += chars.size
                val segEndFrac = accChars / totalChars
                val segStartMs = wordStartMs + (wordDurMs * segStartFrac).toLong()
                val segEndMs = (wordStartMs + (wordDurMs * segEndFrac).toLong()).coerceAtLeast(segStartMs + 1L)

                val soloChars = if (isLong) {
                    val list = ArrayList<PosterSoloChar>(chars.size)
                    for (c in chars) {
                        val ch = text[c]
                        if (ch.isWhitespace()) continue
                        val cL = layout.getPrimaryHorizontal(c)
                        val cR = if (c + 1 < lineEndOffset) {
                            layout.getPrimaryHorizontal(c + 1)
                        } else {
                            layout.getLineRight(visualLineIdx)
                        }
                        val charLeft = minOf(cL, cR)
                        val charRight = maxOf(cL, cR)
                        if (charRight <= charLeft + 0.5f) continue
                        val chStr = ch.toString()
                        val chW = (charRight - charLeft + lyricPaint.textSize * 0.5f).toInt().coerceAtLeast(16)
                        val chPaint = TextPaint(lyricPaint)
                        val chLayout = StaticLayout.Builder
                            .obtain(chStr, 0, chStr.length, chPaint, chW)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setIncludePad(true)
                            .build()
                        list += PosterSoloChar(leftPx = charLeft, rightPx = charRight, layout = chLayout)
                    }
                    list
                } else {
                    emptyList()
                }

                lineSpans[visualLineIdx] += PosterWordSpan(
                    startMs = segStartMs,
                    endMs = segEndMs,
                    leftPx = minOf(leftPx, rightPx),
                    rightPx = maxOf(leftPx, rightPx),
                    isLongSyllable = isLong && soloChars.isNotEmpty(),
                    isLastInLine = isLast,
                    soloChars = soloChars,
                )
            }
        }

        return (0 until layout.lineCount).map { li ->
            PosterVisualLineTrack(
                topPx = layout.getLineTop(li).toFloat(),
                bottomPx = layout.getLineBottom(li).toFloat(),
                lineLeftPx = layout.getLineLeft(li),
                lineRightPx = layout.getLineRight(li),
                spans = lineSpans[li].sortedWith(compareBy<PosterWordSpan> { it.startMs }.thenBy { it.leftPx }),
            )
        }
    }

    /**
     * Renders AMLL-identical liquid karaoke feathered LinearGradient wipe + sustained long-note
     * scale/float/glow on StaticLayout, matching AppleMusicLyricsPage.kt 1:1.
     */
    private fun drawAnimatedLyricsFrame(
        canvas: Canvas,
        blocks: List<AnimatedLineBlock>,
        songMs: Long,
        scale: Float,
        isLight: Boolean,
        padH: Float,
        lyricPaintBase: TextPaint,
        transPaintBase: TextPaint,
    ) {
        val baseRgb = if (isLight) AndroidColor.rgb(24, 24, 28) else AndroidColor.WHITE
        val r = AndroidColor.red(baseRgb)
        val g = AndroidColor.green(baseRgb)
        val b = AndroidColor.blue(baseRgb)

        val unsungAlpha = if (isLight) 78 else 88   // ~0.34 frosted base matching AppleMusicLyricsPage
        val pastAlpha = if (isLight) 105 else 112   // ~0.43 settled past line matching AppleMusicLyricsPage
        val fontSizePx = lyricPaintBase.textSize
        val featherPx = fontSizePx * 0.92f
        val sweepMatrix = Matrix()

        for (block in blocks) {
            val lineStart = block.line.timeMs
            val lineEnd = block.lineEndMs
            val isActive = songMs in lineStart..lineEnd
            val isPast = songMs > lineEnd
            val pastFade = if (isPast) ((songMs - lineEnd).toFloat() / 320f).coerceIn(0f, 1f) else 0f
            val lineEnter = ((songMs - lineStart).toFloat() / 240f).coerceIn(0f, 1f)
            val layout = block.mainLayout
            val lp = layout.paint

            canvas.save()
            canvas.translate(padH, block.yTop)

            if (block.visualTracks.isNotEmpty()) {
                val overlayAlpha = when {
                    songMs < lineStart -> 0f
                    isActive -> 1f
                    else -> (1f - pastFade * (1f - pastAlpha / 255f)).coerceIn(pastAlpha / 255f, 1f)
                }
                val baseAlpha = when {
                    songMs < lineStart -> unsungAlpha
                    isActive -> unsungAlpha
                    else -> (unsungAlpha + ((pastAlpha - unsungAlpha) * pastFade)).toInt()
                }
                val baseColor = AndroidColor.argb(baseAlpha, r, g, b)

                // Precompute active long-note spans per visual line to exclude them from unscaled base pass (zero ghosting!)
                val activeLongsByTrack: List<List<PosterWordSpan>> = if (overlayAlpha > 0.01f) {
                    block.visualTracks.map { track ->
                        track.spans.filter { s ->
                            if (!s.isLongSyllable || s.soloChars.isEmpty()) return@filter false
                            val animEnd = s.startMs + spanAnimDurationMs(s)
                            songMs in s.startMs..animEnd
                        }
                    }
                } else emptyList()
                val hasAnyActiveLong = activeLongsByTrack.any { it.isNotEmpty() }

                // 1. Steady frosted unsung base text (always Shadow.None; skips active scaled long-note boxes)
                lp.shader = null
                lp.clearShadowLayer()
                lp.color = baseColor
                if (!hasAnyActiveLong) {
                    layout.draw(canvas)
                } else {
                    for (tIdx in block.visualTracks.indices) {
                        val track = block.visualTracks[tIdx]
                        val tLongs = activeLongsByTrack[tIdx]
                        val tLeft = track.lineLeftPx - 2f
                        val tRight = track.lineRightPx + 4f
                        if (tLongs.isEmpty()) {
                            canvas.save()
                            canvas.clipRect(tLeft, track.topPx - 2f, tRight, track.bottomPx + 2f)
                            layout.draw(canvas)
                            canvas.restore()
                        } else {
                            var bCursor = tLeft
                            for (ls in tLongs) {
                                val segR = ls.leftPx.coerceAtMost(tRight)
                                if (segR > bCursor + 0.5f) {
                                    canvas.save()
                                    canvas.clipRect(bCursor, track.topPx - 2f, segR, track.bottomPx + 2f)
                                    layout.draw(canvas)
                                    canvas.restore()
                                }
                                bCursor = maxOf(bCursor, ls.rightPx)
                            }
                            if (tRight > bCursor + 0.5f) {
                                canvas.save()
                                canvas.clipRect(bCursor, track.topPx - 2f, tRight, track.bottomPx + 2f)
                                layout.draw(canvas)
                                canvas.restore()
                            }
                        }
                    }
                }

                // 2. AMLL 4-stop feathered liquid karaoke sweep + per-character sustained-note swell & font-stroke glow
                if (overlayAlpha > 0.01f) {
                    val litAlphaInt = (255 * overlayAlpha).toInt().coerceIn(0, 255)
                    val highAlphaInt = (255 * 0.84f * overlayAlpha).toInt().coerceIn(0, 255)
                    val lowAlphaInt = (255 * 0.34f * overlayAlpha).toInt().coerceIn(0, 255)
                    val litColor = AndroidColor.argb(litAlphaInt, r, g, b)
                    val highColor = AndroidColor.argb(highAlphaInt, r, g, b)
                    val lowColor = AndroidColor.argb(lowAlphaInt, r, g, b)
                    val transColor = AndroidColor.argb(0, r, g, b)
                    val unitGradient = LinearGradient(
                        0f, 0f, 1f, 0f,
                        intArrayOf(litColor, highColor, lowColor, transColor),
                        floatArrayOf(0f, 0.38f, 0.72f, 1f),
                        Shader.TileMode.CLAMP,
                    )

                    for (tIdx in block.visualTracks.indices) {
                        val track = block.visualTracks[tIdx]
                        val spans = track.spans
                        if (spans.isEmpty()) continue
                        val firstSpan = spans.first()
                        val lastSpan = spans.last()
                        if (songMs <= firstSpan.startMs) continue

                        val sweepX: Float = when {
                            songMs >= lastSpan.endMs -> track.lineRightPx + featherPx
                            else -> {
                                var maxX = track.lineLeftPx
                                for (s in spans) {
                                    if (songMs >= s.endMs) {
                                        if (s.rightPx > maxX) maxX = s.rightPx
                                    } else if (songMs > s.startMs) {
                                        val raw = ((songMs - s.startMs).toFloat() / (s.endMs - s.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                                        val curX = s.leftPx + (s.rightPx - s.leftPx) * raw
                                        if (curX > maxX) maxX = curX
                                    }
                                }
                                maxX
                            }
                        }

                        val firstDur = (firstSpan.endMs - firstSpan.startMs).coerceAtLeast(1L)
                        val rampWindow = minOf(65L, firstDur).toFloat()
                        val rawRamp = ((songMs - firstSpan.startMs).toFloat() / rampWindow).coerceIn(0f, 1f)
                        val entryRamp = (0.42f + 0.58f * rawRamp).coerceIn(0f, 1f)
                        val backwardFeather = featherPx * 0.56f
                        val forwardFeather = featherPx * 0.48f * entryRamp
                        val gradStart = sweepX - backwardFeather
                        val gradEnd = sweepX + forwardFeather
                        val clipLeft = track.lineLeftPx - 2f
                        val clipRight = track.lineRightPx + 4f
                        val effectiveRight = gradEnd.coerceAtMost(clipRight)
                        if (effectiveRight <= clipLeft) continue

                        val activeLongs = activeLongsByTrack.getOrNull(tIdx).orEmpty()

                        fun drawFeatheredSlice(cL: Float, cR: Float) {
                            if (cR <= cL) return
                            canvas.save()
                            canvas.clipRect(cL, track.topPx - 2f, cR, track.bottomPx + 2f)
                            lp.clearShadowLayer()
                            if (gradStart >= cR) {
                                lp.shader = null
                                lp.color = litColor
                            } else {
                                val safeW = (gradEnd - gradStart).coerceAtLeast(1f)
                                sweepMatrix.reset()
                                sweepMatrix.setScale(safeW, 1f)
                                sweepMatrix.postTranslate(gradStart, 0f)
                                unitGradient.setLocalMatrix(sweepMatrix)
                                lp.shader = unitGradient
                                lp.color = litColor
                            }
                            layout.draw(canvas)
                            canvas.restore()
                        }

                        if (activeLongs.isEmpty()) {
                            drawFeatheredSlice(clipLeft, effectiveRight)
                        } else {
                            // Draw non-emphasized segments outside active long-note boxes with Shadow.None
                            var cursor = clipLeft
                            for (longSpan in activeLongs) {
                                val segR = longSpan.leftPx.coerceAtMost(effectiveRight)
                                if (segR > cursor + 0.5f) drawFeatheredSlice(cursor, segR)
                                cursor = maxOf(cursor, longSpan.rightPx)
                            }
                            if (effectiveRight > cursor + 0.5f) drawFeatheredSlice(cursor, effectiveRight)

                            // Exact mirror of AppleMusicLyricsPage.kt per-character sweep-coupled swell & pure font-stroke glow
                            val pivotY = (track.topPx + track.bottomPx) * 0.5f
                            for (longSpan in activeLongs) {
                                if (longSpan.soloChars.isEmpty()) continue
                                val spanDur = (longSpan.endMs - longSpan.startMs).coerceAtLeast(1_200L)
                                val rawDur = spanDur.toFloat()
                                val animEndMs = longSpan.startMs + spanAnimDurationMs(longSpan)
                                val wordWidth = (longSpan.rightPx - longSpan.leftPx).coerceAtLeast(1f)
                                val maxScaleDelta = if (longSpan.isLastInLine) 0.068f else 0.048f

                                val localFrac = ((songMs - longSpan.startMs).toFloat() / rawDur).coerceIn(0f, 1f)
                                val localSweepX = longSpan.leftPx + wordWidth * localFrac
                                val localGradStart = localSweepX - backwardFeather
                                val localGradEnd = localSweepX + forwardFeather

                                for (soloChar in longSpan.soloChars) {
                                    val charWidth = (soloChar.rightPx - soloChar.leftPx).coerceAtLeast(1f)
                                    val sweepFill = ((localSweepX - soloChar.leftPx) / charWidth).coerceIn(0f, 1f)
                                    val charStartFrac = ((soloChar.leftPx - longSpan.leftPx) / wordWidth).coerceIn(0f, 0.85f)
                                    val charStartMs = longSpan.startMs + (rawDur * charStartFrac).toLong()
                                    val charDurMs = (animEndMs - charStartMs).coerceAtLeast(500L).toFloat()
                                    val charProgress = ((songMs - charStartMs).toFloat() / charDurMs).coerceIn(0f, 1f)
                                    val env = (amllEmpEasing(charProgress) * sweepFill).coerceIn(0f, 1f)

                                    val charScale = 1f + maxScaleDelta * env
                                    val charPivotX = (soloChar.leftPx + soloChar.rightPx) * 0.5f
                                    val glowAlpha = (0.58f * env * overlayAlpha).coerceIn(0f, 0.68f)
                                    val glowBlurPx = ((0.16f + 0.18f * env) * fontSizePx).coerceIn(3f * scale, 24f * scale)
                                    val cp = soloChar.layout.paint

                                    canvas.save()
                                    if (env > 0.001f) {
                                        canvas.scale(charScale, charScale, charPivotX, pivotY)
                                    }
                                    canvas.translate(soloChar.leftPx, track.topPx)

                                    // Pass 0: Unsung base glyph scaled together (zero unscaled ghosting!)
                                    cp.shader = null
                                    cp.clearShadowLayer()
                                    cp.color = baseColor
                                    soloChar.layout.draw(canvas)

                                    // Pass 1: Pure font-stroke glow halo on this character
                                    if (glowAlpha > 0.015f) {
                                        val glowInt = (glowAlpha * 255f).toInt().coerceIn(0, 255)
                                        val haloColor = if (isLight) AndroidColor.argb(glowInt / 2, 24, 24, 28) else AndroidColor.argb(glowInt, 255, 255, 255)
                                        cp.shader = null
                                        cp.color = AndroidColor.argb(1, r, g, b)
                                        cp.setShadowLayer(glowBlurPx, 0f, 0f, haloColor)
                                        soloChar.layout.draw(canvas)
                                        cp.clearShadowLayer()
                                    }

                                    // Pass 2: Crisp swept character on top with explicit Shadow.None
                                    if (localGradEnd > soloChar.leftPx) {
                                        if (localGradStart >= soloChar.rightPx) {
                                            cp.shader = null
                                            cp.color = litColor
                                            soloChar.layout.draw(canvas)
                                        } else {
                                            val safeW = (localGradEnd - localGradStart).coerceAtLeast(1f)
                                            sweepMatrix.reset()
                                            sweepMatrix.setScale(safeW, 1f)
                                            sweepMatrix.postTranslate(localGradStart - soloChar.leftPx, 0f)
                                            unitGradient.setLocalMatrix(sweepMatrix)
                                            cp.shader = unitGradient
                                            cp.color = litColor
                                            soloChar.layout.draw(canvas)
                                            cp.shader = null
                                        }
                                    }
                                    canvas.restore()
                                }
                            }
                        }
                    }
                    lp.shader = null
                    lp.clearShadowLayer()
                }
            } else {
                // Line-synced lyrics: smooth illumination on active line, settles to frosted past alpha
                val alpha = when {
                    songMs < lineStart -> unsungAlpha
                    isActive -> (unsungAlpha + ((255 - unsungAlpha) * lineEnter)).toInt().coerceIn(unsungAlpha, 255)
                    else -> (255 - ((255 - pastAlpha) * pastFade)).toInt().coerceIn(pastAlpha, 255)
                }
                lp.shader = null
                lp.color = AndroidColor.argb(alpha, r, g, b)
                if (isActive && lineEnter > 0.1f) {
                    val lineGlow = if (isLight) AndroidColor.argb(72, 24, 24, 28) else AndroidColor.argb(150, 255, 255, 255)
                    lp.setShadowLayer(10f * scale * lineEnter, 0f, 0f, lineGlow)
                } else {
                    lp.clearShadowLayer()
                }
                layout.draw(canvas)
                lp.clearShadowLayer()
            }

            // Translation smoothly follows active line focus
            if (block.transLayout != null) {
                val transAlpha = when {
                    songMs < lineStart -> if (isLight) 66 else 72
                    isActive -> (72 + (148 * lineEnter)).toInt().coerceIn(72, 220)
                    else -> (220 - (125 * pastFade)).toInt().coerceIn(95, 220)
                }
                block.transLayout.paint.color = AndroidColor.argb(transAlpha, r, g, b)
                canvas.save()
                canvas.translate(0f, block.transYOffset)
                block.transLayout.draw(canvas)
                canvas.restore()
            }

            canvas.restore()
        }
    }

    private fun encodeVideoAndMux(
        mp4File: File,
        width: Int,
        height: Int,
        bitrate: Int,
        scale: Float,
        baseBitmap: Bitmap,
        blocks: List<AnimatedLineBlock>,
        window: MotionClipWindow,
        isLight: Boolean,
        lyricPaintBase: TextPaint,
        transPaintBase: TextPaint,
        padH: Float,
        preparedAudio: PreparedAudioTrack?,
        onProgress: (Float) -> Unit,
    ): Boolean {
        val totalFrames = ((window.durationMs * FPS) / 1000L).toInt().coerceAtLeast(30)

        fun createFormat(includeHighProfile: Boolean, cappedBitrate: Int): MediaFormat =
            MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, cappedBitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                    setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                    setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                }
                if (includeHighProfile) {
                    setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                    val level = if (width >= 1440 || height > 1920) {
                        MediaCodecInfo.CodecProfileLevel.AVCLevel5
                    } else {
                        MediaCodecInfo.CodecProfileLevel.AVCLevel42
                    }
                    setInteger(MediaFormat.KEY_LEVEL, level)
                }
            }

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var inputSurface: android.view.Surface? = null
        var frameBitmap: Bitmap? = null
        var muxerStarted = false

        return try {
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val caps = runCatching {
                encoder.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            }.getOrNull()
            val clampedBitrate = caps?.videoCapabilities?.bitrateRange?.let { range ->
                bitrate.coerceIn(range.lower, range.upper)
            } ?: bitrate
            val supportsHigh = caps?.profileLevels?.any {
                it.profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
            } == true
            try {
                encoder.configure(createFormat(supportsHigh, clampedBitrate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (_: Throwable) {
                encoder.reset()
                encoder.configure(createFormat(false, clampedBitrate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            inputSurface = encoder.createInputSurface()
            encoder.start()
            frameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

            muxer = MediaMuxer(mp4File.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val bufferInfo = MediaCodec.BufferInfo()
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var encodedFrameIdx = 0L

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) encoder.signalEndOfInputStream()
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoTrackIndex = muxer.addTrack(encoder.outputFormat)
                                if (preparedAudio != null && preparedAudio.packets.isNotEmpty()) {
                                    audioTrackIndex = runCatching { muxer.addTrack(preparedAudio.format) }
                                        .onFailure { Log.w("LyricMotionPoster", "addTrack audio failed", it) }
                                        .getOrDefault(-1)
                                }
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val encodedData = encoder.getOutputBuffer(outIdx)
                            if (encodedData != null) {
                                val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                if (!isConfig && bufferInfo.size > 0 && muxerStarted && videoTrackIndex >= 0) {
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    // Assign exact monotonic 30fps PTS so hardware-speed encoding matches audio 1:1
                                    bufferInfo.presentationTimeUs = (encodedFrameIdx * 1_000_000L) / FPS
                                    encodedFrameIdx++
                                    muxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo)
                                }
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            val swCanvas = Canvas(frameBitmap)
            val blitPaint = Paint(Paint.DITHER_FLAG)
            for (frame in 0 until totalFrames) {
                val songMs = window.startMs + (frame * 1000L) / FPS + 40L
                // Render on crisp software ARGB_8888 buffer so subpixel text + setShadowLayer halo never get GPU-downsampled
                swCanvas.drawBitmap(baseBitmap, 0f, 0f, blitPaint)
                drawAnimatedLyricsFrame(
                    canvas = swCanvas,
                    blocks = blocks,
                    songMs = songMs,
                    scale = scale,
                    isLight = isLight,
                    padH = padH,
                    lyricPaintBase = lyricPaintBase,
                    transPaintBase = transPaintBase,
                )
                val surfaceCanvas = inputSurface.lockCanvas(null)
                try {
                    surfaceCanvas.drawBitmap(frameBitmap, 0f, 0f, blitPaint)
                } finally {
                    inputSurface.unlockCanvasAndPost(surfaceCanvas)
                }
                drainEncoder(endOfStream = false)
                if (frame % 6 == 0 || frame == totalFrames - 1) {
                    onProgress((frame + 1).toFloat() / totalFrames.toFloat())
                }
            }

            drainEncoder(endOfStream = true)

            // Write all pre-trimmed AAC audio packets cleanly after video EOS with strictly monotonic PTS
            if (muxerStarted && audioTrackIndex >= 0 && preparedAudio != null) {
                val audioInfo = MediaCodec.BufferInfo()
                var lastAudioPts = -1L
                for (pkt in preparedAudio.packets) {
                    if (pkt.data.isEmpty()) continue
                    val safePts = if (pkt.presentationTimeUs <= lastAudioPts) lastAudioPts + 1L else pkt.presentationTimeUs
                    lastAudioPts = safePts
                    val safeFlags = pkt.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
                    audioInfo.set(0, pkt.data.size, safePts, safeFlags)
                    runCatching {
                        muxer.writeSampleData(audioTrackIndex, ByteBuffer.wrap(pkt.data), audioInfo)
                    }
                }
            }
            muxerStarted
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { frameBitmap?.recycle() }
            runCatching { inputSurface?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private suspend fun prepareAudioTrack(
        context: Context,
        localTrackUri: String?,
        cloudSongId: Long?,
        repository: NetEaseDirectRepository?,
        externalTrack: ExternalTrack? = null,
        externalRepository: ExternalMusicRepository? = null,
        clipStartMs: Long,
        clipEndMs: Long,
        posterDir: File,
    ): PreparedAudioTrack? = withContext(Dispatchers.IO) {
        val clipStartUs = clipStartMs.coerceAtLeast(0L) * 1000L
        val clipEndUs = clipEndMs.coerceAtLeast(clipStartMs + 1_000L) * 1000L

        fun decodeFromExtractor(setup: (MediaExtractor) -> Boolean): PreparedAudioTrack? {
            val extractor = MediaExtractor()
            return try {
                if (!setup(extractor)) return null
                var audioTrackIdx = -1
                var srcFormat: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        audioTrackIdx = i
                        srcFormat = fmt
                        break
                    }
                }
                if (audioTrackIdx < 0 || srcFormat == null) return null
                extractor.selectTrack(audioTrackIdx)
                val mime = srcFormat.getString(MediaFormat.KEY_MIME).orEmpty()

                // Direct AAC copy ONLY when container provides valid csd-0; otherwise transcode cleanly
                if (mime == MediaFormat.MIMETYPE_AUDIO_AAC && srcFormat.containsKey("csd-0")) {
                    val direct = runCatching {
                        extractAacDirect(extractor, srcFormat, clipStartUs, clipEndUs)
                    }.getOrNull()
                    if (direct != null && direct.packets.isNotEmpty()) return direct
                }
                transcodeAudioToAac(extractor, srcFormat, mime, clipStartUs, clipEndUs)
            } catch (t: Throwable) {
                Log.w("LyricMotionPoster", "prepareAudioTrack source failed", t)
                null
            } finally {
                runCatching { extractor.release() }
            }
        }

        // Source 1: Local URI, plain file path, or direct HTTP(S) stream URL
        if (!localTrackUri.isNullOrBlank()) {
            val trimmed = localTrackUri.trim()
            var tmpLocalHttp: File? = null
            try {
                val res = when {
                    trimmed.startsWith("content://") -> decodeFromExtractor { ex ->
                        ex.setDataSource(context, Uri.parse(trimmed), null)
                        true
                    }
                    trimmed.startsWith("file://") -> decodeFromExtractor { ex ->
                        val fPath = Uri.parse(trimmed).path
                        if (!fPath.isNullOrBlank() && File(fPath).exists()) {
                            ex.setDataSource(fPath)
                        } else {
                            ex.setDataSource(context, Uri.parse(trimmed), null)
                        }
                        true
                    }
                    trimmed.startsWith("/") && File(trimmed).exists() -> decodeFromExtractor { ex ->
                        ex.setDataSource(trimmed)
                        true
                    }
                    trimmed.startsWith("http://") || trimmed.startsWith("https://") -> {
                        tmpLocalHttp = downloadTempAudio(trimmed, posterDir)
                        tmpLocalHttp?.let { f ->
                            decodeFromExtractor { ex ->
                                ex.setDataSource(f.absolutePath)
                                true
                            }
                        }
                    }
                    else -> null
                }
                if (res != null && res.packets.isNotEmpty()) return@withContext res
            } finally {
                if (tmpLocalHttp?.name?.startsWith("tmp_audio_") == true) runCatching { tmpLocalHttp?.delete() }
            }
        }

        // Source 2: External aggregated music track (QQ / Kugou / Kuwo / Migu / NetEase mirror)
        if (externalTrack != null && externalRepository != null) {
            val candidateUrls = LinkedHashSet<String>()
            if (externalTrack.directStreamUrl.startsWith("http")) {
                candidateUrls.add(externalTrack.directStreamUrl.trim())
            }
            for (q in listOf(NetEaseQuality.STANDARD, NetEaseQuality.EXHIGH)) {
                val resolved = runCatching { externalRepository.resolveStreamAudio(externalTrack, q)?.url }.getOrNull()
                if (!resolved.isNullOrBlank() && resolved.startsWith("http")) {
                    candidateUrls.add(resolved.trim())
                }
                if (candidateUrls.size >= 2) break
            }
            for (url in candidateUrls) {
                val downloaded = downloadTempAudio(url, posterDir) ?: continue
                try {
                    val res = decodeFromExtractor { ex ->
                        ex.setDataSource(downloaded.absolutePath)
                        true
                    }
                    if (res != null && res.packets.isNotEmpty()) return@withContext res
                } finally {
                    if (downloaded.name.startsWith("tmp_audio_")) runCatching { downloaded.delete() }
                }
            }
        }

        // Source 3: NetEase cloud track fallback (try Standard -> ExHigh)
        if (cloudSongId != null && cloudSongId > 0L && repository != null) {
            val qualities = listOf(NetEaseQuality.STANDARD, NetEaseQuality.EXHIGH)
            for (q in qualities) {
                val url = runCatching {
                    repository.resolveTrackUrl(cloudSongId, preferred = q, rejectTrial = false)
                }.getOrNull()
                if (url.isNullOrBlank()) continue
                val downloaded = downloadTempAudio(url, posterDir) ?: continue
                try {
                    val res = decodeFromExtractor { ex ->
                        ex.setDataSource(downloaded.absolutePath)
                        true
                    }
                    if (res != null && res.packets.isNotEmpty()) return@withContext res
                } finally {
                    if (downloaded.name.startsWith("tmp_audio_")) runCatching { downloaded.delete() }
                }
            }
        }
        null
    }

    private fun downloadTempAudio(urlStr: String, dir: File): File? {
        val lowerPath = runCatching { URL(urlStr).path.lowercase(Locale.ROOT) }.getOrDefault("")
        val ext = when {
            lowerPath.endsWith(".mp3") -> ".mp3"
            lowerPath.endsWith(".flac") -> ".flac"
            lowerPath.endsWith(".m4a") -> ".m4a"
            lowerPath.endsWith(".aac") -> ".aac"
            lowerPath.endsWith(".ogg") -> ".ogg"
            lowerPath.endsWith(".wav") -> ".wav"
            else -> ".mp3"
        }
        val cacheKey = urlStr.substringBefore("?").hashCode().toUInt().toString(16)
        val cached = File(dir, "cached_audio_$cacheKey$ext")
        if (cached.exists() && cached.length() > 8_192L) {
            cached.setLastModified(System.currentTimeMillis())
            return cached
        }
        // Keep cache directory tidy (at most 5 cached audio clips)
        dir.listFiles { f -> f.name.startsWith("cached_audio_") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(5)
            ?.forEach { runCatching { it.delete() } }

        val target = File(dir, "tmp_audio_${System.currentTimeMillis()}$ext")
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 12_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                when {
                    urlStr.contains("qq.com", ignoreCase = true) || urlStr.contains("y.gtimg.cn", ignoreCase = true) ->
                        setRequestProperty("Referer", "https://y.qq.com/")
                    urlStr.contains("kuwo.cn", ignoreCase = true) ->
                        setRequestProperty("Referer", "https://www.kuwo.cn/")
                    urlStr.contains("migu.cn", ignoreCase = true) ->
                        setRequestProperty("Referer", "https://music.migu.cn/")
                    urlStr.contains("126.net", ignoreCase = true) ->
                        setRequestProperty("Referer", "https://music.163.com/")
                }
            }
            if (conn.responseCode !in 200..299) return null
            var total = 0L
            val maxBytes = 40L * 1024L * 1024L
            conn.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) return null
                        output.write(buf, 0, n)
                    }
                }
            }
            if (target.length() > 8_192L) {
                if (target.renameTo(cached)) cached else target
            } else {
                target.delete()
                null
            }
        } catch (_: Throwable) {
            target.delete()
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun extractAacDirect(
        extractor: MediaExtractor,
        srcFormat: MediaFormat,
        clipStartUs: Long,
        clipEndUs: Long,
    ): PreparedAudioTrack? {
        extractor.seekTo(clipStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val buf = ByteBuffer.allocate(256 * 1024)
        val packets = mutableListOf<EncodedAudioPacket>()
        var firstPtsUs = -1L

        while (true) {
            buf.clear()
            val sampleSize = extractor.readSampleData(buf, 0)
            if (sampleSize <= 0) break
            val pts = extractor.sampleTime
            if (pts > clipEndUs) break
            if (pts >= clipStartUs - 10_000L || (firstPtsUs < 0L && pts >= clipStartUs - 24_000L)) {
                if (firstPtsUs < 0L) firstPtsUs = pts
                val outBytes = ByteArray(sampleSize)
                buf.position(0)
                buf.get(outBytes)
                val flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                packets += EncodedAudioPacket(
                    data = outBytes,
                    presentationTimeUs = (pts - firstPtsUs).coerceAtLeast(0L),
                    flags = flags,
                )
            }
            if (!extractor.advance()) break
        }
        return if (packets.isNotEmpty()) PreparedAudioTrack(srcFormat, packets) else null
    }

    /**
     * Converts any decoded PCM encoding (16-bit, 24-bit packed, 32-bit int, or 32-bit float)
     * and channel count into clean 16-bit LE stereo/mono PCM for universal AAC-LC encoding.
     */
    private fun normalizePcmTo16Bit(
        raw: ByteArray,
        pcmEncoding: Int,
        srcChannels: Int,
        dstChannels: Int,
    ): ByteArray {
        if (pcmEncoding == AudioFormat.ENCODING_PCM_16BIT && srcChannels == dstChannels) return raw
        val bytesPerSample = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            else -> 2
        }
        val frameStride = bytesPerSample * srcChannels.coerceAtLeast(1)
        val frames = raw.size / frameStride
        if (frames <= 0) return ByteArray(0)
        val out = ByteArray(frames * dstChannels * 2)
        val inBb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val outBb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frames) {
            val frameBase = f * frameStride
            for (c in 0 until dstChannels) {
                val srcC = c.coerceAtMost(srcChannels - 1)
                val off = frameBase + srcC * bytesPerSample
                val s16: Short = when (pcmEncoding) {
                    AudioFormat.ENCODING_PCM_FLOAT -> {
                        val fl = inBb.getFloat(off).coerceIn(-1f, 1f)
                        (fl * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    AudioFormat.ENCODING_PCM_32BIT -> {
                        (inBb.getInt(off) shr 16).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                        val b1 = raw[off + 1].toInt() and 0xFF
                        val b2 = raw[off + 2].toInt()
                        ((b2 shl 8) or b1).toShort()
                    }
                    else -> inBb.getShort(off)
                }
                outBb.putShort((f * dstChannels + c) * 2, s16)
            }
        }
        return out
    }

    /**
     * Decodes any audio format (MP3, FLAC, WAV, OGG, M4A...) in [clipStartUs, clipEndUs] to normalized
     * 16-bit PCM, applies smooth 300ms fade-in & 500ms fade-out, and encodes to AAC-LC for MP4 muxing.
     */
    private fun transcodeAudioToAac(
        extractor: MediaExtractor,
        srcFormat: MediaFormat,
        mime: String,
        clipStartUs: Long,
        clipEndUs: Long,
    ): PreparedAudioTrack? {
        var outSampleRate = if (srcFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            srcFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else 44_100
        var srcChannels = if (srcFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            srcFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        } else 2
        var outPcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && srcFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            srcFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else AudioFormat.ENCODING_PCM_16BIT

        // Ensure decoder input buffer is large enough for uncompressed/FLAC frames
        val existingMaxIn = if (srcFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            srcFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
        } else 0
        if (existingMaxIn < 256 * 1024) {
            runCatching { srcFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 256 * 1024) }
        }

        val targetDurationUs = (clipEndUs - clipStartUs).coerceAtLeast(1_000_000L)
        val pcmOut = ByteArrayOutputStream(outSampleRate * srcChannels.coerceIn(1, 2) * 2 * 8)
        var decoder: MediaCodec? = null
        try {
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(srcFormat, null, null, 0)
            decoder.start()
            extractor.seekTo((clipStartUs - 500_000L).coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val seekAnchorUs = extractor.sampleTime.takeIf { it >= 0L } ?: 0L

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var decodedFramesTotal = 0L
            var collectedFrames = 0L
            val maxCollectFrames = ((targetDurationUs * outSampleRate) / 1_000_000L) + outSampleRate / 2

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        val sampleSize = runCatching { extractor.readSampleData(inBuf, 0) }.getOrDefault(-1)
                        val pts = extractor.sampleTime
                        if (sampleSize < 0 || (pts > clipEndUs + 400_000L && collectedFrames > 0L) || collectedFrames >= maxCollectFrames) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, pts.coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = decoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = decoder.outputFormat
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            outSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8_000, 192_000)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outPcmEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val dstChannels = srcChannels.coerceIn(1, 2)
                            val chunkRaw = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(chunkRaw)
                            val norm16 = normalizePcmTo16Bit(chunkRaw, outPcmEncoding, srcChannels, dstChannels)
                            val chunkFrames = norm16.size / (dstChannels * 2)
                            val estPtsUs = seekAnchorUs + (decodedFramesTotal * 1_000_000L) / outSampleRate.coerceAtLeast(1)
                            val effectivePtsUs = if (info.presentationTimeUs > 0L && info.presentationTimeUs >= seekAnchorUs - 500_000L) {
                                info.presentationTimeUs
                            } else {
                                estPtsUs
                            }
                            decodedFramesTotal += chunkFrames
                            val chunkDurUs = (chunkFrames.toLong() * 1_000_000L) / outSampleRate.coerceAtLeast(1)
                            val chunkEndUs = effectivePtsUs + chunkDurUs
                            if (chunkEndUs >= clipStartUs && effectivePtsUs <= clipEndUs + 30_000L && collectedFrames < maxCollectFrames) {
                                val skipFrames = if (effectivePtsUs < clipStartUs) {
                                    (((clipStartUs - effectivePtsUs) * outSampleRate) / 1_000_000L)
                                        .toInt()
                                        .coerceIn(0, chunkFrames)
                                } else 0
                                val keepFrames = (chunkFrames - skipFrames).coerceAtLeast(0)
                                if (keepFrames > 0) {
                                    val byteOff = skipFrames * dstChannels * 2
                                    val byteLen = keepFrames * dstChannels * 2
                                    pcmOut.write(norm16, byteOff, byteLen)
                                    collectedFrames += keepFrames
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
        }

        val channels = srcChannels.coerceIn(1, 2)
        val pcmBytes = pcmOut.toByteArray()
        if (pcmBytes.size < (outSampleRate * channels) / 4) return null

        // Apply smooth 300ms fade-in and 500ms fade-out on 16-bit LE PCM samples
        applyPcmFade(pcmBytes, outSampleRate, channels, fadeInMs = 300, fadeOutMs = 500)

        // Encode PCM -> AAC-LC (clamp sample rate to <= 48000 for universal hardware AAC support)
        val aacSampleRate = outSampleRate.coerceIn(8_000, 48_000)
        val finalPcm = if (outSampleRate > 48_000) {
            downsamplePcm16(pcmBytes, outSampleRate, aacSampleRate, channels)
        } else pcmBytes

        val encFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, aacSampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
        }

        var encoder: MediaCodec? = null
        val packets = mutableListOf<EncodedAudioPacket>()
        var outputFormat: MediaFormat? = null
        try {
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            val info = MediaCodec.BufferInfo()
            var offset = 0
            var inputDone = false
            var outputDone = false
            val bytesPerFrame = channels * 2
            var totalSamplesQueued = 0L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (offset >= finalPcm.size) {
                            encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxAligned = (minOf(inBuf.remaining(), finalPcm.size - offset) / bytesPerFrame) * bytesPerFrame
                            val toWrite = maxAligned.coerceAtLeast(bytesPerFrame).coerceAtMost(finalPcm.size - offset)
                            inBuf.put(finalPcm, offset, toWrite)
                            val ptsUs = (totalSamplesQueued * 1_000_000L) / aacSampleRate
                            encoder.queueInputBuffer(inIdx, 0, toWrite, ptsUs, 0)
                            offset += toWrite
                            totalSamplesQueued += toWrite / bytesPerFrame
                        }
                    }
                }
                val outIdx = encoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        outputFormat = encoder.outputFormat
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (outBuf != null && !isConfig && info.size > 0) {
                            val pkt = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(pkt)
                            packets += EncodedAudioPacket(
                                data = pkt,
                                presentationTimeUs = info.presentationTimeUs.coerceAtLeast(0L),
                                flags = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv(),
                            )
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
        }

        val finalFormat = outputFormat ?: return null
        return if (packets.isNotEmpty()) PreparedAudioTrack(finalFormat, packets) else null
    }

    private fun downsamplePcm16(pcm: ByteArray, srcRate: Int, dstRate: Int, channels: Int): ByteArray {
        val srcFrames = pcm.size / (channels * 2)
        val dstFrames = ((srcFrames.toLong() * dstRate) / srcRate.coerceAtLeast(1)).toInt().coerceAtLeast(1)
        val out = ByteArray(dstFrames * channels * 2)
        val inBb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        val outBb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        for (f in 0 until dstFrames) {
            val sf = (f * ratio).toInt().coerceIn(0, srcFrames - 1)
            for (c in 0 until channels) {
                outBb.putShort((f * channels + c) * 2, inBb.getShort((sf * channels + c) * 2))
            }
        }
        return out
    }

    private fun applyPcmFade(pcm: ByteArray, sampleRate: Int, channels: Int, fadeInMs: Int, fadeOutMs: Int) {
        val totalFrames = pcm.size / (channels * 2)
        if (totalFrames <= 0) return
        val fadeInFrames = ((sampleRate.toLong() * fadeInMs) / 1000L).toInt().coerceAtMost(totalFrames / 3)
        val fadeOutFrames = ((sampleRate.toLong() * fadeOutMs) / 1000L).toInt().coerceAtMost(totalFrames / 3)
        val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)

        for (f in 0 until fadeInFrames) {
            val gain = f.toFloat() / fadeInFrames.coerceAtLeast(1)
            for (c in 0 until channels) {
                val idx = (f * channels + c) * 2
                val sample = bb.getShort(idx).toInt()
                bb.putShort(idx, (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            }
        }
        for (i in 0 until fadeOutFrames) {
            val f = totalFrames - 1 - i
            val gain = i.toFloat() / fadeOutFrames.coerceAtLeast(1)
            for (c in 0 until channels) {
                val idx = (f * channels + c) * 2
                val sample = bb.getShort(idx).toInt()
                bb.putShort(idx, (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            }
        }
    }

    private fun buildVideoCandidates(canonicalHeight1080: Int): List<Pair<Int, Int>> {
        val caps = runCatching {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val avcEnc = list.codecInfos.firstOrNull { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }
            }
            avcEnc?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)?.videoCapabilities
        }.getOrNull()

        fun alignedH(w: Int): Int {
            val scaled = ((canonicalHeight1080 * w) / 1080).coerceAtLeast(640)
            return (((scaled + 8) / 16) * 16).coerceAtLeast(640)
        }

        val result = mutableListOf<Pair<Int, Int>>()
        val preferred = listOf(
            VIDEO_WIDTH_2K to VIDEO_BITRATE_2K,
            VIDEO_WIDTH_HD to VIDEO_BITRATE_HD,
        )
        for ((w, br) in preferred) {
            val h = alignedH(w)
            if (caps == null || runCatching { caps.isSizeSupported(w, h) }.getOrDefault(false)) {
                result += w to br
            }
        }
        // If 1080p height exceeded encoder's vertical cap (e.g. 1920), compute highest 16-aligned width that fits
        if (caps != null && result.none { it.first >= VIDEO_WIDTH_HD }) {
            val maxH = runCatching { caps.supportedHeights.upper }.getOrDefault(1920)
            if (maxH in 720..4096) {
                val fitW = (((1080L * maxH) / canonicalHeight1080.coerceAtLeast(1)).toInt() / 16) * 16
                val clampedW = fitW.coerceIn(768, VIDEO_WIDTH_HD)
                val h = alignedH(clampedW)
                if (runCatching { caps.isSizeSupported(clampedW, h) }.getOrDefault(false)) {
                    result += clampedW to 13_000_000
                }
            }
        }
        if (result.none { it.first == VIDEO_WIDTH_HD }) {
            result += VIDEO_WIDTH_HD to VIDEO_BITRATE_HD
        }
        if (result.none { it.first == VIDEO_WIDTH_FALLBACK }) {
            result += VIDEO_WIDTH_FALLBACK to VIDEO_BITRATE_FALLBACK
        }
        return result.distinctBy { it.first }
    }

    private fun isOplusManufacturer(make: String): Boolean {
        val m = make.lowercase(Locale.ROOT)
        return m.contains("oppo") || m.contains("oneplus") || m.contains("realme") || m.contains("oplus")
    }

    private fun isSamsungManufacturer(make: String): Boolean =
        make.lowercase(Locale.ROOT).contains("samsung")

    /**
     * Builds Samsung SEF (Samsung Extended Format) MotionPhoto_Data field header (24 bytes)
     * and SEFH..SEFT directory trailer (36 bytes) so Samsung One UI & WeChat on Galaxy devices
     * natively recognize the Motion Photo alongside Google Motion Photo 1.0 XMP.
     */
    private fun buildSamsungSefHeader(): ByteArray {
        val name = "MotionPhoto_Data".toByteArray(Charsets.US_ASCII) // 16 bytes
        val buf = ByteBuffer.allocate(8 + name.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0)                 // 2 bytes: 0x00 0x00
        buf.putShort(0x0A30.toShort())  // 2 bytes: ule16 marker 0x0A30 (MotionPhoto_Data)
        buf.putInt(name.size)           // 4 bytes: ule32 name_size = 16
        buf.put(name)                   // 16 bytes: "MotionPhoto_Data"
        return buf.array()              // total = 24 bytes
    }

    private fun buildSamsungSefTrailer(mp4Size: Int): ByteArray {
        val fieldSize = 24 + mp4Size    // 24-byte header + mp4Size
        // Verified byte-for-byte against Galaxy S25+ real Motion Photo:
        // "SEFH"(4) + version=107(4) + count=1(4) + entry(12) = 24 bytes (= sef_size),
        // followed by sef_size(4) + "SEFT"(4) -> total 32 bytes.
        val buf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("SEFH".toByteArray(Charsets.US_ASCII)) // 4 bytes: header magic
        buf.putInt(107)                 // 4 bytes: ule32 SEF version = 107 (One UI 7+)
        buf.putInt(1)                   // 4 bytes: ule32 field_count = 1
        buf.putShort(0)                 // 2 bytes: 0x00 0x00
        buf.putShort(0x0A30.toShort())  // 2 bytes: ule16 field_marker = 0x0A30 (MotionPhoto_Data)
        buf.putInt(fieldSize)           // 4 bytes: ule32 offset backwards from "SEFH"
        buf.putInt(fieldSize)           // 4 bytes: ule32 total field size
        buf.putInt(24)                  // 4 bytes: ule32 sef_size = 4("SEFH") + 4(ver) + 4(cnt) + 12*1
        buf.put("SEFT".toByteArray(Charsets.US_ASCII)) // 4 bytes: tail magic
        return buf.array()              // total = 32 bytes
    }

    /**
     * Builds a standards-compliant Big-Endian TIFF EXIF APP1 segment (Exif\0\0) with Make/Model/DateTime/
     * Dimensions (and OPPO UserComment on ColorOS) so WeChat & OEM galleries index the file as a native camera photo.
     */
    internal fun buildExifApp1Segment(
        width: Int,
        height: Int,
        make: String,
        model: String,
        dateTime: String,
        includeOplusComment: Boolean,
    ): ByteArray {
        val tiff = ByteArrayOutputStream(512)
        fun writeU16(out: ByteArrayOutputStream, v: Int) {
            out.write((v shr 8) and 0xFF)
            out.write(v and 0xFF)
        }
        fun writeU32(out: ByteArrayOutputStream, v: Int) {
            out.write((v shr 24) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write(v and 0xFF)
        }

        // TIFF Header: Big-Endian ("MM"), magic 0x002A, offset to IFD0 = 8
        tiff.write(byteArrayOf(0x4D, 0x4D, 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08))

        val safeMake = (make.ifBlank { "Android" }.take(31) + "\u0000").toByteArray(Charsets.US_ASCII)
        val safeModel = (model.ifBlank { "Android" }.take(31) + "\u0000").toByteArray(Charsets.US_ASCII)
        val safeSoftware = "CloudWristMusic\u0000".toByteArray(Charsets.US_ASCII)
        val safeDate = (dateTime.take(19) + "\u0000").toByteArray(Charsets.US_ASCII)
        val oplusComment = "ASCII\u0000\u0000\u0000Oplus_8388608".toByteArray(Charsets.US_ASCII)

        // IFD0 has 6 entries: Make(0x010F), Model(0x0110), Orientation(0x0112), Software(0x0131), DateTime(0x0132), ExifIFDPointer(0x8769)
        val ifd0Count = 6
        val ifd0Size = 2 + ifd0Count * 12 + 4
        var nextOffset = 8 + ifd0Size

        val makeOff = nextOffset; nextOffset += safeMake.size
        val modelOff = nextOffset; nextOffset += safeModel.size
        val swOff = nextOffset; nextOffset += safeSoftware.size
        val dateOff = nextOffset; nextOffset += safeDate.size
        if (nextOffset % 2 != 0) nextOffset++
        val exifIfdOffset = nextOffset

        // ExifIFD entries: ExifVersion(0x9000), DateTimeOriginal(0x9003), DateTimeDigitized(0x9004), [UserComment(0x9286)], ColorSpace(0xA001), PixelX(0xA002), PixelY(0xA003)
        val exifCount = if (includeOplusComment) 7 else 6
        val exifIfdSize = 2 + exifCount * 12 + 4
        var exifDataOff = exifIfdOffset + exifIfdSize
        val dateOrigOff = exifDataOff; exifDataOff += safeDate.size
        val dateDigOff = exifDataOff; exifDataOff += safeDate.size
        val commentOff = exifDataOff

        // Write IFD0
        writeU16(tiff, ifd0Count)
        writeU16(tiff, 0x010F); writeU16(tiff, 2); writeU32(tiff, safeMake.size); writeU32(tiff, makeOff)
        writeU16(tiff, 0x0110); writeU16(tiff, 2); writeU32(tiff, safeModel.size); writeU32(tiff, modelOff)
        writeU16(tiff, 0x0112); writeU16(tiff, 3); writeU32(tiff, 1); writeU16(tiff, 1); writeU16(tiff, 0)
        writeU16(tiff, 0x0131); writeU16(tiff, 2); writeU32(tiff, safeSoftware.size); writeU32(tiff, swOff)
        writeU16(tiff, 0x0132); writeU16(tiff, 2); writeU32(tiff, safeDate.size); writeU32(tiff, dateOff)
        writeU16(tiff, 0x8769); writeU16(tiff, 4); writeU32(tiff, 1); writeU32(tiff, exifIfdOffset)
        writeU32(tiff, 0)

        // Write IFD0 data values
        tiff.write(safeMake)
        tiff.write(safeModel)
        tiff.write(safeSoftware)
        tiff.write(safeDate)
        while (tiff.size() < exifIfdOffset) tiff.write(0)

        // Write ExifIFD
        writeU16(tiff, exifCount)
        writeU16(tiff, 0x9000); writeU16(tiff, 7); writeU32(tiff, 4); tiff.write("0232".toByteArray(Charsets.US_ASCII))
        writeU16(tiff, 0x9003); writeU16(tiff, 2); writeU32(tiff, safeDate.size); writeU32(tiff, dateOrigOff)
        writeU16(tiff, 0x9004); writeU16(tiff, 2); writeU32(tiff, safeDate.size); writeU32(tiff, dateDigOff)
        if (includeOplusComment) {
            writeU16(tiff, 0x9286); writeU16(tiff, 7); writeU32(tiff, oplusComment.size); writeU32(tiff, commentOff)
        }
        writeU16(tiff, 0xA001); writeU16(tiff, 3); writeU32(tiff, 1); writeU16(tiff, 1); writeU16(tiff, 0)
        writeU16(tiff, 0xA002); writeU16(tiff, 4); writeU32(tiff, 1); writeU32(tiff, width.coerceAtLeast(1))
        writeU16(tiff, 0xA003); writeU16(tiff, 4); writeU32(tiff, 1); writeU32(tiff, height.coerceAtLeast(1))
        writeU32(tiff, 0)

        // Write ExifIFD data values
        tiff.write(safeDate)
        tiff.write(safeDate)
        if (includeOplusComment) tiff.write(oplusComment)

        val exifHeader = byteArrayOf(0x45, 0x78, 0x69, 0x66, 0x00, 0x00) // "Exif\0\0"
        val tiffBytes = tiff.toByteArray()
        val segLen = exifHeader.size + tiffBytes.size + 2
        val seg = ByteArrayOutputStream(segLen + 2)
        seg.write(0xFF)
        seg.write(0xE1)
        seg.write((segLen shr 8) and 0xFF)
        seg.write(segLen and 0xFF)
        seg.write(exifHeader)
        seg.write(tiffBytes)
        return seg.toByteArray()
    }

    /**
     * Packages a static 2K JPEG cover + MP4 clip into a standards-compliant Android Motion Photo (.jpg)
     * with EXIF APP1 + Motion Photo 1.0 (Container:Directory) + MicroVideo v1 + ColorOS/HyperOS/WeChat XMP metadata.
     */
    internal fun packageMotionPhotoJpg(
        jpegBytes: ByteArray,
        mp4File: File,
        outFile: File,
        width: Int = 1440,
        height: Int = 1920,
    ) {
        val mp4Bytes = mp4File.readBytes()
        val make = runCatching { Build.MANUFACTURER.orEmpty() }.getOrDefault("Android")
        val model = runCatching { Build.MODEL.orEmpty() }.getOrDefault("Android")
        val combined = buildMotionPhotoBytes(
            jpegBytes = jpegBytes,
            mp4Bytes = mp4Bytes,
            width = width,
            height = height,
            make = make,
            model = model,
        )
        FileOutputStream(outFile).use { it.write(combined) }
    }

    internal fun buildMotionPhotoBytes(
        jpegBytes: ByteArray,
        mp4Bytes: ByteArray,
        width: Int = 1440,
        height: Int = 1920,
        make: String = "Android",
        model: String = "Android",
        presentationTimestampUs: Long = 0L,
        includeSamsungSef: Boolean = true,
    ): ByteArray {
        require(jpegBytes.size >= 4 && jpegBytes[0] == 0xFF.toByte() && jpegBytes[1] == 0xD8.toByte()) {
            "Invalid JPEG input"
        }
        val mp4Size = mp4Bytes.size
        val isOplus = isOplusManufacturer(make)
        val isSamsung = includeSamsungSef && isSamsungManufacturer(make)
        val sefHeader = if (isSamsung) buildSamsungSefHeader() else null
        val sefTrailer = if (isSamsung) buildSamsungSefTrailer(mp4Size) else null
        val primaryPadding = sefHeader?.size ?: 0
        val trailerPadding = sefTrailer?.size ?: 0
        val dateStr = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
        val exifApp1 = buildExifApp1Segment(
            width = width,
            height = height,
            make = make,
            model = model,
            dateTime = dateStr,
            includeOplusComment = isOplus,
        )

        val oplusAttrs = if (isOplus) {
            "\n                  xmlns:OpCamera=\"http://ns.oplus.com/photos/1.0/camera/\"" +
                "\n                  OpCamera:MotionPhotoOwner=\"oplus\"" +
                "\n                  OpCamera:OLivePhotoVersion=\"2\"" +
                "\n                  OpCamera:VideoLength=\"$mp4Size\""
        } else ""

        // When Samsung SEF trailer is present, omit legacy MicroVideoOffset (which has no padding field and
        // would include SEFH..SEFT trailing bytes inside the extracted MP4, causing Douyin to reject upload).
        // Instead emit clean Motion Photo 1.0 Container:Item with exact Item:Length="$mp4Size" + Item:Padding="$trailerPadding"
        // so BOTH Douyin (clean MP4 via XMP) AND WeChat/Samsung Gallery (SEF MotionPhoto_Data) succeed!
        val legacyMicroVideoAttrs = if (trailerPadding == 0) {
            "\n                  GCamera:MicroVideo=\"1\"" +
                "\n                  GCamera:MicroVideoVersion=\"1\"" +
                "\n                  GCamera:MicroVideoOffset=\"$mp4Size\"" +
                "\n                  GCamera:MicroVideoPresentationTimestampUs=\"$presentationTimestampUs\""
        } else ""
        val secondaryPaddingAttr = if (trailerPadding > 0) {
            "\n                          Item:Padding=\"$trailerPadding\""
        } else ""

        val xmpXml = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/" x:xmptk="Adobe XMP Core 5.1.0-jc003">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                  xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                  xmlns:Container="http://ns.google.com/photos/1.0/container/"
                  xmlns:Item="http://ns.google.com/photos/1.0/container/item/"$oplusAttrs
                  GCamera:MotionPhoto="1"
                  GCamera:MotionPhotoVersion="1"
                  GCamera:MotionPhotoPresentationTimestampUs="$presentationTimestampUs"$legacyMicroVideoAttrs>
                  <Container:Directory>
                    <rdf:Seq>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item
                          Item:Mime="image/jpeg"
                          Item:Semantic="Primary"
                          Item:Length="0"
                          Item:Padding="$primaryPadding"/>
                      </rdf:li>
                      <rdf:li rdf:parseType="Resource">
                        <Container:Item
                          Item:Mime="video/mp4"
                          Item:Semantic="MotionPhoto"
                          Item:Length="$mp4Size"$secondaryPaddingAttr/>
                      </rdf:li>
                    </rdf:Seq>
                  </Container:Directory>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()

        val xmpHeader = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)
        val xmpBody = xmpXml.toByteArray(Charsets.UTF_8)
        val payloadLen = xmpHeader.size + xmpBody.size + 2 // 2 bytes for length field itself

        // Skip leading JFIF APP0 segment if present so EXIF APP1 immediately follows SOI per Exif 2.32 spec
        var jpegBodyStart = 2
        if (jpegBytes.size >= 11 &&
            jpegBytes[2] == 0xFF.toByte() &&
            jpegBytes[3] == 0xE0.toByte()
        ) {
            val app0Len = ((jpegBytes[4].toInt() and 0xFF) shl 8) or (jpegBytes[5].toInt() and 0xFF)
            val isJfif = app0Len >= 7 &&
                jpegBytes.size >= 2 + 2 + app0Len &&
                jpegBytes[6] == 'J'.code.toByte() &&
                jpegBytes[7] == 'F'.code.toByte() &&
                jpegBytes[8] == 'I'.code.toByte() &&
                jpegBytes[9] == 'F'.code.toByte() &&
                jpegBytes[10] == 0.toByte()
            if (isJfif) {
                jpegBodyStart = 4 + app0Len
            }
        }

        val sefExtra = (sefHeader?.size ?: 0) + (sefTrailer?.size ?: 0)
        val out = ByteArrayOutputStream(jpegBytes.size + exifApp1.size + payloadLen + 2 + mp4Bytes.size + sefExtra)
        // 1. SOI marker
        out.write(0xFF)
        out.write(0xD8)
        // 2. EXIF APP1 segment (required by WeChat / Samsung / Xiaomi / OPPO Live Photo detectors)
        out.write(exifApp1)
        // 3. XMP APP1 segment (Android Motion Photo 1.0 + MicroVideo v1)
        out.write(0xFF)
        out.write(0xE1)
        out.write((payloadLen shr 8) and 0xFF)
        out.write(payloadLen and 0xFF)
        out.write(xmpHeader)
        out.write(xmpBody)
        // 4. Rest of original JPEG (through EOI 0xFF 0xD9)
        out.write(jpegBytes, jpegBodyStart, jpegBytes.size - jpegBodyStart)
        // 5. Optional Samsung SEF MotionPhoto_Data field header (24 bytes, Samsung devices only)
        if (sefHeader != null) out.write(sefHeader)
        // 6. Appended MP4 video + audio payload
        out.write(mp4Bytes)
        // 7. Optional Samsung SEFH..SEFT directory trailer (36 bytes, Samsung devices only)
        if (sefTrailer != null) out.write(sefTrailer)
        return out.toByteArray()
    }

    suspend fun saveMotionPhotoToGallery(context: Context, motionJpgFile: File, title: String): Boolean =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val tsName = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
            // Pure ASCII name matching BOTH legacy MVIMG_* AND Android Motion Photo 1.0 ^[^\s/\\][^/\\]*MP\.jpg$
            val fileName = "MVIMG_${tsName}_MP.jpg"
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.DATE_TAKEN, now)
                        put(MediaStore.Images.Media.SIZE, motionJpgFile.length())
                        // Save to DCIM/Camera so WeChat & OEM system galleries immediately index it as a Live Photo
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/Camera")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext false
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        motionJpgFile.inputStream().use { it.copyTo(out) }
                    } ?: return@withContext false
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                    true
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera")
                    dir.mkdirs()
                    val dest = File(dir, fileName)
                    motionJpgFile.copyTo(dest, overwrite = true)
                    MediaScannerConnection.scanFile(context.applicationContext, arrayOf(dest.absolutePath), arrayOf("image/jpeg"), null)
                    true
                }
            }.getOrDefault(false)
        }

    suspend fun saveMotionVideoToGallery(context: Context, mp4File: File, title: String): Boolean =
        withContext(Dispatchers.IO) {
            val safeName = title.replace(Regex("[^\\w\\u4e00-\\u9fa5-]"), "_").take(24).ifBlank { "lyrics" }
            val fileName = "CloudWrist_${safeName}_${System.currentTimeMillis()}.mp4"
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/CloudWristMusic")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext false
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        mp4File.inputStream().use { it.copyTo(out) }
                    } ?: return@withContext false
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                    true
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "CloudWristMusic")
                    dir.mkdirs()
                    mp4File.copyTo(File(dir, fileName), overwrite = true)
                    true
                }
            }.getOrDefault(false)
        }

    suspend fun shareFile(context: Context, file: File, mimeType: String, title: String, chooserTitle: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, "分享动态歌词 · $title")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                withContext(Dispatchers.Main) {
                    context.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                true
            }.getOrDefault(false)
        }
}
