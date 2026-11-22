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

    @Test
    fun goaAndGoaTranceResolveToHighIntensityElectronic() {
        val goa = MoodMixEngine.resolveGenreProfile("Goa")
        val goaTrance = MoodMixEngine.resolveGenreProfile("Goa Trance")

        assertEquals(StyleFamily.ELECTRONIC, goa.primaryFamily)
        assertEquals(0.84f, goa.intensity, 0.01f)
        assertEquals(StyleFamily.ELECTRONIC, goaTrance.primaryFamily)
        assertEquals(0.84f, goaTrance.intensity, 0.01f)
    }

    @Test
    fun id3v1NumericGenresDecodeCorrectly() {
        val rock = MoodMixEngine.resolveGenreProfile("(17)")
        val goa = MoodMixEngine.resolveGenreProfile("(126)")
        val dnb = MoodMixEngine.resolveGenreProfile("(127)")
        val techno = MoodMixEngine.resolveGenreProfile("(18)")
        val bareRock = MoodMixEngine.resolveGenreProfile("17")

        assertEquals(StyleFamily.ROCK, rock.primaryFamily)
        assertEquals(StyleFamily.ELECTRONIC, goa.primaryFamily)
        assertEquals(StyleFamily.ELECTRONIC, dnb.primaryFamily)
        assertEquals(StyleFamily.ELECTRONIC, techno.primaryFamily)
        assertEquals(StyleFamily.ROCK, bareRock.primaryFamily)
    }

    @Test
    fun multiGenreSplitsAndMatchesBothFamilies() {
        val profile = MoodMixEngine.resolveGenreProfile("Pop / Rock")

        assertTrue(StyleFamily.POP in profile.families)
        assertTrue(StyleFamily.ROCK in profile.families)
        assertEquals(0.54f, profile.intensity, 0.02f)
        assertTrue(MoodMixEngine.isSameOrRelatedGenre("Pop / Rock", "Alternative Rock"))
        assertTrue(MoodMixEngine.isSameOrRelatedGenre("Pop / Rock", "Synthpop"))
    }

    @Test
    fun untaggedTrackInheritsFromSameArtistButNotFromFolderSiblings() {
        // Folder has tagged Rock tracks from another artist, while untagged track belongs to a Trance artist
        // and another untagged track in the same Rock folder has no tagged artist tracks anywhere.
        val currentTrance = sampleTrack(
            id = 1,
            bpm = 138,
            genre = "Goa Trance",
            artist = "Psy Artist",
            album = "Trip",
            folderPath = "/music/trance"
        )
        val sameArtistUntaggedInMixedFolder = sampleTrack(
            id = 2,
            bpm = 136,
            genre = "",
            artist = "Psy Artist",
            album = "Single",
            folderPath = "/music/rock"
        )
        val taggedPsySongForFallback = sampleTrack(
            id = 3,
            bpm = 138,
            genre = "Goa",
            artist = "Psy Artist",
            album = "Other Trip",
            folderPath = "/music/goa"
        )
        val folderRockSong = sampleTrack(
            id = 4,
            bpm = 130,
            genre = "Rock",
            artist = "Rock Band",
            album = "Guitars",
            folderPath = "/music/rock"
        )
        val unrelatedUntaggedInRockFolder = sampleTrack(
            id = 5,
            bpm = 130,
            genre = "",
            artist = "Unknown Indie Band",
            album = "Mixtape",
            folderPath = "/music/rock"
        )

        // Confirm direct profile for untagged track stays OTHER
        assertEquals(StyleFamily.OTHER, MoodMixEngine.resolveGenreProfile(unrelatedUntaggedInRockFolder.genre).primaryFamily)

        // With current = Rock, an untagged track in Rock folder by a different artist should NOT beat a tagged Rock track
        val rockMix = MoodMixEngine.pickNextTracks(
            currentTrack = folderRockSong,
            candidates = listOf(
                unrelatedUntaggedInRockFolder.copy(bpm = 120),
                sampleTrack(6, bpm = 120, genre = "Classic Rock", artist = "Another Rock Band", folderPath = "/music/other")
            ),
            config = MoodMixConfig(enabled = true, discoveryWeight = 0.0f)
        )
        assertEquals(6L, rockMix.first().id)

        // Artist-based fallback maps untagged track by Psy Artist -> ELECTRONIC (Goa) even if placed in /music/rock
        val tranceMix = MoodMixEngine.pickNextTracks(
            currentTrack = currentTrance,
            candidates = listOf(sameArtistUntaggedInMixedFolder, taggedPsySongForFallback, folderRockSong),
            config = MoodMixConfig(enabled = true, discoveryWeight = 0.0f)
        )
        assertTrue(tranceMix.take(2).map { it.id }.containsAll(listOf(2L, 3L)))
    }

    @Test
    fun unknownCustomGenreMatchesByTokenOverlap() {
        val current = sampleTrack(1, bpm = 110, genre = "Medieval Chants", artist = "Ensemble A")
        val matchingUnknown = sampleTrack(2, bpm = 112, genre = "Dark Medieval", artist = "Ensemble B")
        val unrelatedUnknown = sampleTrack(3, bpm = 112, genre = "Tuvan Throat", artist = "Ensemble C")

        assertTrue(MoodMixEngine.isSameOrRelatedGenre("Medieval Chants", "Dark Medieval"))
        val picked = MoodMixEngine.pickNextTracks(
            currentTrack = current,
            candidates = listOf(unrelatedUnknown, matchingUnknown),
            config = MoodMixConfig(enabled = true, discoveryWeight = 0.0f)
        )
        assertEquals(2L, picked.first().id)
    }
}
