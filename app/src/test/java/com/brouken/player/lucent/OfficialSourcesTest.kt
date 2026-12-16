package com.brouken.player.lucent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Official-sources catalogue + parsers. Robolectric (as in LucentLogicTest)
 * supplies a real org.json on the JVM classpath, matching Subtitles.kt.
 * Fixtures are trimmed copies of each API's real response shape.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfficialSourcesTest {

    @Test fun catalogIsOfficialHttpsAndLicensed() {
        val ids = OfficialSourcesCatalog.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.containsAll(listOf(
            OfficialSourcesCatalog.INTERNET_ARCHIVE,
            OfficialSourcesCatalog.PRELINGER,
            OfficialSourcesCatalog.WIKIMEDIA_COMMONS,
            OfficialSourcesCatalog.NASA,
            OfficialSourcesCatalog.BLENDER,
        )))
        val officialHosts = setOf(
            "archive.org", "commons.wikimedia.org", "images.nasa.gov",
            "studio.blender.org",
        )
        for (source in OfficialSourcesCatalog.all) {
            assertTrue(source.homepageUrl, source.homepageUrl.startsWith("https://"))
            assertTrue(source.name, source.licenseNote.isNotBlank())
            assertTrue(source.name, source.tagline.isNotBlank())
            val host = source.homepageUrl.removePrefix("https://").substringBefore('/')
            assertTrue("$host not an official host", host in officialHosts)
        }
        // Live-searchable except the curated Blender list; key-gated stock
        // sites stay out entirely.
        assertFalse(OfficialSourcesCatalog.byId(OfficialSourcesCatalog.BLENDER)!!.searchSupported)
        assertTrue(OfficialSourcesCatalog.all.filter { it.searchSupported }.size >= 4)
        assertNull(OfficialSourcesCatalog.byId("pexels"))
        assertNull(OfficialSourcesCatalog.byId("pixabay"))
        assertNull(OfficialSourcesCatalog.byId("nope"))
    }

    @Test fun noPirateOrKeyGatedDomainsAnywhere() {
        val banned = listOf(
            "thepiratebay", "1337x", "yts", "rarbg", "fmovies", "123movies",
            "putlocker", "soap2day", "flixhq", "torrent", "magnet:",
            "pexels.com", "pixabay.com",
        )
        val urls = OfficialSourcesCatalog.all.map { it.homepageUrl } +
            OfficialSourceParsers.blenderMovies().flatMap {
                listOfNotNull(it.pageUrl, it.streamOrDownloadUrl, it.thumbnailUrl)
            }
        for (url in urls) {
            assertTrue(url, url.startsWith("https://"))
            for (bad in banned) assertFalse("$url contains $bad", bad in url.lowercase())
        }
    }

    @Test fun searchUrlsAreEncodedAndScoped() {
        val archive = OfficialSourceParsers.archiveSearchUrl("space & rockets?", 500)
        assertTrue(archive.startsWith("https://archive.org/advancedsearch.php?q="))
        assertTrue(archive.contains("space%20%26%20rockets%3F"))
        assertTrue(archive.contains("mediatype%3Amovies"))
        assertTrue(archive.contains("rows=50")) // limit clamped
        assertTrue(archive.endsWith("output=json"))

        val prelinger = OfficialSourceParsers.archiveSearchUrl("cars", 10, collection = "prelinger")
        assertTrue(prelinger.contains("collection%3Aprelinger"))

        val wiki = OfficialSourceParsers.wikimediaSearchUrl("cat videos", 5)
        assertTrue(wiki.startsWith("https://commons.wikimedia.org/w/api.php?"))
        assertTrue(wiki.contains("gsrnamespace=6"))
        assertTrue(wiki.contains("filetype%3Avideo%20cat%20videos"))
        assertTrue(wiki.contains("prop=imageinfo"))

        val nasa = OfficialSourceParsers.nasaSearchUrl("apollo 11", 5)
        assertEquals(
            "https://images-api.nasa.gov/search?q=apollo%2011&media_type=video&page_size=5",
            nasa,
        )
        assertEquals(
            "https://archive.org/download/my_item/Sub%20Dir/a%20b.mp4",
            OfficialSourceParsers.archiveDownloadUrl("my_item", "Sub Dir/a b.mp4"),
        )
    }

    @Test fun archiveSearchParsing() {
        val json = """
            {"response":{"numFound":1234,"start":0,"docs":[
              {"identifier":"DuckAndCover","title":"Duck and Cover",
               "description":"<p>A civil defence film &amp; classic.</p>",
               "licenseurl":"https://creativecommons.org/licenses/by/4.0/",
               "runtime":"0:09:15"},
              {"identifier":"prelinger_thing","title":"Sales Film",
               "description":["First part.","Second part."],"runtime":"612.5"},
              {"title":"No identifier, skipped"},
              {"identifier":"bare_item"}
            ]}}
        """.trimIndent()
        val result = OfficialSourceParsers.parseArchiveSearch(json)
        assertEquals(1234, result.totalCount)
        assertEquals(3, result.videos.size)

        val duck = result.videos[0]
        assertEquals(OfficialSourcesCatalog.INTERNET_ARCHIVE, duck.sourceId)
        assertEquals("Duck and Cover", duck.title)
        assertEquals("A civil defence film & classic.", duck.description)
        assertEquals("CC BY 4.0", duck.license)
        assertEquals(555L, duck.durationSeconds)
        assertEquals("DuckAndCover", duck.sourceItemId)
        assertEquals("https://archive.org/details/DuckAndCover", duck.pageUrl)
        assertEquals("https://archive.org/services/img/DuckAndCover", duck.thumbnailUrl)
        // Items, not files: nothing playable until fetchArchiveFiles.
        assertNull(duck.streamOrDownloadUrl)

        val sales = result.videos[1]
        assertEquals("First part.\n\nSecond part.", sales.description)
        assertEquals(612L, sales.durationSeconds)
        assertEquals("See item page on archive.org", sales.license)

        assertEquals("bare_item", result.videos[2].title)

        // Same payload through the Prelinger lens: public-domain label.
        val prelinger = OfficialSourceParsers.parseArchiveSearch(
            json, sourceId = OfficialSourcesCatalog.PRELINGER,
        )
        assertEquals("Public domain (Prelinger Archives)", prelinger.videos[1].license)
        assertEquals(OfficialSourcesCatalog.PRELINGER, prelinger.videos[1].sourceId)
    }

    @Test fun archiveFilesFilteringAndOrder() {
        val json = """
            {"metadata":{"identifier":"item1"},"files":[
              {"name":"item1_thumb.jpg","format":"Thumbnail","size":"1234"},
              {"name":"item1_512kb.mp4","format":"h.264","size":"5000000"},
              {"name":"item1.mp4","format":"MPEG4","size":"90000000"},
              {"name":"item1.ogv","format":"Ogg Video","size":"70000000"},
              {"name":"item1_archive.torrent","format":"Archive BitTorrent","size":"99"},
              {"name":"item1.srt","format":"SubRip","size":"99"},
              {"name":"Sub Dir/clip.webm","format":"WebM","size":"80000000"}
            ]}
        """.trimIndent()
        val files = OfficialSourceParsers.parseArchiveFiles("item1", json)
        assertEquals(listOf("item1.mp4", "item1_512kb.mp4", "clip.webm"), files.map { it.name })
        assertEquals("https://archive.org/download/item1/item1.mp4", files[0].url)
        assertEquals(90_000_000L, files[0].sizeBytes)
        assertEquals(
            "https://archive.org/download/item1/Sub%20Dir/clip.webm",
            files[2].url,
        )
        assertTrue(OfficialSourceParsers.parseArchiveFiles("x", "{}").isEmpty())
        assertTrue(OfficialSourceParsers.parseArchiveFiles("x", "not json").isEmpty())
    }

    @Test fun wikimediaSearchParsing() {
        val json = """
            {"query":{"pages":[
              {"pageid":2,"index":2,"title":"File:Second_clip.webm","imageinfo":[{
                 "url":"https://upload.wikimedia.org/wikipedia/commons/2/22/Second_clip.webm",
                 "descriptionurl":"https://commons.wikimedia.org/wiki/File:Second_clip.webm",
                 "thumburl":"https://upload.wikimedia.org/thumb/Second.jpg",
                 "mime":"video/webm","size":424242,
                 "extmetadata":{
                   "LicenseShortName":{"value":"CC BY-SA 4.0"},
                   "ImageDescription":{"value":"<p>A <b>clip</b> &amp; more</p>"}}}]},
              {"pageid":1,"index":1,"title":"File:First video.ogv","imageinfo":[{
                 "url":"https://upload.wikimedia.org/wikipedia/commons/1/11/First_video.ogv",
                 "mime":"video/ogg","size":100}]},
              {"pageid":3,"index":3,"title":"File:Photo.jpg","imageinfo":[{
                 "url":"https://upload.wikimedia.org/Photo.jpg","mime":"image/jpeg"}]}
            ]}}
        """.trimIndent()
        val result = OfficialSourceParsers.parseWikimediaSearch(json)
        // Search order restored via index; the still image is dropped.
        assertEquals(listOf("First video", "Second clip"), result.videos.map { it.title })
        val second = result.videos[1]
        assertEquals(OfficialSourcesCatalog.WIKIMEDIA_COMMONS, second.sourceId)
        assertEquals("CC BY-SA 4.0", second.license)
        assertEquals("A clip & more", second.description)
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/2/22/Second_clip.webm",
            second.streamOrDownloadUrl,
        )
        assertEquals(424_242L, second.fileSizeBytes)
        // Missing extmetadata/descriptionurl fall back honestly.
        assertEquals("Free licence — see file page", result.videos[0].license)
        assertTrue(result.videos[0].pageUrl.startsWith("https://commons.wikimedia.org/wiki/"))
    }

    @Test fun nasaSearchAndAssetParsing() {
        val search = """
            {"collection":{"metadata":{"total_hits":77},"items":[
              {"data":[{"nasa_id":"APOLLO11","title":"Apollo 11 Landing",
                         "description":"The Eagle has landed.","media_type":"video",
                         "center":"JSC"}],
               "links":[{"href":"https://images-assets.nasa.gov/video/APOLLO11/thumb.jpg",
                          "rel":"preview","render":"image"}]},
              {"data":[{"nasa_id":"STILL1","title":"A photo","media_type":"image"}],
               "links":[{"href":"https://images-assets.nasa.gov/image/STILL1/x.jpg"}]},
              {"data":[{"title":"No id, skipped","media_type":"video"}]}
            ]}}
        """.trimIndent()
        val result = OfficialSourceParsers.parseNasaSearch(search)
        assertEquals(77, result.totalCount)
        assertEquals(1, result.videos.size)
        val apollo = result.videos[0]
        assertEquals(OfficialSourcesCatalog.NASA, apollo.sourceId)
        assertEquals("APOLLO11", apollo.sourceItemId)
        assertEquals("https://images.nasa.gov/details/APOLLO11", apollo.pageUrl)
        assertTrue(apollo.thumbnailUrl!!.endsWith("thumb.jpg"))
        assertTrue(apollo.license.contains("JSC"))
        assertNull(apollo.streamOrDownloadUrl)

        val assets = """
            {"collection":{"items":[
              {"href":"https://images-assets.nasa.gov/video/APOLLO11/APOLLO11~small.mp4"},
              {"href":"https://images-assets.nasa.gov/video/APOLLO11/APOLLO11~orig.mp4"},
              {"href":"https://images-assets.nasa.gov/video/APOLLO11/captions.srt"},
              {"href":"https://images-assets.nasa.gov/video/APOLLO11/metadata.json"},
              {"href":"https://images-assets.nasa.gov/video/APOLLO11/APOLLO11~medium.mov"}
            ]}}
        """.trimIndent()
        val files = OfficialSourceParsers.parseNasaFiles(assets)
        assertEquals(
            listOf("APOLLO11~orig.mp4", "APOLLO11~small.mp4", "APOLLO11~medium.mov"),
            files.map { it.name },
        )
    }

    @Test fun blenderCuratedList() {
        val films = OfficialSourceParsers.blenderMovies()
        assertEquals(
            listOf(
                "Elephants Dream (2006)", "Big Buck Bunny (2008)", "Sintel (2010)",
                "Tears of Steel (2012)", "Spring (2019)", "Sprite Fright (2021)",
            ),
            films.map { it.title },
        )
        for (film in films) {
            assertEquals(OfficialSourcesCatalog.BLENDER, film.sourceId)
            assertTrue(film.license.startsWith("CC BY"))
            assertTrue(film.pageUrl.startsWith("https://"))
            assertTrue((film.durationSeconds ?: 0) > 0)
        }
        // Only known official file URLs are carried; the rest link out.
        val tears = films.first { it.title.startsWith("Tears") }
        assertEquals(
            "https://download.blender.org/demo/movies/ToS/tears_of_steel_720p.mov",
            tears.streamOrDownloadUrl,
        )
        assertNull(films.first { it.title.startsWith("Sintel") }.streamOrDownloadUrl)
        assertEquals(1, OfficialSourceParsers.blenderMovies("sintel").size)
        assertEquals(films.size, OfficialSourceParsers.blenderMovies("  ").size)
        assertTrue(OfficialSourceParsers.blenderMovies("zzzz").isEmpty())
    }

    @Test fun helpersAndMalformedInput() {
        assertEquals(3723L, OfficialSourceParsers.parseDurationSeconds("1:02:03"))
        assertEquals(123L, OfficialSourceParsers.parseDurationSeconds("02:03"))
        assertEquals(90L, OfficialSourceParsers.parseDurationSeconds("90.9"))
        assertNull(OfficialSourceParsers.parseDurationSeconds(""))
        assertNull(OfficialSourceParsers.parseDurationSeconds("soon"))
        assertNull(OfficialSourceParsers.parseDurationSeconds(null))

        assertEquals(
            "CC BY-NC-SA 3.0",
            OfficialSourceParsers.licenseLabelForUrl(
                "https://creativecommons.org/licenses/by-nc-sa/3.0/"
            ),
        )
        assertEquals(
            "Public domain (CC0)",
            OfficialSourceParsers.licenseLabelForUrl(
                "https://creativecommons.org/publicdomain/zero/1.0/"
            ),
        )
        assertEquals("a & b", OfficialSourceParsers.stripHtml("<p>a &amp; b</p>"))

        // Garbage in, empty out — parsers never throw at the UI.
        assertTrue(OfficialSourceParsers.parseArchiveSearch("").videos.isEmpty())
        assertTrue(OfficialSourceParsers.parseArchiveSearch("{broken").videos.isEmpty())
        assertTrue(OfficialSourceParsers.parseWikimediaSearch("[]").videos.isEmpty())
        assertTrue(OfficialSourceParsers.parseNasaSearch("{}").videos.isEmpty())
        assertTrue(OfficialSourceParsers.parseNasaFiles("nope").isEmpty())
    }
}
