package com.lycoslane.puremusic.core.local

import android.content.Context
import android.net.Uri
import com.lycoslane.puremusic.core.database.TrackEntity
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.ArtworkFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/**
 * Writes updated metadata fields directly back into MP3 (ID3v2.3) and M4A/FLAC/OGG/WAV
 * files via SAF document URI while preserving untouched frames and artwork.
 */
object DirectTagWriter {

    data class TagUpdateResult(
        val success: Boolean,
        val message: String,
        val updatedFileSizeBytes: Long? = null
    )

    private val overwrittenTextFrameIds = setOf(
        "TIT2", "TPE1", "TPE2", "TCOM", "TALB", "TYER", "TDRC", "TCON", "TBPM", "TRCK"
    )
    private val jaudiotaggerExtensions = setOf("m4a", "mp4", "flac", "ogg", "wav")

    fun writeTagsToUri(context: Context, track: TrackEntity, coverBytes: ByteArray? = null): TagUpdateResult {
        val uriString = track.contentUri ?: track.filePath
        val uri = Uri.parse(uriString)
        val decodedUri = Uri.decode(uriString).lowercase()
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
        val isMp3 = decodedUri.endsWith(".mp3") || mime == "audio/mpeg" || mime == "audio/mp3"

        if (!isMp3) {
            val ext = detectExtension(decodedUri, mime)
            if (ext in jaudiotaggerExtensions) {
                return writeWithJaudiotagger(context, uri, ext, track, coverBytes)
            }
            return TagUpdateResult(
                success = true,
                message = "Saved metadata in library"
            )
        }

        val tempSource = File(context.cacheDir, "tag_src_${track.id}_${System.nanoTime()}.tmp")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempSource.outputStream().use { out -> input.copyTo(out) }
            } ?: return TagUpdateResult(false, "Cannot read file for tag update")

            val (audioOffset, preservedFrames) = parseExistingId3(
                file = tempSource,
                preserveApic = (coverBytes == null || coverBytes.isEmpty())
            )

            if (!tempSource.exists() || tempSource.length() <= audioOffset) {
                return TagUpdateResult(false, "Audio file content is invalid or empty")
            }

            val framesOut = ByteArrayOutputStream()
            writeTextFrame(framesOut, "TIT2", track.title)
            writeTextFrame(framesOut, "TPE1", track.artist)
            if (track.albumArtist.isNotBlank()) writeTextFrame(framesOut, "TPE2", track.albumArtist)
            if (track.composer.isNotBlank()) writeTextFrame(framesOut, "TCOM", track.composer)
            writeTextFrame(framesOut, "TALB", track.album)
            if (track.year > 0) writeTextFrame(framesOut, "TYER", track.year.toString())
            if (track.genre.isNotBlank()) writeTextFrame(framesOut, "TCON", track.genre)
            if (track.bpm > 0) writeTextFrame(framesOut, "TBPM", track.bpm.toString())
            if (track.trackNumber > 0) writeTextFrame(framesOut, "TRCK", track.trackNumber.toString())
            if (coverBytes != null && coverBytes.isNotEmpty()) {
                writeApicFrame(framesOut, coverBytes)
            }
            for (rawFrame in preservedFrames) {
                framesOut.write(rawFrame)
            }

            val framesBytes = framesOut.toByteArray()
            val tagHeader = buildId3v23Header(framesBytes.size)
            val audioBytesCount = tempSource.length() - audioOffset
            val newTotalSize = tagHeader.size.toLong() + framesBytes.size.toLong() + audioBytesCount

            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(tagHeader)
                out.write(framesBytes)
                RandomAccessFile(tempSource, "r").use { raf ->
                    raf.seek(audioOffset)
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = raf.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                }
                out.flush()
            } ?: return TagUpdateResult(false, "File is not writable via SAF")

            TagUpdateResult(
                success = true,
                message = "Tags written directly to ${track.title}",
                updatedFileSizeBytes = newTotalSize
            )
        } catch (e: Exception) {
            TagUpdateResult(false, e.localizedMessage ?: "Failed to write tags")
        } finally {
            runCatching { tempSource.delete() }
        }
    }

    private fun detectExtension(decodedUri: String, mime: String): String {
        val byExt = decodedUri.substringAfterLast('.', "").substringBefore('?').trim()
        if (byExt in jaudiotaggerExtensions) return byExt
        return when {
            mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac") -> "m4a"
            mime.contains("flac") -> "flac"
            mime.contains("ogg") -> "ogg"
            mime.contains("wav") -> "wav"
            else -> ""
        }
    }

    private fun writeWithJaudiotagger(
        context: Context,
        uri: Uri,
        ext: String,
        track: TrackEntity,
        coverBytes: ByteArray?
    ): TagUpdateResult {
        val tempFile = File(context.cacheDir, "tag_edit_${track.id}_${System.nanoTime()}.$ext")
        val artTemp = File(context.cacheDir, "tag_art_${track.id}_${System.nanoTime()}.jpg")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { out -> input.copyTo(out) }
            } ?: return TagUpdateResult(false, "Source file is unreadable")

            TagOptionSingleton.getInstance().isAndroid = true
            val audioFile = AudioFileIO.read(tempFile)
            val tag = audioFile.tagOrCreateAndSetDefault
            tag.setField(FieldKey.TITLE, track.title)
            tag.setField(FieldKey.ARTIST, track.artist)
            if (track.albumArtist.isNotBlank()) tag.setField(FieldKey.ALBUM_ARTIST, track.albumArtist)
            if (track.composer.isNotBlank()) tag.setField(FieldKey.COMPOSER, track.composer)
            tag.setField(FieldKey.ALBUM, track.album)
            if (track.year > 0) tag.setField(FieldKey.YEAR, track.year.toString())
            if (track.genre.isNotBlank()) tag.setField(FieldKey.GENRE, track.genre)
            if (track.bpm > 0) tag.setField(FieldKey.BPM, track.bpm.toString())
            if (track.trackNumber > 0) tag.setField(FieldKey.TRACK, track.trackNumber.toString())
            if (coverBytes != null && coverBytes.isNotEmpty()) {
                artTemp.writeBytes(coverBytes)
                val artwork = ArtworkFactory.createArtworkFromFile(artTemp)
                tag.deleteArtworkField()
                tag.setField(artwork)
            }
            audioFile.commit()

            val newSize = tempFile.length()
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                tempFile.inputStream().use { it.copyTo(out, 64 * 1024) }
                out.flush()
            } ?: return TagUpdateResult(false, "File is read-only")

            TagUpdateResult(
                success = true,
                message = "Tags written to ${track.title} (.${ext.uppercase()})",
                updatedFileSizeBytes = newSize
            )
        } catch (e: Exception) {
            android.util.Log.w("DirectTagWriter", "writeWithJaudiotagger failed for $uri (.$ext)", e)
            TagUpdateResult(false, e.localizedMessage ?: "Failed to write tags")
        } finally {
            runCatching { tempFile.delete() }
            runCatching { artTemp.delete() }
        }
    }

    /**
     * Parses existing ID3v2 header to find exact start of MP3 audio frames
     * and collects untouched ID3v2.3/v2.4 frames so embedded art, lyrics, etc. are not lost.
     */
    internal fun parseExistingId3(file: File, preserveApic: Boolean): Pair<Long, List<ByteArray>> {
        val preserved = mutableListOf<ByteArray>()
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 10L) return 0L to preserved
            val header = ByteArray(10)
            raf.readFully(header)
            if (header[0] != 'I'.code.toByte() ||
                header[1] != 'D'.code.toByte() ||
                header[2] != '3'.code.toByte()
            ) {
                return 0L to preserved
            }

            val version = header[3].toInt() and 0xFF
            val flags = header[5].toInt() and 0xFF
            val tagBodySize = TagMetadataReader.decodeSynchsafeInt(header, 6)
            val footerSize = if (version == 4 && (flags and 0x10) != 0) 10L else 0L
            val audioStart = (10L + tagBodySize + footerSize).coerceAtMost(raf.length())

            // Only attempt frame preservation on clean (non-unsynchronized) ID3v2.3 / ID3v2.4 tags
            if (version in 3..4 && (flags and 0x80) == 0 && tagBodySize <= 16 * 1024 * 1024) {
                var pos = 0
                if ((flags and 0x40) != 0 && tagBodySize >= 4) {
                    val extBuf = ByteArray(4)
                    raf.readFully(extBuf)
                    val extSize = if (version == 4) {
                        TagMetadataReader.decodeSynchsafeInt(extBuf, 0)
                    } else {
                        TagMetadataReader.decodeBigEndianInt(extBuf, 0)
                    }
                    val skip = if (version == 4) (extSize - 4).coerceAtLeast(0) else extSize.coerceAtLeast(0)
                    if (4 + skip <= tagBodySize) {
                        raf.seek(10L + 4L + skip)
                        pos += 4 + skip
                    } else {
                        pos = tagBodySize
                    }
                }

                while (pos + 10 <= tagBodySize) {
                    val fh = ByteArray(10)
                    raf.readFully(fh)
                    val frameId = String(fh, 0, 4, Charsets.ISO_8859_1)
                    if (frameId.all { it == '\u0000' } || !frameId.all { it in 'A'..'Z' || it in '0'..'9' }) break

                    val frameSize = if (version == 4) {
                        TagMetadataReader.decodeSynchsafeInt(fh, 4)
                    } else {
                        TagMetadataReader.decodeBigEndianInt(fh, 4)
                    }
                    if (frameSize <= 0 || pos + 10 + frameSize > tagBodySize) break

                    val shouldSkip = frameId in overwrittenTextFrameIds || (frameId == "APIC" && !preserveApic)
                    val hasV24Flags = version == 4 && (fh[8].toInt() != 0 || fh[9].toInt() != 0)
                    if (shouldSkip || hasV24Flags) {
                        raf.seek(raf.filePointer + frameSize)
                    } else {
                        val rawPayload = ByteArray(frameSize)
                        raf.readFully(rawPayload)
                        val payload = if (version == 4 && rawPayload.isNotEmpty() && rawPayload[0] == 3.toByte() &&
                            (frameId.startsWith("T") || frameId == "USLT")
                        ) {
                            val utf8Text = String(rawPayload, 1, rawPayload.size - 1, Charsets.UTF_8)
                            val utf16Bytes = utf8Text.toByteArray(Charsets.UTF_16)
                            ByteArray(1 + utf16Bytes.size).apply {
                                this[0] = 1
                                System.arraycopy(utf16Bytes, 0, this, 1, utf16Bytes.size)
                            }
                        } else {
                            rawPayload
                        }
                        val outSize = payload.size
                        val v23Frame = ByteArray(10 + outSize)
                        System.arraycopy(fh, 0, v23Frame, 0, 4)
                        v23Frame[4] = ((outSize ushr 24) and 0xFF).toByte()
                        v23Frame[5] = ((outSize ushr 16) and 0xFF).toByte()
                        v23Frame[6] = ((outSize ushr 8) and 0xFF).toByte()
                        v23Frame[7] = (outSize and 0xFF).toByte()
                        v23Frame[8] = 0
                        v23Frame[9] = 0
                        System.arraycopy(payload, 0, v23Frame, 10, outSize)
                        preserved.add(v23Frame)
                    }
                    pos += 10 + frameSize
                }
            }
            return audioStart to preserved
        }
    }

    private fun buildId3v23Header(bodySize: Int): ByteArray {
        val b = ByteArray(10)
        b[0] = 'I'.code.toByte()
        b[1] = 'D'.code.toByte()
        b[2] = '3'.code.toByte()
        b[3] = 3
        b[4] = 0
        b[5] = 0
        b[6] = ((bodySize shr 21) and 0x7F).toByte()
        b[7] = ((bodySize shr 14) and 0x7F).toByte()
        b[8] = ((bodySize shr 7) and 0x7F).toByte()
        b[9] = (bodySize and 0x7F).toByte()
        return b
    }

    private fun writeTextFrame(out: ByteArrayOutputStream, frameId: String, value: String) {
        val textBytes = value.toByteArray(Charsets.UTF_16)
        val frameSize = 1 + textBytes.size
        out.write(frameId.toByteArray(Charsets.ISO_8859_1))
        out.write((frameSize ushr 24) and 0xFF)
        out.write((frameSize ushr 16) and 0xFF)
        out.write((frameSize ushr 8) and 0xFF)
        out.write(frameSize and 0xFF)
        out.write(0)
        out.write(0)
        out.write(1)
        out.write(textBytes)
    }

    private fun writeApicFrame(out: ByteArrayOutputStream, imageBytes: ByteArray) {
        val mime = "image/jpeg".toByteArray(Charsets.ISO_8859_1)
        val frameSize = 1 + mime.size + 1 + 1 + 1 + imageBytes.size
        out.write("APIC".toByteArray(Charsets.ISO_8859_1))
        out.write((frameSize ushr 24) and 0xFF)
        out.write((frameSize ushr 16) and 0xFF)
        out.write((frameSize ushr 8) and 0xFF)
        out.write(frameSize and 0xFF)
        out.write(0)
        out.write(0)
        out.write(0)
        out.write(mime)
        out.write(0)
        out.write(3)
        out.write(0)
        out.write(imageBytes)
    }
}
