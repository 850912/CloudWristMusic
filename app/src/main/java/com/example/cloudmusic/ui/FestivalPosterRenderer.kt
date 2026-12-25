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
 * Gallery-grade Eastern minimalist & fine-line sketch (素描/白描) procedural renderer
 * for Festival Limited lyric posters.
 *
 * Design principles:
 * - Song-dynasty restraint & negative space (大面积留白): artwork frames the margins and lower backdrop,
 *   never competing with the album cover or central lyric typography.
 * - Organic hand-sketched feel: multi-pass Bézier contours + fine cross-hatching + subtle Xuan paper texture.
 * - True recognizable seasonal botanical, architectural, and zodiac line-art motifs.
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
            this.strokeWidth = widthPx.coerceAtLeast(0.8f)
            this.strokeCap = Paint.Cap.ROUND
            this.strokeJoin = Paint.Join.ROUND
        }

    /** Draws a subtle double-pass hand-sketched Bézier path (primary ink + wispy offset echo). */
    private fun drawSketchPath(canvas: Canvas, path: Path, color: Int, widthPx: Float, alpha: Int, scale: Float) {
        canvas.drawPath(path, sketchStroke(color, widthPx, alpha))
        canvas.save()
        canvas.translate(0.9f * scale, 0.7f * scale)
        canvas.drawPath(path, sketchStroke(color, widthPx * 0.65f, (alpha * 0.42f).toInt()))
        canvas.restore()
    }

    fun drawFestivalBackground(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        theme: FestivalThemeSpec,
    ) {
        val cTop = parseColorSafe(theme.bgTopHex, AndroidColor.rgb(246, 241, 230))
        val cMid = parseColorSafe(theme.bgMidHex, AndroidColor.rgb(239, 232, 217))
        val cBot = parseColorSafe(theme.bgBottomHex, AndroidColor.rgb(230, 220, 200))
        val accent = parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97))
        val accent2 = parseColorSafe(theme.secondaryAccentHex, AndroidColor.rgb(184, 59, 50))
        val inkLine = if (theme.isLight) parseColorSafe(theme.primaryTextHex, AndroidColor.rgb(42, 36, 30)) else accent

        // 1. Soft atmospheric base gradient
        val grad = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width * 0.12f, height.toFloat(),
                intArrayOf(cTop, cMid, cBot),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), grad)

        // 2. Subtle radial vignette & warm directional wash
        val topWash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.85f, height * 0.14f, width * 0.85f,
                intArrayOf(withAlpha(accent, if (theme.isLight) 24 else 38), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), topWash)

        val bottomWash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.18f, height * 0.88f, width * 0.80f,
                intArrayOf(withAlpha(accent2, if (theme.isLight) 16 else 28), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bottomWash)

        // 3. Organic Xuan-paper fiber texture (laid lines + fine micro-flecks)
        drawPaperTexture(canvas, width, height, scale, theme.isLight, accent)

        // 4. Festival-specific fine-line sketch illustration (素描线稿 + 水墨晕染)
        when (theme.motif) {
            "LANTERN_PALACE" -> drawChuxiEavesAndLanternSketch(canvas, width, height, scale, accent, accent2)
            "SPRING_CLOUD_ZODIAC" -> drawSpringPlumAndCloudSketch(canvas, width, height, scale, accent, accent2)
            "UPPER_LANTERN_MOON" -> drawLanternFestivalSketch(canvas, width, height, scale, accent, accent2)
            "WILLOW_RAIN" -> drawQingmingWillowRainSketch(canvas, width, height, scale, inkLine, accent, accent2)
            "BAMBOO_WAVES" -> drawDragonBoatBambooWavesSketch(canvas, width, height, scale, inkLine, accent)
            "STAR_RIVER_MAGPIE" -> drawQixiStarRiverSketch(canvas, width, height, scale, accent, accent2)
            "FULL_MOON_OSMANTHUS" -> drawMidAutumnMoonOsmanthusSketch(canvas, width, height, scale, accent, accent2)
            "CHRYSANTHEMUM_MOUNTAIN" -> drawDoubleNinthChrysanthemumSketch(canvas, width, height, scale, inkLine, accent, accent2)
            "PLUM_SNOW" -> drawWinterSolsticePlumSnowSketch(canvas, width, height, scale, inkLine, accent, accent2)
            "PINE_SNOW_STAR" -> drawChristmasPineSnowflakeSketch(canvas, width, height, scale, accent, accent2)
            else -> drawNewYearDawnMountainSketch(canvas, width, height, scale, accent, accent2)
        }
    }

    private fun drawPaperTexture(canvas: Canvas, w: Int, h: Int, scale: Float, isLight: Boolean, accent: Int) {
        val lineAlpha = if (isLight) 10 else 6
        val lineColor = if (isLight) AndroidColor.rgb(110, 94, 74) else accent
        val fiber = Paint().apply {
            color = withAlpha(lineColor, lineAlpha)
            strokeWidth = (0.9f * scale).coerceAtLeast(0.8f)
        }
        val step = (16f * scale).coerceAtLeast(10f)
        var y = step
        while (y < h) {
            canvas.drawLine(0f, y, w.toFloat(), y, fiber)
            y += step
        }
        // Subtle deterministic organic paper grain speckles
        val speck = Paint(Paint.ANTI_ALIAS_FLAG)
        var seed = 42019L
        fun rnd(): Float {
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            return seed.toFloat() / 0x7fffffffL.toFloat()
        }
        for (i in 0 until 75) {
            val sx = rnd() * w
            val sy = rnd() * h
            val r = (0.8f + rnd() * 1.6f) * scale
            speck.color = withAlpha(lineColor, if (isLight) 14 else 11)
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
        val outerRect = RectF(inset, inset, width - inset, height - inset)
        val radius = 26f * scale
        canvas.drawRoundRect(outerRect, radius, radius, sketchStroke(accent, 1.6f * scale, if (theme.isLight) 68 else 78))

        val innerInset = inset + 8.5f * scale
        val innerRect = RectF(innerInset, innerInset, width - innerInset, height - innerInset)
        canvas.drawRoundRect(innerRect, 19f * scale, 19f * scale, sketchStroke(accent, 0.9f * scale, if (theme.isLight) 34 else 40))

        // Delicate traditional corner brackets (回纹雅角)
        val cLen = 18f * scale
        val cPaint = sketchStroke(accent, 2.0f * scale, if (theme.isLight) 110 else 120)
        val l = inset + 16f * scale
        val t = inset + 16f * scale
        val r = width - inset - 16f * scale
        val b = height - inset - 16f * scale
        // Top-left & bottom-right quiet architectural corners
        canvas.drawLine(l, t + cLen, l, t, cPaint)
        canvas.drawLine(l, t, l + cLen, t, cPaint)
        canvas.drawLine(r - cLen, b, r, b, cPaint)
        canvas.drawLine(r, b - cLen, r, b, cPaint)
    }

    /**
     * Draws a restrained, gallery-aligned festival + yearly zodiac badge neatly at top-right
     * without overlapping song title/artist (which reserve horizontal clearance for it).
     */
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
        val topY = 98f * scale

        if (theme.includeZodiacBadge) {
            // Vertical calligraphic pill: [ 丁未 · 羊 ] with subtle double frame
            val pillW = 46f * scale
            val pillH = 118f * scale
            val rect = RectF(rightEdge - pillW, topY, rightEdge, topY + pillH)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 22 else 28)
            }
            canvas.drawRoundRect(rect, 23f * scale, 23f * scale, fill)
            canvas.drawRoundRect(rect, 23f * scale, 23f * scale, sketchStroke(accent, 1.3f * scale, if (theme.isLight) 145 else 165))

            val sbPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 195 else 210)
                textSize = 13f * scale
                typeface = harmonyBase
                textAlign = Paint.Align.CENTER
            }
            val sbm = sbPaint.fontMetrics
            val sbOff = -(sbm.ascent + sbm.descent) / 2f
            canvas.drawText(zodiac.stemBranch.take(1), rect.centerX(), rect.top + 22f * scale + sbOff, sbPaint)
            canvas.drawText(zodiac.stemBranch.drop(1).take(1), rect.centerX(), rect.top + 38f * scale + sbOff, sbPaint)

            // Tiny separator dot
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 140) }
            canvas.drawCircle(rect.centerX(), rect.top + 52f * scale, 1.8f * scale, dotPaint)

            // Main zodiac character (e.g. 羊 / 马)
            val zPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 225 else 240)
                textSize = 24f * scale
                typeface = harmonyBold
                textAlign = Paint.Align.CENTER
            }
            val zm = zPaint.fontMetrics
            canvas.drawText(zodiac.animal, rect.centerX(), rect.top + 76f * scale - (zm.ascent + zm.descent) / 2f, zPaint)

            val yearTagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 165 else 180)
                textSize = 11.5f * scale
                typeface = harmonyBase
                textAlign = Paint.Align.CENTER
            }
            val ym = yearTagPaint.fontMetrics
            canvas.drawText(theme.shortLabel, rect.centerX(), rect.bottom - 16f * scale - (ym.ascent + ym.descent) / 2f, yearTagPaint)
        } else {
            // Refined vertical festival bookmark pill (e.g. 圣 诞 / 清 明)
            val pillW = 38f * scale
            val pillH = 88f * scale
            val rect = RectF(rightEdge - pillW, topY + 8f * scale, rightEdge, topY + 8f * scale + pillH)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 20 else 26)
            }
            canvas.drawRoundRect(rect, 19f * scale, 19f * scale, fill)
            canvas.drawRoundRect(rect, 19f * scale, 19f * scale, sketchStroke(accent, 1.2f * scale, if (theme.isLight) 135 else 155))

            val tPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 210 else 225)
                textSize = 17f * scale
                typeface = harmonyBold
                textAlign = Paint.Align.CENTER
            }
            val tm = tPaint.fontMetrics
            val off = -(tm.ascent + tm.descent) / 2f
            val c1 = theme.shortLabel.take(1)
            val c2 = theme.shortLabel.drop(1).take(1)
            canvas.drawText(c1, rect.centerX(), rect.top + 28f * scale + off, tPaint)
            if (c2.isNotEmpty()) {
                canvas.drawText(c2, rect.centerX(), rect.bottom - 26f * scale + off, tPaint)
            }
        }
    }

    /**
     * Draws the optically-centered 2-character vermilion/gold seal right beside "云腕音乐".
     */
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
        val chars = sealChars.ifBlank { "云腕" }
        val c1 = chars.first().toString()
        val c2 = chars.getOrNull(1)?.toString() ?: ""
        val brandVisualCenterY = brandBaselineY + (brandMetrics.ascent + brandMetrics.descent) / 2f
        val sealW = 30f * scale
        val sealH = 34f * scale
        val sealTop = brandVisualCenterY - sealH / 2f - 1.5f * scale
        val sealRect = RectF(sealLeft, sealTop, sealLeft + sealW, sealTop + sealH)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = sealBgColor
            this.style = Paint.Style.FILL
        }
        canvas.drawRoundRect(sealRect, 5f * scale, 5f * scale, bgPaint)

        val innerRect = RectF(
            sealRect.left + 2.2f * scale,
            sealRect.top + 2.2f * scale,
            sealRect.right - 2.2f * scale,
            sealRect.bottom - 2.2f * scale,
        )
        canvas.drawRoundRect(innerRect, 3.2f * scale, 3.2f * scale, sketchStroke(sealTextColor, 1.0f * scale, 120))

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = sealTextColor
            textSize = (if (c2.isEmpty()) 17f else 13.5f) * scale
            typeface = harmonyBold
            textAlign = Paint.Align.CENTER
        }
        val sm = textPaint.fontMetrics
        val glyphHalfCenter = -(sm.ascent + sm.descent) / 2f
        if (c2.isEmpty()) {
            canvas.drawText(c1, sealRect.centerX(), sealRect.centerY() + glyphHalfCenter, textPaint)
        } else {
            canvas.drawText(c1, sealRect.centerX(), sealRect.top + sealH * 0.29f + glyphHalfCenter, textPaint)
            canvas.drawText(c2, sealRect.centerX(), sealRect.top + sealH * 0.72f + glyphHalfCenter, textPaint)
        }
    }

    // =========================================================================
    // Fine-Line Botanical, Architectural & Seasonal Sketch Illustrations (素描线稿)
    // =========================================================================

    private fun drawGoldLeafSpecks(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, count: Int = 46) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var seed = 8891L
        fun rnd(): Float {
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            return seed.toFloat() / 0x7fffffffL.toFloat()
        }
        for (i in 0 until count) {
            val x = rnd() * w
            val y = rnd() * h
            val r = (1.2f + rnd() * 2.8f) * scale
            p.color = withAlpha(gold, 22 + (rnd() * 42).toInt())
            canvas.save()
            canvas.rotate(rnd() * 60f, x, y)
            canvas.drawRect(x - r, y - r * 0.55f, x + r, y + r * 0.55f, p)
            canvas.restore()
        }
    }

    /** Delicate 6-branch crystalline snowflake sketch (六瓣雪花晶体). */
    private fun drawSnowflakeCrystal(canvas: Canvas, cx: Float, cy: Float, radius: Float, scale: Float, color: Int, alpha: Int) {
        val p = sketchStroke(color, (1.4f * scale).coerceAtLeast(0.9f), alpha)
        val subP = sketchStroke(color, (1.0f * scale).coerceAtLeast(0.7f), (alpha * 0.85f).toInt())
        for (i in 0 until 6) {
            val ang = i * PI / 3.0 - PI / 6.0
            val ex = cx + (cos(ang) * radius).toFloat()
            val ey = cy + (sin(ang) * radius).toFloat()
            canvas.drawLine(cx, cy, ex, ey, p)
            // Two pairs of dendritic side-twigs on each arm
            for (frac in floatArrayOf(0.48f, 0.74f)) {
                val bx = cx + (cos(ang) * radius * frac).toFloat()
                val by = cy + (sin(ang) * radius * frac).toFloat()
                val twigLen = radius * (if (frac < 0.6f) 0.28f else 0.19f)
                for (sign in floatArrayOf(-1f, 1f)) {
                    val ta = ang + sign * PI / 3.2
                    canvas.drawLine(bx, by, bx + (cos(ta) * twigLen).toFloat(), by + (sin(ta) * twigLen).toFloat(), subP)
                }
            }
        }
        canvas.drawCircle(cx, cy, radius * 0.14f, subP)
    }

    /** Sweeping auspicious cloud ribbon (工笔祥云线稿). */
    private fun drawCloudRibbonSketch(canvas: Canvas, cx: Float, cy: Float, span: Float, scale: Float, color: Int, alpha: Int) {
        val path = Path().apply {
            moveTo(cx - span, cy + span * 0.18f)
            cubicTo(cx - span * 0.72f, cy - span * 0.34f, cx - span * 0.22f, cy - span * 0.38f, cx - span * 0.04f, cy - span * 0.04f)
            cubicTo(cx + span * 0.18f, cy - span * 0.42f, cx + span * 0.68f, cy - span * 0.32f, cx + span * 0.92f, cy + span * 0.06f)
            cubicTo(cx + span * 1.12f, cy + span * 0.26f, cx + span * 0.72f, cy + span * 0.38f, cx + span * 0.42f, cy + span * 0.20f)
        }
        drawSketchPath(canvas, path, color, 1.8f * scale, alpha, scale)
        // Secondary trailing wisp
        val wisp = Path().apply {
            moveTo(cx - span * 0.62f, cy + span * 0.30f)
            quadTo(cx - span * 0.10f, cy + span * 0.14f, cx + span * 0.35f, cy + span * 0.32f)
        }
        drawSketchPath(canvas, wisp, color, 1.1f * scale, (alpha * 0.65f).toInt(), scale)
    }

    /** Botanical sketched 5-petal plum blossom with contoured petals & stamens (白描梅花). */
    private fun drawSketchedPlumBlossom(canvas: Canvas, cx: Float, cy: Float, r: Float, scale: Float, strokeColor: Int, fillColor: Int, alpha: Int) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(fillColor, (alpha * 0.38f).toInt()) }
        val line = sketchStroke(strokeColor, 1.3f * scale, alpha)
        for (i in 0 until 5) {
            val ang = i * 2.0 * PI / 5.0 - PI / 2.0
            val px = cx + (cos(ang) * r * 0.62f).toFloat()
            val py = cy + (sin(ang) * r * 0.62f).toFloat()
            canvas.drawCircle(px, py, r * 0.44f, fill)
            canvas.drawCircle(px, py, r * 0.44f, line)
        }
        // Fine stamens radiating from center
        val stamen = sketchStroke(strokeColor, 0.9f * scale, (alpha * 0.9f).toInt())
        for (i in 0 until 6) {
            val ang = i * PI / 3.0
            val sx = cx + (cos(ang) * r * 0.40f).toFloat()
            val sy = cy + (sin(ang) * r * 0.40f).toFloat()
            canvas.drawLine(cx, cy, sx, sy, stamen)
            canvas.drawCircle(sx, sy, 1.4f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(strokeColor, alpha) })
        }
    }

    /** 1. 圣诞 · 冬夜星杉: Sketched evergreen pine bough + bauble ornament + dendritic snowflakes + 8-point star */
    private fun drawChristmasPineSnowflakeSketch(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, berryRed: Int) {
        // Fine-line sketched evergreen pine branch draping from upper-right edge
        val branch = Path().apply {
            moveTo(w.toFloat(), h * 0.08f)
            cubicTo(w * 0.88f, h * 0.14f, w * 0.78f, h * 0.21f, w * 0.68f, h * 0.25f)
        }
        drawSketchPath(canvas, branch, gold, 2.2f * scale, 110, scale)

        // Layered pine needle clusters along the branch (true botanical sketch strokes!)
        val needlePaint = sketchStroke(gold, 1.15f * scale, 82)
        for (i in 0..16) {
            val t = i / 16f
            val bx = w * (1f - 0.31f * t)
            val by = h * (0.085f + 0.165f * t)
            for (n in -3..3) {
                val ang = PI * 0.72 + n * 0.24 + (i % 2) * 0.08
                val len = (24f + (3 - kotlin.math.abs(n)) * 7f) * scale
                canvas.drawLine(bx, by, bx + (cos(ang) * len).toFloat(), by + (sin(ang) * len).toFloat(), needlePaint)
            }
        }

        // Sketched hanging bauble ornament suspended from pine branch (far right, clear of text)
        val ox = w * 0.86f
        val oy = h * 0.29f
        val orad = 26f * scale
        canvas.drawLine(ox, h * 0.16f, ox, oy - orad - 5f * scale, sketchStroke(gold, 1.3f * scale, 115))
        canvas.drawRect(ox - 6f * scale, oy - orad - 6f * scale, ox + 6f * scale, oy - orad, sketchStroke(gold, 1.3f * scale, 120))
        canvas.drawCircle(ox, oy, orad, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(berryRed, 48) })
        canvas.drawCircle(ox, oy, orad, sketchStroke(gold, 1.6f * scale, 125))
        // Cross-hatch shading arc inside ornament
        val hatch = sketchStroke(gold, 0.9f * scale, 65)
        for (k in -2..2) {
            val yOff = k * 7f * scale
            val halfW = kotlin.math.sqrt((orad * orad - yOff * yOff).coerceAtLeast(0f)) * 0.72f
            canvas.drawLine(ox - halfW, oy + yOff, ox + halfW, oy + yOff - 5f * scale, hatch)
        }

        // Bottom-left pine silhouette sketch for visual balance
        val bBranch = Path().apply {
            moveTo(0f, h * 0.88f)
            cubicTo(w * 0.12f, h * 0.84f, w * 0.24f, h * 0.81f, w * 0.34f, h * 0.85f)
        }
        drawSketchPath(canvas, bBranch, gold, 1.8f * scale, 78, scale)
        for (i in 0..12) {
            val t = i / 12f
            val bx = w * (0.02f + 0.30f * t)
            val by = h * (0.875f - 0.045f * sin(t * PI).toFloat())
            for (n in -2..2) {
                val ang = -PI * 0.38 + n * 0.26
                val len = (18f + (2 - kotlin.math.abs(n)) * 6f) * scale
                canvas.drawLine(bx, by, bx + (cos(ang) * len).toFloat(), by + (sin(ang) * len).toFloat(), sketchStroke(gold, 1.0f * scale, 62))
            }
        }

        // Crisp crystalline 6-branch snowflakes
        drawSnowflakeCrystal(canvas, w * 0.14f, h * 0.74f, 34f * scale, scale, gold, 84)
        drawSnowflakeCrystal(canvas, w * 0.84f, h * 0.76f, 44f * scale, scale, gold, 76)
        drawSnowflakeCrystal(canvas, w * 0.74f, h * 0.84f, 22f * scale, scale, gold, 62)
        drawSnowflakeCrystal(canvas, w * 0.22f, h * 0.18f, 18f * scale, scale, gold, 45)
    }

    /** 2. 除夕 · 守岁华灯: Architectural upturned palace eaves sketch (飞檐) + detailed hexagonal lantern */
    private fun drawChuxiEavesAndLanternSketch(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, red: Int) {
        drawGoldLeafSpecks(canvas, w, h, scale, gold, 42)
        // Architectural sketched upturned palace eaves in bottom-right / lower horizon
        val eaves = Path().apply {
            moveTo(w * 0.56f, h * 0.84f)
            cubicTo(w * 0.72f, h * 0.83f, w * 0.86f, h * 0.79f, w * 0.98f, h * 0.72f)
        }
        val eavesLower = Path().apply {
            moveTo(w * 0.60f, h * 0.87f)
            cubicTo(w * 0.74f, h * 0.86f, w * 0.87f, h * 0.82f, w * 0.96f, h * 0.76f)
        }
        drawSketchPath(canvas, eaves, gold, 2.2f * scale, 115, scale)
        drawSketchPath(canvas, eavesLower, gold, 1.4f * scale, 82, scale)
        // Roof tile ridge hatching
        for (i in 0..8) {
            val rx = w * (0.62f + i * 0.038f)
            val ry = h * (0.855f - i * 0.012f)
            canvas.drawLine(rx, ry, rx + 8f * scale, ry - 14f * scale, sketchStroke(gold, 1.0f * scale, 64))
        }

        // Detailed hexagonal palace lantern hanging under eaves tip
        val lx = w * 0.86f
        val ly = h * 0.73f
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                lx, ly, 165f * scale,
                withAlpha(gold, 78), AndroidColor.TRANSPARENT, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(lx, ly, 165f * scale, glow)
        canvas.drawLine(lx, h * 0.64f, lx, ly - 44f * scale, sketchStroke(gold, 1.6f * scale, 130))
        // Hexagonal carved frame
        val hex = Path().apply {
            moveTo(lx - 26f * scale, ly - 40f * scale)
            lineTo(lx + 26f * scale, ly - 40f * scale)
            lineTo(lx + 40f * scale, ly)
            lineTo(lx + 26f * scale, ly + 40f * scale)
            lineTo(lx - 26f * scale, ly + 40f * scale)
            lineTo(lx - 40f * scale, ly)
            close()
        }
        canvas.drawPath(hex, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(red, 72) })
        drawSketchPath(canvas, hex, gold, 1.8f * scale, 140, scale)
        // Inner lantern ribs
        canvas.drawLine(lx - 14f * scale, ly - 40f * scale, lx - 14f * scale, ly + 40f * scale, sketchStroke(gold, 1.1f * scale, 95))
        canvas.drawLine(lx + 14f * scale, ly - 40f * scale, lx + 14f * scale, ly + 40f * scale, sketchStroke(gold, 1.1f * scale, 95))
        // Flowing silk tassel
        for (dx in floatArrayOf(-6f, 0f, 6f)) {
            val tPath = Path().apply {
                moveTo(lx + dx * scale, ly + 42f * scale)
                quadTo(lx + (dx - 4f) * scale, ly + 72f * scale, lx + (dx + 3f) * scale, ly + 98f * scale)
            }
            drawSketchPath(canvas, tPath, gold, 1.2f * scale, 105, scale)
        }
        drawCloudRibbonSketch(canvas, w * 0.22f, h * 0.82f, 95f * scale, scale, gold, 70)
    }

    /** 3. 春节 · 岁朝迎春: Gnarled ink-sketch plum branch (老干红梅) + auspicious clouds + gold-fleck Xuan paper */
    private fun drawSpringPlumAndCloudSketch(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, blossomColor: Int) {
        drawGoldLeafSpecks(canvas, w, h, scale, gold, 58)
        // Gnarled plum branch curving gracefully from lower-left margin
        val mainBranch = Path().apply {
            moveTo(0f, h * 0.87f)
            cubicTo(w * 0.14f, h * 0.81f, w * 0.22f, h * 0.77f, w * 0.36f, h * 0.72f)
        }
        val twig1 = Path().apply {
            moveTo(w * 0.16f, h * 0.80f)
            quadTo(w * 0.20f, h * 0.73f, w * 0.27f, h * 0.69f)
        }
        val twig2 = Path().apply {
            moveTo(w * 0.24f, h * 0.76f)
            quadTo(w * 0.31f, h * 0.78f, w * 0.40f, h * 0.77f)
        }
        drawSketchPath(canvas, mainBranch, gold, 3.0f * scale, 125, scale)
        drawSketchPath(canvas, twig1, gold, 1.8f * scale, 105, scale)
        drawSketchPath(canvas, twig2, gold, 1.5f * scale, 95, scale)

        drawSketchedPlumBlossom(canvas, w * 0.27f, h * 0.69f, 18f * scale, scale, gold, blossomColor, 130)
        drawSketchedPlumBlossom(canvas, w * 0.36f, h * 0.72f, 15f * scale, scale, gold, blossomColor, 120)
        drawSketchedPlumBlossom(canvas, w * 0.17f, h * 0.81f, 13f * scale, scale, gold, blossomColor, 110)
        drawSketchedPlumBlossom(canvas, w * 0.40f, h * 0.77f, 11f * scale, scale, gold, blossomColor, 105)

        drawCloudRibbonSketch(canvas, w * 0.78f, h * 0.79f, 105f * scale, scale, gold, 78)
        drawCloudRibbonSketch(canvas, w * 0.68f, h * 0.26f, 68f * scale, scale, gold, 45)
    }

    /** 4. 元宵 · 上元花灯: Luminous full moon + sketched sky lanterns drifting over misty tiled roofs */
    private fun drawLanternFestivalSketch(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, amber: Int) {
        val mx = w * 0.79f
        val my = h * 0.23f
        canvas.drawCircle(
            mx, my, 195f * scale,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(mx, my, 195f * scale, withAlpha(gold, 68), AndroidColor.TRANSPARENT, Shader.TileMode.CLAMP)
            },
        )
        canvas.drawCircle(mx, my, 76f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 34) })
        canvas.drawCircle(mx, my, 76f * scale, sketchStroke(gold, 1.3f * scale, 82))

        // Sketched floating sky lanterns (孔明灯)
        for ((lx, ly, sz) in listOf(
            Triple(w * 0.18f, h * 0.74f, 24f),
            Triple(w * 0.84f, h * 0.72f, 28f),
            Triple(w * 0.70f, h * 0.82f, 17f),
        )) {
            val s = sz * scale
            canvas.drawCircle(
                lx, ly, s * 2.5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(lx, ly, s * 2.5f, withAlpha(amber, 55), AndroidColor.TRANSPARENT, Shader.TileMode.CLAMP)
                },
            )
            val body = Path().apply {
                moveTo(lx - s * 0.65f, ly + s)
                quadTo(lx - s, ly - s * 0.2f, lx - s * 0.6f, ly - s)
                quadTo(lx, ly - s * 1.25f, lx + s * 0.6f, ly - s)
                quadTo(lx + s, ly - s * 0.2f, lx + s * 0.65f, ly + s)
                close()
            }
            canvas.drawPath(body, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(amber, 42) })
            drawSketchPath(canvas, body, gold, 1.4f * scale, 120, scale)
            canvas.drawLine(lx, ly - s * 1.1f, lx, ly + s, sketchStroke(gold, 0.9f * scale, 70))
        }
        drawCloudRibbonSketch(canvas, w * 0.76f, h * 0.29f, 88f * scale, scale, gold, 64)
    }

    /** 5. 中秋 · 桂魄蟾宫: Large pale-gold full moon + fine-line botanical osmanthus branch (工笔桂枝) */
    private fun drawMidAutumnMoonOsmanthusSketch(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, warmGold: Int) {
        val mx = w * 0.78f
        val my = h * 0.24f
        canvas.drawCircle(
            mx, my, 235f * scale,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(mx, my, 235f * scale, withAlpha(gold, 66), AndroidColor.TRANSPARENT, Shader.TileMode.CLAMP)
            },
        )
        canvas.drawCircle(mx, my, 92f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 42) })
        canvas.drawCircle(mx, my, 92f * scale, sketchStroke(gold, 1.4f * scale, 88))
        drawCloudRibbonSketch(canvas, mx - 42f * scale, my + 62f * scale, 82f * scale, scale, gold, 74)

        // Botanical sketched osmanthus twig curving from right edge in lower third
        val stem = Path().apply {
            moveTo(w.toFloat(), h * 0.74f)
            cubicTo(w * 0.88f, h * 0.76f, w * 0.78f, h * 0.80f, w * 0.66f, h * 0.83f)
        }
        drawSketchPath(canvas, stem, gold, 2.0f * scale, 118, scale)
        // Pairs of lanceolate osmanthus leaves with midrib
        for ((lx, ly, ang) in listOf(
            Triple(w * 0.88f, h * 0.76f, -0.55),
            Triple(w * 0.84f, h * 0.78f, 0.85),
            Triple(w * 0.76f, h * 0.80f, -0.45),
            Triple(w * 0.72f, h * 0.82f, 0.75),
        )) {
            drawSketchedLeaf(canvas, lx, ly, 42f * scale, 13f * scale, ang, scale, gold, 96)
        }
        // Clusters of tiny 4-petal golden osmanthus florets
        val floretPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(warmGold, 125) }
        for ((fx, fy) in listOf(
            w * 0.81f to h * 0.77f, w * 0.79f to h * 0.785f, w * 0.825f to h * 0.788f,
            w * 0.71f to h * 0.805f, w * 0.685f to h * 0.82f,
        )) {
            for (k in 0 until 4) {
                val a = k * PI / 2.0
                canvas.drawCircle(fx + (cos(a) * 4.5f * scale).toFloat(), fy + (sin(a) * 4.5f * scale).toFloat(), 2.6f * scale, floretPaint)
            }
        }
    }

    /** 6. 重阳 · 登高秋菊: 3-layer ink-wash autumn mountains + fine-line botanical chrysanthemum (白描秋菊) */
    private fun drawDoubleNinthChrysanthemumSketch(canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, ochre: Int, vermilion: Int) {
        // 3 layered translucent ink-wash mountain ridges at bottom
        val ridges = listOf(
            Triple(0.84f, 0.77f, 18),
            Triple(0.88f, 0.81f, 26),
            Triple(0.92f, 0.86f, 34),
        )
        for ((i, r) in ridges.withIndex()) {
            val path = Path().apply {
                moveTo(0f, h * r.first)
                cubicTo(w * 0.25f, h * (r.second + i * 0.01f), w * 0.48f, h * (r.first + 0.03f), w * 0.72f, h * r.second)
                cubicTo(w * 0.86f, h * (r.second - 0.03f), w * 0.94f, h * r.first, w.toFloat(), h * (r.second + 0.02f))
                lineTo(w.toFloat(), h.toFloat())
                lineTo(0f, h.toFloat())
                close()
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(ochre, r.third) })
            drawSketchPath(canvas, path, ink, 1.2f * scale, r.third + 24, scale)
        }

        // Botanical fine-line sketched chrysanthemum in lower-right
        val cx = w * 0.82f
        val cy = h * 0.74f
        val stem = Path().apply {
            moveTo(cx, cy + 16f * scale)
            quadTo(cx + 12f * scale, cy + 72f * scale, cx + 38f * scale, cy + 135f * scale)
        }
        drawSketchPath(canvas, stem, ink, 1.8f * scale, 108, scale)
        drawSketchedLeaf(canvas, cx + 10f * scale, cy + 64f * scale, 40f * scale, 14f * scale, 2.5, scale, ink, 88)

        // Two concentric rings of slender curved chrysanthemum petals
        for (ring in 0..1) {
            val count = if (ring == 0) 18 else 12
            val len = (if (ring == 0) 56f else 34f) * scale
            val alpha = if (ring == 0) 105 else 130
            for (i in 0 until count) {
                val ang = i * 2.0 * PI / count + ring * 0.16
                val p = Path().apply {
                    moveTo(cx, cy)
                    val mx = cx + (cos(ang - 0.12) * len * 0.58f).toFloat()
                    val my = cy + (sin(ang - 0.12) * len * 0.58f).toFloat()
                    val ex = cx + (cos(ang) * len).toFloat()
                    val ey = cy + (sin(ang) * len).toFloat()
                    val rx = cx + (cos(ang + 0.12) * len * 0.58f).toFloat()
                    val ry = cy + (sin(ang + 0.12) * len * 0.58f).toFloat()
                    quadTo(mx, my, ex, ey)
                    quadTo(rx, ry, cx, cy)
                }
                canvas.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(ochre, 20) })
                canvas.drawPath(p, sketchStroke(ink, 1.15f * scale, alpha))
            }
        }
        // Dogwood (茱萸) vermilion accent berries on lower-left
        val berryP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(vermilion, 130) }
        for ((bx, by, br) in listOf(Triple(w * 0.14f, h * 0.78f, 4.8f), Triple(w * 0.165f, h * 0.795f, 4.0f), Triple(w * 0.15f, h * 0.81f, 3.6f))) {
            canvas.drawCircle(bx, by, br * scale, berryP)
        }
    }

    /** 7. 端午 · 青艾江波: Ink-sketch bamboo culms with nodes & sharp leaves + traditional sea wave arcs */
    private fun drawDragonBoatBambooWavesSketch(canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, green: Int) {
        // Bamboo stalks on right edge
        val stalks = listOf(w * 0.89f to 0.62f, w * 0.94f to 0.52f)
        for ((sx, topFrac) in stalks) {
            val topY = h * topFrac
            val botY = h.toFloat()
            canvas.drawLine(sx, topY, sx - 16f * scale, botY, sketchStroke(green, 3.0f * scale, 96))
            // Bamboo nodes
            var ny = topY + 60f * scale
            while (ny < botY - 40f * scale) {
                val nx = sx - 16f * scale * ((ny - topY) / (botY - topY))
                canvas.drawLine(nx - 6f * scale, ny, nx + 6f * scale, ny - 2f * scale, sketchStroke(ink, 1.8f * scale, 110))
                ny += 74f * scale
            }
            // Sharp bamboo leaf clusters (撇捺竹叶)
            for (ang in listOf(2.45, 2.75, 3.05)) {
                drawSketchedLeaf(canvas, sx - 4f * scale, topY + 62f * scale, 54f * scale, 9f * scale, ang, scale, green, 108)
            }
        }
        // Traditional concentric wave arcs (海水纹) along bottom
        val waveP = sketchStroke(green, 1.25f * scale, 54)
        val rStep = 64f * scale
        for (row in 0..1) {
            val cy = h * (0.90f + row * 0.04f)
            var cx = if (row == 0) 0f else rStep * 0.5f
            while (cx < w + rStep) {
                for (ring in 1..3) {
                    val rr = rStep * 0.22f * ring
                    canvas.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), 180f, 180f, false, waveP)
                }
                cx += rStep
            }
        }
    }

    /** 8. 清明 · 烟雨杏花: Sweeping weeping willow strands + gentle diagonal rain + water ripples */
    private fun drawQingmingWillowRainSketch(canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, celadon: Int, blossom: Int) {
        // Cascading weeping willow strands from upper-right
        for (i in 0..3) {
            val startX = w * (0.76f + i * 0.06f)
            val strand = Path().apply {
                moveTo(startX, 0f)
                cubicTo(startX - 18f * scale, h * 0.14f, startX - 42f * scale, h * 0.24f, startX - 66f * scale, h * 0.34f + i * 28f * scale)
            }
            drawSketchPath(canvas, strand, celadon, 1.4f * scale, 78, scale)
            for (k in 1..4) {
                val frac = k / 5f
                val lx = startX - 62f * scale * frac
                val ly = (h * 0.34f + i * 28f * scale) * frac
                drawSketchedLeaf(canvas, lx, ly, 20f * scale, 4.5f * scale, 2.2 + (k % 2) * 0.4, scale, celadon, 74)
            }
        }
        // Fine diagonal rain lines
        val rain = sketchStroke(celadon, 1.0f * scale, 36)
        for (i in 0 until 22) {
            val rx = ((i * 173 + 60) % 1000) / 1000f * w
            val ry = ((i * 293 + 80) % 1000) / 1000f * h
            canvas.drawLine(rx, ry, rx - 16f * scale, ry + 48f * scale, rain)
        }
        // Subtle water ripple ovals at bottom-left
        val rip = sketchStroke(ink, 1.1f * scale, 42)
        for (r in floatArrayOf(28f, 52f, 78f)) {
            canvas.drawOval(RectF(w * 0.18f - r * scale, h * 0.85f - r * 0.26f * scale, w * 0.18f + r * scale, h * 0.85f + r * 0.26f * scale), rip)
        }
        drawSketchedPlumBlossom(canvas, w * 0.82f, h * 0.80f, 12f * scale, scale, blossom, blossom, 92)
    }

    /** 9. 七夕 · 星汉流云: Sweeping Milky Way stardust ribbon + constellation lines + sketched magpies */
    private fun drawQixiStarRiverSketch(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, rose: Int) {
        drawGoldLeafSpecks(canvas, w, h, scale, gold, 55)
        // Constellation geometry lines in upper-right
        val pts = listOf(w * 0.72f to h * 0.16f, w * 0.80f to h * 0.21f, w * 0.87f to h * 0.18f, w * 0.83f to h * 0.27f)
        val lineP = sketchStroke(gold, 1.0f * scale, 65)
        for (i in 0 until pts.lastIndex) {
            canvas.drawLine(pts[i].first, pts[i].second, pts[i + 1].first, pts[i + 1].second, lineP)
        }
        val starFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 150) }
        pts.forEach { (px, py) -> canvas.drawCircle(px, py, 3.2f * scale, starFill) }
        drawCloudRibbonSketch(canvas, w * 0.24f, h * 0.82f, 102f * scale, scale, rose, 68)
        drawCloudRibbonSketch(canvas, w * 0.78f, h * 0.76f, 88f * scale, scale, gold, 62)
    }

    /** 10. 冬至 · 岁寒寒梅: Traditional ice-crack lattice corner + winter plum branch + snowflakes */
    private fun drawWinterSolsticePlumSnowSketch(canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, red: Int, slate: Int) {
        // Subtle ice-crack lattice (冰裂纹) in bottom-left corner
        val iceP = sketchStroke(slate, 1.1f * scale, 48)
        val cracks = listOf(
            (0f to h * 0.80f) to (w * 0.14f to h * 0.84f),
            (w * 0.14f to h * 0.84f) to (w * 0.22f to h * 0.94f),
            (w * 0.14f to h * 0.84f) to (w * 0.06f to h * 0.96f),
            (w * 0.22f to h * 0.94f) to (w * 0.34f to h * 0.92f),
        )
        cracks.forEach { (a, b) -> canvas.drawLine(a.first, a.second, b.first, b.second, iceP) }

        val branch = Path().apply {
            moveTo(w.toFloat(), h * 0.72f)
            cubicTo(w * 0.88f, h * 0.77f, w * 0.80f, h * 0.81f, w * 0.70f, h * 0.83f)
        }
        drawSketchPath(canvas, branch, ink, 2.4f * scale, 105, scale)
        drawSketchedPlumBlossom(canvas, w * 0.82f, h * 0.79f, 15f * scale, scale, red, red, 130)
        drawSketchedPlumBlossom(canvas, w * 0.74f, h * 0.82f, 12f * scale, scale, red, red, 118)
        drawSnowflakeCrystal(canvas, w * 0.18f, h * 0.76f, 26f * scale, scale, slate, 70)
    }

    /** 11. 元旦 · 岁启新章: Dawn sun rising over sketched mountain peaks with fine sunrays */
    private fun drawNewYearDawnMountainSketch(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, coral: Int) {
        val sx = w * 0.50f
        val sy = h * 0.84f
        canvas.drawCircle(
            sx, sy, 230f * scale,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(sx, sy, 230f * scale, withAlpha(coral, 64), AndroidColor.TRANSPARENT, Shader.TileMode.CLAMP)
            },
        )
        canvas.drawCircle(sx, sy, 68f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 42) })
        canvas.drawCircle(sx, sy, 68f * scale, sketchStroke(gold, 1.5f * scale, 96))
        // Fine engraved sunrise rays
        val rayP = sketchStroke(gold, 1.0f * scale, 48)
        for (i in 0..8) {
            val ang = PI + i * (PI / 8.0)
            canvas.drawLine(
                sx + (cos(ang) * 82f * scale).toFloat(),
                sy + (sin(ang) * 82f * scale).toFloat(),
                sx + (cos(ang) * 145f * scale).toFloat(),
                sy + (sin(ang) * 145f * scale).toFloat(),
                rayP,
            )
        }
        val ridge = Path().apply {
            moveTo(0f, h * 0.89f)
            cubicTo(w * 0.25f, h * 0.83f, w * 0.44f, h * 0.88f, w * 0.68f, h * 0.82f)
            cubicTo(w * 0.84f, h * 0.79f, w * 0.94f, h * 0.85f, w.toFloat(), h * 0.84f)
            lineTo(w.toFloat(), h.toFloat())
            lineTo(0f, h.toFloat())
            close()
        }
        canvas.drawPath(ridge, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 18) })
        drawSketchPath(canvas, ridge, gold, 1.4f * scale, 78, scale)
        drawGoldLeafSpecks(canvas, w, h, scale, gold, 32)
    }

    /** Botanical sketched pointed leaf with central midrib vein. */
    private fun drawSketchedLeaf(
        canvas: Canvas,
        x: Float,
        y: Float,
        length: Float,
        halfWidth: Float,
        angleRad: Double,
        scale: Float,
        color: Int,
        alpha: Int,
    ) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(Math.toDegrees(angleRad).toFloat())
        val leaf = Path().apply {
            moveTo(0f, 0f)
            quadTo(length * 0.45f, -halfWidth, length, 0f)
            quadTo(length * 0.45f, halfWidth, 0f, 0f)
        }
        canvas.drawPath(leaf, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = withAlpha(color, (alpha * 0.18f).toInt()) })
        canvas.drawPath(leaf, sketchStroke(color, 1.25f * scale, alpha))
        canvas.drawLine(0f, 0f, length * 0.88f, 0f, sketchStroke(color, 0.85f * scale, (alpha * 0.72f).toInt()))
        canvas.restore()
    }
}
