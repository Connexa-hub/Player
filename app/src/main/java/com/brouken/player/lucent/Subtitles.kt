package com.brouken.player.lucent

import android.content.Context
import android.net.Uri
import com.brouken.player.BuildConfig
import java.io.File
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class SubtitleResult(
    val id: String,
    val fileName: String,
    val language: String,
    val downloads: Int,
    val rating: Double,
    val release: String,
    /** Which provider this result came from ("OpenSubtitles" / "SubDL"). */
    val provider: String = "OpenSubtitles",
    /** Provider-specific download reference (file id or download path). */
    val downloadRef: String = id,
)

/** A provider HTTP failure; [code]/[body] drive quota failover decisions. */
class SubtitleProviderException(val code: Int, val body: String = "") :
    Exception("Subtitle provider error $code")

/**
 * Online subtitle lookup with provider + key-pool failover and local caching
 * (v0.203). Providers: OpenSubtitles and SubDL, each with a comma-separated
 * pool of API keys supplied ONLY via GitHub secrets at build time
 * (OPENSUBTITLES_API_KEYS / SUBDL_API_KEYS — see docs/GITHUB_SECRETS.md);
 * there is no key field anywhere in the user interface. When a provider/key
 * hits its quota or rate limit (HTTP 429 / quota errors) Lucent fails over to
 * the next key/provider instead of dying, and search + download results are
 * cached on-device so repeat lookups never burn quota. Failover stays inside
 * each provider's terms: real keys only, no account farming.
 */
object SubtitlePoolLogic {
    /** Parse a comma/whitespace separated key pool from a build secret. */
    fun parseKeys(raw: String?): List<String> =
        raw.orEmpty().split(',', ';', '\n', ' ', '\t')
            .map { it.trim() }.filter { it.isNotBlank() }.distinct()

    data class Attempt(val provider: String, val key: String)

    /** Interleave providers so load (and quota use) spreads across both. */
    fun attemptOrder(openSubtitlesKeys: List<String>, subDlKeys: List<String>): List<Attempt> {
        val out = mutableListOf<Attempt>()
        val max = maxOf(openSubtitlesKeys.size, subDlKeys.size)
        for (i in 0 until max) {
            openSubtitlesKeys.getOrNull(i)?.let { out += Attempt("OpenSubtitles", it) }
            subDlKeys.getOrNull(i)?.let { out += Attempt("SubDL", it) }
        }
        return out
    }

    /** Quota / rate-limit / rejected-key failures fail over to the next attempt. */
    fun isFailoverError(code: Int, body: String): Boolean {
        if (code == 429 || code == 402 || code == 401 || code == 403 || code == 406) return true
        val b = body.lowercase()
        return listOf("quota", "rate limit", "too many", "limit reached", "exceeded")
            .any { b.contains(it) }
    }

    /** Stable cache identity for a search (video identity + language). */
    fun searchCacheKey(query: String, language: String, movieHash: String?): String =
        sha256("search|${query.trim().lowercase()}|${language.lowercase()}|${movieHash.orEmpty()}")

    fun downloadCacheKey(provider: String, downloadRef: String, language: String): String =
        sha256("download|${provider.lowercase()}|$downloadRef|${language.lowercase()}")

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    const val SEARCH_CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000
    fun searchCacheFresh(savedAtMs: Long, nowMs: Long): Boolean =
        savedAtMs > 0 && nowMs - savedAtMs in 0 until SEARCH_CACHE_TTL_MS
}

interface SubtitleProvider {
    val name: String
    suspend fun search(key: String, query: String, language: String, movieHash: String?): List<SubtitleResult>
    suspend fun download(key: String, result: SubtitleResult, destDir: File): File
}

private val subtitleHttp = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

object OpenSubtitlesProvider : SubtitleProvider {
    override val name = "OpenSubtitles"
    private const val BASE = "https://api.opensubtitles.com/api/v1"

    private fun request(key: String, url: String): Request.Builder =
        Request.Builder().url(url)
            .header("Api-Key", key)
            .header("User-Agent", "Lucent v0.203")
            .header("Accept", "application/json")

    override suspend fun search(
        key: String, query: String, language: String, movieHash: String?,
    ): List<SubtitleResult> = withContext(Dispatchers.IO) {
        val params = StringBuilder("?languages=").append(URLEncoder.encode(language, "UTF-8"))
        if (!movieHash.isNullOrBlank()) params.append("&moviehash=").append(movieHash)
        if (query.isNotBlank()) params.append("&query=").append(URLEncoder.encode(query, "UTF-8"))
        subtitleHttp.newCall(request(key, "$BASE/subtitles$params").build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw SubtitleProviderException(resp.code, text.take(300))
            parseSearch(JSONObject(text.ifBlank { "{}" }), query, language)
        }
    }

    fun parseSearch(json: JSONObject, query: String, language: String): List<SubtitleResult> {
        val data = json.optJSONArray("data") ?: return emptyList()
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
                provider = name,
                downloadRef = file.optInt("file_id").toString(),
            )
        }
        return out.sortedWith(
            compareByDescending<SubtitleResult> {
                SubtitleLogic.matchScore(query, it.fileName + " " + it.release)
            }.thenByDescending { it.downloads }
        )
    }

    override suspend fun download(key: String, result: SubtitleResult, destDir: File): File =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("file_id", result.downloadRef.toIntOrNull() ?: 0).toString()
                .toRequestBody("application/json".toMediaType())
            val link = subtitleHttp.newCall(request(key, "$BASE/download").post(body).build())
                .execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw SubtitleProviderException(resp.code, text.take(300))
                    JSONObject(text.ifBlank { "{}" }).optString("link")
                }
            if (link.isBlank()) throw SubtitleProviderException(502, "no download link")
            val dest = File(destDir, DownloadLogic.sanitize(result.fileName))
            subtitleHttp.newCall(Request.Builder().url(link).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw SubtitleProviderException(resp.code)
                dest.outputStream().use { out -> resp.body?.byteStream()?.copyTo(out) }
            }
            dest
        }
}

/**
 * SubDL (subdl.com) — documented REST API, free key from the account panel
 * (2,000 searches/day on the free tier). Commercial app use needs their paid
 * plan per SubDL's terms; the key still only ever arrives via GitHub secrets.
 */
object SubDlProvider : SubtitleProvider {
    override val name = "SubDL"
    private const val BASE = "https://api.subdl.com/api/v1/subtitles"
    private const val DOWNLOAD_BASE = "https://dl.subdl.com"

    override suspend fun search(
        key: String, query: String, language: String, movieHash: String?,
    ): List<SubtitleResult> = withContext(Dispatchers.IO) {
        val url = "$BASE?api_key=${URLEncoder.encode(key, "UTF-8")}" +
            "&film_name=${URLEncoder.encode(query, "UTF-8")}" +
            "&languages=${URLEncoder.encode(language.uppercase(), "UTF-8")}" +
            "&subs_per_page=30&unpack=1&client=custom_integration"
        subtitleHttp.newCall(
            Request.Builder().url(url).header("Accept", "application/json").build()
        ).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw SubtitleProviderException(resp.code, text.take(300))
            val json = JSONObject(text.ifBlank { "{}" })
            if (!json.optBoolean("status", false)) {
                val error = json.optString("error", "")
                // "No subtitles found" style answers are empty results, not failures.
                if (error.contains("not found", ignoreCase = true) ||
                    error.contains("no subtitle", ignoreCase = true)
                ) return@withContext emptyList()
                throw SubtitleProviderException(resp.code, error)
            }
            parseSearch(json, query, language)
        }
    }

    fun parseSearch(json: JSONObject, query: String, language: String): List<SubtitleResult> {
        val subs = json.optJSONArray("subtitles") ?: return emptyList()
        val out = mutableListOf<SubtitleResult>()
        for (i in 0 until subs.length()) {
            val sub = subs.getJSONObject(i)
            val release = sub.optString("release_name", "")
            val unpack = sub.optJSONArray("unpack_files")
            var added = false
            if (unpack != null) {
                for (j in 0 until unpack.length()) {
                    val f = unpack.getJSONObject(j)
                    val fileUrl = f.optString("url", "")
                    val fileName = f.optString("name", "")
                    if (fileUrl.isBlank() || fileName.isBlank()) continue
                    out += SubtitleResult(
                        id = fileUrl, fileName = fileName,
                        language = f.optString("language", language).lowercase(),
                        downloads = 0, rating = 0.0,
                        release = f.optString("release_name", release),
                        provider = name, downloadRef = fileUrl,
                    )
                    added = true
                }
            }
            if (!added) {
                val url = sub.optString("url", "")
                val fileName = sub.optString("name", "subtitle.zip")
                if (url.isBlank()) continue
                out += SubtitleResult(
                    id = url, fileName = fileName,
                    language = sub.optString("language", language).lowercase(),
                    downloads = 0, rating = 0.0, release = release,
                    provider = name, downloadRef = url,
                )
            }
        }
        return out.sortedByDescending {
            SubtitleLogic.matchScore(query, it.fileName + " " + it.release)
        }
    }

    override suspend fun download(key: String, result: SubtitleResult, destDir: File): File =
        withContext(Dispatchers.IO) {
            val ref = result.downloadRef
            val url = if (ref.startsWith("http")) ref else DOWNLOAD_BASE + ref
            val request = Request.Builder().url(url).header("x-api-key", key).build()
            subtitleHttp.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw SubtitleProviderException(resp.code, resp.body?.string()?.take(300).orEmpty())
                }
                val bytes = resp.body?.bytes() ?: throw SubtitleProviderException(502, "empty download")
                extractSubtitle(bytes, result.fileName, destDir)
            }
        }

    /** SubDL packs are usually .zip; raw unpack files arrive as-is. */
    fun extractSubtitle(bytes: ByteArray, fileName: String, destDir: File): File {
        val isZip = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (!isZip) {
            val dest = File(destDir, DownloadLogic.sanitize(fileName))
            dest.writeBytes(bytes)
            return dest
        }
        ZipInputStream(bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            var fallback: Pair<String, ByteArray>? = null
            while (entry != null) {
                val entryName = entry.name.substringAfterLast('/')
                if (!entry.isDirectory && entryName.isNotBlank()) {
                    val data = zip.readBytes()
                    val lower = entryName.lowercase()
                    if (lower.endsWith(".srt") || lower.endsWith(".vtt")) {
                        val dest = File(destDir, DownloadLogic.sanitize(entryName))
                        dest.writeBytes(data)
                        return dest
                    }
                    if ((lower.endsWith(".ass") || lower.endsWith(".ssa")) && fallback == null) {
                        fallback = entryName to data
                    }
                }
                entry = zip.nextEntry
            }
            fallback?.let { (name, data) ->
                val dest = File(destDir, DownloadLogic.sanitize(name))
                dest.writeBytes(data)
                return dest
            }
        }
        throw SubtitleProviderException(502, "no subtitle file inside download")
    }
}

/** On-device subtitle cache: search results (7-day TTL) + downloaded files. */
class SubtitleCache(context: Context) {
    private val dir = File(context.filesDir, "subtitle-cache").apply { mkdirs() }

    fun cachedSearch(query: String, language: String, movieHash: String?): List<SubtitleResult>? {
        val file = File(dir, SubtitlePoolLogic.searchCacheKey(query, language, movieHash) + ".json")
        if (!file.exists()) return null
        return runCatching {
            val json = JSONObject(file.readText())
            if (!SubtitlePoolLogic.searchCacheFresh(json.optLong("savedAt"), System.currentTimeMillis())) {
                null
            } else {
                decodeResults(json.optJSONArray("results") ?: JSONArray())
            }
        }.getOrNull()
    }

    fun storeSearch(query: String, language: String, movieHash: String?, results: List<SubtitleResult>) {
        runCatching {
            val file = File(dir, SubtitlePoolLogic.searchCacheKey(query, language, movieHash) + ".json")
            file.writeText(
                JSONObject()
                    .put("savedAt", System.currentTimeMillis())
                    .put("results", encodeResults(results))
                    .toString()
            )
        }
    }

    fun cachedDownload(result: SubtitleResult): File? {
        val ext = result.fileName.substringAfterLast('.', "srt").lowercase()
            .takeIf { it in listOf("srt", "vtt", "ass", "ssa") } ?: "srt"
        val file = File(
            dir,
            SubtitlePoolLogic.downloadCacheKey(result.provider, result.downloadRef, result.language) +
                "." + ext,
        )
        return file.takeIf { it.exists() && it.length() > 0 }
    }

    fun storeDownload(result: SubtitleResult, downloaded: File): File {
        val ext = downloaded.extension.lowercase()
            .takeIf { it in listOf("srt", "vtt", "ass", "ssa") } ?: "srt"
        val file = File(
            dir,
            SubtitlePoolLogic.downloadCacheKey(result.provider, result.downloadRef, result.language) +
                "." + ext,
        )
        runCatching { downloaded.copyTo(file, overwrite = true) }
        return if (file.exists() && file.length() > 0) file else downloaded
    }

    private fun encodeResults(results: List<SubtitleResult>): JSONArray = JSONArray().apply {
        results.forEach { r ->
            put(JSONObject()
                .put("id", r.id).put("fileName", r.fileName).put("language", r.language)
                .put("downloads", r.downloads).put("rating", r.rating).put("release", r.release)
                .put("provider", r.provider).put("downloadRef", r.downloadRef))
        }
    }

    private fun decodeResults(array: JSONArray): List<SubtitleResult> = buildList {
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            add(SubtitleResult(
                id = o.optString("id"), fileName = o.optString("fileName"),
                language = o.optString("language"), downloads = o.optInt("downloads"),
                rating = o.optDouble("rating"), release = o.optString("release"),
                provider = o.optString("provider", "OpenSubtitles"),
                downloadRef = o.optString("downloadRef", o.optString("id")),
            ))
        }
    }
}

/**
 * The one entry point the UI uses. Cache first, then providers/keys in
 * failover order; plain-language errors only.
 */
object SubtitleService {
    private fun attempts(): List<SubtitlePoolLogic.Attempt> = SubtitlePoolLogic.attemptOrder(
        SubtitlePoolLogic.parseKeys(BuildConfig.OPENSUBTITLES_API_KEYS),
        SubtitlePoolLogic.parseKeys(BuildConfig.SUBDL_API_KEYS),
    )

    fun isConfigured(): Boolean = attempts().isNotEmpty()

    private fun provider(name: String): SubtitleProvider =
        if (name == SubDlProvider.name) SubDlProvider else OpenSubtitlesProvider

    suspend fun search(
        context: Context, query: String, language: String, movieHash: String?,
    ): List<SubtitleResult> {
        val cache = SubtitleCache(context)
        cache.cachedSearch(query, language, movieHash)?.let { return it }
        var lastError: Throwable? = null
        var sawEmpty = false
        for (attempt in attempts()) {
            try {
                val results = provider(attempt.provider).search(attempt.key, query, language, movieHash)
                if (results.isNotEmpty()) {
                    cache.storeSearch(query, language, movieHash, results)
                    return results
                }
                sawEmpty = true // try the other provider before giving up
            } catch (t: Throwable) {
                lastError = t
                val failover = t !is SubtitleProviderException ||
                    SubtitlePoolLogic.isFailoverError(t.code, t.body)
                if (!failover) break
            }
        }
        if (sawEmpty) return emptyList()
        throw IllegalStateException(
            if (lastError is SubtitleProviderException &&
                SubtitlePoolLogic.isFailoverError(
                    (lastError as SubtitleProviderException).code,
                    (lastError as SubtitleProviderException).body,
                )
            ) "Subtitle search is busy right now — please try again in a little while."
            else "Subtitle search could not reach the service. Check your connection and try again."
        )
    }

    suspend fun download(context: Context, result: SubtitleResult, destDir: File): File {
        val cache = SubtitleCache(context)
        cache.cachedDownload(result)?.let { return it }
        val keys = attempts().filter { it.provider == result.provider }
        var lastError: Throwable? = null
        for (attempt in keys) {
            try {
                val file = provider(attempt.provider).download(attempt.key, result, destDir)
                return cache.storeDownload(result, file)
            } catch (t: Throwable) {
                lastError = t
                val failover = t !is SubtitleProviderException ||
                    SubtitlePoolLogic.isFailoverError(t.code, t.body)
                if (!failover) break
            }
        }
        throw IllegalStateException(
            if (lastError is SubtitleProviderException &&
                SubtitlePoolLogic.isFailoverError(
                    (lastError as SubtitleProviderException).code,
                    (lastError as SubtitleProviderException).body,
                )
            ) "That subtitle could not be downloaded right now — try another one, or try again later."
            else "Subtitle download failed. Check your connection and try again."
        )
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
