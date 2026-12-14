package com.cloudwrist.music.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class MediaColorSchemeTest {
    @Test
    fun artworkThemesKeepControlsAndTextReadable() {
        for (seed in listOf(Color.Black, Color.White, Color.Red, Color.Green, Color.Blue, Color(0xffcd8b47))) {
            val colors = mediaColorScheme(seed)
            for ((background, foreground) in listOf(
                colors.primary to colors.onPrimary,
                colors.secondary to colors.onSecondary,
                colors.tertiaryContainer to colors.onTertiaryContainer,
                colors.background to colors.onSurface,
                colors.background to colors.onSurfaceVariant,
            )) {
                val first = luminance(background)
                val second = luminance(foreground)
                val contrast = (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
                assertTrue("Unclear media control for seed $seed: $contrast", contrast >= 4.5)
            }
            assertEquals(Color.Black, colors.background)
        }
    }

    @Test
    fun fallbackDoesNotInventAnArtworkHue() {
        val colors = mediaColorScheme(null)
        for (color in listOf(colors.primary, colors.secondary, colors.tertiaryContainer, colors.surfaceContainer)) {
            val argb = color.toArgb()
            val red = (argb shr 16) and 255
            val green = (argb shr 8) and 255
            val blue = argb and 255
            assertTrue(maxOf(red, green, blue) - minOf(red, green, blue) <= 1)
        }
    }

    private fun luminance(color: Color): Double {
        val argb = color.toArgb()
        fun channel(shift: Int): Double {
            val value = ((argb shr shift) and 255) / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return channel(16) * 0.2126 + channel(8) * 0.7152 + channel(0) * 0.0722
    }
}
