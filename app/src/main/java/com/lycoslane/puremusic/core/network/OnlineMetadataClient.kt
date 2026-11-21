package com.lycoslane.puremusic.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class OnlineTrackCandidate(
    val title: String,
    val artist: String,
    val album: String,
    val year: Int,
    val genre: String,
    val trackNumber: Int,
    val artworkUrl: String?
)

class OnlineMetadataClient {

    suspend fun searchTracks(query: String, limit: Int = 8): List<OnlineTrackCandidate> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = URL("https://itunes.apple.com/search?term=$encoded&entity=song&limit=$limit")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            requestMethod = "GET"
        }
        try {
            if (conn.responseCode !in 200..299) return@withContext emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val results = json.optJSONArray("results") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val art = item.optString("artworkUrl100")
                        .takeIf { it.isNotBlank() }
                        ?.replace("100x100bb", "600x600bb")
                    val year = item.optString("releaseDate").take(4).toIntOrNull() ?: 0
                    add(
                        OnlineTrackCandidate(
                            title = item.optString("trackName"),
                            artist = item.optString("artistName"),
                            album = item.optString("collectionName"),
                            year = year,
                            genre = item.optString("primaryGenreName"),
                            trackNumber = item.optInt("trackNumber", 0),
                            artworkUrl = art
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadArtwork(urlString: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
            }
            try {
                if (conn.responseCode in 200..299) conn.inputStream.use { it.readBytes() } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}
