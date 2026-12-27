package com.cloudwrist.music.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.cloudwrist.music.R
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.transformedHeight
import com.cloudwrist.music.data.LyricLine
import com.cloudwrist.music.data.LyricTimeline
import com.cloudwrist.music.data.LyricsResult
import com.cloudwrist.music.data.NetEaseComment
import com.cloudwrist.music.data.FestivalPosterEngine
import com.cloudwrist.music.data.FestivalThemeManager
import com.cloudwrist.music.data.FestivalThemeSpec
import com.cloudwrist.music.data.ExternalMusicRepository
import com.cloudwrist.music.data.ExternalTrack
import com.cloudwrist.music.data.NetEaseDirectRepository
import com.cloudwrist.music.data.ZodiacYearTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class PosterBackgroundStyle(
    val label: String,
    val supportsCardShadow: Boolean,
    val isLight: Boolean = false,
) {
    BLUR_COVER("高斯模糊", false, false),
    COVER_COLOR("封面取色", false, false),
    MIDNIGHT("午夜纯黑", true, false),
    CREAM_PAPER("奶油纸白", true, true),
    EASTERN_INK("东方素笺", true, true),
    FESTIVAL("节日限定", true, false),
}

enum class PosterExportMode(val label: String) {
    STATIC_IMAGE("静态图"),
    MOTION_PHOTO("动态实况"),
    MOTION_VIDEO("动态视频"),
}

enum class PosterCommentMode(val label: String) {
    NONE("不显示"),
    HOT_COMMENT("云村热评"),
    CUSTOM("自己写"),
}

enum class PosterFontStyle(val label: String, val shortLabel: String) {
    MODERN_SANS("现代无衬线", "无衬线"),
    EASTERN_SERIF("东方书卷", "书卷体"),
    CINEMA_ITALIC("电影斜体", "电影体"),
}


private const val MAX_POSTER_LYRIC_LINES = 20

enum class PosterAspectRatio(
    val label: String,
    val description: String,
    val minCanonical1080Height: Int,
) {
    AUTO("自适应长图", "随所选歌词句数自动伸缩，完整展示不裁切", 672),
    PORTRAIT_3_4("3:4 卡片", "经典 3:4 比例，适合小红书图文与朋友圈", 1440),
    STORY_9_16("9:16 竖屏", "手机全屏 9:16，适合锁屏壁纸与短视频分享", 1920),
    WATCH_DIAL("1:1 表盘", "正方形 1:1 构图，适合圆形手表表盘与头像", 1080),
}

internal fun resolvePosterCanonical1080Height(
    contentHeight1080: Int,
    aspectRatio: PosterAspectRatio,
    allowExtendedStaticHeight: Boolean = false,
): Int {
    val maxCap = if (allowExtendedStaticHeight && aspectRatio == PosterAspectRatio.AUTO) 4320 else 2592
    val aligned = (((contentHeight1080 + 12) / 24) * 24).coerceIn(672, maxCap)
    return maxOf(aligned, aspectRatio.minCanonical1080Height).coerceIn(672, maxCap)
}

data class PosterQuote(
    val content: String,
    val attribution: String,
)

internal data class MeasuredPosterQuote(
    val layout: StaticLayout,
    val attribution: String,
    val blockHeight: Float,
    val gapBefore: Float,
    val pad: Float,
    val metaPaint: TextPaint,
)

internal fun sanitizePosterQuoteBody(raw: String): String =
    raw.trim().trim('“', '”', '"', '「', '」', '『', '』', '\'', '‘', '’').trim()

internal fun buildPosterFeedbackQrUrl(
    style: PosterBackgroundStyle,
    festivalTheme: FestivalThemeSpec?,
    zodiacYear: ZodiacYearTheme?,
): String {
    if (style == PosterBackgroundStyle.FESTIVAL && festivalTheme != null) {
        val base = "$FEEDBACK_WEB_URL?festival=${festivalTheme.id}"
        return if (festivalTheme.includeZodiacBadge && zodiacYear != null) {
            "$base&year=${zodiacYear.lunarYear}"
        } else {
            base
        }
    }
    return FEEDBACK_WEB_URL
}

internal object LyricSharePosterRenderer {

    @Volatile
    private var cachedHarmonyTypeface: Typeface? = null

    @Volatile
    private var cachedHarmonyBoldTypeface: Typeface? = null

    @Volatile
    private var cachedFeedbackQrBitmap: Bitmap? = null

    private fun feedbackQrBitmap(context: Context): Bitmap? {
        cachedFeedbackQrBitmap?.takeIf { !it.isRecycled }?.let { return it }
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val decoded = runCatching {
            BitmapFactory.decodeResource(context.applicationContext.resources, R.drawable.feedback_qr_code, opts)
        }.getOrNull()
        if (decoded != null) cachedFeedbackQrBitmap = decoded
        return decoded
    }

    internal fun harmonyTypeface(context: Context): Typeface {
        cachedHarmonyTypeface?.let { return it }
        val loaded = runCatching {
            ResourcesCompat.getFont(context.applicationContext, R.font.harmonyos_sans_sc_regular)
        }.getOrNull() ?: Typeface.DEFAULT
        cachedHarmonyTypeface = loaded
        return loaded
    }

    internal fun harmonyBoldTypeface(context: Context): Typeface {
        cachedHarmonyBoldTypeface?.let { return it }
        val base = harmonyTypeface(context)
        val bold = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { Typeface.create(base, 700, false) }.getOrNull()
        } else {
            null
        } ?: Typeface.create(base, Typeface.BOLD)
        cachedHarmonyBoldTypeface = bold
        return bold
    }

    internal fun resolveLyricTypeface(
        context: Context,
        fontStyle: PosterFontStyle,
        bold: Boolean = true,
    ): Typeface = when (fontStyle) {
        PosterFontStyle.MODERN_SANS -> if (bold) harmonyBoldTypeface(context) else harmonyTypeface(context)
        PosterFontStyle.EASTERN_SERIF -> Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        PosterFontStyle.CINEMA_ITALIC -> Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD_ITALIC else Typeface.ITALIC)
    }

    fun render(
        context: Context,
        title: String,
        artist: String,
        artwork: Bitmap?,
        lines: List<LyricLine>,
        style: PosterBackgroundStyle,
        festivalTheme: FestivalThemeSpec? = null,
        zodiacYear: ZodiacYearTheme? = null,
        includeTranslation: Boolean,
        includeRomanization: Boolean = false,
        aspectRatio: PosterAspectRatio = PosterAspectRatio.AUTO,
        includeQrCode: Boolean,
        cardShadow: Boolean,
        songShareUrl: String?,
        targetWidth: Int = 2160,
        topComment: NetEaseComment? = null,
        posterQuote: PosterQuote? = null,
        qrFooterFeedbackHint: Boolean = true,
        fontStyle: PosterFontStyle = PosterFontStyle.MODERN_SANS,
        customStampText: String = "",
    ): Bitmap {
        // Default 2160px (2x 1080p Ultra-HD) static poster with true-bold vector FILL typography (zero fake-bold stroke smear)
        val width = targetWidth.coerceIn(720, 2160)
        val scale = width.toFloat() / 1080f
        val padH = 92f * scale
        val contentWidth = (width - padH * 2).toInt()
        val activeFestival = if (style == PosterBackgroundStyle.FESTIVAL) festivalTheme else null
        val isLight = activeFestival?.isLight ?: style.isLight
        val isEastern = style == PosterBackgroundStyle.EASTERN_INK
        val primaryText = when {
            activeFestival != null -> FestivalPosterRenderer.parseColorSafe(
                activeFestival.primaryTextHex,
                if (isLight) AndroidColor.rgb(34, 30, 26) else AndroidColor.WHITE,
            )
            isEastern -> AndroidColor.rgb(34, 30, 26)
            isLight -> AndroidColor.rgb(24, 24, 28)
            else -> AndroidColor.WHITE
        }
        val secondaryText = when {
            activeFestival != null -> FestivalPosterRenderer.parseColorSafe(
                activeFestival.secondaryTextHex,
                if (isLight) AndroidColor.argb(185, 52, 45, 38) else AndroidColor.argb(198, 255, 255, 255),
            )
            isEastern -> AndroidColor.argb(190, 52, 45, 38)
            isLight -> AndroidColor.argb(175, 24, 24, 28)
            else -> AndroidColor.argb(192, 255, 255, 255)
        }
        val harmonyBold = harmonyBoldTypeface(context)
        val lyricBold = resolveLyricTypeface(context, fontStyle, bold = true)
        val lyricRegular = resolveLyricTypeface(context, fontStyle, bold = false)

        val crispFlags = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG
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
        val romanPaint = TextPaint(crispFlags).apply {
            color = if (isLight) AndroidColor.argb(145, 24, 24, 28) else AndroidColor.argb(165, 255, 255, 255)
            textSize = 27f * scale
            typeface = harmonyTypeface(context)
            this.style = Paint.Style.FILL
            letterSpacing = 0.008f
        }

        val safeLines = lines.ifEmpty {
            listOf(LyricLine(0L, title.ifBlank { "云腕音乐" }))
        }

        val layouts = safeLines.map { line ->
            val mainLayout = StaticLayout.Builder
                .obtain(line.text, 0, line.text.length, lyricPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(12f * scale, 1.0f)
                .build()
            val romanText = if (includeRomanization) line.romanization.trim() else ""
            val romanLayout = if (romanText.isNotEmpty()) {
                StaticLayout.Builder
                    .obtain(romanText, 0, romanText.length, romanPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(4f * scale, 1.0f)
                    .build()
            } else null
            val transText = if (includeTranslation) line.translation.trim() else ""
            val transLayout = if (transText.isNotEmpty()) {
                StaticLayout.Builder
                    .obtain(transText, 0, transText.length, transPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(6f * scale, 1.0f)
                    .build()
            } else null
            Triple(mainLayout, romanLayout, transLayout)
        }

        val topGap = 96f * scale
        val coverSize = 148f * scale
        val headerToLyricsGap = 72f * scale
        val lyricsGap = (if (safeLines.size > 10) 26f else if (safeLines.size > 6) 32f else 40f) * scale
        val romanGap = 10f * scale
        val transGap = 14f * scale
        val lyricsHeight = layouts.sumOf { (main, roman, trans) ->
            main.height +
                (roman?.let { it.height + romanGap.toInt() } ?: 0) +
                (trans?.let { it.height + transGap.toInt() } ?: 0)
        }.toFloat() + (layouts.size - 1).coerceAtLeast(0) * lyricsGap
        val commentPaint = TextPaint(crispFlags).apply {
            color = primaryText
            textSize = 29f * scale
            typeface = harmonyTypeface(context)
            letterSpacing = 0.005f
        }
        val commentMetaPaint = TextPaint(crispFlags).apply {
            color = secondaryText
            textSize = 23f * scale
            typeface = harmonyBold
        }
        val commentPad = 24f * scale
        val resolvedQuote = posterQuote ?: topComment?.let {
            PosterQuote(content = it.content, attribution = "—— 网易云热评 · @${it.userName}")
        }
        val cleanQuoteBody = resolvedQuote?.content?.let(::sanitizePosterQuoteBody).orEmpty()
        val commentLayout = cleanQuoteBody.takeIf { it.isNotEmpty() }?.let { body ->
            val wrapped = "“$body”"
            StaticLayout.Builder
                .obtain(wrapped, 0, wrapped.length, commentPaint, (contentWidth - (commentPad * 2).toInt()).coerceAtLeast(120))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(8f * scale, 1.0f)
                .setMaxLines(4)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
        }
        val commentBlockHeight = if (commentLayout != null) {
            commentPad * 2 + commentLayout.height + 44f * scale
        } else 0f
        val lyricsToCommentGap = if (commentLayout != null) 46f * scale else 0f
        val lyricsToFooterGap = (if (activeFestival != null) 148f else 80f) * scale
        val hasAnyFrame = (style.supportsCardShadow && cardShadow) || activeFestival != null || style == PosterBackgroundStyle.EASTERN_INK
        val footerHeight = if (hasAnyFrame) 216f * scale else 168f * scale
        val rawContentPx = topGap + coverSize + headerToLyricsGap + lyricsHeight + lyricsToCommentGap + commentBlockHeight + lyricsToFooterGap + footerHeight
        val rawCanonical1080 = (rawContentPx / scale).toInt()
        val canonical1080 = resolvePosterCanonical1080Height(rawCanonical1080, aspectRatio, allowExtendedStaticHeight = true)
        val height = ((canonical1080 * width) / 1080).coerceAtLeast(672)
        val extraVerticalSpace = (height.toFloat() - rawContentPx).coerceAtLeast(0f)

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val lyricsStartYForArt = topGap + coverSize + headerToLyricsGap + extraVerticalSpace * 0.25f
        val lyricsEndYForArt = lyricsStartYForArt + lyricsHeight + lyricsToCommentGap + commentBlockHeight
        // 1-3 & 5. Crisp background, card shadow, header, and footer
        drawStaticChrome(
            canvas = canvas,
            context = context,
            width = width,
            height = height,
            scale = scale,
            title = title,
            artist = artist,
            artwork = artwork,
            style = style,
            festivalTheme = activeFestival,
            zodiacYear = zodiacYear,
            includeQrCode = includeQrCode,
            qrFooterFeedbackHint = qrFooterFeedbackHint,
            cardShadow = cardShadow,
            songShareUrl = songShareUrl,
            customStampText = customStampText,
            lyricsTopY = lyricsStartYForArt,
            lyricsBottomY = lyricsEndYForArt,
        )

        // 4. Lyrics Block (razor-sharp 2K typography)
        var y = topGap + coverSize + headerToLyricsGap + extraVerticalSpace * 0.36f
        for ((mainLayout, romanLayout, transLayout) in layouts) {
            canvas.save()
            canvas.translate(padH, y)
            mainLayout.draw(canvas)
            var localDy = mainLayout.height.toFloat()
            y += mainLayout.height
            if (romanLayout != null) {
                canvas.translate(0f, localDy + romanGap)
                romanLayout.draw(canvas)
                y += romanGap + romanLayout.height
                localDy = romanLayout.height.toFloat()
            }
            if (transLayout != null) {
                canvas.translate(0f, localDy + transGap)
                transLayout.draw(canvas)
                y += transGap + transLayout.height
            }
            canvas.restore()
            y += lyricsGap
        }

        if (commentLayout != null && resolvedQuote != null) {
            y += (lyricsToCommentGap - lyricsGap).coerceAtLeast(18f * scale)
            val cardRect = RectF(padH, y, width - padH, y + commentBlockHeight)
            val quoteBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLight) AndroidColor.argb(18, 0, 0, 0) else AndroidColor.argb(26, 255, 255, 255)
            }
            canvas.drawRoundRect(cardRect, 22f * scale, 22f * scale, quoteBg)
            canvas.save()
            canvas.translate(padH + commentPad, y + commentPad)
            commentLayout.draw(canvas)
            canvas.translate(0f, commentLayout.height + 16f * scale)
            val attrText = resolvedQuote.attribution
            canvas.drawText(attrText, 0f, 20f * scale, commentMetaPaint)
            canvas.restore()
        }

        return out
    }

    /**
     * Draws the exact static poster background, solid-only card shadow, header (cover + title + artist),
     * and footer (divider + brand + optional QR code) at any target scale (e.g. 720p video).
     */
    internal fun measureQuoteBlock(
        context: Context,
        quote: PosterQuote?,
        contentWidth: Int,
        scale: Float,
        isLight: Boolean,
    ): MeasuredPosterQuote? {
        val cleanBody = quote?.content?.let(::sanitizePosterQuoteBody).orEmpty()
        if (cleanBody.isEmpty() || quote == null) return null
        val primaryText = if (isLight) AndroidColor.rgb(24, 24, 28) else AndroidColor.WHITE
        val secondaryText = if (isLight) AndroidColor.argb(175, 24, 24, 28) else AndroidColor.argb(192, 255, 255, 255)
        val crispFlags = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG
        val commentPaint = TextPaint(crispFlags).apply {
            color = primaryText
            textSize = 29f * scale
            typeface = harmonyTypeface(context)
            letterSpacing = 0.005f
        }
        val commentMetaPaint = TextPaint(crispFlags).apply {
            color = secondaryText
            textSize = 23f * scale
            typeface = harmonyBoldTypeface(context)
        }
        val commentPad = 24f * scale
        val wrapped = "“$cleanBody”"
        val layout = StaticLayout.Builder
            .obtain(wrapped, 0, wrapped.length, commentPaint, (contentWidth - (commentPad * 2).toInt()).coerceAtLeast(120))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(8f * scale, 1.0f)
            .setMaxLines(4)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        return MeasuredPosterQuote(
            layout = layout,
            attribution = quote.attribution,
            blockHeight = commentPad * 2 + layout.height + 44f * scale,
            gapBefore = 46f * scale,
            pad = commentPad,
            metaPaint = commentMetaPaint,
        )
    }

    internal fun drawQuoteBlock(
        canvas: Canvas,
        measured: MeasuredPosterQuote,
        padH: Float,
        width: Int,
        topY: Float,
        scale: Float,
        isLight: Boolean,
    ) {
        val cardRect = RectF(padH, topY, width - padH, topY + measured.blockHeight)
        val quoteBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) AndroidColor.argb(18, 0, 0, 0) else AndroidColor.argb(26, 255, 255, 255)
        }
        canvas.drawRoundRect(cardRect, 22f * scale, 22f * scale, quoteBg)
        canvas.save()
        canvas.translate(padH + measured.pad, topY + measured.pad)
        measured.layout.draw(canvas)
        canvas.translate(0f, measured.layout.height + 16f * scale)
        canvas.drawText(measured.attribution, 0f, 20f * scale, measured.metaPaint)
        canvas.restore()
    }

    internal fun drawStaticChrome(
        canvas: Canvas,
        context: Context,
        width: Int,
        height: Int,
        scale: Float,
        title: String,
        artist: String,
        artwork: Bitmap?,
        style: PosterBackgroundStyle,
        festivalTheme: FestivalThemeSpec? = null,
        zodiacYear: ZodiacYearTheme? = null,
        includeQrCode: Boolean,
        cardShadow: Boolean,
        songShareUrl: String?,
        qrFooterFeedbackHint: Boolean = true,
        customStampText: String = "",
        lyricsTopY: Float = height * 0.24f,
        lyricsBottomY: Float = height * 0.68f,
    ) {
        val padH = 92f * scale
        val activeFestival = if (style == PosterBackgroundStyle.FESTIVAL) festivalTheme else null
        val isLight = activeFestival?.isLight ?: style.isLight
        val isEastern = style == PosterBackgroundStyle.EASTERN_INK
        val primaryText = when {
            activeFestival != null -> FestivalPosterRenderer.parseColorSafe(
                activeFestival.primaryTextHex,
                if (isLight) AndroidColor.rgb(34, 30, 26) else AndroidColor.WHITE,
            )
            isEastern -> AndroidColor.rgb(34, 30, 26)
            isLight -> AndroidColor.rgb(24, 24, 28)
            else -> AndroidColor.WHITE
        }
        val secondaryText = when {
            activeFestival != null -> FestivalPosterRenderer.parseColorSafe(
                activeFestival.secondaryTextHex,
                if (isLight) AndroidColor.argb(185, 52, 45, 38) else AndroidColor.argb(198, 255, 255, 255),
            )
            isEastern -> AndroidColor.argb(190, 52, 45, 38)
            isLight -> AndroidColor.argb(175, 24, 24, 28)
            else -> AndroidColor.argb(192, 255, 255, 255)
        }
        val mutedText = when {
            activeFestival != null -> AndroidColor.argb(
                if (isLight) 155 else 168,
                AndroidColor.red(secondaryText),
                AndroidColor.green(secondaryText),
                AndroidColor.blue(secondaryText),
            )
            isEastern -> AndroidColor.argb(145, 68, 59, 49)
            isLight -> AndroidColor.argb(130, 24, 24, 28)
            else -> AndroidColor.argb(140, 255, 255, 255)
        }
        val harmonyBase = harmonyTypeface(context)
        val harmonyBold = harmonyBoldTypeface(context)

        val hasCardFrame = style.supportsCardShadow && cardShadow
        val hasAnyFrame = hasCardFrame || activeFestival != null || isEastern
        val footerHeightForArt = if (hasAnyFrame) 216f * scale else 168f * scale
        val footerTopForArt = height - footerHeightForArt
        if (activeFestival != null) {
            FestivalPosterRenderer.drawFestivalBackground(
                canvas = canvas,
                width = width,
                height = height,
                scale = scale,
                theme = activeFestival,
                lyricsTopY = lyricsTopY,
                lyricsBottomY = lyricsBottomY,
                footerTopY = footerTopForArt,
                zodiac = zodiacYear,
            )
        } else {
            drawBackground(canvas, width, height, artwork, style)
        }

        if (hasCardFrame) {
            val inset = 34f * scale
            val cardRect = RectF(inset, inset, width - inset, height - inset)
            val cardRadius = if (isEastern || activeFestival != null) 32f * scale else 44f * scale
            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                if (activeFestival != null) {
                    val fTop = FestivalPosterRenderer.parseColorSafe(activeFestival.bgTopHex, AndroidColor.rgb(246, 241, 230))
                    val fBot = FestivalPosterRenderer.parseColorSafe(activeFestival.bgBottomHex, AndroidColor.rgb(230, 220, 200))
                    shader = LinearGradient(
                        0f, cardRect.top, 0f, cardRect.bottom,
                        intArrayOf(
                            AndroidColor.argb(232, AndroidColor.red(fTop), AndroidColor.green(fTop), AndroidColor.blue(fTop)),
                            AndroidColor.argb(238, AndroidColor.red(fBot), AndroidColor.green(fBot), AndroidColor.blue(fBot)),
                        ),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                } else {
                    color = when {
                        isEastern -> AndroidColor.rgb(250, 246, 237)
                        isLight -> AndroidColor.rgb(253, 250, 244)
                        else -> AndroidColor.rgb(22, 22, 28)
                    }
                }
                setShadowLayer(34f * scale, 0f, 12f * scale, AndroidColor.argb(if (isLight) 42 else 125, 26, 20, 16))
            }
            canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardPaint)
            if (activeFestival != null) {
                val clipSave = canvas.save()
                val cardClipPath = Path().apply { addRoundRect(cardRect, cardRadius, cardRadius, Path.Direction.CW) }
                canvas.clipPath(cardClipPath)
                FestivalPosterRenderer.drawFestivalArtworkOnly(canvas, width, height, scale, activeFestival, lyricsTopY, lyricsBottomY, footerTopForArt, zodiac = zodiacYear)
                canvas.restoreToCount(clipSave)
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (if (isEastern || activeFestival != null) 1.6f * scale else 2f * scale).coerceAtLeast(1f)
                color = when {
                    activeFestival != null -> AndroidColor.argb(if (isLight) 38 else 46, 212, 180, 122)
                    isEastern -> AndroidColor.argb(46, 94, 78, 60)
                    isLight -> AndroidColor.argb(26, 24, 24, 28)
                    else -> AndroidColor.argb(30, 255, 255, 255)
                }
            }
            canvas.drawRoundRect(cardRect, cardRadius, cardRadius, borderPaint)
            if (isEastern) {
                val innerInset = inset + 10f * scale
                val innerRect = RectF(innerInset, innerInset, width - innerInset, height - innerInset)
                val innerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = (1.1f * scale).coerceAtLeast(0.8f)
                    color = AndroidColor.argb(24, 94, 78, 60)
                }
                canvas.drawRoundRect(innerRect, 24f * scale, 24f * scale, innerBorder)
            }
        } else if (isEastern) {
            val frameInset = 44f * scale
            val outerRect = RectF(frameInset, frameInset, width - frameInset, height - frameInset)
            val outerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (1.6f * scale).coerceAtLeast(1f)
                color = AndroidColor.argb(42, 94, 78, 60)
            }
            canvas.drawRoundRect(outerRect, 24f * scale, 24f * scale, outerBorder)
            val innerInset = frameInset + 9f * scale
            val innerRect = RectF(innerInset, innerInset, width - innerInset, height - innerInset)
            val innerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (1.0f * scale).coerceAtLeast(0.8f)
                color = AndroidColor.argb(22, 94, 78, 60)
            }
            canvas.drawRoundRect(innerRect, 18f * scale, 18f * scale, innerBorder)
        }
        if (activeFestival != null) {
            FestivalPosterRenderer.drawFestivalFrame(canvas, width, height, scale, activeFestival, hasCardFrame)
            val resolvedZodiac = zodiacYear ?: run {
                val cal = Calendar.getInstance()
                FestivalPosterEngine.resolveDisplayZodiac(
                    activeFestival,
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.DAY_OF_MONTH),
                )
            }
            FestivalPosterRenderer.drawFestivalAndZodiacEmblem(
                canvas = canvas,
                width = width,
                scale = scale,
                theme = activeFestival,
                zodiac = resolvedZodiac,
                harmonyBold = harmonyBold,
                harmonyBase = harmonyBase,
                customStampText = customStampText,
            )
        }

        val topGap = 96f * scale
        val coverSize = 148f * scale
        val coverRect = RectF(padH, topGap, padH + coverSize, topGap + coverSize)
        val festFallbackCover = if (activeFestival != null && (artwork == null || artwork.isRecycled)) {
            runCatching { FestivalPosterRenderer.renderFestivalCoverArtwork(activeFestival, zodiacYear, sizePx = 360) }.getOrNull()
        } else null
        val effectiveCover = artwork?.takeIf { !it.isRecycled } ?: festFallbackCover
        if (effectiveCover != null && !effectiveCover.isRecycled) {
            val artwork = effectiveCover
            val safeArtwork = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && artwork.config == Bitmap.Config.HARDWARE) {
                artwork.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                artwork
            }
            try {
                val saveCount = canvas.save()
                val clipPath = Path().apply { addRoundRect(coverRect, 28f * scale, 28f * scale, Path.Direction.CW) }
                canvas.clipPath(clipPath)
                val srcRect = centerCropRect(safeArtwork.width, safeArtwork.height)
                canvas.drawBitmap(safeArtwork, srcRect, coverRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                canvas.restoreToCount(saveCount)
            } finally {
                if (safeArtwork !== artwork && !safeArtwork.isRecycled) safeArtwork.recycle()
                if (festFallbackCover != null && !festFallbackCover.isRecycled) festFallbackCover.recycle()
            }
        } else {
            val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLight) AndroidColor.argb(26, 0, 0, 0) else AndroidColor.argb(38, 255, 255, 255)
            }
            canvas.drawRoundRect(coverRect, 28f * scale, 28f * scale, fallbackPaint)
        }
        if (activeFestival != null) {
            FestivalPosterRenderer.drawAlbumCoverMat(canvas, coverRect, scale, activeFestival)
        }

        val metaX = padH + coverSize + 34f * scale
        val festivalRightReserve = if (activeFestival != null) 68f * scale else 0f
        val metaMaxW = (width - padH - metaX - festivalRightReserve).toInt().coerceAtLeast(100)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.DITHER_FLAG).apply {
            color = primaryText
            textSize = 44f * scale
            typeface = harmonyBold
            this.style = Paint.Style.FILL
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.DITHER_FLAG).apply {
            color = secondaryText
            textSize = 32f * scale
            typeface = harmonyBold
            this.style = Paint.Style.FILL
        }
        val safeTitle = title.ifBlank { "未知曲目" }
        val titleLayout = StaticLayout.Builder
            .obtain(safeTitle, 0, safeTitle.length, titlePaint, metaMaxW)
            .setMaxLines(2)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        val artistStr = artist.ifBlank { "未知音乐人" }
        val artistLayout = StaticLayout.Builder
            .obtain(artistStr, 0, artistStr.length, artistPaint, metaMaxW)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        val totalMetaH = titleLayout.height + 10f * scale + artistLayout.height
        val metaStartY = topGap + (coverSize - totalMetaH) / 2f
        canvas.save()
        canvas.translate(metaX, metaStartY)
        titleLayout.draw(canvas)
        canvas.translate(0f, titleLayout.height + 10f * scale)
        artistLayout.draw(canvas)
        canvas.restore()

        val footerBottomInset = when {
            hasCardFrame && (activeFestival != null || isEastern) -> 56f * scale
            hasCardFrame -> 40f * scale
            activeFestival != null || isEastern -> 62f * scale
            else -> 0f
        }
        val footerHeight = footerHeightForArt
        val footerTop = height - footerHeight
        val footerBottom = height - footerBottomInset
        val innerFooterHeight = (footerBottom - footerTop).coerceAtLeast(128f * scale)
        val footerCenterY = footerTop + innerFooterHeight / 2f
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) AndroidColor.argb(30, 0, 0, 0) else AndroidColor.argb(42, 255, 255, 255)
            strokeWidth = (2f * scale).coerceAtLeast(1f)
        }
        canvas.drawLine(padH, footerTop, width - padH, footerTop, dividerPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.DITHER_FLAG).apply {
            color = secondaryText
            textSize = 33f * scale
            typeface = harmonyBold
            this.style = Paint.Style.FILL
        }
        val subBrandPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.DITHER_FLAG).apply {
            color = mutedText
            textSize = 24f * scale
            typeface = harmonyBase
        }
        val qrReserveWidth = if (includeQrCode) 136f * scale else 0f
        val maxFooterTextWidth = (width - padH * 2 - qrReserveWidth).coerceAtLeast(200f * scale)
        val brandMetricsForAlign = brandPaint.fontMetrics
        val subMetricsForAlign = subBrandPaint.fontMetrics
        val brandLineH = brandMetricsForAlign.descent - brandMetricsForAlign.ascent
        val subLineH = subMetricsForAlign.descent - subMetricsForAlign.ascent
        val brandSubGap = 8f * scale
        val stackTopY = footerCenterY - (brandLineH + brandSubGap + subLineH) / 2f
        val brandBaselineY = stackTopY - brandMetricsForAlign.ascent
        val subBaselineY = stackTopY + brandLineH + brandSubGap - subMetricsForAlign.ascent
        canvas.drawText("云腕音乐", padH, brandBaselineY, brandPaint)
        val rawFooterSub = if (includeQrCode && qrFooterFeedbackHint) {
            "扫码进入反馈页 · 酷安 / 抖音"
        } else {
            "CloudWrist Music • Lyrics Card"
        }
        val footerSub = android.text.TextUtils.ellipsize(
            rawFooterSub,
            TextPaint(subBrandPaint),
            maxFooterTextWidth,
            android.text.TextUtils.TruncateAt.END,
        ).toString()
        canvas.drawText(footerSub, padH, subBaselineY, subBrandPaint)
        // Dedicated Eastern vermilion seal ("云腕" or festival seal) exclusively paired with EASTERN_INK / FESTIVAL styles,
        // optically centered against the brand title glyph bounds using FontMetrics.
        if (activeFestival != null) {
            val brandWidth = brandPaint.measureText("云腕音乐")
            val sealLeft = padH + brandWidth + 14f * scale
            FestivalPosterRenderer.drawOpticallyCenteredSeal(
                canvas = canvas,
                sealLeft = sealLeft,
                brandBaselineY = brandBaselineY,
                brandMetrics = brandPaint.fontMetrics,
                scale = scale,
                sealChars = customStampText.trim().take(4).ifBlank { activeFestival.sealChars },
                sealBgColor = FestivalPosterRenderer.parseColorSafe(activeFestival.sealBgHex, AndroidColor.argb(232, 182, 54, 46)),
                sealTextColor = FestivalPosterRenderer.parseColorSafe(activeFestival.sealTextHex, AndroidColor.rgb(250, 246, 238)),
                harmonyBold = harmonyBold,
            )
        } else if (isEastern) {
            val brandWidth = brandPaint.measureText("云腕音乐")
            val brandMetrics = brandPaint.fontMetrics
            val brandVisualCenterY = brandBaselineY + (brandMetrics.ascent + brandMetrics.descent) / 2f
            val sealW = 30f * scale
            val sealH = 34f * scale
            val sealLeft = padH + brandWidth + 14f * scale
            val sealTop = brandVisualCenterY - sealH / 2f - 1.5f * scale
            val sealRect = RectF(sealLeft, sealTop, sealLeft + sealW, sealTop + sealH)
            val sealBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.argb(232, 182, 54, 46)
                this.style = Paint.Style.FILL
            }
            canvas.drawRoundRect(sealRect, 5f * scale, 5f * scale, sealBgPaint)
            val sealInnerFrame = RectF(
                sealRect.left + 2.2f * scale,
                sealRect.top + 2.2f * scale,
                sealRect.right - 2.2f * scale,
                sealRect.bottom - 2.2f * scale,
            )
            val sealFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.argb(120, 250, 245, 236)
                this.style = Paint.Style.STROKE
                strokeWidth = (1.0f * scale).coerceAtLeast(0.8f)
            }
            canvas.drawRoundRect(sealInnerFrame, 3.2f * scale, 3.2f * scale, sealFramePaint)
            val sealTextPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = AndroidColor.rgb(250, 246, 238)
                textSize = 13.5f * scale
                typeface = harmonyBold
                textAlign = Paint.Align.CENTER
            }
            val stampChars = customStampText.trim().take(4).ifBlank { "云腕" }
            if (stampChars.length <= 2) {
                val sm = sealTextPaint.fontMetrics
                val glyphHalfCenter = -(sm.ascent + sm.descent) / 2f
                val first = stampChars.take(1)
                val second = stampChars.drop(1).take(1)
                if (second.isBlank()) {
                    canvas.drawText(first, sealRect.centerX(), sealRect.centerY() + glyphHalfCenter, sealTextPaint)
                } else {
                    canvas.drawText(first, sealRect.centerX(), sealRect.top + sealH * 0.29f + glyphHalfCenter, sealTextPaint)
                    canvas.drawText(second, sealRect.centerX(), sealRect.top + sealH * 0.72f + glyphHalfCenter, sealTextPaint)
                }
            } else {
                FestivalPosterRenderer.drawOpticallyCenteredSeal(
                    canvas = canvas,
                    sealLeft = sealLeft,
                    brandBaselineY = brandBaselineY,
                    brandMetrics = brandMetrics,
                    scale = scale,
                    sealChars = stampChars,
                    sealBgColor = AndroidColor.argb(232, 182, 54, 46),
                    sealTextColor = AndroidColor.rgb(250, 246, 238),
                    harmonyBold = harmonyBold,
                )
            }
        }

        if (includeQrCode) {
            val qrOuterSize = (if (hasAnyFrame) 106f else 114f) * scale
            val qrPad = 6f * scale
            val qrInnerPx = (qrOuterSize - qrPad * 2f).toInt().coerceAtLeast(256)
            val resolvedFeedbackUrl = songShareUrl?.takeIf { it.isNotBlank() }
                ?: buildPosterFeedbackQrUrl(style, activeFestival, zodiacYear)
            val generatedSongQr = runCatching {
                QrCodeBitmap.encode(resolvedFeedbackUrl, quietZone = 2, targetPx = qrInnerPx * 2)
            }.getOrNull()
            val qrBmp = generatedSongQr ?: feedbackQrBitmap(context)
            if (qrBmp != null) {
                val qrRight = width - padH
                val qrLeft = qrRight - qrOuterSize
                val qrTop = footerTop + (innerFooterHeight - qrOuterSize) / 2f
                val qrCardRect = RectF(qrLeft, qrTop, qrRight, qrTop + qrOuterSize)
                val qrBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.WHITE
                }
                canvas.drawRoundRect(qrCardRect, 14f * scale, 14f * scale, qrBgPaint)
                val qrDst = RectF(
                    qrLeft + qrPad,
                    qrTop + qrPad,
                    qrRight - qrPad,
                    qrTop + qrOuterSize - qrPad,
                )
                val qrPaint = if (generatedSongQr != null) {
                    Paint().apply {
                        isAntiAlias = false
                        isFilterBitmap = false
                        isDither = false
                    }
                } else {
                    Paint(Paint.FILTER_BITMAP_FLAG)
                }
                canvas.drawBitmap(qrBmp, null, qrDst, qrPaint)
                if (generatedSongQr != null && !generatedSongQr.isRecycled) {
                    generatedSongQr.recycle()
                }
            }
        }
    }

    private fun drawBackground(
        canvas: Canvas,
        width: Int,
        height: Int,
        artwork: Bitmap?,
        style: PosterBackgroundStyle,
    ) {
        when (style) {
            PosterBackgroundStyle.BLUR_COVER -> {
                if (artwork != null) {
                    val blurred = fastBlur(artwork, radius = 24)
                    val src = centerCropRect(blurred.width, blurred.height, targetRatio = width.toFloat() / height.toFloat())
                    canvas.drawBitmap(
                        blurred,
                        src,
                        RectF(0f, 0f, width.toFloat(), height.toFloat()),
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG),
                    )
                    // Soft dark readability scrim
                    val scrim = Paint().apply {
                        shader = LinearGradient(
                            0f, 0f, 0f, height.toFloat(),
                            intArrayOf(
                                AndroidColor.argb(115, 10, 10, 16),
                                AndroidColor.argb(145, 10, 10, 16),
                                AndroidColor.argb(180, 8, 8, 12),
                            ),
                            floatArrayOf(0f, 0.55f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrim)
                } else {
                    drawColorGradient(canvas, width, height, AndroidColor.rgb(34, 38, 62), AndroidColor.rgb(16, 16, 24))
                }
            }
            PosterBackgroundStyle.COVER_COLOR -> {
                val (c1, c2) = extractDominantGradientColors(artwork)
                drawColorGradient(canvas, width, height, c1, c2)
            }
            PosterBackgroundStyle.MIDNIGHT -> {
                canvas.drawColor(AndroidColor.rgb(12, 12, 16))
            }
            PosterBackgroundStyle.CREAM_PAPER -> {
                canvas.drawColor(AndroidColor.rgb(245, 241, 232))
            }
            PosterBackgroundStyle.EASTERN_INK -> {
                val paperGrad = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, width * 0.2f, height.toFloat(),
                        intArrayOf(
                            AndroidColor.rgb(247, 242, 232),
                            AndroidColor.rgb(242, 236, 223),
                            AndroidColor.rgb(236, 228, 213),
                        ),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paperGrad)
                // Soft ink-wash mountain mist (upper-right & lower-left)
                val topRightMist = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        width * 0.88f, height * 0.14f, width * 0.68f,
                        intArrayOf(
                            AndroidColor.argb(24, 58, 66, 70),
                            AndroidColor.argb(10, 72, 76, 74),
                            AndroidColor.TRANSPARENT,
                        ),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), topRightMist)
                val bottomLeftMist = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        width * 0.12f, height * 0.86f, width * 0.72f,
                        intArrayOf(
                            AndroidColor.argb(20, 128, 108, 86),
                            AndroidColor.argb(8, 108, 94, 78),
                            AndroidColor.TRANSPARENT,
                        ),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bottomLeftMist)
                // Subtle Xuan-paper horizontal laid lines
                val fiberPaint = Paint().apply {
                    color = AndroidColor.argb(9, 104, 88, 68)
                    strokeWidth = (width / 1080f).coerceAtLeast(1f)
                }
                val stepY = (14f * (width / 1080f)).coerceAtLeast(10f)
                var fy = stepY
                while (fy < height) {
                    canvas.drawLine(0f, fy, width.toFloat(), fy, fiberPaint)
                    fy += stepY
                }
            }
            PosterBackgroundStyle.FESTIVAL -> {
                canvas.drawColor(AndroidColor.rgb(245, 241, 232))
            }
        }
    }

    private fun drawColorGradient(canvas: Canvas, width: Int, height: Int, c1: Int, c2: Int) {
        val linear = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                c1, c2,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), linear)
        val glow = Paint().apply {
            shader = RadialGradient(
                width * 0.25f, height * 0.22f, width * 0.9f,
                AndroidColor.argb(95, AndroidColor.red(c1), AndroidColor.green(c1), AndroidColor.blue(c1)),
                AndroidColor.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)
    }

    internal fun extractDominantGradientColors(artwork: Bitmap?): Pair<Int, Int> {
        if (artwork == null || artwork.isRecycled) return AndroidColor.rgb(66, 46, 86) to AndroidColor.rgb(18, 18, 28)
        val softwareSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && artwork.config == Bitmap.Config.HARDWARE) {
            artwork.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            artwork
        }
        val small = Bitmap.createScaledBitmap(softwareSource, 16, 16, true)
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        try {
            for (y in 0 until small.height) {
                for (x in 0 until small.width) {
                    val px = small.getPixel(x, y)
                    rSum += AndroidColor.red(px)
                    gSum += AndroidColor.green(px)
                    bSum += AndroidColor.blue(px)
                    count++
                }
            }
        } finally {
            if (small !== softwareSource && !small.isRecycled) small.recycle()
            if (softwareSource !== artwork && !softwareSource.isRecycled) softwareSource.recycle()
        }
        val avgR = (rSum / count.coerceAtLeast(1L)).toInt()
        val avgG = (gSum / count.coerceAtLeast(1L)).toInt()
        val avgB = (bSum / count.coerceAtLeast(1L)).toInt()
        val hsv = FloatArray(3)
        AndroidColor.RGBToHSV(avgR, avgG, avgB, hsv)
        hsv[1] = hsv[1].coerceIn(0.32f, 0.72f)
        hsv[2] = hsv[2].coerceIn(0.28f, 0.50f)
        val primary = AndroidColor.HSVToColor(hsv)
        val hsv2 = floatArrayOf((hsv[0] + 28f) % 360f, (hsv[1] * 0.85f).coerceIn(0.25f, 0.65f), (hsv[2] * 0.48f).coerceIn(0.10f, 0.24f))
        val secondary = AndroidColor.HSVToColor(hsv2)
        return primary to secondary
    }

    private fun centerCropRect(srcW: Int, srcH: Int, targetRatio: Float = 1f): Rect {
        val srcRatio = srcW.toFloat() / srcH.toFloat().coerceAtLeast(1f)
        return if (srcRatio > targetRatio) {
            val newW = (srcH * targetRatio).toInt().coerceAtMost(srcW)
            val left = (srcW - newW) / 2
            Rect(left, 0, left + newW, srcH)
        } else {
            val newH = (srcW / targetRatio).toInt().coerceAtMost(srcH)
            val top = (srcH - newH) / 2
            Rect(0, top, srcW, top + newH)
        }
    }

    private fun fastBlur(source: Bitmap, radius: Int): Bitmap {
        val softwareSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        val small = Bitmap.createScaledBitmap(softwareSource, 192, 192, true)
        val w = small.width
        val h = small.height
        val pix = IntArray(w * h)
        small.getPixels(pix, 0, w, 0, 0, w, h)
        if (small !== softwareSource && !small.isRecycled) small.recycle()
        if (softwareSource !== source && !softwareSource.isRecycled) softwareSource.recycle()
        val temp = IntArray(w * h)
        val r = radius.coerceIn(1, 24)
        // 2-pass separable box blur closely approximates Gaussian blur
        repeat(2) {
            for (y in 0 until h) {
                var rAcc = 0
                var gAcc = 0
                var bAcc = 0
                val row = y * w
                for (i in -r..r) {
                    val c = pix[row + i.coerceIn(0, w - 1)]
                    rAcc += AndroidColor.red(c)
                    gAcc += AndroidColor.green(c)
                    bAcc += AndroidColor.blue(c)
                }
                val div = r * 2 + 1
                for (x in 0 until w) {
                    temp[row + x] = AndroidColor.rgb(rAcc / div, gAcc / div, bAcc / div)
                    val outC = pix[row + (x - r).coerceIn(0, w - 1)]
                    val inC = pix[row + (x + r + 1).coerceIn(0, w - 1)]
                    rAcc += AndroidColor.red(inC) - AndroidColor.red(outC)
                    gAcc += AndroidColor.green(inC) - AndroidColor.green(outC)
                    bAcc += AndroidColor.blue(inC) - AndroidColor.blue(outC)
                }
            }
            for (x in 0 until w) {
                var rAcc = 0
                var gAcc = 0
                var bAcc = 0
                for (i in -r..r) {
                    val c = temp[i.coerceIn(0, h - 1) * w + x]
                    rAcc += AndroidColor.red(c)
                    gAcc += AndroidColor.green(c)
                    bAcc += AndroidColor.blue(c)
                }
                val div = r * 2 + 1
                for (y in 0 until h) {
                    pix[y * w + x] = AndroidColor.rgb(rAcc / div, gAcc / div, bAcc / div)
                    val outC = temp[(y - r).coerceIn(0, h - 1) * w + x]
                    val inC = temp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                    rAcc += AndroidColor.red(inC) - AndroidColor.red(outC)
                    gAcc += AndroidColor.green(inC) - AndroidColor.green(outC)
                    bAcc += AndroidColor.blue(inC) - AndroidColor.blue(outC)
                }
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        return out
    }

    suspend fun saveToGallery(context: Context, bitmap: Bitmap, title: String): Boolean = withContext(Dispatchers.IO) {
        val safeName = title.replace(Regex("[^\\w\\u4e00-\\u9fa5-]"), "_").take(24).ifBlank { "lyrics" }
        val fileName = "CloudWrist_${safeName}_${System.currentTimeMillis()}.png"
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CloudWristMusic")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: return@withContext false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "CloudWristMusic")
                dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                true
            }
        }.getOrDefault(false)
    }

    suspend fun sharePoster(context: Context, bitmap: Bitmap, title: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "posters").apply { mkdirs() }
            val file = File(dir, "lyric_poster_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "分享歌词 · $title")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(Intent.createChooser(intent, "分享歌词海报").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            true
        }.getOrDefault(false)
    }
}

@Composable
internal fun LyricSharePosterPage(
    title: String,
    artist: String,
    artwork: Bitmap?,
    lyrics: LyricsResult?,
    positionMs: Long,
    cloudSongId: Long?,
    localTrackUri: String? = null,
    repository: NetEaseDirectRepository? = null,
    externalTrack: ExternalTrack? = null,
    externalRepository: ExternalMusicRepository? = null,
    simplifyTraditional: Boolean = false,
    lyricOffsetMs: Long = 0L,
    initialStyle: PosterBackgroundStyle? = null,
    coverUrl: String = "",
    remotePosterRequest: com.cloudwrist.music.remote.RemotePosterRequest? = null,
    remoteSourceLabel: String = "",
    onRemotePosterConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPhone = LocalIsPhone.current
    val preferWordSynced = LocalUiCustomization.current.preferWordSyncedLyrics
    // Identical parsing pipeline to AppleMusicLyricsPage so poster/motion photo/video text matches 1:1
    val allLines = remember(lyrics, simplifyTraditional, preferWordSynced, title, artist) {
        val raw = lyrics?.let {
            LyricTimeline.parse(it, preferWordSynced = preferWordSynced, songTitle = title, songArtist = artist).ifEmpty {
                LyricTimeline.stripLeadingMetadata(
                    it.text.lines().map(LyricTimeline::plainText).filter(String::isNotBlank).map { text -> LyricLine(-1, text) },
                    songTitle = title,
                    songArtist = artist,
                )
            }
        }.orEmpty().filter { it.text.isNotBlank() }
        if (simplifyTraditional) LyricTimeline.simplifyForDisplay(raw) else raw
    }
    val effectivePosMs = (positionMs + lyricOffsetMs).coerceAtLeast(0L)
    val defaultSelection = remember(allLines, effectivePosMs) {
        if (allLines.isEmpty()) emptySet()
        else {
            val activeIdx = allLines.indexOfLast { it.timeMs <= effectivePosMs }.coerceAtLeast(0)
            val start = (activeIdx - 1).coerceAtLeast(0)
            val end = (start + 3).coerceAtMost(allLines.size)
            (start until end).toSet()
        }
    }
    val posterPrefs = remember(context) {
        context.applicationContext.getSharedPreferences("lyric_poster_prefs", Context.MODE_PRIVATE)
    }
    var selectedIndices by remember(allLines) { mutableStateOf(defaultSelection) }
    val isPhoneDevice = LocalIsPhone.current
    var exportMode by remember(isPhoneDevice) {
        val saved = posterPrefs.getString("export_mode", PosterExportMode.STATIC_IMAGE.name)
        mutableStateOf(
            PosterExportMode.entries.firstOrNull { it.name == saved } ?: PosterExportMode.STATIC_IMAGE,
        )
    }
    var bgStyle by remember(initialStyle) {
        val saved = posterPrefs.getString("bg_style", PosterBackgroundStyle.BLUR_COVER.name)
        val initial = initialStyle ?: PosterBackgroundStyle.entries.firstOrNull { it.name == saved } ?: PosterBackgroundStyle.BLUR_COVER
        mutableStateOf(initial)
    }
    var fontStyle by remember {
        val saved = posterPrefs.getString("font_style", PosterFontStyle.MODERN_SANS.name)
        mutableStateOf(PosterFontStyle.entries.firstOrNull { it.name == saved } ?: PosterFontStyle.MODERN_SANS)
    }
    LaunchedEffect(Unit) {
        FestivalThemeManager.ensureCacheLoaded(context)
        FestivalThemeManager.syncHotUpdate(context, force = false)
    }
    val festivalCatalog by FestivalThemeManager.state.collectAsState()
    val todayCal = remember { Calendar.getInstance() }
    val todayYear = todayCal.get(Calendar.YEAR)
    val todayMonth = todayCal.get(Calendar.MONTH) + 1
    val todayDay = todayCal.get(Calendar.DAY_OF_MONTH)
    val isDevMode = remember(context) { com.cloudwrist.music.data.DeveloperModePrefs.isDeveloperMode(context) }
    val todayActiveFestival = remember(festivalCatalog.themes, todayYear, todayMonth, todayDay) {
        FestivalPosterEngine.resolveActiveFestival(festivalCatalog.themes, todayYear, todayMonth, todayDay)
    }
    val showFestivalStyle = isDevMode || todayActiveFestival != null
    LaunchedEffect(showFestivalStyle) {
        if (!showFestivalStyle && bgStyle == PosterBackgroundStyle.FESTIVAL) {
            bgStyle = PosterBackgroundStyle.BLUR_COVER
        }
    }
    var selectedFestivalId by remember(todayActiveFestival?.id) {
        val savedId = posterPrefs.getString("festival_id", null)
        val initial = todayActiveFestival?.id
            ?: savedId?.takeIf { id -> festivalCatalog.themes.any { it.id == id } }
            ?: festivalCatalog.themes.firstOrNull { it.id == "spring_festival" }?.id
            ?: festivalCatalog.themes.firstOrNull()?.id
            ?: "spring_festival"
        mutableStateOf(initial)
    }
    LaunchedEffect(selectedFestivalId) {
        posterPrefs.edit().putString("festival_id", selectedFestivalId).apply()
    }
    val activeFestivalTheme = remember(festivalCatalog.themes, selectedFestivalId) {
        festivalCatalog.themes.firstOrNull { it.id == selectedFestivalId } ?: festivalCatalog.themes.firstOrNull()
    }
    val activeZodiacYear = remember(activeFestivalTheme, festivalCatalog.yearlyOverrides, todayYear, todayMonth, todayDay) {
        activeFestivalTheme?.let {
            FestivalPosterEngine.resolveDisplayZodiac(it, todayYear, todayMonth, todayDay, festivalCatalog.yearlyOverrides)
        }
    }
    var includeTranslation by remember { mutableStateOf(posterPrefs.getBoolean("include_translation", true)) }
    var includeRomanization by remember { mutableStateOf(posterPrefs.getBoolean("include_romanization", false)) }
    var aspectRatio by remember {
        val saved = posterPrefs.getString("aspect_ratio", PosterAspectRatio.AUTO.name)
        mutableStateOf(PosterAspectRatio.entries.firstOrNull { it.name == saved } ?: PosterAspectRatio.AUTO)
    }
    var includeQr by remember { mutableStateOf(posterPrefs.getBoolean("include_qr", true)) }
    var qrFooterFeedbackHint by remember { mutableStateOf(posterPrefs.getBoolean("qr_footer_feedback_hint", true)) }
    var cardShadow by remember { mutableStateOf(posterPrefs.getBoolean("card_shadow", true)) }
    var commentMode by remember {
        val savedMode = posterPrefs.getString("comment_mode", null)
        val initial = when {
            savedMode != null -> PosterCommentMode.entries.firstOrNull { it.name == savedMode } ?: PosterCommentMode.NONE
            posterPrefs.getBoolean("include_top_comment", false) -> PosterCommentMode.HOT_COMMENT
            else -> PosterCommentMode.NONE
        }
        mutableStateOf(initial)
    }
    var hotComments by remember(cloudSongId, title, artist) { mutableStateOf<List<NetEaseComment>>(emptyList()) }
    var selectedHotIndex by remember(cloudSongId, title, artist) { mutableIntStateOf(0) }
    var hotCommentsLoading by remember(cloudSongId, title, artist) { mutableStateOf(false) }
    var showHotCommentPicker by remember { mutableStateOf(false) }
    var customCommentText by remember { mutableStateOf(posterPrefs.getString("custom_comment_text", "").orEmpty()) }
    var customCommentAuthor by remember { mutableStateOf(posterPrefs.getString("custom_comment_author", "").orEmpty()) }
    var customStampText by remember { mutableStateOf(posterPrefs.getString("custom_stamp_text", "").orEmpty()) }
    var pendingRemoteAutoSave by remember { mutableStateOf(false) }
    var pendingAckRequestId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(remotePosterRequest?.requestId, allLines.size) {
        val req = remotePosterRequest ?: return@LaunchedEffect
        PosterBackgroundStyle.entries.firstOrNull { it.name == req.bgStyle }?.let { style ->
            if (style != PosterBackgroundStyle.FESTIVAL || showFestivalStyle) {
                bgStyle = style
            }
        }
        if (req.festivalId.isNotBlank() && festivalCatalog.themes.any { it.id == req.festivalId }) {
            selectedFestivalId = req.festivalId
        }
        PosterFontStyle.entries.firstOrNull { it.name == req.fontStyle }?.let { fontStyle = it }
        PosterAspectRatio.entries.firstOrNull { it.name == req.aspectRatio }?.let { aspectRatio = it }
        if (isPhoneDevice) {
            PosterExportMode.entries.firstOrNull { it.name == req.exportMode }?.let { exportMode = it }
        }
        includeTranslation = req.includeTranslation
        includeRomanization = req.includeRomanization
        includeQr = req.includeQr
        cardShadow = req.cardShadow
        if (req.customStampText.isNotBlank()) {
            customStampText = req.customStampText
        }
        pendingAckRequestId = req.requestId
        if (allLines.isNotEmpty() && req.selectedLineTexts.isNotEmpty()) {
            val matched = linkedSetOf<Int>()
            val used = mutableSetOf<Int>()
            req.selectedLineTexts.forEachIndexed { idx, rawText ->
                val normTarget = rawText.trim().lowercase()
                val targetTime = req.selectedLineTimesMs.getOrNull(idx) ?: -1L
                var foundIdx = allLines.indexOfFirst { line ->
                    line.text.trim().equals(rawText.trim(), ignoreCase = true)
                }.takeIf { it >= 0 && it !in used }
                if (foundIdx == null) {
                    foundIdx = allLines.indices.firstOrNull { i ->
                        i !in used && allLines[i].text.trim().lowercase().contains(normTarget)
                    }
                }
                if (foundIdx == null && targetTime >= 0L) {
                    foundIdx = allLines.indices
                        .filter { it !in used && allLines[it].timeMs >= 0L }
                        .minByOrNull { kotlin.math.abs(allLines[it].timeMs - targetTime) }
                        ?.takeIf { kotlin.math.abs(allLines[it].timeMs - targetTime) <= 1_800L }
                }
                if (foundIdx != null) {
                    matched.add(foundIdx)
                    used.add(foundIdx)
                }
            }
            if (matched.isNotEmpty()) {
                selectedIndices = matched
            }
        }
        onRemotePosterConsumed()
        if (isPhoneDevice && req.autoSave) {
            kotlinx.coroutines.delay(350)
            pendingRemoteAutoSave = true
        }
    }

    LaunchedEffect(
        exportMode, bgStyle, fontStyle,
        activeFestivalTheme,
        activeZodiacYear,
        includeTranslation, includeRomanization, aspectRatio, includeQr, qrFooterFeedbackHint,
        cardShadow, commentMode, customCommentText, customCommentAuthor, customStampText,
    ) {
        posterPrefs.edit()
            .putString("custom_stamp_text", customStampText)
            .putString("export_mode", exportMode.name)
            .putString("bg_style", bgStyle.name)
            .putString("font_style", fontStyle.name)
            .putBoolean("include_translation", includeTranslation)
            .putBoolean("include_romanization", includeRomanization)
            .putString("aspect_ratio", aspectRatio.name)
            .putBoolean("include_qr", includeQr)
            .putBoolean("qr_footer_feedback_hint", qrFooterFeedbackHint)
            .putBoolean("card_shadow", cardShadow)
            .putString("comment_mode", commentMode.name)
            .putBoolean("include_top_comment", commentMode == PosterCommentMode.HOT_COMMENT)
            .putString("custom_comment_text", customCommentText)
            .putString("custom_comment_author", customCommentAuthor)
            .apply()
    }

    LaunchedEffect(commentMode, cloudSongId, title, artist) {
        if (commentMode != PosterCommentMode.HOT_COMMENT) return@LaunchedEffect
        if (hotComments.isNotEmpty()) return@LaunchedEffect
        hotCommentsLoading = true
        val resolvedId = cloudSongId?.takeIf { it > 0L } ?: withContext(Dispatchers.IO) {
            val q = listOf(title.trim(), artist.trim()).filter { it.isNotBlank() && it != "未知音乐人" }.joinToString(" ")
            if (q.isBlank()) 0L else repository?.searchTracks(q, limit = 3).orEmpty().firstOrNull()?.id ?: 0L
        }
        if (resolvedId > 0L) {
            val list = runCatching { repository?.fetchSongComments(resolvedId, limit = 15).orEmpty() }.getOrDefault(emptyList())
            val sorted = list.sortedByDescending { it.isHot }
            hotComments = sorted
            selectedHotIndex = 0
        }
        hotCommentsLoading = false
    }

    val activeQuote: PosterQuote? = remember(commentMode, hotComments, selectedHotIndex, customCommentText, customCommentAuthor) {
        when (commentMode) {
            PosterCommentMode.NONE -> null
            PosterCommentMode.HOT_COMMENT -> {
                val chosen = hotComments.getOrNull(selectedHotIndex) ?: hotComments.firstOrNull()
                chosen?.let {
                    PosterQuote(
                        content = it.content,
                        attribution = "—— 网易云热评 · @${it.userName}",
                    )
                }
            }
            PosterCommentMode.CUSTOM -> {
                val clean = sanitizePosterQuoteBody(customCommentText)
                if (clean.isEmpty()) null
                else {
                    val author = customCommentAuthor.trim()
                    PosterQuote(
                        content = clean,
                        attribution = if (author.isNotEmpty()) "—— @$author" else "—— 我的乐评",
                    )
                }
            }
        }
    }
    var saving by remember { mutableStateOf(false) }
    var progressLabel by remember { mutableStateOf("") }
    var progressFraction by remember { mutableFloatStateOf(0f) }

    val clipWindow = remember(allLines, selectedIndices) {
        LyricMotionPosterEncoder.computeClipWindow(allLines, selectedIndices)
    }

    val selectedLines = remember(allLines, selectedIndices) {
        selectedIndices.sorted().mapNotNull { allLines.getOrNull(it) }
    }
    val songShareUrl = remember(bgStyle, activeFestivalTheme?.id, activeFestivalTheme?.includeZodiacBadge, activeZodiacYear?.lunarYear) {
        buildPosterFeedbackQrUrl(bgStyle, activeFestivalTheme, activeZodiacYear)
    }

    val previewBitmap by produceState<Bitmap?>(
        initialValue = null,
        keys = arrayOf(
            title, artist, artwork, selectedLines, bgStyle,
            selectedFestivalId, activeFestivalTheme, activeZodiacYear,
            includeTranslation, includeRomanization, aspectRatio, includeQr,
            qrFooterFeedbackHint, cardShadow, songShareUrl, activeQuote, fontStyle, customStampText,
        ),
    ) {
        value = withContext(Dispatchers.Default) {
            LyricSharePosterRenderer.render(
                context = context,
                title = title,
                artist = artist,
                artwork = artwork,
                lines = selectedLines,
                style = bgStyle,

                festivalTheme = activeFestivalTheme,

                zodiacYear = activeZodiacYear,
                includeTranslation = includeTranslation,
                includeRomanization = includeRomanization,
                aspectRatio = aspectRatio,
                includeQrCode = includeQr,
                cardShadow = cardShadow,
                songShareUrl = songShareUrl,
                targetWidth = 1080,
                posterQuote = activeQuote,
                qrFooterFeedbackHint = qrFooterFeedbackHint,
                fontStyle = fontStyle,
                customStampText = customStampText,
            )
        }
    }

    val runExport: (shareInsteadOfSave: Boolean) -> Unit = { shareInsteadOfSave ->
        if (!saving) {
            saving = true
            progressLabel = ""
            progressFraction = 0f
            scope.launch {
                try {
                    when (exportMode) {
                        PosterExportMode.STATIC_IMAGE -> {
                            progressLabel = "正在渲染 2K 超清歌词海报…"
                            progressFraction = 0.5f
                            val hdBmp = withContext(Dispatchers.Default) {
                                fun renderAt(w: Int): Bitmap? = runCatching {
                                    LyricSharePosterRenderer.render(
                                        context = context,
                                        title = title,
                                        artist = artist,
                                        artwork = artwork,
                                        lines = selectedLines,
                                        style = bgStyle,
                                        fontStyle = fontStyle,
                                        festivalTheme = activeFestivalTheme,
                                        zodiacYear = activeZodiacYear,
                                        includeTranslation = includeTranslation,
                                        includeRomanization = includeRomanization,
                                        aspectRatio = aspectRatio,
                                        includeQrCode = includeQr,
                                        cardShadow = cardShadow,
                                        songShareUrl = songShareUrl,
                                        targetWidth = w,
                                        posterQuote = activeQuote,
                                        qrFooterFeedbackHint = qrFooterFeedbackHint,
                                        customStampText = customStampText,
                                    )
                                }.getOrNull()
                                renderAt(2160) ?: renderAt(1440)
                            } ?: previewBitmap
                            if (hdBmp != null) {
                                try {
                                    if (shareInsteadOfSave) {
                                        val ok = LyricSharePosterRenderer.sharePoster(context, hdBmp, title)
                                        if (!ok) Toast.makeText(context, "拉起分享失败", Toast.LENGTH_SHORT).show()
                                    } else {
                                        val ok = LyricSharePosterRenderer.saveToGallery(context, hdBmp, title)
                                        Toast.makeText(
                                            context,
                                            if (ok) "已保存超清歌词海报到相册" else "保存失败，请检查存储权限",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        val ackId = pendingAckRequestId
                                        if (ackId != null) {
                                            pendingAckRequestId = null
                                            val dialB64 = if (ok && aspectRatio == PosterAspectRatio.WATCH_DIAL) {
                                                withContext(Dispatchers.Default) {
                                                    runCatching {
                                                        val scaled = Bitmap.createScaledBitmap(hdBmp, 720, 720, true)
                                                        val baos = java.io.ByteArrayOutputStream()
                                                        scaled.compress(Bitmap.CompressFormat.JPEG, 86, baos)
                                                        if (scaled !== hdBmp) scaled.recycle()
                                                        android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
                                                    }.getOrDefault("")
                                                }
                                            } else ""
                                            com.cloudwrist.music.remote.PlaybackHandoffManager.sendRemotePosterAckToWatch(
                                                com.cloudwrist.music.remote.RemotePosterAck(
                                                    requestId = ackId,
                                                    success = ok,
                                                    modeLabel = exportMode.label,
                                                    sourceLabel = remoteSourceLabel,
                                                    message = if (ok) "手机已完成静态海报制作并保存到相册" else "手机保存静态海报失败",
                                                    title = title,
                                                    watchDialImageBase64 = dialB64,
                                                ),
                                            )
                                        }
                                    }
                                } finally {
                                    if (hdBmp !== previewBitmap) hdBmp.recycle()
                                }
                            } else {
                                val ackId = pendingAckRequestId
                                if (ackId != null) {
                                    pendingAckRequestId = null
                                    com.cloudwrist.music.remote.PlaybackHandoffManager.sendRemotePosterAckToWatch(
                                        com.cloudwrist.music.remote.RemotePosterAck(
                                            requestId = ackId,
                                            success = false,
                                            modeLabel = exportMode.label,
                                            sourceLabel = remoteSourceLabel,
                                            message = "手机渲染静态海报失败",
                                            title = title,
                                        ),
                                    )
                                }
                            }
                        }
                        PosterExportMode.MOTION_PHOTO, PosterExportMode.MOTION_VIDEO -> {
                            val wantMotionPhoto = exportMode == PosterExportMode.MOTION_PHOTO
                            val result = LyricMotionPosterEncoder.generate(
                                context = context,
                                title = title,
                                artist = artist,
                                artwork = artwork,
                                allLines = allLines,
                                selectedIndices = selectedIndices,
                                style = bgStyle,
                                fontStyle = fontStyle,
                                festivalTheme = activeFestivalTheme,
                                zodiacYear = activeZodiacYear,
                                includeTranslation = includeTranslation,
                                includeRomanization = includeRomanization,
                                aspectRatio = aspectRatio,
                                includeQrCode = includeQr,
                                qrFooterFeedbackHint = qrFooterFeedbackHint,
                                posterQuote = activeQuote,
                                customStampText = customStampText,
                                cardShadow = cardShadow,
                                songShareUrl = songShareUrl,
                                localTrackUri = localTrackUri,
                                cloudSongId = cloudSongId,
                                repository = repository,
                                externalTrack = externalTrack,
                                externalRepository = externalRepository,
                                lyricOffsetMs = lyricOffsetMs,
                                packageAsMotionPhoto = wantMotionPhoto,
                                onProgress = { stage, frac ->
                                    progressLabel = stage
                                    progressFraction = frac
                                },
                            )
                            val ackId = pendingAckRequestId
                            if (ackId != null) pendingAckRequestId = null
                            if (result == null) {
                                Toast.makeText(context, "生成动态海报失败，请稍后重试", Toast.LENGTH_SHORT).show()
                                if (ackId != null) {
                                    com.cloudwrist.music.remote.PlaybackHandoffManager.sendRemotePosterAckToWatch(
                                        com.cloudwrist.music.remote.RemotePosterAck(
                                            requestId = ackId,
                                            success = false,
                                            modeLabel = exportMode.label,
                                            sourceLabel = remoteSourceLabel,
                                            message = "手机生成${exportMode.label}失败",
                                            title = title,
                                        ),
                                    )
                                }
                            } else if (wantMotionPhoto && result.motionPhotoFile != null) {
                                if (shareInsteadOfSave) {
                                    val ok = LyricMotionPosterEncoder.shareFile(
                                        context, result.motionPhotoFile, "image/jpeg", title, "分享动态实况图"
                                    )
                                    if (!ok) Toast.makeText(context, "拉起分享失败", Toast.LENGTH_SHORT).show()
                                } else {
                                    val ok = LyricMotionPosterEncoder.saveMotionPhotoToGallery(context, result.motionPhotoFile, title)
                                    val audioTip = if (result.hasAudio) "（含原声音乐）" else "（无原声音轨）"
                                    Toast.makeText(
                                        context,
                                        if (ok) "已保存实况图到相机相册$audioTip，发微信请选原图并开启实况" else "保存失败，请检查存储权限",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                    if (ackId != null) {
                                        com.cloudwrist.music.remote.PlaybackHandoffManager.sendRemotePosterAckToWatch(
                                            com.cloudwrist.music.remote.RemotePosterAck(
                                                requestId = ackId,
                                                success = ok,
                                                modeLabel = exportMode.label,
                                                sourceLabel = remoteSourceLabel,
                                                message = if (ok) "手机已完成动态实况制作$audioTip" else "手机保存动态实况失败",
                                                title = title,
                                            ),
                                        )
                                    }
                                }
                            } else {
                                if (shareInsteadOfSave) {
                                    val ok = LyricMotionPosterEncoder.shareFile(
                                        context, result.mp4File, "video/mp4", title, "分享动态歌词视频"
                                    )
                                    if (!ok) Toast.makeText(context, "拉起分享失败", Toast.LENGTH_SHORT).show()
                                } else {
                                    val ok = LyricMotionPosterEncoder.saveMotionVideoToGallery(context, result.mp4File, title)
                                    val audioTip = if (result.hasAudio) "（含原声音乐）" else "（无原声音轨）"
                                    Toast.makeText(
                                        context,
                                        if (ok) "已保存动态歌词视频到相册$audioTip" else "保存失败，请检查存储权限",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    if (ackId != null) {
                                        com.cloudwrist.music.remote.PlaybackHandoffManager.sendRemotePosterAckToWatch(
                                            com.cloudwrist.music.remote.RemotePosterAck(
                                                requestId = ackId,
                                                success = ok,
                                                modeLabel = exportMode.label,
                                                sourceLabel = remoteSourceLabel,
                                                message = if (ok) "手机已完成动态视频制作$audioTip" else "手机保存动态视频失败",
                                                title = title,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    saving = false
                    progressLabel = ""
                    progressFraction = 0f
                }
            }
        }
    }

    LaunchedEffect(pendingRemoteAutoSave) {
        if (pendingRemoteAutoSave && isPhoneDevice && !saving) {
            pendingRemoteAutoSave = false
            runExport(false)
        }
    }

    WatchList(compact = !isPhone) { spec ->
        item { WatchPageHeader("歌词海报", SurfaceTransformation(spec)) }

        // Live poster preview
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBitmap
                val imageBmp = remember(bmp) { bmp?.asImageBitmap() }
                if (bmp != null && imageBmp != null) {
                    Image(
                        bitmap = imageBmp,
                        contentDescription = "歌词海报预览",
                        contentScale = ContentScale.Fit,
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                        modifier = Modifier
                            .fillMaxWidth(if (isPhone) 0.78f else 0.86f)
                            .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f))
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        }

        // Export mode selector: synced across Phone and Watch (Watch delegates Motion Photo / Motion Video directly to Phone)
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, start = if (isPhoneDevice) 0.dp else 4.dp, end = if (isPhoneDevice) 0.dp else 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                PosterExportMode.entries.forEach { mode ->
                    val active = mode == exportMode
                    Box(
                        Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                            )
                            .clickable(enabled = !saving) { exportMode = mode }
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            mode.label,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (exportMode != PosterExportMode.STATIC_IMAGE) {
            item {
                val secs = String.format(java.util.Locale.US, "%.1f", clipWindow.durationMs / 1000f)
                val modeDesc = if (!isPhoneDevice) {
                    "由手机直接制作并保存，无需手机二次确认"
                } else if (exportMode == PosterExportMode.MOTION_PHOTO) {
                    "封面同静态图 · 相册播放亮起歌词+音乐"
                } else {
                    "MP4 动态歌词卡片 · 适合直接发微信/短视频"
                }
                val wordTag = if (clipWindow.hasWordSynced) "逐字动画" else "逐行亮起"
                Text(
                    "$wordTag · 约 ${secs}s · $modeDesc",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
            }
        }

        if (saving && progressLabel.isNotEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "$progressLabel ${(progressFraction * 100).toInt()}%",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }



        // Save & Share actions
        if (isPhone) {
            item {
                val saveText = when {
                    saving -> "生成中…"
                    exportMode == PosterExportMode.MOTION_PHOTO -> "保存实况图"
                    exportMode == PosterExportMode.MOTION_VIDEO -> "保存视频"
                    else -> "保存图片"
                }
                val shareText = when (exportMode) {
                    PosterExportMode.MOTION_PHOTO -> "分享实况图"
                    PosterExportMode.MOTION_VIDEO -> "分享视频"
                    PosterExportMode.STATIC_IMAGE -> "分享图片"
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { runExport(false) },
                        enabled = !saving,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(saveText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = { runExport(true) },
                        enabled = !saving,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(shareText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                val phonePeers by com.cloudwrist.music.remote.PlaybackHandoffManager.peers.collectAsState()
                val watchPeer = phonePeers.firstOrNull { !it.isPhone }
                if (aspectRatio == PosterAspectRatio.WATCH_DIAL && exportMode == PosterExportMode.STATIC_IMAGE && watchPeer != null) {
                    var sendingDialToWatch by remember { mutableStateOf(false) }
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = {
                            if (sendingDialToWatch || saving) return@FilledTonalButton
                            sendingDialToWatch = true
                            scope.launch {
                                try {
                                    val dialB64 = withContext(Dispatchers.Default) {
                                        val bmp = LyricSharePosterRenderer.render(
                                            context = context,
                                            title = title,
                                            artist = artist,
                                            artwork = artwork,
                                            lines = selectedLines,
                                            style = bgStyle,
                                            fontStyle = fontStyle,
                                            festivalTheme = activeFestivalTheme,
                                            zodiacYear = activeZodiacYear,
                                            includeTranslation = includeTranslation,
                                            includeRomanization = includeRomanization,
                                            aspectRatio = PosterAspectRatio.WATCH_DIAL,
                                            includeQrCode = includeQr,
                                            cardShadow = cardShadow,
                                            songShareUrl = songShareUrl,
                                            targetWidth = 720,
                                            posterQuote = activeQuote,
                                            qrFooterFeedbackHint = qrFooterFeedbackHint,
                                            customStampText = customStampText,
                                        )
                                        try {
                                            val baos = java.io.ByteArrayOutputStream()
                                            bmp.compress(Bitmap.CompressFormat.JPEG, 86, baos)
                                            android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
                                        } finally {
                                            bmp.recycle()
                                        }
                                    }
                                    val sent = com.cloudwrist.music.remote.PlaybackHandoffManager.sendRemotePosterAckToWatch(
                                        com.cloudwrist.music.remote.RemotePosterAck(
                                            requestId = java.util.UUID.randomUUID().toString(),
                                            success = true,
                                            modeLabel = "1:1 表盘海报",
                                            sourceLabel = "手机直传",
                                            message = "已收到手机回传的 1:1 表盘海报",
                                            title = title,
                                            watchDialImageBase64 = dialB64,
                                        ),
                                    )
                                    Toast.makeText(
                                        context,
                                        if (sent) "已回传 1:1 表盘海报到 ${watchPeer.deviceName} 相册" else "回传失败，请确认手表与手机在同一 Wi-Fi",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } finally {
                                    sendingDialToWatch = false
                                }
                            }
                        },
                        enabled = !sendingDialToWatch && !saving,
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = RoundedCornerShape(21.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    ) {
                        Icon(Icons.Rounded.Watch, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (sendingDialToWatch) "正在回传到手表相册…" else "一键回传 1:1 表盘海报到手表相册",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        } else {
            if (exportMode == PosterExportMode.STATIC_IMAGE) {
                item {
                    MenuRow(
                        icon = Icons.Rounded.Download,
                        title = if (saving) "正在生成…" else "保存静态图",
                        subtitle = "保存到手表相册",
                        click = { runExport(false) },
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            item {
                var sendingRemote by remember { mutableStateOf(false) }
                val peers by com.cloudwrist.music.remote.PlaybackHandoffManager.peers.collectAsState()
                val hasPhonePeer = peers.any { it.isPhone }
                val isMotionOrVideo = exportMode != PosterExportMode.STATIC_IMAGE
                MenuRow(
                    icon = Icons.Rounded.PhoneAndroid,
                    title = when {
                        sendingRemote -> "正在发送至手机…"
                        isMotionOrVideo -> "手机制作${exportMode.label}"
                        else -> "远控手机制作"
                    },
                    subtitle = when {
                        isMotionOrVideo && hasPhonePeer -> "已连接手机 · 免确认直接制作保存"
                        isMotionOrVideo -> "自动唤起手机免确认制作${exportMode.label}"
                        hasPhonePeer -> "已发现手机 · 免确认自动制作"
                        else -> "自动打开手机云腕音乐免确认制作"
                    },
                    click = {
                        if (sendingRemote) return@MenuRow
                        sendingRemote = true
                        scope.launch {
                            try {
                                val picked = selectedIndices.sorted().mapNotNull { allLines.getOrNull(it) }
                                val req = com.cloudwrist.music.remote.RemotePosterRequest(
                                    title = title,
                                    artist = artist,
                                    cloudSongId = cloudSongId ?: 0L,
                                    coverUrl = coverUrl,
                                    positionMs = effectivePosMs,
                                    selectedLineTexts = picked.map { it.text }.take(MAX_POSTER_LYRIC_LINES),
                                    selectedLineTimesMs = picked.map { it.timeMs }.take(MAX_POSTER_LYRIC_LINES),
                                    bgStyle = bgStyle.name,
                                    festivalId = selectedFestivalId,
                                    fontStyle = fontStyle.name,
                                    aspectRatio = aspectRatio.name,
                                    exportMode = exportMode.name,
                                    includeTranslation = includeTranslation,
                                    includeRomanization = includeRomanization,
                                    includeQr = includeQr,
                                    cardShadow = cardShadow,
                                    autoSave = true,
                                    customStampText = customStampText,
                                )
                                val res = com.cloudwrist.music.remote.PlaybackHandoffManager.sendRemotePosterToPhone(context, req)
                                val modeName = exportMode.label
                                val tip = when {
                                    res.lanSent -> "已发送至手机，正在免确认自动制作$modeName"
                                    res.wearIntentSent -> "已唤起手机云腕音乐，自动制作${modeName}中"
                                    else -> "未检测到同 Wi-Fi 手机，请确保手机已开启云腕音乐"
                                }
                                Toast.makeText(context, tip, Toast.LENGTH_LONG).show()
                            } finally {
                                sendingRemote = false
                            }
                        }
                    },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }

        // Background style selector (clean 2x2 on Watch, 4-up with safe padding on Phone)
        item {
            Text(
                "海报背景风格",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
            )
        }
        item {
            val visibleBgStyles = remember(showFestivalStyle) {
                PosterBackgroundStyle.entries.filter { it != PosterBackgroundStyle.FESTIVAL || showFestivalStyle }
            }
            val styleRows = if (isPhoneDevice) {
                visibleBgStyles.chunked(3)
            } else {
                visibleBgStyles.chunked(2)
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = if (isPhoneDevice) 0.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                styleRows.forEach { rowStyles ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowStyles.forEach { st ->
                            val active = st == bgStyle
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainer,
                                    )
                                    .clickable { bgStyle = st }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    st.label,
                                    fontSize = if (isPhoneDevice) 11.sp else 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (!isPhoneDevice) {
                    Text(
                        "海报字体",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 1.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosterFontStyle.entries.forEach { fs ->
                            val isSel = fs == fontStyle
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isSel) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    )
                                    .clickable { fontStyle = fs }
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    fs.shortLabel,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) MaterialTheme.colorScheme.onSecondaryContainer else Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "字体",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.65f),
                        )
                        PosterFontStyle.entries.forEach { fs ->
                            val isSel = fs == fontStyle
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(
                                        if (isSel) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    )
                                    .clickable { fontStyle = fs }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    fs.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) MaterialTheme.colorScheme.onSecondaryContainer else Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (bgStyle == PosterBackgroundStyle.FESTIVAL) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val visibleFestivals = if (isDevMode) {
                            festivalCatalog.themes
                        } else {
                            listOfNotNull(todayActiveFestival)
                        }
                        visibleFestivals.forEach { ft ->
                            val isSel = ft.id == selectedFestivalId
                            val isToday = ft.id == todayActiveFestival?.id
                            Box(
                                Modifier
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(
                                        if (isSel) MaterialTheme.colorScheme.tertiaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    )
                                    .clickable { selectedFestivalId = ft.id }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (isToday) "${ft.shortLabel}·今日" else ft.shortLabel,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) MaterialTheme.colorScheme.onTertiaryContainer else Color.White,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val zodiacLabel = activeZodiacYear?.let { "${it.stemBranch}${it.animal}年 · ${it.auspiciousPhrase}" }.orEmpty()
                        Text(
                            text = if (activeFestivalTheme?.includeZodiacBadge == true && zodiacLabel.isNotBlank()) {
                                "${activeFestivalTheme.name} · $zodiacLabel"
                            } else {
                                activeFestivalTheme?.name ?: "节日限定"
                            },
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable(enabled = !festivalCatalog.syncing) {
                                    scope.launch {
                                        val msg = FestivalThemeManager.syncHotUpdate(context, force = true)
                                        if (msg.isNotBlank()) {
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                if (festivalCatalog.syncing) "更新中…" else if (isDevMode) "开发热更 ${festivalCatalog.bundleVersion}" else "热更新",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (isPhoneDevice && (bgStyle == PosterBackgroundStyle.FESTIVAL || bgStyle == PosterBackgroundStyle.EASTERN_INK)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "印章落款",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                        androidx.compose.foundation.text.BasicTextField(
                            value = customStampText,
                            onValueChange = { raw -> customStampText = raw.replace("\n", "").take(6) },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                                    if (customStampText.isEmpty()) {
                                        Text(
                                            "留空默认节气/节日印章（可填 2–6 字）",
                                            fontSize = 11.sp,
                                            color = Color.White.copy(alpha = 0.38f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        if (customStampText.isNotEmpty()) {
                            Text(
                                "恢复默认",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { customStampText = "" }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        // Aspect ratio preset selector (Auto / 3:4 / 9:16)
        item {
            Text(
                "海报比例",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
            )
        }
        item {
            val ratioRows = if (isPhoneDevice) {
                listOf(PosterAspectRatio.entries)
            } else {
                PosterAspectRatio.entries.chunked(2)
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = if (isPhoneDevice) 0.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ratioRows.forEach { rowRatios ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowRatios.forEach { ratio ->
                            val active = ratio == aspectRatio
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainer,
                                    )
                                    .clickable { aspectRatio = ratio }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    ratio.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Text(
                    aspectRatio.description,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
        }

        // Optional toggles (translation, romanization, QR code, solid-bg shadow)
        item {
            ToggleRow(
                title = "包含歌词翻译",
                subtitle = "有双语翻译时同步显示",
                checked = includeTranslation,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = { includeTranslation = !includeTranslation },
            )
        }
        item {
            ToggleRow(
                title = "包含歌词音译",
                subtitle = "有罗马音/音译时同步显示",
                checked = includeRomanization,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = { includeRomanization = !includeRomanization },
            )
        }
        item {
            ToggleRow(
                title = "显示反馈二维码",
                subtitle = if (qrFooterFeedbackHint) "左下角：扫码进入反馈页" else "左下角：CloudWrist Music • Lyrics Card",
                checked = includeQr,
                modifier = Modifier.transformedHeight(this, spec),
                transformation = SurfaceTransformation(spec),
                click = { includeQr = !includeQr },
            )
        }
        if (includeQr) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val options = listOf(
                        false to "Lyrics Card",
                        true to "扫码反馈提示",
                    )
                    options.forEach { (useFeedback, label) ->
                        val active = qrFooterFeedbackHint == useFeedback
                        Box(
                            Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer,
                                )
                                .clickable { qrFooterFeedbackHint = useFeedback },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "海报乐评引用",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 4.dp),
                )
                val modes = PosterCommentMode.entries
                val rows = if (isPhone) listOf(modes) else modes.chunked(2)
                rows.forEach { rowModes ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowModes.forEach { mode ->
                            val active = commentMode == mode
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(17.dp))
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainer,
                                    )
                                    .clickable { commentMode = mode },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    mode.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (commentMode == PosterCommentMode.HOT_COMMENT) {
            item {
                when {
                    hotCommentsLoading -> {
                        Text(
                            "正在获取云村热评…",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                    hotComments.isEmpty() -> {
                        Text(
                            "暂未获取到本曲热评，可切换为「自己写」",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                    else -> {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .clickable {
                                            selectedHotIndex = (selectedHotIndex + 1) % hotComments.size
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "换一条 (${selectedHotIndex + 1}/${hotComments.size})",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                    )
                                }
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (showHotCommentPicker) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainer,
                                        )
                                        .clickable { showHotCommentPicker = !showHotCommentPicker },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        if (showHotCommentPicker) "收起列表" else "自选热评",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (showHotCommentPicker) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                        maxLines = 1,
                                    )
                                }
                            }
                            if (showHotCommentPicker) {
                                hotComments.forEachIndexed { idx, c ->
                                    val chosen = idx == selectedHotIndex
                                    val previewBody = sanitizePosterQuoteBody(c.content)
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                if (chosen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                                else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
                                            )
                                            .clickable {
                                                selectedHotIndex = idx
                                                showHotCommentPicker = false
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            "“$previewBody”",
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            color = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "@${c.userName} · ${c.likedCount} 赞",
                                            fontSize = 10.sp,
                                            color = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (commentMode == PosterCommentMode.CUSTOM) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("写下你的乐评", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.28f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        if (customCommentText.isEmpty()) {
                            Text(
                                "输入想展示在海报上的评论内容…",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.42f),
                            )
                        }
                        BasicTextField(
                            value = customCommentText,
                            onValueChange = { if (it.length <= 160) customCommentText = it },
                            textStyle = TextStyle(color = Color.White, fontSize = 12.sp, lineHeight = 17.sp),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.28f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        if (customCommentAuthor.isEmpty()) {
                            Text(
                                "署名（选填，留空显示「我的乐评」）",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.42f),
                            )
                        }
                        BasicTextField(
                            value = customCommentAuthor,
                            onValueChange = { if (it.length <= 24) customCommentAuthor = it },
                            textStyle = TextStyle(color = Color.White, fontSize = 11.sp),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        if (bgStyle.supportsCardShadow) {
            item {
                ToggleRow(
                    title = "卡片柔和阴影",
                    subtitle = "仅纯色背景启用",
                    checked = cardShadow,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    click = { cardShadow = !cardShadow },
                )
            }
        }

        // Lyric line selection (up to 6 lines)
        if (allLines.isNotEmpty()) {
            item {
                Text(
                    "点选歌词句（已选 ${selectedIndices.size}/$MAX_POSTER_LYRIC_LINES）",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                )
            }
            itemsIndexed(allLines, key = { idx, l -> "poster_${l.timeMs}_$idx" }) { idx, line ->
                val checked = idx in selectedIndices
                SurfaceButton(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    selected = checked,
                    click = {
                        selectedIndices = if (checked) {
                            if (selectedIndices.size > 1) selectedIndices - idx else selectedIndices
                        } else {
                            if (selectedIndices.size < MAX_POSTER_LYRIC_LINES) selectedIndices + idx else selectedIndices
                        }
                    },
                    transformation = SurfaceTransformation(spec),
                ) {
                    Icon(
                        if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        null,
                        Modifier.size(16.dp),
                        tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        line.text,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (checked) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
