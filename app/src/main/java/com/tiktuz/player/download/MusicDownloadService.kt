package com.tiktuz.player.download

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tiktuz.player.MainActivity
import com.tiktuz.player.TiktuzApp
import com.tiktuz.player.data.DownloadStorageManager
import com.tiktuz.player.data.db.DownloadState
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.data.prefs.AudioFormat
import com.tiktuz.player.data.prefs.ServerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

data class DownloadProgressState(
    val isDownloading: Boolean = false,
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val currentTitle: String = "",
    val formatLabel: String = "OPUS",
    val statusMessage: String? = null
)

object DownloadStatusBus {
    private val _state = MutableStateFlow(DownloadProgressState())
    val state: StateFlow<DownloadProgressState> = _state.asStateFlow()

    fun update(block: (DownloadProgressState) -> DownloadProgressState) {
        _state.update(block)
    }

    fun clearMessage() {
        _state.update { it.copy(statusMessage = null) }
    }
}

class MusicDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                activeJob?.cancel()
                serviceScope.launch {
                    val app = application as TiktuzApp
                    app.database.songDao().resetInProgressDownloads()
                    DownloadStatusBus.update {
                        DownloadProgressState(statusMessage = "Descarga cancelada")
                    }
                    stopForegroundAndSelf()
                }
            }

            ACTION_DOWNLOAD_ALL -> {
                startDownloadBatch(songIds = null)
            }

            ACTION_DOWNLOAD_IDS -> {
                val ids = intent.getStringArrayListExtra(EXTRA_SONG_IDS).orEmpty()
                if (ids.isNotEmpty()) {
                    startDownloadBatch(songIds = ids)
                } else {
                    stopForegroundAndSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startDownloadBatch(songIds: List<String>?) {
        activeJob?.cancel()
        val notification = buildNotification(
            title = "Preparando descargas...",
            content = "Verificando archivos ya descargados",
            progress = 0,
            max = 0
        )
        startForegroundCompat(notification)

        activeJob = serviceScope.launch {
            val app = application as TiktuzApp
            val repo = app.musicRepository
            val songDao = app.database.songDao()
            val settings = app.settingsRepository.getSettings()

            if (!settings.server.isConfigured) {
                DownloadStatusBus.update {
                    DownloadProgressState(statusMessage = "Configura tu servidor primero")
                }
                stopForegroundAndSelf()
                return@launch
            }

            if (settings.wifiOnlyDownloads && !isOnWifi()) {
                DownloadStatusBus.update {
                    DownloadProgressState(
                        statusMessage = "Solo Wi-Fi activado. Conéctate a Wi-Fi o cambia la opción en Configuración."
                    )
                }
                stopForegroundAndSelf()
                return@launch
            }

            // Reconcile existing files on disk first so already-downloaded songs are NEVER downloaded again!
            repo.reconcileDownloadsFromDisk()

            val targets: List<SongEntity> = if (songIds == null) {
                repo.getNotDownloadedSongs().filter { !repo.isValidLocalFile(it) }
            } else {
                repo.getSongsByIds(songIds).filter { !it.isLocalDevice && !repo.isValidLocalFile(it) }
            }

            if (targets.isEmpty()) {
                DownloadStatusBus.update {
                    DownloadProgressState(statusMessage = "Todas esas canciones ya están descargadas")
                }
                stopForegroundAndSelf()
                return@launch
            }

            val format = settings.downloadFormat
            val bitrate = settings.downloadBitrate
            val customFolderUri = settings.downloadFolderUri
            val formatSummary = "${format.apiValue.uppercase()} ${bitrate}k"

            targets.forEach { songDao.updateDownloadState(it.id, DownloadState.QUEUED) }

            val total = targets.size
            val completed = AtomicInteger(0)
            val failed = AtomicInteger(0)
            val wifiStopped = AtomicInteger(0)

            DownloadStatusBus.update {
                DownloadProgressState(
                    isDownloading = true,
                    totalCount = total,
                    completedCount = 0,
                    failedCount = 0,
                    currentTitle = targets.first().title,
                    formatLabel = formatSummary,
                    statusMessage = null
                )
            }

            val semaphore = Semaphore(3)
            try {
                targets.map { song ->
                    async {
                        semaphore.withPermit {
                            if (settings.wifiOnlyDownloads && !isOnWifi()) {
                                wifiStopped.incrementAndGet()
                                songDao.updateDownloadState(song.id, DownloadState.NOT_DOWNLOADED)
                                return@withPermit
                            }

                            songDao.updateDownloadState(song.id, DownloadState.DOWNLOADING)
                            DownloadStatusBus.update {
                                it.copy(currentTitle = song.title)
                            }
                            updateNotification(
                                title = "Descargando ($formatSummary)",
                                content = "${completed.get()}/$total · ${song.title}",
                                progress = completed.get(),
                                max = total
                            )

                            val ok = downloadSingleSong(
                                song = song,
                                serverConfig = settings.server,
                                format = format,
                                bitrate = bitrate,
                                customFolderUri = customFolderUri
                            )
                            if (ok) {
                                completed.incrementAndGet()
                            } else {
                                failed.incrementAndGet()
                                songDao.updateDownloadState(song.id, DownloadState.FAILED)
                            }

                            val doneCount = completed.get()
                            DownloadStatusBus.update {
                                it.copy(
                                    completedCount = doneCount,
                                    failedCount = failed.get()
                                )
                            }
                            updateNotification(
                                title = "Descargando ($formatSummary)",
                                content = "$doneCount/$total canciones listas",
                                progress = doneCount,
                                max = total
                            )
                        }
                    }
                }.awaitAll()

                val finalMsg = when {
                    wifiStopped.get() > 0 ->
                        "Pausado: perdiste Wi-Fi (${completed.get()}/$total descargadas)"
                    failed.get() > 0 ->
                        "Descarga terminada: ${completed.get()} listas, ${failed.get()} con error"
                    else ->
                        "Listo: ${completed.get()} canciones guardadas en ${settings.downloadFolderLabel}"
                }

                DownloadStatusBus.update {
                    DownloadProgressState(
                        isDownloading = false,
                        totalCount = total,
                        completedCount = completed.get(),
                        failedCount = failed.get(),
                        formatLabel = formatSummary,
                        statusMessage = finalMsg
                    )
                }
            } catch (_: CancellationException) {
                songDao.resetInProgressDownloads()
            } finally {
                stopForegroundAndSelf()
            }
        }
    }

    private suspend fun downloadSingleSong(
        song: SongEntity,
        serverConfig: ServerConfig,
        format: AudioFormat,
        bitrate: Int,
        customFolderUri: String?
    ): Boolean {
        val app = application as TiktuzApp
        val repo = app.musicRepository
        val songDao = app.database.songDao()

        val url = repo.api.buildStreamUrl(serverConfig, song.id, format, bitrate)
        val safeId = DownloadStorageManager.legacySafeId(song.id)
        val tempFile = File(repo.tempDownloadDir, "${safeId}.${format.extension}.tmp")

        return try {
            val request = Request.Builder().url(url).get().build()
            repo.api.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("json") || contentType.contains("xml") || contentType.contains("html")) {
                    throw IOException("El servidor devolvió error en lugar de audio ($contentType)")
                }
                val body = response.body ?: throw IOException("Respuesta vacía")
                tempFile.outputStream().use { out ->
                    body.byteStream().use { input ->
                        input.copyTo(out, bufferSize = 16 * 1024)
                    }
                }
            }

            if (!tempFile.exists() || tempFile.length() < 1024L) {
                tempFile.delete()
                return false
            }

            val saved = DownloadStorageManager.saveDownloadedTempFile(
                context = this,
                tempFile = tempFile,
                song = song,
                extension = format.extension,
                customFolderUri = customFolderUri
            )
            tempFile.delete()

            songDao.updateDownloadInfo(
                songId = song.id,
                localPath = saved.pathOrUri,
                format = format.apiValue,
                sizeBytes = saved.sizeBytes,
                state = DownloadState.DOWNLOADED
            )
            songDao.getSongById(song.id)?.let { updated ->
                app.playerController.refreshSongInQueue(updated)
            }
            true
        } catch (_: Exception) {
            tempFile.delete()
            false
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, content: String, progress: Int, max: Int) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(title, content, progress, max))
    }

    private fun buildNotification(
        title: String,
        content: String,
        progress: Int,
        max: Int
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, MusicDownloadService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPending = PendingIntent.getService(
            this,
            2,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, TiktuzApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max, progress, max == 0)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancelar", cancelPending)
            .build()
    }

    private fun stopForegroundAndSelf() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 2042
        private const val ACTION_DOWNLOAD_ALL = "com.tiktuz.player.DOWNLOAD_ALL"
        private const val ACTION_DOWNLOAD_IDS = "com.tiktuz.player.DOWNLOAD_IDS"
        private const val ACTION_CANCEL = "com.tiktuz.player.DOWNLOAD_CANCEL"
        private const val EXTRA_SONG_IDS = "song_ids"

        fun startDownloadAll(context: Context) {
            val intent = Intent(context, MusicDownloadService::class.java).apply {
                action = ACTION_DOWNLOAD_ALL
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startDownloadSongs(context: Context, songIds: List<String>) {
            val intent = Intent(context, MusicDownloadService::class.java).apply {
                action = ACTION_DOWNLOAD_IDS
                putStringArrayListExtra(EXTRA_SONG_IDS, ArrayList(songIds))
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelDownloads(context: Context) {
            val intent = Intent(context, MusicDownloadService::class.java).apply {
                action = ACTION_CANCEL
            }
            context.startService(intent)
        }
    }
}
