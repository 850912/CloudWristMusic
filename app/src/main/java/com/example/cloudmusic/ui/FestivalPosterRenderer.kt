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
 * Procedural Eastern-aesthetic vector renderer for Festival Limited lyric posters.
 * Draws layered Xuan-paper textures, ink-wash mountains, palace lanterns, full-moon osmanthus,
 * chrysanthemums, plum snow, festive stars, and bespoke yearly zodiac medallions without cluttering lyrics.
 */
internal object FestivalPosterRenderer {

    fun parseColorSafe(hex: String, fallback: Int): Int =
        runCatching { AndroidColor.parseColor(hex) }.getOrDefault(fallback)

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

        // 1. Base gradient
        val grad = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width * 0.15f, height.toFloat(),
                intArrayOf(cTop, cMid, cBot),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), grad)

        // 2. Subtle atmospheric glow & paper grain
        val topGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.82f, height * 0.16f, width * 0.72f,
                intArrayOf(
                    AndroidColor.argb(if (theme.isLight) 30 else 44, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent)),
                    AndroidColor.TRANSPARENT,
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), topGlow)

        if (theme.isLight) {
            val fiber = Paint().apply {
                color = AndroidColor.argb(9, 100, 84, 66)
                strokeWidth = scale.coerceAtLeast(1f)
            }
            val step = (15f * scale).coerceAtLeast(10f)
            var y = step
            while (y < height) {
                canvas.drawLine(0f, y, width.toFloat(), y, fiber)
                y += step
            }
        }

        // 3. Festival-specific Eastern vector motif
        when (theme.motif) {
            "LANTERN_PALACE" -> drawPalaceLanterns(canvas, width, height, scale, accent, accent2)
            "SPRING_CLOUD_ZODIAC" -> drawSpringCloudsAndGoldFleck(canvas, width, height, scale, accent, accent2)
            "UPPER_LANTERN_MOON" -> drawUpperLanternMoon(canvas, width, height, scale, accent, accent2)
            "WILLOW_RAIN" -> drawWillowRain(canvas, width, height, scale, accent, accent2)
            "BAMBOO_WAVES" -> drawBambooWaves(canvas, width, height, scale, accent)
            "STAR_RIVER_MAGPIE" -> drawStarRiver(canvas, width, height, scale, accent, accent2)
            "FULL_MOON_OSMANTHUS" -> drawFullMoonOsmanthus(canvas, width, height, scale, accent)
            "CHRYSANTHEMUM_MOUNTAIN" -> drawChrysanthemumMountain(canvas, width, height, scale, accent, accent2)
            "PLUM_SNOW" -> drawPlumSnow(canvas, width, height, scale, accent, accent2)
            "PINE_SNOW_STAR" -> drawChristmasPineStars(canvas, width, height, scale, accent)
            else -> drawDawnSunrise(canvas, width, height, scale, accent, accent2)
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
        val radius = 28f * scale
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (1.8f * scale).coerceAtLeast(1f)
            color = AndroidColor.argb(if (theme.isLight) 62 else 78, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent))
        }
        canvas.drawRoundRect(outerRect, radius, radius, outerPaint)

        val innerInset = inset + 9f * scale
        val innerRect = RectF(innerInset, innerInset, width - innerInset, height - innerInset)
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (1.0f * scale).coerceAtLeast(0.8f)
            color = AndroidColor.argb(if (theme.isLight) 34 else 42, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent))
        }
        canvas.drawRoundRect(innerRect, 20f * scale, 20f * scale, innerPaint)
    }

    /**
     * Draws an authentic Eastern annual zodiac + festival tag medallion in the top-right safe area
     * (e.g., "丁未·羊" + auspicious phrase), keeping lyrics & cover completely unobstructed.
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
        val rightX = width - 86f * scale
        val topY = 92f * scale

        if (theme.includeZodiacBadge) {
            val radius = 34f * scale
            val cx = rightX - radius
            val cy = topY + radius
            // Soft cloud-halo glow behind zodiac medallion
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, radius * 1.65f,
                    AndroidColor.argb(if (theme.isLight) 38 else 52, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent)),
                    AndroidColor.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(cx, cy, radius * 1.65f, halo)

            // Double ceremonial ring
            val ringOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (1.8f * scale).coerceAtLeast(1f)
                color = AndroidColor.argb(if (theme.isLight) 170 else 190, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent))
            }
            canvas.drawCircle(cx, cy, radius, ringOuter)
            val ringInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (1.0f * scale).coerceAtLeast(0.8f)
                color = AndroidColor.argb(if (theme.isLight) 90 else 105, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent))
            }
            canvas.drawCircle(cx, cy, radius - 4.5f * scale, ringInner)

            // Zodiac character centered optically
            val zPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = ringOuter.color
                textSize = 26f * scale
                typeface = harmonyBold
                textAlign = Paint.Align.CENTER
            }
            val zm = zPaint.fontMetrics
            val zCenter = -(zm.ascent + zm.descent) / 2f
            canvas.drawText(zodiac.animal, cx, cy - 5f * scale + zCenter, zPaint)

            // Sexagenary stem-branch beneath animal inside ring (e.g. 丁未)
            val sbPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = AndroidColor.argb(if (theme.isLight) 155 else 175, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent))
                textSize = 11.5f * scale
                typeface = harmonyBase
                textAlign = Paint.Align.CENTER
            }
            val sbm = sbPaint.fontMetrics
            canvas.drawText(zodiac.stemBranch, cx, cy + 16f * scale - (sbm.ascent + sbm.descent) / 2f, sbPaint)

            // Subtle vertical festival label just below medallion
            val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = AndroidColor.argb(if (theme.isLight) 140 else 155, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent))
                textSize = 15f * scale
                typeface = harmonyBase
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("${theme.shortLabel}限定", cx, cy + radius + 22f * scale, tagPaint)
        } else {
            // Non-zodiac festivals: refined vertical capsule tag in top-right
            val tagText = "${theme.shortLabel}限定"
            val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = AndroidColor.argb(if (theme.isLight) 175 else 195, AndroidColor.red(accent), AndroidColor.green(accent), AndroidColor.blue(accent))
                textSize = 18f * scale
                typeface = harmonyBold
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(tagText, rightX, topY + 24f * scale, tagPaint)
        }
    }

    /**
     * Draws the optically-centered 2-character seal right beside "云腕音乐".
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
        val innerFrame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(120, AndroidColor.red(sealTextColor), AndroidColor.green(sealTextColor), AndroidColor.blue(sealTextColor))
            this.style = Paint.Style.STROKE
            strokeWidth = (1.0f * scale).coerceAtLeast(0.8f)
        }
        canvas.drawRoundRect(innerRect, 3.2f * scale, 3.2f * scale, innerFrame)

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

    // --- Procedural Eastern Vector Motifs ---

    private fun drawGoldFlecks(canvas: Canvas, width: Int, height: Int, scale: Float, gold: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var seed = 1337L
        fun nextRand(): Float {
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            return seed.toFloat() / 0x7fffffffL.toFloat()
        }
        for (i in 0 until 54) {
            val x = nextRand() * width
            val y = nextRand() * height
            val r = (1.4f + nextRand() * 3.4f) * scale
            val a = (22 + (nextRand() * 48).toInt()).coerceIn(18, 75)
            p.color = AndroidColor.argb(a, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold))
            if (i % 3 == 0) {
                canvas.save()
                canvas.rotate(nextRand() * 45f, x, y)
                canvas.drawRect(x - r, y - r * 0.6f, x + r, y + r * 0.6f, p)
                canvas.restore()
            } else {
                canvas.drawCircle(x, y, r * 0.65f, p)
            }
        }
    }

    private fun drawCloudScroll(canvas: Canvas, cx: Float, cy: Float, radius: Float, scale: Float, paint: Paint) {
        val path = Path().apply {
            moveTo(cx - radius * 1.4f, cy + radius * 0.25f)
            cubicTo(cx - radius * 0.9f, cy - radius * 0.45f, cx - radius * 0.2f, cy - radius * 0.55f, cx + radius * 0.1f, cy - radius * 0.05f)
            cubicTo(cx + radius * 0.45f, cy - radius * 0.45f, cx + radius * 1.05f, cy - radius * 0.25f, cx + radius * 1.35f, cy + radius * 0.2f)
        }
        paint.strokeWidth = (2.2f * scale).coerceAtLeast(1.2f)
        canvas.drawPath(path, paint)
    }

    private fun drawPalaceLanterns(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, red: Int) {
        drawGoldFlecks(canvas, w, h, scale, gold)
        // Warm lantern glow top-right
        val lx = w * 0.84f
        val ly = h * 0.24f
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                lx, ly, 180f * scale,
                AndroidColor.argb(72, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold)),
                AndroidColor.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(lx, ly, 180f * scale, glow)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(120, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold))
            this.style = Paint.Style.STROKE
            strokeWidth = (2.2f * scale).coerceAtLeast(1.2f)
        }
        // Cord from top frame
        canvas.drawLine(lx, 42f * scale, lx, ly - 52f * scale, linePaint)
        // Lantern oval body
        val body = RectF(lx - 44f * scale, ly - 52f * scale, lx + 44f * scale, ly + 44f * scale)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(58, AndroidColor.red(red), AndroidColor.green(red), AndroidColor.blue(red))
        }
        canvas.drawOval(body, fillPaint)
        canvas.drawOval(body, linePaint)
        canvas.drawOval(RectF(lx - 22f * scale, ly - 52f * scale, lx + 22f * scale, ly + 44f * scale), linePaint)
        // Tassel
        canvas.drawLine(lx, ly + 44f * scale, lx, ly + 96f * scale, linePaint)
        canvas.drawLine(lx - 8f * scale, ly + 56f * scale, lx - 12f * scale, ly + 90f * scale, linePaint)
        canvas.drawLine(lx + 8f * scale, ly + 56f * scale, lx + 12f * scale, ly + 90f * scale, linePaint)
    }

    private fun drawSpringCloudsAndGoldFleck(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, accent2: Int) {
        drawGoldFlecks(canvas, w, h, scale, gold)
        val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(52, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold))
            this.style = Paint.Style.STROKE
        }
        drawCloudScroll(canvas, w * 0.22f, h * 0.84f, 68f * scale, scale, cloudPaint)
        drawCloudScroll(canvas, w * 0.78f, h * 0.76f, 54f * scale, scale, cloudPaint)
        // Subtle auspicious plum blossoms lower-left
        val blossomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(45, AndroidColor.red(accent2), AndroidColor.green(accent2), AndroidColor.blue(accent2))
        }
        for ((bx, by, br) in listOf(Triple(w * 0.14f, h * 0.78f, 12f), Triple(w * 0.19f, h * 0.81f, 9f), Triple(w * 0.11f, h * 0.83f, 8f))) {
            drawPlumFlower(canvas, bx, by, br * scale, blossomPaint)
        }
    }

    private fun drawUpperLanternMoon(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, amber: Int) {
        // Luminous full moon
        val mx = w * 0.78f
        val my = h * 0.20f
        val moonGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                mx, my, 210f * scale,
                AndroidColor.argb(66, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold)),
                AndroidColor.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(mx, my, 210f * scale, moonGlow)
        val moonDisc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(38, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold))
        }
        canvas.drawCircle(mx, my, 86f * scale, moonDisc)

        // Floating sky lanterns
        val lanternPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(56, AndroidColor.red(amber), AndroidColor.green(amber), AndroidColor.blue(amber))
        }
        for ((x, y, s) in listOf(
            Triple(w * 0.18f, h * 0.72f, 22f),
            Triple(w * 0.84f, h * 0.66f, 18f),
            Triple(w * 0.30f, h * 0.84f, 14f),
        )) {
            canvas.drawRoundRect(RectF(x - s * scale, y - s * 1.2f * scale, x + s * scale, y + s * scale), 8f * scale, 8f * scale, lanternPaint)
        }
    }

    private fun drawFullMoonOsmanthus(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int) {
        val mx = w * 0.80f
        val my = h * 0.21f
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                mx, my, 240f * scale,
                AndroidColor.argb(64, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold)),
                AndroidColor.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(mx, my, 240f * scale, halo)
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(42, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold))
        }
        canvas.drawCircle(mx, my, 96f * scale, moon)

        // Subtle cloud ribbons across moon edge
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(46, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold))
            this.style = Paint.Style.STROKE
        }
        drawCloudScroll(canvas, mx - 40f * scale, my + 78f * scale, 56f * scale, scale, cloud)
        // Osmanthus golden petals drifting lower-left
        val petal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(54, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold))
        }
        for ((px, py, pr) in listOf(
            Triple(w * 0.14f, h * 0.76f, 5f),
            Triple(w * 0.18f, h * 0.79f, 4f),
            Triple(w * 0.22f, h * 0.75f, 3.5f),
            Triple(w * 0.76f, h * 0.78f, 4.5f),
            Triple(w * 0.82f, h * 0.74f, 3.5f),
        )) {
            canvas.drawCircle(px, py, pr * scale, petal)
        }
    }

    private fun drawChrysanthemumMountain(canvas: Canvas, w: Int, h: Int, scale: Float, ochre: Int, vermilion: Int) {
        // Soft ink-wash distant autumn mountain silhouette at bottom
        val mPath = Path().apply {
            moveTo(0f, h * 0.86f)
            cubicTo(w * 0.24f, h * 0.78f, w * 0.44f, h * 0.88f, w * 0.68f, h * 0.80f)
            cubicTo(w * 0.84f, h * 0.75f, w * 0.94f, h * 0.82f, w.toFloat(), h * 0.79f)
            lineTo(w.toFloat(), h.toFloat())
            lineTo(0f, h.toFloat())
            close()
        }
        val mPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(26, AndroidColor.red(ochre), AndroidColor.green(ochre), AndroidColor.blue(ochre))
        }
        canvas.drawPath(mPath, mPaint)

        // Line-art autumn chrysanthemum blossom in lower-right
        val cx = w * 0.84f
        val cy = h * 0.76f
        val petalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(56, AndroidColor.red(ochre), AndroidColor.green(ochre), AndroidColor.blue(ochre))
            this.style = Paint.Style.STROKE
            strokeWidth = (1.8f * scale).coerceAtLeast(1f)
        }
        for (i in 0 until 14) {
            val ang = (i * 2.0 * PI / 14.0)
            val ex = cx + (cos(ang) * 48f * scale).toFloat()
            val ey = cy + (sin(ang) * 48f * scale).toFloat()
            canvas.drawLine(cx, cy, ex, ey, petalPaint)
            canvas.drawCircle(ex, ey, 4f * scale, petalPaint)
        }
        // Subtle dogwood (茱萸) vermilion berries
        val berry = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(65, AndroidColor.red(vermilion), AndroidColor.green(vermilion), AndroidColor.blue(vermilion))
        }
        canvas.drawCircle(w * 0.14f, h * 0.80f, 5f * scale, berry)
        canvas.drawCircle(w * 0.16f, h * 0.82f, 4f * scale, berry)
    }

    private fun drawBambooWaves(canvas: Canvas, w: Int, h: Int, scale: Float, green: Int) {
        val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(34, AndroidColor.red(green), AndroidColor.green(green), AndroidColor.blue(green))
            this.style = Paint.Style.STROKE
            strokeWidth = (2.0f * scale).coerceAtLeast(1f)
        }
        for (row in 0..2) {
            val baseY = h * 0.80f + row * 24f * scale
            val p = Path().apply {
                moveTo(0f, baseY)
                var x = 0f
                val step = 120f * scale
                while (x < w + step) {
                    quadTo(x + step * 0.5f, baseY - 14f * scale, x + step, baseY)
                    x += step
                }
            }
            canvas.drawPath(p, wavePaint)
        }
    }

    private fun drawWillowRain(canvas: Canvas, w: Int, h: Int, scale: Float, celadon: Int, blossom: Int) {
        val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(28, AndroidColor.red(celadon), AndroidColor.green(celadon), AndroidColor.blue(celadon))
            strokeWidth = (1.4f * scale).coerceAtLeast(1f)
        }
        for (i in 0 until 18) {
            val rx = (w * 0.08f) + (i * 58f * scale) % (w * 0.88f)
            val ry = (h * 0.12f) + (i * 97f * scale) % (h * 0.72f)
            canvas.drawLine(rx, ry, rx - 14f * scale, ry + 42f * scale, rainPaint)
        }
        val petal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(44, AndroidColor.red(blossom), AndroidColor.green(blossom), AndroidColor.blue(blossom))
        }
        canvas.drawCircle(w * 0.82f, h * 0.78f, 6f * scale, petal)
        canvas.drawCircle(w * 0.78f, h * 0.82f, 4.5f * scale, petal)
    }

    private fun drawStarRiver(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, rose: Int) {
        drawGoldFlecks(canvas, w, h, scale, gold)
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(44, AndroidColor.red(rose), AndroidColor.green(rose), AndroidColor.blue(rose))
            this.style = Paint.Style.STROKE
        }
        drawCloudScroll(canvas, w * 0.76f, h * 0.78f, 62f * scale, scale, cloud)
    }

    private fun drawPlumSnow(canvas: Canvas, w: Int, h: Int, scale: Float, red: Int, slate: Int) {
        val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(55, 255, 255, 255)
        }
        for (i in 0 until 26) {
            val sx = ((i * 197) % 1000) / 1000f * w
            val sy = ((i * 353) % 1000) / 1000f * h
            canvas.drawCircle(sx, sy, (2f + (i % 4)) * scale, snowPaint)
        }
        val branch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(45, AndroidColor.red(slate), AndroidColor.green(slate), AndroidColor.blue(slate))
            strokeWidth = (2.4f * scale).coerceAtLeast(1.2f)
        }
        canvas.drawLine(w * 0.96f, h * 0.74f, w * 0.74f, h * 0.84f, branch)
        val blossom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(66, AndroidColor.red(red), AndroidColor.green(red), AndroidColor.blue(red))
        }
        drawPlumFlower(canvas, w * 0.80f, h * 0.81f, 11f * scale, blossom)
        drawPlumFlower(canvas, w * 0.87f, h * 0.77f, 8.5f * scale, blossom)
    }

    private fun drawPlumFlower(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        for (i in 0 until 5) {
            val ang = i * 2.0 * PI / 5.0
            val px = cx + (cos(ang) * r * 0.65f).toFloat()
            val py = cy + (sin(ang) * r * 0.65f).toFloat()
            canvas.drawCircle(px, py, r * 0.45f, paint)
        }
    }

    private fun drawChristmasPineStars(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int) {
        // Soft snowflakes & warm champagne-gold starlight
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(72, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold))
            strokeWidth = (1.6f * scale).coerceAtLeast(1f)
        }
        for ((sx, sy, sr) in listOf(
            Triple(w * 0.84f, h * 0.18f, 18f),
            Triple(w * 0.76f, h * 0.24f, 10f),
            Triple(w * 0.16f, h * 0.78f, 14f),
            Triple(w * 0.86f, h * 0.76f, 12f),
        )) {
            val r = sr * scale
            canvas.drawLine(sx - r, sy, sx + r, sy, starPaint)
            canvas.drawLine(sx, sy - r, sx, sy + r, starPaint)
            canvas.drawLine(sx - r * 0.6f, sy - r * 0.6f, sx + r * 0.6f, sy + r * 0.6f, starPaint)
            canvas.drawLine(sx - r * 0.6f, sy + r * 0.6f, sx + r * 0.6f, sy - r * 0.6f, starPaint)
        }
        val snow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.argb(38, 255, 255, 255) }
        for (i in 0 until 32) {
            val x = ((i * 223 + 47) % 1000) / 1000f * w
            val y = ((i * 389 + 91) % 1000) / 1000f * h
            canvas.drawCircle(x, y, (1.8f + (i % 3) * 1.2f) * scale, snow)
        }
    }

    private fun drawDawnSunrise(canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, coral: Int) {
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.5f, h * 0.88f, w * 0.65f,
                intArrayOf(
                    AndroidColor.argb(56, AndroidColor.red(coral), AndroidColor.green(coral), AndroidColor.blue(coral)),
                    AndroidColor.argb(26, AndroidColor.red(gold), AndroidColor.green(gold), AndroidColor.blue(gold)),
                    AndroidColor.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sun)
        drawGoldFlecks(canvas, w, h, scale, gold)
    }
}
