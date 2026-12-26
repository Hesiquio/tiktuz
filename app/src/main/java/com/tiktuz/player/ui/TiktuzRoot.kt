package com.tiktuz.player.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.tiktuz.player.data.DownloadStorageManager
import com.tiktuz.player.ui.screens.CarModeScreen
import com.tiktuz.player.ui.screens.LibraryScreen
import com.tiktuz.player.ui.screens.LoginScreen
import com.tiktuz.player.ui.screens.NowPlayingScreen
import com.tiktuz.player.ui.screens.SettingsScreen

enum class TiktuzScreen {
    LIBRARY,
    NOW_PLAYING,
    CAR_MODE,
    SETTINGS,
    LOGIN
}

@Composable
fun TiktuzRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val visibleSongs by viewModel.visibleSongs.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val selectedPlaylist by viewModel.selectedPlaylist.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val isMovingFolder by viewModel.isMovingFolder.collectAsState()
    val loginState by viewModel.loginState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val downloadState by viewModel.downloadState.collectAsState()
    val sleepTimerState by viewModel.sleepTimerState.collectAsState()
    val lyricsState by viewModel.lyricsState.collectAsState()
    val storageStats by viewModel.storageStats.collectAsState()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var currentScreen by rememberSaveable { mutableStateOf(TiktuzScreen.LIBRARY) }
    var pendingDownloadFolderUri by remember { mutableStateOf<Uri?>(null) }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.scanDeviceMusic()
        } else {
            viewModel.showNotice("Permiso denegado. También puedes elegir una carpeta manualmente.")
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addLocalFolder(uri)
        }
    }

    val downloadFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            pendingDownloadFolderUri = uri
        }
    }

    val triggerDeviceScan = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            audioPermission
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.scanDeviceMusic()
        } else {
            audioPermissionLauncher.launch(audioPermission)
        }
    }

    val triggerFolderPicker = {
        folderPickerLauncher.launch(null)
    }

    val triggerDownloadFolderPicker = {
        downloadFolderPickerLauncher.launch(null)
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    BackHandler(enabled = currentScreen != TiktuzScreen.LIBRARY || selectedPlaylist != null) {
        when {
            currentScreen != TiktuzScreen.LIBRARY -> currentScreen = TiktuzScreen.LIBRARY
            selectedPlaylist != null -> viewModel.closePlaylist()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (currentScreen) {
            TiktuzScreen.LIBRARY -> {
                val offlineCount = remember(allSongs) { allSongs.count { it.isDownloaded } }
                LibraryScreen(
                    allSongsCount = allSongs.size,
                    offlineSongsCount = offlineCount,
                    visibleSongs = visibleSongs,
                    playlists = playlists,
                    selectedTab = selectedTab,
                    selectedPlaylist = selectedPlaylist,
                    searchQuery = searchQuery,
                    settings = settings,
                    isSyncing = isSyncing,
                    playerState = playerState,
                    downloadState = downloadState,
                    sleepTimerState = sleepTimerState,
                    buildCoverUrl = viewModel::buildCoverUrl,
                    onSelectTab = viewModel::selectTab,
                    onOpenPlaylist = viewModel::openPlaylist,
                    onClosePlaylist = viewModel::closePlaylist,
                    onSearchChange = viewModel::setSearchQuery,
                    onSortChange = viewModel::setSortOrder,
                    onSync = viewModel::syncAllSources,
                    onScanDeviceMusic = triggerDeviceScan,
                    onPickLocalFolder = triggerFolderPicker,
                    onOpenLogin = { currentScreen = TiktuzScreen.LOGIN },
                    onPlaySong = { song -> viewModel.playSong(song) },
                    onShufflePlay = viewModel::shuffleVisibleSongs,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onDownloadAll = viewModel::downloadAllLibrary,
                    onDownloadList = viewModel::downloadSongs,
                    onDownloadSingle = viewModel::downloadSingleSong,
                    onDeleteLocalSong = viewModel::deleteLocalSong,
                    onCancelDownloads = viewModel::cancelDownloads,
                    onOpenNowPlaying = { currentScreen = TiktuzScreen.NOW_PLAYING },
                    onOpenCarMode = { currentScreen = TiktuzScreen.CAR_MODE },
                    onOpenSettings = { currentScreen = TiktuzScreen.SETTINGS },
                    onTogglePlayPause = viewModel.playerController::togglePlayPause,
                    onNext = viewModel.playerController::next
                )
            }

            TiktuzScreen.LOGIN -> {
                LoginScreen(
                    loginState = loginState,
                    onBack = { currentScreen = TiktuzScreen.LIBRARY },
                    onConnect = { url, user, pass ->
                        viewModel.connectServer(url, user, pass) {
                            currentScreen = TiktuzScreen.LIBRARY
                        }
                    }
                )
            }

            TiktuzScreen.NOW_PLAYING -> {
                NowPlayingScreen(
                    playerState = playerState,
                    sleepTimerState = sleepTimerState,
                    lyricsState = lyricsState,
                    settings = settings,
                    buildCoverUrl = viewModel::buildCoverUrl,
                    onBack = { currentScreen = TiktuzScreen.LIBRARY },
                    onOpenCarMode = { currentScreen = TiktuzScreen.CAR_MODE },
                    onTogglePlayPause = viewModel.playerController::togglePlayPause,
                    onNext = viewModel.playerController::next,
                    onPrevious = viewModel.playerController::previous,
                    onSeekTo = viewModel.playerController::seekTo,
                    onToggleShuffle = viewModel.playerController::toggleShuffle,
                    onCycleRepeat = viewModel.playerController::cycleRepeatMode,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onDownloadSong = viewModel::downloadSingleSong,
                    onDeleteLocalSong = viewModel::deleteLocalSong,
                    onPlayFromQueue = viewModel.playerController::playFromQueueIndex,
                    onLoadLyrics = viewModel::loadLyricsForCurrentSong,
                    onStartSleepMinutes = viewModel.sleepTimerManager::startMinutes,
                    onStartSleepEndOfTrack = viewModel.sleepTimerManager::startEndOfTrack,
                    onCancelSleepTimer = viewModel.sleepTimerManager::cancel
                )
            }

            TiktuzScreen.CAR_MODE -> {
                CarModeScreen(
                    playerState = playerState,
                    sleepTimerState = sleepTimerState,
                    onExit = { currentScreen = TiktuzScreen.LIBRARY },
                    onTogglePlayPause = viewModel.playerController::togglePlayPause,
                    onNext = viewModel.playerController::next,
                    onPrevious = viewModel.playerController::previous,
                    onToggleShuffle = viewModel.playerController::toggleShuffle,
                    onShuffleAllFallback = viewModel::shuffleVisibleSongs,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onStartSleepMinutes = viewModel.sleepTimerManager::startMinutes,
                    onStartSleepEndOfTrack = viewModel.sleepTimerManager::startEndOfTrack,
                    onCancelSleepTimer = viewModel.sleepTimerManager::cancel
                )
            }

            TiktuzScreen.SETTINGS -> {
                SettingsScreen(
                    settings = settings,
                    storageStats = storageStats,
                    downloadState = downloadState,
                    isMovingFolder = isMovingFolder,
                    onBack = { currentScreen = TiktuzScreen.LIBRARY },
                    onRefreshStats = viewModel::refreshStorageStats,
                    onScanDeviceMusic = triggerDeviceScan,
                    onPickLocalFolder = triggerFolderPicker,
                    onRemoveLocalMusic = viewModel::removeLocalMusicFromLibrary,
                    onOpenDownloadsFolder = viewModel::openDownloadsFolder,
                    onChangeDownloadsFolder = triggerDownloadFolderPicker,
                    onOpenLogin = { currentScreen = TiktuzScreen.LOGIN },
                    onFormatChange = viewModel::setDownloadFormat,
                    onBitrateChange = viewModel::setDownloadBitrate,
                    onWifiOnlyChange = viewModel::setWifiOnlyDownloads,
                    onHideCoverArtChange = viewModel::setHideCoverArt,
                    onDownloadAll = viewModel::downloadAllLibrary,
                    onCancelDownloads = viewModel::cancelDownloads,
                    onClearCoverCache = viewModel::clearCoverArtCache,
                    onClearLyricsCache = viewModel::clearLyricsCache,
                    onClearAllCache = viewModel::clearAllCacheOnly,
                    onClearAllDownloads = viewModel::clearAllDownloadedMusic,
                    onDisconnectServer = viewModel::disconnectServer
                )
            }
        }

        val chosenFolder = pendingDownloadFolderUri
        if (chosenFolder != null) {
            val label = remember(chosenFolder) {
                DownloadStorageManager.extractFolderDisplayLabel(context, chosenFolder)
            }
            AlertDialog(
                onDismissRequest = { pendingDownloadFolderUri = null },
                title = { Text("Cambiar carpeta de descargas") },
                text = {
                    Text(
                        "Carpeta seleccionada: $label\n\n" +
                            "• \"Mover canciones\": traslada tus canciones ya descargadas a esta nueva carpeta sin volver a bajarlas.\n" +
                            "• \"Solo conectar\": usa esta carpeta (y detecta automáticamente canciones que ya hayas movido ahí)."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingDownloadFolderUri = null
                            viewModel.changeDownloadFolder(chosenFolder, moveExistingFiles = true)
                        }
                    ) {
                        Text("Mover canciones")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            pendingDownloadFolderUri = null
                            viewModel.changeDownloadFolder(chosenFolder, moveExistingFiles = false)
                        }
                    ) {
                        Text("Solo conectar")
                    }
                }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp, start = 12.dp, end = 12.dp)
        )
    }
}
