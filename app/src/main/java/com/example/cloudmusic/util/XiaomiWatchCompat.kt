package com.cloudwrist.music.util

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build

/**
 * Targeted compatibility guard strictly scoped to Xiaomi / Redmi full-smartwatches
 * (e.g. Xiaomi Watch 5 HyperOS, Xiaomi Watch 2 / 2 Pro Wear OS, Mi Watch).
 *
 * Strictly returns `false` on ALL phones (including Xiaomi / Redmi phones) and on all
 * non-Xiaomi smartwatches (Samsung Galaxy Watch, Pixel Watch, OPPO/OnePlus Watch, TicWatch).
 */
internal object XiaomiWatchCompat {
    private val xiaomiWatchModelPrefixes = listOf(
        "m2235w",
        "m2312w",
        "m2425w",
        "m2426w",
        "m2515w",
        "xiaomi watch",
        "mi watch",
        "redmi watch",
    )

    fun isWatchContext(context: Context): Boolean {
        val pm = context.packageManager
        val hasWatchFeature = runCatching {
            pm.hasSystemFeature(PackageManager.FEATURE_WATCH)
        }.getOrDefault(false)
        val config = context.resources.configuration
        val isWatchUi = (config.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_WATCH
        return hasWatchFeature || isWatchUi || config.isScreenRound || config.smallestScreenWidthDp < 300
    }

    fun isXiaomiWatchDevice(
        isWatch: Boolean,
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        device: String = Build.DEVICE.orEmpty(),
    ): Boolean {
        if (!isWatch) return false
        val mfg = manufacturer.lowercase()
        val br = brand.lowercase()
        val mod = model.lowercase()
        val dev = device.lowercase()
        if ("xiaomi" in mfg || "xiaomi" in br || "redmi" in mfg || "redmi" in br) {
            return true
        }
        return xiaomiWatchModelPrefixes.any { prefix ->
            mod.startsWith(prefix) || dev.startsWith(prefix) || prefix in mod
        }
    }

    fun isXiaomiWatch(context: Context): Boolean = isXiaomiWatchDevice(isWatch = isWatchContext(context))
}
