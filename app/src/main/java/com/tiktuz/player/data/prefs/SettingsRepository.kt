package com.tiktuz.player.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "tiktuz_settings")

enum class AudioFormat(val apiValue: String, val extension: String, val label: String) {
    OPUS("opus", "opus", "Opus (más ligero)"),
    MP3("mp3", "mp3", "MP3 (compatible)");

    companion object {
        fun fromApi(value: String?): AudioFormat =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: OPUS
    }
}

enum class SortOrder(val label: String) {
    RECENT("Recientes"),
    TITLE_ASC("Título A-Z"),
    ARTIST_ASC("Artista A-Z"),
    DURATION("Duración");

    companion object {
        fun fromName(name: String?): SortOrder =
            entries.firstOrNull { it.name == name } ?: RECENT
    }
}

data class ServerConfig(
    val url: String = "",
    val username: String = "",
    val password: String = ""
) {
    val isConfigured: Boolean
        get() = url.isNotBlank() && username.isNotBlank() && password.isNotBlank()
}

data class AppSettings(
    val server: ServerConfig = ServerConfig(),
    val downloadFormat: AudioFormat = AudioFormat.OPUS,
    val downloadBitrate: Int = 96,
    val wifiOnlyDownloads: Boolean = true,
    val hideCoverArt: Boolean = false,
    val sortOrder: SortOrder = SortOrder.RECENT,
    val localFolderUris: Set<String> = emptySet(),
    val localMediaScanEnabled: Boolean = false,
    val downloadFolderUri: String? = null,
    val downloadFolderLabel: String = "Music/Tiktuz"
)

data class PlaybackResumeState(
    val queueIds: List<String> = emptyList(),
    val currentSongId: String? = null,
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = 0
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val USERNAME = stringPreferencesKey("username")
        val PASSWORD = stringPreferencesKey("password")
        val DOWNLOAD_FORMAT = stringPreferencesKey("download_format")
        val DOWNLOAD_BITRATE = intPreferencesKey("download_bitrate")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        val HIDE_COVER_ART = booleanPreferencesKey("hide_cover_art")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val LOCAL_FOLDER_URIS = stringSetPreferencesKey("local_folder_uris")
        val LOCAL_MEDIA_SCAN = booleanPreferencesKey("local_media_scan_enabled")
        val DOWNLOAD_FOLDER_URI = stringPreferencesKey("download_folder_uri")
        val DOWNLOAD_FOLDER_LABEL = stringPreferencesKey("download_folder_label")

        // Resume state
        val RESUME_QUEUE_IDS = stringPreferencesKey("resume_queue_ids")
        val RESUME_SONG_ID = stringPreferencesKey("resume_song_id")
        val RESUME_INDEX = intPreferencesKey("resume_index")
        val RESUME_POSITION_MS = longPreferencesKey("resume_position_ms")
        val RESUME_SHUFFLE = booleanPreferencesKey("resume_shuffle")
        val RESUME_REPEAT = intPreferencesKey("resume_repeat")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            server = ServerConfig(
                url = prefs[Keys.SERVER_URL].orEmpty(),
                username = prefs[Keys.USERNAME].orEmpty(),
                password = prefs[Keys.PASSWORD].orEmpty()
            ),
            downloadFormat = AudioFormat.fromApi(prefs[Keys.DOWNLOAD_FORMAT]),
            downloadBitrate = prefs[Keys.DOWNLOAD_BITRATE] ?: 96,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: true,
            hideCoverArt = prefs[Keys.HIDE_COVER_ART] ?: false,
            sortOrder = SortOrder.fromName(prefs[Keys.SORT_ORDER]),
            localFolderUris = prefs[Keys.LOCAL_FOLDER_URIS] ?: emptySet(),
            localMediaScanEnabled = prefs[Keys.LOCAL_MEDIA_SCAN] ?: false,
            downloadFolderUri = prefs[Keys.DOWNLOAD_FOLDER_URI],
            downloadFolderLabel = prefs[Keys.DOWNLOAD_FOLDER_LABEL] ?: "Music/Tiktuz"
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun saveServerConfig(url: String, username: String, password: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = url.trim().trimEnd('/')
            prefs[Keys.USERNAME] = username.trim()
            prefs[Keys.PASSWORD] = password
        }
    }

    suspend fun clearServerConfig() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.SERVER_URL)
            prefs.remove(Keys.USERNAME)
            prefs.remove(Keys.PASSWORD)
        }
    }

    suspend fun setDownloadFormat(format: AudioFormat) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DOWNLOAD_FORMAT] = format.apiValue
            // Adjust default bitrate nicely if switching format
            val currentBitrate = prefs[Keys.DOWNLOAD_BITRATE] ?: 96
            if (format == AudioFormat.MP3 && currentBitrate < 96) {
                prefs[Keys.DOWNLOAD_BITRATE] = 128
            } else if (format == AudioFormat.OPUS && currentBitrate > 192) {
                prefs[Keys.DOWNLOAD_BITRATE] = 96
            }
        }
    }

    suspend fun setDownloadBitrate(bitrate: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DOWNLOAD_BITRATE] = bitrate
        }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WIFI_ONLY] = enabled
        }
    }

    suspend fun setHideCoverArt(hidden: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.HIDE_COVER_ART] = hidden
        }
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SORT_ORDER] = order.name
        }
    }

    suspend fun addLocalFolderUri(uri: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.LOCAL_FOLDER_URIS] ?: emptySet()
            prefs[Keys.LOCAL_FOLDER_URIS] = current + uri
        }
    }

    suspend fun removeLocalFolderUri(uri: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.LOCAL_FOLDER_URIS] ?: emptySet()
            prefs[Keys.LOCAL_FOLDER_URIS] = current - uri
        }
    }

    suspend fun clearLocalSources() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.LOCAL_FOLDER_URIS)
            prefs[Keys.LOCAL_MEDIA_SCAN] = false
        }
    }

    suspend fun setLocalMediaScanEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LOCAL_MEDIA_SCAN] = enabled
        }
    }

    suspend fun setDownloadFolder(uri: String?, label: String) {
        context.dataStore.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(Keys.DOWNLOAD_FOLDER_URI)
            } else {
                prefs[Keys.DOWNLOAD_FOLDER_URI] = uri
            }
            prefs[Keys.DOWNLOAD_FOLDER_LABEL] = label
        }
    }

    suspend fun savePlaybackResumeState(state: PlaybackResumeState) {
        context.dataStore.edit { prefs ->
            // Cap saved queue to 1500 IDs to keep DataStore compact and fast
            val cappedIds = state.queueIds.take(1500)
            prefs[Keys.RESUME_QUEUE_IDS] = cappedIds.joinToString(",")
            if (state.currentSongId != null) {
                prefs[Keys.RESUME_SONG_ID] = state.currentSongId
            } else {
                prefs.remove(Keys.RESUME_SONG_ID)
            }
            prefs[Keys.RESUME_INDEX] = state.currentIndex
            prefs[Keys.RESUME_POSITION_MS] = state.positionMs.coerceAtLeast(0L)
            prefs[Keys.RESUME_SHUFFLE] = state.shuffleEnabled
            prefs[Keys.RESUME_REPEAT] = state.repeatMode
        }
    }

    suspend fun getPlaybackResumeState(): PlaybackResumeState {
        val prefs = context.dataStore.data.first()
        val rawIds = prefs[Keys.RESUME_QUEUE_IDS].orEmpty()
        val ids = if (rawIds.isBlank()) emptyList() else rawIds.split(",").filter { it.isNotBlank() }
        return PlaybackResumeState(
            queueIds = ids,
            currentSongId = prefs[Keys.RESUME_SONG_ID],
            currentIndex = prefs[Keys.RESUME_INDEX] ?: 0,
            positionMs = prefs[Keys.RESUME_POSITION_MS] ?: 0L,
            shuffleEnabled = prefs[Keys.RESUME_SHUFFLE] ?: false,
            repeatMode = prefs[Keys.RESUME_REPEAT] ?: 0
        )
    }
}
