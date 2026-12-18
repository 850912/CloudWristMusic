package com.cloudwrist.music.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

/**
 * Refined Apple iOS floating glass Dock shell (phone-only).
 * Uses a SINGLE clean backdrop pass (vibrancy + smooth blur + subtle rim-only lens + specular Highlight/Shadow)
 * with zero double-refraction distortion.
 */
private val DockOuterContourBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.34f),
        Color.White.copy(alpha = 0.12f),
        Color.White.copy(alpha = 0.22f),
    ),
)

private val DockSolidBorderBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.16f),
        Color.White.copy(alpha = 0.05f),
    ),
)

internal fun Modifier.phoneDockSurface(
    backdrop: Backdrop?,
    shape: Shape,
    style: DockStyle,
    opacityPercent: Int,
    reducedMotion: Boolean,
    tonalBase: Color,
): Modifier {
    val effectiveStyle = if (reducedMotion || backdrop == null) DockStyle.SOLID_M3E else style
    val alpha = (opacityPercent.coerceIn(0, 100) / 100f)

    return when (effectiveStyle) {
        DockStyle.LIQUID_GLASS -> {
            // Full iOS 27 measured Liquid Glass optics (zero visual compromise, zero Modifier.composed subcomposition!)
            val glassTint = Color(0xFF121620).copy(alpha = (0.07f + alpha * 0.38f).coerceIn(0.06f, 0.52f))
            this
                .drawBackdrop(
                    backdrop = backdrop!!,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        blur(4f.dp.toPx())
                        lens(
                            refractionHeight = 16f.dp.toPx(),
                            refractionAmount = 32f.dp.toPx(),
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    },
                    highlight = { Highlight.Default },
                    shadow = { Shadow.Default },
                    innerShadow = { InnerShadow.Default },
                    onDrawSurface = {
                        drawRect(glassTint)
                    },
                )
                .border(0.75.dp, DockOuterContourBrush, shape)
        }
        DockStyle.FROSTED -> {
            val frostedTint = Color(0xFF141822).copy(alpha = (0.22f + alpha * 0.42f).coerceIn(0.18f, 0.64f))
            this.drawBackdrop(
                backdrop = backdrop!!,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(24f.dp.toPx())
                },
                highlight = { Highlight.Default },
                shadow = { Shadow.Default },
                onDrawSurface = {
                    drawRect(frostedTint)
                    drawRect(Color.White.copy(alpha = 0.05f))
                },
            )
            .border(0.8.dp, DockOuterContourBrush, shape)
        }
        DockStyle.SOLID_M3E -> {
            val solidAlpha = (0.64f + alpha * 0.36f).coerceIn(0.60f, 1.0f)
            this
                .clip(shape)
                .background(tonalBase.copy(alpha = solidAlpha))
                .border(0.8.dp, DockSolidBorderBrush, shape)
        }
    }
}

/**
 * iOS 26/27 Liquid Glass droplet indicator rendered BEHIND crisp icons & labels (phone-only):
 * - At rest: calm, flush specular glass inset (zero extra shader pass).
 * - In motion (dragging or spring-gliding between tabs): morphs into a live optical glass droplet
 *   with curved rim refraction (`lens` + chromatic dispersion), directional specular caustic sheen,
 *   and subtle inner luminance — eliminating the rigid "plastic tab" feel while keeping icons 100% sharp.
 */
internal fun Modifier.phoneDockSelectionBubble(
    backdrop: Backdrop?,
    shape: Shape,
    style: DockStyle,
    dragging: Boolean,
    reducedMotion: Boolean,
    primaryContainer: Color,
    motionEnergy: Float = 0f,
    sheenShift: Float = 0f,
): Modifier {
    val effectiveStyle = if (reducedMotion || backdrop == null) DockStyle.SOLID_M3E else style
    val energy = (if (dragging) maxOf(motionEnergy, 0.75f) else motionEnergy).coerceIn(0f, 1f)
    return when (effectiveStyle) {
        DockStyle.LIQUID_GLASS -> {
            val activeLens = energy >= 0.05f
            val rimTop = 0.34f + 0.34f * energy
            val rimBottom = 0.12f + 0.22f * energy
            val fillTop = 0.19f + 0.14f * energy
            val fillMid = 0.10f + 0.06f * energy
            val fillBottom = 0.07f + 0.08f * energy
            val shift = sheenShift.coerceIn(-1f, 1f)
            val rimBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = rimTop),
                    (0.5f + shift * 0.22f).coerceIn(0.18f, 0.82f) to Color.White.copy(alpha = 0.08f + 0.14f * energy),
                    1.0f to Color.White.copy(alpha = rimBottom),
                ),
                start = Offset(0f, 0f),
                end = Offset(240f, 120f),
            )
            if (activeLens) {
                this
                    .drawBackdrop(
                        backdrop = backdrop!!,
                        shape = { shape },
                        effects = {
                            vibrancy()
                            blur((1.5f + 1.5f * (1f - energy)).dp.toPx())
                            lens(
                                refractionHeight = (10f + 5f * energy).dp.toPx(),
                                refractionAmount = (20f + 14f * energy).dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        highlight = { Highlight.Default },
                        shadow = { Shadow.Default },
                        innerShadow = { InnerShadow.Default },
                        onDrawSurface = {
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = fillTop * 0.85f),
                                        Color.White.copy(alpha = fillMid * 0.55f),
                                        Color.White.copy(alpha = fillBottom * 0.75f),
                                    ),
                                ),
                            )
                            // Directional liquid caustic reflection leaning into motion velocity
                            val cx = size.width * (0.5f + shift * 0.26f)
                            drawRect(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.26f * energy),
                                        Color.Transparent,
                                    ),
                                    center = Offset(cx, size.height * 0.22f),
                                    radius = size.width * 0.65f,
                                ),
                            )
                        },
                    )
                    .border(width = (0.75f + 0.35f * energy).dp, brush = rimBrush, shape = shape)
            } else {
                this
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = fillTop),
                                Color.White.copy(alpha = fillMid),
                                Color.White.copy(alpha = fillBottom),
                            ),
                        ),
                    )
                    .border(
                        width = 0.7.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = rimTop),
                                Color.White.copy(alpha = 0.10f),
                                Color.White.copy(alpha = rimBottom),
                            ),
                        ),
                        shape = shape,
                    )
            }
        }
        DockStyle.FROSTED -> {
            val topAlpha = if (dragging) 0.24f else 0.17f
            val bottomAlpha = if (dragging) 0.11f else 0.08f
            val rimTop = if (dragging) 0.40f else 0.28f
            this
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = topAlpha),
                            Color.White.copy(alpha = bottomAlpha),
                        ),
                    ),
                )
                .border(
                    width = 0.65.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = rimTop),
                            Color.White.copy(alpha = 0.06f),
                        ),
                    ),
                    shape = shape,
                )
        }
        DockStyle.SOLID_M3E -> {
            this
                .clip(shape)
                .background(primaryContainer.copy(alpha = 0.94f))
        }
    }
}

/**
 * Mathematically 100% seamless periodic Apple Music fluid mesh AGSL shader:
 * ALL time multipliers are strict INTEGERS (1.0, 2.0) of uTime in [0, 2*PI],
 * guaranteeing sin(k*2*PI + phi) == sin(phi) with ZERO snap-back when the animation loops!
 */
private const val APPLE_FLUID_MESH_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uIntensity;
uniform float uAmplitude;
uniform float2 uC0;
uniform float2 uC1;
uniform float2 uC2;
uniform float2 uC3;
uniform float4 uColor0;
uniform float4 uColor1;
uniform float4 uColor2;
uniform float4 uColor3;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0));
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    float t = uTime;
    float amp = clamp(uAmplitude, 0.35, 1.4);

    // Full 2-stage organic domain warp with CPU-precomputed pole orbits (100% lossless visuals, fewer per-pixel trig ops)
    float2 w = p;
    w.x += 0.22 * amp * sin(p.y * 2.6 + t) + 0.12 * amp * cos(p.x * 2.2 - 2.0 * t);
    w.y += 0.22 * amp * cos(p.x * 2.5 - t) + 0.12 * amp * sin(p.y * 2.0 + 2.0 * t);
    w.x += 0.09 * amp * sin(w.y * 3.2 - t + 1.1);
    w.y += 0.09 * amp * cos(w.x * 3.0 + t + 0.7);

    float2 d0 = w - uC0;
    float2 d1 = w - uC1;
    float2 d2 = w - uC2;
    float2 d3 = w - uC3;
    float w0 = exp(-dot(d0, d0) * 4.4);
    float w1 = exp(-dot(d1, d1) * 3.8);
    float w2 = exp(-dot(d2, d2) * 4.2);
    float w3 = exp(-dot(d3, d3) * 4.8);
    float wSum = w0 + w1 + w2 + w3 + 0.10;

    float3 col = (uColor0.rgb * w0 + uColor1.rgb * w1 + uColor2.rgb * w2 + uColor3.rgb * w3) / wSum;

    float r = clamp(0.5 + 0.5 * sin(w.x * 3.0 + w.y * 2.6 + t), 0.0, 1.0);
    float ridge = r * r * r;
    col += uColor3.rgb * ridge * 0.22 * uIntensity;

    float vig = clamp(1.06 - length(p) * 0.58, 0.36, 1.0);
    float3 deepBase = uColor1.rgb * 0.22;
    col = mix(deepBase, col, uIntensity) * vig;
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

private fun boostChroma(color: Color, saturationBoost: Float, luminanceTarget: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (color.red * 255f).toInt().coerceIn(0, 255),
            (color.green * 255f).toInt().coerceIn(0, 255),
            (color.blue * 255f).toInt().coerceIn(0, 255),
        ),
        hsv,
    )
    hsv[1] = (hsv[1] * saturationBoost).coerceIn(0.28f, 0.92f)
    hsv[2] = luminanceTarget.coerceIn(0.08f, 0.96f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private fun shiftHue(color: Color, degrees: Float, saturationBoost: Float, valueTarget: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (color.red * 255f).toInt().coerceIn(0, 255),
            (color.green * 255f).toInt().coerceIn(0, 255),
            (color.blue * 255f).toInt().coerceIn(0, 255),
        ),
        hsv,
    )
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    hsv[1] = (hsv[1] * saturationBoost).coerceIn(0.32f, 0.90f)
    hsv[2] = valueTarget.coerceIn(0.12f, 0.92f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Apple Music-style GPU AGSL RuntimeShader fluid mesh background paired with Monet dynamic colors.
 * Runs in a single native GPU fragment pass on Android 13+ (both Phone and Wear OS 4+);
 * falls back cleanly on older Android versions.
 */
@Composable
internal fun AppleMusicFluidMeshBackground(
    tone: Color,
    secondaryTone: Color,
    primaryContainer: Color,
    accent: Color,
    phase: State<Float>,
    strength: Float,
    amplitude: Float = 0.8f,
    driftEnabled: Boolean,
) {
    val intensity = (0.58f + 0.40f * strength).coerceIn(0.25f, 0.98f)
    // Cap value for low-saturation/white covers so fluid aurora remains deep & cinematic with crisp white-text contrast!
    val polePrimary = remember(tone) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(tone.toArgb(), hsv)
        val vCap = if (hsv[1] < 0.16f) 0.34f else 0.52f
        boostChroma(tone, 1.35f, vCap)
    }
    val poleDeepShadow = remember(tone, primaryContainer) { boostChroma(lerp(tone, primaryContainer, 0.4f), 1.15f, 0.12f) }
    val poleAnalogous = remember(secondaryTone, tone) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(secondaryTone.toArgb(), hsv)
        val vCap = if (hsv[1] < 0.16f) 0.28f else 0.42f
        if (secondaryTone == tone) shiftHue(tone, 38f, 1.25f, vCap) else shiftHue(secondaryTone, 24f, 1.25f, vCap)
    }
    val poleHighlight = remember(accent) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
        val vCap = if (hsv[1] < 0.16f) 0.42f else 0.62f
        boostChroma(accent, 1.20f, vCap)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(APPLE_FLUID_MESH_AGSL) }
        val brush = remember(shader) { ShaderBrush(shader) }
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    onDrawBehind {
                        val t = (if (driftEnabled) phase.value else 1.25f).toDouble()
                        shader.setFloatUniform("uResolution", size.width, size.height)
                        shader.setFloatUniform("uTime", t.toFloat())
                        shader.setFloatUniform("uIntensity", intensity)
                        shader.setFloatUniform("uAmplitude", amplitude.coerceIn(0.35f, 1.4f))
                        shader.setFloatUniform("uC0", (0.36 * kotlin.math.sin(t)).toFloat(), (0.38 * kotlin.math.cos(t) - 0.12).toFloat())
                        shader.setFloatUniform("uC1", (0.42 * kotlin.math.cos(t + 1.9)).toFloat(), (0.34 * kotlin.math.sin(t + 1.1) + 0.14).toFloat())
                        shader.setFloatUniform("uC2", (0.34 * kotlin.math.sin(2.0 * t + 3.5)).toFloat(), (0.40 * kotlin.math.cos(t + 2.6) - 0.04).toFloat())
                        shader.setFloatUniform("uC3", (0.38 * kotlin.math.cos(t + 4.9)).toFloat(), (0.32 * kotlin.math.sin(2.0 * t + 4.0) + 0.08).toFloat())
                        shader.setFloatUniform("uColor0", polePrimary.red, polePrimary.green, polePrimary.blue, 1f)
                        shader.setFloatUniform("uColor1", poleDeepShadow.red, poleDeepShadow.green, poleDeepShadow.blue, 1f)
                        shader.setFloatUniform("uColor2", poleAnalogous.red, poleAnalogous.green, poleAnalogous.blue, 1f)
                        shader.setFloatUniform("uColor3", poleHighlight.red, poleHighlight.green, poleHighlight.blue, 1f)
                        drawRect(brush = brush)
                    }
                },
        )
    } else {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val b1 = Brush.radialGradient(
                        listOf(polePrimary.copy(alpha = 0.88f * intensity), Color.Transparent),
                        center = Offset(size.width * 0.28f, size.height * 0.26f),
                        radius = size.maxDimension * 0.85f,
                    )
                    val b2 = Brush.radialGradient(
                        listOf(poleAnalogous.copy(alpha = 0.82f * intensity), Color.Transparent),
                        center = Offset(size.width * 0.78f, size.height * 0.72f),
                        radius = size.maxDimension * 0.82f,
                    )
                    val b3 = Brush.radialGradient(
                        listOf(poleHighlight.copy(alpha = 0.55f * intensity), Color.Transparent),
                        center = Offset(size.width * 0.65f, size.height * 0.22f),
                        radius = size.maxDimension * 0.72f,
                    )
                    onDrawBehind {
                        drawRect(poleDeepShadow)
                        drawRect(b1)
                        drawRect(b2)
                        drawRect(b3)
                    }
                },
        )
    }
}
