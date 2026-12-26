package com.tiktuz.player.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tiktuz.player.TiktuzApp
import com.tiktuz.player.data.StorageStats
import com.tiktuz.player.data.api.ParsedLyrics
import com.tiktuz.player.data.db.DownloadState
import com.tiktuz.player.data.db.PlaylistEntity
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.data.prefs.AppSettings
import com.tiktuz.player.data.prefs.AudioFormat
import com.tiktuz.player.data.prefs.ServerConfig
import com.tiktuz.player.data.prefs.SortOrder
import com.tiktuz.player.download.DownloadProgressState
import com.tiktuz.player.download.DownloadStatusBus
import com.tiktuz.player.download.MusicDownloadService
import com.tiktuz.player.playback.PlayerUiState
import com.tiktuz.player.playback.SleepTimerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) {
    ALL("Todas"),
    FAVORITES("Favoritas"),
    DOWNLOADED("Offline"),
    PLAYLISTS("Playlists")
}

data class LoginUiState(
    val isConnecting: Boolean = false,
    val errorMessage: String? = null
)

data class LyricsUiState(
    val songId: String? = null,
    val isLoading: Boolean = false,
    val lyrics: ParsedLyrics? = null,
    val notFound: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TiktuzApp
    val repository = app.musicRepository
    val playerController = app.playerController
    val sleepTimerManager = app.sleepTimerManager
    val imageLoader = app.imageLoader

    val settings: StateFlow<AppSettings> = repository.settings.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val allSongs: StateFlow<List<SongEntity>> = repository.observeAllSongs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playlists: StateFlow<List<PlaylistEntity>> = repository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playerState: StateFlow<PlayerUiState> = playerController.uiState
    val downloadState: StateFlow<DownloadProgressState> = DownloadStatusBus.state
    val sleepTimerState: StateFlow<SleepTimerState> = sleepTimerManager.state

    private val _selectedTab = MutableStateFlow(LibraryTab.ALL)
    val selectedTab: StateFlow<LibraryTab> = _selectedTab.asStateFlow()

    private val _selectedPlaylist = MutableStateFlow<PlaylistEntity?>(null)
    val selectedPlaylist: StateFlow<PlaylistEntity?> = _selectedPlaylist.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _isMovingFolder = MutableStateFlow(false)
    val isMovingFolder: StateFlow<Boolean> = _isMovingFolder.asStateFlow()

    private val _loginState = MutableStateFlow(LoginUiState())
    val loginState: StateFlow<LoginUiState> = _loginState.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val selectedPlaylistSongs: StateFlow<List<SongEntity>> = _selectedPlaylist
        .flatMapLatest { pl ->
            if (pl == null) flowOf(emptyList()) else repository.observePlaylistSongs(pl.id)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val visibleSongs: StateFlow<List<SongEntity>> = combine(
        allSongs,
        selectedPlaylistSongs,
        _selectedTab,
        _selectedPlaylist,
        combine(_searchQuery, settings) { q, s -> q to s.sortOrder }
    ) { all, plSongs, tab, activePl, (query, sortOrder) ->
        val baseList = when {
            tab == LibraryTab.PLAYLISTS && activePl != null -> plSongs
            tab == LibraryTab.FAVORITES -> all.filter { it.starred }
            tab == LibraryTab.DOWNLOADED -> all.filter { it.isDownloaded }
            else -> all
        }

        val searched = if (query.isBlank()) {
            baseList
        } else {
            val q = query.trim().lowercase()
            baseList.filter {
                it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
            }
        }

        if (tab == LibraryTab.PLAYLISTS && activePl != null) {
            searched
        } else {
            when (sortOrder) {
                SortOrder.RECENT -> searched.sortedByDescending { it.created }
                SortOrder.TITLE_ASC -> searched.sortedBy { it.title.lowercase() }
                SortOrder.ARTIST_ASC -> searched.sortedWith(
                    compareBy({ it.artist.lowercase() }, { it.title.lowercase() })
                )
                SortOrder.DURATION -> searched.sortedByDescending { it.durationSec }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            // Reconcile & migrate existing downloads on startup so updates never re-download!
            repository.reconcileDownloadsFromDisk()
            refreshStorageStats()
        }
        viewModelScope.launch {
            downloadState.collect { st ->
                if (!st.statusMessage.isNullOrBlank()) {
                    _snackbarMessage.value = st.statusMessage
                    DownloadStatusBus.clearMessage()
                    refreshStorageStats()
                }
            }
        }
        viewModelScope.launch {
            playerState.collect { st ->
                if (!st.statusNotice.isNullOrBlank()) {
                    _snackbarMessage.value = st.statusNotice
                    playerController.clearNotice()
                }
            }
        }
    }

    fun selectTab(tab: LibraryTab) {
        _selectedTab.value = tab
        if (tab != LibraryTab.PLAYLISTS) {
            _selectedPlaylist.value = null
        }
    }

    fun openPlaylist(playlist: PlaylistEntity) {
        _selectedPlaylist.value = playlist
    }

    fun closePlaylist() {
        _selectedPlaylist.value = null
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch {
            repository.settings.setSortOrder(order)
        }
    }

    fun connectServer(
        url: String,
        username: String,
        password: String,
        onConnected: () -> Unit = {}
    ) {
        if (url.isBlank() || username.isBlank() || password.isBlank()) {
            _loginState.value = LoginUiState(errorMessage = "Completa URL, usuario y contraseña")
            return
        }
        viewModelScope.launch {
            _loginState.value = LoginUiState(isConnecting = true)
            val cfg = ServerConfig(
                url = url.trim().trimEnd('/'),
                username = username.trim(),
                password = password
            )
            val pingResult = repository.api.ping(cfg)
            pingResult.fold(
                onSuccess = { serverInfo ->
                    repository.settings.saveServerConfig(cfg.url, cfg.username, cfg.password)
                    _loginState.value = LoginUiState(isConnecting = false)
                    _snackbarMessage.value = "Conectado a $serverInfo"
                    onConnected()
                    syncLibrary()
                },
                onFailure = { err ->
                    _loginState.value = LoginUiState(
                        isConnecting = false,
                        errorMessage = err.message ?: "No se pudo conectar al servidor"
                    )
                }
            )
        }
    }

    fun syncAllSources() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            val current = repository.settings.getSettings()
            val hasServer = current.server.isConfigured
            val hasLocal = current.localMediaScanEnabled || current.localFolderUris.isNotEmpty()

            if (!hasServer && !hasLocal) {
                _snackbarMessage.value = "Escanea música de tu teléfono o conecta un servidor primero"
                return@launch
            }

            _isSyncing.value = true
            val parts = ArrayList<String>()

            if (hasServer) {
                repository.syncLibrary().fold(
                    onSuccess = { count -> parts.add("$count del servidor") },
                    onFailure = { err -> parts.add("servidor sin conexión (${err.message ?: "error"})") }
                )
            }
            if (hasLocal) {
                repository.rescanAllLocalSources().onSuccess { count ->
                    parts.add("$count locales")
                }
            }

            _isSyncing.value = false
            refreshStorageStats()
            if (parts.isNotEmpty()) {
                _snackbarMessage.value = "Actualizado: ${parts.joinToString(" · ")}"
            }
        }
    }

    fun syncLibrary() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            val result = repository.syncLibrary()
            _isSyncing.value = false
            result.fold(
                onSuccess = { count ->
                    _snackbarMessage.value = "Biblioteca actualizada: $count canciones"
                    refreshStorageStats()
                },
                onFailure = { err ->
                    _snackbarMessage.value = "No se pudo sincronizar: ${err.message ?: "sin conexión"}"
                }
            )
        }
    }

    fun scanDeviceMusic() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            val result = repository.scanDeviceMusic()
            _isSyncing.value = false
            result.fold(
                onSuccess = { count ->
                    refreshStorageStats()
                    _snackbarMessage.value = if (count > 0) {
                        "Se encontraron $count canciones en tu teléfono"
                    } else {
                        "No se encontró música en el teléfono. Prueba eligiendo una carpeta."
                    }
                },
                onFailure = { err ->
                    _snackbarMessage.value = "Error al escanear: ${err.message ?: "desconocido"}"
                }
            )
        }
    }

    fun addLocalFolder(treeUri: Uri) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            val result = repository.addAndScanLocalFolder(treeUri)
            _isSyncing.value = false
            result.fold(
                onSuccess = { count ->
                    refreshStorageStats()
                    _snackbarMessage.value = if (count > 0) {
                        "Se agregaron $count canciones desde la carpeta"
                    } else {
                        "No se encontraron archivos de audio en esa carpeta"
                    }
                },
                onFailure = { err ->
                    _snackbarMessage.value = "No se pudo leer la carpeta: ${err.message ?: "error"}"
                }
            )
        }
    }

    fun removeLocalMusicFromLibrary() {
        viewModelScope.launch {
            repository.removeLocalMusicFromLibrary()
            refreshStorageStats()
            _snackbarMessage.value = "Música local quitada de Tiktuz (tus archivos siguen intactos)"
        }
    }

    fun playSong(song: SongEntity, fromList: List<SongEntity> = visibleSongs.value) {
        val index = fromList.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        playerController.playSongs(fromList, startIndex = index, shuffle = false)
    }

    fun shuffleVisibleSongs() {
        val list = visibleSongs.value
        if (list.isEmpty()) {
            _snackbarMessage.value = "No hay canciones en esta vista"
            return
        }
        playerController.playSongs(list, startIndex = 0, shuffle = true)
    }

    fun toggleFavorite(song: SongEntity) {
        viewModelScope.launch {
            val newStarred = repository.toggleStar(song)
            playerController.refreshSongInQueue(song.copy(starred = newStarred))
        }
    }

    fun downloadAllLibrary() {
        MusicDownloadService.startDownloadAll(app)
    }

    fun downloadSongs(songs: List<SongEntity>) {
        val ids = songs.filter { !it.isDownloaded && !it.isLocalDevice }.map { it.id }
        if (ids.isEmpty()) {
            _snackbarMessage.value = "Todas estas canciones ya están listas sin conexión"
            return
        }
        MusicDownloadService.startDownloadSongs(app, ids)
    }

    fun downloadSingleSong(song: SongEntity) {
        if (song.isLocalDevice) return
        MusicDownloadService.startDownloadSongs(app, listOf(song.id))
    }

    fun cancelDownloads() {
        MusicDownloadService.cancelDownloads(app)
    }

    fun deleteLocalSong(song: SongEntity) {
        viewModelScope.launch {
            repository.deleteLocalSong(song.id)
            if (!song.isLocalDevice) {
                playerController.refreshSongInQueue(
                    song.copy(
                        localPath = null,
                        downloadedFormat = null,
                        downloadedSizeBytes = 0L,
                        downloadState = DownloadState.NOT_DOWNLOADED
                    )
                )
                _snackbarMessage.value = "Descarga eliminada: ${song.title}"
            } else {
                _snackbarMessage.value = "Quitada de la lista: ${song.title}"
            }
            refreshStorageStats()
        }
    }

    fun loadLyricsForCurrentSong(forceRefresh: Boolean = false) {
        val song = playerState.value.currentSong ?: return
        if (!forceRefresh && _lyricsState.value.songId == song.id && _lyricsState.value.lyrics != null) {
            return
        }
        viewModelScope.launch {
            _lyricsState.value = LyricsUiState(songId = song.id, isLoading = true)
            val parsed = repository.getLyricsForSong(song, forceRefresh = forceRefresh)
            _lyricsState.value = LyricsUiState(
                songId = song.id,
                isLoading = false,
                lyrics = parsed,
                notFound = parsed == null || parsed.lines.isEmpty()
            )
        }
    }

    fun setDownloadFormat(format: AudioFormat) {
        viewModelScope.launch {
            repository.settings.setDownloadFormat(format)
        }
    }

    fun setDownloadBitrate(bitrate: Int) {
        viewModelScope.launch {
            repository.settings.setDownloadBitrate(bitrate)
        }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch {
            repository.settings.setWifiOnlyDownloads(enabled)
        }
    }

    fun setHideCoverArt(hidden: Boolean) {
        viewModelScope.launch {
            repository.settings.setHideCoverArt(hidden)
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = repository.computeStorageStats()
        }
    }

    fun clearCoverArtCache() {
        viewModelScope.launch {
            repository.clearCoverArtCache()
            refreshStorageStats()
            _snackbarMessage.value = "Caché de portadas eliminada"
        }
    }

    fun clearLyricsCache() {
        viewModelScope.launch {
            repository.clearLyricsCache()
            _lyricsState.value = LyricsUiState()
            refreshStorageStats()
            _snackbarMessage.value = "Caché de letras eliminada"
        }
    }

    fun clearAllCacheOnly() {
        viewModelScope.launch {
            repository.clearAllCacheOnly()
            _lyricsState.value = LyricsUiState()
            refreshStorageStats()
            _snackbarMessage.value = "Toda la caché eliminada"
        }
    }

    fun clearAllDownloadedMusic() {
        viewModelScope.launch {
            MusicDownloadService.cancelDownloads(app)
            repository.clearAllDownloadedMusic()
            refreshStorageStats()
            _snackbarMessage.value = "Todas las descargas del servidor fueron eliminadas"
        }
    }

    fun disconnectServer() {
        viewModelScope.launch {
            MusicDownloadService.cancelDownloads(app)
            sleepTimerManager.cancel()
            playerController.stopAndClear()
            repository.disconnectServerOnly()
            _selectedPlaylist.value = null
            _selectedTab.value = LibraryTab.ALL
            _lyricsState.value = LyricsUiState()
            refreshStorageStats()
            _snackbarMessage.value = "Servidor desconectado"
        }
    }

    fun buildCoverUrl(coverArtId: String?, size: Int = 300): String? {
        val currentSettings = settings.value
        if (currentSettings.hideCoverArt || coverArtId.isNullOrBlank()) {
            return null
        }
        if (coverArtId.startsWith("content://")) {
            return coverArtId
        }
        if (!currentSettings.server.isConfigured) {
            return null
        }
        return repository.api.buildCoverArtUrl(currentSettings.server, coverArtId, size)
    }

    fun openDownloadsFolder() {
        val current = settings.value
        val opened = com.tiktuz.player.data.DownloadStorageManager.openDownloadsFolderInFileManager(
            app,
            current.downloadFolderUri
        )
        if (!opened) {
            _snackbarMessage.value = "Tus descargas están en: ${current.downloadFolderLabel}"
        }
    }

    fun changeDownloadFolder(newTreeUri: Uri, moveExistingFiles: Boolean) {
        if (_isMovingFolder.value) return
        viewModelScope.launch {
            _isMovingFolder.value = true
            val result = repository.changeDownloadFolder(newTreeUri, moveExistingFiles)
            _isMovingFolder.value = false
            refreshStorageStats()
            result.fold(
                onSuccess = { res ->
                    _snackbarMessage.value = when {
                        moveExistingFiles && res.failedCount > 0 ->
                            "Carpeta cambiada a ${res.folderLabel}: ${res.movedCount} movidas, ${res.failedCount} con error"
                        moveExistingFiles ->
                            "Listo: ${res.movedCount} canciones movidas a ${res.folderLabel}"
                        res.reconciledCount > 0 ->
                            "Carpeta conectada (${res.folderLabel}): ${res.reconciledCount} canciones detectadas"
                        else ->
                            "Nueva carpeta de descargas: ${res.folderLabel}"
                    }
                },
                onFailure = { err ->
                    _snackbarMessage.value = "No se pudo cambiar la carpeta: ${err.message ?: "error"}"
                }
            )
        }
    }

    fun showNotice(message: String) {
        _snackbarMessage.value = message
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }
}
