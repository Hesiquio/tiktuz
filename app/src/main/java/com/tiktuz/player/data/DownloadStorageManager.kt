package com.tiktuz.player.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.tiktuz.player.data.db.SongEntity
import java.io.File
import java.io.InputStream
import java.text.Normalizer

data class SavedAudioFile(
    val pathOrUri: String,
    val format: String,
    val sizeBytes: Long
)

data class IndexedAudioEntry(
    val pathOrUri: String,
    val baseNameNormalized: String,
    val legacyIdCandidate: String?,
    val extension: String,
    val sizeBytes: Long
)

object DownloadStorageManager {

    const val DEFAULT_SUBFOLDER = "Tiktuz"
    const val DEFAULT_DISPLAY_LABEL = "Music/Tiktuz"

    fun legacyPrivateMusicDir(context: Context): File =
        File(context.filesDir, "music").apply { mkdirs() }

    fun legacySafeId(songId: String): String =
        songId.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    fun buildCleanBaseName(artist: String, title: String): String {
        val raw = "${artist.trim()} - ${title.trim()}"
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.')
            .take(120)
        return cleaned.ifBlank { "cancion" }
    }

    fun normalizeMatchKey(name: String): String {
        val noExt = name.substringBeforeLast('.')
        val nfd = Normalizer.normalize(noExt, Normalizer.Form.NFD)
        return nfd
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase()
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
    }

    fun mimeTypeForExtension(extension: String): String {
        val ext = extension.lowercase()
        return when (ext) {
            "mp3" -> "audio/mpeg"
            "opus" -> MimeTypeMap.getSingleton().getMimeTypeFromExtension("opus")
                ?.takeIf { it.startsWith("audio/") } ?: "audio/ogg"
            "ogg", "oga" -> "audio/ogg"
            "flac" -> "audio/flac"
            "m4a" -> "audio/mp4"
            else -> "audio/*"
        }
    }

    fun extractFolderDisplayLabel(context: Context, treeUri: Uri): String {
        val doc = DocumentFile.fromTreeUri(context, treeUri)
        val docName = doc?.name?.takeIf { it.isNotBlank() }
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        return when {
            !docId.isNullOrBlank() && docId.startsWith("primary:") ->
                docId.removePrefix("primary:").ifBlank { "Almacenamiento interno" }
            !docName.isNullOrBlank() -> docName
            else -> "Carpeta personalizada"
        }
    }

    /**
     * Checks if a stored pathOrUri (filesystem path or content:// URI) still exists and has > 1 KB.
     */
    fun isReadable(context: Context, pathOrUri: String?): Boolean {
        if (pathOrUri.isNullOrBlank()) return false
        return if (pathOrUri.startsWith("content://")) {
            runCatching {
                val uri = Uri.parse(pathOrUri)
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length != 0L
                } ?: false
            }.getOrDefault(false)
        } else {
            val f = File(pathOrUri)
            f.exists() && f.length() > 1024L
        }
    }

    fun openInputStream(context: Context, pathOrUri: String): InputStream? {
        return if (pathOrUri.startsWith("content://")) {
            context.contentResolver.openInputStream(Uri.parse(pathOrUri))
        } else {
            val f = File(pathOrUri)
            if (f.exists()) f.inputStream() else null
        }
    }

    fun getFileSize(context: Context, pathOrUri: String): Long {
        if (pathOrUri.startsWith("content://")) {
            return runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(pathOrUri), "r")?.use {
                    it.length.coerceAtLeast(0L)
                } ?: 0L
            }.getOrDefault(0L)
        }
        return File(pathOrUri).takeIf { it.exists() }?.length() ?: 0L
    }

    fun deleteAudioFile(context: Context, pathOrUri: String?) {
        if (pathOrUri.isNullOrBlank()) return
        runCatching {
            if (pathOrUri.startsWith("content://")) {
                val uri = Uri.parse(pathOrUri)
                // Try DocumentFile first (SAF), then ContentResolver.delete (MediaStore)
                val deletedByDoc = runCatching {
                    DocumentFile.fromSingleUri(context, uri)?.delete() == true
                }.getOrDefault(false)
                if (!deletedByDoc) {
                    context.contentResolver.delete(uri, null, null)
                }
            } else {
                File(pathOrUri).delete()
            }
        }
    }

    /**
     * Saves a temporary downloaded audio file into either the user's custom SAF folder
     * or the default visible public Music/Tiktuz folder (survives app updates & reinstalls!).
     */
    fun saveDownloadedTempFile(
        context: Context,
        tempFile: File,
        song: SongEntity,
        extension: String,
        customFolderUri: String?
    ): SavedAudioFile {
        val baseName = buildCleanBaseName(song.artist, song.title)
        val fileName = "$baseName.$extension"
        val sizeBytes = tempFile.length()

        // 1. Custom user-chosen SAF folder
        if (!customFolderUri.isNullOrBlank()) {
            val saved = saveToSafFolder(context, Uri.parse(customFolderUri), tempFile, fileName, extension)
            if (saved != null) return saved
        }

        // 2. Default public visible Music/Tiktuz folder
        val publicSaved = saveToPublicMusicTiktuz(context, tempFile, song, fileName, extension)
        if (publicSaved != null) return publicSaved

        // 3. Fallback to private app music dir if storage is unavailable
        val fallbackDir = legacyPrivateMusicDir(context)
        val safeTarget = File(fallbackDir, "${legacySafeId(song.id)}.$extension")
        if (safeTarget.exists()) safeTarget.delete()
        tempFile.copyTo(safeTarget, overwrite = true)
        return SavedAudioFile(
            pathOrUri = safeTarget.absolutePath,
            format = extension,
            sizeBytes = safeTarget.length().coerceAtLeast(sizeBytes)
        )
    }

    private fun saveToSafFolder(
        context: Context,
        treeUri: Uri,
        sourceFile: File,
        fileName: String,
        extension: String
    ): SavedAudioFile? {
        return runCatching {
            val dir = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            if (!dir.canWrite()) return null

            // Replace any existing file with same base name (even different extension)
            val baseNorm = normalizeMatchKey(fileName)
            dir.listFiles().firstOrNull { existing ->
                existing.isFile && normalizeMatchKey(existing.name.orEmpty()) == baseNorm
            }?.delete()

            val mime = mimeTypeForExtension(extension)
            val created = dir.createFile(mime, fileName) ?: return null
            context.contentResolver.openOutputStream(created.uri, "w")?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out, 16 * 1024)
                }
            } ?: return null

            SavedAudioFile(
                pathOrUri = created.uri.toString(),
                format = extension,
                sizeBytes = sourceFile.length()
            )
        }.getOrNull()
    }

    private fun saveToPublicMusicTiktuz(
        context: Context,
        sourceFile: File,
        song: SongEntity,
        fileName: String,
        extension: String
    ): SavedAudioFile? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return runCatching {
                val resolver = context.contentResolver
                val relativePath = "${Environment.DIRECTORY_MUSIC}/$DEFAULT_SUBFOLDER/"
                val mime = mimeTypeForExtension(extension)

                // Delete any older duplicate with same DISPLAY_NAME in Music/Tiktuz
                runCatching {
                    resolver.delete(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        "${MediaStore.Audio.Media.RELATIVE_PATH} = ? AND ${MediaStore.Audio.Media.DISPLAY_NAME} = ?",
                        arrayOf(relativePath, fileName)
                    )
                }

                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
                    put(MediaStore.Audio.Media.TITLE, song.title)
                    put(MediaStore.Audio.Media.ARTIST, song.artist)
                    put(MediaStore.Audio.Media.ALBUM, song.album.ifBlank { DEFAULT_SUBFOLDER })
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }

                val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                try {
                    resolver.openOutputStream(itemUri, "w")?.use { out ->
                        sourceFile.inputStream().use { input ->
                            input.copyTo(out, 16 * 1024)
                        }
                    } ?: throw IllegalStateException("No output stream")

                    val doneValues = ContentValues().apply {
                        put(MediaStore.Audio.Media.IS_PENDING, 0)
                    }
                    resolver.update(itemUri, doneValues, null, null)

                    SavedAudioFile(
                        pathOrUri = itemUri.toString(),
                        format = extension,
                        sizeBytes = sourceFile.length()
                    )
                } catch (e: Exception) {
                    resolver.delete(itemUri, null, null)
                    throw e
                }
            }.getOrNull()
        } else {
            return runCatching {
                @Suppress("DEPRECATION")
                val pubDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    DEFAULT_SUBFOLDER
                )
                if (!pubDir.exists()) pubDir.mkdirs()
                val target = File(pubDir, fileName)
                if (target.exists()) target.delete()
                sourceFile.copyTo(target, overwrite = true)
                SavedAudioFile(
                    pathOrUri = target.absolutePath,
                    format = extension,
                    sizeBytes = target.length()
                )
            }.getOrNull()
        }
    }

    /**
     * Scans all download locations (custom SAF folder, public Music/Tiktuz, and legacy private dir)
     * so Tiktuz can automatically reconcile songs on disk and NEVER re-download them!
     */
    fun indexAllExistingDownloads(
        context: Context,
        customFolderUri: String?
    ): List<IndexedAudioEntry> {
        val entries = ArrayList<IndexedAudioEntry>()
        val audioExts = setOf("opus", "mp3", "ogg", "oga", "flac", "m4a", "aac")

        // 1. Custom SAF folder (highest priority if set)
        if (!customFolderUri.isNullOrBlank()) {
            runCatching {
                val dir = DocumentFile.fromTreeUri(context, Uri.parse(customFolderUri))
                dir?.listFiles()?.forEach { doc ->
                    if (doc.isFile) {
                        val name = doc.name.orEmpty()
                        val ext = name.substringAfterLast('.', "").lowercase()
                        val size = doc.length()
                        if (ext in audioExts && size > 1024L) {
                            entries.add(
                                IndexedAudioEntry(
                                    pathOrUri = doc.uri.toString(),
                                    baseNameNormalized = normalizeMatchKey(name),
                                    legacyIdCandidate = name.substringBeforeLast('.'),
                                    extension = ext,
                                    sizeBytes = size
                                )
                            )
                        }
                    }
                }
            }
        }

        // 2. Public Music/Tiktuz via MediaStore (API 29+) or File (API 26-28)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val projection = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.SIZE,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST
                )
                val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("%${Environment.DIRECTORY_MUSIC}/$DEFAULT_SUBFOLDER%")
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    null
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol).orEmpty()
                        val size = cursor.getLong(sizeCol)
                        val ext = name.substringAfterLast('.', "").lowercase()
                        if (ext !in audioExts || size <= 1024L) continue
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id
                        ).toString()
                        entries.add(
                            IndexedAudioEntry(
                                pathOrUri = uri,
                                baseNameNormalized = normalizeMatchKey(name),
                                legacyIdCandidate = name.substringBeforeLast('.'),
                                extension = ext,
                                sizeBytes = size
                            )
                        )
                        // Also index by MediaStore artist - title tags if filename was renamed
                        val title = cursor.getString(titleCol).orEmpty()
                        val artist = cursor.getString(artistCol).orEmpty()
                        if (title.isNotBlank() && artist.isNotBlank()) {
                            val tagKey = normalizeMatchKey("$artist - $title")
                            if (tagKey != normalizeMatchKey(name)) {
                                entries.add(
                                    IndexedAudioEntry(
                                        pathOrUri = uri,
                                        baseNameNormalized = tagKey,
                                        legacyIdCandidate = null,
                                        extension = ext,
                                        sizeBytes = size
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                val pubDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    DEFAULT_SUBFOLDER
                )
                pubDir.listFiles()?.forEach { f ->
                    val ext = f.extension.lowercase()
                    if (f.isFile && ext in audioExts && f.length() > 1024L) {
                        entries.add(
                            IndexedAudioEntry(
                                pathOrUri = f.absolutePath,
                                baseNameNormalized = normalizeMatchKey(f.name),
                                legacyIdCandidate = f.nameWithoutExtension,
                                extension = ext,
                                sizeBytes = f.length()
                            )
                        )
                    }
                }
            }
        }

        // 3. Legacy private app music dir (preserves downloads from v1.0.0 & v1.0.1!)
        legacyPrivateMusicDir(context).listFiles()?.forEach { f ->
            val ext = f.extension.lowercase()
            if (f.isFile && ext in audioExts && f.length() > 1024L) {
                entries.add(
                    IndexedAudioEntry(
                        pathOrUri = f.absolutePath,
                        baseNameNormalized = normalizeMatchKey(f.name),
                        legacyIdCandidate = f.nameWithoutExtension,
                        extension = ext,
                        sizeBytes = f.length()
                    )
                )
            }
        }

        return entries
    }

    /**
     * Attempts to open the current downloads folder directly in Android's file manager.
     * Returns true if an activity was launched, false otherwise.
     */
    fun openDownloadsFolderInFileManager(context: Context, customFolderUri: String?): Boolean {
        val targetDocUri: Uri = if (!customFolderUri.isNullOrBlank()) {
            val treeUri = Uri.parse(customFolderUri)
            runCatching {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            }.getOrDefault(treeUri)
        } else {
            // Ensure directory exists on pre-Q; on Q+ ExternalStorageDocuments opens primary:Music/Tiktuz
            DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:${Environment.DIRECTORY_MUSIC}/$DEFAULT_SUBFOLDER"
            )
        }

        val intents = listOf(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(targetDocUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    DocumentsContract.buildDocumentUri(
                        "com.android.externalstorage.documents",
                        "primary:${Environment.DIRECTORY_MUSIC}"
                    ),
                    DocumentsContract.Document.MIME_TYPE_DIR
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(targetDocUri, "resource/folder")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )

        for (intent in intents) {
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }
}
