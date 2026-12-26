package com.tiktuz.player.data.local

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.tiktuz.player.data.api.SubsonicParser
import com.tiktuz.player.data.db.DownloadState
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.data.db.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LocalMusicScanner {

    private val audioExtensions = setOf(
        "mp3", "opus", "ogg", "oga", "flac", "m4a", "aac", "wav", "wma", "aiff", "aif", "webm"
    )

    private fun formatIsoDate(epochSeconds: Long): String {
        val ms = if (epochSeconds > 1_000_000_000_000L) epochSeconds else epochSeconds * 1000L
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date(ms))
    }

    suspend fun scanDeviceMediaStore(
        context: Context,
        existingById: Map<String, SongEntity>
    ): List<SongEntity> = withContext(Dispatchers.IO) {
        val result = ArrayList<SongEntity>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.RELATIVE_PATH
            )
        } else {
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.DISPLAY_NAME
            )
        }

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 15000"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val displayCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val relPathCol = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    -1
                }

                val albumArtBase = Uri.parse("content://media/external/audio/albumart")

                while (cursor.moveToNext()) {
                    if (relPathCol >= 0) {
                        val relPath = cursor.getString(relPathCol).orEmpty()
                        if (relPath.contains("Music/Tiktuz", ignoreCase = true)) continue
                    }
                    val mediaId = cursor.getLong(idCol)
                    val durationMs = cursor.getLong(durationCol)
                    val size = cursor.getLong(sizeCol)
                    if (durationMs < 5000L && size < 32_768L) continue

                    val displayName = cursor.getString(displayCol).orEmpty()
                    val ext = displayName.substringAfterLast('.', "").lowercase()
                    val rawTitle = cursor.getString(titleCol).orEmpty()
                        .ifBlank { displayName.substringBeforeLast('.') }
                        .ifBlank { "Audio sin título" }
                    val rawArtist = cursor.getString(artistCol).orEmpty()
                        .takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Archivo local"
                    val album = cursor.getString(albumCol).orEmpty()
                        .takeIf { it != "<unknown>" }.orEmpty()
                    val albumId = cursor.getLong(albumIdCol)
                    val dateAdded = cursor.getLong(dateCol)

                    val contentUri = ContentUris.withAppendedId(collection, mediaId)
                    val coverUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBase, albumId).toString()
                    } else {
                        null
                    }
                    val songId = "local_ms_$mediaId"
                    val prev = existingById[songId]

                    result.add(
                        SongEntity(
                            id = songId,
                            title = rawTitle,
                            artist = rawArtist,
                            album = album,
                            durationSec = (durationMs / 1000L).toInt().coerceAtLeast(0),
                            coverArtId = coverUri,
                            starred = prev?.starred ?: false,
                            created = formatIsoDate(dateAdded),
                            sizeBytes = size,
                            suffix = ext.ifBlank { "audio" },
                            localPath = contentUri.toString(),
                            downloadedFormat = ext.ifBlank { "local" },
                            downloadedSizeBytes = size,
                            downloadState = DownloadState.DOWNLOADED,
                            source = SongSource.LOCAL
                        )
                    )
                }
            }
        }
        result
    }

    suspend fun scanFolderTree(
        context: Context,
        treeUri: Uri,
        existingById: Map<String, SongEntity>
    ): List<SongEntity> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val collected = ArrayList<SongEntity>()
        val retriever = MediaMetadataRetriever()
        try {
            walkDirectory(context, root, retriever, existingById, collected, depth = 0)
        } finally {
            runCatching { retriever.release() }
        }
        collected
    }

    private fun walkDirectory(
        context: Context,
        dir: DocumentFile,
        retriever: MediaMetadataRetriever,
        existingById: Map<String, SongEntity>,
        out: MutableList<SongEntity>,
        depth: Int
    ) {
        if (depth > 8 || out.size >= 5000) return
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (doc in files) {
            if (doc.isDirectory) {
                walkDirectory(context, doc, retriever, existingById, out, depth + 1)
            } else if (doc.isFile) {
                val name = doc.name.orEmpty()
                val ext = name.substringAfterLast('.', "").lowercase()
                val mime = doc.type.orEmpty().lowercase()
                if (ext !in audioExtensions && !mime.startsWith("audio/")) continue

                val uri = doc.uri
                val songId = "local_saf_${SubsonicParser.md5Hex(uri.toString()).take(16)}"
                val prev = existingById[songId]

                var title = name.substringBeforeLast('.').ifBlank { "Audio local" }
                var artist = "Carpeta local"
                var album = dir.name.orEmpty()
                var durationSec = 0

                runCatching {
                    retriever.setDataSource(context, uri)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                        ?.takeIf { it.isNotBlank() }?.let { title = it }
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.takeIf { it.isNotBlank() }?.let { artist = it }
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        ?.takeIf { it.isNotBlank() }?.let { album = it }
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()?.let { durationSec = (it / 1000L).toInt().coerceAtLeast(0) }
                }

                val size = doc.length().coerceAtLeast(0L)
                out.add(
                    SongEntity(
                        id = songId,
                        title = title,
                        artist = artist,
                        album = album,
                        durationSec = durationSec,
                        coverArtId = null,
                        starred = prev?.starred ?: false,
                        created = formatIsoDate(doc.lastModified()),
                        sizeBytes = size,
                        suffix = ext.ifBlank { "audio" },
                        localPath = uri.toString(),
                        downloadedFormat = ext.ifBlank { "local" },
                        downloadedSizeBytes = size,
                        downloadState = DownloadState.DOWNLOADED,
                        source = SongSource.LOCAL
                    )
                )
            }
        }
    }
}
