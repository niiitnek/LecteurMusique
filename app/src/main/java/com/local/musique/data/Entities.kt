package com.local.musique.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "tracks", indices = [Index("album"), Index("artist")])
data class Track(
    @PrimaryKey val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String?,
    val discNumber: Int,
    val trackNumber: Int,
    val durationMs: Long,
    val mimeType: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val dateAdded: Long
)

@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "position"],
    foreignKeys = [ForeignKey(
        entity = Playlist::class,
        parentColumns = ["id"],
        childColumns = ["playlistId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class PlaylistTrack(
    val playlistId: Long,
    val position: Int,
    val trackUri: String
)

@Entity(tableName = "favorites")
data class Favorite(@PrimaryKey val trackUri: String)

/** Une seule ligne (id = 0) : file d'attente + position pour la reprise. */
@Entity(tableName = "playback_state")
data class PlaybackState(
    @PrimaryKey val id: Int = 0,
    val queueUris: String,   // URIs séparées par un saut de ligne
    val index: Int,
    val positionMs: Long
)
