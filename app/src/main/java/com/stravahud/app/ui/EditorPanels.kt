package com.stravahud.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stravahud.app.hud.AccentPalette
import com.stravahud.app.hud.AppMode
import com.stravahud.app.hud.ExportResolution
import com.stravahud.app.hud.GraphMetricMode
import com.stravahud.app.hud.HudPreset
import com.stravahud.app.hud.OverlayBackgroundMode
import com.stravahud.app.hud.SpeedUnit
import com.stravahud.app.hud.SportCategory
import com.stravahud.app.telemetry.HighlightType
import com.stravahud.app.telemetry.TelemetryTrack
import com.stravahud.app.telemetry.TrackHighlight
import com.stravahud.app.ui.theme.BgCard
import com.stravahud.app.ui.theme.BgCardBorder
import com.stravahud.app.ui.theme.BgSurface
import com.stravahud.app.ui.theme.InstaCyan
import com.stravahud.app.ui.theme.StravaOrange
import com.stravahud.app.ui.theme.TextPrimary
import com.stravahud.app.ui.theme.TextSecondary
import com.stravahud.app.video.VideoTimeAnchor
import java.util.Locale
import kotlin.math.roundToInt

// =============================================================================
// TAB 1: MEDIA, GPX/FIT/TCX IMPORT, PEAK HIGHLIGHTS & START-END TRIMMING
// =============================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaSyncTab(
    state: StudioUiState,
    vm: MainViewModel,
    onImportTelemetry: () -> Unit,
    onPickVideo: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Mode Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BgCard)
                .border(1.dp, BgCardBorder, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AppMode.entries.forEach { mode ->
                val selected = state.appMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) StravaOrange else Color.Transparent)
                        .clickable { vm.setAppMode(mode) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.title,
                        color = if (selected) Color.White else TextSecondary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // 1. Strava Telemetry File Card
        SectionCard(title = "1. Data Strava (GPX / FIT / TCX)") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onImportTelemetry,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = StravaOrange),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import GPX/FIT", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = { vm.loadDemoTrack() },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (state.sportCategory == SportCategory.RUNNING) "Demo Lari" else "Demo Sepeda",
                        color = InstaCyan,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val t = state.track
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgSurface)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(StravaOrange.copy(alpha = 0.2f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(t.sourceFormat, color = StravaOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = t.name,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val summary = if (state.isRunningMode) {
                    val avgPaceStr = if (t.avgSpeedMps > 0.3) {
                        val pSec = (1000.0 / t.avgSpeedMps).roundToInt()
                        String.format(Locale.US, "%d:%02d /km", pSec / 60, pSec % 60)
                    } else "--:--"
                    val splitInfo = if (t.kmSplits.isNotEmpty()) "  •  ${t.kmSplits.size} KM splits" else ""
                    String.format(
                        Locale.US,
                        "%.2f km  •  Avg %s  •  +%dm elev  •  %s%s",
                        t.totalDistanceM / 1000.0,
                        avgPaceStr,
                        t.totalElevationGainM.roundToInt(),
                        formatDurationLabel(t.movingDurationSec),
                        splitInfo
                    )
                } else {
                    String.format(
                        Locale.US,
                        "%.2f km  •  Avg %.1f km/h  •  Max %.1f km/h  •  +%dm elev  •  %s",
                        t.totalDistanceM / 1000.0,
                        t.avgSpeedMps * 3.6,
                        t.maxSpeedMps * 3.6,
                        t.totalElevationGainM.roundToInt(),
                        formatDurationLabel(t.movingDurationSec)
                    )
                }
                Text(summary, color = TextSecondary, fontSize = 12.sp)

                val sensors = buildList {
                    if (t.hasGps) add("GPS")
                    if (t.hasHeartRate) add("HR")
                    if (t.hasPower) add("Power")
                    if (t.hasCadence) add(if (state.isRunningMode) "Cadence (SPM)" else "Cadence")
                }.joinToString(" · ")
                if (sensors.isNotEmpty()) {
                    Text("Sensor terdeteksi: $sensors", color = InstaCyan, fontSize = 11.sp)
                }
            }
        }

        // 2. Smart Peak Highlights Card (Jump directly to Max Speed / Max HR / Max Grade / Max Power / Peak Elev!)
        if (state.track.highlights.isNotEmpty()) {
            SectionCard(title = "Titik Puncak / Highlight (Tap untuk Lompat Langsung)") {
                TrackTimelineSparkline(
                    track = state.track,
                    windowStartSec = if (state.appMode == AppMode.STANDALONE_OVERLAY) {
                        state.standaloneStartSec
                    } else {
                        (state.videoTrimStartSec + state.syncOffsetSec).coerceIn(0.0, state.track.durationSec)
                    },
                    windowEndSec = if (state.appMode == AppMode.STANDALONE_OVERLAY) {
                        state.standaloneEndSec
                    } else {
                        (state.videoTrimStartSec + state.activeClipDurationSec + state.syncOffsetSec).coerceIn(0.0, state.track.durationSec)
                    },
                    playheadSec = state.currentTelemetryTimeSec,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                )

                Spacer(Modifier.height(6.dp))

                // Compact Curve Legend (Speed / Power / Cadence / Elevation)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SparklineLegendDot(color = InstaCyan, label = if (state.isRunningMode) "Pace/Spd" else "Speed")
                    if (state.track.hasPower) {
                        SparklineLegendDot(color = Color(0xFFFFD60A), label = "Power (W)")
                    }
                    if (state.track.hasCadence) {
                        SparklineLegendDot(color = Color(0xFF32D74B), label = if (state.isRunningMode) "SPM" else "Cadence")
                    }
                    SparklineLegendDot(color = Color.White.copy(alpha = 0.45f), label = "Elev")
                }

                Spacer(Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    state.track.highlights.forEach { hl ->
                        HighlightChip(
                            highlight = hl,
                            isRunningMode = state.isRunningMode,
                            onClick = { vm.jumpToHighlight(hl) }
                        )
                    }
                }
            }
        }

        if (state.appMode == AppMode.VIDEO_OVERLAY) {
            // Video Picker, Trimming (Start-End) & Sync Card
            SectionCard(title = "2. Video, Potong Klip & Sinkronisasi") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickVideo,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF23304A)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.videoMetadata == null) "Pilih Video dari Galeri" else "Ganti Video",
                            fontSize = 13.sp
                        )
                    }
                    if (state.videoMetadata != null) {
                        IconButton(onClick = { vm.clearVideo() }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus video", tint = TextSecondary)
                        }
                    }
                }

                state.videoMetadata?.let { meta ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${meta.displayName}  (${meta.width}×${meta.height}, ${formatDurationLabel(meta.durationMs / 1000.0)})",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Video Trim Start -> End RangeSlider!
                    if (state.videoFullDurationSec > 2.0) {
                        Spacer(Modifier.height(12.dp))
                        TrimRangeControls(
                            title = "Potong Video (Awal → Akhir)",
                            startSec = state.videoTrimStartSec,
                            endSec = state.videoTrimEndSec,
                            maxSec = state.videoFullDurationSec,
                            onRangeChange = { s, e -> vm.setVideoTrimRange(s, e) },
                            onNudgeStart = { vm.nudgeVideoTrimStart(it) },
                            onNudgeEnd = { vm.nudgeVideoTrimEnd(it) },
                            onResetFull = { vm.resetVideoTrim() }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Sync Offset Telemetri", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = String.format(Locale.US, "%+.1f dtk", state.syncOffsetSec),
                        color = InstaCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                state.syncStatusHint?.let { hint ->
                    Text(hint, color = TextSecondary, fontSize = 11.sp)
                }

                val videoMeta = state.videoMetadata
                if (videoMeta?.creationEpochMs != null && state.track.sourceFormat != "DEMO") {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { vm.reapplyAutoSync() },
                            label = { Text("Auto-Sync", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = BgSurface,
                                labelColor = InstaCyan
                            )
                        )
                        FilterChip(
                            selected = state.syncTimeAnchor == VideoTimeAnchor.START,
                            onClick = { vm.setVideoTimestampAnchor(VideoTimeAnchor.START) },
                            label = { Text("Tag = Awal", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = BgSurface,
                                selectedContainerColor = InstaCyan.copy(alpha = 0.22f),
                                labelColor = TextSecondary,
                                selectedLabelColor = InstaCyan
                            )
                        )
                        if (videoMeta.durationMs >= 2_000L) {
                            FilterChip(
                                selected = state.syncTimeAnchor == VideoTimeAnchor.END,
                                onClick = { vm.setVideoTimestampAnchor(VideoTimeAnchor.END) },
                                label = {
                                    Text(
                                        String.format(Locale.US, "Tag = Akhir (-%.0fs)", videoMeta.durationMs / 1000.0),
                                        fontSize = 11.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = BgSurface,
                                    selectedContainerColor = InstaCyan.copy(alpha = 0.22f),
                                    labelColor = TextSecondary,
                                    selectedLabelColor = InstaCyan
                                )
                            )
                        }
                    }
                }

                val minOffset = minOf(-30f, (state.syncOffsetSec - 10.0).toFloat())
                    .coerceAtLeast(-maxOf(300f, state.videoFullDurationSec.toFloat()))
                val maxOffset = state.track.durationSec.coerceAtLeast(10.0).toFloat()
                Slider(
                    value = state.syncOffsetSec.toFloat().coerceIn(minOffset, maxOffset),
                    onValueChange = { vm.setSyncOffset(it.toDouble()) },
                    valueRange = minOffset..maxOffset,
                    colors = SliderDefaults.colors(thumbColor = InstaCyan, activeTrackColor = InstaCyan)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val nudges = listOf(-10.0 to "-10s", -1.0 to "-1s", -0.2 to "-0.2s", 0.2 to "+0.2s", 1.0 to "+1s", 10.0 to "+10s")
                    nudges.forEach { (delta, lbl) ->
                        SmallNudgeButton(label = lbl, modifier = Modifier.weight(1f)) { vm.nudgeSync(delta) }
                    }
                }
            }
        } else {
            // Standalone Overlay (CapCut / VN): Start-End Range Trim + Resolution + Background
            SectionCard(title = "2. Potong Rentang Awal → Akhir Rute") {
                TrimRangeControls(
                    title = "Geser Titik Awal & Akhir (menit:detik)",
                    startSec = state.standaloneStartSec,
                    endSec = state.standaloneEndSec,
                    maxSec = state.track.durationSec.coerceAtLeast(2.0),
                    onRangeChange = { s, e -> vm.setStandaloneRange(s, e) },
                    onNudgeStart = { vm.nudgeStandaloneStart(it) },
                    onNudgeEnd = { vm.nudgeStandaloneEnd(it) },
                    onResetFull = { vm.setStandaloneDurationPreset(state.track.durationSec) }
                )

                Spacer(Modifier.height(8.dp))
                Text("Pintasan Durasi dari Titik Awal:", color = TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val presets = listOf(15.0 to "15 dtk", 30.0 to "30 dtk", 60.0 to "1 mnt", state.track.durationSec to "Full")
                    presets.forEach { (dur, lbl) ->
                        val isSel = kotlin.math.abs(state.activeClipDurationSec - dur) < 1.0
                        FilterChip(
                            selected = isSel,
                            onClick = { vm.setStandaloneDurationPreset(dur) },
                            label = { Text(lbl, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StravaOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            SectionCard(title = "3. Background Overlay (CapCut / VN)") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OverlayBackgroundMode.entries.forEach { bgMode ->
                        val selected = state.overlayBgMode == bgMode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) StravaOrange.copy(alpha = 0.16f) else BgSurface)
                                .border(
                                    1.dp,
                                    if (selected) StravaOrange else BgCardBorder,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { vm.setOverlayBgMode(bgMode) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(bgMode.bgColorInt))
                                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bgMode.label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(bgMode.hint, color = TextSecondary, fontSize = 11.sp)
                            }
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = StravaOrange, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            SectionCard(title = "4. Resolusi & Frame Rate") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExportResolution.entries.forEach { res ->
                        FilterChip(
                            selected = state.exportResolution == res,
                            onClick = { vm.setExportResolution(res) },
                            label = { Text(res.label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StravaOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Frame Rate", color = TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60).forEach { fps ->
                            FilterChip(
                                selected = state.exportFps == fps,
                                onClick = { vm.setExportFps(fps) },
                                label = { Text("$fps FPS", fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = InstaCyan,
                                    selectedLabelColor = Color(0xFF06151A)
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackTimelineSparkline(
    track: TelemetryTrack,
    windowStartSec: Double,
    windowEndSec: Double,
    playheadSec: Double,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface)
            .border(1.dp, BgCardBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dur = track.durationSec.coerceAtLeast(1.0)
            val w = size.width
            val h = size.height

            // Highlight selected trim window
            val winL = ((windowStartSec / dur).toFloat().coerceIn(0f, 1f)) * w
            val winR = ((windowEndSec / dur).toFloat().coerceIn(0f, 1f)) * w
            if (winR > winL) {
                drawRect(
                    color = StravaOrange.copy(alpha = 0.22f),
                    topLeft = Offset(winL, 0f),
                    size = Size(winR - winL, h)
                )
                drawLine(StravaOrange, Offset(winL, 0f), Offset(winL, h), strokeWidth = 2.5f)
                drawLine(StravaOrange, Offset(winR, 0f), Offset(winR, h), strokeWidth = 2.5f)
            }

            // Elevation background silhouette
            val elev = track.elevationProfile
            if (elev.size >= 2) {
                val p = Path()
                for (i in elev.indices) {
                    val px = (i.toFloat() / (elev.size - 1)) * w
                    val py = h - elev[i] * (h * 0.72f) - 2f
                    if (i == 0) {
                        p.moveTo(px, h)
                        p.lineTo(px, py)
                    } else {
                        p.lineTo(px, py)
                    }
                }
                p.lineTo(w, h)
                p.close()
                drawPath(p, color = Color.White.copy(alpha = 0.12f))
            }

            // Speed curve line (cyan)
            val spd = track.speedProfile
            if (spd.size >= 2) {
                val p = Path()
                for (i in spd.indices) {
                    val px = (i.toFloat() / (spd.size - 1)) * w
                    val py = h - spd[i] * (h * 0.85f) - 2f
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                drawPath(p, color = InstaCyan.copy(alpha = 0.78f), style = Stroke(width = 2.0f))
            }

            // Power Meter curve line (amber/gold)
            val pwr = track.powerProfile
            if (pwr.size >= 2) {
                val p = Path()
                for (i in pwr.indices) {
                    val px = (i.toFloat() / (pwr.size - 1)) * w
                    val py = h - pwr[i] * (h * 0.85f) - 2f
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                drawPath(p, color = Color(0xFFFFD60A).copy(alpha = 0.82f), style = Stroke(width = 2.0f))
            }

            // Cadence curve line (emerald green)
            val cad = track.cadenceProfile
            if (cad.size >= 2) {
                val p = Path()
                for (i in cad.indices) {
                    val px = (i.toFloat() / (cad.size - 1)) * w
                    val py = h - cad[i] * (h * 0.80f) - 2f
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                drawPath(p, color = Color(0xFF32D74B).copy(alpha = 0.72f), style = Stroke(width = 1.8f))
            }

            // Colored Peak Highlight Pins
            track.highlights.forEach { hl ->
                val hx = ((hl.timeSec / dur).toFloat().coerceIn(0f, 1f)) * w
                val col = Color(hl.type.colorHex)
                drawLine(col.copy(alpha = 0.85f), Offset(hx, 6f), Offset(hx, h), strokeWidth = 2f)
                drawCircle(col, radius = 5.5f, center = Offset(hx, 6f))
            }

            // White live playhead marker
            val phX = ((playheadSec / dur).toFloat().coerceIn(0f, 1f)) * w
            drawLine(Color.White, Offset(phX, 0f), Offset(phX, h), strokeWidth = 2.5f)
        }
    }
}

@Composable
private fun SparklineLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(label, color = TextSecondary, fontSize = 10.sp)
    }
}

@Composable
private fun HighlightChip(
    highlight: TrackHighlight,
    isRunningMode: Boolean,
    onClick: () -> Unit
) {
    val accentCol = Color(highlight.type.colorHex)
    val iconPrefix = when (highlight.type) {
        HighlightType.MAX_SPEED -> "⚡"
        HighlightType.MAX_HR -> "♥"
        HighlightType.MAX_GRADE -> "⛰"
        HighlightType.MAX_ELEVATION -> "▲"
        HighlightType.MAX_POWER -> "⚙"
    }
    val usePace = isRunningMode && highlight.type == HighlightType.MAX_SPEED && highlight.paceLabel != null
    val labelText = if (usePace) "Fastest Pace" else highlight.type.label
    val valueText = if (usePace) highlight.paceLabel ?: highlight.valueLabel else highlight.valueLabel
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(accentCol.copy(alpha = 0.14f))
            .border(1.dp, accentCol.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(iconPrefix, color = accentCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(
            text = "$labelText: $valueText",
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "@${formatDurationLabel(highlight.timeSec)}",
            color = accentCol,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TrimRangeControls(
    title: String,
    startSec: Double,
    endSec: Double,
    maxSec: Double,
    onRangeChange: (Double, Double) -> Unit,
    onNudgeStart: (Double) -> Unit,
    onNudgeEnd: (Double) -> Unit,
    onResetFull: () -> Unit
) {
    val safeMax = maxSec.coerceAtLeast(2.0).toFloat()
    val sVal = startSec.toFloat().coerceIn(0f, (safeMax - 1f).coerceAtLeast(0f))
    val eVal = endSec.toFloat().coerceIn((sVal + 1f).coerceAtMost(safeMax), safeMax)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.ContentCut, contentDescription = null, tint = StravaOrange, modifier = Modifier.size(16.dp))
            Text(title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            text = "Reset Full",
            color = InstaCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(onClick = onResetFull)
        )
    }

    Spacer(Modifier.height(6.dp))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(BgSurface)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("Awal: ${formatDurationLabel(sVal.toDouble())}", color = StravaOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("Durasi: ${formatDurationLabel((eVal - sVal).toDouble())}", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("Akhir: ${formatDurationLabel(eVal.toDouble())}", color = InstaCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }

    RangeSlider(
        value = sVal..eVal,
        onValueChange = { range ->
            onRangeChange(range.start.toDouble(), range.endInclusive.toDouble())
        },
        valueRange = 0f..safeMax,
        colors = SliderDefaults.colors(
            thumbColor = StravaOrange,
            activeTrackColor = StravaOrange,
            inactiveTrackColor = BgCardBorder
        )
    )

    // Precision Start & End nudge controls
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Geser Awal", color = TextSecondary, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SmallNudgeButton("-10s", Modifier.weight(1f)) { onNudgeStart(-10.0) }
                SmallNudgeButton("-1s", Modifier.weight(1f)) { onNudgeStart(-1.0) }
                SmallNudgeButton("+1s", Modifier.weight(1f)) { onNudgeStart(1.0) }
                SmallNudgeButton("+10s", Modifier.weight(1f)) { onNudgeStart(10.0) }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Geser Akhir", color = TextSecondary, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SmallNudgeButton("-10s", Modifier.weight(1f)) { onNudgeEnd(-10.0) }
                SmallNudgeButton("-1s", Modifier.weight(1f)) { onNudgeEnd(-1.0) }
                SmallNudgeButton("+1s", Modifier.weight(1f)) { onNudgeEnd(1.0) }
                SmallNudgeButton("+10s", Modifier.weight(1f)) { onNudgeEnd(10.0) }
            }
        }
    }
}

@Composable
private fun SmallNudgeButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(BgSurface)
            .border(1.dp, BgCardBorder, RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

// =============================================================================
// TAB 2: HUD STYLE PRESETS, ACCENT COLOR & UNITS
// =============================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StylePresetTab(
    state: StudioUiState,
    vm: MainViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Sport Category Switcher: HUD Sepeda vs HUD Lari
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BgCard)
                .border(1.dp, BgCardBorder, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SportCategory.entries.forEach { cat ->
                val selected = state.sportCategory == cat
                val icon = if (cat == SportCategory.CYCLING) Icons.Default.DirectionsBike else Icons.Default.DirectionsRun
                val count = HudPreset.entries.count { it.category == cat }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) StravaOrange else Color.Transparent)
                        .clickable { vm.setSportCategory(cat) }
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) Color.White else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${cat.title} ($count)",
                        color = if (selected) Color.White else TextSecondary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp
                    )
                }
            }
        }

        if (state.sportCategory == SportCategory.RUNNING) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(InstaCyan.copy(alpha = 0.11f))
                    .border(1.dp, InstaCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.DirectionsRun, contentDescription = null, tint = InstaCyan, modifier = Modifier.size(18.dp))
                Text(
                    text = "Mode Lari aktif: satuan Pace (min/km), Cadence SPM, HR Zone (Z1–Z5), & KM Splits otomatis aktif.",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }

        val presetsForCategory = HudPreset.entries.filter { it.category == state.sportCategory }
        val sectionTitle = if (state.sportCategory == SportCategory.CYCLING) {
            "Preset HUD Sepeda (Garmin / Insta360 / GoPro / DJI)"
        } else {
            "Preset HUD Lari / Running (Forerunner / NRC / Marathon / Trail)"
        }

        SectionCard(title = sectionTitle) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presetsForCategory.forEach { preset ->
                    val selected = state.hudConfig.preset == preset
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) StravaOrange.copy(alpha = 0.18f) else BgSurface)
                            .border(
                                1.dp,
                                if (selected) StravaOrange else BgCardBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { vm.setPreset(preset) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.title,
                                color = if (selected) Color.White else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = preset.subtitle,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        if (selected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = StravaOrange)
                        }
                    }
                }
            }
        }

        SectionCard(title = "Warna Aksen HUD") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AccentPalette.entries.forEach { pal ->
                    val selected = state.hudConfig.accent == pal
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { vm.setAccent(pal) }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(pal.colorInt))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) Color.White else BgCardBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = if (pal == AccentPalette.PURE_WHITE) Color.Black else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        SectionCard(title = "Satuan Kecepatan & Jarak") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeedUnit.entries.forEach { unit ->
                    FilterChip(
                        selected = state.hudConfig.unit == unit,
                        onClick = { vm.setUnit(unit) },
                        label = { Text(unit.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StravaOrange,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }
    }
}

// =============================================================================
// TAB 3: WIDGET TOGGLES & TUNING SLIDERS
// =============================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetsTuningTab(
    state: StudioUiState,
    vm: MainViewModel
) {
    val cfg = state.hudConfig
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(title = "Elemen Widget Statistik") {
            WidgetSwitchRow(
                if (state.isRunningMode) "Pace / Gauge Utama" else "Speedometer (Gauge & Angka)",
                cfg.showSpeedometer
            ) {
                vm.updateHudConfig { c -> c.copy(showSpeedometer = it) }
            }
            WidgetSwitchRow("Mini-Map Rute GPS + Titik Bergerak", cfg.showMiniMap) {
                vm.updateHudConfig { c -> c.copy(showMiniMap = it) }
            }
            if (cfg.showMiniMap) {
                WidgetSwitchRow("Bingkai Kotak Minimap (Opsional)", cfg.showMiniMapCard) {
                    vm.updateHudConfig { c -> c.copy(showMiniMapCard = it) }
                }
            }
            WidgetSwitchRow(
                if (state.isRunningMode) "Grafik Elevasi / KM Split / Power" else "Grafik Elevasi / Power / Cadence",
                cfg.showElevationGraph
            ) {
                vm.updateHudConfig { c -> c.copy(showElevationGraph = it) }
            }
            if (cfg.showElevationGraph) {
                Spacer(Modifier.height(4.dp))
                Text("Pilih Jenis Grafik yang Ditampilkan:", color = TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GraphMetricMode.entries.forEach { mode ->
                        FilterChip(
                            selected = cfg.graphMetricMode == mode,
                            onClick = { vm.updateHudConfig { c -> c.copy(graphMetricMode = mode) } },
                            label = { Text(mode.label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StravaOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            WidgetSwitchRow(
                if (state.isRunningMode) "Sensor Biometrik (HR Zone / SPM / Power)" else "Sensor Biometrik (HR / Power / Cadence)",
                cfg.showBiometrics
            ) {
                vm.updateHudConfig { c -> c.copy(showBiometrics = it) }
            }
            WidgetSwitchRow("Statistik Perjalanan (Jarak, Elev, Waktu)", cfg.showTripStats) {
                vm.updateHudConfig { c -> c.copy(showTripStats = it) }
            }
            WidgetSwitchRow("Kompas & Jam / Badge Aktivitas", cfg.showCompassClock) {
                vm.updateHudConfig { c -> c.copy(showCompassClock = it) }
            }
        }

        SectionCard(title = "Keterbacaan Video Siang (Terik Matahari)") {
            WidgetSwitchRow("Outline Gelap Kontras Tinggi (Teks & Busur)", cfg.highContrastDaylight) {
                vm.updateHudConfig { c -> c.copy(highContrastDaylight = it) }
            }
            WidgetSwitchRow("Vignette Gradien Gelap (Atas & Bawah)", cfg.daylightScrim) {
                vm.updateHudConfig { c -> c.copy(daylightScrim = it) }
            }
        }

        SectionCard(title = "Ukuran & Tampilan") {
            SliderControlRow(
                label = "Ukuran HUD",
                valueLabel = "${(cfg.scale * 100).roundToInt()}%",
                value = cfg.scale,
                range = 0.70f..1.30f,
                onValueChange = { vm.updateHudConfig { c -> c.copy(scale = it) } }
            )
            SliderControlRow(
                label = "Opasitas Latar Kartu",
                valueLabel = "${(cfg.cardOpacity * 100).roundToInt()}%",
                value = cfg.cardOpacity,
                range = 0f..0.90f,
                onValueChange = { vm.updateHudConfig { c -> c.copy(cardOpacity = it) } }
            )
            if (state.sportCategory == SportCategory.CYCLING) {
                SliderControlRow(
                    label = "Batas Max Dial Speedometer",
                    valueLabel = "${cfg.maxGaugeSpeedKmh.roundToInt()} km/h",
                    value = cfg.maxGaugeSpeedKmh,
                    range = 25f..100f,
                    onValueChange = { vm.updateHudConfig { c -> c.copy(maxGaugeSpeedKmh = it) } }
                )
            }
            SliderControlRow(
                label = "FTP Power Meter (Zona Z1–Z6)",
                valueLabel = "${cfg.ftpWatts} W",
                value = cfg.ftpWatts.toFloat(),
                range = 120f..450f,
                onValueChange = { vm.updateHudConfig { c -> c.copy(ftpWatts = (it / 5f).roundToInt() * 5) } }
            )
        }
    }
}

// =============================================================================
// TAB 4: EXPORT SUMMARY & RENDER CTA
// =============================================================================
@Composable
fun ExportTab(
    state: StudioUiState,
    vm: MainViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(title = "Ringkasan Render") {
            SummaryRow("Mode Output", state.appMode.title)
            SummaryRow("Kategori HUD", state.sportCategory.title)
            SummaryRow("Gaya HUD", state.hudConfig.preset.title)
            SummaryRow("Sumber Data", "${state.track.sourceFormat} — ${state.track.name}")
            if (state.appMode == AppMode.VIDEO_OVERLAY) {
                SummaryRow(
                    "Video Input",
                    state.videoMetadata?.let { "${it.displayName} (${it.width}×${it.height})" } ?: "Belum dipilih!"
                )
                if (state.videoMetadata != null) {
                    SummaryRow(
                        "Potongan Video",
                        "${formatDurationLabel(state.videoTrimStartSec)} → ${formatDurationLabel(state.videoTrimEndSec)} (${formatDurationLabel(state.activeClipDurationSec)})"
                    )
                }
                SummaryRow("Sync Offset", String.format(Locale.US, "%+.1f detik", state.syncOffsetSec))
            } else {
                SummaryRow("Resolusi", "${state.exportResolution.label} @ ${state.exportFps}fps")
                SummaryRow("Background", state.overlayBgMode.label)
                SummaryRow(
                    "Rentang Klip",
                    "${formatDurationLabel(state.standaloneStartSec)} → ${formatDurationLabel(state.standaloneEndSec)} (${formatDurationLabel(state.activeClipDurationSec)})"
                )
            }
            SummaryRow("Lokasi Simpan", "Galeri -> Movies/StravaHUD/")
        }

        if (state.appMode == AppMode.STANDALONE_OVERLAY) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(InstaCyan.copy(alpha = 0.12f))
                    .border(1.dp, InstaCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = InstaCyan, modifier = Modifier.size(18.dp))
                Text(
                    text = if (state.overlayBgMode == OverlayBackgroundMode.BLACK_SCREEN) {
                        "Tips CapCut / VN: Tambahkan video overlay ini lewat menu Overlay (track bawah), lalu pilih Campuran (Blend) -> Filter / Screen. Background hitam akan hilang 100% mulus!"
                    } else {
                        "Tips CapCut / VN: Tambahkan video ini lewat menu Overlay (track bawah), lalu pilih Memotong (Cutout) -> Kunci Kroma (Chroma Key) dan arahkan picker ke warna background."
                    },
                    color = TextPrimary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }

        Button(
            onClick = { vm.startExport() },
            enabled = state.exportState !is ExportState.Exporting,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StravaOrange),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Default.Download, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (state.appMode == AppMode.VIDEO_OVERLAY) {
                    "Render Video + HUD ke Galeri"
                } else {
                    "Render Overlay Polos (MP4) ke Galeri"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

// =============================================================================
// SMALL REUSABLE UI HELPERS
// =============================================================================
@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BgCard)
            .border(1.dp, BgCardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Text(
            text = title,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        content()
    }
}

@Composable
private fun WidgetSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = StravaOrange
            )
        )
    }
}

@Composable
private fun SliderControlRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = TextSecondary, fontSize = 12.sp)
            Text(valueLabel, color = InstaCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = StravaOrange, activeTrackColor = StravaOrange)
        )
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun formatDurationLabel(sec: Double): String {
    val total = sec.roundToInt().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
