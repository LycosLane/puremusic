package com.lycoslane.puremusic.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyMixCalculatorTest {

    @Test
    fun equalPowerGainsNeverExceedUnitySumAndHitCleanEndpoints() {
        val (outStart, inStart) = PartyMixCalculator.equalPowerGains(0f)
        assertEquals(1.0f, outStart, 0.001f)
        assertEquals(0.0f, inStart, 0.001f)

        for (step in 0..100) {
            val t = step / 100f
            val (outGain, inGain) = PartyMixCalculator.equalPowerGains(t)
            assertTrue("Gain sum at t=$t exceeded 1.0: ${outGain + inGain}", outGain + inGain <= 1.001f)
            assertTrue(outGain in 0f..1f)
            assertTrue(inGain in 0f..1f)
        }

        val (outMid, inMid) = PartyMixCalculator.equalPowerGains(0.5f)
        assertEquals(0.44f, outMid, 0.01f)
        assertEquals(0.44f, inMid, 0.01f)

        val (outEnd, inEnd) = PartyMixCalculator.equalPowerGains(1f)
        assertEquals(0.0f, outEnd, 0.001f)
        assertEquals(1.0f, inEnd, 0.001f)
    }

    @Test
    fun computeInitialBpmMatchSpeedMatchesDirectAndDoubleTimeWithinLimit() {
        assertEquals(1.05f, PartyMixCalculator.computeInitialBpmMatchSpeed(126, 120), 0.001f)
        assertEquals(140f / 136f, PartyMixCalculator.computeInitialBpmMatchSpeed(70, 136), 0.001f)
    }

    @Test
    fun computeInitialBpmMatchSpeedFallsBackWhenOutOfRangeOrMissing() {
        assertEquals(1.0f, PartyMixCalculator.computeInitialBpmMatchSpeed(100, 130, baseSpeed = 1.0f), 0.001f)
        assertEquals(1.1f, PartyMixCalculator.computeInitialBpmMatchSpeed(0, 128, baseSpeed = 1.1f), 0.001f)
        assertEquals(1.1f, PartyMixCalculator.computeInitialBpmMatchSpeed(128, 0, baseSpeed = 1.1f), 0.001f)
    }
}
