package com.lycoslane.puremusic.domain.repository

import android.content.Context
import android.net.Uri
import com.lycoslane.puremusic.core.database.PureMusicDao
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.local.DirectTagWriter
import com.lycoslane.puremusic.core.local.HighSpeedMusicScanner
import com.lycoslane.puremusic.core.local.TagMetadataReader
import com.lycoslane.puremusic.core.network.OnlineMetadataClient
import com.lycoslane.puremusic.core.network.OnlineTrackCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class MusicRepository(
    private val context: Context,
    val dao: PureMusicDao,
    private val onlineClient: OnlineMetadataClient = OnlineMetadataClient()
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
        val discovered = rootTreeUris.flatMap { uriStr ->
            HighSpeedMusicScanner.scanTreeUri(context, Uri.parse(uriStr))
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

        // Prune tracks that were deleted from the configured music folders
        if (discoveredPaths.isNotEmpty()) {
            val staleIds = existingByPath.values
                .filter { it.filePath !in discoveredPaths }
                .map { it.id }
            staleIds.chunked(500).forEach { chunk ->
                dao.deleteTracksByIds(chunk)
            }
        }

        updatedCount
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
            finalTrack = updated.copy(coverPath = coverFile.absolutePath)
        }

        val result = DirectTagWriter.writeTagsToUri(context, finalTrack, coverBytes)
        if (result.updatedFileSizeBytes != null) {
            finalTrack = finalTrack.copy(fileSizeBytes = result.updatedFileSizeBytes)
        }
        dao.updateTrack(finalTrack)
        result
    }
}
