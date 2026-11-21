package com.lycoslane.puremusic.domain.repository

import android.content.Context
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
    private val dao: PureMusicDao,
    private val onlineClient: OnlineMetadataClient = OnlineMetadataClient()
) {
    fun observeAllTracks(): Flow<List<TrackEntity>> = dao.observeAllTracks()

    fun observeRecentlyAdded(limit: Int = 50): Flow<List<TrackEntity>> = dao.observeRecentlyAdded(limit)

    fun observeMostPlayedLast12Months(limit: Int = 50): Flow<List<TrackEntity>> {
        val twelveMonthsAgo = System.currentTimeMillis() - (365L * 86_400_000L)
        return dao.observeMostPlayedSince(twelveMonthsAgo, limit)
    }

    suspend fun scanDirectories(rootPaths: Set<String>): Int = withContext(Dispatchers.IO) {
        val roots = if (rootPaths.isEmpty()) {
            HighSpeedMusicScanner.getAvailableStorageRoots(context)
                .map { File(it, "Music") }
                .filter { it.exists() && it.isDirectory }
        } else {
            rootPaths.map { File(it) }.filter { it.exists() && it.isDirectory }
        }

        val existing = dao.getFileFingerprints().associateBy { it.filePath }
        val discovered = roots.flatMap { HighSpeedMusicScanner.scanAudioFilesDirect(it) }

        val toUpsert = ArrayList<TrackEntity>(128)
        var updatedCount = 0
        val now = System.currentTimeMillis()

        for (file in discovered) {
            val fp = existing[file.absolutePath]
            if (fp != null && fp.lastModifiedMs == file.lastModified() && fp.fileSizeBytes == file.length()) {
                continue
            }
            toUpsert.add(TagMetadataReader.readTrackMetadata(context, file, now))
            updatedCount++
            if (toUpsert.size >= 100) {
                dao.upsertTracks(toUpsert.toList())
                toUpsert.clear()
            }
        }
        if (toUpsert.isNotEmpty()) {
            dao.upsertTracks(toUpsert)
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
            coverFile.writeBytes(coverBytes)
            finalTrack = updated.copy(coverPath = coverFile.absolutePath)
        }

        val result = DirectTagWriter.writeTagsToFile(finalTrack, coverBytes)
        val file = File(finalTrack.filePath)
        dao.updateTrack(
            finalTrack.copy(
                lastModifiedMs = if (file.exists()) file.lastModified() else finalTrack.lastModifiedMs,
                fileSizeBytes = if (file.exists()) file.length() else finalTrack.fileSizeBytes
            )
        )
        result
    }
}
