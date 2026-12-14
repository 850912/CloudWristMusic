package com.cloudwrist.music.ui

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.QuantizerCelebi
import com.google.android.material.color.utilities.Score
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.WeakHashMap

internal data class ArtworkTheme(
    val seed: Color,
    val secondarySeed: Color,
    val colors: ColorScheme,
)

private object ArtworkThemes {
    private val cache = WeakHashMap<Bitmap, ArtworkTheme>()

    @android.annotation.SuppressLint("RestrictedApi")
    suspend fun load(artwork: Bitmap): ArtworkTheme = withContext(Dispatchers.Default) {
        synchronized(cache) { cache[artwork] }?.let { return@withContext it }
        val source = if (artwork.config == Bitmap.Config.HARDWARE) artwork.copy(Bitmap.Config.ARGB_8888, false) else artwork
        val size = 48
        val thumbnail = Bitmap.createScaledBitmap(source, size, size, true)
        val theme = try {
            val pixels = IntArray(size * size)
            thumbnail.getPixels(pixels, 0, size, 0, 0, size, size)
            val quantized = QuantizerCelebi.quantize(pixels, 32)
            val totalPixels = pixels.size.toDouble().coerceAtLeast(1.0)

            // Pick the most dominant actual cover color (weighted by area + chroma) as fallback — never default blue,
            // and never a tiny 1% outlier artifact pixel!
            var dominantArgb = 0xFF808080.toInt()
            var dominantWeight = -1.0
            var maxMeaningfulChroma = 0.0
            for ((argb, count) in quantized) {
                val ratio = count / totalPixels
                if (ratio < 0.025) continue // ignore tiny noise pixels
                val hct = Hct.fromInt(argb)
                if (hct.tone !in 10.0..92.0) continue
                if (hct.chroma > maxMeaningfulChroma) maxMeaningfulChroma = hct.chroma
                val weight = ratio * (1.0 + (hct.chroma / 32.0).coerceAtMost(1.8))
                if (weight > dominantWeight) {
                    dominantWeight = weight
                    dominantArgb = argb
                }
            }

            val primaryArgb = if (maxMeaningfulChroma < 8.0) {
                dominantArgb
            } else {
                Score.score(quantized, 1, dominantArgb, true).firstOrNull() ?: dominantArgb
            }

            val primaryHct = Hct.fromInt(primaryArgb)
            val seed = if (maxMeaningfulChroma < 8.0) {
                Color(primaryArgb)
            } else {
                Color(Hct.from(primaryHct.hue, primaryHct.chroma.coerceIn(26.0, 62.0), primaryHct.tone.coerceIn(34.0, 54.0)).toInt())
            }
            // Derive a cohesive deeper analogous shade from the SAME primary cover hue so the backdrop never clashes.
            val secondarySeed = if (maxMeaningfulChroma < 8.0) {
                seed
            } else {
                val analogHue = (primaryHct.hue + 14.0) % 360.0
                Color(Hct.from(analogHue, (primaryHct.chroma * 0.78).coerceIn(18.0, 48.0), (primaryHct.tone * 0.85).coerceIn(26.0, 44.0)).toInt())
            }
            ArtworkTheme(seed, secondarySeed, mediaColorScheme(seed))
        } finally {
            if (thumbnail !== source) thumbnail.recycle()
            if (source !== artwork) source.recycle()
        }
        synchronized(cache) { cache[artwork] = theme }
        theme
    }
}

@Composable
internal fun rememberArtworkTheme(artwork: Bitmap?, fallback: ColorScheme, awaitingArtwork: Boolean): ArtworkTheme {
    val theme by produceState(ArtworkTheme(fallback.secondary, fallback.tertiary, fallback), artwork, fallback, awaitingArtwork) {
        if (artwork == null) {
            if (awaitingArtwork) return@produceState
            delay(220)
            value = ArtworkTheme(fallback.secondary, fallback.tertiary, fallback)
        } else {
            try { value = ArtworkThemes.load(artwork) }
            catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) { value = ArtworkTheme(fallback.secondary, fallback.tertiary, fallback) }
        }
    }
    return theme
}
