package com.tiktuz.player.data

import android.content.Context
import coil.ImageLoader
import com.tiktuz.player.data.api.ParsedLyrics
import com.tiktuz.player.data.api.SubsonicClient
import com.tiktuz.player.data.api.SubsonicParser
import com.tiktuz.player.data.db.DownloadState
import com.tiktuz.player.data.db.LyricsEntity
import com.tiktuz.player.data.db.PlaylistEntity
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.data.db.TiktuzDatabase
import com.tiktuz.player.data.prefs.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

data class StorageStats(
    val downloadedSongsCount: Int = 0,
    val downloadedBytes: Long = 0L,
    val coverCacheBytes: Long = 0L,
    val cachedLyricsCount: Int = 0
)

class MusicRepository(
    private val context: Context,
    val database: TiktuzDatabase,
    val settings: SettingsRepository,
    val api: SubsonicClient,
    private val imageLoader: ImageLoader
) {
    private val songDao = database.songDao()
    private val playlistDao = database.playlistDao()
    private val lyricsDao = database.lyricsDao()

    val musicDir: File
        get() = File(context.filesDir, "music").apply { mkdirs() }

    val coverCacheDir: File
        get() = File(context.cacheDir, "image_cache")

    fun observeAllSongs(): Flow<List<SongEntity>> = songDao.observeAllSongs()

    fun observePlaylists(): Flow<List<PlaylistEntity>> = playlistDao.observeAllPlaylists()

    fun observePlaylistSongs(playlistId: String): Flow<List<SongEntity>> =
        playlistDao.observeSongsForPlaylist(playlistId)

    suspend fun getAllSongs(): List<SongEntity> = songDao.getAllSongs()

    suspend fun getSongById(id: String): SongEntity? = songDao.getSongById(id)

    suspend fun getSongsByIds(ids: List<String>): List<SongEntity> {
        if (ids.isEmpty()) return emptyList()
        val fetched = songDao.getSongsByIds(ids).associateBy { it.id }
        return ids.mapNotNull { fetched[it] }
    }

    suspend fun getNotDownloadedSongs(): List<SongEntity> = songDao.getNotDownloadedSongs()

    suspend fun getSongsForPlaylist(playlistId: String): List<SongEntity> =
        playlistDao.getSongsForPlaylist(playlistId)

    suspend fun syncLibrary(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val config = settings.getSettings().server
            if (!config.isConfigured) {
                throw IllegalStateException("Servidor no configurado")
            }

            // Preserve existing local download metadata for already downloaded tracks
            val existingById = songDao.getAllSongs().associateBy { it.id }
            val remoteSongs = api.fetchAllSongs(config)

            val merged = remoteSongs.map { remote ->
                val prev = existingById[remote.id]
                val validLocalFile = prev?.localPath?.let { path ->
                    val f = File(path)
                    f.exists() && f.length() > 1024L
                } == true

                SongEntity(
                    id = remote.id,
                    title = remote.title,
                    artist = remote.artist,
                    album = remote.album,
                    durationSec = remote.durationSec,
                    coverArtId = remote.coverArtId,
                    starred = remote.starred,
                    created = remote.created,
                    sizeBytes = remote.sizeBytes,
                    suffix = remote.suffix,
                    localPath = if (validLocalFile) prev?.localPath else null,
                    downloadedFormat = if (validLocalFile) prev?.downloadedFormat else null,
                    downloadedSizeBytes = if (validLocalFile) prev?.downloadedSizeBytes ?: 0L else 0L,
                    downloadState = if (validLocalFile) DownloadState.DOWNLOADED else DownloadState.NOT_DOWNLOADED
                )
            }

            if (merged.isNotEmpty()) {
                songDao.upsertSongs(merged)
                // Clean up songs deleted from server (and remove their local files)
                val keepIds = merged.map { it.id }.toSet()
                existingById.values
                    .filter { it.id !in keepIds }
                    .forEach { removed ->
                        removed.localPath?.let { File(it).delete() }
                    }
                // Room SQLite max bind args is 999, so only delete stale if small or do in-memory diff
                if (keepIds.size <= 900) {
                    songDao.deleteSongsNotIn(keepIds.toList())
                }
            }

            // Sync playlists
            runCatching {
                val playlists = api.fetchPlaylists(config)
                playlistDao.deleteAllPlaylistSongs()
                playlistDao.deleteAllPlaylists()
                playlistDao.upsertPlaylists(
                    playlists.map {
                        PlaylistEntity(
                            id = it.id,
                            name = it.name,
                            songCount = it.songCount,
                            durationSec = it.durationSec,
                            changed = it.changed
                        )
                    }
                )
                for (pl in playlists) {
                    val plSongs = api.fetchPlaylistSongs(config, pl.id)
                    playlistDao.replacePlaylistSongs(pl.id, plSongs.map { it.id })
                }
            }

            merged.size
        }
    }

    suspend fun toggleStar(song: SongEntity): Boolean = withContext(Dispatchers.IO) {
        val newStarred = !song.starred
        songDao.updateStarred(song.id, newStarred)
        val config = settings.getSettings().server
        if (config.isConfigured) {
            runCatching { api.setStarred(config, song.id, newStarred) }
        }
        newStarred
    }

    suspend fun deleteLocalSong(songId: String) = withContext(Dispatchers.IO) {
        val song = songDao.getSongById(songId) ?: return@withContext
        song.localPath?.let { File(it).delete() }
        songDao.updateDownloadInfo(
            songId = songId,
            localPath = null,
            format = null,
            sizeBytes = 0L,
            state = DownloadState.NOT_DOWNLOADED
        )
    }

    suspend fun getLyricsForSong(song: SongEntity, forceRefresh: Boolean = false): ParsedLyrics? =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                val cached = lyricsDao.getLyrics(song.id)
                if (cached != null) {
                    val lines = SubsonicParser.deserializeLyricsLines(cached.linesJson)
                    if (lines.isNotEmpty()) {
                        return@withContext ParsedLyrics(synced = cached.synced, lines = lines)
                    }
                }
            }

            val config = settings.getSettings().server
            if (!config.isConfigured) return@withContext null

            val fetched = api.fetchLyrics(config, song.id, song.artist, song.title)
            if (fetched != null && fetched.lines.isNotEmpty()) {
                lyricsDao.upsertLyrics(
                    LyricsEntity(
                        songId = song.id,
                        synced = fetched.synced,
                        linesJson = SubsonicParser.serializeLyricsLines(fetched.lines),
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }
            fetched
        }

    suspend fun computeStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val downloaded = songDao.getDownloadedSongs()
        var validCount = 0
        var totalMusicBytes = 0L
        for (song in downloaded) {
            val file = song.localPath?.let { File(it) }
            if (file != null && file.exists()) {
                validCount++
                totalMusicBytes += file.length()
            }
        }
        // Include any orphan files in musicDir
        val dirBytes = folderSize(musicDir)
        val coverBytes = folderSize(coverCacheDir)
        val lyricsCount = lyricsDao.getLyricsCount()

        StorageStats(
            downloadedSongsCount = validCount,
            downloadedBytes = maxOf(totalMusicBytes, dirBytes),
            coverCacheBytes = coverBytes,
            cachedLyricsCount = lyricsCount
        )
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    suspend fun clearCoverArtCache() = withContext(Dispatchers.IO) {
        imageLoader.memoryCache?.clear()
        imageLoader.diskCache?.clear()
        coverCacheDir.deleteRecursively()
        coverCacheDir.mkdirs()
    }

    suspend fun clearLyricsCache() = withContext(Dispatchers.IO) {
        lyricsDao.clearAllLyrics()
    }

    suspend fun clearAllDownloadedMusic() = withContext(Dispatchers.IO) {
        musicDir.listFiles()?.forEach { it.delete() }
        songDao.clearAllDownloadMetadata()
    }

    suspend fun clearAllCacheOnly() = withContext(Dispatchers.IO) {
        clearCoverArtCache()
        clearLyricsCache()
    }

    suspend fun logoutAndReset() = withContext(Dispatchers.IO) {
        clearAllDownloadedMusic()
        clearAllCacheOnly()
        playlistDao.deleteAllPlaylistSongs()
        playlistDao.deleteAllPlaylists()
        songDao.deleteAllSongs()
        settings.clearServerConfig()
    }

    fun isValidLocalFile(song: SongEntity): Boolean {
        val path = song.localPath ?: return false
        val file = File(path)
        return file.exists() && file.length() > 1024L
    }

    private fun folderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var size = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) size += f.length()
        }
        return size
    }
}
