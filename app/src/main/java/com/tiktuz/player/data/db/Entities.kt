package com.tiktuz.player.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object DownloadState {
    const val NOT_DOWNLOADED = 0
    const val QUEUED = 1
    const val DOWNLOADING = 2
    const val DOWNLOADED = 3
    const val FAILED = 4
}

object SongSource {
    const val SUBSONIC = "subsonic"
    const val LOCAL = "local"
}

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val coverArtId: String?,
    val starred: Boolean,
    val created: String,
    val sizeBytes: Long,
    val suffix: String,
    val localPath: String? = null,
    val downloadedFormat: String? = null,
    val downloadedSizeBytes: Long = 0L,
    val downloadState: Int = DownloadState.NOT_DOWNLOADED,
    val source: String = SongSource.SUBSONIC
) {
    val isLocalDevice: Boolean
        get() = source == SongSource.LOCAL

    val isDownloaded: Boolean
        get() = (downloadState == DownloadState.DOWNLOADED || isLocalDevice) && !localPath.isNullOrBlank()
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val songCount: Int,
    val durationSec: Int,
    val changed: String
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "position"],
    indices = [Index(value = ["playlistId"]), Index(value = ["songId"])]
)
data class PlaylistSongCrossRef(
    val playlistId: String,
    val songId: String,
    val position: Int
)

@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val songId: String,
    val synced: Boolean,
    val linesJson: String,
    val updatedAtMs: Long
)
