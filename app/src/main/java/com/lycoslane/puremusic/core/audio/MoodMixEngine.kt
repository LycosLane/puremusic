package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import kotlin.math.abs

enum class EnergyFlow {
    RAMP_UP,
    STEADY,
    COOL_DOWN
}

data class MoodMixConfig(
    val enabled: Boolean = false,
    /** 0.0f = Familiar favorites, 0.5f = Balanced Mix, 1.0f = Surprise Me / Rediscover */
    val discoveryWeight: Float = 0.5f,
    val energyFlow: EnergyFlow = EnergyFlow.STEADY
)

/**
 * Offline Personal Mood Mix engine.
 * Scores candidate tracks using local PlayHistory, skip ratio, genre similarity, and BPM energy flow.
 */
object MoodMixEngine {

    private val genreClusters: List<Set<String>> = listOf(
        setOf("edm", "dance", "house", "techno", "trance", "electronic", "synthpop", "eurodance"),
        setOf("rock", "alternative", "indie", "hard rock", "classic rock", "punk"),
        setOf("pop", "indie pop", "synth-pop", "dance-pop"),
        setOf("hip hop", "hip-hop", "rap", "trap", "r&b"),
        setOf("jazz", "blues", "soul", "funk"),
        setOf("classical", "soundtrack", "ambient", "instrumental")
    )

    fun pickNextTracks(
        currentTrack: TrackEntity,
        candidates: List<TrackEntity>,
        config: MoodMixConfig,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 10
    ): List<TrackEntity> {
        val w = config.discoveryWeight.coerceIn(0f, 1f)
        return candidates
            .asSequence()
            .filter { it.id != currentTrack.id }
            .map { track ->
                val score = scoreCandidate(currentTrack, track, w, config.energyFlow, nowMs)
                track to score
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
            .toList()
    }

    private fun scoreCandidate(
        current: TrackEntity,
        candidate: TrackEntity,
        discoveryWeight: Float,
        energyFlow: EnergyFlow,
        nowMs: Long
    ): Double {
        val daysSincePlayed = if (candidate.lastPlayedAtMs <= 0L) {
            365.0
        } else {
            ((nowMs - candidate.lastPlayedAtMs).coerceAtLeast(0L) / 86_400_000.0).coerceAtMost(365.0)
        }

        val familiarScore = (candidate.playCount * 2.5) - (candidate.skipCount * 4.0) +
            (if (candidate.isFavorite) 15.0 else 0.0) +
            (if (isSameOrRelatedGenre(current.genre, candidate.genre)) 18.0 else 0.0)

        val surpriseScore = (if (candidate.playCount == 0) 45.0 else 0.0) +
            (daysSincePlayed * 0.15) -
            (candidate.skipCount * 1.5)

        val baseScore = (1.0 - discoveryWeight) * familiarScore + discoveryWeight * surpriseScore

        val energyScore = if (current.bpm > 0 && candidate.bpm > 0) {
            val bpmDiff = candidate.bpm - current.bpm
            when (energyFlow) {
                EnergyFlow.RAMP_UP -> when {
                    bpmDiff in 1..15 -> 20.0
                    bpmDiff > 15 -> 10.0
                    else -> -abs(bpmDiff) * 0.5
                }
                EnergyFlow.STEADY -> 20.0 - abs(bpmDiff) * 0.8
                EnergyFlow.COOL_DOWN -> when {
                    bpmDiff in -15..-1 -> 20.0
                    bpmDiff < -15 -> 10.0
                    else -> -abs(bpmDiff) * 0.5
                }
            }
        } else {
            0.0
        }

        return baseScore + energyScore
    }

    fun isSameOrRelatedGenre(a: String, b: String): Boolean {
        val na = a.trim().lowercase()
        val nb = b.trim().lowercase()
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        return genreClusters.any { cluster -> na in cluster && nb in cluster }
    }
}
