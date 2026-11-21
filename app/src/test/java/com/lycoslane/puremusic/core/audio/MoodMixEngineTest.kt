package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodMixEngineTest {

    private fun sampleTrack(
        id: Long,
        bpm: Int,
        genre: String,
        playCount: Int,
        skipCount: Int = 0,
        lastPlayedAtMs: Long = 0L
    ) = TrackEntity(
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
        addedAtMs = 1000L,
        playCount = playCount,
        skipCount = skipCount,
        lastPlayedAtMs = lastPlayedAtMs
    )

    @Test
    fun familiarModePrioritizesHighPlayCountAndRelatedGenre() {
        val now = 1_000_000_000L
        val current = sampleTrack(1, bpm = 124, genre = "EDM", playCount = 10, lastPlayedAtMs = now)
        val favRelated = sampleTrack(2, bpm = 126, genre = "Dance", playCount = 25, lastPlayedAtMs = now - 86_400_000L)
        val unheardOther = sampleTrack(3, bpm = 90, genre = "Rock", playCount = 0, lastPlayedAtMs = 0L)

        val picked = MoodMixEngine.pickNextTracks(
            currentTrack = current,
            candidates = listOf(unheardOther, favRelated),
            config = MoodMixConfig(enabled = true, discoveryWeight = 0.0f, energyFlow = EnergyFlow.STEADY),
            nowMs = now
        )

        assertEquals(2L, picked.first().id)
    }

    @Test
    fun surpriseModePrioritizesUnheardTracks() {
        val now = 1_000_000_000L
        val current = sampleTrack(1, bpm = 124, genre = "EDM", playCount = 10, lastPlayedAtMs = now)
        val recentFav = sampleTrack(2, bpm = 124, genre = "EDM", playCount = 20, lastPlayedAtMs = now - 3_600_000L)
        val unheard = sampleTrack(3, bpm = 124, genre = "EDM", playCount = 0, lastPlayedAtMs = 0L)

        val picked = MoodMixEngine.pickNextTracks(
            currentTrack = current,
            candidates = listOf(recentFav, unheard),
            config = MoodMixConfig(enabled = true, discoveryWeight = 1.0f, energyFlow = EnergyFlow.STEADY),
            nowMs = now
        )

        assertEquals(3L, picked.first().id)
    }

    @Test
    fun rampUpPrefersHigherBpmThanCoolDown() {
        val now = 1_000_000_000L
        val current = sampleTrack(1, bpm = 120, genre = "EDM", playCount = 5, lastPlayedAtMs = now)
        val faster = sampleTrack(2, bpm = 130, genre = "EDM", playCount = 5, lastPlayedAtMs = now)
        val slower = sampleTrack(3, bpm = 108, genre = "EDM", playCount = 5, lastPlayedAtMs = now)

        val rampUp = MoodMixEngine.pickNextTracks(
            current, listOf(slower, faster),
            MoodMixConfig(enabled = true, discoveryWeight = 0.5f, energyFlow = EnergyFlow.RAMP_UP), now
        )
        val coolDown = MoodMixEngine.pickNextTracks(
            current, listOf(slower, faster),
            MoodMixConfig(enabled = true, discoveryWeight = 0.5f, energyFlow = EnergyFlow.COOL_DOWN), now
        )

        assertTrue(rampUp.first().bpm > coolDown.first().bpm)
    }
}
