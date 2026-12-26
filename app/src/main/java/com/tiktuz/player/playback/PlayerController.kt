package com.tiktuz.player.playback

import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.tiktuz.player.data.MusicRepository
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.data.prefs.AppSettings
import com.tiktuz.player.data.prefs.PlaybackResumeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import java.io.File

data class PlayerUiState(
    val currentSong: SongEntity? = null,
    val queue: List<SongEntity> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val isPlayingFromLocalFile: Boolean = false,
    val statusNotice: String? = null
)

class PlayerController(
    private val context: Context,
    private val repository: MusicRepository,
    private val sleepTimerManager: SleepTimerManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controller: MediaController? = null
    private var positionPollingJob: Job? = null
    private var lastPersistedTimeMs = 0L
    private var activeQueue: List<SongEntity> = emptyList()
    private var hasRestoredResumeState = false

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        sleepTimerManager.onTimerExpired = {
            fadeOutAndPause()
        }
        connect()
    }

    private fun connect() {
        scope.launch {
            try {
                val sessionToken = SessionToken(
                    context,
                    ComponentName(context, MusicPlaybackService::class.java)
                )
                val mc = MediaController.Builder(context, sessionToken).buildAsync().await()
                controller = mc
                attachPlayerListener(mc)
                startPositionPolling()
                if (!hasRestoredResumeState && mc.mediaItemCount == 0) {
                    restoreSavedPlaybackState(mc)
                } else {
                    syncStateFromPlayer(mc)
                }
            } catch (_: Exception) {
                // Service may connect on retry when UI triggers playback
            }
        }
    }

    private suspend fun ensureConnected(): MediaController? {
        controller?.let { return it }
        return try {
            val sessionToken = SessionToken(
                context,
                ComponentName(context, MusicPlaybackService::class.java)
            )
            val mc = MediaController.Builder(context, sessionToken).buildAsync().await()
            controller = mc
            attachPlayerListener(mc)
            startPositionPolling()
            mc
        } catch (_: Exception) {
            null
        }
    }

    private fun attachPlayerListener(mc: MediaController) {
        mc.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncStateFromPlayer(mc)
                if (!isPlaying) {
                    persistCurrentPlaybackState()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                syncStateFromPlayer(mc)
                if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_READY) {
                    persistCurrentPlaybackState()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    sleepTimerManager.notifyTrackTransition()
                }
                syncStateFromPlayer(mc)
                persistCurrentPlaybackState()

                // Soft scrobble to Navidrome when online (only for server tracks)
                val songId = mediaItem?.mediaId
                if (!songId.isNullOrBlank() && !songId.startsWith("local_") && isNetworkAvailable()) {
                    scope.launch(Dispatchers.IO) {
                        val cfg = repository.settings.getSettings().server
                        if (cfg.isConfigured) {
                            repository.api.scrobble(cfg, songId)
                        }
                    }
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                syncStateFromPlayer(mc)
                persistCurrentPlaybackState()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                syncStateFromPlayer(mc)
                persistCurrentPlaybackState()
            }

            override fun onPlayerError(error: PlaybackException) {
                val msg = if (!isNetworkAvailable()) {
                    "Sin conexión. Descarga esta canción para escucharla sin Wi-Fi."
                } else {
                    "No se pudo reproducir la canción (${error.errorCodeName})"
                }
                _uiState.update { it.copy(statusNotice = msg, isPlaying = false, isBuffering = false) }
                // If in a queue with other downloaded tracks while offline, try skipping once
                if (mc.hasNextMediaItem() && !isNetworkAvailable()) {
                    val nextIdx = mc.nextMediaItemIndex
                    val nextSong = activeQueue.getOrNull(nextIdx)
                    if (nextSong != null && repository.isValidLocalFile(nextSong)) {
                        mc.seekTo(nextIdx, 0L)
                        mc.prepare()
                        mc.play()
                    }
                }
            }
        })
    }

    private fun startPositionPolling() {
        positionPollingJob?.cancel()
        positionPollingJob = scope.launch {
            while (true) {
                val mc = controller
                if (mc != null && mc.mediaItemCount > 0) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.takeIf { it > 0L }
                        ?: (_uiState.value.currentSong?.durationSec?.toLong()?.times(1000L) ?: 0L)
                    _uiState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = mc.isPlaying,
                            isBuffering = mc.playbackState == Player.STATE_BUFFERING
                        )
                    }
                    val now = System.currentTimeMillis()
                    if (mc.isPlaying && now - lastPersistedTimeMs >= 5000L) {
                        lastPersistedTimeMs = now
                        persistCurrentPlaybackState()
                    }
                }
                delay(500L)
            }
        }
    }

    private fun syncStateFromPlayer(mc: MediaController) {
        val index = mc.currentMediaItemIndex
        val currentId = mc.currentMediaItem?.mediaId
        val song = activeQueue.getOrNull(index)?.takeIf { it.id == currentId }
            ?: activeQueue.firstOrNull { it.id == currentId }
        val isLocal = song != null && repository.isValidLocalFile(song)
        val dur = mc.duration.takeIf { it > 0L }
            ?: (song?.durationSec?.toLong()?.times(1000L) ?: 0L)

        _uiState.update {
            it.copy(
                currentSong = song,
                queue = activeQueue,
                currentIndex = if (index in activeQueue.indices) index else -1,
                isPlaying = mc.isPlaying,
                isBuffering = mc.playbackState == Player.STATE_BUFFERING,
                positionMs = mc.currentPosition.coerceAtLeast(0L),
                durationMs = dur,
                shuffleEnabled = mc.shuffleModeEnabled,
                repeatMode = mc.repeatMode,
                isPlayingFromLocalFile = isLocal
            )
        }
    }

    private suspend fun restoreSavedPlaybackState(mc: MediaController) {
        hasRestoredResumeState = true
        val saved = repository.settings.getPlaybackResumeState()
        if (saved.queueIds.isEmpty()) return

        val restoredSongs = repository.getSongsByIds(saved.queueIds)
        if (restoredSongs.isEmpty()) return

        val settings = repository.settings.getSettings()
        val resolvedIndex = saved.currentSongId?.let { targetId ->
            restoredSongs.indexOfFirst { it.id == targetId }.takeIf { it >= 0 }
        } ?: saved.currentIndex.coerceIn(0, restoredSongs.lastIndex)

        activeQueue = restoredSongs
        val mediaItems = restoredSongs.map { buildMediaItem(it, settings) }
        mc.setMediaItems(mediaItems, resolvedIndex, saved.positionMs.coerceAtLeast(0L))
        mc.shuffleModeEnabled = saved.shuffleEnabled
        mc.repeatMode = saved.repeatMode
        mc.prepare()
        syncStateFromPlayer(mc)
    }

    fun persistCurrentPlaybackState() {
        val mc = controller ?: return
        if (activeQueue.isEmpty()) return
        val index = mc.currentMediaItemIndex.coerceIn(0, activeQueue.lastIndex)
        val currentSongId = mc.currentMediaItem?.mediaId ?: activeQueue.getOrNull(index)?.id
        val pos = mc.currentPosition.coerceAtLeast(0L)
        val state = PlaybackResumeState(
            queueIds = activeQueue.map { it.id },
            currentSongId = currentSongId,
            currentIndex = index,
            positionMs = pos,
            shuffleEnabled = mc.shuffleModeEnabled,
            repeatMode = mc.repeatMode
        )
        scope.launch(Dispatchers.IO) {
            repository.settings.savePlaybackResumeState(state)
        }
    }

    fun playSongs(songs: List<SongEntity>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        scope.launch {
            val mc = ensureConnected() ?: return@launch
            val settings = repository.settings.getSettings()
            val online = isNetworkAvailable()

            val effectiveList: List<SongEntity>
            val effectiveIndex: Int

            if (!online) {
                val tapped = songs.getOrNull(startIndex)
                val downloadedOnly = songs.filter { repository.isValidLocalFile(it) }
                if (downloadedOnly.isEmpty()) {
                    _uiState.update {
                        it.copy(statusNotice = "Sin conexión y sin canciones descargadas en esta lista.")
                    }
                    return@launch
                }
                if (!shuffle && tapped != null && !repository.isValidLocalFile(tapped)) {
                    _uiState.update {
                        it.copy(statusNotice = "Sin Wi-Fi: \"${tapped.title}\" no está descargada.")
                    }
                    return@launch
                }
                effectiveList = downloadedOnly
                effectiveIndex = if (shuffle) {
                    (downloadedOnly.indices).random()
                } else {
                    downloadedOnly.indexOfFirst { it.id == tapped?.id }.coerceAtLeast(0)
                }
            } else {
                effectiveList = songs
                effectiveIndex = if (shuffle) {
                    (songs.indices).random()
                } else {
                    startIndex.coerceIn(0, songs.lastIndex)
                }
            }

            activeQueue = effectiveList
            val mediaItems = effectiveList.map { buildMediaItem(it, settings) }
            mc.shuffleModeEnabled = shuffle
            mc.setMediaItems(mediaItems, effectiveIndex, 0L)
            mc.prepare()
            mc.play()
            syncStateFromPlayer(mc)
            persistCurrentPlaybackState()
        }
    }

    fun playFromQueueIndex(index: Int) {
        val mc = controller ?: return
        if (index !in activeQueue.indices) return
        mc.seekTo(index, 0L)
        mc.play()
        syncStateFromPlayer(mc)
        persistCurrentPlaybackState()
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
            persistCurrentPlaybackState()
        } else {
            if (mc.playbackState == Player.STATE_IDLE && mc.mediaItemCount > 0) {
                mc.prepare()
            }
            mc.play()
        }
        syncStateFromPlayer(mc)
    }

    fun next() {
        val mc = controller ?: return
        if (mc.hasNextMediaItem()) {
            mc.seekToNextMediaItem()
            mc.play()
        } else if (activeQueue.isNotEmpty()) {
            mc.seekTo(0, 0L)
            mc.play()
        }
        syncStateFromPlayer(mc)
        persistCurrentPlaybackState()
    }

    fun previous() {
        val mc = controller ?: return
        if (mc.currentPosition > 3500L) {
            mc.seekTo(0L)
        } else if (mc.hasPreviousMediaItem()) {
            mc.seekToPreviousMediaItem()
        } else if (activeQueue.isNotEmpty()) {
            mc.seekTo(activeQueue.lastIndex, 0L)
        }
        mc.play()
        syncStateFromPlayer(mc)
        persistCurrentPlaybackState()
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        mc.seekTo(positionMs.coerceAtLeast(0L))
        _uiState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
        persistCurrentPlaybackState()
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        mc.shuffleModeEnabled = !mc.shuffleModeEnabled
        syncStateFromPlayer(mc)
        persistCurrentPlaybackState()
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        mc.repeatMode = when (mc.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        syncStateFromPlayer(mc)
        persistCurrentPlaybackState()
    }

    fun refreshSongInQueue(updated: SongEntity) {
        var changed = false
        activeQueue = activeQueue.map {
            if (it.id == updated.id) {
                changed = true
                updated
            } else {
                it
            }
        }
        if (changed) {
            _uiState.update { state ->
                val cur = if (state.currentSong?.id == updated.id) updated else state.currentSong
                state.copy(
                    currentSong = cur,
                    queue = activeQueue,
                    isPlayingFromLocalFile = cur != null && repository.isValidLocalFile(cur)
                )
            }
        }
    }

    fun clearNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun stopAndClear() {
        val mc = controller
        mc?.stop()
        mc?.clearMediaItems()
        activeQueue = emptyList()
        _uiState.value = PlayerUiState()
    }

    private suspend fun fadeOutAndPause() {
        val mc = controller ?: return
        if (!mc.isPlaying) return
        val steps = 10
        for (i in steps downTo 1) {
            mc.volume = i / steps.toFloat()
            delay(180L)
        }
        mc.pause()
        mc.volume = 1.0f
        persistCurrentPlaybackState()
        syncStateFromPlayer(mc)
        _uiState.update { it.copy(statusNotice = "Temporizador finalizado — reproducción pausada") }
    }

    private fun buildMediaItem(song: SongEntity, settings: AppSettings): MediaItem {
        val localValid = repository.isValidLocalFile(song)
        val uri = if (localValid) {
            val path = song.localPath!!
            if (path.startsWith("content://")) {
                Uri.parse(path)
            } else {
                Uri.fromFile(File(path))
            }
        } else {
            Uri.parse(
                repository.api.buildStreamUrl(
                    config = settings.server,
                    songId = song.id,
                    format = settings.downloadFormat,
                    maxBitRate = settings.downloadBitrate
                )
            )
        }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)

        if (!settings.hideCoverArt && !song.coverArtId.isNullOrBlank()) {
            if (song.coverArtId.startsWith("content://")) {
                metadataBuilder.setArtworkUri(Uri.parse(song.coverArtId))
            } else if (settings.server.isConfigured) {
                metadataBuilder.setArtworkUri(
                    Uri.parse(repository.api.buildCoverArtUrl(settings.server, song.coverArtId, 500))
                )
            }
        }

        return MediaItem.Builder()
            .setMediaId(song.id)
            .setUri(uri)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
