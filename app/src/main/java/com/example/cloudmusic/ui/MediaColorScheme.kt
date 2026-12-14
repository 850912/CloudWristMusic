@file:Suppress("RestrictedApi")

package com.cloudwrist.music.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.wear.compose.material3.ColorScheme
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.SchemeMonochrome
import com.google.android.material.color.utilities.SchemeTonalSpot

@android.annotation.SuppressLint("RestrictedApi")
internal fun mediaColorScheme(seed: Color?): ColorScheme {
    val scheme: DynamicScheme = if (seed != null) {
        val raw = Hct.fromInt(seed.toArgb())
        if (raw.chroma < 6.0) {
            SchemeMonochrome(raw, true, 0.0)
        } else {
            // SchemeTonalSpot stays 100% faithful to the actual album cover hue without inventing clashing hues.
            val faithful = Hct.from(raw.hue, raw.chroma.coerceIn(24.0, 62.0), raw.tone.coerceIn(38.0, 58.0))
            SchemeTonalSpot(faithful, true, 0.0)
        }
    } else {
        SchemeMonochrome(Hct.fromInt(0xff808080.toInt()), true, 0.0)
    }
    return ColorScheme(
        primary = Color(scheme.primary),
        primaryDim = Color(scheme.primaryPalette.tone(72)),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimary = Color(scheme.onPrimary),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        secondary = Color(scheme.secondary),
        secondaryDim = Color(scheme.secondaryPalette.tone(72)),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondary = Color(scheme.onSecondary),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        tertiaryDim = Color(scheme.tertiaryPalette.tone(72)),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiary = Color(scheme.onTertiary),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        surfaceContainerLow = Color(scheme.neutralPalette.tone(10)),
        surfaceContainer = Color(scheme.neutralPalette.tone(15)),
        surfaceContainerHigh = Color(scheme.neutralPalette.tone(21)),
        onSurface = Color(scheme.onSurface),
        onSurfaceVariant = Color(scheme.onSurfaceVariant),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        background = Color.Black,
        onBackground = Color(scheme.onBackground),
        error = Color(scheme.error),
        errorDim = Color(scheme.errorPalette.tone(70)),
        errorContainer = Color(scheme.errorContainer),
        onError = Color(scheme.onError),
        onErrorContainer = Color(scheme.onErrorContainer),
    )
}
