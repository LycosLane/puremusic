package com.lycoslane.puremusic.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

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

    companion object {
        private const val MAX_JSON_BYTES = 1 * 1024 * 1024
        private const val MAX_ARTWORK_BYTES = 5 * 1024 * 1024

        internal fun isAllowedArtworkUrl(urlString: String): Boolean {
            return runCatching {
                val url = URL(urlString)
                val host = url.host?.lowercase(Locale.ROOT) ?: return false
                url.protocol.equals("https", ignoreCase = true) &&
                    (host == "itunes.apple.com" || host.endsWith(".mzstatic.com") || host == "mzstatic.com")
            }.getOrDefault(false)
        }

        internal fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                total += r
                if (total > maxBytes) return null
                out.write(buf, 0, r)
            }
            return out.toByteArray()
        }
    }

    suspend fun searchTracks(query: String, limit: Int = 8): List<OnlineTrackCandidate> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val safeLimit = limit.coerceIn(1, 25)
        val url = URL("https://itunes.apple.com/search?term=$encoded&entity=song&limit=$safeLimit")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            instanceFollowRedirects = false
            requestMethod = "GET"
        }
        try {
            if (conn.responseCode !in 200..299) return@withContext emptyList()
            val bytes = conn.inputStream.use { readBoundedBytes(it, MAX_JSON_BYTES) } ?: return@withContext emptyList()
            val body = String(bytes, Charsets.UTF_8)
            val json = JSONObject(body)
            val results = json.optJSONArray("results") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val art = item.optCleanString("artworkUrl100")
                        .takeIf { it.isNotBlank() }
                        ?.replace("100x100bb", "600x600bb")
                        ?.takeIf { isAllowedArtworkUrl(it) }
                    val year = item.optCleanString("releaseDate").take(4).toIntOrNull() ?: 0
                    add(
                        OnlineTrackCandidate(
                            title = item.optCleanString("trackName"),
                            artist = item.optCleanString("artistName"),
                            album = item.optCleanString("collectionName"),
                            year = year,
                            genre = item.optCleanString("primaryGenreName"),
                            trackNumber = item.optInt("trackNumber", 0),
                            artworkUrl = art
                        )
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("OnlineMetadataClient", "searchTracks failed for query='$query'", e)
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    private fun JSONObject.optCleanString(key: String): String {
        if (isNull(key)) return ""
        val raw = optString(key, "").trim()
        return if (raw.equals("null", ignoreCase = true)) "" else raw
    }

    suspend fun downloadArtwork(urlString: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!isAllowedArtworkUrl(urlString)) return@withContext null
        runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = false
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { readBoundedBytes(it, MAX_ARTWORK_BYTES) }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.onFailure {
            android.util.Log.w("OnlineMetadataClient", "downloadArtwork failed for $urlString", it)
        }.getOrNull()
    }
}
