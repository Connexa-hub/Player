package com.brouken.player.lucent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Official, free sources a user can browse, stream and download from inside
 * Lucent — no API keys, no accounts, no pirate indexes. Every entry is a
 * first-party or public archive whose own API/site offers the files:
 *
 *  - Internet Archive (archive.org) — public Advancedsearch + Metadata APIs.
 *    The archive hosts everything from public-domain film to user uploads, so
 *    the licence is per item; Lucent shows what the item itself declares and
 *    never claims the whole archive is free to reuse.
 *  - Prelinger Archives — the public-domain / ephemeral-film collection held
 *    at the Internet Archive (searched through the same official API).
 *  - Wikimedia Commons — freely licensed media only, via the MediaWiki API.
 *  - NASA Image & Video Library — NASA media, generally not copyrighted in
 *    the US (third-party material can still appear; see the licence note).
 *  - Blender Foundation open movies — a small curated list; the films are
 *    Creative Commons Attribution. Where a direct official file URL is
 *    known it is carried, otherwise the item links to the official film
 *    catalogue page instead of guessing a file address.
 *
 * Pexels/Pixabay are deliberately absent: their APIs need a personal key.
 *
 * This module is standalone: it does no UI and touches no preferences. The
 * caller renders [OfficialSourcesCatalog.all], runs [OfficialSources.search]
 * for searchable sources, and resolves a playable file for archive/NASA
 * items (whose search results are items, not files) via
 * [OfficialSources.fetchArchiveFiles] / [OfficialSources.fetchNasaFiles]
 * before handing a URL to the player or [DownloadEngine].
 */

/** One browsable official source shown in the downloader's source list. */
data class OfficialSource(
    val id: String,
    val name: String,
    val tagline: String,
    /** Honest, user-facing summary of what may be done with the media. */
    val licenseNote: String,
    val homepageUrl: String,
    /** True when [OfficialSources.search] can query it live; false = curated list. */
    val searchSupported: Boolean,
)

/**
 * One video from an official source.
 *
 * [streamOrDownloadUrl] is a direct media file when the source exposes one in
 * search results (Wikimedia, curated Blender items). It is null for Internet
 * Archive / NASA items until files are resolved with
 * [OfficialSources.fetchArchiveFiles] / [OfficialSources.fetchNasaFiles],
 * using [sourceItemId] (archive identifier / NASA id). [pageUrl] always
 * points at the item's official page so the user can check its licence.
 */
data class SourceVideo(
    val sourceId: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String?,
    val streamOrDownloadUrl: String?,
    val pageUrl: String,
    /** Licence as declared by the item/source; never invented. */
    val license: String,
    val durationSeconds: Long?,
    /** Archive identifier or NASA id, when files still need resolving. */
    val sourceItemId: String? = null,
    val fileSizeBytes: Long? = null,
)

/** A playable file belonging to an archive/NASA item. */
data class SourceFile(
    val name: String,
    val url: String,
    val sizeBytes: Long?,
    /** Container/format label as reported by the source, e.g. "MPEG4". */
    val format: String,
)

/** Search outcome: videos, or a plain-language failure the UI can show. */
sealed class SourceSearchResult {
    data class Success(val videos: List<SourceVideo>, val totalCount: Int? = null) :
        SourceSearchResult()

    data class Failure(val message: String) : SourceSearchResult()
}

/** File-list outcome for one item, best playable file first. */
sealed class SourceFilesResult {
    data class Success(val files: List<SourceFile>) : SourceFilesResult()
    data class Failure(val message: String) : SourceFilesResult()
}

object OfficialSourcesCatalog {
    const val INTERNET_ARCHIVE = "internet-archive"
    const val PRELINGER = "prelinger"
    const val WIKIMEDIA_COMMONS = "wikimedia-commons"
    const val NASA = "nasa"
    const val BLENDER = "blender-open-movies"

    val all: List<OfficialSource> = listOf(
        OfficialSource(
            id = INTERNET_ARCHIVE,
            name = "Internet Archive",
            tagline = "Films, TV and video from the non-profit digital library",
            licenseNote = "Licences vary by item — many films are public domain or " +
                "Creative Commons, others are uploaded by users. Check the licence " +
                "shown on each item before reusing it.",
            homepageUrl = "https://archive.org/details/movies",
            searchSupported = true,
        ),
        OfficialSource(
            id = PRELINGER,
            name = "Prelinger Archives",
            tagline = "Public-domain advertising, educational and ephemeral films",
            licenseNote = "The Prelinger collection at the Internet Archive is " +
                "public domain in the United States and free to download and reuse; " +
                "other countries' rules can differ.",
            homepageUrl = "https://archive.org/details/prelinger",
            searchSupported = true,
        ),
        OfficialSource(
            id = WIKIMEDIA_COMMONS,
            name = "Wikimedia Commons",
            tagline = "Freely licensed video from the Wikimedia community",
            licenseNote = "Every file is public domain or under a free licence " +
                "(usually Creative Commons). Credit the creator as each file's " +
                "licence asks.",
            homepageUrl = "https://commons.wikimedia.org/wiki/Main_Page",
            searchSupported = true,
        ),
        OfficialSource(
            id = NASA,
            name = "NASA Image & Video Library",
            tagline = "Spaceflight, Earth and science video from NASA",
            licenseNote = "NASA media is generally not copyrighted in the United " +
                "States and may be used freely with credit to NASA; material from " +
                "other agencies or contractors can carry its own terms — check " +
                "the item page.",
            homepageUrl = "https://images.nasa.gov/",
            searchSupported = true,
        ),
        OfficialSource(
            id = BLENDER,
            name = "Blender Open Movies",
            tagline = "Award-winning short films made with free software",
            licenseNote = "Blender Foundation open movies are released under " +
                "Creative Commons Attribution — free to watch, download and share " +
                "with credit to the Blender Foundation.",
            homepageUrl = "https://studio.blender.org/films/",
            searchSupported = false,
        ),
    )

    fun byId(id: String): OfficialSource? = all.firstOrNull { it.id == id }
}

/**
 * Pure URL building + JSON parsing, split from the network calls so unit
 * tests can feed sample API responses. org.json is used exactly as in
 * [OpenSubtitlesProvider]; Robolectric supplies it on the JVM test classpath.
 * Parsers never throw on malformed input — they return what they could read.
 */
object OfficialSourceParsers {

    // ---- URL building ----------------------------------------------------

    private fun enc(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** Path-segment encoding that keeps sub-directories intact. */
    private fun encPath(path: String): String =
        path.split("/").joinToString("/") { enc(it) }

    /**
     * Internet Archive Advancedsearch. [collection] restricts to one
     * collection (e.g. "prelinger"); results are movies only.
     */
    fun archiveSearchUrl(query: String, limit: Int, collection: String? = null): String {
        val q = buildString {
            append("(").append(query.trim()).append(") AND mediatype:movies")
            if (!collection.isNullOrBlank()) append(" AND collection:").append(collection)
        }
        val fields = listOf("identifier", "title", "description", "licenseurl", "runtime")
            .joinToString("&") { "fl[]=$it" }
        return "https://archive.org/advancedsearch.php?q=${enc(q)}&$fields" +
            "&rows=${limit.coerceIn(1, 50)}&page=1&output=json"
    }

    fun archiveMetadataUrl(identifier: String): String =
        "https://archive.org/metadata/${enc(identifier)}"

    fun archiveItemPageUrl(identifier: String): String =
        "https://archive.org/details/${enc(identifier)}"

    fun archiveThumbnailUrl(identifier: String): String =
        "https://archive.org/services/img/${enc(identifier)}"

    /** The archive's canonical file address: /download/<identifier>/<file>. */
    fun archiveDownloadUrl(identifier: String, fileName: String): String =
        "https://archive.org/download/${enc(identifier)}/${encPath(fileName)}"

    /**
     * Wikimedia Commons MediaWiki API: full-text search restricted to the
     * File namespace (6) and video files, with imageinfo for the direct
     * file URL, thumbnail and licence metadata.
     */
    fun wikimediaSearchUrl(query: String, limit: Int): String {
        val search = "filetype:video " + query.trim()
        return "https://commons.wikimedia.org/w/api.php?action=query" +
            "&generator=search&gsrsearch=${enc(search)}&gsrnamespace=6" +
            "&gsrlimit=${limit.coerceIn(1, 50)}" +
            "&prop=imageinfo&iiprop=${enc("url|size|mime|extmetadata")}" +
            "&iiurlwidth=640&format=json&formatversion=2"
    }

    fun nasaSearchUrl(query: String, limit: Int): String =
        "https://images-api.nasa.gov/search?q=${enc(query.trim())}" +
            "&media_type=video&page_size=${limit.coerceIn(1, 50)}"

    fun nasaAssetUrl(nasaId: String): String =
        "https://images-api.nasa.gov/asset/${enc(nasaId)}"

    fun nasaItemPageUrl(nasaId: String): String =
        "https://images.nasa.gov/details/${enc(nasaId)}"

    // ---- Internet Archive --------------------------------------------------

    fun parseArchiveSearch(
        json: String,
        sourceId: String = OfficialSourcesCatalog.INTERNET_ARCHIVE,
    ): SourceSearchResult.Success {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return SourceSearchResult.Success(emptyList(), 0)
        val response = root.optJSONObject("response")
            ?: return SourceSearchResult.Success(emptyList(), 0)
        val docs = response.optJSONArray("docs")
            ?: return SourceSearchResult.Success(emptyList(), response.optInt("numFound", 0))
        val out = mutableListOf<SourceVideo>()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            val identifier = doc.optString("identifier").trim()
            if (identifier.isEmpty()) continue
            val licenseUrl = doc.optString("licenseurl").trim()
            out += SourceVideo(
                sourceId = sourceId,
                title = doc.optString("title").trim().ifEmpty { identifier },
                description = archiveDescription(doc),
                thumbnailUrl = archiveThumbnailUrl(identifier),
                // Search returns items, not files: resolve via fetchArchiveFiles.
                streamOrDownloadUrl = null,
                pageUrl = archiveItemPageUrl(identifier),
                license = when {
                    licenseUrl.isNotEmpty() -> licenseLabelForUrl(licenseUrl)
                    sourceId == OfficialSourcesCatalog.PRELINGER ->
                        "Public domain (Prelinger Archives)"
                    else -> "See item page on archive.org"
                },
                durationSeconds = parseDurationSeconds(doc.optString("runtime")),
                sourceItemId = identifier,
            )
        }
        return SourceSearchResult.Success(out, response.optInt("numFound", out.size))
    }

    /** Archive descriptions arrive as a string or an array of strings. */
    private fun archiveDescription(doc: JSONObject): String {
        val array = doc.optJSONArray("description")
        if (array != null) {
            return (0 until array.length())
                .map { array.optString(it).trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n\n")
                .let { stripHtml(it) }
        }
        return stripHtml(doc.optString("description").trim())
    }

    private val playableExtensions = listOf("mp4", "m4v", "webm", "mov", "mkv")

    /**
     * Playable video files from an archive item's metadata, best first:
     * MP4 before other containers, then the largest file (usually the
     * highest-quality encode). Thumbnails, torrents, subtitles and the
     * archive's own bookkeeping files are excluded by extension.
     */
    fun parseArchiveFiles(identifier: String, json: String): List<SourceFile> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val files = root.optJSONArray("files") ?: return emptyList()
        val out = mutableListOf<SourceFile>()
        for (i in 0 until files.length()) {
            val file = files.optJSONObject(i) ?: continue
            val name = file.optString("name").trim()
            if (name.isEmpty()) continue
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in playableExtensions) continue
            out += SourceFile(
                name = name.substringAfterLast('/'),
                url = archiveDownloadUrl(identifier, name),
                sizeBytes = file.optString("size").toLongOrNull()
                    ?: file.optLong("size", -1L).takeIf { it > 0 },
                format = file.optString("format").trim().ifEmpty { ext.uppercase() },
            )
        }
        return out.sortedWith(
            compareBy<SourceFile> { playableExtensions.indexOf(it.name.substringAfterLast('.', "").lowercase()) }
                .thenByDescending { it.sizeBytes ?: 0L }
        )
    }

    // ---- Wikimedia Commons -------------------------------------------------

    fun parseWikimediaSearch(json: String): SourceSearchResult.Success {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return SourceSearchResult.Success(emptyList(), 0)
        val pages = root.optJSONObject("query")?.optJSONArray("pages")
            ?: return SourceSearchResult.Success(emptyList(), 0)
        val indexed = mutableListOf<Pair<Int, SourceVideo>>()
        for (i in 0 until pages.length()) {
            val page = pages.optJSONObject(i) ?: continue
            val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
            val mime = info.optString("mime")
            if (mime.isNotEmpty() && !mime.startsWith("video/")) continue
            val fileUrl = info.optString("url").trim()
            if (fileUrl.isEmpty()) continue
            val rawTitle = page.optString("title").trim()
            val title = rawTitle.removePrefix("File:")
                .substringBeforeLast('.', rawTitle.removePrefix("File:"))
                .replace('_', ' ').trim()
            val meta = info.optJSONObject("extmetadata")
            val license = meta?.optJSONObject("LicenseShortName")?.optString("value")?.trim()
                ?.ifEmpty { null }
                ?: "Free licence — see file page"
            val description = meta?.optJSONObject("ImageDescription")?.optString("value")
                ?.let { stripHtml(it) }?.trim().orEmpty()
            indexed += page.optInt("index", i) to SourceVideo(
                sourceId = OfficialSourcesCatalog.WIKIMEDIA_COMMONS,
                title = title.ifEmpty { rawTitle },
                description = description,
                thumbnailUrl = info.optString("thumburl").trim().ifEmpty { null },
                streamOrDownloadUrl = fileUrl,
                pageUrl = info.optString("descriptionurl").trim().ifEmpty {
                    "https://commons.wikimedia.org/wiki/" + encPath(rawTitle.replace(' ', '_'))
                },
                license = license,
                durationSeconds = null,
                sourceItemId = rawTitle.ifEmpty { null },
                fileSizeBytes = info.optLong("size", -1L).takeIf { it > 0 },
            )
        }
        val videos = indexed.sortedBy { it.first }.map { it.second }
        return SourceSearchResult.Success(videos, videos.size)
    }

    // ---- NASA --------------------------------------------------------------

    fun parseNasaSearch(json: String): SourceSearchResult.Success {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return SourceSearchResult.Success(emptyList(), 0)
        val collection = root.optJSONObject("collection")
            ?: return SourceSearchResult.Success(emptyList(), 0)
        val items = collection.optJSONArray("items")
            ?: return SourceSearchResult.Success(emptyList(), 0)
        val out = mutableListOf<SourceVideo>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val data = item.optJSONArray("data")?.optJSONObject(0) ?: continue
            if (data.optString("media_type").let { it.isNotEmpty() && it != "video" }) continue
            val nasaId = data.optString("nasa_id").trim()
            if (nasaId.isEmpty()) continue
            var thumbnail: String? = null
            val links = item.optJSONArray("links")
            if (links != null) {
                for (j in 0 until links.length()) {
                    val link = links.optJSONObject(j) ?: continue
                    val href = link.optString("href").trim()
                    if (href.isEmpty()) continue
                    if (link.optString("render") == "image" || thumbnail == null) thumbnail = href
                    if (link.optString("rel") == "preview") { thumbnail = href; break }
                }
            }
            val center = data.optString("center").trim()
            out += SourceVideo(
                sourceId = OfficialSourcesCatalog.NASA,
                title = data.optString("title").trim().ifEmpty { nasaId },
                description = stripHtml(data.optString("description").trim()),
                thumbnailUrl = thumbnail,
                // Search returns items; files come from fetchNasaFiles.
                streamOrDownloadUrl = null,
                pageUrl = nasaItemPageUrl(nasaId),
                license = if (center.isNotEmpty()) {
                    "NASA ($center) — generally free to use with credit"
                } else {
                    "NASA — generally free to use with credit"
                },
                durationSeconds = null,
                sourceItemId = nasaId,
            )
        }
        val total = collection.optJSONObject("metadata")?.optInt("total_hits", out.size)
            ?: out.size
        return SourceSearchResult.Success(out, total)
    }

    /**
     * Playable files from a NASA asset manifest. The manifest lists every
     * rendition plus captions/metadata; MP4s come first, largest (usually
     * highest resolution, e.g. "~orig") before smaller renditions.
     */
    fun parseNasaFiles(json: String): List<SourceFile> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val items = root.optJSONObject("collection")?.optJSONArray("items")
            ?: return emptyList()
        val out = mutableListOf<SourceFile>()
        for (i in 0 until items.length()) {
            val href = items.optJSONObject(i)?.optString("href")?.trim().orEmpty()
            if (href.isEmpty()) continue
            val clean = href.substringBefore('?')
            val ext = clean.substringAfterLast('.', "").lowercase()
            if (ext !in playableExtensions) continue
            out += SourceFile(
                name = clean.substringAfterLast('/'),
                url = href,
                sizeBytes = null,
                format = ext.uppercase(),
            )
        }
        return out.sortedWith(
            compareBy<SourceFile> { playableExtensions.indexOf(it.name.substringAfterLast('.', "").lowercase()) }
                .thenByDescending { nasaRenditionRank(it.name) }
        )
    }

    /** NASA renditions are named like name~orig.mp4 / ~large / ~medium / ~small. */
    private fun nasaRenditionRank(name: String): Int = when {
        "~orig" in name -> 4
        "~large" in name -> 3
        "~medium" in name -> 2
        "~small" in name -> 1
        else -> 0
    }

    // ---- Blender curated list ----------------------------------------------

    /**
     * The Blender Foundation open movies. Direct file URLs are carried only
     * where the official address is known (Tears of Steel on
     * download.blender.org; Big Buck Bunny via its Internet Archive mirror);
     * the rest link to the official Blender Studio film catalogue rather
     * than guessing a file path that may not exist.
     */
    fun blenderMovies(query: String = ""): List<SourceVideo> {
        val catalogue = "https://studio.blender.org/films/"
        fun film(
            title: String, year: Int, blurb: String, license: String,
            minutes: Long, pageUrl: String = catalogue, fileUrl: String? = null,
        ) = SourceVideo(
            sourceId = OfficialSourcesCatalog.BLENDER,
            title = "$title ($year)",
            description = blurb,
            thumbnailUrl = null,
            streamOrDownloadUrl = fileUrl,
            pageUrl = pageUrl,
            license = license,
            durationSeconds = minutes * 60,
            sourceItemId = title,
        )
        val all = listOf(
            film(
                "Elephants Dream", 2006,
                "The first open movie: a surreal journey through an infinite machine.",
                "CC BY 2.5 — © Blender Foundation", 11,
            ),
            film(
                "Big Buck Bunny", 2008,
                "A giant rabbit takes revenge on three bullying rodents. " +
                    "Direct file via the film's Internet Archive mirror.",
                "CC BY 3.0 — © Blender Foundation", 10,
                pageUrl = "https://peach.blender.org/",
                fileUrl = "https://archive.org/download/BigBuckBunny_124/" +
                    "Content/big_buck_bunny_720p_surround.mp4",
            ),
            film(
                "Sintel", 2010,
                "A girl searches for the baby dragon she once rescued.",
                "CC BY 3.0 — © Blender Foundation", 15,
                pageUrl = "https://durian.blender.org/",
            ),
            film(
                "Tears of Steel", 2012,
                "Live action meets robots in Amsterdam, forty years after a " +
                    "broken heart. 720p file from download.blender.org.",
                "CC BY 3.0 — © Blender Foundation", 12,
                pageUrl = "https://mango.blender.org/",
                fileUrl = "https://download.blender.org/demo/movies/ToS/tears_of_steel_720p.mov",
            ),
            film(
                "Spring", 2019,
                "A shepherd girl and her dog face ancient spirits to continue " +
                    "the cycle of life.",
                "CC BY 4.0 — © Blender Studio", 8,
            ),
            film(
                "Sprite Fright", 2021,
                "Teenagers on a camping trip meet the mushroom sprites of the forest.",
                "CC BY 4.0 — © Blender Studio", 10,
            ),
        )
        val q = query.trim().lowercase()
        if (q.isEmpty()) return all
        return all.filter {
            q in it.title.lowercase() || q in it.description.lowercase()
        }
    }

    // ---- Shared helpers ------------------------------------------------------

    /** "1:02:03", "02:03", "3723" or "3723.5" → seconds; null when unreadable. */
    fun parseDurationSeconds(raw: String?): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (':' in value) {
            val parts = value.split(":").map { it.trim().toDoubleOrNull() ?: return null }
            if (parts.size !in 2..3) return null
            var seconds = 0.0
            for (part in parts) seconds = seconds * 60 + part
            return seconds.toLong().takeIf { it > 0 }
        }
        return value.toDoubleOrNull()?.toLong()?.takeIf { it > 0 }
    }

    /** Human label for a licence URL the archive declares, e.g. CC BY 4.0. */
    fun licenseLabelForUrl(url: String): String {
        val lower = url.lowercase()
        val cc = Regex("""creativecommons\.org/(?:licenses|publicdomain)/([a-z-]+)(?:/([0-9.]+))?""")
            .find(lower)
        if (cc != null) {
            val kind = cc.groupValues[1]
            val version = cc.groupValues[2]
            if (kind == "zero" || kind == "mark") return "Public domain (CC0)"
            val label = "CC " + kind.uppercase()
            return if (version.isNotEmpty()) "$label $version" else label
        }
        if ("publicdomain" in lower) return "Public domain"
        return "Licence: $url"
    }

    private val htmlTag = Regex("<[^>]+>")
    private val htmlEntity = Regex("&(#\\d+|[a-zA-Z]+);")

    /** Descriptions from Commons/NASA/archive can carry HTML markup. */
    fun stripHtml(raw: String): String {
        if (raw.isEmpty()) return raw
        val noTags = raw.replace(Regex("(?i)<br\\s*/?>|</p>"), "\n").replace(htmlTag, "")
        return htmlEntity.replace(noTags) { match ->
            when (val entity = match.groupValues[1]) {
                "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""
                "apos" -> "'"; "nbsp" -> " "
                else -> entity.removePrefix("#").toIntOrNull()
                    ?.takeIf { it in 32..0xFFFF }?.toChar()?.toString() ?: match.value
            }
        }.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
    }
}

/**
 * Live calls to the official APIs. All functions are main-safe (IO
 * dispatcher), never throw for network/HTTP/parse problems, and return a
 * [SourceSearchResult.Failure] / [SourceFilesResult.Failure] with a
 * plain-language message instead. Cancellation still propagates.
 */
object OfficialSources {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private const val USER_AGENT = "Lucent/0.202 (Android video player; official sources)"

    private class SourceException(message: String) : Exception(message)

    private fun get(url: String, sourceName: String): String {
        val request = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw SourceException(
                when (resp.code) {
                    429 -> "$sourceName is rate-limiting requests — try again shortly"
                    404 -> "$sourceName could not find that item"
                    in 500..599 -> "$sourceName is having trouble (${resp.code}) — try again later"
                    else -> "$sourceName request failed (${resp.code})"
                }
            )
            return resp.body?.string()
                ?: throw SourceException("$sourceName returned an empty response")
        }
    }

    private suspend fun searchCall(
        sourceName: String,
        block: () -> SourceSearchResult.Success,
    ): SourceSearchResult = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceException) {
            SourceSearchResult.Failure(e.message ?: "$sourceName search failed")
        } catch (e: Exception) {
            SourceSearchResult.Failure(
                "Could not reach $sourceName — check your connection and try again"
            )
        }
    }

    private suspend fun filesCall(
        sourceName: String,
        block: () -> List<SourceFile>,
    ): SourceFilesResult = withContext(Dispatchers.IO) {
        try {
            val files = block()
            if (files.isEmpty()) {
                SourceFilesResult.Failure("No playable video file found for this item")
            } else {
                SourceFilesResult.Success(files)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceException) {
            SourceFilesResult.Failure(e.message ?: "$sourceName request failed")
        } catch (e: Exception) {
            SourceFilesResult.Failure(
                "Could not reach $sourceName — check your connection and try again"
            )
        }
    }

    private fun blankQuery(query: String): SourceSearchResult.Failure? =
        if (query.isBlank()) {
            SourceSearchResult.Failure("Type something to search for")
        } else {
            null
        }

    /** Search any catalogue source by id; curated sources filter locally. */
    suspend fun search(sourceId: String, query: String, limit: Int = 24): SourceSearchResult =
        when (sourceId) {
            OfficialSourcesCatalog.INTERNET_ARCHIVE -> searchArchive(query, limit)
            OfficialSourcesCatalog.PRELINGER -> searchPrelinger(query, limit)
            OfficialSourcesCatalog.WIKIMEDIA_COMMONS -> searchWikimedia(query, limit)
            OfficialSourcesCatalog.NASA -> searchNasa(query, limit)
            OfficialSourcesCatalog.BLENDER -> OfficialSourceParsers.blenderMovies(query)
                .let { SourceSearchResult.Success(it, it.size) }
            else -> SourceSearchResult.Failure("Unknown source")
        }

    suspend fun searchArchive(query: String, limit: Int = 24): SourceSearchResult =
        blankQuery(query) ?: searchCall("Internet Archive") {
            OfficialSourceParsers.parseArchiveSearch(
                get(
                    OfficialSourceParsers.archiveSearchUrl(query, limit),
                    "Internet Archive",
                )
            )
        }

    suspend fun searchPrelinger(query: String, limit: Int = 24): SourceSearchResult =
        blankQuery(query) ?: searchCall("Prelinger Archives") {
            OfficialSourceParsers.parseArchiveSearch(
                get(
                    OfficialSourceParsers.archiveSearchUrl(query, limit, collection = "prelinger"),
                    "Prelinger Archives",
                ),
                sourceId = OfficialSourcesCatalog.PRELINGER,
            )
        }

    suspend fun searchWikimedia(query: String, limit: Int = 24): SourceSearchResult =
        blankQuery(query) ?: searchCall("Wikimedia Commons") {
            OfficialSourceParsers.parseWikimediaSearch(
                get(OfficialSourceParsers.wikimediaSearchUrl(query, limit), "Wikimedia Commons")
            )
        }

    suspend fun searchNasa(query: String, limit: Int = 24): SourceSearchResult =
        blankQuery(query) ?: searchCall("NASA") {
            OfficialSourceParsers.parseNasaSearch(
                get(OfficialSourceParsers.nasaSearchUrl(query, limit), "NASA")
            )
        }

    /** Curated Blender open movies; no network. Blank query lists them all. */
    fun blenderMovies(query: String = ""): List<SourceVideo> =
        OfficialSourceParsers.blenderMovies(query)

    /**
     * Resolve an Internet Archive / Prelinger item (its [SourceVideo.sourceItemId])
     * to playable files, best first. The first file's URL is the one to play
     * or hand to the downloader.
     */
    suspend fun fetchArchiveFiles(identifier: String): SourceFilesResult {
        if (identifier.isBlank()) return SourceFilesResult.Failure("Missing archive item id")
        return filesCall("Internet Archive") {
            OfficialSourceParsers.parseArchiveFiles(
                identifier,
                get(OfficialSourceParsers.archiveMetadataUrl(identifier), "Internet Archive"),
            )
        }
    }

    /** Resolve a NASA item (its [SourceVideo.sourceItemId]) to playable files. */
    suspend fun fetchNasaFiles(nasaId: String): SourceFilesResult {
        if (nasaId.isBlank()) return SourceFilesResult.Failure("Missing NASA item id")
        return filesCall("NASA") {
            OfficialSourceParsers.parseNasaFiles(
                get(OfficialSourceParsers.nasaAssetUrl(nasaId), "NASA")
            )
        }
    }
}
