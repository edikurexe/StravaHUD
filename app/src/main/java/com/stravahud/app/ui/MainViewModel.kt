package com.stravahud.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stravahud.app.hud.AccentPalette
import com.stravahud.app.hud.AppMode
import com.stravahud.app.hud.ExportResolution
import com.stravahud.app.hud.HudConfig
import com.stravahud.app.hud.HudPreset
import com.stravahud.app.hud.OverlayBackgroundMode
import com.stravahud.app.hud.SpeedUnit
import com.stravahud.app.hud.SportCategory
import com.stravahud.app.telemetry.DemoTrackGenerator
import com.stravahud.app.telemetry.HighlightType
import com.stravahud.app.telemetry.TelemetryProcessor
import com.stravahud.app.telemetry.TelemetryTrack
import com.stravahud.app.telemetry.TrackHighlight
import com.stravahud.app.video.ExportCompletedInfo
import com.stravahud.app.video.VideoExporter
import com.stravahud.app.video.VideoMetadata
import com.stravahud.app.video.VideoMetadataHelper
import com.stravahud.app.video.VideoSyncCalculator
import com.stravahud.app.video.VideoTimeAnchor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.min

sealed interface ExportState {
    data object Idle : ExportState
    data class Exporting(val progress: Int) : ExportState
    data class Success(val info: ExportCompletedInfo) : ExportState
    data class Error(val message: String) : ExportState
}

data class StudioUiState(
    val appMode: AppMode = AppMode.VIDEO_OVERLAY,
    val sportCategory: SportCategory = SportCategory.CYCLING,
    val track: TelemetryTrack = DemoTrackGenerator.createSampleRide(),
    val videoMetadata: VideoMetadata? = null,
    val videoTrimStartSec: Double = 0.0,
    val videoTrimEndSec: Double = 0.0,
    val hudConfig: HudConfig = HudConfig(),
    val syncOffsetSec: Double = 0.0,
    val syncStatusHint: String? = null,
    val syncTimeAnchor: VideoTimeAnchor = VideoTimeAnchor.START,
    val standaloneStartSec: Double = 0.0,
    val standaloneEndSec: Double = 30.0,
    val exportResolution: ExportResolution = ExportResolution.PORTRAIT_1080,
    val exportFps: Int = 30,
    val overlayBgMode: OverlayBackgroundMode = OverlayBackgroundMode.BLACK_SCREEN,
    val isPlaying: Boolean = true,
    val previewPosSec: Double = 0.0,
    val seekNonce: Long = 0L,
    val isLoadingFile: Boolean = false,
    val snackbarMessage: String? = null,
    val exportState: ExportState = ExportState.Idle
) {
    val videoFullDurationSec: Double
        get() = ((videoMetadata?.durationMs ?: 0L) / 1000.0).coerceAtLeast(0.0)

    val activeClipDurationSec: Double
        get() = when (appMode) {
            AppMode.VIDEO_OVERLAY -> {
                if (videoMetadata != null && videoFullDurationSec > 0.5) {
                    (videoTrimEndSec - videoTrimStartSec).coerceIn(1.0, videoFullDurationSec)
                } else {
                    track.durationSec.coerceAtLeast(1.0)
                }
            }
            AppMode.STANDALONE_OVERLAY -> {
                (standaloneEndSec - standaloneStartSec).coerceIn(1.0, track.durationSec.coerceAtLeast(1.0))
            }
        }

    val isRunningMode: Boolean
        get() = sportCategory == SportCategory.RUNNING || hudConfig.unit == SpeedUnit.PACE_MIN_KM

    val currentTelemetryTimeSec: Double
        get() = when (appMode) {
            AppMode.VIDEO_OVERLAY -> {
                val base = if (videoMetadata != null) videoTrimStartSec else 0.0
                (base + previewPosSec + syncOffsetSec).coerceIn(0.0, track.durationSec)
            }
            AppMode.STANDALONE_OVERLAY -> (standaloneStartSec + previewPosSec).coerceIn(0.0, track.durationSec)
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val exporter = VideoExporter(application.applicationContext)

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    fun setAppMode(mode: AppMode) {
        _uiState.update { state ->
            state.copy(
                appMode = mode,
                previewPosSec = 0.0,
                seekNonce = state.seekNonce + 1
            )
        }
    }

    fun loadTelemetryUri(uri: Uri) {
        _uiState.update { it.copy(isLoadingFile = true, snackbarMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val track = TelemetryProcessor.loadFromUri(getApplication(), uri)
                _uiState.update { state ->
                    val autoSync = VideoSyncCalculator.computeAutoSync(state.videoMetadata, track)
                    val recommendedMaxSpd = computeNiceMaxGaugeSpeed(track.maxSpeedMps * 3.6)
                    val initialEnd = min(30.0, track.durationSec).coerceAtLeast(min(5.0, track.durationSec))
                    state.copy(
                        track = track,
                        syncOffsetSec = autoSync.offsetSec,
                        syncStatusHint = autoSync.statusHint,
                        syncTimeAnchor = autoSync.usedAnchor,
                        standaloneStartSec = 0.0,
                        standaloneEndSec = initialEnd,
                        previewPosSec = 0.0,
                        seekNonce = state.seekNonce + 1,
                        hudConfig = state.hudConfig.copy(maxGaugeSpeedKmh = recommendedMaxSpd),
                        isLoadingFile = false,
                        snackbarMessage = "Berhasil memuat ${track.sourceFormat}: ${track.name} (${track.points.size} titik)"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingFile = false,
                        snackbarMessage = "Gagal membaca file telemetri: ${e.message}"
                    )
                }
            }
        }
    }

    fun loadDemoTrack() {
        val isRun = _uiState.value.sportCategory == SportCategory.RUNNING
        if (isRun) loadDemoRun() else loadDemoRide()
    }

    fun loadDemoRide() {
        val demo = DemoTrackGenerator.createSampleRide()
        _uiState.update { state ->
            state.copy(
                track = demo,
                syncOffsetSec = 0.0,
                syncStatusHint = "Mode Demo Sepeda aktif",
                standaloneStartSec = 0.0,
                standaloneEndSec = 30.0,
                previewPosSec = 0.0,
                seekNonce = state.seekNonce + 1,
                snackbarMessage = "Demo Sepeda dimuat (3 menit, lengkap HR/Power/Cadence)"
            )
        }
    }

    fun loadDemoRun() {
        val demo = DemoTrackGenerator.createSampleRun()
        _uiState.update { state ->
            state.copy(
                track = demo,
                syncOffsetSec = 0.0,
                syncStatusHint = "Mode Demo Lari 5K aktif",
                standaloneStartSec = 0.0,
                standaloneEndSec = 30.0,
                previewPosSec = 15.0,
                seekNonce = state.seekNonce + 1,
                snackbarMessage = "Demo Lari 5K dimuat (Pace, KM Splits, HR Zone & SPM)"
            )
        }
    }

    fun setSportCategory(category: SportCategory) {
        _uiState.update { state ->
            if (state.sportCategory == category) return@update state
            val newPreset = if (state.hudConfig.preset.category == category) {
                state.hudConfig.preset
            } else {
                when (category) {
                    SportCategory.CYCLING -> HudPreset.INSTA360_DUAL_ARC
                    SportCategory.RUNNING -> HudPreset.GARMIN_FORERUNNER
                }
            }
            val newUnit = when (category) {
                SportCategory.CYCLING -> if (state.hudConfig.unit == SpeedUnit.PACE_MIN_KM) SpeedUnit.METRIC_KMH else state.hudConfig.unit
                SportCategory.RUNNING -> SpeedUnit.PACE_MIN_KM
            }
            // If currently on a built-in Demo track, auto-switch to matching sport Demo!
            // Real user-imported GPX/FIT/TCX files are always preserved untouched.
            val switchedDemoTrack = if (state.track.sourceFormat == "DEMO") {
                when (category) {
                    SportCategory.CYCLING -> DemoTrackGenerator.createSampleRide()
                    SportCategory.RUNNING -> DemoTrackGenerator.createSampleRun()
                }
            } else {
                state.track
            }
            val trackChanged = switchedDemoTrack !== state.track
            state.copy(
                sportCategory = category,
                track = switchedDemoTrack,
                hudConfig = state.hudConfig.copy(preset = newPreset, unit = newUnit),
                standaloneStartSec = if (trackChanged) 0.0 else state.standaloneStartSec,
                standaloneEndSec = if (trackChanged) min(30.0, switchedDemoTrack.durationSec) else state.standaloneEndSec,
                previewPosSec = if (trackChanged) (if (category == SportCategory.RUNNING) 15.0 else 0.0) else state.previewPosSec,
                seekNonce = if (trackChanged) state.seekNonce + 1 else state.seekNonce
            )
        }
    }

    fun loadVideoUri(uri: Uri) {
        _uiState.update { it.copy(isLoadingFile = true, snackbarMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = VideoMetadataHelper.extract(getApplication(), uri)
                val fullSec = (meta.durationMs / 1000.0).coerceAtLeast(1.0)
                _uiState.update { state ->
                    val autoSync = VideoSyncCalculator.computeAutoSync(meta, state.track)
                    val autoPreset = if (
                        state.sportCategory == SportCategory.CYCLING &&
                        meta.height > meta.width &&
                        state.hudConfig.preset == HudPreset.INSTA360_SPORT
                    ) {
                        HudPreset.REELS_VERTICAL
                    } else {
                        state.hudConfig.preset
                    }
                    state.copy(
                        appMode = AppMode.VIDEO_OVERLAY,
                        videoMetadata = meta,
                        videoTrimStartSec = 0.0,
                        videoTrimEndSec = fullSec,
                        syncOffsetSec = autoSync.offsetSec,
                        syncStatusHint = autoSync.statusHint,
                        syncTimeAnchor = autoSync.usedAnchor,
                        hudConfig = state.hudConfig.copy(preset = autoPreset),
                        previewPosSec = 0.0,
                        seekNonce = state.seekNonce + 1,
                        isPlaying = true,
                        isLoadingFile = false,
                        snackbarMessage = "Video dimuat: ${meta.displayName} (${meta.width}×${meta.height})"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingFile = false,
                        snackbarMessage = "Gagal memuat video: ${e.message}"
                    )
                }
            }
        }
    }

    fun clearVideo() {
        _uiState.update {
            it.copy(
                videoMetadata = null,
                videoTrimStartSec = 0.0,
                videoTrimEndSec = 0.0,
                previewPosSec = 0.0,
                syncStatusHint = null
            )
        }
    }

    fun setVideoTrimRange(startSec: Double, endSec: Double) {
        _uiState.update { state ->
            val maxDur = state.videoFullDurationSec.coerceAtLeast(1.0)
            val s = startSec.coerceIn(0.0, (maxDur - 1.0).coerceAtLeast(0.0))
            val e = endSec.coerceIn((s + 1.0).coerceAtMost(maxDur), maxDur)
            val newClipDur = (e - s).coerceAtLeast(1.0)
            state.copy(
                videoTrimStartSec = s,
                videoTrimEndSec = e,
                previewPosSec = state.previewPosSec.coerceIn(0.0, newClipDur),
                seekNonce = state.seekNonce + 1
            )
        }
    }

    fun nudgeVideoTrimStart(deltaSec: Double) {
        val s = _uiState.value
        setVideoTrimRange(s.videoTrimStartSec + deltaSec, s.videoTrimEndSec)
    }

    fun nudgeVideoTrimEnd(deltaSec: Double) {
        val s = _uiState.value
        setVideoTrimRange(s.videoTrimStartSec, s.videoTrimEndSec + deltaSec)
    }

    fun resetVideoTrim() {
        val s = _uiState.value
        setVideoTrimRange(0.0, s.videoFullDurationSec.coerceAtLeast(1.0))
    }

    fun setSyncOffset(offsetSec: Double) {
        _uiState.update { state ->
            val minNeg = -maxOf(300.0, state.videoFullDurationSec)
            val clamped = offsetSec.coerceIn(minNeg, state.track.durationSec)
            state.copy(syncOffsetSec = clamped, syncStatusHint = "Sinkron manual")
        }
    }

    fun nudgeSync(deltaSec: Double) {
        setSyncOffset(_uiState.value.syncOffsetSec + deltaSec)
    }

    fun reapplyAutoSync() {
        _uiState.update { state ->
            val autoSync = VideoSyncCalculator.computeAutoSync(state.videoMetadata, state.track)
            state.copy(
                syncOffsetSec = autoSync.offsetSec,
                syncStatusHint = autoSync.statusHint,
                syncTimeAnchor = autoSync.usedAnchor
            )
        }
    }

    fun setVideoTimestampAnchor(anchor: VideoTimeAnchor) {
        _uiState.update { state ->
            val autoSync = VideoSyncCalculator.computeAutoSync(
                video = state.videoMetadata,
                track = state.track,
                forcedAnchor = anchor
            )
            state.copy(
                syncOffsetSec = autoSync.offsetSec,
                syncStatusHint = autoSync.statusHint,
                syncTimeAnchor = autoSync.usedAnchor
            )
        }
    }

    fun setStandaloneRange(startSec: Double, endSec: Double) {
        _uiState.update { state ->
            val maxDur = state.track.durationSec.coerceAtLeast(2.0)
            val s = startSec.coerceIn(0.0, (maxDur - 2.0).coerceAtLeast(0.0))
            val e = endSec.coerceIn((s + 2.0).coerceAtMost(maxDur), maxDur)
            val newClipDur = (e - s).coerceAtLeast(1.0)
            state.copy(
                standaloneStartSec = s,
                standaloneEndSec = e,
                previewPosSec = state.previewPosSec.coerceIn(0.0, newClipDur)
            )
        }
    }

    fun nudgeStandaloneStart(deltaSec: Double) {
        val s = _uiState.value
        setStandaloneRange(s.standaloneStartSec + deltaSec, s.standaloneEndSec)
    }

    fun nudgeStandaloneEnd(deltaSec: Double) {
        val s = _uiState.value
        setStandaloneRange(s.standaloneStartSec, s.standaloneEndSec + deltaSec)
    }

    fun setStandaloneDurationPreset(durationSec: Double) {
        _uiState.update { state ->
            val maxDur = state.track.durationSec.coerceAtLeast(2.0)
            if (durationSec >= maxDur - 0.5) {
                state.copy(standaloneStartSec = 0.0, standaloneEndSec = maxDur, previewPosSec = 0.0)
            } else {
                var s = state.standaloneStartSec.coerceIn(0.0, (maxDur - 2.0).coerceAtLeast(0.0))
                var e = s + durationSec
                if (e > maxDur) {
                    e = maxDur
                    s = (e - durationSec).coerceAtLeast(0.0)
                }
                state.copy(standaloneStartSec = s, standaloneEndSec = e, previewPosSec = 0.0)
            }
        }
    }

    /**
     * Jumps directly to a peak telemetry highlight (Max Speed, Max HR, Max Grade, Max Power, Peak Elev)
     * and auto-frames the trim window around that moment so users don't have to scroll through long tracks.
     */
    fun jumpToHighlight(highlight: TrackHighlight) {
        _uiState.update { state ->
            val peakSec = highlight.timeSec.coerceIn(0.0, state.track.durationSec)
            val peakStr = formatDurationLabel(peakSec)
            val displayLabel = if (state.isRunningMode && highlight.type == HighlightType.MAX_SPEED && highlight.paceLabel != null) {
                "Fastest Pace"
            } else {
                highlight.type.label
            }
            val displayVal = if (state.isRunningMode && highlight.type == HighlightType.MAX_SPEED && highlight.paceLabel != null) {
                highlight.paceLabel
            } else {
                highlight.valueLabel
            }

            if (state.appMode == AppMode.STANDALONE_OVERLAY) {
                val maxDur = state.track.durationSec.coerceAtLeast(2.0)
                val window = (state.standaloneEndSec - state.standaloneStartSec).coerceIn(15.0, 45.0).coerceAtMost(maxDur)
                var start = (peakSec - window * 0.5).coerceAtLeast(0.0)
                var end = start + window
                if (end > maxDur) {
                    end = maxDur
                    start = (end - window).coerceAtLeast(0.0)
                }
                val previewAt = (peakSec - start).coerceIn(0.0, (end - start).coerceAtLeast(0.5))
                state.copy(
                    standaloneStartSec = start,
                    standaloneEndSec = end,
                    previewPosSec = previewAt,
                    seekNonce = state.seekNonce + 1,
                    snackbarMessage = "$displayLabel ($displayVal @ $peakStr) — potong otomatis ${formatDurationLabel(start)} → ${formatDurationLabel(end)}"
                )
            } else {
                val vid = state.videoMetadata
                if (vid != null && state.videoFullDurationSec > 1.0) {
                    val vidDur = state.videoFullDurationSec
                    val posInVideo = peakSec - state.syncOffsetSec
                    if (posInVideo in 0.0..vidDur) {
                        // Peak falls inside current synced video: center trim around it (or keep full if short)
                        val trimWindow = min(vidDur, 30.0)
                        var tStart = (posInVideo - trimWindow * 0.5).coerceAtLeast(0.0)
                        var tEnd = tStart + trimWindow
                        if (tEnd > vidDur) {
                            tEnd = vidDur
                            tStart = (tEnd - trimWindow).coerceAtLeast(0.0)
                        }
                        val relPos = (posInVideo - tStart).coerceIn(0.0, (tEnd - tStart).coerceAtLeast(0.5))
                        state.copy(
                            videoTrimStartSec = tStart,
                            videoTrimEndSec = tEnd,
                            previewPosSec = relPos,
                            seekNonce = state.seekNonce + 1,
                            snackbarMessage = "Lompat ke $displayLabel ($displayVal @ $peakStr) di video"
                        )
                    } else {
                        // Peak outside current sync offset: snap syncOffset so peak lands in middle of clip
                        val clipMid = state.videoTrimStartSec + state.activeClipDurationSec * 0.5
                        val newSync = (peakSec - clipMid).coerceIn(-300.0, state.track.durationSec)
                        state.copy(
                            syncOffsetSec = newSync,
                            syncStatusHint = "Disinkronkan ke $displayLabel ($peakStr)",
                            previewPosSec = state.activeClipDurationSec * 0.5,
                            seekNonce = state.seekNonce + 1,
                            snackbarMessage = "Sync digeser ke $displayLabel ($displayVal @ $peakStr)"
                        )
                    }
                } else {
                    // No video picked yet — preview straight at the peak moment
                    state.copy(
                        syncOffsetSec = 0.0,
                        previewPosSec = peakSec,
                        seekNonce = state.seekNonce + 1,
                        snackbarMessage = "Preview di $displayLabel: $displayVal @ $peakStr"
                    )
                }
            }
        }
    }

    fun setExportResolution(res: ExportResolution) {
        _uiState.update { it.copy(exportResolution = res) }
    }

    fun setExportFps(fps: Int) {
        _uiState.update { it.copy(exportFps = fps) }
    }

    fun setOverlayBgMode(mode: OverlayBackgroundMode) {
        _uiState.update { it.copy(overlayBgMode = mode) }
    }

    fun togglePlayPause() {
        _uiState.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun setPreviewPosition(posSec: Double, userScrub: Boolean = false) {
        _uiState.update { state ->
            val maxDur = state.activeClipDurationSec.coerceAtLeast(0.1)
            state.copy(
                previewPosSec = posSec.coerceIn(0.0, maxDur),
                seekNonce = if (userScrub) state.seekNonce + 1 else state.seekNonce
            )
        }
    }

    fun updateHudConfig(transform: (HudConfig) -> HudConfig) {
        _uiState.update { it.copy(hudConfig = transform(it.hudConfig)) }
    }

    fun setPreset(preset: HudPreset) {
        _uiState.update { state ->
            val updatedUnit = if (preset.isRunning && state.hudConfig.unit != SpeedUnit.PACE_MIN_KM) {
                SpeedUnit.PACE_MIN_KM
            } else {
                state.hudConfig.unit
            }
            state.copy(
                sportCategory = preset.category,
                hudConfig = state.hudConfig.copy(preset = preset, unit = updatedUnit)
            )
        }
    }
    fun setUnit(unit: SpeedUnit) = updateHudConfig { it.copy(unit = unit) }
    fun setAccent(accent: AccentPalette) = updateHudConfig { it.copy(accent = accent) }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun startExport() {
        val state = _uiState.value
        if (state.exportState is ExportState.Exporting) return

        _uiState.update { it.copy(isPlaying = false, exportState = ExportState.Exporting(0)) }

        when (state.appMode) {
            AppMode.VIDEO_OVERLAY -> {
                val vid = state.videoMetadata
                if (vid == null) {
                    _uiState.update {
                        it.copy(exportState = ExportState.Error("Pilih video terlebih dahulu, atau pindah ke mode 'Overlay Polos' untuk export tanpa video."))
                    }
                    return
                }
                exporter.exportVideoWithHud(
                    videoUri = vid.uri,
                    track = state.track,
                    hudConfig = state.hudConfig,
                    syncOffsetSec = state.syncOffsetSec,
                    trimStartSec = state.videoTrimStartSec,
                    trimEndSec = state.videoTrimEndSec,
                    videoFullDurationSec = state.videoFullDurationSec,
                    onProgress = { pct ->
                        _uiState.update { s ->
                            if (s.exportState is ExportState.Exporting) s.copy(exportState = ExportState.Exporting(pct)) else s
                        }
                    },
                    onCompleted = { info ->
                        _uiState.update { it.copy(exportState = ExportState.Success(info)) }
                    },
                    onError = { err ->
                        _uiState.update { it.copy(exportState = ExportState.Error(err)) }
                    }
                )
            }

            AppMode.STANDALONE_OVERLAY -> {
                exporter.exportStandaloneOverlay(
                    track = state.track,
                    hudConfig = state.hudConfig,
                    startSec = state.standaloneStartSec,
                    durationSec = state.activeClipDurationSec,
                    resolution = state.exportResolution,
                    fps = state.exportFps,
                    bgMode = state.overlayBgMode,
                    onProgress = { pct ->
                        _uiState.update { s ->
                            if (s.exportState is ExportState.Exporting) s.copy(exportState = ExportState.Exporting(pct)) else s
                        }
                    },
                    onCompleted = { info ->
                        _uiState.update { it.copy(exportState = ExportState.Success(info)) }
                    },
                    onError = { err ->
                        _uiState.update { it.copy(exportState = ExportState.Error(err)) }
                    }
                )
            }
        }
    }

    fun cancelExport() {
        exporter.cancel()
        _uiState.update { it.copy(exportState = ExportState.Idle, snackbarMessage = "Render dibatalkan") }
    }

    fun dismissExportDialog() {
        _uiState.update { it.copy(exportState = ExportState.Idle) }
    }

    override fun onCleared() {
        super.onCleared()
        exporter.cancel()
    }

    private fun computeNiceMaxGaugeSpeed(maxKmh: Double): Float {
        val target = (maxKmh * 1.15).coerceIn(25.0, 120.0)
        return (kotlin.math.ceil(target / 10.0) * 10.0).toFloat()
    }
}
