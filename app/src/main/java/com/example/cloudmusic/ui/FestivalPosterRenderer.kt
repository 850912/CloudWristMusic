package com.cloudwrist.music.ui

import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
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
 * Editorial-grade dual-aesthetic renderer for Festival Limited lyric posters:
 * - Chinese Traditional Festivals (春节 / 除夕 / 元宵 / 清明 / 端午 / 七夕 / 中秋 / 重阳 / 冬至):
 *   "New Chinese Minimalist Ink-Wash & Gold-Fleck Xuan Bookmark" (新中式水墨留白 · 洒金宣纸 · 暗纹窗花).
 * - Western & New Year Holidays (圣诞 / 元旦):
 *   "35mm Cinema Film Bokeh & Vintage Commemorative Music Ticket" (胶片光影散景 · 复古票根邮戳).
 *
 * All hero visual elements respect the lyric safe zone and frame the album cover & margins
 * without obscuring lyrics or colliding with footer/QR chrome.
 */
internal object FestivalPosterRenderer {

    fun parseColorSafe(hex: String, fallback: Int): Int =
        runCatching { AndroidColor.parseColor(hex) }.getOrDefault(fallback)

    private fun withAlpha(color: Int, alpha: Int): Int =
        AndroidColor.argb(alpha.coerceIn(0, 255), AndroidColor.red(color), AndroidColor.green(color), AndroidColor.blue(color))

    private fun isWesternOrTicketTheme(theme: FestivalThemeSpec): Boolean =
        theme.motif in setOf(
            "PINE_SNOW_STAR",
            "DAWN_NEW_YEAR",
            "VELVET_ROSE_TICKET",
            "SUNLIT_RECORD_TICKET",
            "MIDNIGHT_LANTERN_FILM",
            "COUNTDOWN_FIREWORK_TICKET",
        ) ||
            theme.id.contains("christmas", ignoreCase = true) ||
            theme.id.contains("new_year", ignoreCase = true) ||
            theme.id.contains("valentine", ignoreCase = true) ||
            theme.id.contains("halloween", ignoreCase = true) ||
            theme.id.contains("labor", ignoreCase = true)

    private fun fineStroke(color: Int, widthPx: Float, alpha: Int): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = withAlpha(color, alpha)
            this.style = Paint.Style.STROKE
            this.strokeWidth = widthPx.coerceAtLeast(1.0f)
            this.strokeCap = Paint.Cap.ROUND
            this.strokeJoin = Paint.Join.ROUND
        }

    fun drawFestivalBackground(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        theme: FestivalThemeSpec,
        lyricsTopY: Float = height * 0.24f,
        lyricsBottomY: Float = height * 0.68f,
        footerTopY: Float = height - 216f * scale,
        zodiac: ZodiacYearTheme? = null,
    ) {
        val cTop = parseColorSafe(theme.bgTopHex, AndroidColor.rgb(246, 241, 230))
        val cMid = parseColorSafe(theme.bgMidHex, AndroidColor.rgb(239, 232, 217))
        val cBot = parseColorSafe(theme.bgBottomHex, AndroidColor.rgb(230, 220, 200))
        val accent = parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97))
        val accent2 = parseColorSafe(theme.secondaryAccentHex, AndroidColor.rgb(184, 59, 50))

        // 1. Rich tonal base gradient
        val grad = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width * 0.14f, height.toFloat(),
                intArrayOf(cTop, cMid, cBot),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), grad)

        // 2. Subtle atmospheric edge vignette (keeps center lyric zone pure & high-contrast)
        val edgeGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.86f, height * 0.12f, width * 0.78f,
                intArrayOf(withAlpha(accent, if (theme.isLight) 28 else 48), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), edgeGlow)

        val lowerGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.18f, footerTopY - 36f * scale, width * 0.80f,
                intArrayOf(withAlpha(accent2, if (theme.isLight) 20 else 36), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), lowerGlow)

        // 3. Authentic material texture: 35mm film grain for Western/Ticket themes vs Xuan paper laid fiber for Chinese themes
        if (isWesternOrTicketTheme(theme)) {
            drawFilmGrain(canvas, width, height, scale, accent)
        } else {
            drawXuanPaperTexture(canvas, width, height, scale, theme.isLight, accent)
        }

        // 4. Lyric-aware hero artwork
        drawFestivalArtworkOnly(
            canvas = canvas,
            width = width,
            height = height,
            scale = scale,
            theme = theme,
            lyricsTopY = lyricsTopY,
            lyricsBottomY = lyricsBottomY,
            footerTopY = footerTopY,
            zodiac = zodiac,
        )

        // 5. Lyric-Zone Soft Contrast Protection: gentle tonal scrim ensures lyrics always stay razor-sharp
        drawLyricContrastScrim(canvas, width, lyricsTopY, lyricsBottomY, scale, cMid, theme.isLight)
    }

    /**
     * Draws ONLY the atmospheric festival motifs inside the unobstructed perimeter & lower showcase stage,
     * so both full-bleed and elevated shadow-card layouts display the artwork cleanly without covering lyrics.
     */
    fun drawFestivalArtworkOnly(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        theme: FestivalThemeSpec,
        lyricsTopY: Float = height * 0.24f,
        lyricsBottomY: Float = height * 0.68f,
        footerTopY: Float = height - 216f * scale,
        zodiac: ZodiacYearTheme? = null,
    ) {
        val accent = parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97))
        val accent2 = parseColorSafe(theme.secondaryAccentHex, AndroidColor.rgb(184, 59, 50))
        val inkLine = if (theme.isLight) parseColorSafe(theme.primaryTextHex, AndroidColor.rgb(42, 36, 30)) else accent

        val stageTop = (lyricsBottomY + 18f * scale).coerceAtMost(footerTopY - 96f * scale)
        val stageBottom = (footerTopY - 14f * scale).coerceAtLeast(stageTop + 80f * scale)

        when (theme.motif) {
            // Western / Modern Collectible Ticket & Cinema Bokeh System
            "PINE_SNOW_STAR" -> drawChristmasCinemaBokeh(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "DAWN_NEW_YEAR" -> drawNewYearVintageTicket(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "VELVET_ROSE_TICKET" -> drawValentinesRoseFilm(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "SUNLIT_RECORD_TICKET" -> drawLaborDaySunlitVinyl(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "MIDNIGHT_LANTERN_FILM" -> drawHalloweenMidnightFilm(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "COUNTDOWN_FIREWORK_TICKET" -> drawNewYearsEveCountdownTicket(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)

            // Chinese Traditional New-Chinese Ink-Wash & Gold-Fleck Xuan System
            "KITCHEN_WARM_GLOW" -> drawMinorNewYearGlow(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "SPRING_CLOUD_ZODIAC" -> drawSpringNewChineseGoldXuan(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "LANTERN_PALACE" -> drawChuxiWarmLanternGlow(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "UPPER_LANTERN_MOON" -> drawLanternNightMoonGlow(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "FULL_MOON_OSMANTHUS" -> drawMidAutumnInkMoon(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "NATIONAL_SILK_GOLD" -> drawNationalDaySilkMountains(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "WILLOW_RAIN" -> drawQingmingInkMist(canvas, width, height, scale, inkLine, accent, stageTop, stageBottom)
            "BAMBOO_WAVES" -> drawDragonBoatInkWaves(canvas, width, height, scale, inkLine, accent, stageTop, stageBottom)
            "STAR_RIVER_MAGPIE" -> drawQixiNightGalaxy(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
            "CHRYSANTHEMUM_MOUNTAIN" -> drawDoubleNinthInkPeaks(canvas, width, height, scale, inkLine, accent, accent2, stageTop, stageBottom)
            "PLUM_SNOW" -> drawWinterSolsticeInkPlum(canvas, width, height, scale, inkLine, accent, accent2, stageTop, stageBottom)
            else -> drawNewYearVintageTicket(canvas, width, height, scale, accent, accent2, stageTop, stageBottom)
        }

        // Annual 12-Zodiac cut-paper / seal emblem watermark in the lower-right showcase stage for lunar new-year themes
        if (theme.includeZodiacBadge && zodiac != null && stageBottom - stageTop >= 68f * scale) {
            drawZodiacAnnualEmblem(
                canvas = canvas,
                cx = width * 0.80f,
                cy = stageTop + (stageBottom - stageTop) * 0.48f,
                radius = ((stageBottom - stageTop) * 0.34f).coerceIn(26f * scale, 48f * scale),
                zodiac = zodiac,
                gold = accent,
                crimson = accent2,
                scale = scale,
            )
        }
    }

    /** Subtle festive mat frame around the album cover so cover art feels integrated into the edition. */
    fun drawAlbumCoverMat(
        canvas: Canvas,
        coverRect: RectF,
        scale: Float,
        theme: FestivalThemeSpec,
    ) {
        val accent = parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97))
        val pad = 5.5f * scale
        val outer = RectF(coverRect.left - pad, coverRect.top - pad, coverRect.right + pad, coverRect.bottom + pad)
        canvas.drawRoundRect(outer, 32f * scale, 32f * scale, fineStroke(accent, 1.5f * scale, if (theme.isLight) 115 else 135))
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

        if (isWesternOrTicketTheme(theme)) {
            // Commemorative ticket / film-frame border with subtle corner registration marks
            canvas.drawRoundRect(outerRect, radius, radius, fineStroke(accent, 1.4f * scale, 95))
            // Subtle vintage ticket-stub semicircular side notches at vertical midpoint
            val notchR = 11f * scale
            val notchY = height * 0.50f
            val bgEdge = parseColorSafe(theme.bgMidHex, AndroidColor.rgb(18, 28, 24))
            val notchFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgEdge }
            canvas.drawCircle(inset, notchY, notchR, notchFill)
            canvas.drawCircle(width - inset, notchY, notchR, notchFill)
            canvas.drawArc(RectF(inset - notchR, notchY - notchR, inset + notchR, notchY + notchR), -90f, 180f, false, fineStroke(accent, 1.3f * scale, 100))
            canvas.drawArc(RectF(width - inset - notchR, notchY - notchR, width - inset + notchR, notchY + notchR), 90f, 180f, false, fineStroke(accent, 1.3f * scale, 100))
        } else {
            // Song-dynasty double hairline border + delicate corner accents cleanly outside the content safe area
            canvas.drawRoundRect(outerRect, radius, radius, fineStroke(accent, 1.6f * scale, if (theme.isLight) 84 else 98))
            val innerInset = inset + 9f * scale
            val innerRect = RectF(innerInset, innerInset, width - innerInset, height - innerInset)
            val innerRadius = (radius - 8f * scale).coerceAtLeast(10f * scale)
            canvas.drawRoundRect(innerRect, innerRadius, innerRadius, fineStroke(accent, 0.9f * scale, if (theme.isLight) 42 else 48))

            // Quiet Huiwen corner L-accents tucked strictly inside the top-left & bottom-left frame margin
            val cLen = 16f * scale
            val cPaint = fineStroke(accent, 1.8f * scale, if (theme.isLight) 115 else 130)
            val l = innerInset + 10f * scale
            val t = innerInset + 10f * scale
            val r = width - innerInset - 10f * scale
            val b = height - innerInset - 10f * scale
            canvas.drawLine(l, t + cLen, l, t, cPaint)
            canvas.drawLine(l, t, l + cLen, t, cPaint)
            canvas.drawLine(r - cLen, b, r, b, cPaint)
            canvas.drawLine(r, b - cLen, r, b, cPaint)
        }
    }

    fun drawFestivalAndZodiacEmblem(
        canvas: Canvas,
        width: Int,
        scale: Float,
        theme: FestivalThemeSpec,
        zodiac: ZodiacYearTheme,
        harmonyBold: Typeface,
        harmonyBase: Typeface,
        customStampText: String = "",
    ) {
        val accent = parseColorSafe(
            if (theme.includeZodiacBadge) zodiac.accentHex else theme.accentHex,
            parseColorSafe(theme.accentHex, AndroidColor.rgb(201, 164, 97)),
        )
        val rightEdge = width - 92f * scale
        val topY = 96f * scale

        if (isWesternOrTicketTheme(theme)) {
            // Circular vintage postmark / film edition stamp (e.g. DEC 25 / JAN 01)
            val r = 34f * scale
            val cx = rightEdge - r
            val cy = topY + r + 8f * scale
            canvas.save()
            canvas.rotate(-10f, cx, cy)
            canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 22) })
            canvas.drawCircle(cx, cy, r, fineStroke(accent, 1.4f * scale, 165))
            canvas.drawCircle(cx, cy, r - 4.5f * scale, fineStroke(accent, 0.9f * scale, 110))
            val dateCode = when (theme.motif) {
                "PINE_SNOW_STAR" -> "DEC 25"
                "VELVET_ROSE_TICKET" -> "FEB 14"
                "SUNLIT_RECORD_TICKET" -> "MAY 01"
                "MIDNIGHT_LANTERN_FILM" -> "OCT 31"
                "COUNTDOWN_FIREWORK_TICKET" -> "DEC 31"
                else -> "JAN 01"
            }
            val p1 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, 235)
                textSize = 13.5f * scale
                typeface = harmonyBold
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.08f
            }
            val p2 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, 175)
                textSize = 9.5f * scale
                typeface = harmonyBase
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.12f
            }
            val fm1 = p1.fontMetrics
            canvas.drawText(dateCode, cx, cy - 2f * scale - (fm1.ascent + fm1.descent) / 2f, p1)
            val fm2 = p2.fontMetrics
            val subStamp = customStampText.trim().take(6).ifBlank { "LIMITED" }
            canvas.drawText(subStamp, cx, cy + 14f * scale - (fm2.ascent + fm2.descent) / 2f, p2)
            canvas.restore()
            return
        }

        if (theme.includeZodiacBadge) {
            val pillW = 48f * scale
            val pillH = 122f * scale
            val rect = RectF(rightEdge - pillW, topY, rightEdge, topY + pillH)
            canvas.drawRoundRect(rect, 24f * scale, 24f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 22 else 30)
            })
            canvas.drawRoundRect(rect, 24f * scale, 24f * scale, fineStroke(accent, 1.3f * scale, if (theme.isLight) 150 else 172))

            val sbPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 205 else 222)
                textSize = 13f * scale
                typeface = harmonyBase
                textAlign = Paint.Align.CENTER
            }
            val sbm = sbPaint.fontMetrics
            val sbOff = -(sbm.ascent + sbm.descent) / 2f
            canvas.drawText(zodiac.stemBranch.take(1), rect.centerX(), rect.top + 22f * scale + sbOff, sbPaint)
            canvas.drawText(zodiac.stemBranch.drop(1).take(1), rect.centerX(), rect.top + 38f * scale + sbOff, sbPaint)
            canvas.drawCircle(rect.centerX(), rect.top + 52f * scale, 1.7f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 150) })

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
            canvas.drawRoundRect(rect, 20f * scale, 20f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, if (theme.isLight) 20 else 28)
            })
            canvas.drawRoundRect(rect, 20f * scale, 20f * scale, fineStroke(accent, 1.25f * scale, if (theme.isLight) 142 else 162))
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
        canvas.drawRoundRect(inner, 3.2f * scale, 3.2f * scale, fineStroke(sealTextColor, 1.0f * scale, 128))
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
    // TEXTURES: Xuan Paper vs 35mm Analog Film Grain
    // =========================================================================
    private fun drawXuanPaperTexture(canvas: Canvas, w: Int, h: Int, scale: Float, isLight: Boolean, accent: Int) {
        val lineColor = if (isLight) AndroidColor.rgb(112, 95, 74) else accent
        val fiber = Paint().apply {
            color = withAlpha(lineColor, if (isLight) 9 else 6)
            strokeWidth = (0.9f * scale).coerceAtLeast(0.8f)
        }
        val step = (20f * scale).coerceAtLeast(10f)
        var y = step
        while (y < h) {
            canvas.drawLine(0f, y, w.toFloat(), y, fiber)
            y += step
        }
        val speck = Paint(Paint.ANTI_ALIAS_FLAG)
        var seed = 42019L
        fun rnd(): Float { seed = (seed * 1103515245L + 12345L) and 0x7fffffffL; return seed.toFloat() / 0x7fffffffL.toFloat() }
        for (i in 0 until 65) {
            speck.color = withAlpha(lineColor, if (isLight) 13 else 11)
            canvas.drawCircle(rnd() * w, rnd() * h, (0.8f + rnd() * 1.4f) * scale, speck)
        }
    }

    private fun drawFilmGrain(canvas: Canvas, w: Int, h: Int, scale: Float, tint: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var seed = 351409L
        fun rnd(): Float { seed = (seed * 1103515245L + 12345L) and 0x7fffffffL; return seed.toFloat() / 0x7fffffffL.toFloat() }
        for (i in 0 until 140) {
            p.color = withAlpha(if (i % 3 == 0) tint else AndroidColor.WHITE, 10 + (rnd() * 18).toInt())
            canvas.drawCircle(rnd() * w, rnd() * h, (0.7f + rnd() * 1.3f) * scale, p)
        }
    }

    // =========================================================================
    // SYSTEM B: WESTERN & NEW YEAR (35mm Cinema Bokeh + Vintage Music Ticket)
    // =========================================================================
    private fun drawChristmasCinemaBokeh(
        canvas: Canvas, w: Int, h: Int, scale: Float, warmGold: Int, ruby: Int, stageTop: Float, stageBottom: Float,
    ) {
        val champagne = AndroidColor.rgb(255, 232, 188)
        val emerald = AndroidColor.rgb(66, 138, 102)
        // Out-of-focus f/1.4 cinema light orbs strictly along top/side edges & lower bokeh stage
        val orbs = listOf(
            // Upper-right & top rim warm bokeh
            Triple(w * 0.86f, 84f * scale, 54f * scale to warmGold),
            Triple(w * 0.72f, 58f * scale, 34f * scale to champagne),
            Triple(w * 0.14f, 64f * scale, 42f * scale to emerald),
            // Lower stage rich warm holiday bokeh cluster (below lyrics)
            Triple(w * 0.16f, stageBottom - 26f * scale, 64f * scale to ruby),
            Triple(w * 0.30f, stageTop + 42f * scale, 44f * scale to warmGold),
            Triple(w * 0.46f, stageBottom - 30f * scale, 36f * scale to champagne),
            Triple(w * 0.66f, stageTop + 48f * scale, 52f * scale to emerald),
            Triple(w * 0.82f, stageBottom - 24f * scale, 72f * scale to warmGold),
            Triple(w * 0.74f, stageBottom - 44f * scale, 26f * scale to ruby),
        )
        for ((ox, oy, spec) in orbs) {
            drawBokehOrb(canvas, ox, oy, spec.first, spec.second, scale)
        }

        // Elegant serif/italic holiday cinema caption tucked quietly at lower-left of stage
        val cap = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = withAlpha(champagne, 175)
            textSize = 24f * scale
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            letterSpacing = 0.06f
        }
        canvas.drawText("Merry Christmas · Winter Lights", 92f * scale, stageBottom - 24f * scale, cap)
        // Thin cinema hairline rule under caption
        canvas.drawLine(92f * scale, stageBottom - 10f * scale, 92f * scale + 180f * scale, stageBottom - 10f * scale, fineStroke(warmGold, 1.2f * scale, 115))
    }

    private fun drawNewYearVintageTicket(
        canvas: Canvas, w: Int, h: Int, scale: Float, champagneGold: Int, crimson: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Warm horizon dawn glow & soft celebratory bokeh in lower stage
        val horizonGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.50f, stageBottom, w * 0.55f,
                intArrayOf(withAlpha(champagneGold, 62), withAlpha(crimson, 24), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, stageTop - 20f * scale, w.toFloat(), stageBottom + 20f * scale, horizonGlow)
        drawBokehOrb(canvas, w * 0.80f, stageTop + 36f * scale, 48f * scale, champagneGold, scale)
        drawBokehOrb(canvas, w * 0.68f, stageBottom - 24f * scale, 30f * scale, crimson, scale)
        drawBokehOrb(canvas, w * 0.18f, stageBottom - 28f * scale, 40f * scale, champagneGold, scale)

        // Vintage ticket-stub dashed tear line + commemorative edition metadata in lower stage
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(champagneGold, 92)
            style = Paint.Style.STROKE
            strokeWidth = 1.4f * scale
            pathEffect = DashPathEffect(floatArrayOf(8f * scale, 7f * scale), 0f)
        }
        canvas.drawLine(92f * scale, stageTop + 14f * scale, w - 92f * scale, stageTop + 14f * scale, dashPaint)

        val ticketTitle = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = withAlpha(champagneGold, 200)
            textSize = 22f * scale
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            letterSpacing = 0.08f
        }
        canvas.drawText("NEW YEAR EDITION · SOUNDTRACK", 92f * scale, stageBottom - 22f * scale, ticketTitle)

        // Minimal decorative ticket barcode at bottom-right of stage
        var bx = w - 210f * scale
        val barPaint = Paint().apply { color = withAlpha(champagneGold, 130) }
        val widths = intArrayOf(3, 1, 2, 4, 1, 2, 1, 3, 2, 1, 4, 1, 2, 3, 1, 2)
        for ((idx, bw) in widths.withIndex()) {
            val wPx = bw * 2.2f * scale
            if (idx % 2 == 0) {
                canvas.drawRect(bx, stageBottom - 44f * scale, bx + wPx, stageBottom - 16f * scale, barPaint)
            }
            bx += wPx + 2.4f * scale
        }
    }

    private fun drawBokehOrb(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int, scale: Float) {
        val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    withAlpha(color, 64),
                    withAlpha(color, 36),
                    withAlpha(color, 18),
                    AndroidColor.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.58f, 0.86f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, r, soft)
        // Authentic optical lens bokeh bright rim
        canvas.drawCircle(cx, cy, r * 0.88f, fineStroke(color, 1.3f * scale, 48))
    }

    // =========================================================================
    // SYSTEM A: CHINESE TRADITIONAL FESTIVALS (新中式水墨留白 · 洒金宣纸 · 东方书签)
    // =========================================================================
    private fun drawSpringNewChineseGoldXuan(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, vermilion: Int, stageTop: Float, stageBottom: Float,
    ) {
        val stageH = (stageBottom - stageTop).coerceAtLeast(88f * scale)
        // 1. Real gold-foil shimmer flecks (洒金宣纸) strictly along margins & lower stage
        drawGoldFoilFlecks(canvas, w, h, scale, gold, stageTop, stageBottom, count = 64)

        // 2. Subtle paper-cut window lattice watermark (暗纹窗格) in top-right & bottom-left corners
        drawSubtleWindowLattice(canvas, 68f * scale, stageBottom - 74f * scale, 72f * scale, gold, scale, 44)

        // 3. Soft warm lantern glow halo at top-right perimeter (cinematic, never cartoonish)
        drawBokehOrb(canvas, w * 0.78f, 74f * scale, 46f * scale, gold, scale)
        drawBokehOrb(canvas, w * 0.78f, 74f * scale, 22f * scale, vermilion, scale)

        // 4. Lower unobstructed stage: Soft gilded mountain wash + delicate plum sprig + paper-cut "福" medallion
        drawSoftInkMountainWash(canvas, w, stageTop + 26f * scale, stageBottom, gold, vermilion, scale)
        drawDelicatePlumSprig(canvas, 92f * scale, stageBottom - 16f * scale, w * 0.48f, stageTop + 26f * scale, gold, vermilion, scale)

        // Refined diamond gold-foil "福" paper-cut seal at bottom-right of stage
        val dR = minOf(38f * scale, stageH * 0.40f)
        drawDiamondFuSeal(canvas, w - 134f * scale, (stageTop + stageBottom) * 0.50f, dR, gold, vermilion, scale)
    }

    private fun drawChuxiWarmLanternGlow(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, red: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawGoldFoilFlecks(canvas, w, h, scale, gold, stageTop, stageBottom, count = 42)
        // Warm amber lantern glow orbs in upper margin & lower stage
        drawBokehOrb(canvas, w * 0.79f, 82f * scale, 52f * scale, gold, scale)
        drawBokehOrb(canvas, w * 0.24f, stageBottom - 36f * scale, 58f * scale, red, scale)
        drawBokehOrb(canvas, w * 0.78f, (stageTop + stageBottom) * 0.46f, 56f * scale, gold, scale)
        // Quiet distant roof ridge / mountain wash along bottom
        drawSoftInkMountainWash(canvas, w, stageTop + 30f * scale, stageBottom, gold, red, scale)
        // Fine golden starburst shimmer at lower-right
        val cx = w * 0.78f
        val cy = (stageTop + stageBottom) * 0.46f
        val r = minOf(40f * scale, (stageBottom - stageTop) * 0.40f)
        for (i in 0 until 12) {
            val a = i * (2.0 * PI / 12.0)
            canvas.drawLine(
                cx + cos(a).toFloat() * r * 0.28f,
                cy + sin(a).toFloat() * r * 0.28f,
                cx + cos(a).toFloat() * r,
                cy + sin(a).toFloat() * r,
                fineStroke(gold, 1.3f * scale, 135),
            )
            canvas.drawCircle(cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r, 1.8f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 195) })
        }
    }

    private fun drawLanternNightMoonGlow(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, warmRed: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Luminous warm moon halo + floating glowing lantern bokeh in lower stage
        val stageH = (stageBottom - stageTop).coerceAtLeast(88f * scale)
        val moonR = minOf(42f * scale, stageH * 0.42f)
        drawLuminousMoon(canvas, w * 0.78f, stageTop + stageH * 0.46f, moonR, gold, scale)
        drawBokehOrb(canvas, w * 0.22f, stageBottom - 34f * scale, 36f * scale, warmRed, scale)
        drawBokehOrb(canvas, w * 0.38f, stageTop + 38f * scale, 26f * scale, gold, scale)
        drawBokehOrb(canvas, w * 0.54f, stageBottom - 26f * scale, 22f * scale, warmRed, scale)
        // Delicate water shimmer lines
        for (i in 0 until 3) {
            val ry = stageBottom - (8f + i * 11f) * scale
            canvas.drawLine(w * (0.16f + i * 0.08f), ry, w * (0.84f - i * 0.08f), ry, fineStroke(gold, 1.1f * scale, 78 - i * 18))
        }
    }

    private fun drawMidAutumnInkMoon(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, warmAmber: Int, stageTop: Float, stageBottom: Float,
    ) {
        val stageH = (stageBottom - stageTop).coerceAtLeast(88f * scale)
        val moonR = minOf(46f * scale, stageH * 0.46f)
        // Luminous full moon with soft multi-ring atmospheric halo
        drawLuminousMoon(canvas, w * 0.78f, stageTop + stageH * 0.48f, moonR, gold, scale)
        // Soft ink-wash mountain layers below moon
        drawSoftInkMountainWash(canvas, w, stageTop + 36f * scale, stageBottom, gold, warmAmber, scale)
        // Minimal osmanthus sprig silhouette on lower-left
        drawDelicatePlumSprig(canvas, 92f * scale, stageBottom - 14f * scale, w * 0.46f, stageTop + 30f * scale, gold, warmAmber, scale)
    }

    private fun drawQingmingInkMist(
        canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, jade: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawSoftInkMountainWash(canvas, w, stageTop + 26f * scale, stageBottom, jade, ink, scale)
        // Whisper-thin diagonal rain strokes in lower-right
        val rain = fineStroke(ink, 1.0f * scale, 58)
        for (i in 0 until 10) {
            val rx = w * (0.56f + i * 0.036f)
            val ry = stageTop + (i % 3) * 16f * scale
            canvas.drawLine(rx, ry, rx - 12f * scale, ry + 32f * scale, rain)
        }
        val rcX = w * 0.72f
        val rcY = stageBottom - 18f * scale
        canvas.drawOval(RectF(rcX - 36f * scale, rcY - 7f * scale, rcX + 36f * scale, rcY + 7f * scale), fineStroke(jade, 1.2f * scale, 105))
        canvas.drawOval(RectF(rcX - 60f * scale, rcY - 12f * scale, rcX + 60f * scale, rcY + 12f * scale), fineStroke(jade, 0.9f * scale, 68))
    }

    private fun drawDragonBoatInkWaves(
        canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, jade: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawSoftInkMountainWash(canvas, w, stageTop + 28f * scale, stageBottom, jade, ink, scale)
        val wave = fineStroke(jade, 1.4f * scale, 108)
        for (row in 0 until 2) {
            val wy = stageBottom - (10f + row * 14f) * scale
            var wx = 92f * scale + row * 22f * scale
            while (wx < w - 130f * scale) {
                canvas.drawArc(RectF(wx, wy - 12f * scale, wx + 44f * scale, wy + 12f * scale), 180f, 180f, false, wave)
                wx += 40f * scale
            }
        }
    }

    private fun drawQixiNightGalaxy(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, rose: Int, stageTop: Float, stageBottom: Float,
    ) {
        // Soft Milky Way nebula ribbon + fine twinkling stars in lower stage
        val nebula = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                64f * scale, stageBottom, w - 64f * scale, stageTop,
                intArrayOf(AndroidColor.TRANSPARENT, withAlpha(rose, 42), withAlpha(gold, 48), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 0.35f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(56f * scale, stageTop, w - 56f * scale, stageBottom, nebula)
        var seed = 7072026L
        fun rnd(): Float { seed = (seed * 1103515245L + 12345L) and 0x7fffffffL; return seed.toFloat() / 0x7fffffffL.toFloat() }
        val star = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 32) {
            val sx = 76f * scale + rnd() * (w - 152f * scale)
            val sy = stageTop + rnd() * (stageBottom - stageTop)
            star.color = withAlpha(if (i % 3 == 0) rose else gold, 110 + (rnd() * 125).toInt())
            canvas.drawCircle(sx, sy, (1.2f + rnd() * 2.2f) * scale, star)
        }
    }

    private fun drawDoubleNinthInkPeaks(
        canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, amber: Int, red: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawSoftInkMountainWash(canvas, w, stageTop + 18f * scale, stageBottom, ink, amber, scale)
        drawGoldFoilFlecks(canvas, w, h, scale, amber, stageTop, stageBottom, count = 26)
    }

    private fun drawWinterSolsticeInkPlum(
        canvas: Canvas, w: Int, h: Int, scale: Float, ink: Int, iceBlue: Int, plumRed: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawSoftInkMountainWash(canvas, w, stageTop + 32f * scale, stageBottom, iceBlue, ink, scale)
        drawDelicatePlumSprig(canvas, 92f * scale, stageBottom - 16f * scale, w * 0.52f, stageTop + 26f * scale, ink, plumRed, scale)
        drawBokehOrb(canvas, w * 0.78f, (stageTop + stageBottom) * 0.46f, 44f * scale, iceBlue, scale)
    }

    // =========================================================================
    // REFINED EDITORIAL PRIMITIVES (Ink-Wash, Luminous Moon, Gold Foil, Window Lattice)
    // =========================================================================
    private fun drawLuminousMoon(canvas: Canvas, cx: Float, cy: Float, r: Float, gold: Int, scale: Float) {
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r * 2.4f,
                intArrayOf(withAlpha(gold, 72), withAlpha(gold, 28), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, r * 2.4f, halo)
        val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx - r * 0.2f, cy - r * 0.2f, r * 1.1f,
                intArrayOf(withAlpha(AndroidColor.rgb(255, 248, 226), 195), withAlpha(gold, 110)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, r, disc)
    }

    private fun drawSoftInkMountainWash(
        canvas: Canvas, w: Int, topY: Float, bottomY: Float, color1: Int, color2: Int, scale: Float,
    ) {
        val layer1 = Path().apply {
            moveTo(56f * scale, bottomY)
            cubicTo(w * 0.22f, topY + 6f * scale, w * 0.36f, bottomY - 22f * scale, w * 0.54f, topY + 20f * scale)
            cubicTo(w * 0.72f, topY + 46f * scale, w * 0.84f, topY + 12f * scale, w - 56f * scale, bottomY - 12f * scale)
            lineTo(w - 56f * scale, bottomY)
            close()
        }
        val wash1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, topY, 0f, bottomY,
                intArrayOf(withAlpha(color1, 46), withAlpha(color1, 8)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(layer1, wash1)

        val layer2 = Path().apply {
            moveTo(56f * scale, bottomY)
            cubicTo(w * 0.30f, bottomY - 38f * scale, w * 0.56f, topY + 14f * scale, w - 56f * scale, bottomY - 24f * scale)
            lineTo(w - 56f * scale, bottomY)
            close()
        }
        val wash2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, topY + 12f * scale, 0f, bottomY,
                intArrayOf(withAlpha(color2, 34), AndroidColor.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(layer2, wash2)
    }

    private fun drawGoldFoilFlecks(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, stageTop: Float, stageBottom: Float, count: Int,
    ) {
        val fleck = Paint(Paint.ANTI_ALIAS_FLAG)
        var seed = 202602L
        fun rnd(): Float { seed = (seed * 1103515245L + 12345L) and 0x7fffffffL; return seed.toFloat() / 0x7fffffffL.toFloat() }
        val stageH = (stageBottom - stageTop).coerceAtLeast(80f * scale)
        for (i in 0 until count) {
            val side = i % 4
            val fx = when (side) {
                0, 1 -> w * (0.05f + rnd() * 0.90f)
                2 -> w * (0.03f + rnd() * 0.045f)
                else -> w * (0.925f + rnd() * 0.045f)
            }
            val fy = when (side) {
                0 -> (46f + rnd() * 40f) * scale
                1 -> stageTop + rnd() * stageH
                else -> h * (0.14f + rnd() * 0.72f)
            }
            fleck.color = withAlpha(gold, 65 + (rnd() * 110).toInt())
            val sz = (1.8f + rnd() * 3.2f) * scale
            canvas.save()
            canvas.translate(fx, fy)
            canvas.rotate(rnd() * 180f)
            canvas.drawRect(-sz, -sz * 0.5f, sz, sz * 0.5f, fleck)
            canvas.restore()
        }
    }

    private fun drawSubtleWindowLattice(canvas: Canvas, x: Float, y: Float, size: Float, color: Int, scale: Float, alpha: Int) {
        val p = fineStroke(color, 1.0f * scale, alpha)
        val step = size / 3f
        for (i in 0..3) {
            canvas.drawLine(x + i * step, y, x + i * step, y + size, p)
            canvas.drawLine(x, y + i * step, x + size, y + i * step, p)
        }
    }

    private fun drawDelicatePlumSprig(
        canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, branchColor: Int, blossomColor: Int, scale: Float,
    ) {
        val branch = Path().apply {
            moveTo(x1, y1)
            cubicTo(x1 + (x2 - x1) * 0.35f, y1 - 24f * scale, x1 + (x2 - x1) * 0.68f, y2 + 12f * scale, x2, y2)
        }
        canvas.drawPath(branch, fineStroke(branchColor, 2.2f * scale, 138))
        val buds = listOf(
            Triple(x1 + (x2 - x1) * 0.42f, y1 - 18f * scale, 6.5f * scale),
            Triple(x1 + (x2 - x1) * 0.72f, y2 + 8f * scale, 8.0f * scale),
            Triple(x2, y2, 7.0f * scale),
        )
        for ((bx, by, r) in buds) {
            canvas.drawCircle(bx, by, r * 1.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(blossomColor, 48) })
            canvas.drawCircle(bx, by, r * 0.72f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(blossomColor, 185) })
            canvas.drawCircle(bx, by, r * 0.25f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(branchColor, 220) })
        }
    }

    private fun drawDiamondFuSeal(canvas: Canvas, cx: Float, cy: Float, r: Float, gold: Int, red: Int, scale: Float) {
        val outer = Path().apply {
            moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
        }
        val inner = Path().apply {
            val ir = r * 0.80f
            moveTo(cx, cy - ir); lineTo(cx + ir, cy); lineTo(cx, cy + ir); lineTo(cx - ir, cy); close()
        }
        canvas.drawPath(outer, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(red, 172) })
        canvas.drawPath(outer, fineStroke(gold, 1.8f * scale, 215))
        canvas.drawPath(inner, fineStroke(gold, 1.1f * scale, 165))
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = withAlpha(gold, 238)
            textSize = r * 0.88f
            typeface = Typeface.SERIF
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val fm = p.fontMetrics
        canvas.drawText("福", cx, cy - (fm.ascent + fm.descent) / 2f, p)
    }

    /** Soft tonal readability scrim over the lyric band so text contrast remains effortless. */
    private fun drawLyricContrastScrim(
        canvas: Canvas,
        width: Int,
        lyricsTopY: Float,
        lyricsBottomY: Float,
        scale: Float,
        baseMidColor: Int,
        isLight: Boolean,
    ) {
        val top = (lyricsTopY - 28f * scale).coerceAtLeast(0f)
        val bottom = (lyricsBottomY + 24f * scale).coerceAtLeast(top + 40f * scale)
        val centerAlpha = if (isLight) 72 else 88
        val scrim = Paint().apply {
            shader = LinearGradient(
                0f, top, 0f, bottom,
                intArrayOf(
                    AndroidColor.TRANSPARENT,
                    withAlpha(baseMidColor, centerAlpha),
                    withAlpha(baseMidColor, centerAlpha),
                    AndroidColor.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.14f, 0.86f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, top, width.toFloat(), bottom, scrim)
    }

    /**
     * Minimalist Oriental cut-paper / seal medallion with distinct geometric-emblem motif for all 12 zodiacs
     * (鼠牛虎兔龙蛇马羊猴鸡狗猪), automatically switching each lunar year.
     */
    private fun drawZodiacAnnualEmblem(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        zodiac: ZodiacYearTheme,
        gold: Int,
        crimson: Int,
        scale: Float,
    ) {
        // Subtle radial aura
        canvas.drawCircle(
            cx, cy, radius * 1.45f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, radius * 1.45f,
                    intArrayOf(withAlpha(gold, 42), AndroidColor.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        // Outer double lotus-petal / coin ring
        canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(crimson, 44) })
        canvas.drawCircle(cx, cy, radius, fineStroke(gold, 1.5f * scale, 148))
        canvas.drawCircle(cx, cy, radius * 0.84f, fineStroke(gold, 0.9f * scale, 96))

        // 8 delicate cardinal & diagonal cut-paper notches around the medallion rim
        val tickPaint = fineStroke(gold, 1.2f * scale, 128)
        for (i in 0 until 8) {
            val a = i * (PI / 4.0)
            canvas.drawLine(
                cx + cos(a).toFloat() * radius * 0.86f,
                cy + sin(a).toFloat() * radius * 0.86f,
                cx + cos(a).toFloat() * radius * 1.04f,
                cy + sin(a).toFloat() * radius * 1.04f,
                tickPaint,
            )
        }

        // Zodiac-specific minimalist line motif inside upper medallion arc
        val motifPaint = fineStroke(gold, 1.45f * scale, 162)
        val mr = radius * 0.50f
        when (zodiac.animal) {
            "鼠" -> { // Twin round ears + whiskered arc
                canvas.drawCircle(cx - mr * 0.42f, cy - mr * 0.46f, mr * 0.22f, motifPaint)
                canvas.drawCircle(cx + mr * 0.42f, cy - mr * 0.46f, mr * 0.22f, motifPaint)
                canvas.drawArc(RectF(cx - mr * 0.55f, cy - mr * 0.35f, cx + mr * 0.55f, cy + mr * 0.55f), 20f, 140f, false, motifPaint)
            }
            "牛" -> { // Crescent ox horns
                val p = Path().apply {
                    moveTo(cx - mr * 0.72f, cy - mr * 0.42f)
                    quadTo(cx, cy + mr * 0.05f, cx + mr * 0.72f, cy - mr * 0.42f)
                }
                canvas.drawPath(p, motifPaint)
            }
            "虎" -> { // Royal "王" forehead mark
                canvas.drawLine(cx - mr * 0.45f, cy - mr * 0.52f, cx + mr * 0.45f, cy - mr * 0.52f, motifPaint)
                canvas.drawLine(cx - mr * 0.32f, cy - mr * 0.30f, cx + mr * 0.32f, cy - mr * 0.30f, motifPaint)
                canvas.drawLine(cx, cy - mr * 0.54f, cx, cy - mr * 0.14f, motifPaint)
            }
            "兔" -> { // Twin upright jade-rabbit ears
                canvas.drawOval(RectF(cx - mr * 0.40f, cy - mr * 0.78f, cx - mr * 0.10f, cy - mr * 0.18f), motifPaint)
                canvas.drawOval(RectF(cx + mr * 0.10f, cy - mr * 0.78f, cx + mr * 0.40f, cy - mr * 0.18f), motifPaint)
            }
            "龙" -> { // Sinuous cloud-dragon wave + pearl
                val p = Path().apply {
                    moveTo(cx - mr * 0.72f, cy - mr * 0.28f)
                    cubicTo(cx - mr * 0.25f, cy - mr * 0.75f, cx + mr * 0.25f, cy - mr * 0.05f, cx + mr * 0.72f, cy - mr * 0.48f)
                }
                canvas.drawPath(p, motifPaint)
                canvas.drawCircle(cx, cy - mr * 0.58f, mr * 0.11f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 190) })
            }
            "蛇" -> { // Coiled jade serpent S-curve
                val p = Path().apply {
                    moveTo(cx - mr * 0.55f, cy - mr * 0.52f)
                    cubicTo(cx + mr * 0.45f, cy - mr * 0.62f, cx - mr * 0.45f, cy - mr * 0.12f, cx + mr * 0.55f, cy - mr * 0.22f)
                }
                canvas.drawPath(p, motifPaint)
            }
            "马" -> { // Galloping mane sweep & flowing wind lines
                val p = Path().apply {
                    moveTo(cx - mr * 0.65f, cy - mr * 0.22f)
                    quadTo(cx - mr * 0.10f, cy - mr * 0.75f, cx + mr * 0.62f, cy - mr * 0.42f)
                }
                canvas.drawPath(p, motifPaint)
                canvas.drawLine(cx - mr * 0.48f, cy - mr * 0.44f, cx + mr * 0.18f, cy - mr * 0.58f, fineStroke(gold, 1.0f * scale, 115))
            }
            "羊" -> { // Graceful curling ram horns (三阳开泰)
                canvas.drawArc(RectF(cx - mr * 0.72f, cy - mr * 0.64f, cx - mr * 0.02f, cy - mr * 0.14f), 140f, 220f, false, motifPaint)
                canvas.drawArc(RectF(cx + mr * 0.02f, cy - mr * 0.64f, cx + mr * 0.72f, cy - mr * 0.14f), 180f, 220f, false, motifPaint)
            }
            "猴" -> { // Playful curled peach-tail spiral
                canvas.drawArc(RectF(cx - mr * 0.52f, cy - mr * 0.62f, cx + mr * 0.52f, cy - mr * 0.08f), 200f, 240f, false, motifPaint)
                canvas.drawCircle(cx + mr * 0.34f, cy - mr * 0.38f, mr * 0.10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 175) })
            }
            "鸡" -> { // Crowned rooster comb 3-peak arc
                val p = Path().apply {
                    moveTo(cx - mr * 0.52f, cy - mr * 0.26f)
                    lineTo(cx - mr * 0.28f, cy - mr * 0.58f)
                    lineTo(cx, cy - mr * 0.36f)
                    lineTo(cx + mr * 0.28f, cy - mr * 0.62f)
                    lineTo(cx + mr * 0.52f, cy - mr * 0.26f)
                }
                canvas.drawPath(p, motifPaint)
            }
            "狗" -> { // Loyal upright ear silhouette + collar diamond
                val p = Path().apply {
                    moveTo(cx - mr * 0.56f, cy - mr * 0.26f)
                    lineTo(cx - mr * 0.32f, cy - mr * 0.62f)
                    lineTo(cx - mr * 0.08f, cy - mr * 0.36f)
                    lineTo(cx + mr * 0.08f, cy - mr * 0.36f)
                    lineTo(cx + mr * 0.32f, cy - mr * 0.62f)
                    lineTo(cx + mr * 0.56f, cy - mr * 0.26f)
                }
                canvas.drawPath(p, motifPaint)
            }
            else -> { // 猪: Rounded auspicious cloud ears
                canvas.drawArc(RectF(cx - mr * 0.62f, cy - mr * 0.58f, cx + mr * 0.62f, cy - mr * 0.08f), 190f, 160f, false, motifPaint)
                canvas.drawCircle(cx - mr * 0.18f, cy - mr * 0.30f, mr * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 160) })
                canvas.drawCircle(cx + mr * 0.18f, cy - mr * 0.30f, mr * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gold, 160) })
            }
        }

        // Bold calligraphy zodiac character centered slightly lower inside medallion
        val charPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = withAlpha(gold, 218)
            textSize = radius * 0.72f
            typeface = Typeface.SERIF
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val fm = charPaint.fontMetrics
        canvas.drawText(zodiac.animal, cx, cy + radius * 0.16f - (fm.ascent + fm.descent) / 2f, charPaint)

        // Subtle stem-branch caption below medallion
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = withAlpha(gold, 155)
            textSize = (10.5f * scale).coerceAtLeast(9f)
            typeface = Typeface.SERIF
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.10f
        }
        canvas.drawText("${zodiac.stemBranch} · ${zodiac.animal}年", cx, cy + radius + 16f * scale, subPaint)
    }

    /** 小年 · 灶糖暖火：暖橙灯晕 + 剪纸窗花 + 洒金星点 */
    private fun drawMinorNewYearGlow(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, warmRed: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawGoldFoilFlecks(canvas, w, h, scale, gold, stageTop, stageBottom, count = 24)
        drawBokehOrb(canvas, w * 0.22f, stageTop + (stageBottom - stageTop) * 0.45f, 54f * scale, gold, scale)
        drawBokehOrb(canvas, w * 0.34f, stageBottom - 20f * scale, 34f * scale, warmRed, scale)
        drawSubtleWindowLattice(canvas, w * 0.06f, stageTop + 6f * scale, 64f * scale, gold, scale, alpha = 68)
        drawDelicatePlumSprig(canvas, w * 0.05f, stageBottom - 10f * scale, w * 0.42f, stageTop + 16f * scale, gold, warmRed, scale)
    }

    /** 国庆 · 锦绣山河：朱砂底金云远山 + 华灯金芒 + 洒金质感 */
    private fun drawNationalDaySilkMountains(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, crimson: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawGoldFoilFlecks(canvas, w, h, scale, gold, stageTop, stageBottom, count = 34)
        // Golden silk sunrise aura
        drawBokehOrb(canvas, w * 0.78f, stageTop + (stageBottom - stageTop) * 0.32f, 66f * scale, gold, scale)
        // Layered golden-ink mountain ridges across the lower stage
        drawSoftInkMountainWash(canvas, w, stageTop + 14f * scale, stageBottom, gold, crimson, scale)
        // Delicate celebratory starburst rays in upper-right stage corner
        val sx = w * 0.80f
        val sy = stageTop + (stageBottom - stageTop) * 0.34f
        val rayPaint = fineStroke(gold, 1.3f * scale, 130)
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            val r1 = 10f * scale
            val r2 = if (i % 2 == 0) 32f * scale else 20f * scale
            canvas.drawLine(sx + cos(a).toFloat() * r1, sy + sin(a).toFloat() * r1, sx + cos(a).toFloat() * r2, sy + sin(a).toFloat() * r2, rayPaint)
        }
    }

    /** 情人节 · 丝绒玫瑰胶片：暖粉散景光斑 + 复古电影票根锯齿线 */
    private fun drawValentinesRoseFilm(
        canvas: Canvas, w: Int, h: Int, scale: Float, roseGold: Int, blush: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawBokehOrb(canvas, w * 0.20f, stageTop + (stageBottom - stageTop) * 0.42f, 56f * scale, blush, scale)
        drawBokehOrb(canvas, w * 0.78f, stageTop + (stageBottom - stageTop) * 0.38f, 48f * scale, roseGold, scale)
        drawBokehOrb(canvas, w * 0.56f, stageBottom - 16f * scale, 32f * scale, roseGold, scale)
        // Minimalist continuous-line rose bud + dashed ticket stub line
        val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(roseGold, 92)
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * scale
            pathEffect = DashPathEffect(floatArrayOf(6f * scale, 6f * scale), 0f)
        }
        canvas.drawLine(w * 0.09f, stageTop + 10f * scale, w * 0.91f, stageTop + 10f * scale, dash)
        val cx = w * 0.78f
        val cy = stageTop + (stageBottom - stageTop) * 0.54f
        val rp = fineStroke(roseGold, 1.4f * scale, 148)
        canvas.drawCircle(cx, cy, 18f * scale, rp)
        canvas.drawArc(RectF(cx - 11f * scale, cy - 11f * scale, cx + 11f * scale, cy + 11f * scale), 30f, 250f, false, rp)
        canvas.drawArc(RectF(cx - 5f * scale, cy - 5f * scale, cx + 5f * scale, cy + 5f * scale), 120f, 220f, false, rp)
    }

    /** 劳动节 · 假日留声票根：半露黑胶唱片纹路 + 暖阳金晕 */
    private fun drawLaborDaySunlitVinyl(
        canvas: Canvas, w: Int, h: Int, scale: Float, amber: Int, teal: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawBokehOrb(canvas, w * 0.24f, stageTop + (stageBottom - stageTop) * 0.46f, 52f * scale, teal, scale)
        drawBokehOrb(canvas, w * 0.76f, stageTop + (stageBottom - stageTop) * 0.44f, 60f * scale, amber, scale)
        // Half-visible vintage vinyl groove arcs peeking from lower right
        val vx = w * 0.80f
        val vy = stageBottom - 4f * scale
        for (i in 1..5) {
            val r = (18f + i * 10f) * scale
            canvas.drawArc(RectF(vx - r, vy - r, vx + r, vy + r), 185f, 170f, false, fineStroke(amber, 1.1f * scale, 125 - i * 14))
        }
        canvas.drawCircle(vx, vy, 11f * scale, fineStroke(amber, 1.4f * scale, 155))
    }

    /** 万圣夜 · 午夜胶片：琥珀南瓜光斑 + 弦月暗影 */
    private fun drawHalloweenMidnightFilm(
        canvas: Canvas, w: Int, h: Int, scale: Float, pumpkin: Int, violet: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawBokehOrb(canvas, w * 0.22f, stageTop + (stageBottom - stageTop) * 0.50f, 54f * scale, pumpkin, scale)
        drawBokehOrb(canvas, w * 0.74f, stageTop + (stageBottom - stageTop) * 0.42f, 62f * scale, violet, scale)
        drawBokehOrb(canvas, w * 0.52f, stageBottom - 14f * scale, 30f * scale, pumpkin, scale)
        // Crescent moon & tiny floating starlight dots
        val mx = w * 0.79f
        val my = stageTop + (stageBottom - stageTop) * 0.44f
        val mr = 22f * scale
        canvas.drawArc(RectF(mx - mr, my - mr, mx + mr, my + mr), -50f, 230f, false, fineStroke(pumpkin, 1.8f * scale, 175))
        canvas.drawCircle(mx - mr * 1.4f, my - mr * 0.4f, 2.2f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(pumpkin, 180) })
        canvas.drawCircle(mx + mr * 1.2f, my - mr * 0.7f, 1.8f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(violet, 195) })
    }

    /** 跨年夜 · 零点烟火票根：放射星芒烟火 + 零点刻度线 */
    private fun drawNewYearsEveCountdownTicket(
        canvas: Canvas, w: Int, h: Int, scale: Float, gold: Int, rose: Int, stageTop: Float, stageBottom: Float,
    ) {
        drawBokehOrb(canvas, w * 0.24f, stageTop + (stageBottom - stageTop) * 0.45f, 52f * scale, rose, scale)
        drawBokehOrb(canvas, w * 0.76f, stageTop + (stageBottom - stageTop) * 0.40f, 64f * scale, gold, scale)
        // Delicate firework starbursts
        val bursts = listOf(
            Triple(w * 0.78f, stageTop + (stageBottom - stageTop) * 0.42f, 32f * scale),
            Triple(w * 0.62f, stageTop + (stageBottom - stageTop) * 0.64f, 18f * scale),
        )
        for ((bx, by, br) in bursts) {
            for (i in 0 until 16) {
                val a = i * (PI / 8.0)
                val inner = br * 0.28f
                val outer = if (i % 2 == 0) br else br * 0.68f
                canvas.drawLine(
                    bx + cos(a).toFloat() * inner, by + sin(a).toFloat() * inner,
                    bx + cos(a).toFloat() * outer, by + sin(a).toFloat() * outer,
                    fineStroke(gold, 1.2f * scale, 145),
                )
            }
        }
        // Ticket countdown perforation line
        val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(gold, 86)
            style = Paint.Style.STROKE
            strokeWidth = 1.15f * scale
            pathEffect = DashPathEffect(floatArrayOf(5f * scale, 5f * scale), 0f)
        }
        canvas.drawLine(w * 0.09f, stageTop + 8f * scale, w * 0.91f, stageTop + 8f * scale, dash)
    }


    /**
     * Renders a bespoke square Festival Limited Edition cover artwork featuring the festival's
     * aesthetic palette, material texture, and central festive/zodiac emblem — used on the
     * Festival Launch Greeting Card preview and as the festive fallback cover.
     */
    fun renderFestivalCoverArtwork(
        theme: FestivalThemeSpec,
        zodiac: ZodiacYearTheme? = null,
        sizePx: Int = 420,
    ): android.graphics.Bitmap {
        val s = sizePx.coerceIn(180, 720)
        val sc = s.toFloat() / 360f
        val bmp = android.graphics.Bitmap.createBitmap(s, s, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val cTop = parseColorSafe(theme.bgTopHex, AndroidColor.rgb(122, 22, 26))
        val cMid = parseColorSafe(theme.bgMidHex, AndroidColor.rgb(90, 16, 20))
        val cBot = parseColorSafe(theme.bgBottomHex, AndroidColor.rgb(58, 10, 14))
        val accent = parseColorSafe(theme.accentHex, AndroidColor.rgb(236, 198, 120))
        val accent2 = parseColorSafe(theme.secondaryAccentHex, AndroidColor.rgb(201, 74, 56))

        // Base gradient
        canvas.drawRect(
            0f, 0f, s.toFloat(), s.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, s.toFloat(), s.toFloat(),
                    intArrayOf(cTop, cMid, cBot),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        // Center soft glow
        canvas.drawCircle(
            s * 0.5f, s * 0.46f, s * 0.48f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    s * 0.5f, s * 0.46f, s * 0.48f,
                    intArrayOf(withAlpha(accent, if (theme.isLight) 42 else 68), AndroidColor.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )

        if (isWesternOrTicketTheme(theme)) {
            drawFilmGrain(canvas, s, s, sc * 0.65f, accent)
            drawBokehOrb(canvas, s * 0.22f, s * 0.24f, 44f * sc, accent2, sc)
            drawBokehOrb(canvas, s * 0.78f, s * 0.76f, 52f * sc, accent, sc)
            // Vintage vinyl groove rings + circular postmark
            val cx = s * 0.5f
            val cy = s * 0.48f
            for (i in 1..4) {
                canvas.drawCircle(cx, cy, (56f + i * 20f) * sc, fineStroke(accent, 1.1f * sc, 95 - i * 15))
            }
            canvas.drawCircle(cx, cy, 52f * sc, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent2, 55) })
            canvas.drawCircle(cx, cy, 52f * sc, fineStroke(accent, 2.0f * sc, 210))
            val dateCode = when (theme.motif) {
                "PINE_SNOW_STAR" -> "DEC 25"
                "VELVET_ROSE_TICKET" -> "FEB 14"
                "SUNLIT_RECORD_TICKET" -> "MAY 01"
                "MIDNIGHT_LANTERN_FILM" -> "OCT 31"
                "COUNTDOWN_FIREWORK_TICKET" -> "DEC 31"
                else -> "JAN 01"
            }
            val p1 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, 245)
                textSize = 24f * sc
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.08f
            }
            val fm1 = p1.fontMetrics
            canvas.drawText(dateCode, cx, cy - 4f * sc - (fm1.ascent + fm1.descent) / 2f, p1)
            val p2 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = withAlpha(accent, 195)
                textSize = 13f * sc
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.14f
            }
            val fm2 = p2.fontMetrics
            canvas.drawText(theme.shortLabel, cx, cy + 22f * sc - (fm2.ascent + fm2.descent) / 2f, p2)
        } else {
            drawXuanPaperTexture(canvas, s, s, sc * 0.6f, theme.isLight, accent)
            drawGoldFoilFlecks(canvas, s, s, sc * 0.7f, accent, s * 0.08f, s * 0.92f, count = 18)
            // Delicate Song-dynasty double frame
            val pad = 22f * sc
            canvas.drawRoundRect(RectF(pad, pad, s - pad, s - pad), 22f * sc, 22f * sc, fineStroke(accent, 1.8f * sc, 150))
            canvas.drawRoundRect(RectF(pad + 8f * sc, pad + 8f * sc, s - pad - 8f * sc, s - pad - 8f * sc), 16f * sc, 16f * sc, fineStroke(accent, 0.9f * sc, 85))

            if (theme.includeZodiacBadge && zodiac != null) {
                drawZodiacAnnualEmblem(
                    canvas = canvas,
                    cx = s * 0.5f,
                    cy = s * 0.46f,
                    radius = 84f * sc,
                    zodiac = zodiac,
                    gold = accent,
                    crimson = accent2,
                    scale = sc * 1.15f,
                )
            } else {
                val cx = s * 0.5f
                val cy = s * 0.46f
                canvas.drawCircle(cx, cy, 74f * sc, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent2, if (theme.isLight) 34 else 52) })
                canvas.drawCircle(cx, cy, 74f * sc, fineStroke(accent, 2.0f * sc, 185))
                canvas.drawCircle(cx, cy, 62f * sc, fineStroke(accent, 1.0f * sc, 115))
                val chPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = withAlpha(if (theme.isLight) parseColorSafe(theme.primaryTextHex, AndroidColor.DKGRAY) else accent, 240)
                    textSize = 48f * sc
                    typeface = Typeface.SERIF
                    isFakeBoldText = true
                    textAlign = Paint.Align.CENTER
                }
                val fm = chPaint.fontMetrics
                canvas.drawText(theme.shortLabel.take(2), cx, cy - (fm.ascent + fm.descent) / 2f, chPaint)
                val sub = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    color = withAlpha(accent, 195)
                    textSize = 15f * sc
                    typeface = Typeface.SERIF
                    textAlign = Paint.Align.CENTER
                    letterSpacing = 0.16f
                }
                canvas.drawText(theme.sealChars, cx, cy + 98f * sc, sub)
            }
        }
        return bmp
    }

}
