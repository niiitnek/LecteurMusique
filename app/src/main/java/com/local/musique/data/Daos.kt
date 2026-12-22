package com.local.musique.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT COUNT(*) FROM tracks")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<Track>>

    /** Ordre de l'album : disque, puis piste, puis titre en secours. */
    @Query("SELECT * FROM tracks WHERE album = :album ORDER BY discNumber, trackNumber, title COLLATE NOCASE")
    fun observeAlbum(album: String): Flow<List<Track>>

    /** Sert à la reprise de lecture : retrouver les infos des titres sauvegardés. */
    @Query("SELECT * FROM tracks WHERE uri IN (:uris)")
    suspend fun getByUris(uris: List<String>): List<Track>

    @Query("SELECT uri FROM tracks")
    suspend fun allUris(): List<String>

    @Query("DELETE FROM tracks WHERE uri IN (:uris)")
    suspend fun deleteByUris(uris: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<Track>)
}

@Dao
interface PlaybackStateDao {
    @Query("SELECT * FROM playback_state WHERE id = 0")
    suspend fun get(): PlaybackState?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: PlaybackState)
}

data class PlaylistSummary(val id: Long, val name: String, val count: Int)
data class PlaylistEntry(val position: Int, @Embedded val track: Track)

@Dao
abstract class PlaylistDao {
    @Query(
        "SELECT p.id AS id, p.name AS name, COUNT(t.uri) AS count FROM playlists p " +
                "LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id " +
                "LEFT JOIN tracks t ON t.uri = pt.trackUri " +
                "GROUP BY p.id ORDER BY p.name COLLATE NOCASE"
    )
    abstract fun observeSummaries(): Flow<List<PlaylistSummary>>

    @Query("SELECT name FROM playlists WHERE id = :id")
    abstract fun observeName(id: Long): Flow<String?>

    @Query(
        "SELECT pt.position AS position, t.* FROM playlist_tracks pt " +
                "JOIN tracks t ON t.uri = pt.trackUri WHERE pt.playlistId = :id ORDER BY pt.position"
    )
    abstract fun observeEntries(id: Long): Flow<List<PlaylistEntry>>

    @Insert abstract suspend fun insert(p: Playlist): Long
    @Insert abstract suspend fun insertEntries(entries: List<PlaylistTrack>)

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :id")
    abstract suspend fun nextPosition(id: Long): Int

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :id AND position = :position")
    abstract suspend fun deleteEntry(id: Long, position: Int)

    @Query("UPDATE playlist_tracks SET position = -position WHERE playlistId = :id AND position > :position")
    abstract suspend fun negateAfter(id: Long, position: Int)

    @Query("UPDATE playlist_tracks SET position = -position - 1 WHERE playlistId = :id AND position < 0")
    abstract suspend fun renumberNegatives(id: Long)

    @Transaction
    open suspend fun addTracks(id: Long, uris: List<String>) {
        var pos = nextPosition(id)
        insertEntries(uris.map { PlaylistTrack(id, pos++, it) })
    }

    /** Retire une entrée puis recale les positions (en deux temps pour éviter les collisions). */
    @Transaction
    open suspend fun removeAt(id: Long, position: Int) {
        deleteEntry(id, position)
        negateAfter(id, position)
        renumberNegatives(id)
    }
}

/** Enregistre le scan, puis retire de la base les titres dont le fichier n'existe plus */
suspend fun TrackDao.sync(scanned: List<Track>){
    upsertAll(scanned)
    if(scanned.isEmpty()) return  //pour ne pas vider la bibliothèque lors d'un scan vide
    val keep = scanned.mapTo(HashSet()){ it.uri }
    allUris().filter{ it !in keep }.chunked(500).forEach{ deleteByUris(it) }
}