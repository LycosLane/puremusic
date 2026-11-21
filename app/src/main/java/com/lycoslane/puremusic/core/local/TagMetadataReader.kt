package com.lycoslane.puremusic.core.local

import android.content.Context
import android.media.MediaMetadataRetriever
import com.lycoslane.puremusic.core.database.TrackEntity
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * Fast audio tag reader combining Android MediaMetadataRetriever with direct ID3v2
 * frame parsing for TBPM (BPM), TPE2 (Album Artist), and TCOM (Composer).
 */
object TagMetadataReader {

    fun readTrackMetadata(context: Context, file: File, nowMs: Long = System.currentTimeMillis()): TrackEntity {
        val retriever = MediaMetadataRetriever()
        var title = file.nameWithoutExtension
        var artist = "Unknown Artist"
        var albumArtist = ""
        var composer = ""
        var album = file.parentFile?.name ?: "Unknown Album"
        var genre = ""
        var year = 0
        var trackNumber = 0
        var discNumber = 1
        var durationMs = 0L
        var coverPath: String? = null

        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.takeIf { it.isNotBlank() }?.let { albumArtist = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.takeIf { it.isNotBlank() }?.let { composer = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let { album = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.takeIf { it.isNotBlank() }?.let { genre = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.trim()?.take(4)?.toIntOrNull()?.let { year = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore("/")?.trim()?.toIntOrNull()?.let { trackNumber = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                ?.substringBefore("/")?.trim()?.toIntOrNull()?.let { discNumber = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { durationMs = it }

            val art = retriever.embeddedPicture
            if (art != null && art.isNotEmpty()) {
                val coversDir = File(context.cacheDir, "covers").apply { mkdirs() }
                val key = "${albumArtist.ifBlank { artist }}_$album".hashCode().toString()
                val coverFile = File(coversDir, "$key.jpg")
                if (!coverFile.exists()) {
                    coverFile.writeBytes(art)
                }
                coverPath = coverFile.absolutePath
            }
        } catch (_: Exception) {
            // Keep filename fallback
        } finally {
            runCatching { retriever.release() }
        }

        val id3Extras = if (file.extension.equals("mp3", ignoreCase = true)) {
            readId3v2Extras(file)
        } else {
            emptyMap()
        }

        val bpm = id3Extras["TBPM"]?.filter { it.isDigit() }?.toIntOrNull() ?: 0
        if (albumArtist.isBlank()) {
            albumArtist = id3Extras["TPE2"]?.takeIf { it.isNotBlank() } ?: artist
        }
        if (composer.isBlank()) {
            composer = id3Extras["TCOM"]?.trim().orEmpty()
        }

        return TrackEntity(
            filePath = file.absolutePath,
            folderPath = file.parentFile?.absolutePath ?: "",
            fileSizeBytes = file.length(),
            lastModifiedMs = file.lastModified(),
            title = title,
            artist = artist,
            albumArtist = albumArtist,
            composer = composer,
            album = album,
            trackNumber = trackNumber,
            discNumber = discNumber,
            year = year,
            genre = genre,
            bpm = bpm,
            durationMs = durationMs,
            coverPath = coverPath,
            addedAtMs = nowMs
        )
    }

    private fun readId3v2Extras(file: File): Map<String, String> {
        val result = mutableMapOf<String, String>()
        runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(10)
                if (raf.read(header) != 10) return result
                if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
                    return result
                }
                val version = header[3].toInt() and 0xFF
                if (version < 3) return result

                val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                    ((header[7].toInt() and 0x7F) shl 14) or
                    ((header[8].toInt() and 0x7F) shl 7) or
                    (header[9].toInt() and 0x7F)

                val limit = minOf(tagSize, 512 * 1024)
                var pos = 0
                while (pos + 10 <= limit) {
                    val frameHeader = ByteArray(10)
                    if (raf.read(frameHeader) != 10) break
                    val frameId = String(frameHeader, 0, 4, Charsets.ISO_8859_1)
                    if (frameId.all { it == '\u0000' }) break

                    val frameSize = if (version == 4) {
                        ((frameHeader[4].toInt() and 0x7F) shl 21) or
                            ((frameHeader[5].toInt() and 0x7F) shl 14) or
                            ((frameHeader[6].toInt() and 0x7F) shl 7) or
                            (frameHeader[7].toInt() and 0x7F)
                    } else {
                        ((frameHeader[4].toInt() and 0xFF) shl 24) or
                            ((frameHeader[5].toInt() and 0xFF) shl 16) or
                            ((frameHeader[6].toInt() and 0xFF) shl 8) or
                            (frameHeader[7].toInt() and 0xFF)
                    }
                    if (frameSize <= 0 || pos + 10 + frameSize > limit) break

                    if (frameId in setOf("TBPM", "TPE2", "TCOM")) {
                        val payload = ByteArray(frameSize)
                        raf.readFully(payload)
                        result[frameId] = decodeTextFrame(payload)
                    } else {
                        raf.skipBytes(frameSize)
                    }
                    pos += 10 + frameSize
                }
            }
        }
        return result
    }

    private fun decodeTextFrame(payload: ByteArray): String {
        if (payload.isEmpty()) return ""
        val charset: Charset = when (payload[0].toInt()) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.UTF_8
        }
        return String(payload, 1, payload.size - 1, charset).trim('\u0000', ' ')
    }
}
