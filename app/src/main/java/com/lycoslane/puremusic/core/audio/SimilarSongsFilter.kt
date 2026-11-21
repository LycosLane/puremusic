package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import kotlin.math.abs

data class SimilarSongsCriteria(
    val filterByGenres: Boolean = true,
    val selectedGenres: Set<String> = emptySet(),
    val filterByBpm: Boolean = false,
    val targetBpm: Int = 120,
    val bpmTolerance: Int = 10,
    val filterByYearRange: Boolean = false,
    val minYear: Int = 1980,
    val maxYear: Int = 2026
)

object SimilarSongsFilter {

    val availableGenreClusters: Map<String, List<String>> = mapOf(
        "Electronic" to listOf("EDM", "Dance", "House", "Techno", "Trance", "Synthpop"),
        "Rock" to listOf("Rock", "Alternative", "Indie", "Hard Rock", "Classic Rock"),
        "Pop" to listOf("Pop", "Indie Pop", "Synth-Pop", "Dance-Pop"),
        "Urban" to listOf("Hip Hop", "Rap", "R&B", "Soul", "Funk"),
        "Chill" to listOf("Ambient", "Jazz", "Acoustic", "Soundtrack")
    )

    fun apply(tracks: List<TrackEntity>, criteria: SimilarSongsCriteria): List<TrackEntity> {
        val normalizedGenres = criteria.selectedGenres.map { it.trim().lowercase() }.toSet()
        return tracks.filter { track ->
            if (criteria.filterByGenres && normalizedGenres.isNotEmpty()) {
                val g = track.genre.trim().lowercase()
                if (g.isEmpty() || normalizedGenres.none { sel -> g == sel || g.contains(sel) }) {
                    return@filter false
                }
            }
            if (criteria.filterByBpm && criteria.targetBpm > 0) {
                if (track.bpm <= 0 || abs(track.bpm - criteria.targetBpm) > criteria.bpmTolerance) {
                    return@filter false
                }
            }
            if (criteria.filterByYearRange) {
                if (track.year !in criteria.minYear..criteria.maxYear) {
                    return@filter false
                }
            }
            true
        }
    }
}
