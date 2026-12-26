package com.tiktuz.player.data.api

import com.tiktuz.player.data.prefs.AudioFormat
import com.tiktuz.player.data.prefs.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class RemoteSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val coverArtId: String?,
    val starred: Boolean,
    val created: String,
    val sizeBytes: Long,
    val suffix: String
)

data class RemotePlaylist(
    val id: String,
    val name: String,
    val songCount: Int,
    val durationSec: Int,
    val changed: String
)

data class LyricLine(
    val startMs: Long?,
    val text: String
)

data class ParsedLyrics(
    val synced: Boolean,
    val lines: List<LyricLine>
)

object SubsonicParser {
    private val lrcLineRegex = Regex("""^\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]\s*(.*)$""")

    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun checkSubsonicResponse(jsonText: String): JSONObject {
        val root = JSONObject(jsonText)
        val response = root.optJSONObject("subsonic-response")
            ?: throw IOException("Respuesta inválida del servidor (no es Subsonic/Navidrome)")
        val status = response.optString("status", "")
        if (status != "ok") {
            val errObj = response.optJSONObject("error")
            val msg = errObj?.optString("message").orEmpty().ifBlank { "Error del servidor ($status)" }
            val code = errObj?.optInt("code", -1) ?: -1
            throw IOException(
                when (code) {
                    40 -> "Usuario o contraseña incorrectos"
                    else -> msg
                }
            )
        }
        return response
    }

    fun parseSong(obj: JSONObject): RemoteSong {
        return RemoteSong(
            id = obj.optString("id"),
            title = obj.optString("title").ifBlank { "Sin título" },
            artist = obj.optString("artist").ifBlank { "Artista desconocido" },
            album = obj.optString("album").orEmpty(),
            durationSec = obj.optInt("duration", 0),
            coverArtId = obj.optString("coverArt").takeIf { it.isNotBlank() },
            starred = obj.has("starred") && !obj.isNull("starred"),
            created = obj.optString("created").orEmpty(),
            sizeBytes = obj.optLong("size", 0L),
            suffix = obj.optString("suffix").orEmpty()
        )
    }

    fun parseSearch3Songs(response: JSONObject): List<RemoteSong> {
        val searchResult = response.optJSONObject("searchResult3") ?: return emptyList()
        val arr = searchResult.optJSONArray("song") ?: return emptyList()
        return parseSongArray(arr)
    }

    fun parseSongArray(arr: JSONArray): List<RemoteSong> {
        val list = ArrayList<RemoteSong>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val song = parseSong(obj)
            if (song.id.isNotBlank()) list.add(song)
        }
        return list
    }

    fun parsePlaylists(response: JSONObject): List<RemotePlaylist> {
        val playlistsObj = response.optJSONObject("playlists") ?: return emptyList()
        val arr = playlistsObj.optJSONArray("playlist") ?: return emptyList()
        val list = ArrayList<RemotePlaylist>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            if (id.isBlank()) continue
            list.add(
                RemotePlaylist(
                    id = id,
                    name = obj.optString("name").ifBlank { "Playlist" },
                    songCount = obj.optInt("songCount", 0),
                    durationSec = obj.optInt("duration", 0),
                    changed = obj.optString("changed").orEmpty()
                )
            )
        }
        return list
    }

    fun parsePlaylistSongs(response: JSONObject): List<RemoteSong> {
        val playlistObj = response.optJSONObject("playlist") ?: return emptyList()
        val entries = playlistObj.optJSONArray("entry") ?: return emptyList()
        return parseSongArray(entries)
    }

    fun parseStructuredLyrics(response: JSONObject): ParsedLyrics? {
        val lyricsList = response.optJSONObject("lyricsList") ?: return null
        val arr = lyricsList.optJSONArray("structuredLyrics") ?: return null
        if (arr.length() == 0) return null

        // Prefer synced lyrics if available
        var chosen: JSONObject? = null
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (chosen == null) chosen = item
            if (item.optBoolean("synced", false)) {
                chosen = item
                break
            }
        }
        val selected = chosen ?: return null
        val isSynced = selected.optBoolean("synced", false)
        val linesArr = selected.optJSONArray("line") ?: return null
        val lines = ArrayList<LyricLine>(linesArr.length())
        for (i in 0 until linesArr.length()) {
            val lineObj = linesArr.optJSONObject(i) ?: continue
            val value = lineObj.optString("value", "")
            val start = if (lineObj.has("start") && !lineObj.isNull("start")) {
                lineObj.optLong("start")
            } else {
                null
            }
            lines.add(LyricLine(startMs = start, text = value))
        }
        if (lines.isEmpty()) return null
        return ParsedLyrics(synced = isSynced && lines.any { it.startMs != null }, lines = lines)
    }

    fun parsePlainOrLrcLyrics(rawText: String): ParsedLyrics? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null
        val rawLines = trimmed.lines()
        val parsedLrc = ArrayList<LyricLine>()
        var foundTimestamps = 0
        for (line in rawLines) {
            val match = lrcLineRegex.matchEntire(line.trim())
            if (match != null) {
                foundTimestamps++
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val text = match.groupValues[4].trim()
                val timeMs = (minutes * 60 + seconds) * 1000L + millis
                parsedLrc.add(LyricLine(startMs = timeMs, text = text))
            }
        }
        return if (foundTimestamps >= 2) {
            ParsedLyrics(synced = true, lines = parsedLrc.sortedBy { it.startMs ?: 0L })
        } else {
            ParsedLyrics(
                synced = false,
                lines = rawLines.map { LyricLine(startMs = null, text = it) }
            )
        }
    }

    fun serializeLyricsLines(lines: List<LyricLine>): String {
        val arr = JSONArray()
        for (line in lines) {
            val obj = JSONObject()
            if (line.startMs != null) obj.put("s", line.startMs)
            obj.put("t", line.text)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun deserializeLyricsLines(json: String): List<LyricLine> {
        if (json.isBlank()) return emptyList()
        val arr = JSONArray(json)
        val list = ArrayList<LyricLine>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val start = if (obj.has("s") && !obj.isNull("s")) obj.optLong("s") else null
            val text = obj.optString("t", "")
            list.add(LyricLine(startMs = start, text = text))
        }
        return list
    }
}

class SubsonicClient(
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) {
    private val random = SecureRandom()
    private val saltChars = "abcdefghijklmnopqrstuvwxyz0123456789"
    private val sessionCoverSalt: String by lazy { generateSalt() }

    private fun generateSalt(length: Int = 8): String {
        val sb = StringBuilder(length)
        repeat(length) {
            sb.append(saltChars[random.nextInt(saltChars.length)])
        }
        return sb.toString()
    }

    fun buildEndpointUrl(
        config: ServerConfig,
        endpoint: String,
        params: Map<String, String> = emptyMap(),
        includeJsonFormat: Boolean = true,
        fixedSalt: String? = null
    ): HttpUrl {
        val base = SubsonicParser.normalizeBaseUrl(config.url)
        val parsed = base.toHttpUrlOrNull()
            ?: throw IOException("URL del servidor inválida: ${config.url}")
        val salt = fixedSalt ?: generateSalt()
        val token = SubsonicParser.md5Hex(config.password + salt)

        val builder = parsed.newBuilder()
            .addPathSegment("rest")
            .addPathSegment(endpoint)
            .addQueryParameter("u", config.username)
            .addQueryParameter("t", token)
            .addQueryParameter("s", salt)
            .addQueryParameter("v", "1.16.1")
            .addQueryParameter("c", "Tiktuz")

        if (includeJsonFormat) {
            builder.addQueryParameter("f", "json")
        }

        for ((k, v) in params) {
            builder.addQueryParameter(k, v)
        }
        return builder.build()
    }

    fun buildStreamUrl(
        config: ServerConfig,
        songId: String,
        format: AudioFormat,
        maxBitRate: Int
    ): String {
        val params = linkedMapOf(
            "id" to songId,
            "format" to format.apiValue,
            "maxBitRate" to maxBitRate.toString(),
            "estimateContentLength" to "true"
        )
        return buildEndpointUrl(
            config = config,
            endpoint = "stream.view",
            params = params,
            includeJsonFormat = false
        ).toString()
    }

    fun buildCoverArtUrl(config: ServerConfig, coverArtId: String, size: Int = 300): String {
        return buildEndpointUrl(
            config = config,
            endpoint = "getCoverArt.view",
            params = mapOf("id" to coverArtId, "size" to size.toString()),
            includeJsonFormat = false,
            fixedSalt = sessionCoverSalt
        ).toString()
    }

    private suspend fun executeJson(
        config: ServerConfig,
        endpoint: String,
        params: Map<String, String> = emptyMap()
    ): JSONObject = withContext(Dispatchers.IO) {
        val url = buildEndpointUrl(config, endpoint, params, includeJsonFormat = true)
        val request = Request.Builder().url(url).get().build()
        okHttpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Error HTTP ${resp.code} al conectar con el servidor")
            }
            SubsonicParser.checkSubsonicResponse(body)
        }
    }

    suspend fun ping(config: ServerConfig): Result<String> = runCatching {
        val resp = executeJson(config, "ping.view")
        val type = resp.optString("type").ifBlank { "Subsonic" }
        val version = resp.optString("serverVersion").ifBlank { resp.optString("version") }
        "$type $version".trim()
    }

    suspend fun fetchAllSongs(config: ServerConfig): List<RemoteSong> = withContext(Dispatchers.IO) {
        val collected = LinkedHashMap<String, RemoteSong>()
        val pageSize = 500
        var offset = 0
        val maxPages = 100

        // Fast OpenSubsonic/Navidrome path: search3 with empty query
        for (page in 0 until maxPages) {
            val resp = executeJson(
                config = config,
                endpoint = "search3.view",
                params = mapOf(
                    "query" to "",
                    "songCount" to pageSize.toString(),
                    "songOffset" to offset.toString(),
                    "artistCount" to "0",
                    "albumCount" to "0"
                )
            )
            val batch = SubsonicParser.parseSearch3Songs(resp)
            if (batch.isEmpty()) break
            val before = collected.size
            for (song in batch) {
                collected[song.id] = song
            }
            if (batch.size < pageSize || collected.size == before) break
            offset += batch.size
        }

        // Fallback for older Subsonic servers that return empty for search3(query="")
        if (collected.isEmpty()) {
            var albumOffset = 0
            val albumIds = ArrayList<String>()
            while (albumOffset < 10000) {
                val resp = executeJson(
                    config = config,
                    endpoint = "getAlbumList2.view",
                    params = mapOf(
                        "type" to "alphabeticalByName",
                        "size" to "500",
                        "offset" to albumOffset.toString()
                    )
                )
                val albumList = resp.optJSONObject("albumList2")?.optJSONArray("album") ?: break
                if (albumList.length() == 0) break
                for (i in 0 until albumList.length()) {
                    val id = albumList.optJSONObject(i)?.optString("id").orEmpty()
                    if (id.isNotBlank()) albumIds.add(id)
                }
                if (albumList.length() < 500) break
                albumOffset += albumList.length()
            }
            for (albumId in albumIds) {
                runCatching {
                    val albumResp = executeJson(config, "getAlbum.view", mapOf("id" to albumId))
                    val songsArr = albumResp.optJSONObject("album")?.optJSONArray("song")
                    if (songsArr != null) {
                        for (song in SubsonicParser.parseSongArray(songsArr)) {
                            collected[song.id] = song
                        }
                    }
                }
            }
        }

        collected.values.toList()
    }

    suspend fun fetchPlaylists(config: ServerConfig): List<RemotePlaylist> {
        val resp = executeJson(config, "getPlaylists.view")
        return SubsonicParser.parsePlaylists(resp)
    }

    suspend fun fetchPlaylistSongs(config: ServerConfig, playlistId: String): List<RemoteSong> {
        val resp = executeJson(config, "getPlaylist.view", mapOf("id" to playlistId))
        return SubsonicParser.parsePlaylistSongs(resp)
    }

    suspend fun setStarred(config: ServerConfig, songId: String, starred: Boolean) {
        val endpoint = if (starred) "star.view" else "unstar.view"
        executeJson(config, endpoint, mapOf("id" to songId))
    }

    suspend fun scrobble(config: ServerConfig, songId: String) {
        runCatching {
            executeJson(
                config,
                "scrobble.view",
                mapOf("id" to songId, "submission" to "true")
            )
        }
    }

    suspend fun fetchLyrics(config: ServerConfig, songId: String, artist: String, title: String): ParsedLyrics? {
        // 1. Try OpenSubsonic getLyricsBySongId (supports synced LRC & structured lyrics)
        val structured = runCatching {
            val resp = executeJson(config, "getLyricsBySongId.view", mapOf("id" to songId))
            SubsonicParser.parseStructuredLyrics(resp)
        }.getOrNull()
        if (structured != null) return structured

        // 2. Fallback to legacy Subsonic getLyrics
        return runCatching {
            val resp = executeJson(
                config,
                "getLyrics.view",
                mapOf("artist" to artist, "title" to title)
            )
            val text = resp.optJSONObject("lyrics")?.optString("value").orEmpty()
            SubsonicParser.parsePlainOrLrcLyrics(text)
        }.getOrNull()
    }
}
