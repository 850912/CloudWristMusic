package com.cloudwrist.music.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RotaryControlTest {
    @Test
    fun fractionalEventsAccumulateAndReversalStartsFresh() {
        val steps = RotarySteps(24f)
        assertEquals(0, steps.consume(10f, 1_000))
        assertEquals(1, steps.consume(14f, 1_020))
        assertEquals(0, steps.consume(20f, 1_030))
        assertEquals(-1, steps.consume(-24f, 1_040))
        assertEquals(0, steps.consume(10f, 1_050))
        assertEquals(0, steps.consume(15f, 2_000))
    }

    @Test
    fun fastEventsAreBoundedAndDeviceModeCanLimitEachEventToOneStep() {
        val steps = RotarySteps(24f, 4)
        assertEquals(4, steps.consume(10_000f, 1_000))
        assertEquals(-4, steps.consume(-10_000f, 1_010))
        assertEquals(0, steps.consume(Float.NaN, 1_020))
        assertEquals(0, steps.consume(Float.POSITIVE_INFINITY, 1_030))
        val mode = WatchInputMode.XIAOMI_WATCH5
        assertEquals(1, RotarySteps(mode.rotaryStepDp, mode.maxSteps).consume(1_000f, 1_000))
    }

    @Test
    fun seekNeverLeavesTrackBoundsOrOverflows() {
        assertEquals(15_000L, adjustedSeek(10_000, 1, 100_000))
        assertEquals(5_000L, adjustedSeek(10_000, -1, 100_000))
        assertEquals(0L, adjustedSeek(2_000, -4, 100_000))
        assertEquals(100_000L, adjustedSeek(99_000, 4, 100_000))
        assertEquals(0L, adjustedSeek(10_000, 1, 0))
        assertEquals(Long.MAX_VALUE, adjustedSeek(Long.MAX_VALUE - 10, 4, Long.MAX_VALUE))
    }

    @Test
    fun repeatedInputsCommitOnlyLatestDraftAndDoNotDuplicateBackCommit() {
        var time = 1_000L
        val adjustment = SeekAdjustment { time++ }.apply { position = 20_000; duration = 60_000 }
        adjustment.adjust(1)
        adjustment.adjust(1)
        val calls = mutableListOf<Long>()
        adjustment.commit(calls::add)
        adjustment.commit(calls::add)
        assertEquals(listOf(30_000L), calls)
        adjustment.adjust(-1)
        adjustment.commit(calls::add)
        assertEquals(listOf(30_000L, 25_000L), calls)
        adjustment.clear()
        assertEquals(20_000L, adjustment.display)
    }
}
