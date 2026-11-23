package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import java.util.concurrent.ConcurrentHashMap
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
    FILM,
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

data class GenreProfile(
    val families: Set<StyleFamily>,
    val primaryFamily: StyleFamily,
    val intensity: Float,
    val unknownTokens: Set<String> = emptySet()
)

private data class GenreRule(
    val keywords: List<String>,
    val coord: GenreCoord,
    val wordBoundaryKeywords: Set<String> = emptySet()
)

/**
 * Offline 2D Personal Mood Mix engine.
 * Maps genres (including ID3v1 codes and multi-genre tags) and BPM onto a 2D (StyleFamily, Intensity)
 * space with slow DJ energy trajectories, normalized album-series similarity, artist-based untagged
 * fallback (no folder-sibling inference), isolated island protection, and skip feedback.
 */
object MoodMixEngine {

    // Standard ID3v1 + Winamp 1.91 numeric genre codes found in raw MP3 tags.
    private val id3v1GenreMap: Map<Int, String> = mapOf(
        0 to "Blues",
        1 to "Classic Rock",
        2 to "Country",
        3 to "Dance",
        4 to "Disco",
        5 to "Funk",
        6 to "Grunge",
        7 to "Hip-Hop",
        8 to "Jazz",
        9 to "Metal",
        10 to "New Age",
        11 to "Oldies",
        13 to "Pop",
        14 to "R&B",
        15 to "Rap",
        16 to "Reggae",
        17 to "Rock",
        18 to "Techno",
        19 to "Industrial",
        20 to "Alternative",
        21 to "Ska",
        22 to "Death Metal",
        23 to "Pranks",
        24 to "Soundtrack",
        25 to "Euro-Techno",
        26 to "Ambient",
        27 to "Trip-Hop",
        28 to "Vocal",
        29 to "Jazz+Funk",
        30 to "Fusion",
        31 to "Trance",
        32 to "Classical",
        33 to "Instrumental",
        34 to "Acid",
        35 to "House",
        36 to "Game",
        37 to "Sound Clip",
        38 to "Gospel",
        39 to "Noise",
        40 to "AlternRock",
        41 to "Bass",
        42 to "Soul",
        43 to "Punk",
        44 to "Space",
        45 to "Meditative",
        46 to "Instrumental Pop",
        47 to "Instrumental Rock",
        48 to "Ethnic",
        49 to "Gothic",
        50 to "Darkwave",
        51 to "Techno-Industrial",
        52 to "Electronic",
        53 to "Pop-Folk",
        54 to "Eurodance",
        55 to "Dream",
        56 to "Southern Rock",
        57 to "Comedy",
        58 to "Cult",
        59 to "Gangsta",
        60 to "Top 40",
        61 to "Christian Rap",
        62 to "Pop/Funk",
        63 to "Jungle",
        64 to "Native American",
        65 to "Cabaret",
        66 to "New Wave",
        67 to "Psychedelic",
        68 to "Rave",
        69 to "Showtunes",
        70 to "Trailer",
        71 to "Lo-Fi",
        72 to "Tribal",
        73 to "Acid Punk",
        74 to "Acid Jazz",
        75 to "Polka",
        76 to "Retro",
        77 to "Musical",
        78 to "Rock & Roll",
        79 to "Hard Rock",
        80 to "Folk",
        81 to "Folk-Rock",
        82 to "National Folk",
        83 to "Swing",
        84 to "Fusion",
        85 to "Bebop",
        86 to "Latin",
        87 to "Revival",
        88 to "Celtic",
        89 to "Bluegrass",
        90 to "Avantgarde",
        91 to "Gothic Rock",
        92 to "Progressive Rock",
        93 to "Psychedelic Rock",
        94 to "Symphonic Rock",
        95 to "Slow Rock",
        96 to "Big Band",
        97 to "Chorus",
        98 to "Easy Listening",
        99 to "Acoustic",
        100 to "Humour",
        101 to "Speech",
        102 to "Chanson",
        103 to "Opera",
        104 to "Chamber Music",
        105 to "Sonata",
        106 to "Symphony",
        107 to "Booty Bass",
        110 to "Satire",
        111 to "Slow Jam",
        112 to "Club",
        113 to "Tango",
        114 to "Samba",
        115 to "Folklore",
        116 to "Ballad",
        117 to "Power Ballad",
        118 to "Rhythmic Soul",
        119 to "Freestyle",
        120 to "Duet",
        121 to "Punk Rock",
        122 to "Drum Solo",
        123 to "A Cappella",
        124 to "Euro-House",
        125 to "Dance Hall",
        126 to "Goa",
        127 to "Drum & Bass",
        128 to "Club-House",
        129 to "Hardcore",
        130 to "Terror",
        131 to "Indie",
        132 to "BritPop",
        134 to "Punk",
        135 to "Beat",
        136 to "Gangsta Rap",
        137 to "Heavy Metal",
        138 to "Black Metal",
        139 to "Crossover",
        140 to "Contemporary Christian",
        141 to "Christian Rock",
        142 to "Merengue",
        143 to "Salsa",
        144 to "Thrash Metal",
        145 to "Anime",
        146 to "J-Pop",
        147 to "Synthpop"
    )

    private val id3ParenRegex = Regex("""\((\d+)\)""")
    private val multiGenreSplitRegex = Regex("""[;/,|+]|\s+&\s+""")
    private val tokenSplitRegex = Regex("""[^\p{L}\p{N}]+""")
    private val stopGenreTokens = setOf(
        "music", "musik", "song", "songs", "misc", "other", "general", "unknown", "the", "and",
        "unbekannt", "miscellaneous", "genre", "none", "n/a"
    )

    // Ordered strictly from isolated/specific compound subgenres to broad umbrella tags.
    private val genreRules: List<GenreRule> = listOf(
        // Isolated islands first
        GenreRule(listOf("kindermusik", "kinderlieder", "kinder", "kids", "children"), GenreCoord(StyleFamily.KIDS, 0.45f)),
        GenreRule(listOf("hörspiel", "hoerspiel", "hörbuch", "hoerbuch", "audiobook", "podcast", "spoken", "speech", "comedy", "humour", "satire"), GenreCoord(StyleFamily.SPOKEN, 0.20f)),
        GenreRule(listOf("chamber music", "orchestral", "classical", "klassik", "symphony", "opera", "baroque", "sonata"), GenreCoord(StyleFamily.CLASSICAL, 0.30f)),
        GenreRule(listOf("schlager", "volksmusik", "discofox", "polka"), GenreCoord(StyleFamily.SCHLAGER, 0.62f)),

        // Film, game & score consolidation
        GenreRule(
            listOf("film scores", "film score", "filmmusik", "soundtracks", "soundtrack", "films", "film", "ost", "score", "games", "game", "anime", "musical", "фильмы", "игры", "саундтреки"),
            GenreCoord(StyleFamily.FILM, 0.45f),
            wordBoundaryKeywords = setOf("ost", "game", "games", "film", "films", "score")
        ),

        // Compound / specific cross-family rules before broad umbrella terms (pop/rock/dance/progressive)
        GenreRule(listOf("hardcore rap", "drill", "crunk", "grime"), GenreCoord(StyleFamily.URBAN, 0.88f), wordBoundaryKeywords = setOf("drill")),
        GenreRule(listOf("instrumental rock"), GenreCoord(StyleFamily.ROCK, 0.56f)),
        GenreRule(listOf("instrumental pop"), GenreCoord(StyleFamily.POP, 0.48f)),
        GenreRule(listOf("progressive metal", "heavy metal", "black metal", "death metal", "thrash metal", "nu metal", "nu-metal", "metalcore", "deathcore", "thrash", "metal"), GenreCoord(StyleFamily.ROCK, 0.94f)),
        GenreRule(listOf("post-hardcore", "gothic rock", "hard rock", "grunge", "crossover"), GenreCoord(StyleFamily.ROCK, 0.82f)),
        GenreRule(listOf("pop-punk", "pop punk", "ska punk", "punk rock", "acid punk", "rock and roll", "punk", "ska", "emo"), GenreCoord(StyleFamily.ROCK, 0.74f), wordBoundaryKeywords = setOf("ska", "emo")),
        GenreRule(listOf("progressive rock", "psychedelic rock", "symphonic rock", "classic rock", "southern rock", "alternrock", "alternative"), GenreCoord(StyleFamily.ROCK, 0.58f)),
        GenreRule(listOf("folk-rock", "folk rock", "soft rock", "slow rock", "britpop", "indie pop", "indie", "gothic"), GenreCoord(StyleFamily.ROCK, 0.44f)),

        GenreRule(listOf("hyperpop", "electropop", "synthpop", "synth-pop", "new wave"), GenreCoord(StyleFamily.POP, 0.78f)),
        GenreRule(listOf("k-pop", "kpop", "j-pop", "jpop", "dance-pop", "dance pop", "latin pop", "reggaeton", "salsa", "bachata", "merengue", "samba", "ndw"), GenreCoord(StyleFamily.POP, 0.68f), wordBoundaryKeywords = setOf("ndw")),
        GenreRule(listOf("pop rock", "pop-rock", "top 40", "latin", "oldies"), GenreCoord(StyleFamily.POP, 0.56f)),
        GenreRule(listOf("dream pop", "power ballad", "ballad", "chanson"), GenreCoord(StyleFamily.POP, 0.26f)),

        GenreRule(listOf("trap", "deutschrap", "gangsta", "rap"), GenreCoord(StyleFamily.URBAN, 0.75f), wordBoundaryKeywords = setOf("rap")),
        GenreRule(listOf("hip hop", "hip-hop", "hiphop"), GenreCoord(StyleFamily.URBAN, 0.60f)),
        GenreRule(listOf("dance hall", "dancehall", "reggae", "funk", "afrobeat", "dub"), GenreCoord(StyleFamily.URBAN, 0.56f), wordBoundaryKeywords = setOf("dub")),
        GenreRule(listOf("contemporary r&b", "neo soul", "rhythmic soul", "slow jam", "r&b", "rnb"), GenreCoord(StyleFamily.URBAN, 0.45f), wordBoundaryKeywords = setOf("r&b", "rnb")),
        GenreRule(listOf("soul", "motown", "gospel"), GenreCoord(StyleFamily.URBAN, 0.32f)),

        // Acoustic specific compound before Electronic "acid"
        GenreRule(listOf("acid jazz"), GenreCoord(StyleFamily.ACOUSTIC, 0.36f)),

        // Electronic (ordered specific -> general)
        GenreRule(listOf("hardstyle", "hardcore", "gabber", "frenchcore", "uptempo", "terror"), GenreCoord(StyleFamily.ELECTRONIC, 0.95f)),
        GenreRule(listOf("drum and bass", "goa trance", "goa", "psytrance", "psy-trance", "full-on", "hardtechno", "hardtrance", "hands up", "handsup", "dubstep", "jungle", "industrial", "rave", "acid", "dnb"), GenreCoord(StyleFamily.ELECTRONIC, 0.84f), wordBoundaryKeywords = setOf("goa", "dnb", "rave", "acid")),
        GenreRule(listOf("breakbeat"), GenreCoord(StyleFamily.ELECTRONIC, 0.78f)),
        GenreRule(listOf("melodic techno", "euro-techno", "euro-house", "tech house", "future bass", "eurodance", "phonk", "uplifting"), GenreCoord(StyleFamily.ELECTRONIC, 0.76f)),
        GenreRule(listOf("techno"), GenreCoord(StyleFamily.ELECTRONIC, 0.84f)),
        GenreRule(listOf("trance"), GenreCoord(StyleFamily.ELECTRONIC, 0.76f)),
        GenreRule(listOf("electro swing", "club-house", "big room", "festival", "progressive", "edm", "electro"), GenreCoord(StyleFamily.ELECTRONIC, 0.70f), wordBoundaryKeywords = setOf("edm")),
        GenreRule(listOf("deep house", "tropical house", "melodic house", "nu disco", "synthwave", "retrowave", "darkwave", "minimal"), GenreCoord(StyleFamily.ELECTRONIC, 0.46f)),
        GenreRule(listOf("chiptune", "disco", "house", "club", "dance"), GenreCoord(StyleFamily.ELECTRONIC, 0.60f)),
        GenreRule(listOf("easy listening", "chillout", "lo-fi", "lofi", "downtempo", "trip-hop"), GenreCoord(StyleFamily.ELECTRONIC, 0.25f)),
        GenreRule(listOf("ambient", "new age", "meditation", "meditative", "space"), GenreCoord(StyleFamily.ELECTRONIC, 0.12f), wordBoundaryKeywords = setOf("space")),
        GenreRule(listOf("electronic", "electronica"), GenreCoord(StyleFamily.ELECTRONIC, 0.62f)),

        // Acoustic / Jazz / Blues
        GenreRule(listOf("big band", "bebop", "jazz", "blues", "bossa", "swing"), GenreCoord(StyleFamily.ACOUSTIC, 0.36f)),
        GenreRule(listOf("singer-songwriter", "a cappella", "a capella", "bluegrass", "acoustic", "celtic", "keltisch", "country", "folk"), GenreCoord(StyleFamily.ACOUSTIC, 0.34f)),
        GenreRule(listOf("instrumental", "tango"), GenreCoord(StyleFamily.ACOUSTIC, 0.28f)),

        // Broad single-word umbrellas last
        GenreRule(listOf("rock"), GenreCoord(StyleFamily.ROCK, 0.58f)),
        GenreRule(listOf("pop"), GenreCoord(StyleFamily.POP, 0.50f))
    )

    private val albumNoiseTokens = setOf(
        "vol", "volume", "cd", "disc", "disk", "part", "pt", "edition", "deluxe",
        "remastered", "remaster", "version", "mix", "the", "of", "and", "ost"
    )

    private val artistSplitRegex = Regex("""[,&/]|feat\.|ft\.|\bwith\b|\bx\b""")
    private val albumParenRegex = Regex("""\([^)]*\)|\[[^\]]*]""")
    private val albumNumberRegex = Regex("""\b\d+\b""")
    private val albumPunctRegex = Regex("""[^\p{L}\p{N}\s]""")
    private val whitespaceRegex = Regex("""\s+""")

    private val wordBoundaryRegexes: Map<String, Regex> =
        genreRules
            .flatMap { it.wordBoundaryKeywords }
            .distinct()
            .associateWith { kw ->
                Regex("""(?<![\p{L}\p{N}])""" + Regex.escape(kw) + """(?![\p{L}\p{N}])""")
            }

    private val emptyGenreProfile = GenreProfile(
        families = emptySet(),
        primaryFamily = StyleFamily.OTHER,
        intensity = 0.50f
    )
    private val decodedGenreCache = ConcurrentHashMap<String, String>()
    private val genreProfileCache = ConcurrentHashMap<String, GenreProfile>()
    private val artistTokensCache = ConcurrentHashMap<String, Set<String>>()
    private val albumTokensCache = ConcurrentHashMap<String, Set<String>>()

    private fun matchesKeyword(part: String, kw: String, requireWordBoundary: Boolean): Boolean {
        if (part == kw) return true
        if (!requireWordBoundary) return part.contains(kw)
        val regex = wordBoundaryRegexes[kw] ?: return part.contains(kw)
        return regex.containsMatchIn(part)
    }

    internal fun decodeId3Genre(raw: String): String {
        if (raw.isEmpty()) return ""
        decodedGenreCache[raw]?.let { return it }
        val trimmed = raw.trim()
        val result = if (trimmed.isEmpty()) {
            ""
        } else {
            val numeric = trimmed.toIntOrNull()
            if (numeric != null) {
                id3v1GenreMap[numeric].orEmpty()
            } else {
                id3ParenRegex.replace(trimmed) { match ->
                    val code = match.groupValues[1].toIntOrNull()
                    val mapped = if (code != null) id3v1GenreMap[code] else null
                    when {
                        mapped != null -> " $mapped; "
                        code != null && code in 0..191 -> " "
                        else -> match.value
                    }
                }.trim()
            }
        }
        if (decodedGenreCache.size > 2048) decodedGenreCache.clear()
        decodedGenreCache[raw] = result
        return result
    }

    fun pickNextTracks(
        currentTrack: TrackEntity,
        candidates: List<TrackEntity>,
        config: MoodMixConfig,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 7,
        excludeIds: Set<Long> = emptySet(),
        session: MoodMixSessionState = MoodMixSessionState()
    ): List<TrackEntity> {
        if (limit <= 0 || candidates.isEmpty()) return emptyList()
        val w = config.discoveryWeight.coerceIn(0f, 1f)
        val nonCurrent = ArrayList<TrackEntity>(candidates.size)
        val filteredPool = ArrayList<TrackEntity>(candidates.size)
        for (track in candidates) {
            if (track.id == currentTrack.id) continue
            nonCurrent.add(track)
            if (track.id !in excludeIds) {
                filteredPool.add(track)
            }
        }
        val pool = if (filteredPool.isNotEmpty()) filteredPool else nonCurrent
        if (pool.isEmpty()) return emptyList()

        val artistFallback = buildArtistGenreFallback(nonCurrent, currentTrack)
        val curProfile = effectiveGenreProfile(currentTrack, artistFallback)
        val curIntensity = computeTrackIntensity(currentTrack, curProfile)
        val curArtists = splitArtistTokens(currentTrack.artist) + splitArtistTokens(currentTrack.albumArtist)
        val curAlbumTokens = normalizedAlbumTokens(currentTrack.album)
        val curNormGenre = decodeId3Genre(currentTrack.genre).trim(';', ' ').lowercase()
        val curHasUsableGenre = curProfile.families.isNotEmpty() || curProfile.unknownTokens.isNotEmpty()
        val curHasIsolated = curProfile.families.any { isIsolatedFamily(it) }

        val baseX = if (session.anchorIntensity >= 0f) session.anchorIntensity else curIntensity
        val stepDelta = (session.stepCount + 1) * 0.035f
        val targetX = when (config.energyFlow) {
            EnergyFlow.RAMP_UP -> (baseX + stepDelta).coerceAtMost(0.96f)
            EnergyFlow.COOL_DOWN -> (baseX - stepDelta).coerceAtLeast(0.08f)
            EnergyFlow.STEADY -> baseX
        }

        val top = ArrayList<Pair<TrackEntity, Double>>(limit + 1)
        for (track in pool) {
            val candProfile = effectiveGenreProfile(track, artistFallback)
            val candIntensity = computeTrackIntensity(track, candProfile)
            val score = scoreCandidate(
                current = currentTrack,
                candidate = track,
                curProfile = curProfile,
                candProfile = candProfile,
                curIntensity = curIntensity,
                candIntensity = candIntensity,
                curArtists = curArtists,
                curAlbumTokens = curAlbumTokens,
                curNormGenre = curNormGenre,
                curHasUsableGenre = curHasUsableGenre,
                curHasIsolated = curHasIsolated,
                targetX = targetX,
                w = w,
                config = config,
                session = session,
                nowMs = nowMs
            )
            if (top.size < limit || score > top[top.lastIndex].second) {
                var insertIdx = top.size
                for (i in top.indices) {
                    if (score > top[i].second) {
                        insertIdx = i
                        break
                    }
                }
                if (insertIdx < limit) {
                    top.add(insertIdx, track to score)
                    if (top.size > limit) {
                        top.removeAt(top.lastIndex)
                    }
                }
            }
        }
        return top.map { it.first }
    }

    fun resolveGenreProfile(rawGenre: String): GenreProfile {
        if (rawGenre.isEmpty()) return emptyGenreProfile
        genreProfileCache[rawGenre]?.let { return it }

        val decoded = decodeId3Genre(rawGenre)
            .trim()
            .lowercase()
            .replace("drum & bass", "drum and bass")
            .replace("rock & roll", "rock and roll")
            .replace("r & b", "r&b")
        val profile = if (decoded.isEmpty()) {
            emptyGenreProfile
        } else {
            val parts = decoded.split(multiGenreSplitRegex)
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val matchedCoords = mutableListOf<GenreCoord>()
            val unknownTokens = mutableSetOf<String>()

            for (part in parts) {
                var matched = false
                for (rule in genreRules) {
                    if (rule.keywords.any { kw -> matchesKeyword(part, kw, kw in rule.wordBoundaryKeywords) }) {
                        matchedCoords.add(rule.coord)
                        matched = true
                        break
                    }
                }
                if (!matched) {
                    part.split(tokenSplitRegex)
                        .map { it.trim() }
                        .filter { it.length >= 3 && it !in stopGenreTokens }
                        .forEach { unknownTokens.add(it) }
                }
            }

            if (matchedCoords.isEmpty()) {
                GenreProfile(
                    families = emptySet(),
                    primaryFamily = StyleFamily.OTHER,
                    intensity = 0.50f,
                    unknownTokens = unknownTokens
                )
            } else {
                GenreProfile(
                    families = matchedCoords.map { it.family }.toSet(),
                    primaryFamily = matchedCoords.first().family,
                    intensity = matchedCoords.map { it.intensity }.average().toFloat(),
                    unknownTokens = unknownTokens
                )
            }
        }
        if (genreProfileCache.size > 2048) genreProfileCache.clear()
        genreProfileCache[rawGenre] = profile
        return profile
    }

    fun resolveGenreCoord(rawGenre: String): GenreCoord {
        val profile = resolveGenreProfile(rawGenre)
        return GenreCoord(profile.primaryFamily, profile.intensity)
    }

    fun computeTrackIntensity(track: TrackEntity, genreProfile: GenreProfile = resolveGenreProfile(track.genre)): Float {
        if (track.bpm > 0) {
            val bpmNorm = ((track.bpm - 65f) / 105f).coerceIn(0.05f, 0.98f)
            return if (genreProfile.primaryFamily == StyleFamily.OTHER) {
                bpmNorm
            } else {
                (bpmNorm * 0.65f + genreProfile.intensity * 0.35f).coerceIn(0.05f, 0.98f)
            }
        }
        return genreProfile.intensity
    }

    fun computeTrackIntensity(track: TrackEntity, genreCoord: GenreCoord): Float =
        computeTrackIntensity(
            track = track,
            genreProfile = GenreProfile(
                families = if (genreCoord.family == StyleFamily.OTHER) emptySet() else setOf(genreCoord.family),
                primaryFamily = genreCoord.family,
                intensity = genreCoord.intensity
            )
        )

    private fun buildArtistGenreFallback(
        nonCurrent: List<TrackEntity>,
        currentTrack: TrackEntity
    ): Map<String, GenreProfile> {
        val byArtist = mutableMapOf<String, MutableList<GenreProfile>>()
        fun record(track: TrackEntity) {
            if (track.genre.isBlank()) return
            val direct = resolveGenreProfile(track.genre)
            if (direct.primaryFamily == StyleFamily.OTHER) return
            for (artistToken in splitArtistTokens(track.artist)) {
                byArtist.getOrPut(artistToken) { mutableListOf() }.add(direct)
            }
        }
        for (track in nonCurrent) record(track)
        record(currentTrack)
        return byArtist.mapValues { (_, profiles) ->
            val familyCounts = mutableMapOf<StyleFamily, Int>()
            for (p in profiles) {
                for (f in p.families) {
                    familyCounts[f] = (familyCounts[f] ?: 0) + 1
                }
            }
            val sortedFamilies = familyCounts.entries
                .sortedByDescending { it.value }
                .map { it.key }
            val primary = sortedFamilies.firstOrNull() ?: StyleFamily.OTHER
            GenreProfile(
                families = sortedFamilies.take(2).toSet(),
                primaryFamily = primary,
                intensity = profiles.map { it.intensity }.average().toFloat()
            )
        }
    }

    private fun effectiveGenreProfile(
        track: TrackEntity,
        artistFallback: Map<String, GenreProfile>
    ): GenreProfile {
        val direct = resolveGenreProfile(track.genre)
        if (direct.primaryFamily != StyleFamily.OTHER || direct.unknownTokens.isNotEmpty()) {
            return direct
        }
        for (artistToken in splitArtistTokens(track.artist)) {
            artistFallback[artistToken]?.let { return it }
        }
        return direct
    }

    internal fun splitArtistTokens(artist: String): Set<String> {
        if (artist.isBlank()) return emptySet()
        artistTokensCache[artist]?.let { return it }
        val lower = artist.trim().lowercase()
        val result = if (lower == "various" || lower == "various artists" || lower == "unknown artist") {
            emptySet()
        } else {
            lower
                .split(artistSplitRegex)
                .map { it.trim() }
                .filter { it.length >= 2 && it != "various" && it != "various artists" && it != "unknown artist" }
                .toSet()
        }
        if (artistTokensCache.size > 4096) artistTokensCache.clear()
        artistTokensCache[artist] = result
        return result
    }

    internal fun normalizedAlbumTokens(album: String): Set<String> {
        if (album.isBlank()) return emptySet()
        albumTokensCache[album]?.let { return it }
        val cleaned = album.lowercase()
            .let { albumParenRegex.replace(it, " ") }
            .let { albumNumberRegex.replace(it, " ") }
            .let { albumPunctRegex.replace(it, " ") }
        val result = cleaned.split(whitespaceRegex)
            .map { it.trim() }
            .filter { it.length >= 2 && it !in albumNoiseTokens }
            .toSet()
        if (albumTokensCache.size > 4096) albumTokensCache.clear()
        albumTokensCache[album] = result
        return result
    }

    internal fun albumSeriesSimilarity(albumA: String, albumB: String): Float {
        if (albumA.isBlank() || albumB.isBlank()) return 0f
        val a = normalizedAlbumTokens(albumA)
        if (a.isEmpty()) return 0f
        return albumSeriesSimilarity(a, albumB)
    }

    private fun albumSeriesSimilarity(tokensA: Set<String>, albumB: String): Float {
        if (tokensA.isEmpty() || albumB.isBlank()) return 0f
        val b = normalizedAlbumTokens(albumB)
        if (b.isEmpty()) return 0f
        val intersection = tokensA.intersect(b).size.toFloat()
        val union = tokensA.union(b).size.toFloat()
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
            pair == setOf(StyleFamily.ROCK, StyleFamily.ACOUSTIC) ||
            pair == setOf(StyleFamily.FILM, StyleFamily.POP) ||
            pair == setOf(StyleFamily.FILM, StyleFamily.ACOUSTIC) ||
            pair == setOf(StyleFamily.FILM, StyleFamily.CLASSICAL)
    }

    private fun scoreCandidate(
        current: TrackEntity,
        candidate: TrackEntity,
        curProfile: GenreProfile,
        candProfile: GenreProfile,
        curIntensity: Float,
        candIntensity: Float,
        curArtists: Set<String>,
        curAlbumTokens: Set<String>,
        curNormGenre: String,
        curHasUsableGenre: Boolean,
        curHasIsolated: Boolean,
        targetX: Float,
        w: Float,
        config: MoodMixConfig,
        session: MoodMixSessionState,
        nowMs: Long
    ): Double {
        var score = 0.0

        val sharesAnyFamily = curProfile.families.intersect(candProfile.families).isNotEmpty()
        val candHasIsolated = candProfile.families.any { isIsolatedFamily(it) }

        // Compute non-genre context signals early for pragmatic triage of untagged tracks.
        val baseCandArtists = splitArtistTokens(candidate.artist)
        val candArtists = if (candidate.albumArtist.isBlank() || candidate.albumArtist == candidate.artist) {
            baseCandArtists
        } else {
            baseCandArtists + splitArtistTokens(candidate.albumArtist)
        }
        val sharedArtist = curArtists.isNotEmpty() && curArtists.intersect(candArtists).isNotEmpty()
        val sameComposer = current.composer.isNotBlank() && candidate.composer.equals(current.composer, ignoreCase = true)
        val sameFolder = current.folderPath.isNotBlank() && candidate.folderPath == current.folderPath
        val sameExactAlbum = current.album.isNotBlank() && candidate.album.equals(current.album, ignoreCase = true)
        val albumSeriesSim = when {
            curAlbumTokens.isEmpty() || candidate.album.isBlank() -> 0f
            sameExactAlbum -> 1f
            else -> albumSeriesSimilarity(curAlbumTokens, candidate.album)
        }
        val hasContextLink = sharedArtist || sameFolder || sameExactAlbum || albumSeriesSim >= 0.6f

        // 1. Isolated island barrier (Kids, Spoken, Classical, Schlager never leak into other moods)
        if (candHasIsolated && !sharesAnyFamily) {
            score -= 70.0
        } else if (curHasIsolated && !sharesAnyFamily) {
            score -= 50.0
        }

        // 2. Slow DJ intensity trajectory across 10-20 songs
        val intensityDiff = abs(candIntensity - targetX)
        val jumpFromCurrent = abs(candIntensity - curIntensity)
        score += 30.0 - (intensityDiff * 55.0)
        if (jumpFromCurrent > 0.22f) {
            score -= (jumpFromCurrent - 0.22f) * 65.0
        }

        // 3. Style family + Discovery slider (pragmatic triage: skip when current has no usable genre)
        val candHasUsableGenre = candProfile.families.isNotEmpty() || candProfile.unknownTokens.isNotEmpty()
        val neighborFamily = !sharesAnyFamily && curProfile.families.any { cf ->
            candProfile.families.any { kf -> isNeighboringFamily(cf, kf) }
        }
        val sharedUnknownToken = curProfile.unknownTokens.isNotEmpty() &&
            curProfile.unknownTokens.intersect(candProfile.unknownTokens).isNotEmpty()

        val candNormGenre = decodeId3Genre(candidate.genre).trim(';', ' ').lowercase()
        val sameExactGenre = curHasUsableGenre && candHasUsableGenre &&
            curNormGenre.isNotEmpty() && curNormGenre == candNormGenre

        if (curHasUsableGenre) {
            if (sharesAnyFamily) {
                score += 36.0 * (1.0 - 0.65 * w)
            } else if (sharedUnknownToken) {
                score += 26.0 * (1.0 - 0.55 * w)
            } else if (neighborFamily) {
                score += 12.0 * (1.0 - 0.35 * w)
            } else if (curProfile.primaryFamily == StyleFamily.OTHER || candProfile.primaryFamily == StyleFamily.OTHER) {
                if (curProfile.primaryFamily != StyleFamily.OTHER && !hasContextLink) {
                    score -= 6.0 * (1.0 - w)
                }
            } else if (!candHasIsolated && !curHasIsolated) {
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
        }

        // 4. Artist, Composer, Folder & Normalized Album Series similarity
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
        val candGenreRaw = candidate.genre.trim().lowercase()
        if ((candGenreRaw.isNotEmpty() && candGenreRaw in session.dislikedGenres) ||
            (candNormGenre.isNotEmpty() && candNormGenre in session.dislikedGenres)
        ) {
            score -= 22.0
        }
        score -= candidate.skipCount * 2.5
        score += minOf(candidate.playCount, 6) * 0.4
        if (candidate.isFavorite) score += 2.5

        return score
    }

    fun isSameOrRelatedGenre(a: String, b: String): Boolean {
        val pa = resolveGenreProfile(a)
        val pb = resolveGenreProfile(b)
        if (pa.families.intersect(pb.families).isNotEmpty()) return true
        if (pa.unknownTokens.isNotEmpty() && pa.unknownTokens.intersect(pb.unknownTokens).isNotEmpty()) return true
        if (pa.families.isEmpty() && pa.unknownTokens.isEmpty()) return false
        if (pb.families.isEmpty() && pb.unknownTokens.isEmpty()) return false
        return a.trim().equals(b.trim(), ignoreCase = true) && a.isNotBlank()
    }
}
