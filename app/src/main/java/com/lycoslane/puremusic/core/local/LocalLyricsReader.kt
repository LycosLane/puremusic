package com.lycoslane.puremusic.core.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.lyrics.LrcParser
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset

data class LocalLyricsResult(
    val syncedLrc: String = "",
    val plainText: String = "",
    val source: String
)

/**
 * Strictly offline local lyrics reader:
 * 1. Existing sibling .lrc sidecar file (local path or SAF tree)
 * 2. Embedded MP3 ID3v2 USLT lyrics frame
 */
object LocalLyricsReader {

    private const val MAX_LRC_BYTES = 512 * 1024
    private const val MAX_ID3_HEADER_BYTES = 8 * 1024 * 1024

    fun readOfflineLyrics(
        context: Context,
        track: TrackEntity,
        treeUris: Set<String> = emptySet()
    ): LocalLyricsResult? {
        readSiblingLrcFile(context, track, treeUris)?.let { rawLrc ->
            val parsed = LrcParser.parseLrc(rawLrc)
            return if (parsed.isNotEmpty()) {
                LocalLyricsResult(
                    syncedLrc = rawLrc.trim(),
                    plainText = LrcParser.stripTimestampsToPlainText(rawLrc),
                    source = "sidecar"
                )
            } else {
                LocalLyricsResult(
                    syncedLrc = "",
                    plainText = rawLrc.trim(),
                    source = "sidecar"
                )
            }
        }

        readEmbeddedUsltLyrics(context, track)?.let { embeddedText ->
            val parsed = LrcParser.parseLrc(embeddedText)
            return if (parsed.isNotEmpty()) {
                LocalLyricsResult(
                    syncedLrc = embeddedText.trim(),
                    plainText = LrcParser.stripTimestampsToPlainText(embeddedText),
                    source = "embedded"
                )
            } else {
                LocalLyricsResult(
                    syncedLrc = "",
                    plainText = embeddedText.trim(),
                    source = "embedded"
                )
            }
        }

        return null
    }

    private fun readSiblingLrcFile(
        context: Context,
        track: TrackEntity,
        treeUris: Set<String>
    ): String? {
        // Direct filesystem path fallback when not content://
        if (!track.filePath.startsWith("content://")) {
            val basePath = track.filePath.substringBeforeLast('.')
            if (basePath.isNotBlank()) {
                val sidecar = File("$basePath.lrc")
                if (sidecar.isFile && sidecar.length() in 1L..MAX_LRC_BYTES.toLong()) {
                    return runCatching { sidecar.readText(Charsets.UTF_8) }.getOrNull()
                        ?.takeIf { it.isNotBlank() }
                }
            }
        }

        if (treeUris.isEmpty() || track.folderPath.isBlank()) return null
        val uriStr = track.contentUri ?: track.filePath
        val resolver = context.contentResolver
        val audioDisplayName = resolveAudioDisplayName(context, Uri.parse(uriStr), track)
        val expectedLrcName = audioDisplayName.substringBeforeLast('.').ifBlank { return null } + ".lrc"

        val folderNode = SafFileManager.findFolder(context, treeUris, track.folderPath) ?: return null
        val folderDocId = DocumentsContract.getDocumentId(folderNode.docUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderNode.treeUri, folderDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE
        )
        return runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    if (name.equals(expectedLrcName, ignoreCase = true)) {
                        val size = if (!cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                        if (size > MAX_LRC_BYTES) return null
                        val childId = cursor.getString(idCol) ?: continue
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(folderNode.treeUri, childId)
                        resolver.openInputStream(childUri)?.use { input ->
                            val bytes = readBounded(input, MAX_LRC_BYTES) ?: return null
                            return String(bytes, Charsets.UTF_8).takeIf { it.isNotBlank() }
                        }
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun resolveAudioDisplayName(context: Context, uri: Uri, track: TrackEntity): String {
        if (uri.scheme == "content") {
            val queried = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            if (!queried.isNullOrBlank()) return queried
        }
        return Uri.decode(track.filePath).substringAfterLast('/').substringAfterLast(':')
    }

    private fun readEmbeddedUsltLyrics(context: Context, track: TrackEntity): String? {
        val uriStr = track.contentUri ?: track.filePath
        val decoded = Uri.decode(uriStr).lowercase()
        if (!decoded.endsWith(".mp3")) return null
        val uri = Uri.parse(uriStr)
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(10)
                if (readFully(input, header, 10) < 10) return null
                if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
                    return null
                }
                val version = header[3].toInt() and 0xFF
                val flags = header[5].toInt() and 0xFF
                val tagSize = syncsafeToInt(header, 6)
                if (tagSize <= 0 || tagSize > MAX_ID3_HEADER_BYTES) return null
                val payload = ByteArray(tagSize)
                val read = readFully(input, payload, tagSize)
                if (read <= 10) return null
                extractUsltFromId3Payload(payload, read, version, flags)
            }
        }.onFailure {
            android.util.Log.w("LocalLyricsReader", "Failed to read USLT from $uri", it)
        }.getOrNull()
    }

    private fun extractUsltFromId3Payload(data: ByteArray, length: Int, version: Int, flags: Int): String? {
        var pos = 0
        if (version in 3..4 && (flags and 0x40) != 0 && length >= 4) {
            val extSize = if (version == 4) syncsafeToInt(data, 0) else bigEndianToInt(data, 0)
            val skip = if (version == 4) extSize.coerceAtLeast(4) else (4 + extSize).coerceAtLeast(4)
            pos = skip.coerceAtMost(length)
        }
        if (version == 2) {
            while (pos + 6 <= length) {
                val f0 = data[pos].toInt() and 0xFF
                if (f0 == 0) break
                val id = String(data, pos, 3, Charsets.ISO_8859_1)
                val size = ((data[pos + 3].toInt() and 0xFF) shl 16) or
                    ((data[pos + 4].toInt() and 0xFF) shl 8) or
                    (data[pos + 5].toInt() and 0xFF)
                pos += 6
                if (size <= 0 || pos + size > length) break
                if (id == "ULT") {
                    return decodeUsltBody(data, pos, size)?.takeIf { it.isNotBlank() }
                }
                pos += size
            }
            return null
        }

        while (pos + 10 <= length) {
            val f0 = data[pos].toInt() and 0xFF
            if (f0 == 0) break
            val id = String(data, pos, 4, Charsets.ISO_8859_1)
            val size = if (version >= 4) {
                syncsafeToInt(data, pos + 4)
            } else {
                bigEndianToInt(data, pos + 4)
            }
            pos += 10
            if (size <= 0 || pos + size > length) break
            if (id == "USLT") {
                return decodeUsltBody(data, pos, size)?.takeIf { it.isNotBlank() }
            }
            pos += size
        }
        return null
    }

    private fun decodeUsltBody(data: ByteArray, offset: Int, size: Int): String? {
        // USLT payload: [1B encoding][3B language][descriptor\0...][lyrics text]
        if (size <= 5) return null
        val encoding = data[offset].toInt() and 0xFF
        val contentStart = offset + 4
        val end = offset + size
        val isUtf16 = encoding == 1 || encoding == 2
        var idx = contentStart
        if (isUtf16) {
            while (idx + 1 < end) {
                if (data[idx] == 0.toByte() && data[idx + 1] == 0.toByte()) {
                    idx += 2
                    break
                }
                idx += 2
            }
        } else {
            while (idx < end) {
                if (data[idx] == 0.toByte()) {
                    idx += 1
                    break
                }
                idx++
            }
        }
        if (idx >= end) return null
        val charset: Charset = when (encoding) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(data, idx, end - idx, charset).trim('\u0000', ' ', '\r', '\n')
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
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

    private fun readFully(input: InputStream, dst: ByteArray, target: Int): Int {
        var total = 0
        while (total < target) {
            val r = input.read(dst, total, target - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun syncsafeToInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0x7F) shl 21) or
            ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or
            (b[off + 3].toInt() and 0x7F)

    private fun bigEndianToInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)
}
