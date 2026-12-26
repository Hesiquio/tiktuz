package com.tiktuz.player

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.tiktuz.player.data.MusicRepository
import com.tiktuz.player.data.api.SubsonicClient
import com.tiktuz.player.data.db.TiktuzDatabase
import com.tiktuz.player.data.prefs.SettingsRepository
import com.tiktuz.player.playback.PlayerController
import com.tiktuz.player.playback.SleepTimerManager
import java.io.File

class TiktuzApp : Application() {

    lateinit var database: TiktuzDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var subsonicClient: SubsonicClient
        private set
    lateinit var imageLoader: ImageLoader
        private set
    lateinit var musicRepository: MusicRepository
        private set
    lateinit var playerController: PlayerController
        private set
    lateinit var sleepTimerManager: SleepTimerManager
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()

        database = TiktuzDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        subsonicClient = SubsonicClient()

        imageLoader = ImageLoader.Builder(this)
            .okHttpClient(subsonicClient.okHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .build()

        musicRepository = MusicRepository(
            context = this,
            database = database,
            settings = settingsRepository,
            api = subsonicClient,
            imageLoader = imageLoader
        )

        sleepTimerManager = SleepTimerManager()
        playerController = PlayerController(
            context = this,
            repository = musicRepository,
            sleepTimerManager = sleepTimerManager
        )
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val downloadChannel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                "Descargas de música",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progreso de descarga de canciones para modo sin conexión"
                setShowBadge(false)
            }
            nm.createNotificationChannel(downloadChannel)
        }
    }

    companion object {
        const val CHANNEL_DOWNLOADS = "tiktuz_downloads"
    }
}
