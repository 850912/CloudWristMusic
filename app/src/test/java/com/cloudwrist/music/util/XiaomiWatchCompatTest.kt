package com.cloudwrist.music.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XiaomiWatchCompatTest {
    @Test
    fun matchesXiaomiAndRedmiSmartwatchesOnly() {
        assertTrue(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = true, manufacturer = "Xiaomi", brand = "Xiaomi", model = "M2235W1", device = "ruby"))
        assertTrue(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = true, manufacturer = "Xiaomi", brand = "Xiaomi", model = "Xiaomi Watch 5", device = "watch5"))
        assertTrue(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = true, manufacturer = "Xiaomi", brand = "Redmi", model = "M2425W1", device = "m2425w1"))
        assertTrue(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = true, manufacturer = "unknown", brand = "unknown", model = "Xiaomi Watch 2 Pro", device = "watch2pro"))
    }

    @Test
    fun neverActivatesOnXiaomiPhonesOrOtherWatchBrands() {
        // Xiaomi & Redmi phones MUST return false
        assertFalse(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = false, manufacturer = "Xiaomi", brand = "Xiaomi", model = "24129PN74C", device = "dada"))
        assertFalse(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = false, manufacturer = "Xiaomi", brand = "Redmi", model = "23113RKC6C", device = "vermeer"))
        // Other smartwatch brands MUST return false
        assertFalse(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = true, manufacturer = "samsung", brand = "samsung", model = "SM-R960", device = "fresh6ul"))
        assertFalse(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = true, manufacturer = "Google", brand = "google", model = "Pixel Watch 3", device = "seluna"))
        assertFalse(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = true, manufacturer = "OPPO", brand = "OPPO", model = "OWW231", device = "oww231"))
        assertFalse(XiaomiWatchCompat.isXiaomiWatchDevice(isWatch = true, manufacturer = "OnePlus", brand = "OnePlus", model = "OPWWE231", device = "opwwe231"))
    }
}
