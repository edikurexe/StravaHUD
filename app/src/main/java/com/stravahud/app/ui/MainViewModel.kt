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
import com.stravahud.app.telemetry.DemoTrackGenerator
import com.stravahud.app.telemetry.TelemetryProcessor
import com.stravahud.app.telemetry.TelemetryTrack
import com.stravahud.app.video.ExportCompletedInfo
import com.stravahud.app.video.VideoExporter
import com.stravahud.app.video.VideoMetadata
import com.stravahud.app.video.VideoMetadataHelper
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
    val track: TelemetryTrack = DemoTrackGenerator.createSampleRide(),
    val videoMetadata: VideoMetadata? = null,
    val hudConfig: HudConfig = HudConfig(),
    val syncOffsetSec: Double = 0.0,
    val syncStatusHint: String? = null,
    val standaloneStartSec: Double = 0.0,
    val standaloneDurationSec: Double = 30.0,
    val exportResolution: ExportResolution = ExportResolution.PORTRAIT_1080,
    val exportFps: Int = 30,
    val overlayBgMode: OverlayBackgroundMode = OverlayBackgroundMode.BLACK_SCREEN,
    val isPlaying: Boolean = true,
    val previewPosSec: Double = 0.0,
    val isLoadingFile: Boolean = false,
    val snackbarMessage: String? = null,
    val exportState: ExportState = ExportState.Idle
) {
    val activeClipDurationSec: Double
        get() = when (appMode) {
            AppMode.VIDEO_OVERLAY -> {
                val vidMs = videoMetadata?.durationMs ?: 0L
                if (vidMs > 0L) vidMs / 1000.0 else track.durationSec.coerceAtLeast(1.0)
            }
            AppMode.STANDALONE_OVERLAY -> {
                val maxAvail = (track.durationSec - standaloneStartSec).coerceAtLeast(1.0)
                min(standaloneDurationSec, maxAvail).coerceAtLeast(1.0)
            }
        }

    val currentTelemetryTimeSec: Double
        get() = when (appMode) {
            AppMode.VIDEO_OVERLAY -> (previewPosSec + syncOffsetSec).coerceIn(0.0, track.durationSec)
            AppMode.STANDALONE_OVERLAY -> (standaloneStartSec + previewPosSec).coerceIn(0.0, track.durationSec)
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val exporter = VideoExporter(application.applicationContext)

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    fun setAppMode(mode: AppMode) {
        _uiState.update { state ->
            val updatedPreset = if (mode == AppMode.STANDALONE_OVERLAY &&
                state.exportResolution.height > state.exportResolution.width &&
                state.hudConfig.preset == HudPreset.INSTA360_SPORT
            ) {
                state.hudConfig
            } else {
                state.hudConfig
            }
            state.copy(
                appMode = mode,
                hudConfig = updatedPreset,
                previewPosSec = 0.0
            )
        }
    }

    fun loadTelemetryUri(uri: Uri) {
        _uiState.update { it.copy(isLoadingFile = true, snackbarMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val track = TelemetryProcessor.loadFromUri(getApplication(), uri)
                _uiState.update { state ->
                    val autoSync = computeAutoSyncOffset(state.videoMetadata, track)
                    val recommendedMaxSpd = computeNiceMaxGaugeSpeed(track.maxSpeedMps * 3.6)
                    state.copy(
                        track = track,
                        syncOffsetSec = autoSync.first,
                        syncStatusHint = autoSync.second,
                        standaloneStartSec = 0.0,
                        standaloneDurationSec = min(30.0, track.durationSec).coerceAtLeast(5.0),
                        previewPosSec = 0.0,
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
        val demo = DemoTrackGenerator.createSampleRide()
        _uiState.update {
            it.copy(
                track = demo,
                syncOffsetSec = 0.0,
                syncStatusHint = "Mode Demo aktif",
                standaloneStartSec = 0.0,
                standaloneDurationSec = 30.0,
                previewPosSec = 0.0,
                snackbarMessage = "Demo Ride dimuat (3 menit, lengkap HR/Power/Cadence)"
            )
        }
    }

    fun loadVideoUri(uri: Uri) {
        _uiState.update { it.copy(isLoadingFile = true, snackbarMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = VideoMetadataHelper.extract(getApplication(), uri)
                _uiState.update { state ->
                    val autoSync = computeAutoSyncOffset(meta, state.track)
                    val autoPreset = if (meta.height > meta.width && state.hudConfig.preset == HudPreset.INSTA360_SPORT) {
                        HudPreset.REELS_VERTICAL
                    } else {
                        state.hudConfig.preset
                    }
                    state.copy(
                        appMode = AppMode.VIDEO_OVERLAY,
                        videoMetadata = meta,
                        syncOffsetSec = autoSync.first,
                        syncStatusHint = autoSync.second,
                        hudConfig = state.hudConfig.copy(preset = autoPreset),
                        previewPosSec = 0.0,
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
            it.copy(videoMetadata = null, previewPosSec = 0.0, syncStatusHint = null)
        }
    }

    fun setSyncOffset(offsetSec: Double) {
        _uiState.update { state ->
            val clamped = offsetSec.coerceIn(-300.0, state.track.durationSec)
            state.copy(syncOffsetSec = clamped, syncStatusHint = "Sinkron manual")
        }
    }

    fun nudgeSync(deltaSec: Double) {
        setSyncOffset(_uiState.value.syncOffsetSec + deltaSec)
    }

    fun setStandaloneStart(startSec: Double) {
        _uiState.update { state ->
            val maxStart = (state.track.durationSec - 1.0).coerceAtLeast(0.0)
            val clampedStart = startSec.coerceIn(0.0, maxStart)
            state.copy(standaloneStartSec = clampedStart, previewPosSec = 0.0)
        }
    }

    fun setStandaloneDuration(durationSec: Double) {
        _uiState.update { state ->
            val maxAvail = (state.track.durationSec - state.standaloneStartSec).coerceAtLeast(1.0)
            state.copy(
                standaloneDurationSec = durationSec.coerceIn(3.0, maxAvail),
                previewPosSec = 0.0
            )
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

    fun setPlaying(playing: Boolean) {
        _uiState.update { it.copy(isPlaying = playing) }
    }

    fun setPreviewPosition(posSec: Double) {
        _uiState.update { state ->
            val maxDur = state.activeClipDurationSec.coerceAtLeast(0.1)
            state.copy(previewPosSec = posSec.coerceIn(0.0, maxDur))
        }
    }

    fun updateHudConfig(transform: (HudConfig) -> HudConfig) {
        _uiState.update { it.copy(hudConfig = transform(it.hudConfig)) }
    }

    fun setPreset(preset: HudPreset) = updateHudConfig { it.copy(preset = preset) }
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

    private fun computeAutoSyncOffset(video: VideoMetadata?, track: TelemetryTrack): Pair<Double, String?> {
        val vidTime = video?.creationEpochMs ?: return Pair(0.0, null)
        if (track.sourceFormat == "DEMO" || track.startEpochMs <= 0L) return Pair(0.0, null)

        val deltaSec = (vidTime - track.startEpochMs) / 1000.0
        return if (deltaSec >= -60.0 && deltaSec <= track.durationSec + 60.0) {
            Pair(deltaSec.coerceIn(0.0, track.durationSec), "Auto-sync cocok dari timestamp video!")
        } else {
            Pair(0.0, "Timestamp video berbeda tanggal — atur Sync Offset manual")
        }
    }

    private fun computeNiceMaxGaugeSpeed(maxKmh: Double): Float {
        val target = (maxKmh * 1.15).coerceIn(25.0, 120.0)
        return (kotlin.math.ceil(target / 10.0) * 10.0).toFloat()
    }
}
