package com.brouken.player.lucent

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Official download sources (v0.202): a curated directory of free, official
 * collections — Internet Archive, Prelinger public-domain films, Wikimedia
 * Commons, NASA, Blender open movies. Search, stream or download through
 * Lucent's existing player/downloader. No pirate or DRM-ripping sources.
 */
@Composable
fun OfficialSourcesScreen(
    onBack: () -> Unit,
    onStream: (url: String, title: String) -> Unit,
    onDownload: (url: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedSource by remember { mutableStateOf<OfficialSource?>(null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SourceVideo>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sheetVideo by remember { mutableStateOf<SourceVideo?>(null) }
    var resolving by remember { mutableStateOf(false) }

    fun runSearch() {
        val source = selectedSource
        searching = true; error = null
        scope.launch {
            val found = mutableListOf<SourceVideo>()
            var firstError: String? = null
            val targets = if (source != null) listOf(source)
                else OfficialSourcesCatalog.all.filter { it.searchSupported }
            for (target in targets) {
                when (val result = OfficialSources.search(target.id, query)) {
                    is SourceSearchResult.Success -> found += result.videos
                    is SourceSearchResult.Failure ->
                        if (firstError == null) firstError = result.message
                }
            }
            results = found
            searching = false
            if (found.isEmpty()) {
                error = firstError ?: "Nothing found — try different words"
            }
        }
    }

    fun resolveAnd(video: SourceVideo, download: Boolean) {
        val direct = video.streamOrDownloadUrl
        if (!direct.isNullOrBlank()) {
            if (download) onDownload(direct) else onStream(direct, video.title)
            return
        }
        val itemId = video.sourceItemId
        if (itemId.isNullOrBlank()) {
            Toast.makeText(context, "Open the item page to get this video", Toast.LENGTH_LONG).show()
            return
        }
        resolving = true
        scope.launch {
            val result = when (video.sourceId) {
                OfficialSourcesCatalog.NASA -> OfficialSources.fetchNasaFiles(itemId)
                else -> OfficialSources.fetchArchiveFiles(itemId)
            }
            resolving = false
            when (result) {
                is SourceFilesResult.Success -> {
                    val file = result.files.firstOrNull()
                    if (file == null) {
                        Toast.makeText(context, "No playable file in this item", Toast.LENGTH_LONG).show()
                    } else if (download) onDownload(file.url) else onStream(file.url, video.title)
                }
                is SourceFilesResult.Failure ->
                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text("Official sources", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                Text("Free films and video from official collections",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
        }

        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            label = { Text("Search films and video") }, singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            shape = RoundedCornerShape(50), modifier = Modifier.weight(1f),
                        )
                        PillButton("Search") {
                            if (query.isBlank() && selectedSource?.id != OfficialSourcesCatalog.BLENDER) {
                                Toast.makeText(context, "Type something to search for",
                                    Toast.LENGTH_SHORT).show()
                            } else runSearch()
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SourceChip("All sources", selectedSource == null) { selectedSource = null }
                        OfficialSourcesCatalog.all.forEach { source ->
                            SourceChip(source.name, selectedSource?.id == source.id) {
                                selectedSource = source
                                if (!source.searchSupported) {
                                    results = OfficialSources.blenderMovies(query)
                                    error = null
                                }
                            }
                        }
                    }
                    if (searching || resolving) {
                        Box(Modifier.fillMaxWidth().padding(18.dp),
                            contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    if (error != null && !searching) {
                        Text(error!!, color = MaterialTheme.colorScheme.error,
                            fontSize = 13.5.sp, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }

            if (results.isEmpty() && !searching) {
                item { SectionTitle("Browse the collections") }
                items(OfficialSourcesCatalog.all, key = { it.id }) { source ->
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .pressScale {
                                selectedSource = source
                                if (!source.searchSupported) {
                                    results = OfficialSources.blenderMovies()
                                } else if (query.isNotBlank()) {
                                    runSearch()
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Search ${source.name} above, or open its site",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Public, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(source.name, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                                modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(source.homepageUrl)),
                                )
                            }) {
                                Icon(Icons.Filled.OpenInBrowser,
                                    contentDescription = "Open ${source.name} website")
                            }
                        }
                        Text(source.tagline, fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Text(source.licenseNote, fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            items(results, key = { it.sourceId + it.pageUrl + it.title }) { video ->
                Row(
                    Modifier.fillMaxWidth().pressScale { sheetVideo = video }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SourceThumbnail(video.thumbnailUrl)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(video.title, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                OfficialSourcesCatalog.byId(video.sourceId)?.name,
                                video.durationSeconds?.let { LibraryLogic.formatDuration(it * 1000) },
                                video.license.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(110.dp)) }
        }
    }

    sheetVideo?.let { video ->
        LucentSheet(onDismiss = { sheetVideo = null }) {
            SheetHeader(video.title,
                listOfNotNull(
                    OfficialSourcesCatalog.byId(video.sourceId)?.name,
                    video.license.takeIf { it.isNotBlank() },
                ).joinToString(" · "))
            if (video.description.isNotBlank()) {
                Text(video.description, fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                    maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            SheetAction(Icons.Filled.PlayArrow, "Stream now") {
                sheetVideo = null; resolveAnd(video, download = false)
            }
            SheetAction(Icons.Filled.CloudDownload, "Download to Lucent",
                "Saved in your Downloads tab for offline watching") {
                sheetVideo = null; resolveAnd(video, download = true)
            }
            SheetAction(Icons.Filled.OpenInBrowser, "Open item page") {
                sheetVideo = null
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(video.pageUrl)))
            }
        }
    }
}

@Composable
private fun SourceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.pressScale(onClick),
    ) {
        Text(
            label, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SourceThumbnail(url: String?) {
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                connection.setRequestProperty("User-Agent", "Lucent/0.202 (Android)")
                connection.inputStream.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
    }
    Box(
        Modifier.width(104.dp).aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Filled.Movie, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
