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
    /** 0.0f = Similar to current song, 0.5f = Balanced Mix, 1.0f = Surprise Me (energetic cross-style) */
    val discoveryWeight: Float = 0.5f,
    val energyFlow: EnergyFlow = EnergyFlow.STEADY,
    val stayInEra: Boolean = false
)

data class MoodMixSessionState(
    val stepCount: Int = 0,
    val anchorIntensity: Float = -1f,
    val dislikedArtists: Set<String> = emptySet(),
    val dislikedGenres: Set<String> = emptySet()
)

enum class StyleFamily {
    ELECTRONIC,
    URBAN,
    POP,
    ROCK,
    ACOUSTIC,
    KIDS,
    SPOKEN,
    CLASSICAL,
    SCHLAGER,
    OTHER
}

data class GenreCoord(
    val family: StyleFamily,
    val intensity: Float
)

/**
 * Offline 2D Personal Mood Mix engine.
 * Maps genres and BPM onto a 2D (StyleFamily, Intensity) space with slow DJ energy trajectories,
 * normalized album-series similarity, isolated island protection (Kids/Spoken/Classical), and skip feedback.
 */
object MoodMixEngine {

    private val genreRules: List<Pair<List<String>, GenreCoord>> = listOf(
        // Isolated islands first
        listOf("kinder", "kids", "children", "kindermusik", "kinderlieder") to GenreCoord(StyleFamily.KIDS, 0.45f),
        listOf("hörspiel", "hoerspiel", "audiobook", "podcast", "spoken", "speech", "comedy") to GenreCoord(StyleFamily.SPOKEN, 0.20f),
        listOf("classical", "klassik", "orchestral", "symphony", "opera", "baroque") to GenreCoord(StyleFamily.CLASSICAL, 0.30f),
        listOf("schlager", "volksmusik", "discofox") to GenreCoord(StyleFamily.SCHLAGER, 0.62f),

        // Electronic (ordered specific -> general)
        listOf("hardstyle", "hardcore", "gabber", "frenchcore") to GenreCoord(StyleFamily.ELECTRONIC, 0.95f),
        listOf("drum and bass", "dnb", "dubstep", "psytrance", "techno", "hands up", "handsup", "hardtrance") to GenreCoord(StyleFamily.ELECTRONIC, 0.84f),
        listOf("trance", "eurodance", "uplifting") to GenreCoord(StyleFamily.ELECTRONIC, 0.76f),
        listOf("progressive", "electro", "big room", "edm", "festival") to GenreCoord(StyleFamily.ELECTRONIC, 0.70f),
        listOf("deep house", "tropical house", "melodic house", "nu disco") to GenreCoord(StyleFamily.ELECTRONIC, 0.46f),
        listOf("house", "dance", "club") to GenreCoord(StyleFamily.ELECTRONIC, 0.60f),
        listOf("chillout", "lo-fi", "lofi", "downtempo", "trip-hop") to GenreCoord(StyleFamily.ELECTRONIC, 0.25f),
        listOf("ambient", "new age", "meditation") to GenreCoord(StyleFamily.ELECTRONIC, 0.12f),
        listOf("electronic", "electronica") to GenreCoord(StyleFamily.ELECTRONIC, 0.62f),

        // Urban
        listOf("hardcore rap", "drill", "crunk") to GenreCoord(StyleFamily.URBAN, 0.88f),
        listOf("trap", "rap", "deutschrap", "gangsta") to GenreCoord(StyleFamily.URBAN, 0.75f),
        listOf("hip hop", "hip-hop", "hiphop") to GenreCoord(StyleFamily.URBAN, 0.60f),
        listOf("r&b", "rnb", "contemporary r&b", "neo soul") to GenreCoord(StyleFamily.URBAN, 0.45f),
        listOf("soul", "motown", "gospel") to GenreCoord(StyleFamily.URBAN, 0.32f),
        listOf("funk", "afrobeat") to GenreCoord(StyleFamily.URBAN, 0.58f),

        // Pop / Asia-Pop / Soundtrack
        listOf("hyperpop", "electropop", "synthpop", "synth-pop") to GenreCoord(StyleFamily.POP, 0.78f),
        listOf("k-pop", "kpop", "j-pop", "jpop", "dance-pop", "dance pop", "latin pop", "reggaeton") to GenreCoord(StyleFamily.POP, 0.68f),
        listOf("ballad", "dream pop") to GenreCoord(StyleFamily.POP, 0.26f),
        listOf("indie pop", "pop rock", "soundtrack", "ost", "anime", "musical") to GenreCoord(StyleFamily.POP, 0.56f),
        listOf("pop") to GenreCoord(StyleFamily.POP, 0.50f),

        // Rock / Metal
        listOf("metal", "metalcore", "deathcore", "thrash", "heavy metal") to GenreCoord(StyleFamily.ROCK, 0.94f),
        listOf("hard rock", "post-hardcore", "grunge") to GenreCoord(StyleFamily.ROCK, 0.82f),
        listOf("punk", "pop-punk", "pop punk", "ska punk", "emo") to GenreCoord(StyleFamily.ROCK, 0.74f),
        listOf("alternative", "classic rock", "rock") to GenreCoord(StyleFamily.ROCK, 0.58f),
        listOf("soft rock", "indie", "britpop") to GenreCoord(StyleFamily.ROCK, 0.42f),

        // Acoustic / Jazz / Blues
        listOf("jazz", "blues", "bossa", "swing") to GenreCoord(StyleFamily.ACOUSTIC, 0.36f),
        listOf("acoustic", "folk", "singer-songwriter", "country") to GenreCoord(StyleFamily.ACOUSTIC, 0.34f),
        listOf("instrumental", "score") to GenreCoord(StyleFamily.ACOUSTIC, 0.28f)
    )

    private val albumNoiseTokens = setOf(
        "vol", "volume", "cd", "disc", "disk", "part", "pt", "edition", "deluxe",
        "remastered", "remaster", "version", "mix", "the", "of", "and", "ost"
    )

    fun pickNextTracks(
        currentTrack: TrackEntity,
        candidates: List<TrackEntity>,
        config: MoodMixConfig,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 7,
        excludeIds: Set<Long> = emptySet(),
        session: MoodMixSessionState = MoodMixSessionState()
    ): List<TrackEntity> {
        val w = config.discoveryWeight.coerceIn(0f, 1f)
        val nonCurrent = candidates.filter { it.id != currentTrack.id }
        val pool = nonCurrent.filter { it.id !in excludeIds }.ifEmpty { nonCurrent }
        return pool
            .asSequence()
            .map { track ->
                val score = scoreCandidate(currentTrack, track, w, config, session, nowMs)
                track to score
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
            .toList()
    }

    fun resolveGenreCoord(rawGenre: String): GenreCoord {
        val g = rawGenre.trim().lowercase()
        if (g.isEmpty()) return GenreCoord(StyleFamily.OTHER, 0.50f)
        for ((keywords, coord) in genreRules) {
            if (keywords.any { kw -> g == kw || g.contains(kw) }) {
                return coord
            }
        }
        return GenreCoord(StyleFamily.OTHER, 0.50f)
    }

    fun computeTrackIntensity(track: TrackEntity, genreCoord: GenreCoord = resolveGenreCoord(track.genre)): Float {
        if (track.bpm > 0) {
            val bpmNorm = ((track.bpm - 65f) / 105f).coerceIn(0.05f, 0.98f)
            return if (genreCoord.family == StyleFamily.OTHER) {
                bpmNorm
            } else {
                (bpmNorm * 0.65f + genreCoord.intensity * 0.35f).coerceIn(0.05f, 0.98f)
            }
        }
        return genreCoord.intensity
    }

    internal fun splitArtistTokens(artist: String): Set<String> {
        if (artist.isBlank()) return emptySet()
        return artist.lowercase()
            .split(Regex("""[,&/]|feat\.|ft\.|\bwith\b|\bx\b"""))
            .map { it.trim() }
            .filter { it.length >= 2 && it != "various" && it != "various artists" && it != "unknown artist" }
            .toSet()
    }

    internal fun normalizedAlbumTokens(album: String): Set<String> {
        if (album.isBlank()) return emptySet()
        val cleaned = album.lowercase()
            .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
            .replace(Regex("""\b\d+\b"""), " ")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        return cleaned.split(Regex("""\s+"""))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in albumNoiseTokens }
            .toSet()
    }

    internal fun albumSeriesSimilarity(albumA: String, albumB: String): Float {
        val a = normalizedAlbumTokens(albumA)
        val b = normalizedAlbumTokens(albumB)
        if (a.isEmpty() || b.isEmpty()) return 0f
        val intersection = a.intersect(b).size.toFloat()
        val union = a.union(b).size.toFloat()
        return if (union > 0f) intersection / union else 0f
    }

    private fun isIsolatedFamily(family: StyleFamily): Boolean =
        family == StyleFamily.KIDS ||
            family == StyleFamily.SPOKEN ||
            family == StyleFamily.CLASSICAL ||
            family == StyleFamily.SCHLAGER

    private fun isNeighboringFamily(a: StyleFamily, b: StyleFamily): Boolean {
        if (a == b) return true
        val pair = setOf(a, b)
        return pair == setOf(StyleFamily.POP, StyleFamily.ELECTRONIC) ||
            pair == setOf(StyleFamily.POP, StyleFamily.URBAN) ||
            pair == setOf(StyleFamily.POP, StyleFamily.ROCK) ||
            pair == setOf(StyleFamily.ROCK, StyleFamily.ACOUSTIC)
    }

    private fun scoreCandidate(
        current: TrackEntity,
        candidate: TrackEntity,
        w: Float,
        config: MoodMixConfig,
        session: MoodMixSessionState,
        nowMs: Long
    ): Double {
        val curCoord = resolveGenreCoord(current.genre)
        val candCoord = resolveGenreCoord(candidate.genre)
        val curIntensity = computeTrackIntensity(current, curCoord)
        val candIntensity = computeTrackIntensity(candidate, candCoord)

        var score = 0.0

        // 1. Isolated island barrier (Kids, Spoken, Classical, Schlager never leak into other moods)
        if (isIsolatedFamily(candCoord.family) && candCoord.family != curCoord.family) {
            score -= 70.0
        } else if (isIsolatedFamily(curCoord.family) && candCoord.family != curCoord.family) {
            score -= 50.0
        }

        // 2. Slow DJ intensity trajectory across 10-20 songs
        val baseX = if (session.anchorIntensity >= 0f) session.anchorIntensity else curIntensity
        val stepDelta = (session.stepCount + 1) * 0.035f
        val targetX = when (config.energyFlow) {
            EnergyFlow.RAMP_UP -> (baseX + stepDelta).coerceAtMost(0.96f)
            EnergyFlow.COOL_DOWN -> (baseX - stepDelta).coerceAtLeast(0.08f)
            EnergyFlow.STEADY -> baseX
        }
        val intensityDiff = abs(candIntensity - targetX)
        val jumpFromCurrent = abs(candIntensity - curIntensity)
        score += 30.0 - (intensityDiff * 55.0)
        if (jumpFromCurrent > 0.22f) {
            score -= (jumpFromCurrent - 0.22f) * 65.0
        }

        // 3. Style family + Discovery slider (Similar <-> Balanced <-> Surprise Me)
        val sameFamily = curCoord.family == candCoord.family && curCoord.family != StyleFamily.OTHER
        val sameExactGenre = current.genre.isNotBlank() && candidate.genre.equals(current.genre, ignoreCase = true)
        if (sameFamily) {
            score += 36.0 * (1.0 - 0.65 * w)
        } else if (isNeighboringFamily(curCoord.family, candCoord.family)) {
            score += 12.0 * (1.0 - 0.35 * w)
        } else if (!isIsolatedFamily(candCoord.family) && !isIsolatedFamily(curCoord.family)) {
            // Surprise Me allows cross-family layer bridges ONLY when energy/intensity matches closely
            if (w > 0.5f && intensityDiff <= 0.14f) {
                score += 18.0 * w
            } else {
                score -= 22.0 * (1.0 - 0.6 * w)
            }
        }
        if (sameExactGenre) {
            score += 14.0 * (1.0 - 0.55 * w)
        }

        // 4. Artist, Composer, Folder & Normalized Album Series similarity
        val curArtists = splitArtistTokens(current.artist) + splitArtistTokens(current.albumArtist)
        val candArtists = splitArtistTokens(candidate.artist) + splitArtistTokens(candidate.albumArtist)
        val sharedArtist = curArtists.isNotEmpty() && curArtists.intersect(candArtists).isNotEmpty()
        val sameComposer = current.composer.isNotBlank() && candidate.composer.equals(current.composer, ignoreCase = true)
        val sameFolder = current.folderPath.isNotBlank() && candidate.folderPath == current.folderPath
        val albumSeriesSim = albumSeriesSimilarity(current.album, candidate.album)
        val sameExactAlbum = current.album.isNotBlank() && candidate.album.equals(current.album, ignoreCase = true)

        val closeWeight = (1.0 - 0.85 * w).coerceAtLeast(0.0)
        if (sharedArtist) score += 16.0 * closeWeight
        if (sameComposer) score += 10.0 * closeWeight
        if (sameFolder) score += 10.0 * closeWeight
        if (sameExactAlbum) score += 10.0 * closeWeight
        if (albumSeriesSim >= 0.6f) {
            score += (albumSeriesSim * 12.0) * (1.0 - 0.5 * w)
        }

        // Surprise Me softly favors different artists/albums & less recently played tracks without breaking energy
        if (w > 0.35f) {
            if (!sharedArtist) score += 8.0 * w
            if (!sameExactAlbum) score += 5.0 * w
            val daysSincePlayed = if (candidate.lastPlayedAtMs <= 0L) {
                365.0
            } else {
                ((nowMs - candidate.lastPlayedAtMs).coerceAtLeast(0L) / 86_400_000.0).coerceAtMost(365.0)
            }
            score += (daysSincePlayed / 365.0) * 6.0 * w
            if (candidate.playCount == 0) score += 5.0 * w
        }

        // 5. Optional Stay in Era
        if (config.stayInEra && current.year > 0 && candidate.year > 0) {
            val yearDiff = abs(current.year - candidate.year)
            score += when {
                yearDiff <= 5 -> 18.0
                yearDiff <= 10 -> 8.0
                yearDiff > 15 -> -25.0
                else -> 0.0
            }
        }

        // 6. Skip feedback & light preference tie-breaker (never lets unrelated playCount dominate)
        if (candArtists.any { it in session.dislikedArtists }) {
            score -= 38.0
        }
        val candGenreNorm = candidate.genre.trim().lowercase()
        if (candGenreNorm.isNotEmpty() && candGenreNorm in session.dislikedGenres) {
            score -= 22.0
        }
        score -= candidate.skipCount * 2.5
        score += minOf(candidate.playCount, 6) * 0.4
        if (candidate.isFavorite) score += 2.5

        return score
    }

    fun isSameOrRelatedGenre(a: String, b: String): Boolean {
        val ca = resolveGenreCoord(a)
        val cb = resolveGenreCoord(b)
        if (ca.family == StyleFamily.OTHER || cb.family == StyleFamily.OTHER) {
            return a.trim().equals(b.trim(), ignoreCase = true) && a.isNotBlank()
        }
        return ca.family == cb.family
    }
}
