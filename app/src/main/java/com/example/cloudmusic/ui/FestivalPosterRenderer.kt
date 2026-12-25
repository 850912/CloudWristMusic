package com.cloudwrist.music.ui

import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.cloudwrist.music.data.FestivalThemeSpec
import com.cloudwrist.music.data.ZodiacYearTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lyric-aware, gallery-grade Eastern minimalist & crisp fine-line sketch (素描/白描) renderer
 * for Festival Limited lyric posters.
 *
 * Key composition rules:
 * 1. Lyric-aware safe zones: all hero festival artwork is composed in the upper perimeter
 *    and the dedicated lower showcase band BELOW `lyricsBottomY` and ABOVE `footerTopY`,
 *    plus slim side frame margins — never covered by lyrics and never obstructing lyric legibility.
 * 2. Crisp single-pass vector ink/etching strokes (zero double-vision blur).
 * 3. Rich, culturally authentic festive motifs for major holidays (Spring Festival red lanterns,
 *    paper-cut "福" diamond medallion, gnarled plum branch, Chinese knot, auspicious clouds,
 *    Chuxi palace eaves + starburst fireworks, Mid-Autumn moon + jade rabbit + osmanthus,
 *    Christmas pine garland + holly berries + crystalline snowflakes, etc.).
 */
internal object FestivalPosterRenderer {

    fun parseColorSafe(hex: String, fallback: Int): Int =
        runCatching { AndroidColor.parseColor(hex) }.getOrDefault(fallback)

    private fun withAlpha(color: Int, alpha: Int): Int =
        AndroidColor.argb(alpha.coerceIn(0, 255), AndroidColor.red(color), AndroidColor.green(color), AndroidColor.blue(color))

    private fun sketchStroke(color: Int, widthPx: Float, alpha: Int): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = withAlpha(color, alpha)
            this.style = Paint.Style.STROKE
            this.strokeWidth = widthPx.coerceAtLeast(1.0f)
            this.strokeCap = Paint.Cap.ROUND
            this.strokeJoin = Paint.Join.ROUND
        }

    private fun drawSketchPath(canvas: Canvas, path: Path, color: Int, widthPx: Float, alpha: Int, scale: Float) {
        val sharpAlpha = (alpha * 1.32f).toInt().coerceIn(0, 240)
        val sharpWidth = (widthPx * 1.05f).coerceAtLeast(1.1f)
        canvas.drawPath(path, sketchStroke(color, sharpWidth, sharpAlpha))
    }

    fun drawFestivalBackground(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        theme: FestivalThemeSpec,
        lyricsTopY: Float = height * 0.24f,
        lyricsBottomY: Float = height * 0.68f,
        footerTopY: Float = height - 180f * scale,
    ) {
        val cTop = parseColorSafe(theme.bgTopHex, AndroidColor.rgb(246, 241, 230))
        val cMid = parseColorSafe(theme.bgMidHex, AndroidColor.rgb(239, 232, 217))
        val cBot = parseColorSafe(theme.bgBottomHex, AndroidColor.rgb(230, 220, 200))
        val accent = parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97))
        val accent2 = parseColorSafe(theme.secondaryAccentHex, AndroidColor.rgb(184, 59, 50))

        // 1. Atmospheric base gradient
        val grad = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width * 0.10f, height.toFloat(),
                intArrayOf(cTop, cMid, cBot),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), grad)

        // 2. Subtle directional radial glow in upper & lower zones
        val topWash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.84f, height * 0.12f, width * 0.72f,
                intArrayOf(withAlpha(accent, if (theme.isLight) 24 else 42), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), topWash)

        val bottomWash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.22f, footerTopY - 40f * scale, width * 0.76f,
                intArrayOf(withAlpha(accent2, if (theme.isLight) 18 else 34), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bottomWash)

        // 3. Fine Xuan-paper laid lines & organic micro-flecks
        drawPaperTexture(canvas, width, height, scale, theme.isLight, accent)

        // 4. Lyric-aware festival artwork
        drawFestivalArtworkOnly(
            canvas = canvas,
            width = width,
            height = height,
            scale = scale,
            theme = theme,
            lyricsTopY = lyricsTopY,
            lyricsBottomY = lyricsBottomY,
            footerTopY = footerTopY,
        )
    }

    /**
     * Draws ONLY the crisp festival motifs inside the unobstructed zones (top margin, side frame,
     * and the lower hero stage between `lyricsBottomY` and `footerTopY`) so both full-bleed
     * and elevated shadow-card layouts display the artwork sharply without lyric collision.
     */
    fun drawFestivalArtworkOnly(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        theme: FestivalThemeSpec,
        lyricsTopY: Float = height * 0.24f,
        lyricsBottomY: Float = height * 0.68f,
        footerTopY: Float = height - 180f * scale,
    ) {
        val accent = parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97))
        val accent2 = parseColorSafe(theme.secondaryAccentHex, AndroidColor.rgb(184, 59, 50))
        val inkLine = if (theme.isLight) parseColorSafe(theme.primaryTextHex, AndroidColor.rgb(42, 36, 30)) else accent

        // Safe lower stage bounds (strictly below lyricsBottomY and above footerTopY)
        val stageTop = (lyricsBottomY + 18f * scale).coerceAtMost(footerTopY - 96f * scale)
        val stageBottom = (footerTopY - 14f * scale).coerceAtLeast(stageTop + 80f * scale)

        when (theme.motif) {
            "LANTERN_PALACE" -> drawChuxiRichSketch(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "SPRING_CLOUD_ZODIAC" -> drawSpringFestivalRichSketch(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "UPPER_LANTERN_MOON" -> drawLanternFestivalRichSketch(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "WILLOW_RAIN" -> drawQingmingWillowRainSketch(canvas, width, height, scale, inkLine, accent, accent2, stageTop, stageBottom)
            "BAMBOO_WAVES" -> drawDragonBoatBambooWavesSketch(canvas, width, height, scale, inkLine, accent, stageTop, stageBottom)
            "STAR_RIVER_MAGPIE" -> drawQixiStarRiverSketch(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "FULL_MOON_OSMANTHUS" -> drawMidAutumnRichSketch(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "CHRYSANTHEMUM_MOUNTAIN" -> drawDoubleNinthChrysanthemumSketch(canvas, width, height, scale, inkLine, accent, accent2, stageTop, stageBottom)
            "PLUM_SNOW" -> drawWinterSolsticePlumSnowSketch(canvas, width, height, scale, inkLine, accent, accent2, stageTop, stageBottom)
            "PINE_SNOW_STAR" -> drawChristmasRichSketch(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            else -> drawNewYearDawnMountainSketch(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
        }
    }

    private fun drawPaperTexture(canvas: Canvas, w: Int, h: Int, scale: Float, isLight: Boolean, accent: Int) {
        val lineAlpha = if (isLight) 10 else 6
        val lineColor = if (isLight) AndroidColor.rgb(110, 94, 74) else accent
        val fiber = Paint().apply {
            color = withAlpha(lineColor, lineAlpha)
            strokeWidth = (0.9f * scale).coerceAtLeast(0.8f)
        }
        val step = (18f * scale).coerceAtLeast(10f)
        var y = step
        while (y < h) {
            canvas.drawLine(0f, y, w.toFloat(), y, fiber)
            y += step
        }
        val speck = Paint(Paint.ANTI_ALIAS_FLAG)
        var seed = 42019L
        fun rnd(): Float {
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            return seed.toFloat() / 0x7fffffffL.toFloat()
        }
        for (i in 0 until 70) {
            val sx = rnd() * w
            val sy = rnd() * h
            val r = (0.8f + rnd() * 1.5f) * scale
            speck.color = withAlpha(lineColor, if (isLight) 14 else 12)
            canvas.drawCircle(sx, sy, r, speck)
        }
    }

    fun drawFestivalFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        theme: FestivalThemeSpec,
        hasCardFrame: Boolean,
    ) {
        val accent = parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97))
        val inset = if (hasCardFrame) 34f * scale else 42f * scale
        val radius = if (hasCardFrame) 32f * scale else 26f * scale
        val outerRect = RectF(inset, inset, width - inset, height - inset)
        canvas.drawRoundRect(outerRect, radius, radius, sketchStroke(accent, 1.8f * scale, if (theme.isLight) 88 else 102))

        val innerInset = inset + 10f * scale
        val innerRect = RectF(innerInset, innerInset, width - innerInset, height - innerInset)
        val innerRadius = (radius - 9f * scale).coerceAtLeast(10f * scale)
        canvas.drawRoundRect(innerRect, innerRadius, innerRadius, sketchStroke(accent, 1.0f * scale, if (theme.isLight) 46 else 54))

        // Traditional Huiwen corner brackets (回纹雅角) neatly inset from inner border
        val cLen = 20f * scale
        val cPaint = sketchStroke(accent, 2.0f * scale, if (theme.isLight) 128 else 142)
        val l = innerInset + 12f * scale
        val t = innerInset + 12f * scale
        val r = width - innerInset - 12f * scale
        val b = height - innerInset - 12f * scale
        // Top-left & bottom-left & bottom-right balanced corners
        canvas.drawLine(l, t + cLen, l, t, cPaint)
        canvas.drawLine(l, t, l + cLen, t, cPaint)
        canvas.drawLine(r - cLen, b, r, b, cPaint)
        canvas.drawLine(r, b - cLen, r, b, cPaint)
        // Small inner huiwen notch on top-left
        canvas.drawLine(l + 6f * scale, t + 12f * scale, l + 6f * scale, t + 6f * scale, cPaint)
        canvas.drawLine(l + 6f * scale, t + 6f * scale, l + 12f * scale, t + 6f * scale, cPaint)
    }

    fun drawFestivalAndZodiacEmblem(
        canvas: Canvas,
        width: Int,
        scale: Float,
        theme: FestivalThemeSpec,
        zodiac: ZodiacYearTheme,
        harmonyBold: Typeface,
        harmonyBase: Typeface,
    ) {
        val accent = parseColorSafe(
            if (theme.includeZodiacBadge) zodiac.accentHex else theme.accentHex,
            parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97)),
        )
        val rightEdge = width - 92f * scale
        val topY = 96f * scale

        if (theme.includeZodiacBadge) {
            val pillW = 48f * scale
            val pillH = 122f * scale
            val rect = RectF(rightEdge - pillW, topY, rightEdge, topY + pillH)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 24 else 32)
            }
            canvas.drawRoundRect(rect, 24f * scale, 24f * scale, fill)
            canvas.drawRoundRect(rect, 24f * scale, 24f * scale, sketchStroke(accent, 1.4f * scale, if (theme.isLight) 155 else 175))

            val sbPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 205 else 220)
                textSize = 13f * scale
                typeface = harmonyBase
                textAlign = Paint.Align.CENTER
            }
            val sbm = sbPaint.fontMetrics
            val sbOff = -(sbm.ascent + sbm.descent) / 2f
            canvas.drawText(zodiac.stemBranch.take(1), rect.centerX(), rect.top + 22f * scale + sbOff, sbPaint)
            canvas.drawText(zodiac.stemBranch.drop(1).take(1), rect.centerX(), rect.top + 38f * scale + sbOff, sbPaint)

            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 155) }
            canvas.drawCircle(rect.centerX(), rect.top + 52f * scale, 1.8f * scale, dotPaint)

            val zPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 235 else 248)
                textSize = 24f * scale
                typeface = harmonyBold
                textAlign = Paint.Align.CENTER
            }
            val zm = zPaint.fontMetrics
            canvas.drawText(zodiac.animal, rect.centerX(), rect.top + 78f * scale - (zm.ascent + zm.descent) / 2f, zPaint)

            val yearTagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 175 else 190)
                textSize = 11.5f * scale
                typeface = harmonyBase
                textAlign = Paint.Align.CENTER
            }
            val ym = yearTagPaint.fontMetrics
            canvas.drawText(theme.shortLabel, rect.centerX(), rect.bottom - 16f * scale - (ym.ascent + ym.descent) / 2f, yearTagPaint)
        } else {
            val pillW = 40f * scale
            val pillH = 90f * scale
            val rect = RectF(rightEdge - pillW, topY + 6f * scale, rightEdge, topY + 6f * scale + pillH)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 22 else 30)
            }
            canvas.drawRoundRect(rect, 20f * scale, 20f * scale, fill)
            canvas.drawRoundRect(rect, 20f * scale, 20f * scale, sketchStroke(accent, 1.3f * scale, if (theme.isLight) 145 else 165))

            val tPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 225 else 242)
                textSize = 18f * scale
                typeface = harmonyBold
                textAlign = Paint.Align.CENTER
            }
            val tm = tPaint.fontMetrics
            val off = -(tm.ascent + tm.descent) / 2f
            val chars = theme.shortLabel.take(2)
            if (chars.length == 2) {
                canvas.drawText(chars.substring(0, 1), rect.centerX(), rect.top + pillH * 0.34f + off, tPaint)
                canvas.drawText(chars.substring(1, 2), rect.centerX(), rect.top + pillH * 0.68f + off, tPaint)
            } else {
                canvas.drawText(chars, rect.centerX(), rect.centerY() + off, tPaint)
            }
        }
    }

    fun drawOpticallyCenteredSeal(
        canvas: Canvas,
        sealLeft: Float,
        brandBaselineY: Float,
        brandMetrics: Paint.FontMetrics,
        scale: Float,
        sealChars: String,
        sealBgColor: Int,
        sealTextColor: Int,
        harmonyBold: Typeface,
    ) {
        val brandVisualCenterY = brandBaselineY + (brandMetrics.ascent + brandMetrics.descent) / 2f
        val sealW = 30f * scale
        val sealH = 34f * scale
        val sealTop = brandVisualCenterY - sealH / 2f - 1.2f * scale
        val sealRect = RectF(sealLeft, sealTop, sealLeft + sealW, sealTop + sealH)
        canvas.drawRoundRect(sealRect, 5f * scale, 5f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sealBgColor })
        val inner = RectF(
            sealRect.left + 2.2f * scale,
            sealRect.top + 2.2f * scale,
            sealRect.right - 2.2f * scale,
            sealRect.bottom - 2.2f * scale,
        )
        canvas.drawRoundRect(inner, 3.2f * scale, 3.2f * scale, sketchStroke(sealTextColor, 1.0f * scale, 128))
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = sealTextColor
            textSize = 13.5f * scale
            typeface = harmonyBold
            textAlign = Paint.Align.CENTER
        }
        val sm = textPaint.fontMetrics
        val glyphHalfCenter = -(sm.ascent + sm.descent) / 2f
        val clean = sealChars.trim().ifEmpty { "云腕" }
        val c1 = clean.take(1)
        val c2 = clean.drop(1).take(1).ifEmpty { c1 }
        canvas.drawText(c1, sealRect.centerX(), sealRect.top + sealH * 0.29f + glyphHalfCenter, textPaint)
        canvas.drawText(c2, sealRect.centerX(), sealRect.top + sealH * 0.72f + glyphHalfCenter, textPaint)
    }

    // =========================================================================
    // 1. SPRING FESTIVAL (春节): Rich New Year Red Lanterns, Gold-Fleck Xuan,
    //    Paper-Cut Diamond "福" Medallion, Gnarled Red Plum, Layered Auspicious Clouds
    // =========================================================================
    private fun drawSpringFestivalRichSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, vermilion: Int, stageTop: Float, stageBottom: Float,
    ) {
        val stageH = (stageBottom - stageTop).coerceAtLeast(88f * scale)
        // Gold-leaf flecks sprinkled strictly in perimeter margins (never under lyrics)
        val fleck = Paint(Paint.ANTI_ALIAS_FLAG)
        var seed = 202602L
        fun rnd(): Float { seed = (seed * 1103515245L + 12345L) and 0x7fffffffL; return seed.toFloat() / 0x7fffffffL.toFloat() }
        for (i in 0 until 54) {
            val side = i % 4
            val fx = when (side) {
                0 -> w * (0.04f + rnd() * 0.92f)
                1 -> w * (0.04f + rnd() * 0.92f)
                2 -> w * (0.03f + rnd() * 0.055f)
                else -> w * (0.915f + rnd() * 0.055f)
            }
            val fy = when (side) {
                0 -> (44f + rnd() * 44f) * scale
                1 -> stageTop + rnd() * stageH
                else -> h * (0.12f + rnd() * 0.75f)
            }
            fleck.color = withAlpha(gold, 70 + (rnd() * 95).toInt())
            val sz = (2.2f + rnd() * 3.8f) * scale
            canvas.save()
            canvas.translate(fx, fy)
            canvas.rotate(rnd() * 180f)
            canvas.drawRect(-sz, -sz * 0.55f, sz, sz * 0.55f, fleck)
            canvas.restore()
        }

        // Top border decorative red palace lantern (tucked cleanly at top-right-center, clear of title & badge)
        drawPalaceLantern(canvas, w * 0.77f, 44f * scale, 22f * scale, 32f * scale, gold, vermilion, scale, cordLen = 14f * scale)
        drawPalaceLantern(canvas, w * 0.835f, 44f * scale, 15f * scale, 22f * scale, gold, vermilion, scale, cordLen = 26f * scale)

        // Subtle traditional Chinese knot hanging along left frame margin (clear of lyrics)
        drawChineseKnot(canvas, 64f * scale, stageTop - 22f * scale, 12f * scale, gold, vermilion, scale)

        // LOWER HERO STAGE (100% unobstructed below lyricsBottomY):
        // A. Gnarled winter plum branch sweeping from bottom-left across the stage
        val bY = stageBottom - 16f * scale
        val branch = Path().apply {
            moveTo(64f * scale, bY)
            cubicTo(w * 0.18f, bY - 46f * scale, w * 0.34f, stageTop + 34f * scale, w * 0.54f, stageTop + 26f * scale)
        }
        drawSketchPath(canvas, branch, gold, 3.0f * scale, 155, scale)
        val twig1 = Path().apply {
            moveTo(w * 0.24f, bY - 30f * scale)
            quadTo(w * 0.29f, stageTop + 12f * scale, w * 0.37f, stageTop + 6f * scale)
        }
        drawSketchPath(canvas, twig1, gold, 2.0f * scale, 130, scale)
        val twig2 = Path().apply {
            moveTo(w * 0.38f, stageTop + 34f * scale)
            quadTo(w * 0.46f, bY - 8f * scale, w * 0.58f, bY - 12f * scale)
        }
        drawSketchPath(canvas, twig2, gold, 1.8f * scale, 120, scale)

        // Rich 5-petal festive plum blossoms with golden stamens
        drawPlumBlossom(canvas, w * 0.37f, stageTop + 10f * scale, 15f * scale, vermilion, gold, scale, filled = true)
        drawPlumBlossom(canvas, w * 0.52f, stageTop + 26f * scale, 13f * scale, vermilion, gold, scale, filled = true)
        drawPlumBlossom(canvas, w * 0.26f, stageTop + 26f * scale, 11f * scale, gold, vermilion, scale, filled = false)
        drawPlumBlossom(canvas, w * 0.45f, bY - 18f * scale, 11.5f * scale, vermilion, gold, scale, filled = true)
        drawPlumBlossom(canvas, w * 0.17f, bY - 22f * scale, 10f * scale, gold, vermilion, scale, filled = false)

        // B. Layered auspicious clouds drifting across lower-center & right
        drawAuspiciousCloud(canvas, w * 0.62f, stageBottom - 26f * scale, 1.15f * scale, gold, 135)
        drawAuspiciousCloud(canvas, w * 0.22f, stageBottom - 16f * scale, 0.85f * scale, gold, 105)

        // C. Diamond Paper-Cut Gold-Foil Medallion (新春菱形窗花) at bottom-right of stage
        val dCx = w - 134f * scale
        val dCy = (stageTop + stageBottom) * 0.50f
        val dR = minOf(40f * scale, stageH * 0.42f)
        drawDiamondFuMedallion(canvas, dCx, dCy, dR, gold, vermilion, scale)
    }

    private fun drawPalaceLantern(
        canvas: Canvas, cx: Float, topY: Float, rx: Float, ry: Float, gold: Int, red: Int, scale: Float, cordLen: Float,
    ) {
        val bodyTop = topY + cordLen
        val cy = bodyTop + ry * 0.52f
        // Hanging cord
        canvas.drawLine(cx, topY, cx, bodyTop, sketchStroke(gold, 1.6f * scale, 175))
        // Warm glow halo
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, rx * 2.2f, intArrayOf(withAlpha(gold, 56), AndroidColor.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(cx, cy, rx * 2.2f, glow)
        // Red lantern body fill + crisp golden outline & ribs
        val oval = RectF(cx - rx, cy - ry * 0.52f, cx + rx, cy + ry * 0.52f)
        canvas.drawOval(oval, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(red, 165) })
        canvas.drawOval(oval, sketchStroke(gold, 1.8f * scale, 210))
        canvas.drawOval(RectF(cx - rx * 0.48f, oval.top, cx + rx * 0.48f, oval.bottom), sketchStroke(gold, 1.2f * scale, 160))
        canvas.drawLine(cx, oval.top, cx, oval.bottom, sketchStroke(gold, 1.1f * scale, 145))
        // Golden top & bottom caps
        val capW = rx * 0.54f
        val capH = 4.5f * scale
        canvas.drawRoundRect(RectF(cx - capW, oval.top - capH, cx + capW, oval.top + 1f * scale), 2f * scale, 2f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 215) })
        canvas.drawRoundRect(RectF(cx - capW, oval.bottom - 1f * scale, cx + capW, oval.bottom + capH), 2f * scale, 2f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 215) })
        // Flowing golden silk tassel
        val tTop = oval.bottom + capH
        canvas.drawLine(cx, tTop, cx, tTop + 18f * scale, sketchStroke(gold, 1.6f * scale, 185))
        canvas.drawLine(cx - 3.5f * scale, tTop + 4f * scale, cx - 5f * scale, tTop + 15f * scale, sketchStroke(gold, 1.1f * scale, 140))
        canvas.drawLine(cx + 3.5f * scale, tTop + 4f * scale, cx + 5f * scale, tTop + 15f * scale, sketchStroke(gold, 1.1f * scale, 140))
    }

    private fun drawChineseKnot(canvas: Canvas, cx: Float, cy: Float, r: Float, gold: Int, red: Int, scale: Float) {
        val diamond = Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + r, cy)
            lineTo(cx, cy + r)
            lineTo(cx - r, cy)
            close()
        }
        canvas.drawPath(diamond, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(red, 145) })
        canvas.drawPath(diamond, sketchStroke(gold, 1.4f * scale, 185))
        canvas.drawCircle(cx, cy, r * 0.35f, sketchStroke(gold, 1.2f * scale, 175))
        canvas.drawLine(cx, cy + r, cx, cy + r + 18f * scale, sketchStroke(gold, 1.4f * scale, 165))
    }

    private fun drawDiamondFuMedallion(canvas: Canvas, cx: Float, cy: Float, r: Float, gold: Int, red: Int, scale: Float) {
        val outer = Path().apply {
            moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
        }
        val inner = Path().apply {
            val ir = r * 0.80f
            moveTo(cx, cy - ir); lineTo(cx + ir, cy); lineTo(cx, cy + ir); lineTo(cx - ir, cy); close()
        }
        canvas.drawPath(outer, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(red, 165) })
        canvas.drawPath(outer, sketchStroke(gold, 2.0f * scale, 215))
        canvas.drawPath(inner, sketchStroke(gold, 1.2f * scale, 170))
        // Stylized paper-cut lattice & auspicious "春/福" seal motif inside diamond
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = withAlpha(gold, 232)
            textSize = r * 0.92f
            typeface = Typeface.SERIF
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val fm = p.fontMetrics
        canvas.drawText("福", cx, cy - (fm.ascent + fm.descent) / 2f, p)
    }

    // =========================================================================
    // 2. CHUXI (除夕): Upturned Palace Eaves, Glowing Lanterns & Starburst Fireworks
    // =========================================================================
    private fun drawChuxiRichSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, red: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Upper right upturned palace eave tucked neatly above lyrics
        val eave = Path().apply {
            moveTo(w * 0.56f, 66f * scale)
            quadTo(w * 0.78f, 68f * scale, w - 50f * scale, 48f * scale)
        }
        drawSketchPath(canvas, eave, gold, 2.6f * scale, 155, scale)
        val eaveUnder = Path().apply {
            moveTo(w * 0.60f, 74f * scale)
            quadTo(w * 0.79f, 75f * scale, w - 56f * scale, 57f * scale)
        }
        drawSketchPath(canvas, eaveUnder, gold, 1.4f * scale, 115, scale)
        drawPalaceLantern(canvas, w * 0.79f, 67f * scale, 20f * scale, 30f * scale, gold, red, scale, cordLen = 12f * scale)

        // Lower unobstructed stage: Fireworks burst + warm reunion city/mountain ridge + clouds
        val fCx = w * 0.80f
        val fCy = (stageTop + stageBottom) * 0.44f
        val fR = minOf(46f * scale, (stageBottom - stageTop) * 0.44f)
        drawFireworkBurst(canvas, fCx, fCy, fR, gold, red, scale)
        drawFireworkBurst(canvas, w * 0.64f, stageTop + 22f * scale, fR * 0.62f, gold, red, scale)

        // Layered silhouette mountains + auspicious cloud along bottom of stage
        val ridge = Path().apply {
            moveTo(56f * scale, stageBottom)
            cubicTo(w * 0.18f, stageBottom - 44f * scale, w * 0.30f, stageBottom - 18f * scale, w * 0.44f, stageBottom - 34f * scale)
            cubicTo(w * 0.58f, stageBottom - 50f * scale, w * 0.72f, stageBottom - 16f * scale, w - 56f * scale, stageBottom - 26f * scale)
            lineTo(w - 56f * scale, stageBottom)
            close()
        }
        canvas.drawPath(ridge, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(red, 36) })
        drawSketchPath(canvas, ridge, gold, 1.6f * scale, 110, scale)
        drawAuspiciousCloud(canvas, w * 0.24f, stageBottom - 36f * scale, 1.05f * scale, gold, 125)
    }

    private fun drawFireworkBurst(canvas: Canvas, cx: Float, cy: Float, r: Float, gold: Int, red: Int, scale: Float) {
        val rays = 16
        for (i in 0 until rays) {
            val a = i * (2.0 * PI / rays)
            val rInner = r * (if (i % 2 == 0) 0.24f else 0.34f)
            val rOuter = r * (if (i % 2 == 0) 1.0f else 0.76f)
            val x1 = cx + cos(a).toFloat() * rInner
            val y1 = cy + sin(a).toFloat() * rInner
            val x2 = cx + cos(a).toFloat() * rOuter
            val y2 = cy + sin(a).toFloat() * rOuter
            canvas.drawLine(x1, y1, x2, y2, sketchStroke(if (i % 2 == 0) gold else red, 1.6f * scale, 175))
            canvas.drawCircle(x2, y2, 2.0f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 210) })
        }
        canvas.drawCircle(cx, cy, r * 0.16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 145) })
    }

    // =========================================================================
    // 3. LANTERN FESTIVAL (元宵): Full Moon + Sky Lanterns + Water Ripples
    // =========================================================================
    private fun drawLanternFestivalRichSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, warmRed: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Upper full moon halo clear of cover & badge
        val moonCx = w * 0.74f
        val moonCy = 86f * scale
        val moonR = 32f * scale
        canvas.drawCircle(moonCx, moonCy, moonR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 42) })
        canvas.drawCircle(moonCx, moonCy, moonR, sketchStroke(gold, 1.8f * scale, 160))

        // Lower unobstructed stage: Rising sky lanterns (孔明灯) + peaceful ripples
        val midY = (stageTop + stageBottom) * 0.48f
        drawSkyLantern(canvas, w * 0.22f, midY + 4f * scale, 20f * scale, 26f * scale, gold, warmRed, scale)
        drawSkyLantern(canvas, w * 0.42f, stageTop + 26f * scale, 15f * scale, 20f * scale, gold, warmRed, scale)
        drawSkyLantern(canvas, w * 0.76f, midY - 4f * scale, 22f * scale, 28f * scale, gold, warmRed, scale)
        drawSkyLantern(canvas, w * 0.62f, stageTop + 20f * scale, 12f * scale, 16f * scale, gold, warmRed, scale)

        // Water ripples along bottom of stage
        for (i in 0 until 3) {
            val ry = stageBottom - (6f + i * 10f) * scale
            val p = Path().apply {
                moveTo(w * (0.14f + i * 0.06f), ry)
                quadTo(w * 0.50f, ry - 4f * scale, w * (0.86f - i * 0.06f), ry)
            }
            drawSketchPath(canvas, p, gold, 1.3f * scale, 95 - i * 18, scale)
        }
    }

    private fun drawSkyLantern(canvas: Canvas, cx: Float, cy: Float, rw: Float, rh: Float, gold: Int, warm: Int, scale: Float) {
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy + rh * 0.15f, rw * 2.2f, intArrayOf(withAlpha(gold, 62), AndroidColor.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(cx, cy + rh * 0.15f, rw * 2.2f, glow)
        val body = Path().apply {
            moveTo(cx - rw * 0.52f, cy + rh * 0.5f)
            cubicTo(cx - rw * 0.85f, cy, cx - rw * 0.65f, cy - rh * 0.55f, cx, cy - rh * 0.58f)
            cubicTo(cx + rw * 0.65f, cy - rh * 0.55f, cx + rw * 0.85f, cy, cx + rw * 0.52f, cy + rh * 0.5f)
            close()
        }
        canvas.drawPath(body, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(warm, 95) })
        drawSketchPath(canvas, body, gold, 1.7f * scale, 175, scale)
        canvas.drawCircle(cx, cy + rh * 0.34f, 3.2f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 225) })
    }

    // =========================================================================
    // 4. MID-AUTUMN (中秋): Luminous Full Moon + Osmanthus Sprig + Jade Rabbit
    // =========================================================================
    private fun drawMidAutumnRichSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, warmAmber: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Lower unobstructed stage: Full moon rising above misty mountains + osmanthus branch + jade rabbit silhouette
        val stageH = (stageBottom - stageTop).coerceAtLeast(88f * scale)
        val moonR = minOf(48f * scale, stageH * 0.48f)
        val moonCx = w * 0.78f
        val moonCy = stageTop + stageH * 0.48f
        val moonGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(moonCx, moonCy, moonR * 2.1f, intArrayOf(withAlpha(gold, 68), AndroidColor.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(moonCx, moonCy, moonR * 2.1f, moonGlow)
        canvas.drawCircle(moonCx, moonCy, moonR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 56) })
        canvas.drawCircle(moonCx, moonCy, moonR, sketchStroke(gold, 2.0f * scale, 185))

        // Osmanthus branch reaching from bottom-left across stage
        val stem = Path().apply {
            moveTo(64f * scale, stageBottom - 10f * scale)
            cubicTo(w * 0.22f, stageBottom - 44f * scale, w * 0.40f, stageTop + 24f * scale, w * 0.58f, stageTop + 28f * scale)
        }
        drawSketchPath(canvas, stem, gold, 2.2f * scale, 155, scale)
        // Leaves + golden osmanthus clusters
        val leafPts = listOf(
            Triple(w * 0.22f, stageBottom - 30f * scale, -32f),
            Triple(w * 0.34f, stageTop + 34f * scale, 24f),
            Triple(w * 0.46f, stageTop + 28f * scale, -26f),
            Triple(w * 0.54f, stageTop + 32f * scale, 18f),
        )
        for ((lx, ly, ang) in leafPts) {
            canvas.save(); canvas.translate(lx, ly); canvas.rotate(ang)
            val leaf = Path().apply {
                moveTo(0f, 0f); quadTo(14f * scale, -8f * scale, 26f * scale, 0f); quadTo(14f * scale, 8f * scale, 0f, 0f)
            }
            drawSketchPath(canvas, leaf, gold, 1.5f * scale, 145, scale)
            canvas.restore()
            // 4-dot osmanthus blossom cluster
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(warmAmber, 200) }
            canvas.drawCircle(lx + 4f * scale, ly - 8f * scale, 2.6f * scale, dot)
            canvas.drawCircle(lx + 11f * scale, ly - 5f * scale, 2.2f * scale, dot)
            canvas.drawCircle(lx + 7f * scale, ly - 13f * scale, 2.0f * scale, dot)
        }
        drawAuspiciousCloud(canvas, w * 0.64f, stageBottom - 16f * scale, 1.0f * scale, gold, 130)
    }

    // =========================================================================
    // 5. CHRISTMAS (圣诞): Pine Garland + Holly Berries + Crystalline Snowflakes
    // =========================================================================
    private fun drawChristmasRichSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, crimson: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Upper pine twig & holly berries tucked above lyrics
        drawPineBranch(canvas, w * 0.54f, 52f * scale, w * 0.84f, 64f * scale, gold, scale)
        val berry = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(crimson, 215) }
        canvas.drawCircle(w * 0.68f, 60f * scale, 4.5f * scale, berry)
        canvas.drawCircle(w * 0.695f, 66f * scale, 4.0f * scale, berry)
        canvas.drawCircle(w * 0.665f, 67f * scale, 3.8f * scale, berry)

        // Lower unobstructed stage: Pine bough + hanging sketched ornament bauble + snowflakes
        val stageH = (stageBottom - stageTop).coerceAtLeast(88f * scale)
        drawPineBranch(canvas, 68f * scale, stageBottom - 26f * scale, w * 0.48f, stageTop + 28f * scale, gold, scale)
        canvas.drawCircle(w * 0.28f, stageBottom - 36f * scale, 4.8f * scale, berry)
        canvas.drawCircle(w * 0.295f, stageBottom - 29f * scale, 4.2f * scale, berry)

        // Sketched Christmas ornament bauble
        val bCx = w * 0.78f
        val bCy = stageTop + stageH * 0.54f
        val bR = minOf(30f * scale, stageH * 0.34f)
        canvas.drawLine(bCx, stageTop + 4f * scale, bCx, bCy - bR, sketchStroke(gold, 1.6f * scale, 175))
        canvas.drawCircle(bCx, bCy, bR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(crimson, 90) })
        canvas.drawCircle(bCx, bCy, bR, sketchStroke(gold, 2.0f * scale, 195))
        canvas.drawArc(RectF(bCx - bR, bCy - bR * 0.35f, bCx + bR, bCy + bR * 0.35f), 0f, 180f, false, sketchStroke(gold, 1.3f * scale, 155))

        // Crisp 6-branch crystalline snowflakes
        drawSnowflake(canvas, w * 0.60f, stageTop + stageH * 0.42f, 22f * scale, gold, scale, 175)
        drawSnowflake(canvas, w * 0.89f, stageTop + stageH * 0.30f, 15f * scale, gold, scale, 145)
        drawSnowflake(canvas, w * 0.44f, stageBottom - 22f * scale, 14f * scale, gold, scale, 130)
    }

    private fun drawPineBranch(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, scale: Float) {
        canvas.drawLine(x1, y1, x2, y2, sketchStroke(color, 2.0f * scale, 165))
        val steps = 14
        val dx = (x2 - x1) / steps
        val dy = (y2 - y1) / steps
        for (i in 1 until steps) {
            val px = x1 + dx * i
            val py = y1 + dy * i
            canvas.drawLine(px, py, px - 9f * scale, py - 14f * scale, sketchStroke(color, 1.2f * scale, 130))
            canvas.drawLine(px, py, px - 6f * scale, py + 14f * scale, sketchStroke(color, 1.2f * scale, 120))
        }
    }

    private fun drawSnowflake(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int, scale: Float, alpha: Int) {
        val p = sketchStroke(color, 1.6f * scale, alpha)
        for (i in 0 until 6) {
            val a = i * PI / 3.0
            val ex = cx + cos(a).toFloat() * r
            val ey = cy + sin(a).toFloat() * r
            canvas.drawLine(cx, cy, ex, ey, p)
            val mx = cx + cos(a).toFloat() * r * 0.62f
            val my = cy + sin(a).toFloat() * r * 0.62f
            val bLen = r * 0.28f
            canvas.drawLine(mx, my, mx + cos(a + 0.65).toFloat() * bLen, my + sin(a + 0.65).toFloat() * bLen, p)
            canvas.drawLine(mx, my, mx + cos(a - 0.65).toFloat() * bLen, my + sin(a - 0.65).toFloat() * bLen, p)
        }
    }

    // =========================================================================
    // 6. QINGMING (清明): Willow Fronds + Diagonal Rain + Pond Ripples
    // =========================================================================
    private fun drawQingmingWillowRainSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, jade: Int, accent2: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Gentle willow fronds sweeping along left/right margins & lower stage
        for (i in 0 until 4) {
            val sx = w * (0.14f + i * 0.08f)
            val frond = Path().apply {
                moveTo(sx, stageTop + 4f * scale)
                quadTo(sx - 18f * scale, (stageTop + stageBottom) * 0.5f, sx + 12f * scale, stageBottom - 10f * scale)
            }
            drawSketchPath(canvas, frond, jade, 1.8f * scale, 145 - i * 16, scale)
        }
        // Fine diagonal spring rain strokes in lower right stage
        val rain = sketchStroke(ink, 1.1f * scale, 75)
        for (i in 0 until 12) {
            val rx = w * (0.52f + i * 0.036f)
            val ry = stageTop + (i % 3) * 18f * scale
            canvas.drawLine(rx, ry, rx - 14f * scale, ry + 34f * scale, rain)
        }
        // Concentric pond ripples
        val rcX = w * 0.72f
        val rcY = stageBottom - 18f * scale
        canvas.drawOval(RectF(rcX - 36f * scale, rcY - 8f * scale, rcX + 36f * scale, rcY + 8f * scale), sketchStroke(jade, 1.3f * scale, 120))
        canvas.drawOval(RectF(rcX - 62f * scale, rcY - 13f * scale, rcX + 62f * scale, rcY + 13f * scale), sketchStroke(jade, 1.0f * scale, 85))
    }

    // =========================================================================
    // 7. DRAGON BOAT (端午): Ink Bamboo Culms + Traditional Sea Waves
    // =========================================================================
    private fun drawDragonBoatBambooWavesSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, bambooGreen: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Bamboo culms rising cleanly on right side of lower stage
        val bx = w * 0.80f
        canvas.drawLine(bx, stageBottom, bx + 10f * scale, stageTop + 6f * scale, sketchStroke(bambooGreen, 3.0f * scale, 165))
        canvas.drawLine(bx - 22f * scale, stageBottom, bx - 14f * scale, stageTop + 26f * scale, sketchStroke(bambooGreen, 2.2f * scale, 130))
        for (i in 0 until 3) {
            val ny = stageBottom - (24f + i * 28f) * scale
            canvas.drawLine(bx - 6f * scale, ny, bx + 10f * scale, ny - 2f * scale, sketchStroke(ink, 2.0f * scale, 145))
        }
        // Sea wave arcs across bottom of stage
        val wave = sketchStroke(bambooGreen, 1.6f * scale, 125)
        for (row in 0 until 2) {
            val wy = stageBottom - (8f + row * 14f) * scale
            var wx = 74f * scale + row * 22f * scale
            while (wx < w - 110f * scale) {
                canvas.drawArc(RectF(wx, wy - 12f * scale, wx + 44f * scale, wy + 12f * scale), 180f, 180f, false, wave)
                wx += 40f * scale
            }
        }
    }

    // =========================================================================
    // 8. QIXI (七夕): Milky Way Star River + Auspicious Clouds
    // =========================================================================
    private fun drawQixiStarRiverSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, rose: Int, stageTop: Float, stageBottom: Float,
    ) {
        val river = Path().apply {
            moveTo(68f * scale, stageBottom - 16f * scale)
            cubicTo(w * 0.34f, stageTop + 14f * scale, w * 0.66f, stageBottom - 8f * scale, w - 68f * scale, stageTop + 18f * scale)
        }
        drawSketchPath(canvas, river, gold, 1.6f * scale, 130, scale)
        var seed = 7072026L
        fun rnd(): Float { seed = (seed * 1103515245L + 12345L) and 0x7fffffffL; return seed.toFloat() / 0x7fffffffL.toFloat() }
        val star = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 28) {
            val sx = 72f * scale + rnd() * (w - 144f * scale)
            val sy = stageTop + rnd() * (stageBottom - stageTop)
            star.color = withAlpha(if (i % 3 == 0) rose else gold, 120 + (rnd() * 110).toInt())
            canvas.drawCircle(sx, sy, (1.5f + rnd() * 2.4f) * scale, star)
        }
        drawAuspiciousCloud(canvas, w * 0.26f, stageBottom - 22f * scale, 0.95f * scale, rose, 120)
        drawAuspiciousCloud(canvas, w * 0.74f, stageBottom - 26f * scale, 0.90f * scale, gold, 125)
    }

    // =========================================================================
    // 9. DOUBLE NINTH (重阳): 3-Layer Ink Mountains + Chrysanthemum
    // =========================================================================
    private fun drawDoubleNinthChrysanthemumSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, amber: Int, red: Int, stageTop: Float, stageBottom: Float,
    ) {
        val m1 = Path().apply {
            moveTo(56f * scale, stageBottom)
            quadTo(w * 0.26f, stageTop + 14f * scale, w * 0.50f, stageBottom - 16f * scale)
            quadTo(w * 0.74f, stageTop + 22f * scale, w - 56f * scale, stageBottom)
            close()
        }
        canvas.drawPath(m1, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(ink, 24) })
        drawSketchPath(canvas, m1, ink, 1.8f * scale, 120, scale)

        // Botanical chrysanthemum at lower-right
        val cx = w * 0.78f
        val cy = (stageTop + stageBottom) * 0.50f
        val petals = 14
        val pR = minOf(26f * scale, (stageBottom - stageTop) * 0.30f)
        for (i in 0 until petals) {
            val a = i * (2.0 * PI / petals)
            val px = cx + cos(a).toFloat() * pR
            val py = cy + sin(a).toFloat() * pR
            canvas.drawLine(cx, cy, px, py, sketchStroke(amber, 2.2f * scale, 175))
        }
        canvas.drawCircle(cx, cy, 5f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(red, 195) })
    }

    // =========================================================================
    // 10. WINTER SOLSTICE (冬至): Winter Plum + Snowflakes
    // =========================================================================
    private fun drawWinterSolsticePlumSnowSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, iceBlue: Int, plumRed: Int, stageTop: Float, stageBottom: Float,
    ) {
        val bY = stageBottom - 16f * scale
        val branch = Path().apply {
            moveTo(64f * scale, bY)
            cubicTo(w * 0.24f, bY - 40f * scale, w * 0.40f, stageTop + 22f * scale, w * 0.58f, stageTop + 26f * scale)
        }
        drawSketchPath(canvas, branch, ink, 2.4f * scale, 145, scale)
        drawPlumBlossom(canvas, w * 0.42f, stageTop + 24f * scale, 13f * scale, plumRed, ink, scale, filled = true)
        drawPlumBlossom(canvas, w * 0.55f, stageTop + 28f * scale, 11f * scale, plumRed, ink, scale, filled = true)
        drawSnowflake(canvas, w * 0.78f, (stageTop + stageBottom) * 0.48f, 24f * scale, iceBlue, scale, 165)
        drawSnowflake(canvas, w * 0.66f, stageBottom - 24f * scale, 13f * scale, iceBlue, scale, 130)
    }

    // =========================================================================
    // 11. NEW YEAR (元旦): Dawn Sun + Layered Mountains + Rays
    // =========================================================================
    private fun drawNewYearDawnMountainSketch(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, crimson: Int, stageTop: Float, stageBottom: Float,
    ) {
        val sunCx = w * 0.50f
        val sunCy = stageBottom - 26f * scale
        val sunR = minOf(36f * scale, (stageBottom - stageTop) * 0.36f)
        canvas.drawCircle(sunCx, sunCy, sunR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(crimson, 72) })
        canvas.drawCircle(sunCx, sunCy, sunR, sketchStroke(gold, 2.0f * scale, 185))
        for (i in 0 until 9) {
            val a = PI + (i + 1) * (PI / 10.0)
            canvas.drawLine(
                sunCx + cos(a).toFloat() * (sunR + 8f * scale),
                sunCy + sin(a).toFloat() * (sunR + 8f * scale),
                sunCx + cos(a).toFloat() * (sunR + 24f * scale),
                sunCy + sin(a).toFloat() * (sunR + 24f * scale),
                sketchStroke(gold, 1.5f * scale, 150),
            )
        }
        val ridge = Path().apply {
            moveTo(56f * scale, stageBottom)
            quadTo(w * 0.25f, stageBottom - 36f * scale, w * 0.46f, stageBottom - 10f * scale)
            quadTo(w * 0.72f, stageBottom - 40f * scale, w - 56f * scale, stageBottom)
            close()
        }
        canvas.drawPath(ridge, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 34) })
        drawSketchPath(canvas, ridge, gold, 1.8f * scale, 145, scale)
    }

    // =========================================================================
    // SHARED BOTANICAL & CLOUD PRIMITIVES
    // =========================================================================
    private fun drawPlumBlossom(
        canvas: Canvas, cx: Float, cy: Float, r: Float, petalColor: Int, stamenColor: Int, scale: Float, filled: Boolean,
    ) {
        for (i in 0 until 5) {
            val a = i * (2.0 * PI / 5.0) - PI / 2.0
            val px = cx + cos(a).toFloat() * r * 0.62f
            val py = cy + sin(a).toFloat() * r * 0.62f
            if (filled) {
                canvas.drawCircle(px, py, r * 0.44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(petalColor, 165) })
            }
            canvas.drawCircle(px, py, r * 0.44f, sketchStroke(petalColor, 1.3f * scale, 210))
        }
        canvas.drawCircle(cx, cy, r * 0.22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(stamenColor, 225) })
    }

    private fun drawAuspiciousCloud(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int, alpha: Int) {
        val path = Path().apply {
            moveTo(cx - 48f * s, cy + 6f * s)
            cubicTo(cx - 44f * s, cy - 10f * s, cx - 22f * s, cy - 12f * s, cx - 14f * s, cy - 2f * s)
            cubicTo(cx - 8f * s, cy - 18f * s, cx + 16f * s, cy - 18f * s, cx + 22f * s, cy - 2f * s)
            cubicTo(cx + 32f * s, cy - 10f * s, cx + 52f * s, cy - 4f * s, cx + 48f * s, cy + 8f * s)
            quadTo(cx + 12f * s, cy + 12f * s, cx - 48f * s, cy + 6f * s)
        }
        drawSketchPath(canvas, path, color, 1.8f * s, alpha, s)
    }
}
