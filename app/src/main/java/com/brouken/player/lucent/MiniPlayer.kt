package com.brouken.player.lucent

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Single-player handoff state for back → in-app mini-player → expand / system PiP.
 * The ExoPlayer instance itself stays in PlayerActivity.player (static, as before);
 * this holder carries the pieces a fresh PlayerActivity instance needs to re-attach
 * without recreating playback (no double audio, no restart).
 */
object MiniPlayerSession {
    var state by mutableStateOf(MiniPlayerState.NONE)
    var title by mutableStateOf<String?>(null)
    var mediaUri: String? = null
    var trackSelector: DefaultTrackSelector? = null
    var mediaSession: MediaSession? = null

    val isActive: Boolean get() = state != MiniPlayerState.NONE

    fun shrink(title: String?, mediaUri: String?, trackSelector: DefaultTrackSelector?, mediaSession: MediaSession?) {
        this.title = title
        this.mediaUri = mediaUri
        this.trackSelector = trackSelector
        this.mediaSession = mediaSession
        state = MiniPlayerLogic.next(state, "shrink").let {
            if (it == MiniPlayerState.NONE) MiniPlayerState.MINI else it
        }
    }

    fun clear() {
        state = MiniPlayerState.NONE
        title = null
        mediaUri = null
        trackSelector = null
        mediaSession = null
    }
}

/**
 * Floating mini-player anchored to the bottom corner above the pill tabs.
 * Video keeps playing while the library is browsed underneath; drag to move,
 * drag down past the threshold (or tap ✕) to close, tap expand / the video to
 * return to the full player.
 */
@Composable
fun MiniPlayerCard(
    player: ExoPlayer,
    title: String?,
    modifier: Modifier = Modifier,
    onExpand: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var progress by remember { mutableFloatStateOf(0f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            val d = player.duration
            progress = if (d > 0) (player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(400)
        }
    }

    val playerView = remember {
        PlayerView(context).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
        }
    }
    DisposableEffect(playerView, player) {
        playerView.player = player
        onDispose { playerView.player = null } // surface handoff only; playback continues
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black,
        shadowElevation = 18.dp,
        modifier = modifier
            .width(248.dp)
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        if (offsetY > 140f) onClose()
                        else { offsetX = 0f; offsetY = 0f }
                    },
                    onDragCancel = { offsetX = 0f; offsetY = 0f },
                ) { change, drag ->
                    change.consume()
                    offsetX = (offsetX + drag.x).coerceIn(-420f, 60f)
                    offsetY = (offsetY + drag.y).coerceIn(-420f, 320f)
                }
            },
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(Color.Black)
                    .pressScale { onExpand() },
            ) {
                AndroidView(factory = { playerView }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.25f),
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title ?: "Now playing",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp).pressScale {
                        if (player.isPlaying) player.pause() else player.play()
                    }) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White, modifier = Modifier.size(21.dp),
                        )
                    }
                }
                Spacer(Modifier.width(2.dp))
                IconButton(onClick = onExpand, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Filled.OpenInFull, contentDescription = "Expand to full player",
                        tint = Color.White, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close mini-player",
                        tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
