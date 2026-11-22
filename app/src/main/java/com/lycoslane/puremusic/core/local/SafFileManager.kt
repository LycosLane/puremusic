package com.lycoslane.puremusic.core.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

data class SafFolderNode(
    val treeUri: Uri,
    val docUri: Uri,
    val folderPath: String
)

/**
 * SAF file & folder operations (create folder, rename, copy, move) within user-selected trees.
 */
object SafFileManager {

    fun listAllFolders(context: Context, treeUris: Set<String>): List<SafFolderNode> {
        val resolver = context.contentResolver
        val result = mutableListOf<SafFolderNode>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        for (treeStr in treeUris) {
            val treeUri = Uri.parse(treeStr)
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: continue
            val rootName = rootDocId.substringAfterLast(':').ifBlank { "Music" }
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
                }
            }
        }
        return result.sortedBy { it.folderPath.lowercase() }
    }

    fun findFolder(context: Context, treeUris: Set<String>, folderPath: String): SafFolderNode? {
        val normalized = folderPath.trim('/')
        return listAllFolders(context, treeUris).firstOrNull {
            it.folderPath.trim('/').equals(normalized, ignoreCase = true)
        }
    }

    fun createFolder(context: Context, parentDocUri: Uri, folderName: String): Uri? {
        val clean = folderName.trim()
        if (clean.isEmpty()) return null
        return runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                clean
            )
        }.getOrNull()
    }

    fun renameDocument(context: Context, docUri: Uri, newName: String): Uri? {
        val clean = newName.trim()
        if (clean.isEmpty()) return null
        return runCatching {
            DocumentsContract.renameDocument(context.contentResolver, docUri, clean)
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
        return runCatching {
            val destUri = DocumentsContract.createDocument(resolver, targetParentDocUri, mimeType, displayName)
                ?: return null
            resolver.openInputStream(sourceUri)?.use { input ->
                resolver.openOutputStream(destUri, "wt")?.use { output ->
                    input.copyTo(output, 64 * 1024)
                }
            }
            destUri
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
            }.getOrNull()
            if (moved != null) return moved
        }
        val copied = copyFile(context, sourceUri, displayName, mimeType, targetParentDocUri) ?: return null
        runCatching { DocumentsContract.deleteDocument(resolver, sourceUri) }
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
                    if (childMime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        copyOrMoveFolder(context, treeUri, childUri, sourceFolderUri, childName, newTargetFolder, isMove)
                    } else {
                        if (isMove) {
                            moveFile(context, childUri, sourceFolderUri, childName, childMime, newTargetFolder)
                        } else {
                            copyFile(context, childUri, childName, childMime, newTargetFolder)
                        }
                    }
                }
            }
        }
        if (isMove) {
            runCatching { DocumentsContract.deleteDocument(resolver, sourceFolderUri) }
        }
        return true
    }
}
