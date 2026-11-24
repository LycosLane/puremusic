package com.lycoslane.puremusic.core.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log

data class SafAudioFile(
    val uri: Uri,
    val displayName: String,
    val folderPath: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

/**
 * High-speed SAF directory scanner using bulk ContentResolver cursor queries
 * (DocumentsContract.buildChildDocumentsUriUsingTree) instead of slow DocumentFile wrappers.
 * Only scans folders explicitly selected by the user.
 */
object HighSpeedMusicScanner {

    private const val TAG = "HighSpeedMusicScanner"

    val supportedExtensions = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav")

    data class ScanResult(
        val files: List<SafAudioFile>,
        val hadQueryError: Boolean
    )

    fun scanTreeUri(
        context: Context,
        treeUri: Uri,
        rootDisplayName: String? = null
    ): List<SafAudioFile> = scanTreeUriDetailed(context, treeUri, rootDisplayName).files

    fun scanTreeUriDetailed(
        context: Context,
        treeUri: Uri,
        rootDisplayName: String? = null
    ): ScanResult {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
            .onFailure { Log.w(TAG, "Failed to read tree document ID for $treeUri", it) }
            .getOrNull()
            ?: return ScanResult(emptyList(), hadQueryError = true)
        val rootName = rootDisplayName?.takeIf { it.isNotBlank() }
            ?: rootDocId.substringAfterLast(':').ifBlank { "Music" }
        val results = ArrayList<SafAudioFile>(256)
        val queue = ArrayDeque<Pair<String, String>>()
        queue.add(rootDocId to rootName)
        var hadError = false

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        val resolver = context.contentResolver
        while (queue.isNotEmpty()) {
            val (docId, currentFolderPath) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                    val modCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val childId = cursor.getString(idCol) ?: continue
                        val name = cursor.getString(nameCol) ?: continue
                        val mime = cursor.getString(mimeCol) ?: ""

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            queue.add(childId to "$currentFolderPath/$name")
                        } else {
                            val ext = name.substringAfterLast('.', "").lowercase()
                            if (ext in supportedExtensions) {
                                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                                val size = if (!cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                                val mod = if (!cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                                results.add(
                                    SafAudioFile(
                                        uri = docUri,
                                        displayName = name,
                                        folderPath = currentFolderPath,
                                        sizeBytes = size,
                                        lastModifiedMs = mod
                                    )
                                )
                            }
                        }
                    }
                }
            }.onFailure {
                hadError = true
                Log.w(TAG, "Failed to query SAF children for $childrenUri", it)
            }
        }
        return ScanResult(results, hadQueryError = hadError)
    }
}
