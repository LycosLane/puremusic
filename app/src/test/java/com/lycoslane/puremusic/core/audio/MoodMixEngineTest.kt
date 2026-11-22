package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodMixEngineTest {

    private fun sampleTrack(
        id: Long,
        bpm: Int = 0,
        genre: String = "",
        artist: String = "Artist",
        albumArtist: String = artist,
        album: String = "Album",
        folderPath: String = "/music",
        year: Int = 2022,
        playCount: Int = 0,
        skipCount: Int = 0,
        lastPlayedAtMs: Long = 0L
    ) = TrackEntity(
        id = id,
        filePath = "$folderPath/$id.mp3",
        folderPath = folderPath,
        fileSizeBytes = 1000L,
        lastModifiedMs = 1000L,
        title = "Track $id",
        artist = artist,
        albumArtist = albumArtist,
        album = album,
        year = year,
        genre = genre,
        bpm = bpm,
        addedAtMs = 1000L,
        playCount = playCount,
        skipCount = skipCount,
        lastPlayedAtMs = lastPlayedAtMs
    )

    @Test
    fun similarModeStaysInCurrentMusicalWorldOverHighPlayCountKidsTracks() {
        val now = 1_000_000_000L
        val current = sampleTrack(
            id = 1,
            genre = "K-Pop",
            artist = "Rumi, Jinu",
            albumArtist = "KPop Demon Hunters",
            album = "KPop Demon Hunters",
            folderPath = "/music/kpop",
            playCount = 2
        )
        val dikka = sampleTrack(
            id = 2,
            genre = "Kindermusik",
            artist = "DIKKA",
            album = "Superpapa",
            folderPath = "/music/kids",
            playCount = 50,
            lastPlayedAtMs = now - 86_400_000L
        )
        val huntrx = sampleTrack(
            id = 3,
            genre = "K-Pop",
            artist = "HUNTR/X",
            albumArtist = "KPop Demon Hunters",
            album = "KPop Demon Hunters",
            folderPath = "/music/kpop",
            playCount = 1
        )

        val picked = MoodMixEngine.pickNextTracks(
            currentTrack = current,
            candidates = listOf(dikka, huntrx),
            config = MoodMixConfig(enabled = true, discoveryWeight = 0.0f, energyFlow = EnergyFlow.STEADY),
            nowMs = now
        )

        assertEquals(3L, picked.first().id)
    }

    @Test
    fun rampUpDoesNotJumpFromHouseToHardstyleImmediatelyAndGraduallyClimbs() {
        val house = sampleTrack(1, bpm = 124, genre = "House")
        val electro = sampleTrack(2, bpm = 128, genre = "Electro")
        val hardstyle = sampleTrack(3, bpm = 155, genre = "Hardstyle")

        // Step 0: target intensity is just slightly above House (0.60 -> ~0.64), so Electro wins over Hardstyle
        val step0 = MoodMixEngine.pickNextTracks(
            currentTrack = house,
            candidates = listOf(hardstyle, electro),
            config = MoodMixConfig(enabled = true, discoveryWeight = 0.5f, energyFlow = EnergyFlow.RAMP_UP),
            session = MoodMixSessionState(stepCount = 0, anchorIntensity = 0.60f)
        )
        assertEquals(2L, step0.first().id)

        // Step 10: target intensity has climbed by ~0.38 toward ~0.96, so Hardstyle now wins
        val step10 = MoodMixEngine.pickNextTracks(
            currentTrack = electro,
            candidates = listOf(house, hardstyle),
            config = MoodMixConfig(enabled = true, discoveryWeight = 0.5f, energyFlow = EnergyFlow.RAMP_UP),
            session = MoodMixSessionState(stepCount = 10, anchorIntensity = 0.60f)
        )
        assertEquals(3L, step10.first().id)
    }

    @Test
    fun surpriseMeBridgesAcrossFamiliesAtMatchingIntensityWhileBlockingIsolatedIslands() {
        val rockTrack = sampleTrack(1, bpm = 136, genre = "Punk Rock", artist = "Billy Talent", album = "Afraid")
        val danceSameEnergy = sampleTrack(2, bpm = 132, genre = "Electro", artist = "Alesso", album = "Heroes")
        val kids = sampleTrack(3, bpm = 132, genre = "Kindermusik", artist = "DIKKA", album = "Kids")

        val picked = MoodMixEngine.pickNextTracks(
            currentTrack = rockTrack,
            candidates = listOf(kids, danceSameEnergy),
            config = MoodMixConfig(enabled = true, discoveryWeight = 1.0f, energyFlow = EnergyFlow.STEADY)
        )

        assertEquals(2L, picked.first().id)
    }

    @Test
    fun normalizedAlbumSeriesMatchesCompilationsAcrossVolumes() {
        val sim = MoodMixEngine.albumSeriesSimilarity(
            "Kontor Top of the Clubs Vol. 10",
            "Kontor Top of the Clubs Vol. 28 (Deluxe)"
        )
        assertTrue(sim > 0.8f)
    }

    @Test
    fun skipFeedbackPenalizesDislikedArtistAndGenre() {
        val current = sampleTrack(1, bpm = 128, genre = "Dance", artist = "DJ A")
        val disliked = sampleTrack(2, bpm = 128, genre = "Techno", artist = "DJ Skip")
        val alternative = sampleTrack(3, bpm = 126, genre = "House", artist = "DJ Good")

        val picked = MoodMixEngine.pickNextTracks(
            currentTrack = current,
            candidates = listOf(disliked, alternative),
            config = MoodMixConfig(enabled = true, discoveryWeight = 0.5f),
            session = MoodMixSessionState(
                dislikedArtists = setOf("dj skip"),
                dislikedGenres = setOf("techno")
            )
        )

        assertEquals(3L, picked.first().id)
    }
}
