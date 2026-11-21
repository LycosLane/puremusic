package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SimilarSongsFilterTest {

    private fun track(id: Long, genre: String, bpm: Int, year: Int) = TrackEntity(
        id = id,
        filePath = "/music/$id.mp3",
        folderPath = "/music",
        fileSizeBytes = 1000L,
        lastModifiedMs = 1000L,
        title = "Track $id",
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        genre = genre,
        bpm = bpm,
        year = year,
        addedAtMs = 1000L
    )

    @Test
    fun filtersByGenresBpmAndYearRange() {
        val list = listOf(
            track(1, "EDM", 126, 2023),
            track(2, "Dance", 128, 1994),
            track(3, "Rock", 126, 1986),
            track(4, "EDM", 95, 2022)
        )
        val res = SimilarSongsFilter.apply(
            list,
            SimilarSongsCriteria(
                filterByGenres = true,
                selectedGenres = setOf("EDM", "Dance"),
                filterByBpm = true,
                targetBpm = 124,
                bpmTolerance = 10,
                filterByYearRange = true,
                minYear = 1990,
                maxYear = 2026
            )
        )
        assertEquals(listOf(1L, 2L), res.map { it.id })
    }
}
