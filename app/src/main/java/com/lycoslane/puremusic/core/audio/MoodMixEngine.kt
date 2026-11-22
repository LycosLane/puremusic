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
        limit: Int = 7,
        excludeIds: Set<Long> = emptySet()
    ): List<TrackEntity> {
        val w = config.discoveryWeight.coerceIn(0f, 1f)
        val nonCurrent = candidates.filter { it.id != currentTrack.id }
        val pool = nonCurrent.filter { it.id !in excludeIds }.ifEmpty { nonCurrent }
        return pool
            .asSequence()
            .map { track ->
                val score = scoreCandidate(currentTrack, track, w, config.energyFlow, nowMs)
                track to score
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
            .toList()
    }

    private fun estimateEnergyBpm(track: TrackEntity): Int {
        if (track.bpm > 0) return track.bpm
        val g = track.genre.trim().lowercase()
        val genreBase = when {
            g in setOf("edm", "dance", "house", "techno", "trance", "electronic", "punk", "hard rock") -> 128
            g in setOf("pop", "indie pop", "synth-pop", "dance-pop", "rock", "alternative", "indie", "hip hop", "hip-hop", "rap") -> 112
            g in setOf("jazz", "blues", "soul", "funk", "r&b") -> 96
            g in setOf("classical", "soundtrack", "ambient", "instrumental") -> 78
            else -> 105
        }
        val durationAdjust = (track.durationMs / 60_000L).toInt().coerceIn(0, 12)
        val idSpread = ((track.id % 21L).toInt() - 10)
        return (genreBase - durationAdjust + idSpread).coerceIn(65, 160)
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

        val sameArtist = candidate.artist.isNotBlank() && candidate.artist.equals(current.artist, ignoreCase = true)
        val sameAlbum = candidate.album.isNotBlank() && candidate.album.equals(current.album, ignoreCase = true)

        val familiarScore = (candidate.playCount * 2.5) - (candidate.skipCount * 4.0) +
            (if (candidate.isFavorite) 18.0 else 0.0) +
            (if (isSameOrRelatedGenre(current.genre, candidate.genre)) 18.0 else 0.0) +
            (if (sameArtist) 14.0 else 0.0) +
            (if (sameAlbum) 8.0 else 0.0)

        val surpriseScore = (if (candidate.playCount == 0) 45.0 else 0.0) +
            (daysSincePlayed * 0.15) -
            (candidate.skipCount * 1.5) +
            (if (!sameArtist) 14.0 else 0.0)

        val baseScore = (1.0 - discoveryWeight) * familiarScore + discoveryWeight * surpriseScore

        val hasRealBpm = current.bpm > 0 && candidate.bpm > 0
        val curEnergy = estimateEnergyBpm(current)
        val candEnergy = estimateEnergyBpm(candidate)
        val energyDiff = candEnergy - curEnergy
        val weight = if (hasRealBpm) 1.0 else 0.75

        val energyScore = when (energyFlow) {
            EnergyFlow.RAMP_UP -> when {
                energyDiff in 1..15 -> 20.0
                energyDiff > 15 -> 10.0
                else -> -abs(energyDiff) * 0.5
            }
            EnergyFlow.STEADY -> 20.0 - abs(energyDiff) * 0.8
            EnergyFlow.COOL_DOWN -> when {
                energyDiff in -15..-1 -> 20.0
                energyDiff < -15 -> 10.0
                else -> -abs(energyDiff) * 0.5
            }
        } * weight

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
