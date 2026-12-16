package com.brouken.player.lucent

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brouken.player.core.library.HistoryEntry
import com.brouken.player.core.library.ResumePolicy
import java.io.File

/** Snapshot of one history row, decoupled from Room for pure analytics math. */
data class HistorySnapshot(
    val uri: String,
    val title: String?,
    val durationMs: Long,
    val lastPositionMs: Long,
    val lastPlayedAtEpochMs: Long,
    val playCount: Int,
    val isFavorite: Boolean,
) {
    companion object {
        fun of(e: HistoryEntry) = HistorySnapshot(
            e.uri, e.title, e.durationMs, e.lastPositionMs, e.lastPlayedAtEpochMs, e.playCount, e.isFavorite,
        )
    }
}

data class FolderStat(val name: String, val count: Int, val sizeBytes: Long, val durationMs: Long)
data class ResolutionStat(val label: String, val count: Int)

data class AnalyticsData(
    val totalVideos: Int,
    val totalSizeBytes: Long,
    val totalDurationMs: Long,
    val folderCount: Int,
    val continueWatchingCount: Int,
    val favouritesCount: Int,
    val finishedCount: Int,
    val totalPlays: Int,
    /** Sum of saved resume positions — honest "progress into videos", not lifetime watch time. */
    val progressMs: Long,
    val lucentFilesCount: Int,
    val lucentFilesSizeBytes: Long,
    val downloadsDoneThisSession: Int,
    val downloadsActive: Int,
    val conversionsDoneThisSession: Int,
    val conversionsActive: Int,
    val bookmarksCount: Int,
    val recentStreamsCount: Int,
    val resolutions: List<ResolutionStat>,
    val topFolders: List<FolderStat>,
    val recentlyWatched: List<VideoItem>,
    val continueWatching: List<VideoItem>,
)

/**
 * Real analytics computed from the MediaStore library + Lucent's own history/download
 * stores. No invented numbers: session-only counts are labelled as such in the UI.
 */
object AnalyticsLogic {

    /** Bucket by the shorter side so portrait videos classify correctly. */
    fun resolutionBucket(width: Int, height: Int): String {
        val side = when {
            width > 0 && height > 0 -> minOf(width, height)
            height > 0 -> height
            width > 0 -> width
            else -> 0
        }
        return when {
            side >= 2160 -> "4K"
            side >= 1440 -> "1440p"
            side >= 1080 -> "1080p"
            side >= 720 -> "720p"
            side >= 480 -> "480p"
            side > 0 -> "SD"
            else -> "Unknown"
        }
    }

    private val RESOLUTION_ORDER = listOf("4K", "1440p", "1080p", "720p", "480p", "SD", "Unknown")

    fun compute(
        videos: List<VideoItem>,
        history: List<HistorySnapshot>,
        lucentFiles: List<File>,
        downloadTasks: List<DownloadTask>,
        convertTasks: List<ConvertTask>,
        bookmarksCount: Int,
        recentStreamsCount: Int,
    ): AnalyticsData {
        val byUri = history.associateBy { it.uri }
        val continueWatching = videos.filter { item ->
            byUri[item.uri.toString()]?.let { ResumePolicy.isResumable(it.lastPositionMs, it.durationMs) } == true
        }.sortedByDescending { byUri[it.uri.toString()]?.lastPlayedAtEpochMs ?: 0L }
        val recentlyWatched = videos.filter { item ->
            byUri[item.uri.toString()]?.let { it.lastPlayedAtEpochMs > 0 || it.playCount > 0 } == true
        }.sortedByDescending { byUri[it.uri.toString()]?.lastPlayedAtEpochMs ?: 0L }
        val resolutions = videos.groupingBy { resolutionBucket(it.width, it.height) }.eachCount()
            .entries.sortedBy { RESOLUTION_ORDER.indexOf(it.key).let { i -> if (i < 0) 99 else i } }
            .map { ResolutionStat(it.key, it.value) }
        val topFolders = videos.groupBy { it.folder.ifBlank { "Videos" } }
            .map { (name, items) ->
                FolderStat(name, items.size, items.sumOf { it.sizeBytes }, items.sumOf { it.durationMs })
            }
            .sortedWith(compareByDescending<FolderStat> { it.count }.thenByDescending { it.sizeBytes })
        return AnalyticsData(
            totalVideos = videos.size,
            totalSizeBytes = videos.sumOf { it.sizeBytes },
            totalDurationMs = videos.sumOf { it.durationMs },
            folderCount = topFolders.size,
            continueWatchingCount = continueWatching.size,
            favouritesCount = history.count { it.isFavorite },
            finishedCount = history.count {
                it.durationMs > 0 && it.lastPositionMs >= it.durationMs - ResumePolicy.END_THRESHOLD_MS &&
                    it.lastPositionMs >= ResumePolicy.MIN_POSITION_MS
            },
            totalPlays = history.sumOf { it.playCount },
            progressMs = history.sumOf { it.lastPositionMs.coerceAtLeast(0) },
            lucentFilesCount = lucentFiles.size,
            lucentFilesSizeBytes = lucentFiles.sumOf { it.length() },
            downloadsDoneThisSession = downloadTasks.count { it.state == DownloadState.DONE },
            downloadsActive = downloadTasks.count {
                it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED ||
                    it.state == DownloadState.PAUSED
            },
            conversionsDoneThisSession = convertTasks.count { it.state == ConvertState.DONE },
            conversionsActive = convertTasks.count { it.state == ConvertState.RUNNING },
            bookmarksCount = bookmarksCount,
            recentStreamsCount = recentStreamsCount,
            resolutions = resolutions,
            topFolders = topFolders,
            recentlyWatched = recentlyWatched,
            continueWatching = continueWatching,
        )
    }

    /** "12h 34m" / "45m" / "30s" for totals. */
    fun formatTotalDuration(ms: Long): String {
        if (ms <= 0) return "0m"
        val totalSec = ms / 1000
        val h = totalSec / 3600; val m = (totalSec % 3600) / 60; val s = totalSec % 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m"
            else -> "${s}s"
        }
    }
}

@Composable
fun AnalyticsStatCard(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier.then(if (onClick != null) Modifier.pressScale(onClick) else Modifier),
    ) {
        Column(Modifier.padding(16.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(8.dp).size(19.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(value, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(label, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun AnimatedBar(fraction: Float, color: Color) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val animated by animateFloatAsState(
        targetValue = if (started) fraction.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(700), label = "analyticsBar",
    )
    LinearProgressIndicator(
        progress = { animated },
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}

/**
 * Full analytics screen. Every card/row opens the relevant filtered view.
 * Callbacks are wired in HomeActivity.
 */
@Composable
fun AnalyticsScreen(
    data: AnalyticsData,
    historyByUri: Map<String, HistoryEntry>,
    onBack: () -> Unit,
    onOpenAllVideos: () -> Unit,
    onOpenLargestVideos: () -> Unit,
    onOpenLongestVideos: () -> Unit,
    onOpenContinueWatching: () -> Unit,
    onOpenFavourites: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenResolution: (String) -> Unit,
    onPlay: (VideoItem) -> Unit,
    onMore: (VideoItem) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("Analytics", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                Text("Your library, in numbers — computed on this phone",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (data.totalVideos == 0 && data.lucentFilesCount == 0) {
                item {
                    EmptyState(
                        Icons.Filled.BarChart, "Nothing to analyse yet",
                        "Allow video access or download/stream a video and your analytics " +
                            "will appear here — totals, quality mix, top folders and more.",
                        "See your videos", onOpenAllVideos,
                    )
                }
            }
            item {
                GradientHero(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.BarChart, contentDescription = null, tint = Color.White,
                                modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("${data.totalVideos} videos", color = Color.White, fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${LibraryLogic.formatSize(data.totalSizeBytes).ifBlank { "0 B" }} · " +
                                "${AnalyticsLogic.formatTotalDuration(data.totalDurationMs)} of video · " +
                                "${data.folderCount} folders",
                            color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp,
                        )
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnalyticsStatCard(Icons.Filled.Movie, "${data.totalVideos}", "Videos in library",
                            Modifier.weight(1f), onOpenAllVideos)
                        AnalyticsStatCard(Icons.Filled.Storage,
                            LibraryLogic.formatSize(data.totalSizeBytes).ifBlank { "0 B" },
                            "Library size — tap for largest", Modifier.weight(1f), onOpenLargestVideos)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnalyticsStatCard(Icons.Filled.Timer,
                            AnalyticsLogic.formatTotalDuration(data.totalDurationMs),
                            "Total duration — tap for longest", Modifier.weight(1f), onOpenLongestVideos)
                        AnalyticsStatCard(Icons.Filled.Folder, "${data.folderCount}", "Folders",
                            Modifier.weight(1f), onOpenFolders)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnalyticsStatCard(Icons.Filled.PlayArrow, "${data.continueWatchingCount}",
                            "Continue watching", Modifier.weight(1f), onOpenContinueWatching)
                        AnalyticsStatCard(Icons.Filled.Favorite, "${data.favouritesCount}", "Favourites",
                            Modifier.weight(1f), onOpenFavourites)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnalyticsStatCard(Icons.Filled.History, "${data.totalPlays}",
                            "Plays recorded · ${data.finishedCount} finished", Modifier.weight(1f),
                            onOpenContinueWatching)
                        AnalyticsStatCard(Icons.Filled.Timer,
                            AnalyticsLogic.formatTotalDuration(data.progressMs),
                            "Progress saved into videos", Modifier.weight(1f), onOpenContinueWatching)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnalyticsStatCard(
                            Icons.Filled.CloudDownload, "${data.lucentFilesCount}",
                            "Downloads & conversions on device · " +
                                LibraryLogic.formatSize(data.lucentFilesSizeBytes).ifBlank { "0 B" },
                            Modifier.weight(1f), onOpenDownloads,
                        )
                        AnalyticsStatCard(
                            Icons.Filled.Download,
                            "${data.downloadsDoneThisSession + data.conversionsDoneThisSession}",
                            "Finished this session" +
                                if (data.downloadsActive + data.conversionsActive > 0)
                                    " · ${data.downloadsActive + data.conversionsActive} in progress" else "",
                            Modifier.weight(1f), onOpenDownloads,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnalyticsStatCard(Icons.Filled.Bookmark, "${data.bookmarksCount}",
                            "Bookmarks & timestamp notes", Modifier.weight(1f), onOpenContinueWatching)
                        AnalyticsStatCard(Icons.Filled.Transform, "${data.recentStreamsCount}",
                            "Recent streams saved", Modifier.weight(1f), onOpenDownloads)
                    }
                }
            }
            if (data.resolutions.isNotEmpty()) {
                item { SectionTitle("Quality mix") }
                item {
                    Column(Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(13.dp)) {
                        val max = data.resolutions.maxOf { it.count }.coerceAtLeast(1)
                        data.resolutions.forEach { stat ->
                            Column(Modifier.pressScale { onOpenResolution(stat.label) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(stat.label, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                        modifier = Modifier.weight(1f))
                                    Text("${stat.count} videos · " +
                                        "${if (data.totalVideos > 0) stat.count * 100 / data.totalVideos else 0}%",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                }
                                Spacer(Modifier.height(5.dp))
                                AnimatedBar(stat.count.toFloat() / max, MaterialTheme.colorScheme.primary)
                            }
                        }
                        Text("Tap a quality to see only those videos.",
                            fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (data.topFolders.isNotEmpty()) {
                item { SectionTitle("Top folders") }
                items(data.topFolders.take(8), key = { it.name }) { folder ->
                    val max = data.topFolders.maxOf { it.count }.coerceAtLeast(1)
                    Column(
                        Modifier.fillMaxWidth().pressScale { onOpenFolder(folder.name) }
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
                                Icon(Icons.Filled.Folder, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(8.dp).size(18.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(folder.name, fontWeight = FontWeight.Bold, fontSize = 15.5.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${folder.count} videos · ${LibraryLogic.formatSize(folder.sizeBytes)} · " +
                                    AnalyticsLogic.formatTotalDuration(folder.durationMs),
                                    fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        AnimatedBar(folder.count.toFloat() / max,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
                    }
                }
            }
            if (data.recentlyWatched.isNotEmpty()) {
                item { SectionTitle("Recently watched") }
                items(data.recentlyWatched.take(10), key = { it.id }) { item ->
                    val entry = historyByUri[item.uri.toString()]
                    VideoListRow(
                        item = item,
                        watchedFraction = entry?.let {
                            ResumePolicy.watchedFraction(it.lastPositionMs, it.durationMs)
                        },
                        isFavorite = entry?.isFavorite == true,
                        onClick = { onPlay(item) },
                        onMore = { onMore(item) },
                    )
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}
