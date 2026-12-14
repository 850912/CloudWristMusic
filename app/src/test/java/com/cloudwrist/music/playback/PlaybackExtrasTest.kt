package com.cloudwrist.music.playback

import com.cloudwrist.music.ui.formatSpeedLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackExtrasTest {
    @Test
    fun sleepTimerSummaryFormatsAccurately() {
        assertEquals("未开启", SleepTimerState().summaryLabel())
        assertEquals("播完本首后停止", SleepTimerState(active = true, endOfTrack = true).summaryLabel())
        assertEquals("剩余 15:00", SleepTimerState(active = true, endOfTrack = false, remainingMs = 15 * 60_000L).summaryLabel())
        assertEquals("剩余 00:05", SleepTimerState(active = true, endOfTrack = false, remainingMs = 4_200L).summaryLabel())
    }

    @Test
    fun eqPresetsHaveValidFiveBandCurves() {
        assertTrue(EqPreset.entries.contains(EqPreset.SAMSUNG_DYNAMIC))
        for (preset in EqPreset.entries) {
            assertEquals(5, preset.bandGainsDb.size)
            assertTrue(preset.label.isNotBlank())
            assertTrue(preset.bassStrength in 0..1000)
            if (preset == EqPreset.OFF) {
                assertEquals(0, preset.makeupGainMb)
            } else {
                assertTrue(preset.makeupGainMb in 400..1000)
            }
        }
    }

    @Test
    fun speedLabelFormatsCleanly() {
        assertEquals("0.75x", formatSpeedLabel(0.75f))
        assertEquals("1.0x", formatSpeedLabel(1.0f))
        assertEquals("1.25x", formatSpeedLabel(1.25f))
        assertEquals("1.5x", formatSpeedLabel(1.5f))
        assertEquals("2.0x", formatSpeedLabel(2.0f))
    }
}
