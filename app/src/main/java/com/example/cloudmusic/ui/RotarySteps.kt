package com.cloudwrist.music.ui

import kotlin.math.abs

internal class RotarySteps(private val threshold: Float, private val maxSteps: Int = 4) {
    init { require(threshold.isFinite() && threshold > 0f && maxSteps > 0) }
    private var remainder = 0f
    private var lastTime = 0L

    fun consume(delta: Float, time: Long): Int {
        if (!delta.isFinite() || delta == 0f) return 0
        if (time - lastTime > 350 || remainder * delta < 0) remainder = 0f
        lastTime = time
        remainder += delta.coerceIn(-threshold * maxSteps, threshold * maxSteps)
        val steps = (remainder / threshold).toInt().coerceIn(-maxSteps, maxSteps)
        remainder -= steps * threshold
        if (abs(remainder) < 0.001f) remainder = 0f
        return steps
    }

    fun reset() { remainder = 0f; lastTime = 0L }
}
