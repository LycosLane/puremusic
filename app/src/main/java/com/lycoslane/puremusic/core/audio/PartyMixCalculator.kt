package com.lycoslane.puremusic.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

object PartyMixCalculator {

    /**
     * Clipping-free smoothstep S-curve crossfade with gentle midpoint headroom
     * so summed PCM output (outgoing + incoming) never exceeds 1.0 on loud mastered tracks.
     * Returns Pair(outgoingGain, incomingGain) in [0f, 1f].
     */
    fun equalPowerGains(progress: Float): Pair<Float, Float> {
        val t = progress.coerceIn(0f, 1f)
        val s = t * t * (3f - 2f * t)
        val headroom = 1f - 0.12f * sin(t * PI).toFloat()
        val outGain = ((1f - s) * headroom).coerceIn(0f, 1f)
        val inGain = (s * headroom).coerceIn(0f, 1f)
        return outGain to inGain
    }

    /**
     * Computes an initial playback speed for the incoming track so its tempo matches the outgoing track
     * (including half/double-time ratios such as 70 <-> 140 BPM), guarded by [maxRatioDeviation].
     */
    fun computeInitialBpmMatchSpeed(
        outgoingBpm: Int,
        incomingBpm: Int,
        baseSpeed: Float = 1.0f,
        maxRatioDeviation: Float = 0.12f
    ): Float {
        if (outgoingBpm <= 0 || incomingBpm <= 0) return baseSpeed
        val outD = outgoingBpm.toFloat()
        val inD = incomingBpm.toFloat()
        val candidates = listOf(
            outD / inD,
            (outD * 2f) / inD,
            (outD * 0.5f) / inD
        )
        val bestRatio = candidates.minByOrNull { abs(it - 1f) } ?: return baseSpeed
        if (abs(bestRatio - 1f) > maxRatioDeviation) return baseSpeed
        return (baseSpeed * bestRatio).coerceIn(0.5f, 3.0f)
    }
}
