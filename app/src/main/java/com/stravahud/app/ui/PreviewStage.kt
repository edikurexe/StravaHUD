package com.stravahud.app.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.stravahud.app.hud.AppMode
import com.stravahud.app.hud.HudRenderer
import com.stravahud.app.hud.OverlayBackgroundMode
import com.stravahud.app.ui.theme.BgCard
import com.stravahud.app.ui.theme.BgCardBorder
import com.stravahud.app.ui.theme.StravaOrange
import com.stravahud.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(UnstableApi::class)
@Composable
fun PreviewStage(
    state: StudioUiState,
    onTogglePlay: () -> Unit,
    onSeek: (Double) -> Unit,
    onPickVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hudRenderer = remember { HudRenderer() }

    val videoUri = if (state.appMode == AppMode.VIDEO_OVERLAY && state.exportState !is ExportState.Exporting) {
        state.videoMetadata?.uri
    } else {
        null
    }

    val exoPlayer = remember(videoUri) {
        if (videoUri != null) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(videoUri))
                repeatMode = Player.REPEAT_MODE_ALL
                prepare()
                playWhenReady = state.isPlaying
            }
        } else {
            null
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer?.release()
        }
    }

    LaunchedEffect(exoPlayer, state.isPlaying) {
        exoPlayer?.playWhenReady = state.isPlaying
    }

    val latestPreviewPos by rememberUpdatedState(state.previewPosSec)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestTrimStartMs by rememberUpdatedState((state.videoTrimStartSec * 1000.0).toLong().coerceAtLeast(0L))
    val latestTrimEndMs by rememberUpdatedState(
        if (state.videoTrimEndSec > state.videoTrimStartSec + 0.5) {
            (state.videoTrimEndSec * 1000.0).toLong()
        } else {
            (state.videoMetadata?.durationMs ?: 0L).coerceAtLeast(1000L)
        }
    )

    // Programmatic seeks (from Jump-to-Peak or Trim RangeSlider updates)
    LaunchedEffect(exoPlayer, state.seekNonce) {
        if (exoPlayer != null) {
            val targetMs = latestTrimStartMs + (state.previewPosSec * 1000.0).toLong()
            exoPlayer.seekTo(targetMs.coerceIn(latestTrimStartMs, latestTrimEndMs))
        }
    }

    // Drive smooth 30fps live HUD playback ticker (looping cleanly inside trimmed clip range)
    LaunchedEffect(exoPlayer, state.isPlaying, state.appMode, state.activeClipDurationSec) {
        if (exoPlayer != null) {
            while (true) {
                if (exoPlayer.isPlaying || state.isPlaying) {
                    val posMs = exoPlayer.currentPosition
                    if (posMs < latestTrimStartMs - 80L || posMs >= latestTrimEndMs) {
                        exoPlayer.seekTo(latestTrimStartMs)
                        latestOnSeek(0.0)
                    } else {
                        latestOnSeek(((posMs - latestTrimStartMs).coerceAtLeast(0L)) / 1000.0)
                    }
                }
                delay(33L)
            }
        } else if (state.isPlaying) {
            var lastTime = System.nanoTime()
            while (true) {
                delay(33L)
                val now = System.nanoTime()
                val dt = ((now - lastTime) / 1_000_000_000.0).coerceIn(0.0, 0.2)
                lastTime = now
                val maxDur = state.activeClipDurationSec.coerceAtLeast(1.0)
                val next = (latestPreviewPos + dt) % maxDur
                latestOnSeek(next)
            }
        }
    }

    val aspectRatio = when (state.appMode) {
        AppMode.VIDEO_OVERLAY -> {
            val vid = state.videoMetadata
            if (vid != null) vid.aspectRatio.coerceIn(0.5f, 2.2f) else 16f / 9f
        }
        AppMode.STANDALONE_OVERLAY -> {
            (state.exportResolution.width.toFloat() / state.exportResolution.height.toFloat()).coerceIn(0.5f, 2.2f)
        }
    }

    val frame = remember(state.track, state.currentTelemetryTimeSec) {
        state.track.sampleAt(state.currentTelemetryTimeSec)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF07090E))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Aspect-ratio video / HUD stage capped at 265dp height so bottom controls stay comfortable
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, BgCardBorder, RoundedCornerShape(14.dp))
                    .background(
                        if (state.appMode == AppMode.STANDALONE_OVERLAY) {
                            Color(state.overlayBgMode.bgColorInt)
                        } else {
                            Color(0xFF101622)
                        }
                    )
            ) {
                // Background Layer: Video or Scenic Simulated Backdrop
                if (exoPlayer != null) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = exoPlayer
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShutterBackgroundColor(android.graphics.Color.BLACK)
                            }
                        },
                        update = { view ->
                            if (view.player !== exoPlayer) view.player = exoPlayer
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (state.appMode == AppMode.VIDEO_OVERLAY) {
                    SimulatedActionCamBackdrop(modifier = Modifier.fillMaxSize())
                }

                // Live HUD Overlay Canvas Layer (exact same HudRenderer as final MP4 export!)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val isBlackBlend = state.appMode == AppMode.STANDALONE_OVERLAY &&
                        state.overlayBgMode == OverlayBackgroundMode.BLACK_SCREEN
                    hudRenderer.draw(
                        canvas = drawContext.canvas.nativeCanvas,
                        width = size.width.toInt(),
                        height = size.height.toInt(),
                        track = state.track,
                        frame = frame,
                        config = state.hudConfig,
                        isBlackBlendMode = isBlackBlend
                    )
                }

                // Floating hint pill if Video mode has no video picked yet
                if (state.appMode == AppMode.VIDEO_OVERLAY && state.videoMetadata == null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xCC0D121D))
                            .border(1.dp, StravaOrange.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                            .clickable(onClick = onPickVideo)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideoLibrary,
                            contentDescription = null,
                            tint = StravaOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Tap untuk pilih video",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Compact Playback & Scrub Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(BgCard)
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            Text(
                text = formatMmSs(state.previewPosSec),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Medium
            )

            val maxDur = state.activeClipDurationSec.coerceAtLeast(1.0).toFloat()
            Slider(
                value = state.previewPosSec.toFloat().coerceIn(0f, maxDur),
                onValueChange = { sec ->
                    exoPlayer?.seekTo(latestTrimStartMs + (sec * 1000f).toLong())
                    onSeek(sec.toDouble())
                },
                valueRange = 0f..maxDur,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = StravaOrange,
                    activeTrackColor = StravaOrange,
                    inactiveTrackColor = BgCardBorder
                )
            )

            Text(
                text = formatMmSs(state.activeClipDurationSec),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun SimulatedActionCamBackdrop(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF1A2A44),
                    Color(0xFF22374F),
                    Color(0xFF17212C),
                    Color(0xFF0E131B)
                )
            )
        )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val horizonY = size.height * 0.56f
            // Subtle perspective road lines
            val cx = size.width * 0.5f
            val roadColor = Color.White.copy(alpha = 0.08f)
            drawLine(roadColor, Offset(cx - size.width * 0.06f, horizonY), Offset(0f, size.height), strokeWidth = 2f)
            drawLine(roadColor, Offset(cx + size.width * 0.06f, horizonY), Offset(size.width, size.height), strokeWidth = 2f)
            drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, horizonY), Offset(size.width, horizonY), strokeWidth = 1.5f)
        }
    }
}

private fun formatMmSs(sec: Double): String {
    val total = sec.toInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return String.format(Locale.US, "%02d:%02d", m, s)
}
