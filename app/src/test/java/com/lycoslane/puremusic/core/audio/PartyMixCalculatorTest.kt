package com.lycoslane.puremusic.core.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class PartyMixCalculatorTest {

    @Test
    fun equalPowerGainsHoldExpectedCurveAtEndpointsAndMidpoint() {
        val (outStart, inStart) = PartyMixCalculator.equalPowerGains(0f)
        assertEquals(1.0f, outStart, 0.001f)
        assertEquals(0.0f, inStart, 0.001f)

        val (outMid, inMid) = PartyMixCalculator.equalPowerGains(0.5f)
        assertEquals(0.7071f, outMid, 0.005f)
        assertEquals(0.7071f, inMid, 0.005f)

        val (outEnd, inEnd) = PartyMixCalculator.equalPowerGains(1f)
        assertEquals(0.0f, outEnd, 0.001f)
        assertEquals(1.0f, inEnd, 0.001f)
    }

    @Test
    fun computeInitialBpmMatchSpeedMatchesDirectAndDoubleTimeWithinLimit() {
        // 126 -> 120 BPM => ratio 1.05
        assertEquals(1.05f, PartyMixCalculator.computeInitialBpmMatchSpeed(126, 120), 0.001f)

        // Half/double time: 70 -> 136 BPM => 140 / 136 = 1.0294
        assertEquals(140f / 136f, PartyMixCalculator.computeInitialBpmMatchSpeed(70, 136), 0.001f)
    }

    @Test
    fun computeInitialBpmMatchSpeedFallsBackWhenOutOfRangeOrMissing() {
        // Too far apart (>12%): 100 -> 130
        assertEquals(1.0f, PartyMixCalculator.computeInitialBpmMatchSpeed(100, 130, baseSpeed = 1.0f), 0.001f)

        // Missing BPM tag
        assertEquals(1.1f, PartyMixCalculator.computeInitialBpmMatchSpeed(0, 128, baseSpeed = 1.1f), 0.001f)
        assertEquals(1.1f, PartyMixCalculator.computeInitialBpmMatchSpeed(128, 0, baseSpeed = 1.1f), 0.001f)
    }
}
