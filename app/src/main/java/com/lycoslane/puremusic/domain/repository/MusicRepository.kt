package com.lycoslane.puremusic.domain.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.lycoslane.puremusic.core.database.PureMusicDao
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.database.TrackLyricsEntity
import com.lycoslane.puremusic.core.local.DirectTagWriter
import com.lycoslane.puremusic.core.local.HighSpeedMusicScanner
import com.lycoslane.puremusic.core.local.LocalLyricsReader
import com.lycoslane.puremusic.core.local.TagMetadataReader
import com.lycoslane.puremusic.core.lyrics.LrcParser
import com.lycoslane.puremusic.core.network.LrclibClient
import com.lycoslane.puremusic.core.network.OnlineMetadataClient
import com.lycoslane.puremusic.core.network.OnlineTrackCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class MusicRepository(
    private val context: Context,
    val dao: PureMusicDao,
    private val onlineClient: OnlineMetadataClient = OnlineMetadataClient(),
    private val lrclibClient: LrclibClient = LrclibClient()
) {
    fun observeAllTracks(): Flow<List<TrackEntity>> = dao.observeAllTracks()

    fun observeRecentlyAdded(limit: Int = 50): Flow<List<TrackEntity>> = dao.observeRecentlyAdded(limit)

    fun observeMostPlayedLast12Months(limit: Int = 50): Flow<List<TrackEntity>> {
        val twelveMonthsAgo = System.currentTimeMillis() - (365L * 86_400_000L)
        return dao.observeMostPlayedSince(twelveMonthsAgo, limit)
    }

    fun observePlaylists() = dao.observePlaylists()

    fun observePlaylistsWithCount() = dao.observePlaylistsWithCount()

    suspend fun getTracksForPlaylist(playlistId: Long): List<TrackEntity> = withContext(Dispatchers.IO) {
        dao.getTracksForPlaylist(playlistId)
    }

    suspend fun getTracksPlayedToday(): List<TrackEntity> = withContext(Dispatchers.IO) {
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        dao.getTracksPlayedSince(cal.timeInMillis)
    }

    suspend fun getLastPlayedTracks(limit: Int): List<TrackEntity> = withContext(Dispatchers.IO) {
        dao.getLastPlayedTracks(limit).reversed()
    }

    suspend fun saveQueueAsPlaylist(name: String, tracks: List<TrackEntity>): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifBlank { "Saved Queue" }
        val playlistId = dao.insertPlaylist(
            com.lycoslane.puremusic.core.database.PlaylistEntity(
                name = cleanName,
                isSmart = false,
                createdAtMs = System.currentTimeMillis()
            )
        )
        val refs = tracks.mapIndexed { idx, track ->
            com.lycoslane.puremusic.core.database.PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = track.id,
                position = idx
            )
        }
        dao.insertPlaylistTracks(refs)
        playlistId
    }

    suspend fun overwritePlaylist(playlistId: Long, tracks: List<TrackEntity>) = withContext(Dispatchers.IO) {
        val refs = tracks.mapIndexed { idx, track ->
            com.lycoslane.puremusic.core.database.PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = track.id,
                position = idx
            )
        }
        dao.replacePlaylistTracks(playlistId, refs)
    }

    suspend fun appendTracksToPlaylist(playlistId: Long, tracks: List<TrackEntity>): Int = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext 0
        val existing = dao.getTracksForPlaylist(playlistId)
        val existingIds = existing.mapTo(HashSet()) { it.id }
        val toAdd = tracks.filter { existingIds.add(it.id) }
        if (toAdd.isEmpty()) return@withContext 0
        val combined = existing + toAdd
        val refs = combined.mapIndexed { idx, track ->
            com.lycoslane.puremusic.core.database.PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = track.id,
                position = idx
            )
        }
        dao.replacePlaylistTracks(playlistId, refs)
        toAdd.size
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        dao.deletePlaylistById(playlistId)
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isNotBlank()) {
            dao.renamePlaylist(playlistId, clean)
        }
    }

    suspend fun scanDirectories(rootTreeUris: Set<String>): Int = withContext(Dispatchers.IO) {
        if (rootTreeUris.isEmpty()) return@withContext 0

        val existingByPath = dao.getAllTracksOnce().associateBy { it.filePath }
        val rootNames = com.lycoslane.puremusic.core.local.SafFileManager.resolveRootNames(rootTreeUris)
        var hadAnyQueryError = false
        val discovered = rootTreeUris.flatMap { uriStr ->
            val res = HighSpeedMusicScanner.scanTreeUriDetailed(context, Uri.parse(uriStr), rootNames[uriStr])
            if (res.hadQueryError) hadAnyQueryError = true
            res.files
        }
        val discoveredPaths = HashSet<String>(discovered.size)

        val toInsert = ArrayList<TrackEntity>(128)
        val toUpdate = ArrayList<TrackEntity>(128)
        var updatedCount = 0
        val now = System.currentTimeMillis()

        for (safFile in discovered) {
            val key = safFile.uri.toString()
            discoveredPaths.add(key)
            val prev = existingByPath[key]
            if (prev != null && prev.lastModifiedMs == safFile.lastModifiedMs && prev.fileSizeBytes == safFile.sizeBytes) {
                continue
            }
            val parsed = TagMetadataReader.readSafTrackMetadata(context, safFile, now)
            if (prev != null) {
                toUpdate.add(
                    parsed.copy(
                        id = prev.id,
                        addedAtMs = prev.addedAtMs,
                        lastPlayedAtMs = prev.lastPlayedAtMs,
                        playCount = prev.playCount,
                        skipCount = prev.skipCount,
                        isFavorite = prev.isFavorite,
                        trimStartMs = prev.trimStartMs,
                        trimEndMs = prev.trimEndMs,
                        fadeInMs = prev.fadeInMs,
                        fadeOutMs = prev.fadeOutMs,
                        speedOverride = prev.speedOverride,
                        pitchSemitonesOverride = prev.pitchSemitonesOverride,
                        eqPresetOverride = prev.eqPresetOverride
                    )
                )
            } else {
                toInsert.add(parsed)
            }
            updatedCount++
            if (toInsert.size >= 100) {
                dao.insertTracks(toInsert.toList())
                toInsert.clear()
            }
            if (toUpdate.size >= 100) {
                dao.updateTracks(toUpdate.toList())
                toUpdate.clear()
            }
        }
        if (toInsert.isNotEmpty()) {
            dao.insertTracks(toInsert)
        }
        if (toUpdate.isNotEmpty()) {
            dao.updateTracks(toUpdate)
        }

        // Prune tracks that were deleted from the configured music folders (skip only if a SAF root query failed)
        if (!hadAnyQueryError) {
            val staleIds = existingByPath.values
                .filter { it.filePath !in discoveredPaths }
                .map { it.id }
            staleIds.chunked(500).forEach { chunk ->
                dao.deleteTracksByIds(chunk)
            }
        }

        updatedCount
    }

    suspend fun removeTracksOutsideRoots(remainingTreeUris: Set<String>) = withContext(Dispatchers.IO) {
        val all = dao.getAllTracksOnce()
        val staleIds = if (remainingTreeUris.isEmpty()) {
            all.map { it.id }
        } else {
            all.filter { track ->
                remainingTreeUris.none { root -> track.filePath.startsWith(root) }
            }.map { it.id }
        }
        staleIds.chunked(500).forEach { chunk ->
            dao.deleteTracksByIds(chunk)
        }
    }

    suspend fun listSafFolders(treeUris: Set<String>): List<com.lycoslane.puremusic.core.local.SafFolderNode> =
        withContext(Dispatchers.IO) {
            com.lycoslane.puremusic.core.local.SafFileManager.listAllFolders(context, treeUris)
        }

    suspend fun createSafFolder(treeUris: Set<String>, parentFolderPath: String, name: String): Boolean =
        withContext(Dispatchers.IO) {
            val parent = com.lycoslane.puremusic.core.local.SafFileManager.findFolder(context, treeUris, parentFolderPath)
                ?: return@withContext false
            com.lycoslane.puremusic.core.local.SafFileManager.createFolder(context, parent.docUri, name) != null
        }

    suspend fun renameSafItem(
        treeUris: Set<String>,
        track: TrackEntity?,
        folderPath: String?,
        newName: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (track != null) {
            val uri = Uri.parse(track.contentUri ?: track.filePath)
            val currentDisplayName = com.lycoslane.puremusic.core.local.SafFileManager.queryDisplayName(context, uri)
            val origExt = currentDisplayName
                ?.substringAfterLast('.', "")
                ?.takeIf { it.isNotBlank() && it.length <= 8 }
                ?: "mp3"
            val sanitizedBase = com.lycoslane.puremusic.core.local.SafFileManager.sanitizeFileName(newName)
            val targetName = if (origExt.isNotEmpty() && !sanitizedBase.endsWith(".$origExt", ignoreCase = true)) {
                "$sanitizedBase.$origExt"
            } else {
                sanitizedBase
            }
            val newUri = com.lycoslane.puremusic.core.local.SafFileManager.renameDocument(context, uri, targetName)
                ?: return@withContext false
            val newPath = newUri.toString()
            dao.updateTrack(track.copy(filePath = newPath, contentUri = newPath))
            return@withContext true
        }
        if (folderPath != null) {
            val node = com.lycoslane.puremusic.core.local.SafFileManager.findFolder(context, treeUris, folderPath)
                ?: return@withContext false
            return@withContext com.lycoslane.puremusic.core.local.SafFileManager.renameDocument(context, node.docUri, newName) != null
        }
        false
    }

    suspend fun moveOrCopySafItems(
        treeUris: Set<String>,
        tracks: List<TrackEntity>,
        folderPaths: List<String>,
        targetFolderPath: String,
        isMove: Boolean
    ): Int = withContext(Dispatchers.IO) {
        val allFolders = com.lycoslane.puremusic.core.local.SafFileManager.listAllFolders(context, treeUris)
        val targetNode = com.lycoslane.puremusic.core.local.SafFileManager.findFolder(
            context, treeUris, targetFolderPath, cachedFolders = allFolders
        ) ?: return@withContext 0
        val targetNorm = targetNode.folderPath.trim('/')
        var count = 0

        for (track in tracks) {
            val srcUri = Uri.parse(track.contentUri ?: track.filePath)
            val srcParent = com.lycoslane.puremusic.core.local.SafFileManager.findFolder(
                context, treeUris, track.folderPath, cachedFolders = allFolders
            )?.docUri
            val realDisplayName = com.lycoslane.puremusic.core.local.SafFileManager.queryDisplayName(context, srcUri)
            val mime = context.contentResolver.getType(srcUri) ?: "audio/mpeg"
            val fallbackExt = when {
                mime.contains("flac", ignoreCase = true) -> "flac"
                mime.contains("mp4", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> "m4a"
                mime.contains("ogg", ignoreCase = true) -> "ogg"
                mime.contains("opus", ignoreCase = true) -> "opus"
                mime.contains("wav", ignoreCase = true) -> "wav"
                else -> "mp3"
            }
            val displayName = realDisplayName?.takeIf { it.isNotBlank() }
                ?: "${com.lycoslane.puremusic.core.local.SafFileManager.sanitizeFileName(track.title)}.$fallbackExt"
            val newUri = if (isMove) {
                com.lycoslane.puremusic.core.local.SafFileManager.moveFile(context, srcUri, srcParent, displayName, mime, targetNode.docUri)
            } else {
                com.lycoslane.puremusic.core.local.SafFileManager.copyFile(context, srcUri, displayName, mime, targetNode.docUri)
            }
            if (newUri != null) {
                if (isMove) {
                    val newPath = newUri.toString()
                    dao.updateTrack(
                        track.copy(
                            filePath = newPath,
                            contentUri = newPath,
                            folderPath = targetNode.folderPath
                        )
                    )
                }
                count++
            }
        }

        for (fp in folderPaths) {
            val srcNode = com.lycoslane.puremusic.core.local.SafFileManager.findFolder(
                context, treeUris, fp, cachedFolders = allFolders
            ) ?: continue
            val fpNorm = srcNode.folderPath.trim('/')
            if (srcNode.docUri == targetNode.docUri ||
                targetNorm.equals(fpNorm, ignoreCase = true) ||
                targetNorm.startsWith("$fpNorm/", ignoreCase = true)
            ) {
                continue
            }
            val parentPath = fpNorm.substringBeforeLast('/', "")
            val srcParent = if (parentPath.isNotEmpty()) {
                com.lycoslane.puremusic.core.local.SafFileManager.findFolder(
                    context, treeUris, parentPath, cachedFolders = allFolders
                )?.docUri
            } else {
                null
            }
            val folderName = fpNorm.substringAfterLast('/')
            if (com.lycoslane.puremusic.core.local.SafFileManager.copyOrMoveFolder(
                    context, srcNode.treeUri, srcNode.docUri, srcParent, folderName, targetNode.docUri, isMove
                )
            ) {
                count++
            }
        }
        count
    }

    suspend fun searchOnlineMetadata(query: String): List<OnlineTrackCandidate> =
        onlineClient.searchTracks(query)

    suspend fun applyMetadataAndWriteToFile(
        track: TrackEntity,
        updated: TrackEntity,
        artworkUrl: String?
    ): DirectTagWriter.TagUpdateResult = withContext(Dispatchers.IO) {
        val coverBytes = if (!artworkUrl.isNullOrBlank()) {
            onlineClient.downloadArtwork(artworkUrl)
        } else {
            null
        }

        var finalTrack = updated
        if (coverBytes != null) {
            val coversDir = File(context.cacheDir, "covers").apply { mkdirs() }
            val coverKey = "${updated.albumArtist.ifBlank { updated.artist }}_${updated.album}".hashCode()
            val coverFile = File(coversDir, "$coverKey.jpg")
            TagMetadataReader.writeDownsampledCover(coverBytes, coverFile)
            com.lycoslane.puremusic.ui.components.CoverBitmapCache.evict(coverFile.absolutePath)
            finalTrack = updated.copy(coverPath = coverFile.absolutePath)
        }

        val result = DirectTagWriter.writeTagsToUri(context, finalTrack, coverBytes)
        if (result.updatedFileSizeBytes != null) {
            finalTrack = finalTrack.copy(fileSizeBytes = result.updatedFileSizeBytes)
        }
        if (result.success || coverBytes != null) {
            dao.updateTrack(finalTrack)
        }
        result
    }

    fun observeLyricsForTrack(trackId: Long): Flow<TrackLyricsEntity?> =
        dao.observeLyricsForTrack(trackId)

    fun observeAllSavedLyrics(): Flow<List<TrackLyricsEntity>> =
        dao.observeAllSavedLyrics()

    suspend fun loadLocalLyricsIfMissing(track: TrackEntity, treeUris: Set<String>): Boolean =
        withContext(Dispatchers.IO) {
            val existing = dao.getLyricsForTrackOnce(track.id)
            if (existing != null && (existing.syncedLrc.isNotBlank() || existing.plainText.isNotBlank())) {
                return@withContext true
            }
            val local = LocalLyricsReader.readOfflineLyrics(context, track, treeUris)
                ?: return@withContext false
            dao.upsertLyrics(
                TrackLyricsEntity(
                    trackId = track.id,
                    syncedLrc = local.syncedLrc,
                    plainText = local.plainText,
                    offsetMs = existing?.offsetMs ?: 0L,
                    source = local.source,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            true
        }

    suspend fun fetchLyricsOnlineAndSave(track: TrackEntity): Boolean =
        withContext(Dispatchers.IO) {
            val remote = lrclibClient.findLyrics(track) ?: return@withContext false
            val existingOffset = dao.getLyricsForTrackOnce(track.id)?.offsetMs ?: 0L
            val plain = remote.plainLyrics.ifBlank {
                LrcParser.stripTimestampsToPlainText(remote.syncedLyrics)
            }
            dao.upsertLyrics(
                TrackLyricsEntity(
                    trackId = track.id,
                    syncedLrc = remote.syncedLyrics,
                    plainText = plain,
                    offsetMs = existingOffset,
                    source = "lrclib",
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            true
        }

    suspend fun updateLyricsOffset(trackId: Long, offsetMs: Long) =
        withContext(Dispatchers.IO) {
            val existing = dao.getLyricsForTrackOnce(trackId) ?: return@withContext
            dao.updateLyricsOffset(trackId, offsetMs.coerceIn(-30_000L, 30_000L))
        }

    suspend fun exportLyricsToTree(
        targetContext: Context,
        treeUri: Uri,
        tracksById: Map<Long, TrackEntity>,
        selectedTrackIds: Set<Long>
    ): Int = withContext(Dispatchers.IO) {
        if (selectedTrackIds.isEmpty()) return@withContext 0
        val resolver = targetContext.contentResolver
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext 0
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val existingDocs = mutableMapOf<String, Uri>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
        runCatching {
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { c ->
                val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                if (idCol >= 0 && nameCol >= 0) {
                    while (c.moveToNext()) {
                        val cid = c.getString(idCol) ?: continue
                        val name = c.getString(nameCol) ?: continue
                        existingDocs[name.lowercase()] =
                            DocumentsContract.buildDocumentUriUsingTree(treeUri, cid)
                    }
                }
            }
        }

        val sanitizeRegex = Regex("""[\\/:*?"<>|]""")
        var exportedCount = 0
        val allLyrics = dao.observeAllSavedLyricsOnceFallback()
        for (lyrics in allLyrics) {
            if (lyrics.trackId !in selectedTrackIds) continue
            val track = tracksById[lyrics.trackId] ?: continue
            val content = LrcParser.formatLrcForExport(
                syncedLrc = lyrics.syncedLrc,
                plainText = lyrics.plainText,
                offsetMs = lyrics.offsetMs
            )
            if (content.isBlank()) continue
            val rawBase = if (track.artist.isNotBlank()) "${track.artist} - ${track.title}" else track.title
            val cleanBase = rawBase.replace(sanitizeRegex, "_").trim().take(120).ifBlank { "track_${track.id}" }
            val fileName = "$cleanBase.lrc"
            val targetUri = existingDocs[fileName.lowercase()]
                ?: runCatching {
                    DocumentsContract.createDocument(
                        resolver,
                        rootDocUri,
                        "application/octet-stream",
                        fileName
                    )
                }.getOrNull()
                ?: continue

            val wrote = runCatching {
                resolver.openOutputStream(targetUri, "wt")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } != null
            }.getOrDefault(false)
            if (wrote) {
                existingDocs[fileName.lowercase()] = targetUri
                exportedCount++
            }
        }
        exportedCount
    }
}
