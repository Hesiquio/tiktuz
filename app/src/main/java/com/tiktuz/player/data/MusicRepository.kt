package com.tiktuz.player.data

import android.content.Context
import android.net.Uri
import coil.ImageLoader
import com.tiktuz.player.data.api.ParsedLyrics
import com.tiktuz.player.data.api.SubsonicClient
import com.tiktuz.player.data.api.SubsonicParser
import com.tiktuz.player.data.db.DownloadState
import com.tiktuz.player.data.db.LyricsEntity
import com.tiktuz.player.data.db.PlaylistEntity
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.data.db.SongSource
import com.tiktuz.player.data.db.TiktuzDatabase
import com.tiktuz.player.data.local.LocalMusicScanner
import com.tiktuz.player.data.prefs.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

data class StorageStats(
    val downloadedSongsCount: Int = 0,
    val downloadedBytes: Long = 0L,
    val localDeviceSongsCount: Int = 0,
    val coverCacheBytes: Long = 0L,
    val cachedLyricsCount: Int = 0
)

data class MoveFolderResult(
    val movedCount: Int,
    val reconciledCount: Int,
    val failedCount: Int,
    val folderLabel: String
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

    val tempDownloadDir: File
        get() = File(context.cacheDir, "download_tmp").apply { mkdirs() }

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

    /**
     * Reconciles Room song entries against actual audio files on disk (custom folder,
     * public Music/Tiktuz, and legacy private filesDir/music). Also migrates any legacy
     * private downloads from v1.0.0/v1.0.1 into the visible folder automatically so
     * users never lose or re-download songs across app updates!
     */
    suspend fun reconcileDownloadsFromDisk(): Int = withContext(Dispatchers.IO) {
        val currentSettings = settings.getSettings()
        val customUri = currentSettings.downloadFolderUri
        val subsonicSongs = songDao.getSongsBySource(SongSource.SUBSONIC)
        if (subsonicSongs.isEmpty()) return@withContext 0

        val indexed = DownloadStorageManager.indexAllExistingDownloads(context, customUri)
        val byNormalizedName = HashMap<String, IndexedAudioEntry>()
        val byLegacyId = HashMap<String, IndexedAudioEntry>()
        for (entry in indexed) {
            if (entry.baseNameNormalized.isNotBlank() && entry.baseNameNormalized !in byNormalizedName) {
                byNormalizedName[entry.baseNameNormalized] = entry
            }
            val legacy = entry.legacyIdCandidate
            if (!legacy.isNullOrBlank() && legacy !in byLegacyId) {
                byLegacyId[legacy] = entry
            }
        }

        val privateDirPrefix = DownloadStorageManager.legacyPrivateMusicDir(context).absolutePath
        var reconciledCount = 0

        for (song in subsonicSongs) {
            val currentPath = song.localPath
            val currentlyReadable = DownloadStorageManager.isReadable(context, currentPath)

            if (currentlyReadable && currentPath != null) {
                // If stored inside legacy private dir, migrate seamlessly to visible Music/Tiktuz (or custom folder)
                if (currentPath.startsWith(privateDirPrefix)) {
                    val srcFile = File(currentPath)
                    val ext = song.downloadedFormat?.takeIf { it.isNotBlank() }
                        ?: srcFile.extension.ifBlank { "opus" }
                    val migrated = runCatching {
                        DownloadStorageManager.saveDownloadedTempFile(
                            context = context,
                            tempFile = srcFile,
                            song = song,
                            extension = ext,
                            customFolderUri = customUri
                        )
                    }.getOrNull()
                    if (migrated != null && migrated.pathOrUri != currentPath &&
                        DownloadStorageManager.isReadable(context, migrated.pathOrUri)
                    ) {
                        songDao.updateDownloadInfo(
                            songId = song.id,
                            localPath = migrated.pathOrUri,
                            format = migrated.format,
                            sizeBytes = migrated.sizeBytes,
                            state = DownloadState.DOWNLOADED
                        )
                        srcFile.delete()
                        reconciledCount++
                        continue
                    }
                }
                if (song.downloadState != DownloadState.DOWNLOADED) {
                    songDao.updateDownloadState(song.id, DownloadState.DOWNLOADED)
                    reconciledCount++
                }
                continue
            }

            // Try matching an existing file on disk by clean "Artist - Title" or legacy song ID
            val expectedKey = DownloadStorageManager.normalizeMatchKey(
                DownloadStorageManager.buildCleanBaseName(song.artist, song.title)
            )
            val titleOnlyKey = DownloadStorageManager.normalizeMatchKey(song.title)
            val legacyId = DownloadStorageManager.legacySafeId(song.id)

            val matched = byNormalizedName[expectedKey]
                ?: byLegacyId[legacyId]
                ?: byNormalizedName[titleOnlyKey]

            if (matched != null) {
                // Migrate legacy private match to visible folder if applicable
                var finalPath = matched.pathOrUri
                var finalFormat = matched.extension
                var finalSize = matched.sizeBytes
                if (finalPath.startsWith(privateDirPrefix)) {
                    val srcFile = File(finalPath)
                    val migrated = runCatching {
                        DownloadStorageManager.saveDownloadedTempFile(
                            context = context,
                            tempFile = srcFile,
                            song = song,
                            extension = finalFormat,
                            customFolderUri = customUri
                        )
                    }.getOrNull()
                    if (migrated != null && migrated.pathOrUri != finalPath &&
                        DownloadStorageManager.isReadable(context, migrated.pathOrUri)
                    ) {
                        srcFile.delete()
                        finalPath = migrated.pathOrUri
                        finalFormat = migrated.format
                        finalSize = migrated.sizeBytes
                    }
                }
                songDao.updateDownloadInfo(
                    songId = song.id,
                    localPath = finalPath,
                    format = finalFormat,
                    sizeBytes = finalSize,
                    state = DownloadState.DOWNLOADED
                )
                reconciledCount++
            } else if (song.downloadState == DownloadState.DOWNLOADED && !currentlyReadable) {
                // File was deleted externally by user -> mark not downloaded
                songDao.updateDownloadInfo(
                    songId = song.id,
                    localPath = null,
                    format = null,
                    sizeBytes = 0L,
                    state = DownloadState.NOT_DOWNLOADED
                )
            }
        }
        reconciledCount
    }

    /**
     * Changes the downloads folder to a user-chosen SAF directory.
     * - If moveExistingFiles == true: copies every already-downloaded track into the new folder,
     *   updates DB paths, and removes old copies only after verifying each new copy.
     * - If moveExistingFiles == false: immediately reconciles any audio files already present
     *   in the chosen folder (e.g., if user moved the folder manually in their file manager).
     */
    suspend fun changeDownloadFolder(
        newTreeUri: Uri,
        moveExistingFiles: Boolean
    ): Result<MoveFolderResult> = withContext(Dispatchers.IO) {
        runCatching {
            val label = DownloadStorageManager.extractFolderDisplayLabel(context, newTreeUri)
            val newUriStr = newTreeUri.toString()

            var moved = 0
            var failed = 0

            if (moveExistingFiles) {
                val downloaded = songDao.getDownloadedSubsonicSongs()
                for (song in downloaded) {
                    val oldPath = song.localPath ?: continue
                    if (!DownloadStorageManager.isReadable(context, oldPath)) continue

                    val ext = song.downloadedFormat?.takeIf { it.isNotBlank() } ?: "opus"
                    val tempCopy = File(tempDownloadDir, "move_${DownloadStorageManager.legacySafeId(song.id)}.$ext")
                    try {
                        val copied = DownloadStorageManager.openInputStream(context, oldPath)?.use { input ->
                            tempCopy.outputStream().use { out ->
                                input.copyTo(out, 16 * 1024)
                            }
                            true
                        } ?: false

                        if (!copied || tempCopy.length() < 1024L) {
                            failed++
                            continue
                        }

                        val saved = DownloadStorageManager.saveDownloadedTempFile(
                            context = context,
                            tempFile = tempCopy,
                            song = song,
                            extension = ext,
                            customFolderUri = newUriStr
                        )

                        if (saved.pathOrUri != oldPath && DownloadStorageManager.isReadable(context, saved.pathOrUri)) {
                            songDao.updateDownloadInfo(
                                songId = song.id,
                                localPath = saved.pathOrUri,
                                format = saved.format,
                                sizeBytes = saved.sizeBytes,
                                state = DownloadState.DOWNLOADED
                            )
                            DownloadStorageManager.deleteAudioFile(context, oldPath)
                            moved++
                        } else {
                            failed++
                        }
                    } catch (_: Exception) {
                        failed++
                    } finally {
                        tempCopy.delete()
                    }
                }
            }

            settings.setDownloadFolder(newUriStr, label)
            val reconciled = reconcileDownloadsFromDisk()

            MoveFolderResult(
                movedCount = moved,
                reconciledCount = reconciled,
                failedCount = failed,
                folderLabel = label
            )
        }
    }

    suspend fun syncLibrary(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val config = settings.getSettings().server
            if (!config.isConfigured) {
                throw IllegalStateException("Servidor no configurado")
            }

            val existingById = songDao.getSongsBySource(SongSource.SUBSONIC).associateBy { it.id }
            val remoteSongs = api.fetchAllSongs(config)

            val merged = remoteSongs.map { remote ->
                val prev = existingById[remote.id]
                val validLocalFile = prev?.localPath != null &&
                    DownloadStorageManager.isReadable(context, prev.localPath)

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
                    downloadState = if (validLocalFile) DownloadState.DOWNLOADED else DownloadState.NOT_DOWNLOADED,
                    source = SongSource.SUBSONIC
                )
            }

            if (merged.isNotEmpty()) {
                songDao.upsertSongs(merged)
                val keepIds = merged.map { it.id }.toSet()
                existingById.values
                    .filter { it.id !in keepIds }
                    .forEach { removed ->
                        DownloadStorageManager.deleteAudioFile(context, removed.localPath)
                    }
                if (keepIds.size <= 900) {
                    songDao.deleteSubsonicSongsNotIn(keepIds.toList())
                }
            }

            // Reconcile against actual audio files already on disk so nothing ever re-downloads!
            reconcileDownloadsFromDisk()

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

    suspend fun scanDeviceMusic(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            settings.setLocalMediaScanEnabled(true)
            val existingLocal = songDao.getSongsBySource(SongSource.LOCAL).associateBy { it.id }
            val trackedDownloadPaths = songDao.getDownloadedSubsonicSongs()
                .mapNotNull { it.localPath }
                .toSet()

            val scanned = LocalMusicScanner.scanDeviceMediaStore(context, existingLocal)
                .filter { it.localPath !in trackedDownloadPaths }

            val safExisting = existingLocal.values.filter { it.id.startsWith("local_saf_") }
            songDao.deleteSongsBySource(SongSource.LOCAL)
            if (safExisting.isNotEmpty()) {
                songDao.upsertSongs(safExisting)
            }
            if (scanned.isNotEmpty()) {
                songDao.upsertSongs(scanned)
            }
            scanned.size
        }
    }

    suspend fun addAndScanLocalFolder(treeUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            settings.addLocalFolderUri(treeUri.toString())
            val existingLocal = songDao.getSongsBySource(SongSource.LOCAL).associateBy { it.id }
            val scanned = LocalMusicScanner.scanFolderTree(context, treeUri, existingLocal)
            if (scanned.isNotEmpty()) {
                songDao.upsertSongs(scanned)
            }
            scanned.size
        }
    }

    suspend fun rescanAllLocalSources(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val currentSettings = settings.getSettings()
            val existingLocal = songDao.getSongsBySource(SongSource.LOCAL).associateBy { it.id }
            val trackedDownloadPaths = songDao.getDownloadedSubsonicSongs()
                .mapNotNull { it.localPath }
                .toSet()
            val collected = LinkedHashMap<String, SongEntity>()

            if (currentSettings.localMediaScanEnabled) {
                LocalMusicScanner.scanDeviceMediaStore(context, existingLocal)
                    .filter { it.localPath !in trackedDownloadPaths }
                    .forEach { collected[it.id] = it }
            }
            for (uriStr in currentSettings.localFolderUris) {
                runCatching {
                    LocalMusicScanner.scanFolderTree(context, Uri.parse(uriStr), existingLocal).forEach {
                        collected[it.id] = it
                    }
                }
            }

            songDao.deleteSongsBySource(SongSource.LOCAL)
            if (collected.isNotEmpty()) {
                songDao.upsertSongs(collected.values.toList())
            }
            collected.size
        }
    }

    suspend fun removeLocalMusicFromLibrary() = withContext(Dispatchers.IO) {
        songDao.deleteSongsBySource(SongSource.LOCAL)
        settings.clearLocalSources()
    }

    suspend fun toggleStar(song: SongEntity): Boolean = withContext(Dispatchers.IO) {
        val newStarred = !song.starred
        songDao.updateStarred(song.id, newStarred)
        if (!song.isLocalDevice) {
            val config = settings.getSettings().server
            if (config.isConfigured) {
                runCatching { api.setStarred(config, song.id, newStarred) }
            }
        }
        newStarred
    }

    suspend fun deleteLocalSong(songId: String) = withContext(Dispatchers.IO) {
        val song = songDao.getSongById(songId) ?: return@withContext
        if (song.isLocalDevice) {
            songDao.deleteSongById(songId)
            return@withContext
        }
        DownloadStorageManager.deleteAudioFile(context, song.localPath)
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

            if (song.isLocalDevice) return@withContext null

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
        val downloaded = songDao.getDownloadedSubsonicSongs()
        var validCount = 0
        var totalMusicBytes = 0L
        for (song in downloaded) {
            val path = song.localPath ?: continue
            if (DownloadStorageManager.isReadable(context, path)) {
                validCount++
                val bytes = song.downloadedSizeBytes.takeIf { it > 0L }
                    ?: DownloadStorageManager.getFileSize(context, path)
                totalMusicBytes += bytes
            }
        }
        val localCount = songDao.getSongsBySource(SongSource.LOCAL).size
        val coverBytes = folderSize(coverCacheDir)
        val lyricsCount = lyricsDao.getLyricsCount()

        StorageStats(
            downloadedSongsCount = validCount,
            downloadedBytes = totalMusicBytes,
            localDeviceSongsCount = localCount,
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
        val downloaded = songDao.getDownloadedSubsonicSongs()
        for (song in downloaded) {
            DownloadStorageManager.deleteAudioFile(context, song.localPath)
        }
        DownloadStorageManager.legacyPrivateMusicDir(context).listFiles()?.forEach { it.delete() }
        songDao.clearAllSubsonicDownloadMetadata()
    }

    suspend fun clearAllCacheOnly() = withContext(Dispatchers.IO) {
        clearCoverArtCache()
        clearLyricsCache()
    }

    suspend fun disconnectServerOnly() = withContext(Dispatchers.IO) {
        // Keep user's downloaded files in their visible folder unless they explicitly delete them;
        // just disconnect server credentials and remove server DB entries.
        clearLyricsCache()
        playlistDao.deleteAllPlaylistSongs()
        playlistDao.deleteAllPlaylists()
        songDao.deleteSongsBySource(SongSource.SUBSONIC)
        settings.clearServerConfig()
    }

    fun isValidLocalFile(song: SongEntity): Boolean =
        DownloadStorageManager.isReadable(context, song.localPath)

    private fun folderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var size = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) size += f.length()
        }
        return size
    }
}
