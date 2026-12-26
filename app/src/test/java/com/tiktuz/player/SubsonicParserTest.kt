package com.tiktuz.player

import com.tiktuz.player.data.api.SubsonicParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubsonicParserTest {

    @Test
    fun normalizeBaseUrl_addsHttpsAndStripsTrailingSlash() {
        assertEquals("https://music.example.com", SubsonicParser.normalizeBaseUrl("music.example.com/"))
        assertEquals("http://192.168.1.50:4533", SubsonicParser.normalizeBaseUrl("http://192.168.1.50:4533/"))
        assertEquals("https://host.tld/navidrome", SubsonicParser.normalizeBaseUrl("https://host.tld/navidrome///"))
    }

    @Test
    fun md5Hex_matchesSubsonicSpecVector() {
        // Subsonic API documentation example: md5("sesame" + "c19b2d") == 26719a1196d2a940705a59634eb18eab
        assertEquals("26719a1196d2a940705a59634eb18eab", SubsonicParser.md5Hex("sesamec19b2d"))
    }

    @Test
    fun parseSearch3Songs_extractsFlatSongFields() {
        val sampleJson = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "searchResult3": {
                  "song": [
                    {
                      "id": "tr-1",
                      "title": "Midnight Drive",
                      "artist": "Catalina",
                      "album": "Nights",
                      "duration": 215,
                      "coverArt": "al-1",
                      "starred": "2026-01-01T00:00:00Z",
                      "created": "2026-02-01T10:00:00Z",
                      "size": 5242880,
                      "suffix": "flac"
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val resp = SubsonicParser.checkSubsonicResponse(sampleJson)
        val songs = SubsonicParser.parseSearch3Songs(resp)
        assertEquals(1, songs.size)
        val song = songs.first()
        assertEquals("tr-1", song.id)
        assertEquals("Midnight Drive", song.title)
        assertEquals("Catalina", song.artist)
        assertEquals(215, song.durationSec)
        assertTrue(song.starred)
        assertEquals("al-1", song.coverArtId)
    }

    @Test
    fun parseStructuredLyrics_prefersSyncedLyrics() {
        val sampleJson = """
            {
              "subsonic-response": {
                "status": "ok",
                "lyricsList": {
                  "structuredLyrics": [
                    {
                      "synced": false,
                      "line": [{ "value": "Plain text" }]
                    },
                    {
                      "synced": true,
                      "line": [
                        { "start": 1000, "value": "Primera línea" },
                        { "start": 4500, "value": "Segunda línea" }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val resp = SubsonicParser.checkSubsonicResponse(sampleJson)
        val parsed = SubsonicParser.parseStructuredLyrics(resp)
        assertNotNull(parsed)
        assertTrue(parsed!!.synced)
        assertEquals(2, parsed.lines.size)
        assertEquals(1000L, parsed.lines[0].startMs)
        assertEquals("Primera línea", parsed.lines[0].text)
    }

    @Test
    fun parsePlainOrLrcLyrics_parsesTimestampsAndRoundTripsJson() {
        val lrc = """
            [00:12.50] Hola mundo
            [01:05.25] Segunda estrofa
        """.trimIndent()

        val parsed = SubsonicParser.parsePlainOrLrcLyrics(lrc)
        assertNotNull(parsed)
        assertTrue(parsed!!.synced)
        assertEquals(12500L, parsed.lines[0].startMs)
        assertEquals("Hola mundo", parsed.lines[0].text)
        assertEquals(65250L, parsed.lines[1].startMs)

        val serialized = SubsonicParser.serializeLyricsLines(parsed.lines)
        val restored = SubsonicParser.deserializeLyricsLines(serialized)
        assertEquals(parsed.lines, restored)

        val plain = SubsonicParser.parsePlainOrLrcLyrics("Solo texto\nSin tiempos")
        assertNotNull(plain)
        assertFalse(plain!!.synced)
        assertEquals(2, plain.lines.size)
    }

    @Test
    fun downloadStorageManager_sanitizesAndMatchesSpanishFilenames() {
        val base = com.tiktuz.player.data.DownloadStorageManager.buildCleanBaseName(
            "Daddy Yankee",
            "Sonríele | Oficial / 2026"
        )
        assertEquals("Daddy Yankee - Sonríele Oficial 2026", base)

        val keyA = com.tiktuz.player.data.DownloadStorageManager.normalizeMatchKey("$base.opus")
        val keyB = com.tiktuz.player.data.DownloadStorageManager.normalizeMatchKey(
            "daddy yankee - sonriele oficial 2026.mp3"
        )
        assertEquals(keyA, keyB)
    }
}
