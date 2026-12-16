package com.brouken.player.lucent

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun VideoThumbnail(item: VideoItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id) { bitmap = LibraryRepository.thumbnail(context, item) }
    Box(
        modifier = modifier.clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                        Color(0xFF5FE3D0).copy(alpha = 0.65f),
                    )
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Filled.Movie, contentDescription = null, tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(34.dp))
        }
        // duration + resolution badges
        Row(
            modifier = Modifier.align(Alignment.BottomStart).padding(7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Badge(LibraryLogic.formatDuration(item.durationMs))
            if (item.resolutionLabel.isNotEmpty()) Badge(item.resolutionLabel)
        }
    }
}

@Composable
private fun Badge(text: String) {
    Surface(shape = RoundedCornerShape(7.dp), color = Color.Black.copy(alpha = 0.62f)) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
fun VideoGridCard(
    item: VideoItem,
    watchedFraction: Float?,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    Column(modifier = Modifier.pressScale(onClick)) {
        Box {
            VideoThumbnail(item, Modifier.fillMaxWidth().aspectRatio(16f / 10f))
            if (isFavorite) {
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.5f),
                    modifier = Modifier.align(Alignment.TopStart).padding(7.dp)) {
                    Icon(Icons.Filled.Favorite, contentDescription = "Favourite", tint = Color(0xFFFF6B9D),
                        modifier = Modifier.padding(5.dp).size(14.dp))
                }
            }
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)) {
                IconButton(onClick = onMore, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More actions", tint = Color.White,
                        modifier = Modifier.size(17.dp))
                }
            }
            if (watchedFraction != null && watchedFraction > 0.01f) {
                LinearProgressIndicator(
                    progress = { watchedFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.35f),
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2,
            overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
        Text(
            listOf(item.folder, LibraryLogic.formatSize(item.sizeBytes)).filter { it.isNotBlank() }.joinToString(" · "),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun VideoListRow(
    item: VideoItem,
    watchedFraction: Float?,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().pressScale(onClick).padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            VideoThumbnail(item, Modifier.width(118.dp).aspectRatio(16f / 10f))
            if (watchedFraction != null && watchedFraction > 0.01f) {
                LinearProgressIndicator(
                    progress = { watchedFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).width(118.dp).height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.35f),
                )
            }
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(
                listOf(item.folder, LibraryLogic.formatSize(item.sizeBytes)).filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isFavorite) Icon(Icons.Filled.Favorite, contentDescription = null, tint = Color(0xFFFF6B9D),
            modifier = Modifier.size(17.dp))
        IconButton(onClick = onMore) {
            Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LucentSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        // Clear of the navigation/gesture bar on every device.
        Column(Modifier.navigationBarsPadding().padding(bottom = 26.dp)) { content() }
    }
}

@Composable
fun SheetAction(icon: ImageVector, label: String, subtitle: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().pressScale(onClick).padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = CircleShape,
            color = if (danger) MaterialTheme.colorScheme.error.copy(alpha = 0.13f)
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)) {
            Icon(icon, contentDescription = null,
                tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(9.dp).size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Item actions bottom sheet — every row does its thing. */
@Composable
fun VideoActionsSheet(
    item: VideoItem,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    isWatchLater: Boolean = false,
    onToggleWatchLater: () -> Unit = {},
    onConvert: () -> Unit,
    onSubtitles: () -> Unit,
    onShare: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onMoveToVault: () -> Unit = {},
    onCopyToVault: () -> Unit = {},
) {
    LucentSheet(onDismiss) {
        Row(Modifier.padding(horizontal = 22.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            VideoThumbnail(item, Modifier.width(96.dp).aspectRatio(16f / 10f))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(LibraryLogic.formatDuration(item.durationMs), item.resolutionLabel,
                        LibraryLogic.formatSize(item.sizeBytes)).filter { it.isNotBlank() }.joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetAction(Icons.Filled.PlayArrow, "Play") { onPlay() }
        SheetAction(Icons.Filled.PlaylistPlay, "Play folder as queue", "Next/previous moves through this folder") { onPlayQueue() }
        SheetAction(
            if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            if (isFavorite) "Remove from favourites" else "Add to favourites",
        ) { onToggleFavorite() }
        SheetAction(
            Icons.Filled.WatchLater,
            if (isWatchLater) "Remove from Watch later" else "Add to Watch later",
            "Your list on Home",
        ) { onToggleWatchLater() }
        SheetAction(Icons.Filled.Transform, "Convert", "Smaller size, 720p/480p, or audio only — fast, hardware-accelerated") { onConvert() }
        SheetAction(Icons.Filled.Subtitles, "Subtitles", "Find online or attach a subtitle file") { onSubtitles() }
        SheetAction(Icons.Filled.Lock, "Move to Vault",
            "Encrypted and hidden from library and gallery") { onMoveToVault() }
        SheetAction(Icons.Filled.LockOpen, "Copy to Vault",
            "Keep the original, hide a copy in the vault") { onCopyToVault() }
        SheetAction(Icons.Filled.Share, "Share") { onShare() }
        SheetAction(Icons.Filled.Info, "Details") { onDetails() }
        SheetAction(Icons.Filled.Delete, "Delete", danger = true) { onDelete() }
    }
}

@Composable
fun ConvertSheet(
    title: String,
    defaultPreset: ConvertPreset,
    onDismiss: () -> Unit,
    onConvert: (ConvertPreset) -> Unit,
) {
    var selected by remember { mutableStateOf(defaultPreset) }
    LucentSheet(onDismiss) {
        SheetHeader("Convert", "$title\nOutput is saved to Movies/Lucent and your Downloads tab.")
        ConvertPreset.entries.forEach { preset ->
            Row(
                modifier = Modifier.fillMaxWidth().pressScale { selected = preset }
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = CircleShape,
                    color = if (preset == selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant) {
                    Icon(Icons.Filled.Transform, contentDescription = null,
                        tint = if (preset == selected) MaterialTheme.colorScheme.onPrimary
                               else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(9.dp).size(19.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(preset.label, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                    Text(preset.description, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (preset == selected) Icon(Icons.Filled.CheckCircle, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            PillButton("Convert now", Icons.Filled.Transform) { onConvert(selected) }
        }
        Text(
            "Uses your phone's hardware encoder where available. Lucent converts to MP4/M4A; " +
                "it doesn't write MKV/AVI containers.",
            fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
        )
    }
}

@Composable
fun DetailsSheet(item: VideoItem, onDismiss: () -> Unit) {
    LucentSheet(onDismiss) {
        SheetHeader(item.title)
        val rows = listOf(
            "Folder" to item.folder,
            "Duration" to LibraryLogic.formatDuration(item.durationMs),
            "Resolution" to if (item.width > 0) "${item.width} × ${item.height} (${item.resolutionLabel})" else "Unknown",
            "Size" to LibraryLogic.formatSize(item.sizeBytes),
            "Format" to (item.mimeType ?: "Unknown"),
            "Location" to item.uri.toString(),
        )
        rows.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 7.dp)) {
                Text(k, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.width(105.dp))
                Text(v, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Subtitle lookup sheet: online search (OpenSubtitles, needs the user's free API key —
 * explained honestly when missing) + local file attach.
 */
@Composable
fun SubtitlesSheet(
    videoTitle: String,
    prefs: LucentPrefs,
    onDismiss: () -> Unit,
    onAttachLocal: () -> Unit,
    onOpenSettings: () -> Unit,
    onDownloaded: (File) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var language by remember { mutableStateOf(prefs.subtitleLanguage) }
    var results by remember { mutableStateOf<List<SubtitleResult>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val configured = OpenSubtitlesProvider.isConfigured(prefs)
    val languages = listOf("en" to "English", "es" to "Spanish", "fr" to "French", "pt" to "Portuguese",
        "ar" to "Arabic", "hi" to "Hindi", "de" to "German", "it" to "Italian")

    LucentSheet(onDismiss) {
        SheetHeader("Subtitles", SubtitleLogic.cleanQuery(videoTitle))
        Row(
            Modifier.padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            languages.take(4).forEach { (code, label) ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (language == code) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.pressScale { language = code; prefs.subtitleLanguage = code },
                ) {
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = if (language == code) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            languages.drop(4).forEach { (code, label) ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (language == code) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.pressScale { language = code; prefs.subtitleLanguage = code },
                ) {
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = if (language == code) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (!configured) {
            Text(
                "Online subtitle search uses OpenSubtitles, which needs a free key. " +
                    "Add yours once in Settings → Subtitles and search works right here. " +
                    "You can always attach a subtitle file from your phone.",
                fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 22.dp),
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Add free key", Icons.Filled.Subtitles) { onOpenSettings() }
                PillButton("Attach file", Icons.Filled.Folder, filled = false) { onAttachLocal() }
            }
        } else {
            Row(Modifier.padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (busy) "Searching…" else "Search online", Icons.Filled.Subtitles) {
                    if (!busy) {
                        busy = true; error = null
                        scope.launch {
                            runCatching {
                                OpenSubtitlesProvider.search(
                                    prefs, SubtitleLogic.cleanQuery(videoTitle), language, null,
                                )
                            }.onSuccess { results = it }
                                .onFailure { error = it.message }
                            busy = false
                        }
                    }
                }
                PillButton("Attach file", Icons.Filled.Folder, filled = false) { onAttachLocal() }
            }
            if (busy) {
                Row(Modifier.padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Searching OpenSubtitles…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp))
            }
            results?.let { list ->
                if (list.isEmpty() && !busy) {
                    Text("No subtitles found for this title/language. Try another language or attach a file.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
                }
                LazyColumn(Modifier.height(280.dp)) {
                    items(list) { result ->
                        Row(
                            modifier = Modifier.fillMaxWidth().pressScale {
                                scope.launch {
                                    runCatching {
                                        val dir = File(LibraryRepository.lucentMediaDir(context), "Subtitles")
                                            .apply { mkdirs() }
                                        OpenSubtitlesProvider.download(prefs, result, dir)
                                    }.onSuccess { onDownloaded(it) }
                                        .onFailure {
                                            Toast.makeText(context, it.message ?: "Download failed", Toast.LENGTH_LONG).show()
                                        }
                                }
                            }.padding(horizontal = 22.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Subtitles, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(result.fileName, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${result.language.uppercase()} · ${result.downloads} downloads · ★ ${"%.1f".format(result.rating)}",
                                    fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Filled.Download, contentDescription = "Download subtitle")
                        }
                    }
                }
            }
        }
    }
}

/** Stream tab: paste-and-play + download + recent streams. */
@Composable
fun StreamTab(
    prefs: LucentPrefs,
    onPlayStream: (String, String, String) -> Unit,
    onDownloadStream: (String) -> Unit,
    refreshKey: Int,
    onOpenSources: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var url by remember { mutableStateOf("") }
    var showDrm by remember { mutableStateOf(false) }
    var drmLicenseUrl by remember { mutableStateOf("") }
    var drmHeaders by remember { mutableStateOf("") }
    var recents by remember(refreshKey) { mutableStateOf(prefs.recentStreams()) }

    fun valid(u: String): Boolean {
        val t = u.trim()
        return (t.startsWith("http://") || t.startsWith("https://") || t.startsWith("rtsp://")) &&
            t.contains('.') && !t.contains(' ')
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            GradientHero(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                Column {
                    Icon(Icons.Filled.Link, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Stream anything", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("HLS, DASH, RTSP or a direct video link — paste it and play instantly.",
                        color = Color.White.copy(alpha = 0.88f), fontSize = 14.sp)
                }
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                    .pressScale(onOpenSources),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Public, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Official sources", fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                        Text("Free films from Internet Archive, NASA, Wikimedia and more — search, stream or download",
                            fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Column(Modifier.padding(horizontal = 20.dp)) {
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("Stream URL") },
                    placeholder = { Text("https://…/video.m3u8") },
                    singleLine = false,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(onClick = {
                            clipboard.getText()?.text?.let { url = it.trim() }
                        }) { Icon(Icons.Filled.ContentPaste, contentDescription = "Paste") }
                    },
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Play stream", Icons.Filled.PlayArrow) {
                        val drmError = DrmConfigLogic.validate(drmLicenseUrl)
                        when {
                            !valid(url) -> Toast.makeText(context,
                                "Enter a valid http(s) or rtsp stream URL", Toast.LENGTH_SHORT).show()
                            drmError != null -> Toast.makeText(context, drmError, Toast.LENGTH_LONG).show()
                            else -> onPlayStream(url.trim(), drmLicenseUrl.trim(), drmHeaders.trim())
                        }
                    }
                    PillButton("Download", Icons.Filled.Download, filled = false) {
                        val u = url.trim()
                        when {
                            !valid(u) -> Toast.makeText(context, "Enter a valid URL first", Toast.LENGTH_SHORT).show()
                            u.startsWith("rtsp://") -> Toast.makeText(context,
                                "RTSP streams can play but can't be downloaded", Toast.LENGTH_LONG).show()
                            drmLicenseUrl.isNotBlank() -> Toast.makeText(context,
                                "Protected (Widevine) streams play in Lucent but can't be downloaded",
                                Toast.LENGTH_LONG).show()
                            else -> onDownloadStream(u)
                        }
                    }
                }
                Text(
                    "Downloads work for direct video files and finished (VOD) HLS streams. " +
                        "Encrypted/DRM streams can't be downloaded.",
                    fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(
                            Modifier.fillMaxWidth().pressScale { showDrm = !showDrm },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Protected stream (Widevine)", fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp)
                                Text("Play DRM-protected DASH you're entitled to watch",
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(if (showDrm) "Hide" else "Set up",
                                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        if (showDrm) {
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = drmLicenseUrl, onValueChange = { drmLicenseUrl = it },
                                label = { Text("Widevine licence server URL") },
                                placeholder = { Text("https://provider.example/license") },
                                singleLine = false, shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = drmHeaders, onValueChange = { drmHeaders = it },
                                label = { Text("Licence headers (optional, one per line)") },
                                placeholder = { Text("Authorization: Bearer …") },
                                singleLine = false, shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Your provider licenses playback to your account/device; Lucent " +
                                    "requests that licence and plays the stream. Lucent never " +
                                    "extracts keys or downloads protected content. Leave the " +
                                    "licence URL blank if it's already inside the stream manifest.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (recents.isNotEmpty()) {
            item { SectionTitle("Recent streams") }
            items(recents, key = { it.url }) { stream ->
                Row(
                    modifier = Modifier.fillMaxWidth().pressScale { onPlayStream(stream.url, stream.drmLicenseUrl, stream.drmHeaders) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(9.dp).size(19.dp))
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stream.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (stream.drmLicenseUrl.isNotBlank()) "Widevine protected · " + stream.url
                            else stream.url,
                            fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = {
                        prefs.removeRecentStream(stream.url)
                        recents = prefs.recentStreams()
                    }) { Icon(Icons.Filled.Delete, contentDescription = "Remove") }
                }
            }
        }
        item { Spacer(Modifier.height(110.dp)) }
    }
}

/** Downloads tab: active download/convert tasks + finished Lucent files. */
@Composable
fun DownloadsTab(
    downloadTasks: List<DownloadTask>,
    convertTasks: List<ConvertTask>,
    downloadedFiles: List<File>,
    onPlayFile: (File) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onCancelConvert: (String) -> Unit,
    onAddDownload: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Downloads", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Offline videos, conversions and transfers",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                }
                PillButton("Add", Icons.Filled.CloudDownload) { onAddDownload() }
            }
        }
        if (downloadTasks.isEmpty() && convertTasks.isEmpty() && downloadedFiles.isEmpty()) {
            item {
                EmptyState(
                    Icons.Filled.CloudDownload, "Nothing here yet",
                    "Download a video from a link, or convert one from your library — " +
                        "it will live here, ready to watch offline.",
                    "Download from link", onAddDownload,
                )
            }
        }
        items(downloadTasks, key = { "d" + it.id }) { task ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (task.state) {
                                DownloadState.DONE -> Icons.Filled.CheckCircle
                                DownloadState.FAILED -> Icons.Filled.ErrorOutline
                                else -> Icons.Filled.Download
                            },
                            contentDescription = null,
                            tint = if (task.state == DownloadState.FAILED) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(task.fileName, fontWeight = FontWeight.Medium, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text(
                                when (task.state) {
                                    DownloadState.DOWNLOADING ->
                                        "${LibraryLogic.formatSize(task.downloadedBytes)}" +
                                            (if (task.totalBytes > 0) " of ${LibraryLogic.formatSize(task.totalBytes)}" else "") +
                                            (if (task.speedBps > 0) " · ${LibraryLogic.formatSize(task.speedBps)}/s" else "") +
                                            (if (task.etaSec > 0) " · ${LibraryLogic.formatDuration(task.etaSec * 1000)} left" else "")
                                    DownloadState.PAUSED -> "Paused · ${LibraryLogic.formatSize(task.downloadedBytes)} downloaded"
                                    DownloadState.QUEUED -> "Queued…"
                                    DownloadState.DONE -> "Done · ${LibraryLogic.formatSize(task.downloadedBytes)}"
                                    DownloadState.FAILED -> task.error ?: "Failed"
                                    DownloadState.CANCELLED -> "Cancelled"
                                },
                                fontSize = 12.5.sp,
                                color = if (task.state == DownloadState.FAILED) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when (task.state) {
                            DownloadState.DOWNLOADING -> IconButton(onClick = { onPause(task.id) }) {
                                Icon(Icons.Filled.Pause, contentDescription = "Pause")
                            }
                            DownloadState.PAUSED, DownloadState.FAILED -> IconButton(onClick = { onResume(task.id) }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Resume")
                            }
                            else -> {}
                        }
                        if (task.state == DownloadState.DOWNLOADING || task.state == DownloadState.PAUSED ||
                            task.state == DownloadState.QUEUED) {
                            IconButton(onClick = { onCancelDownload(task.id) }) {
                                Icon(Icons.Filled.Cancel, contentDescription = "Cancel")
                            }
                        }
                    }
                    AnimatedVisibility(task.state == DownloadState.DOWNLOADING || task.state == DownloadState.PAUSED) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            if (task.totalBytes > 0) {
                                LinearProgressIndicator(progress = { task.fraction },
                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                        .clip(RoundedCornerShape(50)))
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp)
                                    .clip(RoundedCornerShape(50)))
                            }
                        }
                    }
                }
            }
        }
        items(convertTasks, key = { "c" + it.id }) { task ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (task.state) {
                                ConvertState.DONE -> Icons.Filled.CheckCircle
                                ConvertState.FAILED -> Icons.Filled.ErrorOutline
                                else -> Icons.Filled.Transform
                            },
                            contentDescription = null,
                            tint = if (task.state == ConvertState.FAILED) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(task.sourceTitle, fontWeight = FontWeight.Medium, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text(
                                when (task.state) {
                                    ConvertState.RUNNING -> "Converting · ${task.preset.label} · ${(task.progress * 100).toInt()}%"
                                    ConvertState.DONE -> "Converted · ${task.preset.label} · saved to Movies/Lucent"
                                    ConvertState.FAILED -> task.error ?: "Conversion failed"
                                    ConvertState.CANCELLED -> "Cancelled"
                                },
                                fontSize = 12.5.sp,
                                color = if (task.state == ConvertState.FAILED) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (task.state == ConvertState.RUNNING) {
                            IconButton(onClick = { onCancelConvert(task.id) }) {
                                Icon(Icons.Filled.Cancel, contentDescription = "Cancel conversion")
                            }
                        }
                    }
                    if (task.state == ConvertState.RUNNING) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(progress = { task.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)))
                    }
                }
            }
        }
        if (downloadedFiles.isNotEmpty()) {
            item { SectionTitle("On this device") }
            items(downloadedFiles, key = { it.absolutePath }) { file ->
                Row(
                    modifier = Modifier.fillMaxWidth().pressScale { onPlayFile(file) }
                        .padding(horizontal = 20.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
                        Icon(Icons.Filled.Movie, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(13.dp).size(22.dp))
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(file.name, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(LibraryLogic.formatSize(file.length()), fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
                }
            }
        }
        item { Spacer(Modifier.height(110.dp)) }
    }
}
