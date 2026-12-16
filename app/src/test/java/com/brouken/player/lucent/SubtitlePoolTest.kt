package com.brouken.player.lucent

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v0.203: subtitle provider/key failover, quota detection, caching keys, parsing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitlePoolTest {

    @Test fun keyPoolParsing() {
        assertEquals(listOf("a", "b", "c"), SubtitlePoolLogic.parseKeys("a, b;c"))
        assertEquals(listOf("a", "b"), SubtitlePoolLogic.parseKeys(" a\n b \n a "))
        assertEquals(emptyList<String>(), SubtitlePoolLogic.parseKeys(""))
        assertEquals(emptyList<String>(), SubtitlePoolLogic.parseKeys(null))
        assertEquals(listOf("only"), SubtitlePoolLogic.parseKeys("only"))
    }

    @Test fun failoverOrderInterleavesProviders() {
        val attempts = SubtitlePoolLogic.attemptOrder(listOf("os1", "os2"), listOf("sd1"))
        assertEquals(
            listOf("OpenSubtitles" to "os1", "SubDL" to "sd1", "OpenSubtitles" to "os2"),
            attempts.map { it.provider to it.key },
        )
        assertEquals(2, SubtitlePoolLogic.attemptOrder(emptyList(), listOf("a", "b")).size)
        assertEquals(0, SubtitlePoolLogic.attemptOrder(emptyList(), emptyList()).size)
    }

    @Test fun quotaDetection() {
        assertTrue(SubtitlePoolLogic.isFailoverError(429, ""))
        assertTrue(SubtitlePoolLogic.isFailoverError(406, "quota exceeded"))
        assertTrue(SubtitlePoolLogic.isFailoverError(200, "Daily limit reached"))
        assertTrue(SubtitlePoolLogic.isFailoverError(401, "bad key"))
        assertTrue(SubtitlePoolLogic.isFailoverError(403, ""))
        assertFalse(SubtitlePoolLogic.isFailoverError(404, "not found"))
        assertFalse(SubtitlePoolLogic.isFailoverError(500, "server error"))
    }

    @Test fun cacheKeysStableAndScoped() {
        val a = SubtitlePoolLogic.searchCacheKey("Big Buck Bunny", "en", null)
        assertEquals(a, SubtitlePoolLogic.searchCacheKey(" big buck bunny ", "EN", null))
        assertFalse(a == SubtitlePoolLogic.searchCacheKey("Big Buck Bunny", "fr", null))
        assertFalse(a == SubtitlePoolLogic.searchCacheKey("Big Buck Bunny", "en", "abc123"))
        val d = SubtitlePoolLogic.downloadCacheKey("SubDL", "/subtitle/1-2.zip", "en")
        assertEquals(d, SubtitlePoolLogic.downloadCacheKey("subdl", "/subtitle/1-2.zip", "EN"))
        assertFalse(d == SubtitlePoolLogic.downloadCacheKey("OpenSubtitles", "/subtitle/1-2.zip", "en"))
        val now = 1_000_000_000L
        assertTrue(SubtitlePoolLogic.searchCacheFresh(now - 1000, now))
        assertFalse(SubtitlePoolLogic.searchCacheFresh(
            now - SubtitlePoolLogic.SEARCH_CACHE_TTL_MS - 1, now))
        assertFalse(SubtitlePoolLogic.searchCacheFresh(0, now))
    }

    @Test fun subDlSearchParsingPrefersUnpackFiles() {
        val json = JSONObject(
            """
            {"status":true,"subtitles":[
              {"release_name":"Movie 2024 1080p","name":"pack.zip","url":"/subtitle/1-2.zip",
               "language":"EN","unpack_files":[
                 {"name":"Movie.2024.srt","release_name":"Movie 2024","language":"EN",
                  "url":"/subtitle/parent/file1"}]},
              {"release_name":"Movie alt","name":"alt.zip","url":"/subtitle/3-4.zip","language":"EN"}
            ]}
            """.trimIndent()
        )
        val results = SubDlProvider.parseSearch(json, "Movie 2024", "en")
        assertEquals(2, results.size)
        assertEquals("SubDL", results[0].provider)
        assertTrue(results.any { it.downloadRef == "/subtitle/parent/file1" && it.fileName == "Movie.2024.srt" })
        assertTrue(results.any { it.downloadRef == "/subtitle/3-4.zip" })
    }

    @Test fun subDlZipExtraction() {
        val zipBytes = ByteArrayOutputStream().also { baos ->
            ZipOutputStream(baos).use { zip ->
                zip.putNextEntry(ZipEntry("readme.txt")); zip.write("hi".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("Movie.srt")); zip.write("1\n00:00:01,000 --> 00:00:02,000\nHello".toByteArray()); zip.closeEntry()
            }
        }.toByteArray()
        val dir = java.nio.file.Files.createTempDirectory("subdl-test").toFile()
        try {
            val file = SubDlProvider.extractSubtitle(zipBytes, "pack.zip", dir)
            assertEquals("Movie.srt", file.name)
            assertTrue(file.readText().contains("Hello"))
            val raw = SubDlProvider.extractSubtitle("plain srt".toByteArray(), "raw.srt", dir)
            assertEquals("plain srt", raw.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun openSubtitlesParsingCarriesProvider() {
        val json = JSONObject(
            """
            {"data":[{"attributes":{"language":"en","download_count":42,"ratings":8.0,
              "release":"Movie.2024.1080p","files":[{"file_id":777,"file_name":"Movie.srt"}]}}]}
            """.trimIndent()
        )
        val results = OpenSubtitlesProvider.parseSearch(json, "Movie 2024", "en")
        assertEquals(1, results.size)
        assertEquals("OpenSubtitles", results[0].provider)
        assertEquals("777", results[0].downloadRef)
    }
}
