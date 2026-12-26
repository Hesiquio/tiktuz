package com.tiktuz.player.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {
    @Query("SELECT * FROM songs ORDER BY created DESC, title COLLATE NOCASE ASC")
    fun observeAllSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs ORDER BY created DESC, title COLLATE NOCASE ASC")
    suspend fun getAllSongs(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE source = :source")
    suspend fun getSongsBySource(source: String): List<SongEntity>

    @Query("SELECT * FROM songs WHERE id = :id LIMIT 1")
    suspend fun getSongById(id: String): SongEntity?

    @Query("SELECT * FROM songs WHERE id IN (:ids)")
    suspend fun getSongsByIds(ids: List<String>): List<SongEntity>

    @Query("SELECT * FROM songs WHERE source = 'subsonic' AND (downloadState != 3 OR localPath IS NULL)")
    suspend fun getNotDownloadedSongs(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE source = 'subsonic' AND downloadState = 3 AND localPath IS NOT NULL")
    suspend fun getDownloadedSubsonicSongs(): List<SongEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSongs(songs: List<SongEntity>)

    @Query("UPDATE songs SET starred = :starred WHERE id = :songId")
    suspend fun updateStarred(songId: String, starred: Boolean)

    @Query(
        """
        UPDATE songs 
        SET localPath = :localPath, downloadedFormat = :format, downloadedSizeBytes = :sizeBytes, downloadState = :state 
        WHERE id = :songId
        """
    )
    suspend fun updateDownloadInfo(
        songId: String,
        localPath: String?,
        format: String?,
        sizeBytes: Long,
        state: Int
    )

    @Query("UPDATE songs SET downloadState = :state WHERE id = :songId")
    suspend fun updateDownloadState(songId: String, state: Int)

    @Query("UPDATE songs SET downloadState = 0 WHERE source = 'subsonic' AND downloadState IN (1, 2)")
    suspend fun resetInProgressDownloads()

    @Query(
        """
        UPDATE songs 
        SET localPath = NULL, downloadedFormat = NULL, downloadedSizeBytes = 0, downloadState = 0
        WHERE source = 'subsonic'
        """
    )
    suspend fun clearAllSubsonicDownloadMetadata()

    @Query("DELETE FROM songs WHERE id = :songId")
    suspend fun deleteSongById(songId: String)

    @Query("DELETE FROM songs WHERE source = :source")
    suspend fun deleteSongsBySource(source: String)

    @Query("DELETE FROM songs WHERE source = 'subsonic' AND id NOT IN (:keepIds)")
    suspend fun deleteSubsonicSongsNotIn(keepIds: List<String>)

    @Query("DELETE FROM songs")
    suspend fun deleteAllSongs()
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE ASC")
    fun observeAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
        """
    )
    fun observeSongsForPlaylist(playlistId: String): Flow<List<SongEntity>>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
        """
    )
    suspend fun getSongsForPlaylist(playlistId: String): List<SongEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(playlists: List<PlaylistEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistSongs(refs: List<PlaylistSongCrossRef>)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: String)

    @Query("DELETE FROM playlists")
    suspend fun deleteAllPlaylists()

    @Query("DELETE FROM playlist_songs")
    suspend fun deleteAllPlaylistSongs()

    @Transaction
    suspend fun replacePlaylistSongs(playlistId: String, songIds: List<String>) {
        clearPlaylistSongs(playlistId)
        val refs = songIds.mapIndexed { index, songId ->
            PlaylistSongCrossRef(playlistId = playlistId, songId = songId, position = index)
        }
        if (refs.isNotEmpty()) {
            insertPlaylistSongs(refs)
        }
    }
}

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics WHERE songId = :songId LIMIT 1")
    suspend fun getLyrics(songId: String): LyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLyrics(lyrics: LyricsEntity)

    @Query("SELECT COUNT(*) FROM lyrics")
    suspend fun getLyricsCount(): Int

    @Query("DELETE FROM lyrics")
    suspend fun clearAllLyrics()
}
