package com.lycoslane.puremusic.core.audio

import android.media.audiofx.Equalizer

data class EqPresetItem(
    val id: String,
    val name: String,
    val bandsMb: List<Int>,
    val isBuiltIn: Boolean = false
)

object EqPresets {
    val defaultPresets: List<EqPresetItem> = listOf(
        EqPresetItem("flat", "Flat", listOf(0, 0, 0, 0, 0), isBuiltIn = true),
        EqPresetItem("bass", "Bass", listOf(600, 400, 0, -100, 0), isBuiltIn = true),
        EqPresetItem("vocal", "Vocal", listOf(-200, 0, 400, 300, 100), isBuiltIn = true),
        EqPresetItem("electronic", "Electronic", listOf(500, 200, 0, 300, 500), isBuiltIn = true),
        EqPresetItem("rock", "Rock", listOf(400, 200, -100, 300, 400), isBuiltIn = true)
    )

    val presets: Map<String, List<Int>> = defaultPresets.associate { it.id to it.bandsMb }

    fun defaultBandsFor(id: String): List<Int>? =
        defaultPresets.firstOrNull { it.id == id }?.bandsMb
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
