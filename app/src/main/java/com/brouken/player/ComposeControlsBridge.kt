package com.brouken.player

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import com.brouken.player.core.design.PlayerTheme
import com.brouken.player.core.design.PlayerThemeMode
import com.brouken.player.lucent.Bookmark
import com.brouken.player.lucent.Converter
import com.brouken.player.lucent.AudioBoostLogic
import com.brouken.player.lucent.ControlsToggleLogic
import com.brouken.player.lucent.LibraryLogic
import com.brouken.player.lucent.LibraryRepository
import com.brouken.player.lucent.LucentPrefs
import com.brouken.player.lucent.LucentSheet
import com.brouken.player.lucent.SheetAction
import com.brouken.player.lucent.SheetHeader
import com.brouken.player.lucent.SkipMarkers
import com.brouken.player.lucent.ToolsVisibilityLogic
import com.brouken.player.lucent.SubtitleLogic
import com.brouken.player.lucent.VideoItem
import com.brouken.player.lucent.pressScale
import java.io.File

/**
 * Lucent's flagship player controls (default since v0.199): glass Compose overlay with
 * bottom sheets for speed / tracks / subtitles / tools, A–B loop, sleep timer,
 * bookmarks + timestamp notes, screenshot, stats-for-nerds, queue next/previous,
 * PiP, resize, repeat and lock. Gestures (seek/brightness/volume/pinch/double-tap)
 * stay in [CustomPlayerView] underneath; this overlay auto-hides while playing.
 */
class ComposeControlsBridge(
    private val composeView: ComposeView,
    private val player: ExoPlayer,
    private val trackSelector: DefaultTrackSelector?,
    private val playerView: PlayerView,
    private val activity: Activity,
    private val onEnterPiP: () -> Unit,
    private val onCycleResize: () -> Unit,
    private val mediaUriProvider: () -> Uri?,
    private val onAttachSubtitle: (Uri) -> Unit,
    private val onPickSubtitleFile: () -> Unit,
    private val onBack: () -> Unit = { activity.finish() },
) {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = LucentPrefs(activity)

    private var isPlaying by mutableStateOf(false)
    private var isBuffering by mutableStateOf(false)
    private var positionMs by mutableLongStateOf(0L)
    private var bufferedMs by mutableLongStateOf(0L)
    private var durationMs by mutableLongStateOf(0L)
    private var title by mutableStateOf<String?>(null)
    private var controlsVisible by mutableStateOf(true)
    private var lockedUi by mutableStateOf(false)
    private var sheet by mutableStateOf<String?>(null)
    private var speed by mutableFloatStateOf(1f)
    private var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF)
    private var abStart by mutableStateOf<Long?>(null)
    private var abEnd by mutableStateOf<Long?>(null)
    private var sleepEndsAt by mutableLongStateOf(0L)
    private var showStats by mutableStateOf(false)
    private var toolsExpanded by mutableStateOf(
        ToolsVisibilityLogic.initialExpanded(prefs.toolsVisibilityMode, prefs.toolsLastExpanded)
    )
    private var skipMarkers by mutableStateOf(SkipMarkers())
    private var scrubbing by mutableStateOf(false)
    private var scrubFraction by mutableFloatStateOf(0f)

    private var hideRunnable: Runnable? = null
    private var poller: Runnable? = null
    private var sleepRunnable: Runnable? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (playing) scheduleHide() else showControls()
        }
        override fun onPlaybackStateChanged(state: Int) {
            isBuffering = state == Player.STATE_BUFFERING
            refreshDuration()
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            title = mediaItem?.mediaMetadata?.title?.toString()
            abStart = null; abEnd = null
            refreshDuration()
            showControls()
        }
        override fun onPlaybackParametersChanged(params: androidx.media3.common.PlaybackParameters) {
            speed = params.speed
        }
        override fun onRepeatModeChanged(mode: Int) { repeatMode = mode }
    }

    fun attach() {
        player.addListener(playerListener)
        isPlaying = player.isPlaying
        speed = player.playbackParameters.speed
        repeatMode = player.repeatMode
        title = player.mediaMetadata.title?.toString()
        skipMarkers = mediaUriProvider()?.toString()?.let { prefs.skipMarkersFor(it) } ?: SkipMarkers()
        applyAudioBoost()
        refreshDuration()
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            PlayerTheme(mode = PlayerThemeMode.Dark, accent = Color(prefs.accentArgb)) { ControlsUi() }
        }
        startPolling()
        scheduleHide()
    }

    fun detach() {
        stopPolling()
        hideRunnable?.let { handler.removeCallbacks(it) }
        sleepRunnable?.let { handler.removeCallbacks(it) }
        player.removeListener(playerListener)
    }

    private fun durationOrZero(): Long = if (player.duration == C.TIME_UNSET) 0L else player.duration
    private fun refreshDuration() { durationMs = durationOrZero() }
    private fun showControls() { controlsVisible = true; scheduleHide() }

    /**
     * Single tap on the video toggles ALL controls. Routed from
     * CustomPlayerView.tap() (DoubleTapPlayerView's onSingleTapConfirmed);
     * v0.200 toggled the hidden legacy controller instead, so nothing happened.
     */
    fun onSingleTap(): Boolean {
        val next = ControlsToggleLogic.onSingleTap(controlsVisible, lockedUi, sheet != null)
        if (next == controlsVisible) return false
        controlsVisible = next
        if (next) scheduleHide() else hideRunnable?.let { handler.removeCallbacks(it) }
        return true
    }

    fun areControlsVisible(): Boolean = controlsVisible
    fun showControlsNow() { showControls() }

    private fun applyAudioBoost() {
        runCatching {
            val enhancer = PlayerActivity.loudnessEnhancer ?: return
            val mb = AudioBoostLogic.boostMillibels(prefs.audioBoostPercent, prefs.nightModeAudio)
            enhancer.setTargetGain(mb)
            enhancer.enabled = mb > 0
        }
    }
    private fun scheduleHide() {
        hideRunnable?.let { handler.removeCallbacks(it) }
        if (!player.isPlaying) return
        val r = Runnable {
            if (ControlsToggleLogic.shouldAutoHide(player.isPlaying, lockedUi, sheet != null, scrubbing)) {
                controlsVisible = false
            }
        }
        hideRunnable = r
        handler.postDelayed(r, 4200)
    }
    private fun startPolling() {
        stopPolling()
        val r = object : Runnable {
            override fun run() {
                if (!scrubbing) positionMs = player.currentPosition
                bufferedMs = player.bufferedPosition
                if (durationMs == 0L) refreshDuration()
                if (prefs.autoSkipIntro && skipMarkers.inIntro(player.currentPosition) && player.isPlaying) {
                    player.seekTo(skipMarkers.introEndMs)
                    toast("Intro skipped")
                }
                val a = abStart; val b = abEnd
                if (a != null && b != null && b > a && player.currentPosition >= b) player.seekTo(a)
                handler.postDelayed(this, 250)
            }
        }
        poller = r
        handler.post(r)
    }
    private fun stopPolling() { poller?.let { handler.removeCallbacks(it) }; poller = null }
    private fun toast(msg: String) = Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
    private fun trimSpeed(s: Float): String =
        if (s == s.toInt().toFloat()) s.toInt().toString() else "%.2f".format(s).trimEnd('0')

    @Composable
    private fun ControlsUi() {
        Box(Modifier.fillMaxSize()) {
            if (showStats) StatsOverlay(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = 84.dp, start = 16.dp))
            if (lockedUi) {
                Surface(
                    shape = CircleShape, color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 18.dp)
                        .pressScale { lockedUi = false; PlayerActivity.locked = false; showControls() },
                ) {
                    Icon(Icons.Filled.LockOpen, contentDescription = "Unlock controls",
                        tint = Color.White, modifier = Modifier.padding(14.dp).size(24.dp))
                }
                return@Box
            }
            AnimatedVisibility(visible = controlsVisible, enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent)))
                            .statusBarsPadding()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to library",
                                tint = Color.White)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(title ?: "Lucent", color = Color.White, fontWeight = FontWeight.Bold,
                                fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val fmt = player.videoFormat
                            if (fmt != null && fmt.height > 0) {
                                Text("${fmt.width}×${fmt.height}" +
                                    (if (fmt.frameRate > 0) " · ${fmt.frameRate.toInt()}fps" else ""),
                                    color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                            }
                        }
                        IconButton(onClick = {
                            lockedUi = true; PlayerActivity.locked = true
                            toast("Controls locked — tap the lock to unlock")
                        }) { Icon(Icons.Filled.Lock, contentDescription = "Lock controls", tint = Color.White) }
                        IconButton(onClick = onEnterPiP) {
                            Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "Picture in picture",
                                tint = Color.White)
                        }
                        IconButton(onClick = { sheet = "tools" }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More tools", tint = Color.White)
                        }
                    }
                    Row(
                        Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (player.hasPreviousMediaItem()) {
                            GlassIconButton(Icons.Filled.SkipPrevious, "Previous") {
                                player.seekToPreviousMediaItem(); showControls()
                            }
                        }
                        GlassIconButton(Icons.Filled.Replay10, "Back 10 seconds") {
                            player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)); showControls()
                        }
                        Surface(
                            shape = CircleShape, color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 12.dp,
                            modifier = Modifier.size(74.dp).pressScale {
                                if (player.isPlaying) player.pause() else player.play()
                                showControls()
                            },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isBuffering) {
                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(34.dp))
                                } else {
                                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = Color.White, modifier = Modifier.size(40.dp))
                                }
                            }
                        }
                        GlassIconButton(Icons.Filled.Forward10, "Forward 10 seconds") {
                            val d = durationOrZero()
                            player.seekTo(if (d > 0) (player.currentPosition + 10_000).coerceAtMost(d)
                                          else player.currentPosition + 10_000)
                            showControls()
                        }
                        if (player.hasNextMediaItem()) {
                            GlassIconButton(Icons.Filled.SkipNext, "Next") {
                                player.seekToNextMediaItem(); showControls()
                            }
                        }
                    }
                    Column(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                            .navigationBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        if (abStart != null || abEnd != null) {
                            Text(
                                "A–B loop: ${abStart?.let { LibraryLogic.formatDuration(it) } ?: "…"} → " +
                                    (abEnd?.let { LibraryLogic.formatDuration(it) } ?: "set B in Tools"),
                                color = MaterialTheme.colorScheme.primary, fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        val fraction = when {
                            scrubbing -> scrubFraction
                            durationMs > 0 -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                            else -> 0f
                        }
                        Slider(
                            value = fraction,
                            onValueChange = {
                                scrubbing = true; scrubFraction = it
                                positionMs = (it * durationMs).toLong()
                            },
                            onValueChangeFinished = {
                                player.seekTo((scrubFraction * durationMs).toLong())
                                scrubbing = false; showControls()
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${LibraryLogic.formatDuration(positionMs)} / ${LibraryLogic.formatDuration(durationMs)}",
                                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            if (sleepEndsAt > System.currentTimeMillis()) {
                                Spacer(Modifier.width(10.dp))
                                Icon(Icons.Filled.Bedtime, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                Text(" ${((sleepEndsAt - System.currentTimeMillis()) / 60000) + 1}m",
                                    color = Color.White, fontSize = 12.5.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            if (bufferedMs > 0 && durationMs > 0 && bufferedMs < durationMs) {
                                Text("Buffered ${LibraryLogic.formatDuration(bufferedMs)}",
                                    color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.pressScale {
                                    toolsExpanded = !toolsExpanded
                                    prefs.toolsLastExpanded = toolsExpanded
                                    showControls()
                                },
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (toolsExpanded) "Hide tools" else "Tools",
                                        color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Icon(
                                        if (toolsExpanded) Icons.Filled.KeyboardArrowDown
                                        else Icons.Filled.KeyboardArrowUp,
                                        contentDescription = if (toolsExpanded) "Hide tools row" else "Show tools row",
                                        tint = Color.White, modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                            if (!toolsExpanded) {
                                Spacer(Modifier.width(10.dp))
                                Text("Subtitles stay clear — tap Tools when you need them",
                                    color = Color.White.copy(alpha = 0.6f), fontSize = 11.5.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        // Reserved fixed-height slot: expanding tools fades chips
                        // into space that is always there, so the seekbar above
                        // never moves (v0.201 shifted it to mid-screen).
                        Box(
                            Modifier.fillMaxWidth()
                                .height(com.brouken.player.lucent.ToolsLayoutLogic.TOOLS_SLOT_HEIGHT_DP.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = toolsExpanded,
                            enter = fadeIn() + slideInVertically { it / 2 },
                            exit = fadeOut() + slideOutVertically { it / 2 },
                        ) {
                        Column {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Chip(Icons.Filled.Speed, "${trimSpeed(speed)}×") { sheet = "speed" }
                            Chip(Icons.Filled.Audiotrack, "Audio") { sheet = "audio" }
                            Chip(Icons.Filled.Subtitles, "Subtitles") { sheet = "subs" }
                            Chip(Icons.Filled.Equalizer, "Equalizer") {
                                activity.startActivity(Intent(activity, EqualizerActivity::class.java))
                            }
                            Chip(Icons.Filled.AspectRatio, "Resize") { onCycleResize(); showControls() }
                            Chip(
                                if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                when (repeatMode) {
                                    Player.REPEAT_MODE_ONE -> "Repeat one"
                                    Player.REPEAT_MODE_ALL -> "Repeat all"
                                    else -> "Repeat off"
                                },
                            ) {
                                player.repeatMode = when (repeatMode) {
                                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                                    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                                    else -> Player.REPEAT_MODE_OFF
                                }
                                showControls()
                            }
                            Chip(Icons.Filled.BookmarkBorder, "Bookmarks") { sheet = "bookmarks" }
                            Chip(Icons.Filled.MoreVert, "Tools") { sheet = "tools" }
                        }
                        }
                        }
                        }
                    }
                }
            }
            // Hidden = clean video + subtitles only. Single tap brings everything back.
            if (skipMarkers.inIntro(positionMs) && !prefs.autoSkipIntro) {
                Surface(
                    shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                        .padding(end = 18.dp, bottom = 84.dp)
                        .pressScale { player.seekTo(skipMarkers.introEndMs); showControls() },
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Skip intro", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.SkipNext, contentDescription = null, tint = Color.White,
                            modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (skipMarkers.inOutro(positionMs, durationMs) && player.hasNextMediaItem()) {
                Surface(
                    shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                        .padding(end = 18.dp, bottom = 84.dp)
                        .pressScale { player.seekToNextMediaItem(); showControls() },
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Next episode", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.SkipNext, contentDescription = null, tint = Color.White,
                            modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        when (sheet) {
            "speed" -> SpeedSheet()
            "audio" -> TracksSheet(C.TRACK_TYPE_AUDIO, "Audio track")
            "subs", "subtracks", "subsearch" -> SubtitlesPlayerSheet()
            "tools", "sleep" -> ToolsSheet()
            "bookmarks" -> BookmarksSheet()
            "convert" -> ConvertCurrentSheet()
            "queue" -> QueueSheet()
        }
    }

    @Composable
    private fun GlassIconButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f),
            modifier = Modifier.size(52.dp).pressScale(onClick)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = desc, tint = Color.White, modifier = Modifier.size(27.dp))
            }
        }
    }

    @Composable
    private fun Chip(icon: ImageVector, label: String, onClick: () -> Unit) {
        Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.16f),
            modifier = Modifier.pressScale(onClick)) {
            Row(Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    @Composable
    private fun SpeedSheet() {
        var sliderSpeed by remember { mutableFloatStateOf(speed) }
        LucentSheet(onDismiss = { sheet = null; scheduleHide() }) {
            SheetHeader("Playback speed", "Fine control for tutorials and lectures")
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { preset ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (speed == preset) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.pressScale {
                            player.setPlaybackSpeed(preset); sliderSpeed = preset
                        },
                    ) {
                        Text("${trimSpeed(preset)}×", fontWeight = FontWeight.Bold, fontSize = 13.5.sp,
                            color = if (speed == preset) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp))
                    }
                }
            }
            Column(Modifier.padding(horizontal = 22.dp, vertical = 14.dp)) {
                Row {
                    Text("Fine speed", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text("${"%.2f".format(sliderSpeed)}×", fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = sliderSpeed,
                    onValueChange = { sliderSpeed = it; player.setPlaybackSpeed(it) },
                    valueRange = 0.25f..3f)
            }
        }
    }

    @Composable
    private fun TracksSheet(trackType: Int, heading: String) {
        val groups = player.currentTracks.groups.filter { it.type == trackType }
        LucentSheet(onDismiss = { sheet = null; scheduleHide() }) {
            SheetHeader(heading)
            if (groups.isEmpty()) {
                Text("No ${heading.lowercase()}s in this video.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp))
            }
            if (trackType == C.TRACK_TYPE_TEXT) {
                SheetAction(Icons.Filled.Subtitles, "Off", "Hide subtitles") {
                    trackSelector?.setParameters(
                        trackSelector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true))
                    sheet = null
                }
            }
            groups.forEach { group ->
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val selected = group.isTrackSelected(i)
                    SheetAction(
                        if (trackType == C.TRACK_TYPE_AUDIO) Icons.Filled.Audiotrack else Icons.Filled.Subtitles,
                        trackLabel(format, i),
                        listOfNotNull(
                            format.language?.uppercase(), format.codecs,
                            if (format.bitrate > 0) "${format.bitrate / 1000} kbps" else null,
                            if (selected) "Playing" else null,
                        ).joinToString(" · "),
                    ) {
                        trackSelector?.setParameters(
                            trackSelector.buildUponParameters()
                                .setTrackTypeDisabled(trackType, false)
                                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i)))
                        sheet = null
                        toast("Switched")
                    }
                }
            }
        }
    }

    private fun trackLabel(format: Format, index: Int): String =
        format.label?.takeIf { it.isNotBlank() }
            ?: format.language?.let { java.util.Locale(it).getDisplayLanguage(java.util.Locale.ENGLISH) }
                ?.takeIf { it.isNotBlank() }
            ?: "Track ${index + 1}"

    @Composable
    private fun SubtitlesPlayerSheet() {
        if (sheet == "subtracks") { TracksSheet(C.TRACK_TYPE_TEXT, "Subtitle track"); return }
        if (sheet == "subsearch") {
            val uri = mediaUriProvider()
            com.brouken.player.lucent.SubtitlesSheet(
                videoTitle = title ?: "Video",
                prefs = prefs,
                onDismiss = { sheet = null },
                onAttachLocal = { sheet = null; onPickSubtitleFile() },
                onOpenSettings = {
                    sheet = null
                    toast("Open Settings from the Lucent home to add your OpenSubtitles key")
                },
                onDownloaded = { file -> sheet = null; onAttachSubtitle(Uri.fromFile(file)) },
            )
            return
        }
        var offset by remember { mutableLongStateOf(prefs.subtitleOffsetMs) }
        LucentSheet(onDismiss = { sheet = null; scheduleHide() }) {
            SheetHeader("Subtitles")
            SheetAction(Icons.Filled.Subtitles, "Subtitle track", "Embedded tracks in this video") {
                sheet = "subtracks"
            }
            SheetAction(Icons.Filled.Subtitles, "Find subtitles online / attach file") {
                sheet = "subsearch"
            }
            Column(Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Timing offset", fontWeight = FontWeight.Medium, fontSize = 16.sp)
                        Text("For attached .srt/.vtt files — shifts cues earlier/later",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${if (offset >= 0) "+" else ""}${"%.1f".format(offset / 1000f)}s",
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    listOf(-1000L to "−1s", -500L to "−0.5s", 500L to "+0.5s", 1000L to "+1s")
                        .forEach { (delta, label) ->
                            Surface(shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.pressScale {
                                    if (applySubtitleOffset(delta)) {
                                        offset += delta; prefs.subtitleOffsetMs = offset
                                    }
                                }) {
                                Text(label, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp))
                            }
                        }
                }
            }
        }
    }

    private fun applySubtitleOffset(deltaMs: Long): Boolean {
        val sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(activity)
        val subUri = sp.getString("subtitleUri", null)?.let { Uri.parse(it) }
        val path = subUri?.path
        if (subUri == null || path == null || !SubtitleLogic.isShiftable(path)) {
            toast("Attach an .srt or .vtt subtitle first, then adjust timing")
            return false
        }
        return runCatching {
            val source = File(path)
            val shifted = SubtitleLogic.shiftSubtitleText(source.readText(), deltaMs)
            val dir = File(LibraryRepository.lucentMediaDir(activity), "Subtitles").apply { mkdirs() }
            val dest = File(dir, "shifted-${System.currentTimeMillis()}-${source.name}")
            dest.writeText(shifted)
            val pos = player.currentPosition
            onAttachSubtitle(Uri.fromFile(dest))
            handler.postDelayed({ player.seekTo(pos) }, 600)
            toast("Subtitle timing shifted")
            true
        }.getOrElse { toast("Could not shift subtitle timing"); false }
    }

    @Composable
    private fun ToolsSheet() {
        if (sheet == "sleep") {
            LucentSheet(onDismiss = { sheet = null }) {
                SheetHeader("Sleep timer")
                listOf(5, 10, 15, 30, 45, 60).forEach { minutes ->
                    SheetAction(Icons.Filled.Bedtime, "$minutes minutes") {
                        setSleepTimer(minutes); sheet = null
                    }
                }
                if (sleepEndsAt > 0) {
                    SheetAction(Icons.Filled.Bedtime, "Turn off sleep timer") {
                        sleepRunnable?.let { handler.removeCallbacks(it) }
                        sleepEndsAt = 0; sheet = null; toast("Sleep timer off")
                    }
                }
            }
            return
        }
        LucentSheet(onDismiss = { sheet = null; scheduleHide() }) {
            SheetHeader("Tools", title)
            SheetAction(Icons.Filled.Repeat, "Set A–B loop start (A)",
                "Loop a segment — perfect for tutorials") {
                abStart = player.currentPosition
                if (abEnd != null && abEnd!! <= abStart!!) abEnd = null
                toast("A set at ${LibraryLogic.formatDuration(abStart!!)} — now set B")
            }
            SheetAction(Icons.Filled.RepeatOne, "Set A–B loop end (B)",
                abStart?.let { "A is ${LibraryLogic.formatDuration(it)}" } ?: "Set A first") {
                when {
                    abStart == null -> toast("Set A first")
                    player.currentPosition <= abStart!! -> toast("B must be after A")
                    else -> {
                        abEnd = player.currentPosition
                        player.seekTo(abStart!!)
                        sheet = null
                        toast("Looping ${LibraryLogic.formatDuration(abStart!!)} → ${LibraryLogic.formatDuration(abEnd!!)}")
                    }
                }
            }
            if (abStart != null || abEnd != null) {
                SheetAction(Icons.Filled.Repeat, "Clear A–B loop") {
                    abStart = null; abEnd = null; toast("A–B loop cleared")
                }
            }
            SheetAction(Icons.Filled.Bedtime, "Sleep timer",
                if (sleepEndsAt > System.currentTimeMillis())
                    "Stops in ${((sleepEndsAt - System.currentTimeMillis()) / 60000) + 1} min"
                else "Pause playback after a while") { sheet = "sleep" }
            SheetAction(Icons.Filled.CameraAlt, "Screenshot frame", "Saved to Pictures/Lucent") {
                sheet = null; captureFrame()
            }
            SheetAction(Icons.Filled.Bookmark, "Bookmarks & notes", "Mark moments, jump back anytime") {
                sheet = "bookmarks"
            }
            SheetAction(Icons.Filled.Transform, "Convert this video", "Smaller size or audio only") {
                sheet = "convert"
            }
            SheetAction(Icons.Filled.Info, if (showStats) "Hide stats" else "Stats for nerds",
                "Codec, resolution, bitrate, buffer") {
                showStats = !showStats; sheet = null; showControls()
            }

            SheetAction(Icons.Filled.SkipNext, "Mark intro end here",
                if (skipMarkers.introEndMs > 0) "Intro ends ${LibraryLogic.formatDuration(skipMarkers.introEndMs)} — tap to move it"
                else "Skip-intro button will appear until this point") {
                val uri = mediaUriProvider()?.toString()
                if (uri != null) {
                    skipMarkers = skipMarkers.copy(introEndMs = player.currentPosition)
                    prefs.setSkipMarkers(uri, skipMarkers)
                    toast("Intro end marked — Skip intro will show next time")
                }
            }
            SheetAction(Icons.Filled.SkipNext, "Mark outro / credits start here",
                if (skipMarkers.outroStartMs > 0) "Credits from ${LibraryLogic.formatDuration(skipMarkers.outroStartMs)}"
                else "Next-episode button appears from here") {
                val uri = mediaUriProvider()?.toString()
                if (uri != null) {
                    skipMarkers = skipMarkers.copy(outroStartMs = player.currentPosition)
                    prefs.setSkipMarkers(uri, skipMarkers)
                    toast("Outro marked")
                }
            }
            if (skipMarkers.introEndMs > 0 || skipMarkers.outroStartMs > 0) {
                SheetAction(Icons.Filled.SkipNext, "Clear skip markers") {
                    val uri = mediaUriProvider()?.toString()
                    skipMarkers = SkipMarkers()
                    if (uri != null) prefs.setSkipMarkers(uri, skipMarkers)
                    toast("Skip markers cleared")
                }
            }
            SheetAction(Icons.Filled.PlaylistPlay, "Playback queue",
                if (player.mediaItemCount > 1) "${player.currentMediaItemIndex + 1} of ${player.mediaItemCount} — reorder or remove"
                else "Play a folder as queue to build one") { sheet = "queue" }
            SheetAction(Icons.Filled.WatchLater,
                if (mediaUriProvider()?.toString()?.let { prefs.isWatchLater(it) } == true)
                    "Remove from Watch later" else "Add to Watch later",
                "Find it on Home under Watch later") {
                val uri = mediaUriProvider()?.toString()
                if (uri != null) {
                    val added = prefs.toggleWatchLater(uri)
                    toast(if (added) "Added to Watch later" else "Removed from Watch later")
                }
            }
            SheetAction(Icons.Filled.VisibilityOff,
                if (prefs.incognitoPlayback) "Private playback: ON" else "Private playback: OFF",
                "No history or resume position is saved while on") {
                prefs.incognitoPlayback = !prefs.incognitoPlayback
                toast(if (prefs.incognitoPlayback) "Private playback on — nothing will be saved"
                      else "Private playback off")
            }
            SheetAction(Icons.Filled.Nightlight,
                if (prefs.nightModeAudio) "Night mode audio: ON" else "Night mode audio: OFF",
                "Lifts quiet dialogue, caps loud peaks") {
                prefs.nightModeAudio = !prefs.nightModeAudio
                applyAudioBoost()
                toast(if (prefs.nightModeAudio) "Night mode audio on" else "Night mode audio off")
            }
            SheetAction(Icons.Filled.ScreenRotation, "Lock orientation for this video",
                mediaUriProvider()?.toString()?.let { prefs.orientationLockFor(it) }
                    ?.let { "Locked: $it — tap to change" } ?: "Remember portrait/landscape per video") {
                val uri = mediaUriProvider()?.toString()
                if (uri != null) {
                    val current = prefs.orientationLockFor(uri)
                    val next = when (current) {
                        null -> "landscape"
                        "landscape" -> "portrait"
                        else -> null
                    }
                    prefs.setOrientationLock(uri, next)
                    activity.requestedOrientation = when (next) {
                        "landscape" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        "portrait" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                    toast(if (next == null) "Orientation lock cleared" else "Orientation locked: $next")
                }
            }
            SheetAction(Icons.Filled.Equalizer, "Equalizer", "Shape the sound, live") {
                sheet = null
                activity.startActivity(Intent(activity, EqualizerActivity::class.java))
            }
        }
    }

    @Composable
    private fun QueueSheet() {
        var refresh by remember { mutableStateOf(0) }
        LucentSheet(onDismiss = { sheet = null; scheduleHide() }) {
            SheetHeader("Playback queue", "Tap to jump · arrows reorder · ✕ removes")
            if (player.mediaItemCount <= 1) {
                Text("No queue yet — long-press a video and choose \"Play folder as queue\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp))
            }
            // refresh read so reorder/remove recomposes the list
            val count = player.mediaItemCount + refresh * 0
            for (i in 0 until count) {
                val item = player.getMediaItemAt(i)
                val label = item.mediaMetadata.title?.toString()
                    ?: item.localConfiguration?.uri?.lastPathSegment ?: "Video ${i + 1}"
                val current = i == player.currentMediaItemIndex
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (current) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f).pressScale {
                            player.seekTo(i, 0L); sheet = null; showControls()
                        },
                    ) {
                        Text(
                            (if (current) "▶ " else "${i + 1}. ") + label,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                            color = if (current) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                    IconButton(onClick = {
                        if (i > 0) { player.moveMediaItem(i, i - 1); refresh++ }
                    }, enabled = i > 0) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
                    }
                    IconButton(onClick = {
                        if (i < player.mediaItemCount - 1) { player.moveMediaItem(i, i + 1); refresh++ }
                    }, enabled = i < player.mediaItemCount - 1) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
                    }
                    IconButton(onClick = {
                        if (!current && player.mediaItemCount > 1) {
                            player.removeMediaItem(i); refresh++
                        } else toast("Can't remove the video that's playing")
                    }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Remove from queue",
                            tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    private fun setSleepTimer(minutes: Int) {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        sleepEndsAt = System.currentTimeMillis() + minutes * 60_000L
        val r = Runnable {
            player.pause(); sleepEndsAt = 0
            toast("Sleep timer — playback paused")
        }
        sleepRunnable = r
        handler.postDelayed(r, minutes * 60_000L)
        toast("Sleep timer set for $minutes minutes")
    }

    @Composable
    private fun BookmarksSheet() {
        val uriString = mediaUriProvider()?.toString() ?: ""
        var bookmarks by remember { mutableStateOf(prefs.bookmarksFor(uriString)) }
        var note by remember { mutableStateOf("") }
        LucentSheet(onDismiss = { sheet = null; scheduleHide() }) {
            SheetHeader("Bookmarks & notes", "Tap a bookmark to jump to that moment")
            Column(Modifier.padding(horizontal = 22.dp)) {
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("Note at ${LibraryLogic.formatDuration(player.currentPosition)} (optional)") },
                    singleLine = true, shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.pressScale {
                        val b = Bookmark(uriString, player.currentPosition,
                            note.ifBlank { "Bookmark" }, System.currentTimeMillis())
                        prefs.addBookmark(b)
                        bookmarks = prefs.bookmarksFor(uriString)
                        note = ""
                        toast("Bookmarked ${LibraryLogic.formatDuration(b.positionMs)}")
                    }) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Bookmark, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Add bookmark here", fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (bookmarks.isEmpty()) {
                Text("No bookmarks yet for this video.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp))
            }
            bookmarks.forEach { b ->
                Row(
                    Modifier.fillMaxWidth().pressScale {
                        player.seekTo(b.positionMs); sheet = null; showControls()
                    }.padding(horizontal = 22.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)) {
                        Text(LibraryLogic.formatDuration(b.positionMs), fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary, fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(b.label, modifier = Modifier.weight(1f), maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = {
                        prefs.removeBookmark(b)
                        bookmarks = prefs.bookmarksFor(uriString)
                    }) {
                        Icon(Icons.Filled.Bookmark, contentDescription = "Delete bookmark",
                            tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    @Composable
    private fun ConvertCurrentSheet() {
        val uri = mediaUriProvider()
        if (uri == null) { sheet = null; return }
        com.brouken.player.lucent.ConvertSheet(
            title = title ?: "Video",
            defaultPreset = com.brouken.player.lucent.ConverterLogic.presetByName(prefs.converterPreset),
            onDismiss = { sheet = null },
            onConvert = { preset ->
                prefs.converterPreset = preset.name
                Converter.convert(activity, uri, title ?: "video", preset)
                sheet = null
                toast("Converting — progress in the Downloads tab")
            },
        )
    }

    @Composable
    private fun StatsOverlay(modifier: Modifier = Modifier) {
        val v = player.videoFormat
        val a = player.audioFormat
        Surface(shape = RoundedCornerShape(16.dp), color = Color.Black.copy(alpha = 0.72f),
            modifier = modifier) {
            Column(Modifier.padding(14.dp)) {
                Text("Stats for nerds", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                listOfNotNull(
                    v?.let { "Video: ${it.width}×${it.height} ${it.codecs ?: it.sampleMimeType ?: ""}" },
                    v?.takeIf { it.frameRate > 0 }?.let { "Frame rate: ${"%.2f".format(it.frameRate)} fps" },
                    v?.takeIf { it.bitrate > 0 }?.let { "Video bitrate: ${it.bitrate / 1000} kbps" },
                    a?.let { "Audio: ${it.codecs ?: it.sampleMimeType ?: ""} ${it.channelCount}ch ${it.sampleRate}Hz" },
                    a?.takeIf { it.bitrate > 0 }?.let { "Audio bitrate: ${it.bitrate / 1000} kbps" },
                    "Position: ${LibraryLogic.formatDuration(positionMs)} / ${LibraryLogic.formatDuration(durationMs)}",
                    "Buffered: ${LibraryLogic.formatDuration(bufferedMs)}",
                    "Speed: ${trimSpeed(speed)}×",
                    if (player.mediaItemCount > 1)
                        "Queue: ${player.currentMediaItemIndex + 1} of ${player.mediaItemCount}" else null,
                ).forEach {
                    Text(it, color = Color.White.copy(alpha = 0.88f), fontSize = 12.sp)
                }
            }
        }
    }

    private fun captureFrame() {
        val surface = playerView.videoSurfaceView
        val width = surface?.width ?: 0
        val height = surface?.height ?: 0
        if (surface == null || width == 0 || height == 0) {
            toast("No frame to capture yet"); return
        }
        when {
            surface is TextureView -> {
                val bmp = surface.bitmap
                if (bmp != null) saveScreenshot(bmp) else toast("Screenshot failed")
            }
            surface is SurfaceView && Build.VERSION.SDK_INT >= 26 -> {
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                PixelCopy.request(surface, bitmap, { result ->
                    if (result == PixelCopy.SUCCESS) saveScreenshot(bitmap)
                    else toast("Screenshot failed on this device")
                }, handler)
            }
            else -> toast("Screenshot needs a newer Android version on this device")
        }
    }

    private fun saveScreenshot(bitmap: Bitmap) {
        val name = "Lucent-${System.currentTimeMillis()}.png"
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Lucent")
                }
                val uri = activity.contentResolver.insert(
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values,
                ) ?: throw IllegalStateException("insert failed")
                activity.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Lucent",
                ).apply { mkdirs() }
                val file = File(dir, name)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                MediaScannerConnection.scanFile(activity, arrayOf(file.absolutePath), null, null)
            }
            toast("Frame saved to Pictures/Lucent")
        }.onFailure { toast("Could not save screenshot") }
    }
}
