package com.lycoslane.puremusic.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PureMusicDao {
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE folderPath = :folderPath ORDER BY trackNumber ASC, title COLLATE NOCASE ASC")
    fun observeTracksInFolder(folderPath: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks ORDER BY addedAtMs DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int = 50): Flow<List<TrackEntity>>

    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN play_history h ON t.id = h.trackId
        WHERE h.playedAtMs >= :sinceMs
        GROUP BY t.id
        ORDER BY COUNT(h.id) DESC
        LIMIT :limit
    """)
    fun observeMostPlayedSince(sinceMs: Long, limit: Int = 50): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTracks(tracks: List<TrackEntity>)

    @Update
    suspend fun updateTracks(tracks: List<TrackEntity>)

    @Update
    suspend fun updateTrack(track: TrackEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM tracks WHERE id = :trackId)")
    suspend fun trackExists(trackId: Long): Boolean

    @Query("UPDATE tracks SET playCount = playCount + 1, lastPlayedAtMs = :playedAtMs WHERE id = :trackId")
    suspend fun incrementPlayCount(trackId: Long, playedAtMs: Long)

    @Query("UPDATE tracks SET skipCount = skipCount + 1 WHERE id = :trackId")
    suspend fun incrementSkipCount(trackId: Long)

    @Query("UPDATE tracks SET trimStartMs = :trimStartMs, trimEndMs = :trimEndMs, fadeInMs = :fadeInMs, fadeOutMs = :fadeOutMs WHERE id = :trackId")
    suspend fun updateTrimFade(trackId: Long, trimStartMs: Long, trimEndMs: Long, fadeInMs: Long, fadeOutMs: Long)

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracksOnce(): List<TrackEntity>

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteTracksByIds(ids: List<Long>)

    @Insert
    suspend fun insertPlayHistory(entry: PlayHistoryEntity)

    @Query("SELECT filePath, lastModifiedMs, fileSizeBytes FROM tracks")
    suspend fun getFileFingerprints(): List<FileFingerprint>

    @Query("SELECT * FROM playlists ORDER BY createdAtMs DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("""
        SELECT p.id, p.name, p.isSmart, p.createdAtMs, COUNT(pt.trackId) AS trackCount
        FROM playlists p
        LEFT JOIN playlist_tracks pt ON p.id = pt.playlistId
        GROUP BY p.id
        ORDER BY p.createdAtMs DESC
    """)
    fun observePlaylistsWithCount(): Flow<List<PlaylistWithCount>>

    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.id = pt.trackId
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
    """)
    suspend fun getTracksForPlaylist(playlistId: Long): List<TrackEntity>

    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN play_history h ON t.id = h.trackId
        WHERE h.playedAtMs >= :sinceMs
        ORDER BY h.playedAtMs ASC
    """)
    suspend fun getTracksPlayedSince(sinceMs: Long): List<TrackEntity>

    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN play_history h ON t.id = h.trackId
        ORDER BY h.playedAtMs DESC
        LIMIT :limit
    """)
    suspend fun getLastPlayedTracks(limit: Int): List<TrackEntity>

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTracks(refs: List<PlaylistTrackCrossRef>)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deletePlaylistTracks(playlistId: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistById(playlistId: Long)

    @Query("UPDATE playlists SET name = :newName WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, newName: String)

    @Transaction
    suspend fun replacePlaylistTracks(playlistId: Long, refs: List<PlaylistTrackCrossRef>) {
        deletePlaylistTracks(playlistId)
        insertPlaylistTracks(refs)
    }

    @Query("SELECT * FROM track_lyrics WHERE trackId = :trackId LIMIT 1")
    fun observeLyricsForTrack(trackId: Long): Flow<TrackLyricsEntity?>

    @Query("SELECT * FROM track_lyrics WHERE trackId = :trackId LIMIT 1")
    suspend fun getLyricsForTrackOnce(trackId: Long): TrackLyricsEntity?

    @Query("SELECT * FROM track_lyrics WHERE syncedLrc != '' OR plainText != '' ORDER BY updatedAtMs DESC")
    fun observeAllSavedLyrics(): Flow<List<TrackLyricsEntity>>

    @Query("SELECT * FROM track_lyrics WHERE syncedLrc != '' OR plainText != '' ORDER BY updatedAtMs DESC")
    suspend fun observeAllSavedLyricsOnceFallback(): List<TrackLyricsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLyrics(entry: TrackLyricsEntity)

    @Query("UPDATE track_lyrics SET offsetMs = :offsetMs WHERE trackId = :trackId")
    suspend fun updateLyricsOffset(trackId: Long, offsetMs: Long)

    @Query("DELETE FROM track_lyrics WHERE trackId = :trackId")
    suspend fun deleteLyricsForTrack(trackId: Long)
}

data class PlaylistWithCount(
    val id: Long,
    val name: String,
    val isSmart: Boolean,
    val createdAtMs: Long,
    val trackCount: Int
)

data class FileFingerprint(
    val filePath: String,
    val lastModifiedMs: Long,
    val fileSizeBytes: Long
)
