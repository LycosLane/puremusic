package com.lycoslane.puremusic.core.network

import com.lycoslane.puremusic.core.database.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LrclibResult(
    val syncedLyrics: String = "",
    val plainLyrics: String = ""
)

/**
 * On-demand HTTPS client for lrclib.net. Only invoked when the user explicitly taps
 * "Find Lyrics Online". Never performs background or automatic mobile-data calls.
 */
class LrclibClient {

    companion object {
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val USER_AGENT = "PureMusic/0.3.6 (https://github.com/LycosLane/puremusic)"
    }

    suspend fun findLyrics(track: TrackEntity): LrclibResult? = withContext(Dispatchers.IO) {
        if (track.title.isBlank()) return@withContext null

        queryExactGet(track)?.let { return@withContext it }
        querySearchFallback(track)
    }

    private fun queryExactGet(track: TrackEntity): LrclibResult? {
        val params = buildString {
            append("track_name=").append(URLEncoder.encode(track.title.trim(), "UTF-8"))
            if (track.artist.isNotBlank()) {
                append("&artist_name=").append(URLEncoder.encode(track.artist.trim(), "UTF-8"))
            }
            if (track.album.isNotBlank()) {
                append("&album_name=").append(URLEncoder.encode(track.album.trim(), "UTF-8"))
            }
            if (track.durationMs > 0L) {
                append("&duration=").append((track.durationMs / 1000L).toInt())
            }
        }
        val body = httpGetJson("https://lrclib.net/api/get?$params") ?: return null
        return runCatching {
            val obj = JSONObject(body)
            extractResult(obj)
        }.getOrNull()
    }

    private fun querySearchFallback(track: TrackEntity): LrclibResult? {
        val q = listOf(track.artist.trim(), track.title.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (q.isEmpty()) return null
        val encoded = URLEncoder.encode(q, "UTF-8")
        val body = httpGetJson("https://lrclib.net/api/search?q=$encoded") ?: return null
        return runCatching {
            val arr = JSONArray(body)
            var plainCandidate: LrclibResult? = null
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val res = extractResult(item) ?: continue
                if (res.syncedLyrics.isNotBlank()) return@runCatching res
                if (plainCandidate == null) plainCandidate = res
            }
            plainCandidate
        }.getOrNull()
    }

    private fun extractResult(obj: JSONObject): LrclibResult? {
        val synced = obj.optString("syncedLyrics", "").trim().takeUnless { it == "null" }.orEmpty()
        val plain = obj.optString("plainLyrics", "").trim().takeUnless { it == "null" }.orEmpty()
        if (synced.isEmpty() && plain.isEmpty()) return null
        return LrclibResult(syncedLyrics = synced, plainLyrics = plain)
    }

    private fun httpGetJson(urlString: String): String? {
        val conn = runCatching {
            (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
        }.getOrNull() ?: return null

        return try {
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { OnlineMetadataClient.readBoundedBytes(it, MAX_RESPONSE_BYTES) }
                ?: return null
            String(bytes, Charsets.UTF_8)
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
