@file:Suppress("RestrictedApi")

package com.cloudwrist.music.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.wear.compose.material3.ColorScheme
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.SchemeTonalSpot

/**
 * Generates a dark-mode Monet Material 3 ColorScheme with strict WCAG legibility guarantees:
 * - For white / silver / low-chroma covers (chroma < 8), builds a refined dark obsidian-silver
 *   palette instead of raw SchemeMonochrome (which produces blinding white primary / light-gray
 *   containers that destroy white-text legibility).
 * - For chromatic covers (including bright pastel yellow/cyan/white-dominant art), clamps
 *   primaryContainer/secondaryContainer tones into deep rich jewel ranges (tone <= 30) and
 *   dynamically selects high-contrast ink for onPrimary/onSecondary so text & icons ALWAYS pop.
 */
@android.annotation.SuppressLint("RestrictedApi")
internal fun mediaColorScheme(seed: Color?): ColorScheme {
    val raw = seed?.let { Hct.fromInt(it.toArgb()) }
    if (raw == null || raw.chroma < 8.0) {
        return ColorScheme(
            primary = Color(0xFFE2E2E2),
            primaryDim = Color(0xFFB8B8B8),
            primaryContainer = Color(0xFF2C2C2C),
            onPrimary = Color(0xFF121212),
            onPrimaryContainer = Color(0xFFF5F5F5),
            secondary = Color(0xFFCCCCCC),
            secondaryDim = Color(0xFFA6A6A6),
            secondaryContainer = Color(0xFF242424),
            onSecondary = Color(0xFF141414),
            onSecondaryContainer = Color(0xFFECECEC),
            tertiary = Color(0xFFBEBEBE),
            tertiaryDim = Color(0xFF989898),
            tertiaryContainer = Color(0xFF222222),
            onTertiary = Color(0xFF141414),
            onTertiaryContainer = Color(0xFFE8E8E8),
            surfaceContainerLow = Color(0xFF141414),
            surfaceContainer = Color(0xFF1C1C1C),
            surfaceContainerHigh = Color(0xFF262626),
            onSurface = Color(0xFFF5F5F5),
            onSurfaceVariant = Color(0xFFC4C4C4),
            outline = Color(0xFF808080),
            outlineVariant = Color(0xFF3D3D3D),
            background = Color.Black,
            onBackground = Color(0xFFF5F5F5),
            error = Color(0xFFFFB4AB),
            errorDim = Color(0xFFE58A80),
            errorContainer = Color(0xFF690005),
            onError = Color(0xFF410002),
            onErrorContainer = Color(0xFFFFDAD6),
        )
    }

    val faithful = Hct.from(raw.hue, raw.chroma.coerceIn(24.0, 60.0), raw.tone.coerceIn(36.0, 54.0))
    val scheme: DynamicScheme = SchemeTonalSpot(faithful, true, 0.0)
    val primary = Color(scheme.primaryPalette.tone(80))
    val onPrimary = if (primary.luminance() > 0.36f) Color(scheme.primaryPalette.tone(14)) else Color(scheme.primaryPalette.tone(96))
    val primaryContainer = Color(scheme.primaryPalette.tone(26))
    val onPrimaryContainer = Color(scheme.primaryPalette.tone(94))
    val secondary = Color(scheme.secondaryPalette.tone(78))
    val onSecondary = if (secondary.luminance() > 0.36f) Color(scheme.secondaryPalette.tone(14)) else Color(scheme.secondaryPalette.tone(96))
    val secondaryContainer = Color(scheme.secondaryPalette.tone(24))
    val onSecondaryContainer = Color(scheme.secondaryPalette.tone(92))

    return ColorScheme(
        primary = primary,
        primaryDim = Color(scheme.primaryPalette.tone(70)),
        primaryContainer = primaryContainer,
        onPrimary = onPrimary,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        secondaryDim = Color(scheme.secondaryPalette.tone(70)),
        secondaryContainer = secondaryContainer,
        onSecondary = onSecondary,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = Color(scheme.tertiaryPalette.tone(80)),
        tertiaryDim = Color(scheme.tertiaryPalette.tone(70)),
        tertiaryContainer = Color(scheme.tertiaryPalette.tone(26)),
        onTertiary = Color(scheme.tertiaryPalette.tone(14)),
        onTertiaryContainer = Color(scheme.tertiaryPalette.tone(94)),
        surfaceContainerLow = Color(scheme.neutralPalette.tone(10)),
        surfaceContainer = Color(scheme.neutralPalette.tone(15)),
        surfaceContainerHigh = Color(scheme.neutralPalette.tone(21)),
        onSurface = Color(scheme.neutralPalette.tone(95)),
        onSurfaceVariant = Color(scheme.neutralVariantPalette.tone(80)),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        background = Color.Black,
        onBackground = Color(scheme.neutralPalette.tone(95)),
        error = Color(scheme.error),
        errorDim = Color(scheme.errorPalette.tone(70)),
        errorContainer = Color(scheme.errorContainer),
        onError = Color(scheme.onError),
        onErrorContainer = Color(scheme.onErrorContainer),
    )
}
