package com.cloudwrist.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Shared root HazeState powered by Chris Banes' open-source Haze library (Apache 2.0).
 * Non-null ONLY when the user selects [DockStyle.FROSTED] and reduced motion is off,
 * ensuring zero extra render-pass overhead when using Liquid Glass or Solid M3E.
 */
internal val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * Applies translucent frosted glass (powered by open-source Haze) to buttons, cards, and chips
 * when [DockStyle.FROSTED] is active, or refined translucent glass-tinted surfaces in [DockStyle.LIQUID_GLASS].
 * Falls back cleanly to solid M3E fill when reduced motion is enabled or [DockStyle.SOLID_M3E] is selected.
 */
@Composable
internal fun Modifier.adaptiveMaterialSurface(
    shape: Shape,
    selected: Boolean = false,
    fillColor: Color,
    accentColor: Color,
    isCircularButton: Boolean = false,
): Modifier {
    val customization = LocalUiCustomization.current
    val reduced = LocalReducedMotion.current
    val hazeState = LocalHazeState.current
    val style = if (reduced) DockStyle.SOLID_M3E else customization.dockStyle
    val opacityFraction = (customization.dockOpacity.coerceIn(0, 100) / 100f)

    return when {
        style == DockStyle.FROSTED && hazeState != null -> {
            val tintBase = if (selected) {
                lerp(accentColor, Color(0xFF141821), 0.56f)
            } else {
                Color(0xFF121620)
            }
            val tintAlpha = if (selected) {
                (0.28f + opacityFraction * 0.24f).coerceIn(0.24f, 0.56f)
            } else if (isCircularButton) {
                (0.22f + opacityFraction * 0.22f).coerceIn(0.18f, 0.48f)
            } else {
                (0.20f + opacityFraction * 0.24f).coerceIn(0.16f, 0.50f)
            }
            val hazeStyle = remember(tintBase, tintAlpha, selected) {
                HazeStyle(
                    backgroundColor = Color(0xFF10131A),
                    tints = listOf(
                        HazeTint(tintBase.copy(alpha = tintAlpha)),
                        HazeTint(Color.White.copy(alpha = if (selected) 0.08f else 0.04f)),
                    ),
                    blurRadius = if (isCircularButton) 18.dp else 22.dp,
                    noiseFactor = 0.045f,
                )
            }
            val borderBrush = remember(selected) {
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (selected) 0.40f else 0.24f),
                        Color.White.copy(alpha = if (selected) 0.14f else 0.08f),
                    ),
                )
            }
            this
                .clip(shape)
                .hazeEffect(state = hazeState, style = hazeStyle)
                .border(0.75.dp, borderBrush, shape)
        }
        style == DockStyle.LIQUID_GLASS -> {
            // Subtle translucent glass-tinted buttons that pair harmoniously with the Liquid Glass dock
            val glassAlpha = if (selected) 0.72f else if (isCircularButton) 0.56f else 0.62f
            val borderBrush = remember(selected) {
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (selected) 0.28f else 0.15f),
                        Color.White.copy(alpha = 0.05f),
                    ),
                )
            }
            this
                .clip(shape)
                .background(fillColor.copy(alpha = glassAlpha))
                .border(0.65.dp, borderBrush, shape)
        }
        else -> {
            this
                .clip(shape)
                .background(fillColor)
        }
    }
}
