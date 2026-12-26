package com.tiktuz.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.dp
import com.tiktuz.player.ui.screens.CarModeScreen
import com.tiktuz.player.ui.screens.LibraryScreen
import com.tiktuz.player.ui.screens.LoginScreen
import com.tiktuz.player.ui.screens.NowPlayingScreen
import com.tiktuz.player.ui.screens.SettingsScreen

enum class TiktuzScreen {
    LIBRARY,
    NOW_PLAYING,
    CAR_MODE,
    SETTINGS
}

@Composable
fun TiktuzRoot(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val visibleSongs by viewModel.visibleSongs.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val selectedPlaylist by viewModel.selectedPlaylist.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val loginState by viewModel.loginState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val downloadState by viewModel.downloadState.collectAsState()
    val sleepTimerState by viewModel.sleepTimerState.collectAsState()
    val lyricsState by viewModel.lyricsState.collectAsState()
    val storageStats by viewModel.storageStats.collectAsState()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var currentScreen by rememberSaveable { mutableStateOf(TiktuzScreen.LIBRARY) }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Handle system back navigation cleanly
    BackHandler(enabled = currentScreen != TiktuzScreen.LIBRARY || selectedPlaylist != null) {
        when {
            currentScreen != TiktuzScreen.LIBRARY -> currentScreen = TiktuzScreen.LIBRARY
            selectedPlaylist != null -> viewModel.closePlaylist()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!settings.server.isConfigured) {
            LoginScreen(
                loginState = loginState,
                onConnect = viewModel::connectServer
            )
        } else {
            when (currentScreen) {
                TiktuzScreen.LIBRARY -> {
                    val downloadedCount = remember(allSongs) { allSongs.count { it.isDownloaded } }
                    LibraryScreen(
                        allSongsCount = allSongs.size,
                        downloadedSongsCount = downloadedCount,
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
                        onSync = viewModel::syncLibrary,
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
                        onBack = { currentScreen = TiktuzScreen.LIBRARY },
                        onRefreshStats = viewModel::refreshStorageStats,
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
                        onLogout = {
                            currentScreen = TiktuzScreen.LIBRARY
                            viewModel.logout()
                        }
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 86.dp, start = 12.dp, end = 12.dp)
        )
    }
}
