package com.brouken.player.lucent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.brouken.player.EqualizerActivity
import com.brouken.player.PlayerActivity
import com.brouken.player.SettingsActivity
import com.brouken.player.core.design.PlayerTheme
import com.brouken.player.core.library.HistoryRecorder
import com.brouken.player.core.library.PlayerLibraryDatabase
import com.brouken.player.core.library.ResumePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class HomeTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    VIDEOS("Videos", Icons.Filled.Movie),
    FOLDERS("Folders", Icons.Filled.Folder),
    DOWNLOADS("Downloads", Icons.Filled.Download),
    STREAM("Stream", Icons.Filled.Link),
}

enum class VideoFilter { CONTINUE, FAVOURITES, RESOLUTION }

/**
 * Lucent's front door (v0.199): onboarding on first launch, then a VLC-style library
 * home with pill icon tabs — never a bare "choose a video" chooser.
 */
class HomeActivity : ComponentActivity() {
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Going to the phone home while the mini-player plays: hand playback to
        // Android system PiP (full player activity enters PiP), video retained.
        val player = PlayerActivity.player
        if (MiniPlayerSession.state == MiniPlayerState.MINI && player != null && player.isPlaying) {
            MiniPlayerSession.state = MiniPlayerState.SYSTEM_PIP
            val intent = Intent(this, PlayerActivity::class.java).apply {
                putExtra("lucent_expand_mini", true)
                putExtra("lucent_auto_pip", true)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            runCatching { startActivity(intent) }.onFailure {
                MiniPlayerSession.state = MiniPlayerState.MINI
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Edge-to-edge with explicit safe-drawing padding on every screen, so content
        // never sits under the status/navigation bars (v0.199 overflowed the status bar).
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = LucentPrefs(this)
        setContent {
            var themeMode by remember { mutableStateOf(prefs.themeMode) }
            var accent by remember { mutableStateOf(prefs.accentArgb) }
            PlayerTheme(mode = themeMode, accent = Color(accent)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    LucentHome(
                        prefs = prefs,
                        themeMode = themeMode,
                        accentArgb = accent,
                        onThemeChange = { themeMode = it; prefs.themeMode = it },
                        onAccentChange = { accent = it; prefs.accentArgb = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun LucentHome(
    prefs: LucentPrefs,
    themeMode: com.brouken.player.core.design.PlayerThemeMode,
    accentArgb: Long,
    onThemeChange: (com.brouken.player.core.design.PlayerThemeMode) -> Unit,
    onAccentChange: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showOnboarding by remember { mutableStateOf(!prefs.onboardingDone) }
    var showSettings by remember { mutableStateOf(false) }
    var showAnalytics by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    var showPremium by remember { mutableStateOf(false) }
    var userName by remember { mutableStateOf(prefs.userName) }
    var namePromptDismissed by remember { mutableStateOf(prefs.namePromptDismissed) }
    var videoFilter by remember { mutableStateOf<VideoFilter?>(null) }
    var resolutionFilter by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableStateOf(HomeTab.HOME) }
    var videos by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var openFolder by remember { mutableStateOf<String?>(null) }
    var sheetItem by remember { mutableStateOf<VideoItem?>(null) }
    var convertItem by remember { mutableStateOf<VideoItem?>(null) }
    var subtitleItem by remember { mutableStateOf<VideoItem?>(null) }
    var detailsItem by remember { mutableStateOf<VideoItem?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortName by remember { mutableStateOf(prefs.librarySort) }
    var grid by remember { mutableStateOf(prefs.libraryGrid) }
    var showSortSheet by remember { mutableStateOf(false) }

    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
                     else Manifest.permission.READ_EXTERNAL_STORAGE
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) refreshKey++
    }
    // Notification permission so download/background-play notifications can show (API 33+).
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Ads: consent + init only after onboarding; interstitial only at natural
    // breaks (returning to library), hard-capped in AdsLogic. Never over video.
    val activity = context as? android.app.Activity
    LaunchedEffect(showOnboarding) {
        if (!showOnboarding && activity != null) AdsManager.initializeWithConsent(activity, prefs)
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, showOnboarding) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !showOnboarding && activity != null) {
                AdsManager.maybeShowInterstitial(activity, prefs)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val historyDao = remember { PlayerLibraryDatabase.getInstance(context).historyDao() }
    val history by historyDao.observeAllByRecency().observeAsState(initial = emptyList())
    val recorder = remember { HistoryRecorder.getInstance(context) }
    val historyByUri = remember(history) { history.associateBy { it.uri } }

    val downloadTasks by DownloadEngine.tasks.collectAsState()
    val convertTasks by Converter.tasks.collectAsState()
    var downloadedFiles by remember { mutableStateOf<List<File>>(emptyList()) }

    LaunchedEffect(hasPermission, refreshKey, downloadTasks.count { it.state == DownloadState.DONE },
        convertTasks.count { it.state == ConvertState.DONE }) {
        loading = true
        videos = if (hasPermission) LibraryRepository.loadVideos(context) else emptyList()
        downloadedFiles = withContext(Dispatchers.IO) {
            LibraryRepository.lucentMediaDir(context).listFiles()
                ?.filter { it.isFile && it.length() > 0 }
                ?.sortedByDescending { it.lastModified() } ?: emptyList()
        }
        loading = false
    }

    fun play(
        uri: Uri, title: String?, queue: List<VideoItem> = emptyList(), queueIndex: Int = -1,
        drmLicenseUrl: String = "", drmHeaders: String = "",
    ) {
        // Starting something new replaces any mini-player playback cleanly.
        if (MiniPlayerSession.isActive) PlayerActivity.stopMiniPlayback()
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setClass(context, PlayerActivity::class.java)
            data = uri
            if (title != null) putExtra("lucent_title", title)
            if (drmLicenseUrl.isNotBlank() || drmHeaders.isNotBlank()) {
                putExtra("lucent_drm_widevine", true)
                putExtra("lucent_drm_license_url", drmLicenseUrl)
                putExtra("lucent_drm_headers", drmHeaders)
            }
            if (queue.isNotEmpty()) {
                putStringArrayListExtra("lucent_queue_uris", ArrayList(queue.map { it.uri.toString() }))
                putStringArrayListExtra("lucent_queue_titles", ArrayList(queue.map { it.title }))
                putExtra("lucent_queue_index", queueIndex.coerceAtLeast(0))
            }
        }
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "Couldn't open the player: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun playItem(item: VideoItem) = play(item.uri, item.title)

    fun playQueue(item: VideoItem) {
        val folderItems = LibraryLogic.sort(videos.filter { it.folder == item.folder }, LibrarySort.NAME)
        play(item.uri, item.title, folderItems, folderItems.indexOfFirst { it.id == item.id })
    }

    val analytics = remember(videos, history, downloadedFiles, downloadTasks, convertTasks, refreshKey) {
        AnalyticsLogic.compute(
            videos = videos,
            history = history.map { HistorySnapshot.of(it) },
            lucentFiles = downloadedFiles,
            downloadTasks = downloadTasks,
            convertTasks = convertTasks,
            bookmarksCount = prefs.allBookmarks().size,
            recentStreamsCount = prefs.recentStreams().size,
        )
    }
    val filteredVideos = when (videoFilter) {
        VideoFilter.CONTINUE -> analytics.continueWatching
        VideoFilter.FAVOURITES -> videos.filter { historyByUri[it.uri.toString()]?.isFavorite == true }
        VideoFilter.RESOLUTION -> videos.filter {
            AnalyticsLogic.resolutionBucket(it.width, it.height) == resolutionFilter
        }
        null -> videos
    }
    val filterLabel = when (videoFilter) {
        VideoFilter.CONTINUE -> "Continue watching"
        VideoFilter.FAVOURITES -> "Favourites"
        VideoFilter.RESOLUTION -> "${resolutionFilter ?: ""} videos"
        null -> null
    }
    fun openFiltered(filter: VideoFilter?, resolution: String? = null) {
        videoFilter = filter; resolutionFilter = resolution
        showAnalytics = false; tab = HomeTab.VIDEOS
    }

    val openFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            play(uri, null)
        }
    }

    var pendingSubtitleFor by remember { mutableStateOf<VideoItem?>(null) }
    val subtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val item = pendingSubtitleFor
        if (uri != null && item != null) {
            scope.launch {
                runCatching {
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "subtitle.srt"
                    val file = importSubtitle(context, uri, name)
                    attachSubtitleAndPlay(context, item, file) { u, t -> play(u, t) }
                }.onFailure {
                    Toast.makeText(context, it.message ?: "Could not attach subtitle", Toast.LENGTH_LONG).show()
                }
            }
        }
        pendingSubtitleFor = null
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { refreshKey++ }

    fun deleteItem(item: VideoItem) {
        if (Build.VERSION.SDK_INT >= 30) {
            val pending = MediaStore.createDeleteRequest(context.contentResolver, listOf(item.uri))
            deleteLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        } else {
            runCatching { context.contentResolver.delete(item.uri, null, null) }
            refreshKey++
        }
    }

    fun addToVault(item: VideoItem, move: Boolean) {
        val key = VaultSession.keyOrNull()
        if (key == null) {
            android.widget.Toast.makeText(
                context,
                "Unlock the vault first, then choose ${if (move) "Move" else "Copy"} to Vault again",
                android.widget.Toast.LENGTH_LONG,
            ).show()
            context.startActivity(Intent(context, VaultActivity::class.java))
            return
        }
        scope.launch {
            runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    VaultStore(context).add(
                        key, item.title, item.durationMs, item.sizeBytes, item.mimeType,
                    ) { context.contentResolver.openInputStream(item.uri) }
                }
            }.onSuccess {
                android.widget.Toast.makeText(
                    context,
                    if (move) "Moved to vault — removing the original" else "Copied to vault",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
                if (move) deleteItem(item) else refreshKey++
            }.onFailure {
                android.widget.Toast.makeText(
                    context, "Vault failed: ${it.message}", android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    if (showOnboarding) {
        Onboarding(
            prefs = prefs,
            hasPermission = hasPermission,
            onRequestPermission = { permissionLauncher.launch(permission) },
            accentArgb = accentArgb,
            onAccentChange = onAccentChange,
            themeMode = themeMode,
            onThemeChange = onThemeChange,
            userName = userName,
            onNameChange = { userName = it; prefs.userName = it },
            onFinish = {
                prefs.onboardingDone = true
                showOnboarding = false
                refreshKey++
            },
        )
        return
    }

    if (showSources) {
        BackHandler { showSources = false }
        OfficialSourcesScreen(
            onBack = { showSources = false },
            onStream = { url, title -> showSources = false; play(Uri.parse(url), title) },
            onDownload = { url ->
                DownloadEngine.enqueue(context, url)
                showSources = false; tab = HomeTab.DOWNLOADS
            },
        )
        // Item sheets still work from sources.
        sheetItem?.let { item ->
            VideoActionsSheet(
                item = item,
                isFavorite = historyByUri[item.uri.toString()]?.isFavorite == true,
                onDismiss = { sheetItem = null },
                onPlay = { sheetItem = null; playItem(item) },
                onPlayQueue = { sheetItem = null; playQueue(item) },
                onToggleFavorite = { sheetItem = null },
                onConvert = { sheetItem = null; convertItem = item },
                onSubtitles = { sheetItem = null; subtitleItem = item },
                onShare = { sheetItem = null },
                onDetails = { sheetItem = null; detailsItem = item },
                onDelete = { sheetItem = null; deleteItem(item) },
                onMoveToVault = { sheetItem = null; addToVault(item, move = true) },
                onCopyToVault = { sheetItem = null; addToVault(item, move = false) },
            )
        }
        return
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(
            prefs = prefs,
            themeMode = themeMode,
            accentArgb = accentArgb,
            onThemeChange = onThemeChange,
            onAccentChange = onAccentChange,
            onBack = { showSettings = false },
            onOpenEqualizer = { context.startActivity(Intent(context, EqualizerActivity::class.java)) },
            onOpenLegacySettings = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
            onReplayOnboarding = { showSettings = false; showOnboarding = true },
            userName = userName,
            onNameChange = { userName = it; prefs.userName = it },
            onOpenVault = { context.startActivity(Intent(context, VaultActivity::class.java)) },
        )
        return
    }

    if (showAnalytics) {
        BackHandler { showAnalytics = false }
        AnalyticsScreen(
            data = analytics,
            historyByUri = historyByUri,
            onBack = { showAnalytics = false },
            onOpenAllVideos = { openFiltered(null) },
            onOpenLargestVideos = {
                sortName = LibrarySort.SIZE.name; prefs.librarySort = sortName; openFiltered(null)
            },
            onOpenLongestVideos = {
                sortName = LibrarySort.DURATION.name; prefs.librarySort = sortName; openFiltered(null)
            },
            onOpenContinueWatching = { openFiltered(VideoFilter.CONTINUE) },
            onOpenFavourites = { openFiltered(VideoFilter.FAVOURITES) },
            onOpenDownloads = { showAnalytics = false; tab = HomeTab.DOWNLOADS },
            onOpenFolders = { showAnalytics = false; openFolder = null; tab = HomeTab.FOLDERS },
            onOpenFolder = { name -> showAnalytics = false; openFolder = name; tab = HomeTab.FOLDERS },
            onOpenResolution = { label -> openFiltered(VideoFilter.RESOLUTION, label) },
            onPlay = ::playItem,
            onMore = { sheetItem = it },
        )
        // Item sheets still work from analytics.
        sheetItem?.let { item ->
            val fav = historyByUri[item.uri.toString()]?.isFavorite == true
            VideoActionsSheet(
                item = item, isFavorite = fav,
                onDismiss = { sheetItem = null },
                onPlay = { sheetItem = null; playItem(item) },
                onPlayQueue = { sheetItem = null; playQueue(item) },
                onToggleFavorite = {
                    recorder.setFavoriteAsync(item.uri.toString(), !fav); sheetItem = null
                },
                isWatchLater = prefs.isWatchLater(item.uri.toString()),
                onToggleWatchLater = {
                    val added = prefs.toggleWatchLater(item.uri.toString())
                    sheetItem = null; refreshKey++
                    Toast.makeText(context,
                        if (added) "Added to Watch later" else "Removed from Watch later",
                        Toast.LENGTH_SHORT).show()
                },
                onConvert = { sheetItem = null; convertItem = item },
                onSubtitles = { sheetItem = null; subtitleItem = item },
                onShare = {
                    sheetItem = null
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = item.mimeType ?: "video/*"
                        putExtra(Intent.EXTRA_STREAM, item.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(Intent.createChooser(share, "Share video")) }
                },
                onDetails = { sheetItem = null; detailsItem = item },
                onDelete = { sheetItem = null; deleteItem(item) },
                onMoveToVault = { sheetItem = null; addToVault(item, move = true) },
                onCopyToVault = { sheetItem = null; addToVault(item, move = false) },
            )
        }
        convertItem?.let { item ->
            ConvertSheet(
                title = item.title,
                defaultPreset = ConverterLogic.presetByName(prefs.converterPreset),
                onDismiss = { convertItem = null },
                onConvert = { preset ->
                    prefs.converterPreset = preset.name
                    Converter.convert(context, item.uri, item.title, preset)
                    convertItem = null; showAnalytics = false; tab = HomeTab.DOWNLOADS
                },
            )
        }
        detailsItem?.let { item -> DetailsSheet(item) { detailsItem = null } }
        return
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (slideInHorizontally(tween(320)) { it / 5 * dir } + fadeIn(tween(320))) togetherWith
                    (slideOutHorizontally(tween(320)) { -it / 5 * dir } + fadeOut(tween(220)))
            },
            label = "tabContent",
        ) { current ->
            when (current) {
                HomeTab.HOME -> HomeTabContent(
                    videos = videos, loading = loading, hasPermission = hasPermission,
                    historyByUri = historyByUri,
                    onRequestPermission = { permissionLauncher.launch(permission) },
                    onOpenFile = { openFileLauncher.launch(arrayOf("video/*", "audio/*")) },
                    onPlay = ::playItem,
                    onMore = { sheetItem = it },
                    onGoTab = { tab = it },
                    onOpenSettings = { showSettings = true },
                    onOpenEqualizer = { context.startActivity(Intent(context, EqualizerActivity::class.java)) },
                    userName = userName,
                    showNamePrompt = userName.isBlank() && !namePromptDismissed,
                    onSaveName = { name ->
                        userName = GreetingLogic.cleanName(name); prefs.userName = userName
                    },
                    onDismissNamePrompt = {
                        namePromptDismissed = true; prefs.namePromptDismissed = true
                    },
                    analytics = analytics,
                    prefs = prefs,
                    watchLaterItems = videos.filter { it.uri.toString() in prefs.watchLater() },
                    onOpenPremium = { showPremium = true },
                    onOpenAnalytics = { showAnalytics = true },
                    onOpenVault = { context.startActivity(Intent(context, VaultActivity::class.java)) },
                    onOpenContinueWatching = { openFiltered(VideoFilter.CONTINUE) },
                    onOpenFavourites = { openFiltered(VideoFilter.FAVOURITES) },
                )
                HomeTab.VIDEOS -> VideosTabContent(
                    videos = LibraryLogic.sort(LibraryLogic.search(filteredVideos, searchQuery),
                        runCatching { LibrarySort.valueOf(sortName) }.getOrDefault(LibrarySort.RECENT)),
                    loading = loading, hasPermission = hasPermission,
                    searchQuery = searchQuery, onSearch = { searchQuery = it },
                    grid = grid,
                    onToggleGrid = { grid = !grid; prefs.libraryGrid = grid },
                    onSort = { showSortSheet = true },
                    historyByUri = historyByUri,
                    onRequestPermission = { permissionLauncher.launch(permission) },
                    onOpenFile = { openFileLauncher.launch(arrayOf("video/*", "audio/*")) },
                    onPlay = ::playItem, onMore = { sheetItem = it },
                    filterLabel = filterLabel,
                    onClearFilter = { videoFilter = null; resolutionFilter = null },
                )
                HomeTab.FOLDERS -> FoldersTabContent(
                    videos = videos, loading = loading, hasPermission = hasPermission,
                    openFolder = openFolder, onOpenFolder = { openFolder = it },
                    historyByUri = historyByUri,
                    onRequestPermission = { permissionLauncher.launch(permission) },
                    onPlay = ::playItem, onMore = { sheetItem = it },
                )
                HomeTab.DOWNLOADS -> DownloadsTab(
                    downloadTasks = downloadTasks,
                    convertTasks = convertTasks,
                    downloadedFiles = downloadedFiles,
                    onPlayFile = { file ->
                        val uri = FileProvider.getUriForFile(
                            context, context.packageName + ".fileprovider", file,
                        )
                        play(uri, file.name)
                    },
                    onPause = { DownloadEngine.pause(it) },
                    onResume = { DownloadEngine.resume(context, it) },
                    onCancelDownload = { DownloadEngine.cancel(it) },
                    onCancelConvert = { Converter.cancel(it) },
                    onAddDownload = { tab = HomeTab.STREAM },
                )
                HomeTab.STREAM -> StreamTab(
                    prefs = prefs,
                    refreshKey = refreshKey,
                    onOpenSources = { showSources = true },
                    onPlayStream = { url, drmLicenseUrl, drmHeaders ->
                        prefs.addRecentStream(url, streamTitle(url), drmLicenseUrl, drmHeaders)
                        refreshKey++
                        play(Uri.parse(url), streamTitle(url),
                            drmLicenseUrl = drmLicenseUrl, drmHeaders = drmHeaders)
                    },
                    onDownloadStream = { url ->
                        DownloadEngine.enqueue(context, url)
                        Toast.makeText(context, "Download started — see Downloads tab", Toast.LENGTH_SHORT).show()
                        tab = HomeTab.DOWNLOADS
                    },
                )
            }
        }

        PillTabBar(
            selected = tab,
            onSelect = { tab = it; if (it != HomeTab.FOLDERS) openFolder = null },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
        )
        MiniPlayerOverlay(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 96.dp))
    }
    if (showPremium) {
        PremiumSheet(prefs = prefs, onDismiss = { showPremium = false })
    }

    sheetItem?.let { item ->
        val fav = historyByUri[item.uri.toString()]?.isFavorite == true
        VideoActionsSheet(
            item = item, isFavorite = fav,
            onDismiss = { sheetItem = null },
            onPlay = { sheetItem = null; playItem(item) },
            onPlayQueue = { sheetItem = null; playQueue(item) },
            onToggleFavorite = {
                recorder.setFavoriteAsync(item.uri.toString(), !fav)
                sheetItem = null
                Toast.makeText(context, if (fav) "Removed from favourites" else "Added to favourites",
                    Toast.LENGTH_SHORT).show()
            },
            isWatchLater = prefs.isWatchLater(item.uri.toString()),
            onToggleWatchLater = {
                val added = prefs.toggleWatchLater(item.uri.toString())
                sheetItem = null; refreshKey++
                Toast.makeText(context,
                    if (added) "Added to Watch later" else "Removed from Watch later",
                    Toast.LENGTH_SHORT).show()
            },
            onConvert = { sheetItem = null; convertItem = item },
            onSubtitles = { sheetItem = null; subtitleItem = item },
            onShare = {
                sheetItem = null
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = item.mimeType ?: "video/*"
                    putExtra(Intent.EXTRA_STREAM, item.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "Share video"))
            },
            onDetails = { sheetItem = null; detailsItem = item },
            onDelete = { sheetItem = null; deleteItem(item) },
                onMoveToVault = { sheetItem = null; addToVault(item, move = true) },
                onCopyToVault = { sheetItem = null; addToVault(item, move = false) },
        )
    }
    convertItem?.let { item ->
        ConvertSheet(
            title = item.title,
            defaultPreset = ConverterLogic.presetByName(prefs.converterPreset),
            onDismiss = { convertItem = null },
            onConvert = { preset ->
                prefs.converterPreset = preset.name
                Converter.convert(context, item.uri, item.title, preset)
                convertItem = null
                Toast.makeText(context, "Converting — progress in Downloads tab", Toast.LENGTH_SHORT).show()
                tab = HomeTab.DOWNLOADS
            },
        )
    }
    subtitleItem?.let { item ->
        SubtitlesSheet(
            videoTitle = item.title,
            prefs = prefs,
            onDismiss = { subtitleItem = null },
            onAttachLocal = {
                pendingSubtitleFor = item
                subtitleItem = null
                subtitlePicker.launch(arrayOf("*/*"))
            },
            onOpenSettings = { subtitleItem = null; showSettings = true },
            onDownloaded = { file ->
                subtitleItem = null
                attachSubtitleAndPlay(context, item, file) { u, t -> play(u, t) }
            },
        )
    }
    detailsItem?.let { item -> DetailsSheet(item) { detailsItem = null } }
    if (showSortSheet) {
        LucentSheet(onDismiss = { showSortSheet = false }) {
            SheetHeader("Sort videos")
            LibrarySort.entries.forEach { sort ->
                SheetAction(
                    Icons.Filled.Sort,
                    when (sort) {
                        LibrarySort.RECENT -> "Recently added"
                        LibrarySort.NAME -> "Name A–Z"
                        LibrarySort.DURATION -> "Longest first"
                        LibrarySort.SIZE -> "Largest first"
                        LibrarySort.FOLDER -> "By folder"
                    },
                ) {
                    sortName = sort.name; prefs.librarySort = sort.name; showSortSheet = false
                }
            }
        }
    }
}

private fun streamTitle(url: String): String {
    val last = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
    return last.ifBlank { url }.take(60)
}

private fun attachSubtitleAndPlay(
    context: android.content.Context,
    item: VideoItem,
    subtitleFile: File,
    play: (Uri, String?) -> Unit,
) {
    // Persist as the player's subtitle (Prefs.subtitleUri) then open the video;
    // PlayerActivity picks it up exactly like its own subtitle chooser does.
    val sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
    sp.edit().putString("subtitleUri", Uri.fromFile(subtitleFile).toString()).apply()
    Toast.makeText(context, "Subtitle attached: ${subtitleFile.name}", Toast.LENGTH_SHORT).show()
    play(item.uri, item.title)
}

@Composable
private fun MiniPlayerOverlay(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = PlayerActivity.player
    if (MiniPlayerSession.state == MiniPlayerState.MINI && player != null) {
        MiniPlayerCard(
            player = player,
            title = MiniPlayerSession.title,
            modifier = modifier,
            onExpand = {
                MiniPlayerSession.state = MiniPlayerState.EXPANDING
                val intent = Intent(context, PlayerActivity::class.java).apply {
                    putExtra("lucent_expand_mini", true)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                runCatching { context.startActivity(intent) }.onFailure {
                    MiniPlayerSession.state = MiniPlayerState.MINI
                    Toast.makeText(context, "Couldn't expand the player", Toast.LENGTH_SHORT).show()
                }
            },
            onClose = { PlayerActivity.stopMiniPlayback() },
        )
    }
}

@Composable
private fun PillTabBar(selected: HomeTab, onSelect: (HomeTab) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shadowElevation = 14.dp,
        modifier = modifier.padding(horizontal = 14.dp),
    ) {
        Box(Modifier.padding(6.dp)) {
            val tabWidth = 66.dp
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selected.ordinal,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "pillIndicator",
            )
            Box(
                Modifier.offset(x = indicatorOffset).width(tabWidth).height(52.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.linearGradient(
                            listOf(MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
                        )
                    )
            )
            Row {
                HomeTab.entries.forEach { tab ->
                    val isSelected = tab == selected
                    val scale by animateFloatAsState(if (isSelected) 1.08f else 1f,
                        spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "tabScale")
                    Column(
                        modifier = Modifier.width(tabWidth).height(52.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { onSelect(tab) }
                            .scale(scale),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(21.dp),
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                   else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(tab.label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionGate(onRequestPermission: () -> Unit, onOpenFile: (() -> Unit)? = null) {
    EmptyState(
        Icons.Filled.FolderOpen,
        "Your videos, beautifully organised",
        "Lucent needs access to your videos to build your library — folders, " +
            "continue watching, favourites. Nothing leaves your phone.",
        "Allow video access", onRequestPermission,
    )
    if (onOpenFile != null) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PillButton("Or open a single file", Icons.Filled.Movie, filled = false) { onOpenFile() }
        }
    }
}

@Composable
private fun HomeTabContent(
    videos: List<VideoItem>,
    loading: Boolean,
    hasPermission: Boolean,
    historyByUri: Map<String, com.brouken.player.core.library.HistoryEntry>,
    onRequestPermission: () -> Unit,
    onOpenFile: () -> Unit,
    onPlay: (VideoItem) -> Unit,
    onMore: (VideoItem) -> Unit,
    onGoTab: (HomeTab) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenEqualizer: () -> Unit,
    userName: String,
    showNamePrompt: Boolean,
    onSaveName: (String) -> Unit,
    onDismissNamePrompt: () -> Unit,
    analytics: AnalyticsData,
    prefs: LucentPrefs,
    watchLaterItems: List<VideoItem>,
    onOpenPremium: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenVault: () -> Unit = {},
    onOpenContinueWatching: () -> Unit,
    onOpenFavourites: () -> Unit,
) {
    val greeting = GreetingLogic.greetingForHour(
        Calendar.getInstance().get(Calendar.HOUR_OF_DAY), userName,
    )
    val today = remember {
        SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
    }
    var nameInput by remember { mutableStateOf("") }
    val continueWatching = videos.filter { item ->
        historyByUri[item.uri.toString()]?.let {
            ResumePolicy.isResumable(it.lastPositionMs, it.durationMs)
        } == true
    }.sortedByDescending { historyByUri[it.uri.toString()]?.lastPlayedAtEpochMs ?: 0L }
    val favourites = videos.filter { historyByUri[it.uri.toString()]?.isFavorite == true }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        greeting,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 34.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "$today · Lucent",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            }
            GradientHero(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Column {
                    Text("Watch anything.\nBeautifully.", color = Color.White, fontSize = 27.sp,
                        fontWeight = FontWeight.ExtraBold, lineHeight = 32.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${videos.size} videos in your library · stream, download, convert and learn with bookmarks",
                        color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Surface(shape = RoundedCornerShape(50), color = Color.White,
                            modifier = Modifier.pressScale { onGoTab(HomeTab.STREAM) }) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stream", fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.22f),
                            modifier = Modifier.pressScale { onOpenFile() }) {
                            Text("Open file", fontWeight = FontWeight.Bold, color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                        }
                    }
                }
            }
            // Quick actions
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                QuickAction(Icons.Filled.CloudDownload, "Download") { onGoTab(HomeTab.STREAM) }
                QuickAction(Icons.Filled.Transform, "Convert") { onGoTab(HomeTab.VIDEOS) }
                QuickAction(Icons.Filled.Subtitles, "Subtitles") { onGoTab(HomeTab.VIDEOS) }
                QuickAction(Icons.Filled.Tune, "Equalizer") { onOpenEqualizer() }
                QuickAction(Icons.Filled.Lock, "Vault") { onOpenVault() }
            }
            if (showNamePrompt) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Person, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text("What should I call you?", fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = onDismissNamePrompt, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Close, contentDescription = "Not now",
                                    modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            "No sign-in, no account — your name stays on this phone and " +
                                "Lucent will greet you with it.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = nameInput, onValueChange = { nameInput = it },
                                label = { Text("Your name") }, singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f),
                            )
                            PillButton("Save") {
                                if (nameInput.isNotBlank()) onSaveName(nameInput)
                            }
                        }
                    }
                }
            }
            // Library banner (never over video/subtitles; labelled; test units until owner IDs).
            LibraryBannerAd(prefs = prefs)
            if (!prefs.premiumOwned) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                        .pressScale(onOpenPremium),
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Favorite, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Lucent Premium", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Remove ads and support development",
                                fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            // Analytics preview — real numbers, every card opens its filtered view.
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.BarChart, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                Text("Your analytics", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("See all", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                    modifier = Modifier.pressScale(onOpenAnalytics).padding(6.dp))
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    AnalyticsStatCard(Icons.Filled.Movie, "${analytics.totalVideos}",
                        "Videos · ${LibraryLogic.formatSize(analytics.totalSizeBytes).ifBlank { "0 B" }}",
                        Modifier.width(152.dp)) { onGoTab(HomeTab.VIDEOS) }
                }
                item {
                    AnalyticsStatCard(Icons.Filled.PlayArrow, "${analytics.continueWatchingCount}",
                        "Continue watching", Modifier.width(152.dp), onOpenContinueWatching)
                }
                item {
                    AnalyticsStatCard(Icons.Filled.Favorite, "${analytics.favouritesCount}",
                        "Favourites", Modifier.width(152.dp), onOpenFavourites)
                }
                item {
                    AnalyticsStatCard(Icons.Filled.Storage,
                        AnalyticsLogic.formatTotalDuration(analytics.totalDurationMs),
                        "Of video in your library", Modifier.width(152.dp), onOpenAnalytics)
                }
                item {
                    AnalyticsStatCard(Icons.Filled.CloudDownload, "${analytics.lucentFilesCount}",
                        "Downloads & conversions", Modifier.width(152.dp)) { onGoTab(HomeTab.DOWNLOADS) }
                }
            }
        }
        if (!hasPermission) {
            item { PermissionGate(onRequestPermission, onOpenFile) }
        } else if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(44.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (videos.isEmpty()) {
            item {
                EmptyState(
                    Icons.Filled.Movie, "No videos found yet",
                    "Videos on your phone will appear here automatically. " +
                        "You can also stream from a link or open a file.",
                    "Stream from link",
                ) { onGoTab(HomeTab.STREAM) }
            }
        } else {
            if (continueWatching.isNotEmpty()) {
                item { SectionTitle("Continue watching") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(continueWatching, key = { it.id }) { item ->
                            val entry = historyByUri[item.uri.toString()]
                            Box(Modifier.width(230.dp)) {
                                VideoGridCard(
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
                    }
                }
            }
            if (favourites.isNotEmpty()) {
                item { SectionTitle("Favourites") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(favourites, key = { it.id }) { item ->
                            Box(Modifier.width(180.dp)) {
                                VideoGridCard(item, null, true, { onPlay(item) }, { onMore(item) })
                            }
                        }
                    }
                }
            }
            if (watchLaterItems.isNotEmpty()) {
                item { SectionTitle("Watch later") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(watchLaterItems, key = { it.id }) { item ->
                            Box(Modifier.width(200.dp)) {
                                VideoGridCard(
                                    item = item,
                                    watchedFraction = historyByUri[item.uri.toString()]?.let {
                                        ResumePolicy.watchedFraction(it.lastPositionMs, it.durationMs)
                                    },
                                    isFavorite = historyByUri[item.uri.toString()]?.isFavorite == true,
                                    onClick = { onPlay(item) },
                                    onMore = { onMore(item) },
                                )
                            }
                        }
                    }
                }
            }
            item {
                SectionTitle("Recently added") {
                    Text("See all", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                        modifier = Modifier.pressScale { onGoTab(HomeTab.VIDEOS) }.padding(6.dp))
                }
            }
            item {
                val recent = videos.take(6)
                Column(Modifier.padding(horizontal = 20.dp)) {
                    recent.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(bottom = 16.dp)) {
                            pair.forEach { item ->
                                Box(Modifier.weight(1f)) {
                                    VideoGridCard(
                                        item = item,
                                        watchedFraction = historyByUri[item.uri.toString()]?.let {
                                            ResumePolicy.watchedFraction(it.lastPositionMs, it.durationMs)
                                        },
                                        isFavorite = historyByUri[item.uri.toString()]?.isFavorite == true,
                                        onClick = { onPlay(item) },
                                        onMore = { onMore(item) },
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(115.dp)) }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressScale(onClick)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(15.dp).size(23.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun VideosTabContent(
    videos: List<VideoItem>,
    loading: Boolean,
    hasPermission: Boolean,
    searchQuery: String,
    onSearch: (String) -> Unit,
    grid: Boolean,
    onToggleGrid: () -> Unit,
    onSort: () -> Unit,
    historyByUri: Map<String, com.brouken.player.core.library.HistoryEntry>,
    onRequestPermission: () -> Unit,
    onOpenFile: () -> Unit,
    onPlay: (VideoItem) -> Unit,
    onMore: (VideoItem) -> Unit,
    filterLabel: String? = null,
    onClearFilter: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Videos", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("${videos.size} videos", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
            IconButton(onClick = onSort) { Icon(Icons.Filled.Sort, contentDescription = "Sort") }
            IconButton(onClick = onToggleGrid) {
                Icon(if (grid) Icons.Filled.ViewList else Icons.Filled.GridView,
                    contentDescription = if (grid) "List view" else "Grid view")
            }
        }
        if (filterLabel != null) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    .pressScale(onClearFilter),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(filterLabel, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary, fontSize = 13.5.sp)
                    Spacer(Modifier.width(7.dp))
                    Icon(Icons.Filled.Close, contentDescription = "Clear filter",
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                }
            }
        }
        OutlinedTextField(
            value = searchQuery, onValueChange = onSearch,
            placeholder = { Text("Search videos and folders") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        )
        when {
            !hasPermission -> PermissionGate(onRequestPermission, onOpenFile)
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            videos.isEmpty() -> EmptyState(
                Icons.Filled.Search, "Nothing matches",
                if (filterLabel != null && searchQuery.isBlank())
                    "Nothing in $filterLabel yet. Tap the filter chip above to see all videos."
                else if (searchQuery.isBlank()) "No videos on this phone yet — stream or download one."
                else "No videos match “$searchQuery”. Try a different search.",
            )
            grid -> LazyVerticalGrid(
                columns = GridCells.Adaptive(158.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 115.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                gridItems(videos, key = { it.id }) { item ->
                    VideoGridCard(
                        item = item,
                        watchedFraction = historyByUri[item.uri.toString()]?.let {
                            ResumePolicy.watchedFraction(it.lastPositionMs, it.durationMs)
                        },
                        isFavorite = historyByUri[item.uri.toString()]?.isFavorite == true,
                        onClick = { onPlay(item) },
                        onMore = { onMore(item) },
                    )
                }
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 115.dp),
            ) {
                items(videos, key = { it.id }) { item ->
                    VideoListRow(
                        item = item,
                        watchedFraction = historyByUri[item.uri.toString()]?.let {
                            ResumePolicy.watchedFraction(it.lastPositionMs, it.durationMs)
                        },
                        isFavorite = historyByUri[item.uri.toString()]?.isFavorite == true,
                        onClick = { onPlay(item) },
                        onMore = { onMore(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FoldersTabContent(
    videos: List<VideoItem>,
    loading: Boolean,
    hasPermission: Boolean,
    openFolder: String?,
    onOpenFolder: (String?) -> Unit,
    historyByUri: Map<String, com.brouken.player.core.library.HistoryEntry>,
    onRequestPermission: () -> Unit,
    onPlay: (VideoItem) -> Unit,
    onMore: (VideoItem) -> Unit,
) {
    if (openFolder != null) {
        BackHandler { onOpenFolder(null) }
        val items = LibraryLogic.sort(videos.filter { it.folder == openFolder }, LibrarySort.RECENT)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onOpenFolder(null) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to folders")
                }
                Column {
                    Text(openFolder, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${items.size} videos", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(158.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 115.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                gridItems(items, key = { it.id }) { item ->
                    VideoGridCard(
                        item = item,
                        watchedFraction = historyByUri[item.uri.toString()]?.let {
                            ResumePolicy.watchedFraction(it.lastPositionMs, it.durationMs)
                        },
                        isFavorite = historyByUri[item.uri.toString()]?.isFavorite == true,
                        onClick = { onPlay(item) },
                        onMore = { onMore(item) },
                    )
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text("Folders", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Your videos, grouped like VLC", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        when {
            !hasPermission -> PermissionGate(onRequestPermission)
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            videos.isEmpty() -> EmptyState(
                Icons.Filled.Folder, "No folders yet",
                "When videos land on your phone, their folders will show up here.",
            )
            else -> {
                val folders = LibraryLogic.groupByFolder(videos)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(158.dp),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 115.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    gridItems(folders, key = { it.first }) { (name, items) ->
                        Column(Modifier.pressScale { onOpenFolder(name) }) {
                            Box {
                                VideoThumbnail(items.first(), Modifier.fillMaxWidth()
                                    .height(105.dp))
                                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.5f),
                                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                                    Icon(Icons.Filled.Folder, contentDescription = null, tint = Color.White,
                                        modifier = Modifier.padding(6.dp).size(16.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text("${items.size} videos · ${LibraryLogic.formatSize(items.sumOf { it.sizeBytes })}",
                                fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** Advanced, clean, animated first-launch onboarding. Skippable, re-openable from Settings. */
@Composable
private fun Onboarding(
    prefs: LucentPrefs,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    accentArgb: Long,
    onAccentChange: (Long) -> Unit,
    themeMode: com.brouken.player.core.design.PlayerThemeMode,
    onThemeChange: (com.brouken.player.core.design.PlayerThemeMode) -> Unit,
    userName: String,
    onNameChange: (String) -> Unit,
    onFinish: () -> Unit,
) {
    var nameInput by remember { mutableStateOf(userName) }
    val pagerState = rememberPagerState(pageCount = { 5 })
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Lucent", fontWeight = FontWeight.ExtraBold, fontSize = 19.sp,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            Text("Skip", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.pressScale { onNameChange(nameInput); onFinish() }.padding(8.dp))
        }
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
            Column(
                Modifier.fillMaxSize().padding(horizontal = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when (page) {
                    0 -> {
                        val orbScale by animateFloatAsState(
                            if (pagerState.currentPage == 0) 1f else 0.8f,
                            spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "orb",
                        )
                        Box(
                            Modifier.size(150.dp).scale(orbScale).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(
                                    MaterialTheme.colorScheme.primary, Color(0xFF5FE3D0)))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White,
                                modifier = Modifier.size(72.dp))
                        }
                        Spacer(Modifier.height(30.dp))
                        Text("Welcome to Lucent", style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(10.dp))
                        Text("A flagship video player — your whole library, streaming, " +
                            "downloads, converting and subtitles, in one beautiful place.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 23.sp)
                    }
                    1 -> {
                        Surface(shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)) {
                            Icon(Icons.Filled.Person, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(24.dp).size(44.dp))
                        }
                        Spacer(Modifier.height(26.dp))
                        Text("What should I call you?",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Lucent will greet you by name. No sign-in, no registration, " +
                                "no account — it stays on this phone, and you can change it " +
                                "anytime in Settings.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.5.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 22.sp,
                        )
                        Spacer(Modifier.height(24.dp))
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text("Your name") },
                            placeholder = { Text("e.g. Alex") },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (nameInput.isNotBlank()) {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                GreetingLogic.greetingForHour(
                                    Calendar.getInstance().get(Calendar.HOUR_OF_DAY), nameInput,
                                ) + " 👋",
                                fontWeight = FontWeight.ExtraBold, fontSize = 17.sp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    2 -> {
                        OnboardFeature(Icons.Filled.Movie, "Your library, organised",
                            "Folders, continue watching, favourites and search — like VLC, but gorgeous.")
                        OnboardFeature(Icons.Filled.Link, "Stream & download",
                            "Paste any HLS/DASH/RTSP link to play instantly, or download it for offline.")
                        OnboardFeature(Icons.Filled.Transform, "Convert in seconds",
                            "Shrink videos or extract audio with hardware-accelerated converting.")
                        OnboardFeature(Icons.Filled.Subtitles, "Subtitles, handled",
                            "Online lookup, styling, timing offset — plus bookmarks and A–B loop for tutorials.")
                    }
                    3 -> {
                        Text("Make it yours", style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(8.dp))
                        Text("Pick an accent and theme — change them anytime in Settings.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Spacer(Modifier.height(26.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                            Accents.OPTIONS.forEach { (name, argb) ->
                                val selected = argb == accentArgb
                                val s by animateFloatAsState(if (selected) 1.22f else 1f,
                                    spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "accent")
                                Box(
                                    Modifier.size(38.dp).scale(s).clip(CircleShape)
                                        .background(Color(argb))
                                        .pressScale { onAccentChange(argb) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) Icon(Icons.Filled.PlayArrow, contentDescription = name,
                                        tint = Color.White, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            listOf(
                                com.brouken.player.core.design.PlayerThemeMode.System to "System",
                                com.brouken.player.core.design.PlayerThemeMode.Light to "Light",
                                com.brouken.player.core.design.PlayerThemeMode.Dark to "Dark",
                                com.brouken.player.core.design.PlayerThemeMode.Amoled to "AMOLED",
                            ).forEach { (mode, label) ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (themeMode == mode) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.pressScale { onThemeChange(mode) },
                                ) {
                                    Text(label, fontWeight = FontWeight.Bold, fontSize = 13.5.sp,
                                        color = if (themeMode == mode) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp))
                                }
                            }
                        }
                    }
                    else -> {
                        Surface(shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(24.dp).size(44.dp))
                        }
                        Spacer(Modifier.height(26.dp))
                        Text("See your videos", style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Allow video access and Lucent builds your library instantly. " +
                                "It's only used on this phone — no uploads, no tracking. " +
                                "You can also decide later; streaming and downloads work either way.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.5.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 22.sp,
                        )
                        Spacer(Modifier.height(24.dp))
                        if (hasPermission) {
                            Text("✓ Access granted — you're all set",
                                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        } else {
                            PillButton("Allow video access", Icons.Filled.FolderOpen) { onRequestPermission() }
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(5) { i ->
                val selected = pagerState.currentPage == i
                val w by animateDpAsState(if (selected) 26.dp else 8.dp, tween(280), label = "dot")
                Box(Modifier.padding(horizontal = 3.dp).width(w).height(8.dp).clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant))
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 20.dp)) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().pressScale {
                    onNameChange(nameInput)
                    if (pagerState.currentPage < 4) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else onFinish()
                },
            ) {
                Text(
                    if (pagerState.currentPage < 4) "Continue" else "Start watching",
                    color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun OnboardFeature(icon: ImageVector, title: String, body: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(14.dp).size(26.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.5.sp)
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}
