package com.lycoslane.puremusic.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["filePath"], unique = true),
        Index(value = ["folderPath"]),
        Index(value = ["artist"]),
        Index(value = ["albumArtist"]),
        Index(value = ["composer"]),
        Index(value = ["album"]),
        Index(value = ["genre"]),
        Index(value = ["bpm"]),
        Index(value = ["year"]),
        Index(value = ["addedAtMs"]),
        Index(value = ["lastPlayedAtMs"])
    ]
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,
    val contentUri: String? = null,
    val folderPath: String,
    val fileSizeBytes: Long,
    val lastModifiedMs: Long,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val composer: String = "",
    val album: String,
    val trackNumber: Int = 0,
    val discNumber: Int = 1,
    val year: Int = 0,
    val genre: String = "",
    val bpm: Int = 0,
    val durationMs: Long = 0L,
    val replayGainDb: Float = 0f,
    val coverPath: String? = null,
    // Play tracking
    val addedAtMs: Long,
    val lastPlayedAtMs: Long = 0L,
    val playCount: Int = 0,
    val skipCount: Int = 0,
    val isFavorite: Boolean = false,
    // Non-destructive edit & per-track audio overrides (-1 / null = inherit from folder/album/global)
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val speedOverride: Float? = null,
    val pitchSemitonesOverride: Int? = null,
    val eqPresetOverride: String? = null
)

@Entity(
    tableName = "play_history",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["trackId"]), Index(value = ["playedAtMs"])]
)
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val playedAtMs: Long,
    val durationListenedMs: Long
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isSmart: Boolean = false,
    val smartFilterJson: String? = null,
    val createdAtMs: Long
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "position"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["trackId"])]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: Long,
    val position: Int
)

@Entity(
    tableName = "track_lyrics",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class TrackLyricsEntity(
    @PrimaryKey val trackId: Long,
    val syncedLrc: String = "",
    val plainText: String = "",
    val offsetMs: Long = 0L,
    val source: String = "",
    val updatedAtMs: Long = 0L
)
