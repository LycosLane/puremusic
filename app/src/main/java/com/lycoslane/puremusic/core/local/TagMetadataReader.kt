package com.lycoslane.puremusic.core.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import com.lycoslane.puremusic.core.database.TrackEntity
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.Charset

/**
 * Fast audio tag reader for SAF document URIs combining Android MediaMetadataRetriever
 * with direct ID3v2 frame parsing for TBPM (BPM), TPE2 (Album Artist), and TCOM (Composer).
 */
object TagMetadataReader {

    private const val MAX_COVER_DIMENSION = 512

    fun readSafTrackMetadata(
        context: Context,
        safFile: SafAudioFile,
        nowMs: Long = System.currentTimeMillis()
    ): TrackEntity {
        val retriever = MediaMetadataRetriever()
        val baseName = safFile.displayName.substringBeforeLast('.')
        var title = baseName.ifBlank { safFile.displayName }
        var artist = "Unknown Artist"
        var albumArtist = ""
        var composer = ""
        val fallbackAlbum = safFile.folderPath.substringAfterLast('/').ifBlank { "Unknown Album" }
        var album = fallbackAlbum
        var hasExplicitAlbumTag = false
        var genre = ""
        var year = 0
        var trackNumber = 0
        var discNumber = 1
        var durationMs = 0L
        var coverPath: String? = null

        try {
            retriever.setDataSource(context, safFile.uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.takeIf { it.isNotBlank() }?.let { albumArtist = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.takeIf { it.isNotBlank() }?.let { composer = it.trim() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let {
                album = it.trim()
                hasExplicitAlbumTag = true
            }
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
                val key = if (hasExplicitAlbumTag && !album.equals("Unknown Album", ignoreCase = true)) {
                    "${albumArtist.ifBlank { artist }}_$album".hashCode()
                } else {
                    "track_${safFile.uri}".hashCode()
                }
                val coverFile = File(coversDir, "$key.jpg")
                if (!coverFile.exists()) {
                    writeDownsampledCover(art, coverFile, MAX_COVER_DIMENSION)
                }
                if (coverFile.exists()) {
                    coverPath = coverFile.absolutePath
                }
            }
        } catch (_: Exception) {
            // Keep filename fallback
        } finally {
            runCatching { retriever.release() }
        }

        val id3Extras = if (safFile.displayName.endsWith(".mp3", ignoreCase = true)) {
            runCatching {
                context.contentResolver.openInputStream(safFile.uri)?.use { stream ->
                    readId3v2Extras(BufferedInputStream(stream, 32 * 1024))
                } ?: emptyMap()
            }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val bpm = id3Extras["TBPM"]?.filter { it.isDigit() }?.toIntOrNull() ?: 0
        val replayGainDb = parseReplayGainDb(id3Extras["REPLAYGAIN_TRACK_GAIN"])
        if (albumArtist.isBlank()) {
            albumArtist = id3Extras["TPE2"]?.takeIf { it.isNotBlank() } ?: artist
        }
        if (composer.isBlank()) {
            composer = id3Extras["TCOM"]?.trim().orEmpty()
        }

        return TrackEntity(
            filePath = safFile.uri.toString(),
            contentUri = safFile.uri.toString(),
            folderPath = safFile.folderPath,
            fileSizeBytes = safFile.sizeBytes,
            lastModifiedMs = safFile.lastModifiedMs,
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
            replayGainDb = replayGainDb,
            coverPath = coverPath,
            addedAtMs = nowMs
        )
    }

    internal fun writeDownsampledCover(artBytes: ByteArray, targetFile: File, maxDim: Int = MAX_COVER_DIMENSION) {
        runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(artBytes, 0, artBytes.size, boundsOpts)
            val w = boundsOpts.outWidth
            val h = boundsOpts.outHeight
            if (w <= 0 || h <= 0) {
                targetFile.writeBytes(artBytes)
                return
            }
            var sampleSize = 1
            while (w / (sampleSize * 2) >= maxDim && h / (sampleSize * 2) >= maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeByteArray(artBytes, 0, artBytes.size, decodeOpts)
            if (decoded == null) {
                targetFile.writeBytes(artBytes)
                return
            }
            val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                val nw = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val nh = (decoded.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, nw, nh, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            FileOutputStream(targetFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            scaled.recycle()
        }.onFailure {
            runCatching { targetFile.writeBytes(artBytes) }
        }
    }

    internal fun readId3v2Extras(stream: InputStream): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val header = ByteArray(10)
        if (readExact(stream, header) != 10) return result
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
            return result
        }
        val version = header[3].toInt() and 0xFF
        if (version !in 3..4) return result
        val flags = header[5].toInt() and 0xFF

        val tagSize = decodeSynchsafeInt(header, 6)
        val limit = minOf(tagSize, 8 * 1024 * 1024)
        var pos = 0

        // Skip ID3v2 Extended Header if bit 6 (0x40) is set
        if ((flags and 0x40) != 0 && limit >= 4) {
            val extSizeBuf = ByteArray(4)
            if (readExact(stream, extSizeBuf) != 4) return result
            val extSize = if (version == 4) {
                decodeSynchsafeInt(extSizeBuf, 0)
            } else {
                decodeBigEndianInt(extSizeBuf, 0)
            }
            val bytesToSkip = if (version == 4) (extSize - 4).coerceAtLeast(0) else extSize.coerceAtLeast(0)
            if (4 + bytesToSkip > limit) return result
            skipExact(stream, bytesToSkip.toLong())
            pos += 4 + bytesToSkip
        }

        while (pos + 10 <= limit) {
            val frameHeader = ByteArray(10)
            if (readExact(stream, frameHeader) != 10) break
            val frameId = String(frameHeader, 0, 4, Charsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' } || !frameId.all { it in 'A'..'Z' || it in '0'..'9' }) break

            val frameSize = if (version == 4) {
                decodeSynchsafeInt(frameHeader, 4)
            } else {
                decodeBigEndianInt(frameHeader, 4)
            }
            if (frameSize <= 0 || pos + 10 + frameSize > limit) break

            if (frameId in setOf("TBPM", "TPE2", "TCOM")) {
                val payload = ByteArray(frameSize)
                if (readExact(stream, payload) != frameSize) break
                result[frameId] = decodeTextFrame(payload)
            } else if (frameId == "TXXX") {
                val payload = ByteArray(frameSize)
                if (readExact(stream, payload) != frameSize) break
                decodeTxxxFrame(payload)?.let { (desc, value) ->
                    if (desc.equals("REPLAYGAIN_TRACK_GAIN", ignoreCase = true)) {
                        result["REPLAYGAIN_TRACK_GAIN"] = value
                    }
                }
            } else {
                skipExact(stream, frameSize.toLong())
            }
            pos += 10 + frameSize
        }
        return result
    }

    internal fun decodeSynchsafeInt(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)

    internal fun decodeBigEndianInt(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)

    private fun readExact(stream: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val r = stream.read(buf, total, buf.size - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun skipExact(stream: InputStream, bytes: Long) {
        var rem = bytes
        while (rem > 0) {
            val skipped = stream.skip(rem)
            if (skipped <= 0) {
                if (stream.read() == -1) break
                rem--
            } else {
                rem -= skipped
            }
        }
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
        return String(payload, 1, payload.size - 1, charset)
            .substringBefore('\u0000')
            .trim('\u0000', ' ')
    }

    private fun decodeTxxxFrame(payload: ByteArray): Pair<String, String>? {
        if (payload.size <= 2) return null
        val enc = payload[0].toInt() and 0xFF
        val charset: Charset = when (enc) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.UTF_8
        }
        val text = String(payload, 1, payload.size - 1, charset)
        val sep = text.indexOf('\u0000')
        if (sep <= 0 || sep >= text.lastIndex) return null
        val desc = text.substring(0, sep).trim('\uFEFF', '\u0000', ' ')
        val value = text.substring(sep + 1).substringBefore('\u0000').trim('\uFEFF', '\u0000', ' ')
        return desc to value
    }

    internal fun parseReplayGainDb(raw: String?): Float {
        if (raw.isNullOrBlank()) return 0f
        val cleaned = raw.lowercase()
            .replace("db", "")
            .trim()
        val parsed = cleaned.toFloatOrNull() ?: return 0f
        return parsed.coerceIn(-18f, 12f)
    }
}
