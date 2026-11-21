package com.lycoslane.puremusic.core.local

import com.lycoslane.puremusic.core.database.TrackEntity
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/**
 * Writes updated metadata fields directly back into the audio file's ID3v2.3 tag
 * so metadata fixes persist on disk across devices and players.
 */
object DirectTagWriter {

    data class TagUpdateResult(
        val success: Boolean,
        val message: String
    )

    fun writeTagsToFile(track: TrackEntity, coverBytes: ByteArray? = null): TagUpdateResult {
        val file = File(track.filePath)
        if (!file.exists() || !file.canWrite()) {
            return TagUpdateResult(false, "File is not writable: ${file.name}")
        }
        if (!file.extension.equals("mp3", ignoreCase = true)) {
            return TagUpdateResult(false, "Direct tag writing currently supports MP3 (ID3v2.3); saved to library index.")
        }

        return runCatching {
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

            val framesBytes = framesOut.toByteArray()
            val tagHeader = buildId3v23Header(framesBytes.size)

            val audioOffset = findAudioStartOffset(file)
            val tempFile = File(file.parentFile, ".${file.name}.tmp")
            tempFile.outputStream().use { out ->
                out.write(tagHeader)
                out.write(framesBytes)
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(audioOffset)
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = raf.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                }
            }

            if (!tempFile.renameTo(file)) {
                tempFile.copyTo(file, overwrite = true)
                tempFile.delete()
            }
            TagUpdateResult(true, "Tags written directly to ${file.name}")
        }.getOrElse { e ->
            TagUpdateResult(false, e.localizedMessage ?: "Failed to write tags")
        }
    }

    private fun findAudioStartOffset(file: File): Long {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(10)
            if (raf.read(header) == 10 &&
                header[0] == 'I'.code.toByte() &&
                header[1] == 'D'.code.toByte() &&
                header[2] == '3'.code.toByte()
            ) {
                val size = ((header[6].toInt() and 0x7F) shl 21) or
                    ((header[7].toInt() and 0x7F) shl 14) or
                    ((header[8].toInt() and 0x7F) shl 7) or
                    (header[9].toInt() and 0x7F)
                return 10L + size
            }
        }
        return 0L
    }

    private fun buildId3v23Header(bodySize: Int): ByteArray {
        val b = ByteArray(10)
        b[0] = 'I'.code.toByte()
        b[1] = 'D'.code.toByte()
        b[2] = '3'.code.toByte()
        b[3] = 3 // v2.3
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
        out.write(0) // flags
        out.write(0)
        out.write(1) // UTF-16 with BOM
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
        out.write(0) // ISO-8859-1
        out.write(mime)
        out.write(0) // null terminator
        out.write(3) // Front cover
        out.write(0) // empty description
        out.write(imageBytes)
    }
}
