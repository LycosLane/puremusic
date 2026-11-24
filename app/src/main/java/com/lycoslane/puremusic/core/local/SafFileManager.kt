package com.lycoslane.puremusic.core.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log

data class SafFolderNode(
    val treeUri: Uri,
    val docUri: Uri,
    val folderPath: String
)

/**
 * SAF file & folder operations (create folder, rename, copy, move) within user-selected trees.
 */
object SafFileManager {

    private const val TAG = "SafFileManager"

    fun resolveRootNames(treeUris: Collection<String>): Map<String, String> {
        val result = LinkedHashMap<String, String>(treeUris.size)
        val used = HashSet<String>()
        for (treeStr in treeUris) {
            val treeUri = Uri.parse(treeStr)
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .onFailure { Log.w(TAG, "Failed to resolve tree doc ID for $treeStr", it) }
                .getOrNull()
            val base = rootDocId?.substringAfterLast(':')?.ifBlank { "Music" } ?: "Music"
            val storageVolume = rootDocId?.substringBefore(':', "")?.takeIf { it.isNotBlank() && it != base }
            var candidate = base
            if (!used.add(candidate.lowercase())) {
                candidate = if (storageVolume != null) "$base ($storageVolume)" else "$base (2)"
                var idx = 2
                while (!used.add(candidate.lowercase())) {
                    idx++
                    candidate = "$base ($idx)"
                }
            }
            result[treeStr] = candidate
        }
        return result
    }

    fun listAllFolders(context: Context, treeUris: Set<String>): List<SafFolderNode> {
        val resolver = context.contentResolver
        val result = mutableListOf<SafFolderNode>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val rootNames = resolveRootNames(treeUris)

        for (treeStr in treeUris) {
            val treeUri = Uri.parse(treeStr)
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .onFailure { Log.w(TAG, "Failed to get tree doc ID for $treeStr", it) }
                .getOrNull() ?: continue
            val rootName = rootNames[treeStr] ?: rootDocId.substringAfterLast(':').ifBlank { "Music" }
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val queue = ArrayDeque<SafFolderNode>()
            val rootNode = SafFolderNode(treeUri, rootDocUri, rootName)
            queue.add(rootNode)
            result.add(rootNode)

            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val curDocId = DocumentsContract.getDocumentId(current.docUri)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, curDocId)
                runCatching {
                    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        while (cursor.moveToNext()) {
                            if (cursor.getString(mimeCol) == DocumentsContract.Document.MIME_TYPE_DIR) {
                                val childId = cursor.getString(idCol) ?: continue
                                val childName = cursor.getString(nameCol) ?: continue
                                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                                val node = SafFolderNode(treeUri, childUri, "${current.folderPath}/$childName")
                                result.add(node)
                                queue.add(node)
                            }
                        }
                    }
                }.onFailure {
                    Log.w(TAG, "Failed to list child folders for $childrenUri", it)
                }
            }
        }
        return result.sortedBy { it.folderPath.lowercase() }
    }

    fun findFolder(
        context: Context,
        treeUris: Set<String>,
        folderPath: String,
        cachedFolders: List<SafFolderNode>? = null
    ): SafFolderNode? {
        val normalized = folderPath.trim('/')
        val folders = cachedFolders ?: listAllFolders(context, treeUris)
        return folders.firstOrNull {
            it.folderPath.trim('/').equals(normalized, ignoreCase = true)
        }
    }

    fun queryDisplayName(context: Context, docUri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.onFailure {
            Log.w(TAG, "Failed to query display name for $docUri", it)
        }.getOrNull()
    }

    fun sanitizeFileName(name: String): String =
        name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "track" }

    fun createFolder(context: Context, parentDocUri: Uri, folderName: String): Uri? {
        val clean = sanitizeFileName(folderName)
        if (clean.isEmpty()) return null
        return runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                clean
            )
        }.onFailure {
            Log.w(TAG, "Failed to create folder '$clean' under $parentDocUri", it)
        }.getOrNull()
    }

    fun renameDocument(context: Context, docUri: Uri, newName: String): Uri? {
        val clean = newName.trim()
        if (clean.isEmpty()) return null
        return runCatching {
            DocumentsContract.renameDocument(context.contentResolver, docUri, clean)
        }.onFailure {
            Log.w(TAG, "Failed to rename $docUri to '$clean'", it)
        }.getOrNull()
    }

    fun copyFile(
        context: Context,
        sourceUri: Uri,
        displayName: String,
        mimeType: String,
        targetParentDocUri: Uri
    ): Uri? {
        val resolver = context.contentResolver
        var destUri: Uri? = null
        return runCatching {
            val created = DocumentsContract.createDocument(resolver, targetParentDocUri, mimeType, displayName)
                ?: return null
            destUri = created
            var copied = false
            resolver.openInputStream(sourceUri)?.use { input ->
                resolver.openOutputStream(created, "wt")?.use { output ->
                    input.copyTo(output, 64 * 1024)
                    output.flush()
                    copied = true
                }
            }
            if (!copied) {
                Log.w(TAG, "Stream open/copy failed from $sourceUri to $created; deleting empty target")
                runCatching { DocumentsContract.deleteDocument(resolver, created) }
                return null
            }
            created
        }.onFailure { err ->
            Log.w(TAG, "copyFile failed from $sourceUri to $targetParentDocUri", err)
            destUri?.let { created -> runCatching { DocumentsContract.deleteDocument(resolver, created) } }
        }.getOrNull()
    }

    fun moveFile(
        context: Context,
        sourceUri: Uri,
        sourceParentDocUri: Uri?,
        displayName: String,
        mimeType: String,
        targetParentDocUri: Uri
    ): Uri? {
        val resolver = context.contentResolver
        if (sourceParentDocUri != null) {
            val moved = runCatching {
                DocumentsContract.moveDocument(resolver, sourceUri, sourceParentDocUri, targetParentDocUri)
            }.onFailure {
                Log.w(TAG, "DocumentsContract.moveDocument failed for $sourceUri, falling back to copy+delete", it)
            }.getOrNull()
            if (moved != null) return moved
        }
        val copied = copyFile(context, sourceUri, displayName, mimeType, targetParentDocUri) ?: return null
        val deleted = runCatching { DocumentsContract.deleteDocument(resolver, sourceUri) }
            .onFailure { Log.w(TAG, "Failed to delete source after move copy: $sourceUri", it) }
            .getOrDefault(false)
        if (!deleted) {
            Log.w(TAG, "Source $sourceUri could not be deleted after copy to $copied")
        }
        return copied
    }

    fun copyOrMoveFolder(
        context: Context,
        treeUri: Uri,
        sourceFolderUri: Uri,
        sourceParentUri: Uri?,
        folderName: String,
        targetParentUri: Uri,
        isMove: Boolean
    ): Boolean {
        val resolver = context.contentResolver
        if (isMove && sourceParentUri != null) {
            val moved = runCatching {
                DocumentsContract.moveDocument(resolver, sourceFolderUri, sourceParentUri, targetParentUri)
            }.onFailure {
                Log.w(TAG, "Folder moveDocument failed for $sourceFolderUri, falling back to recursive copy", it)
            }.getOrNull()
            if (moved != null) return true
        }

        val newTargetFolder = createFolder(context, targetParentUri, folderName) ?: return false
        val srcDocId = DocumentsContract.getDocumentId(sourceFolderUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, srcDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        var allChildrenOk = true
        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(idCol) ?: continue
                    val childName = cursor.getString(nameCol) ?: continue
                    val childMime = cursor.getString(mimeCol) ?: "application/octet-stream"
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    val ok = if (childMime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        copyOrMoveFolder(context, treeUri, childUri, sourceFolderUri, childName, newTargetFolder, isMove)
                    } else {
                        if (isMove) {
                            moveFile(context, childUri, sourceFolderUri, childName, childMime, newTargetFolder) != null
                        } else {
                            copyFile(context, childUri, childName, childMime, newTargetFolder) != null
                        }
                    }
                    if (!ok) allChildrenOk = false
                }
            } ?: run {
                allChildrenOk = false
            }
        }.onFailure {
            allChildrenOk = false
            Log.w(TAG, "Failed to enumerate folder $childrenUri during copy/move", it)
        }
        if (isMove && allChildrenOk) {
            runCatching { DocumentsContract.deleteDocument(resolver, sourceFolderUri) }
                .onFailure { Log.w(TAG, "Failed to delete source folder $sourceFolderUri", it) }
        }
        return allChildrenOk
    }
}
