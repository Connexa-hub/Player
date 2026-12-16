package com.brouken.player.lucent

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import com.brouken.player.PlayerActivity
import androidx.activity.ComponentActivity

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LucentLogicTest {

    private fun item(id: Long, title: String, folder: String, dur: Long = 60_000, size: Long = 1000, date: Long = id) =
        VideoItem(id, Uri.parse("content://media/$id"), title, folder, dur, size, 1920, 1080, date, "video/mp4")

    @Test fun librarySortAndSearch() {
        val items = listOf(
            item(1, "Beta tutorial", "Lectures", dur = 300_000, date = 10),
            item(2, "Alpha movie", "Movies", dur = 100_000, date = 30),
            item(3, "Gamma clip", "Lectures", dur = 200_000, date = 20),
        )
        assertEquals(listOf(2L, 3L, 1L), LibraryLogic.sort(items, LibrarySort.RECENT).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), LibraryLogic.sort(items, LibrarySort.NAME).map { it.id })
        assertEquals(listOf(1L, 3L, 2L), LibraryLogic.sort(items, LibrarySort.DURATION).map { it.id })
        assertEquals(2, LibraryLogic.search(items, "lectures").size)
        assertEquals(1, LibraryLogic.search(items, "alpha").size)
        assertEquals(3, LibraryLogic.search(items, "  ").size)
    }

    @Test fun libraryGroupingAndFormatting() {
        val items = listOf(
            item(1, "a", "Movies", date = 5),
            item(2, "b", "Lectures", date = 50),
            item(3, "c", "Movies", date = 9),
        )
        val groups = LibraryLogic.groupByFolder(items)
        assertEquals("Lectures", groups[0].first)
        assertEquals(listOf(3L, 1L), groups[1].second.map { it.id })
        assertEquals("1:02:03", LibraryLogic.formatDuration(3_723_000))
        assertEquals("2:05", LibraryLogic.formatDuration(125_000))
        assertEquals("1.5 MB", LibraryLogic.formatSize(1_572_864))
        assertEquals("1080p", items[0].resolutionLabel)
    }

    @Test fun downloadNamingAndHlsDetection() {
        assertEquals("My Video.mp4", DownloadLogic.fileNameFor("https://x.com/a/My%20Video.mp4?token=1"))
        assertEquals("clip.mkv", DownloadLogic.fileNameFor("https://x.com/dl", "attachment; filename=\"clip.mkv\""))
        assertTrue(DownloadLogic.isHls("https://x.com/live/stream.m3u8?x=1"))
        assertFalse(DownloadLogic.isHls("https://x.com/video.mp4"))
        assertEquals("a_b.mp4", DownloadLogic.sanitize("a/b.mp4"))
    }

    @Test fun hlsParsing() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000
            high/index.m3u8
        """.trimIndent()
        assertEquals("https://cdn.example.com/v/high/index.m3u8",
            HlsParser.variantUrl(master, "https://cdn.example.com/v/master.m3u8"))
        val media = """
            #EXTM3U
            #EXTINF:6.0,
            seg1.ts
            #EXTINF:6.0,
            https://cdn.example.com/abs/seg2.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val playlist = HlsParser.parseMediaPlaylist(media, "https://cdn.example.com/v/high/index.m3u8")
        assertEquals(2, playlist.segments.size)
        assertEquals("https://cdn.example.com/v/high/seg1.ts", playlist.segments[0])
        assertFalse(playlist.isLive)
        assertFalse(playlist.encrypted)
        val live = HlsParser.parseMediaPlaylist("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128\nseg.ts\n", "https://x.com/a.m3u8")
        assertTrue(live.isLive)
        assertTrue(live.encrypted)
    }

    @Test fun converterPresetsAndNames() {
        assertEquals("Lecture-720p.mp4", ConverterLogic.outputName("Lecture.mkv", ConvertPreset.SMALLER_720))
        assertEquals("Lecture-audio.m4a", ConverterLogic.outputName("Lecture.mp4", ConvertPreset.AUDIO_M4A))
        assertEquals(ConvertPreset.SMALLER_720, ConverterLogic.presetByName("nope"))
        assertTrue(ConvertPreset.AUDIO_M4A.audioOnly)
    }

    @Test fun subtitleMatchingAndShift() {
        assertTrue(SubtitleLogic.matchScore("The Matrix 1999.mkv", "The.Matrix.1999.1080p.srt") > 0.8)
        assertEquals(0.0, SubtitleLogic.matchScore("Alpha.mkv", "completely different.srt"), 0.001)
        assertEquals("The Matrix", SubtitleLogic.cleanQuery("The.Matrix.1080p.BluRay.x264.mkv"))
        val srt = "1\n00:00:01,000 --> 00:00:02,500\nHello\n"
        assertEquals("1\n00:00:02,500 --> 00:00:04,000\nHello\n", SubtitleLogic.shiftSubtitleText(srt, 1500))
        assertTrue(SubtitleLogic.shiftSubtitleText(srt, -5000).contains("00:00:00,000"))
        val vtt = "00:01:00.000 --> 00:01:02.000\nHi"
        assertTrue(SubtitleLogic.shiftSubtitleText(vtt, 1000).startsWith("00:01:01.000"))
    }

    @Test fun openSubtitlesHash() {
        val f = File.createTempFile("hash", ".bin")
        try {
            f.writeBytes(ByteArray(200_000) { (it % 251).toByte() })
            val hash = SubtitleLogic.openSubtitlesHash(f)
            assertTrue(hash != null && hash.length == 16)
            val small = File.createTempFile("small", ".bin")
            small.writeBytes(ByteArray(100))
            assertNull(SubtitleLogic.openSubtitlesHash(small))
            small.delete()
        } finally { f.delete() }
    }

    @Test fun bookmarksAndStreamsRoundTrip() {
        val bookmarks = listOf(
            Bookmark("content://media/1", 61_000, "Key point\twith tab\nand newline", 123L),
            Bookmark("https://x.com/v.mp4", 5_000, "", 124L),
        )
        assertEquals(bookmarks, LucentPrefs.decodeBookmarks(LucentPrefs.encodeBookmarks(bookmarks)))
        val streams = listOf(RecentStream("https://x.com/a.m3u8", "Title\tTab", 99L))
        assertEquals(streams, LucentPrefs.decodeStreams(LucentPrefs.encodeStreams(streams)))
        assertTrue(LucentPrefs.decodeBookmarks("").isEmpty())
    }

    @Test fun downloadTaskMath() {
        val task = DownloadTask("1", "https://x.com/v.mp4", "v.mp4",
            downloadedBytes = 500, totalBytes = 1000, speedBps = 100)
        assertEquals(0.5f, task.fraction, 0.001f)
        assertEquals(5L, task.etaSec)
    }

    @Test fun greetingUsesNameOnlyWhenSet() {
        assertEquals("Good morning", GreetingLogic.greetingForHour(9, ""))
        assertEquals("Good afternoon, Alex", GreetingLogic.greetingForHour(14, "  Alex  "))
        assertEquals("Good evening, Mary Jane", GreetingLogic.greetingForHour(19, "Mary   Jane"))
        assertEquals("Good night, Sam", GreetingLogic.greetingForHour(23, "Sam"))
        assertEquals("", GreetingLogic.cleanName("   "))
        assertEquals(40, GreetingLogic.cleanName("x".repeat(60)).length)
    }

    @Test fun analyticsComputesRealTotals() {
        val videos = listOf(
            VideoItem(1, Uri.parse("content://media/1"), "a", "Movies", 3_600_000, 2_000_000_000, 1920, 1080, 10, "video/mp4"),
            VideoItem(2, Uri.parse("content://media/2"), "b", "Movies", 600_000, 500_000_000, 1080, 1920, 20, "video/mp4"),
            VideoItem(3, Uri.parse("content://media/3"), "c", "Lectures", 1_200_000, 250_000_000, 1280, 720, 30, "video/mp4"),
        )
        val history = listOf(
            HistorySnapshot("content://media/1", "a", 3_600_000, 1_800_000, 100, 3, true),
            HistorySnapshot("content://media/2", "b", 600_000, 595_000, 200, 1, false),
            HistorySnapshot("content://media/9", "gone", 60_000, 30_000, 300, 2, true),
        )
        val data = AnalyticsLogic.compute(
            videos, history, emptyList(),
            listOf(DownloadTask("d", "https://x/v.mp4", "v.mp4", state = DownloadState.DONE)),
            listOf(ConvertTask("c", "a", ConvertPreset.SMALLER_720, state = ConvertState.RUNNING)),
            bookmarksCount = 4, recentStreamsCount = 2,
        )
        assertEquals(3, data.totalVideos)
        assertEquals(2_750_000_000L, data.totalSizeBytes)
        assertEquals(5_400_000L, data.totalDurationMs)
        assertEquals(2, data.folderCount)
        assertEquals(1, data.continueWatchingCount)
        assertEquals(2, data.favouritesCount)
        assertEquals(1, data.finishedCount)
        assertEquals(6, data.totalPlays)
        assertEquals(2_425_000L, data.progressMs)
        assertEquals(1, data.downloadsDoneThisSession)
        assertEquals(1, data.conversionsActive)
        // Portrait 1080x1920 counts as 1080p, not 1440p.
        assertEquals(listOf(ResolutionStat("1080p", 2), ResolutionStat("720p", 1)), data.resolutions)
        assertEquals("Movies", data.topFolders[0].name)
        assertEquals(2, data.topFolders[0].count)
        assertEquals(listOf(2L, 1L), data.recentlyWatched.map { it.id })
        assertEquals("1h 30m", AnalyticsLogic.formatTotalDuration(5_400_000))
        assertEquals("45m", AnalyticsLogic.formatTotalDuration(2_700_000))
        assertEquals("1080p", AnalyticsLogic.resolutionBucket(1080, 1920))
        assertEquals("Unknown", AnalyticsLogic.resolutionBucket(0, 0))
    }

    @Test fun analyticsEmptyState() {
        val data = AnalyticsLogic.compute(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), 0, 0)
        assertEquals(0, data.totalVideos)
        assertTrue(data.resolutions.isEmpty())
        assertTrue(data.topFolders.isEmpty())
        assertEquals("0m", AnalyticsLogic.formatTotalDuration(0))
    }

    /**
     * Regression for the v0.199 crash-on-play: the Compose controls overlay needs a
     * ViewTreeLifecycleOwner, which only a ComponentActivity host provides. If
     * PlayerActivity ever goes back to a plain Activity, tapping any video crashes.
     */
    @Test fun playerActivityProvidesComposeLifecycleOwner() {
        assertTrue(
            "PlayerActivity must extend ComponentActivity for Compose controls",
            ComponentActivity::class.java.isAssignableFrom(PlayerActivity::class.java),
        )
    }
}
