package com.lycoslane.puremusic.core.audio

import android.media.audiofx.Equalizer

object EqPresets {
    val presets: Map<String, List<Int>> = mapOf(
        "flat" to listOf(0, 0, 0, 0, 0),
        "bass" to listOf(600, 400, 0, -100, 0),
        "vocal" to listOf(-200, 0, 400, 300, 100),
        "electronic" to listOf(500, 200, 0, 300, 500),
        "rock" to listOf(400, 200, -100, 300, 400)
    )
}

class EqualizerManager {
    private var equalizer: Equalizer? = null
    private var boundSessionId: Int = 0

    fun attachToSession(audioSessionId: Int, enabled: Boolean, bandLevelsMb: List<Int>) {
        if (!enabled || audioSessionId <= 0) {
            release()
            return
        }
        if (boundSessionId != audioSessionId) {
            release()
            runCatching {
                equalizer = Equalizer(0, audioSessionId).also { boundSessionId = audioSessionId }
            }
        }
        applySettings(enabled, bandLevelsMb)
    }

    fun applySettings(enabled: Boolean, bandLevelsMb: List<Int>) {
        if (!enabled) {
            release()
            return
        }
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = true
            val numBands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            for (i in 0 until minOf(numBands, bandLevelsMb.size)) {
                val clamped = bandLevelsMb[i].coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(i.toShort(), clamped)
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        equalizer = null
        boundSessionId = 0
    }
}
