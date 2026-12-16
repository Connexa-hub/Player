package com.brouken.player.lucent

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SubtitleResult(
    val id: String,
    val fileName: String,
    val language: String,
    val downloads: Int,
    val rating: Double,
    val release: String,
)

/**
 * Online subtitle lookup. Provider abstraction with one real implementation:
 * OpenSubtitles REST API (api.opensubtitles.com). It requires a free API key —
 * the user pastes theirs once in Settings (owner step, documented in UI); without
 * a key Lucent says so plainly and still offers local subtitle import. No fake
 * results, ever.
 */
interface SubtitleProvider {
    val name: String
    fun isConfigured(prefs: LucentPrefs): Boolean
    suspend fun search(prefs: LucentPrefs, query: String, language: String, movieHash: String?): List<SubtitleResult>
    /** Downloads the subtitle file, returns a local file ready to attach. */
    suspend fun download(prefs: LucentPrefs, result: SubtitleResult, destDir: File): File
}

object OpenSubtitlesProvider : SubtitleProvider {
    override val name = "OpenSubtitles"
    private const val BASE = "https://api.opensubtitles.com/api/v1"
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    override fun isConfigured(prefs: LucentPrefs): Boolean = prefs.openSubtitlesApiKey.isNotBlank()

    private fun request(prefs: LucentPrefs, url: String): Request.Builder =
        Request.Builder().url(url)
            .header("Api-Key", prefs.openSubtitlesApiKey)
            .header("User-Agent", "Lucent v0.199")
            .header("Accept", "application/json")

    override suspend fun search(
        prefs: LucentPrefs, query: String, language: String, movieHash: String?,
    ): List<SubtitleResult> = withContext(Dispatchers.IO) {
        val params = StringBuilder("?languages=").append(URLEncoder.encode(language, "UTF-8"))
        if (!movieHash.isNullOrBlank()) params.append("&moviehash=").append(movieHash)
        if (query.isNotBlank()) params.append("&query=").append(URLEncoder.encode(query, "UTF-8"))
        client.newCall(request(prefs, "$BASE/subtitles$params").build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException(
                when (resp.code) {
                    401, 403 -> "OpenSubtitles didn't accept that key — check it in Settings → Subtitles"
                    429 -> "OpenSubtitles rate limit hit — try again shortly"
                    else -> "Subtitle search failed (${resp.code})"
                }
            )
            val json = JSONObject(resp.body?.string() ?: "{}")
            val data = json.optJSONArray("data") ?: return@withContext emptyList()
            val out = mutableListOf<SubtitleResult>()
            for (i in 0 until data.length()) {
                val attrs = data.getJSONObject(i).optJSONObject("attributes") ?: continue
                val files = attrs.optJSONArray("files") ?: continue
                if (files.length() == 0) continue
                val file = files.getJSONObject(0)
                out += SubtitleResult(
                    id = file.optInt("file_id").toString(),
                    fileName = file.optString("file_name", "subtitle.srt"),
                    language = attrs.optString("language", language),
                    downloads = attrs.optInt("download_count"),
                    rating = attrs.optDouble("ratings", 0.0),
                    release = attrs.optString("release", ""),
                )
            }
            out.sortedWith(compareByDescending<SubtitleResult> { SubtitleLogic.matchScore(query, it.fileName + " " + it.release) }
                .thenByDescending { it.downloads })
        }
    }

    override suspend fun download(prefs: LucentPrefs, result: SubtitleResult, destDir: File): File =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("file_id", result.id.toIntOrNull() ?: 0).toString()
                .toRequestBody("application/json".toMediaType())
            val link = client.newCall(request(prefs, "$BASE/download").post(body).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Subtitle download failed (${resp.code})")
                JSONObject(resp.body?.string() ?: "{}").optString("link")
            }
            if (link.isBlank()) throw IllegalStateException("OpenSubtitles returned no download link")
            val dest = File(destDir, DownloadLogic.sanitize(result.fileName))
            client.newCall(Request.Builder().url(link).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Subtitle file fetch failed (${resp.code})")
                dest.outputStream().use { out -> resp.body?.byteStream()?.copyTo(out) }
            }
            dest
        }
}

object SubtitleLogic {
    /** Token-overlap score 0..1 between a video name and a subtitle release name. */
    fun matchScore(videoName: String, subtitleName: String): Double {
        fun tokens(s: String) = s.lowercase()
            .replace(Regex("\\.(mkv|mp4|avi|mov|webm|srt|vtt|ass|ssa)$"), "")
            .split(Regex("[^a-z0-9]+")).filter { it.length > 1 }.toSet()
        val a = tokens(videoName); val b = tokens(subtitleName)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return a.intersect(b).size.toDouble() / a.size
    }

    fun cleanQuery(fileName: String): String =
        fileName.substringBeforeLast('.', fileName)
            .replace(Regex("[._\\-]+"), " ")
            .replace(Regex("\\b(1080p|720p|480p|2160p|4k|x264|x265|hevc|bluray|webrip|web-dl|hdtv|aac|dts)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ").trim()

    /**
     * OpenSubtitles movie hash: file size + sum of first/last 64KB as little-endian
     * 64-bit words. Returns null for files under 128KB.
     */
    fun openSubtitlesHash(file: File): String? {
        val chunk = 64 * 1024L
        if (!file.exists() || file.length() < chunk * 2) return null
        var hash = file.length()
        RandomAccessFile(file, "r").use { raf ->
            val buf = ByteArray(8)
            for (start in listOf(0L, file.length() - chunk)) {
                raf.seek(start)
                var read = 0L
                while (read < chunk) {
                    raf.readFully(buf)
                    var word = 0L
                    for (i in 7 downTo 0) word = (word shl 8) or (buf[i].toLong() and 0xFF)
                    hash += word
                    read += 8
                }
            }
        }
        return "%016x".format(hash)
    }

    private val SRT_TIME = Regex("(\\d{2}):(\\d{2}):(\\d{2})[,.](\\d{3})")

    /** Shift every SRT/VTT timestamp by [offsetMs] (can be negative, clamped at 0). */
    fun shiftSubtitleText(text: String, offsetMs: Long): String {
        if (offsetMs == 0L) return text
        return SRT_TIME.replace(text) { m ->
            val (h, min, s, ms) = m.destructured
            val total = ((h.toLong() * 3600 + min.toLong() * 60 + s.toLong()) * 1000 + ms.toLong() + offsetMs)
                .coerceAtLeast(0)
            val sep = if (m.value.contains(',')) "," else "."
            "%02d:%02d:%02d%s%03d".format(
                total / 3600000, (total / 60000) % 60, (total / 1000) % 60, sep, total % 1000,
            )
        }
    }

    fun isShiftable(name: String): Boolean =
        name.lowercase().let { it.endsWith(".srt") || it.endsWith(".vtt") }
}

/** Copy a picked/downloaded subtitle into Lucent's folder so it survives + can be shifted. */
suspend fun importSubtitle(context: Context, uri: Uri, displayName: String): File =
    withContext(Dispatchers.IO) {
        val dir = File(LibraryRepository.lucentMediaDir(context), "Subtitles").apply { mkdirs() }
        val dest = DownloadLogic.uniqueFile(dir, DownloadLogic.sanitize(displayName))
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { input.copyTo(it) }
        } ?: throw IllegalStateException("Could not read subtitle file")
        dest
    }
